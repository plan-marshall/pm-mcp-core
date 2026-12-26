/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.IntFunction;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockManager;

/**
 * The writer and reader of an epic's queue rows {@code queue/<plan_id>.json} in the git-tracked epic ledger (Store
 * Schemas § Queue Row, § Epic Ledger Records).
 * <p>
 * The store takes the epic's ledger directory — the directory {@code epics/<epic_id>/} of the shared epic worktree, of
 * which it owns the {@code queue/} subdirectory — the epic's lock ({@link LockKey#epic}) and the {@link LockManager} of
 * the runtime, as {@link EpicHeaderStore} does. It writes through {@link AtomicStoreFile} under one epic-lock
 * transaction per write, with no journal, no digest sidecar and no git (ADR
 * {@code doc/adr/core-store/095-the-epic-ledger-store-takes-a-directory-and-the-epic-lock.adoc}); the ledger's
 * integrity is its git history.
 * <p>
 * {@link #create(IntFunction)} writes only when no file of that {@code plan_id} exists — the absent check under the
 * epic lock, never an exclusive create — and assigns the row's {@code position} itself, one past the greatest position
 * of the epic's readable rows. {@link #replace(EpicQueueRow)} is the row-local read-modify-write: it writes that one
 * row only, so a re-order that rewrites every row stays crash-resumable row by row. {@link #read(String)} and
 * {@link #list()} take no lock; {@code list()} names an unreadable file while the other rows stay readable and reports
 * two rows that share a position, refusing neither. The file name is {@code <plan_id>.json}; a temporary file of a
 * write ({@code <name>.tmp.<id>}) is never a row, because the plan-id grammar has no dot, and {@code list()} ignores
 * it.
 *
 * @since 0.1
 */
public final class EpicQueueStore {

    /** The name of the queue directory below the epic's ledger directory. */
    public static final String DIRECTORY_NAME = "queue";

    /** The suffix of a row file; the plan-id grammar has no dot, so a temporary file name is never a row. */
    public static final String FILE_SUFFIX = ".json";

    private final Path directory;
    private final LockKey epicLock;
    private final LockManager lockManager;

    /**
     * @param ledgerDirectory the epic's ledger directory, {@code epics/<epic_id>/} of the shared epic worktree
     * @param epicLock        the epic's lock key
     * @param lockManager     the lock manager of the runtime
     * @throws IllegalArgumentException if the key is not an epic lock
     */
    public EpicQueueStore(Path ledgerDirectory, LockKey epicLock, LockManager lockManager) {
        Objects.requireNonNull(ledgerDirectory, "ledgerDirectory");
        Objects.requireNonNull(epicLock, "epicLock");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        if (epicLock.level() != LockLevel.EPIC) {
            throw new IllegalArgumentException(
                    "A queue row is guarded by the epic lock: " + epicLock.lockFile());
        }
        this.epicLock = epicLock;
        this.directory = ledgerDirectory.resolve(DIRECTORY_NAME).toAbsolutePath().normalize();
    }

    /**
     * Creates a row when no row of its {@code plan_id} exists, in one transaction on the epic lock. The store assigns
     * the row's position: it passes one past the greatest position of the epic's readable rows to
     * {@code rowAtPosition}, and it writes that position whatever the row the function returns states, so the caller
     * never states a position.
     *
     * @param rowAtPosition builds the row from the position the store assigned
     * @return the row as it was written, with the assigned position
     * @throws IllegalStateException  if a row of that {@code plan_id} already exists, or the epic's positions are
     *                                exhausted; nothing is written then
     * @throws UncheckedIOException   if the directory or the row cannot be written
     * @throws InternalFaultException if the lock of the row must not be acquired by the transaction
     */
    public EpicQueueRow create(IntFunction<EpicQueueRow> rowAtPosition) {
        Objects.requireNonNull(rowAtPosition, "rowAtPosition");
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(epicLock);
            var greatest = greatestPosition();
            if (greatest == Integer.MAX_VALUE) {
                throw new IllegalStateException("The epic's positions are exhausted: " + directory);
            }
            var position = greatest + 1;
            var row = Objects.requireNonNull(rowAtPosition.apply(position), "row");
            var placed = row.withPosition(position, row.updatedAt());
            var file = fileOf(placed.planId());
            if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalStateException("The queue row already exists: " + file);
            }
            if (greatestPosition() != greatest) {
                throw new IllegalStateException("The queue changed while the row was built: " + directory);
            }
            ensureDirectory();
            new AtomicStoreFile(file, epicLock).write(transaction, EpicQueueRowCodec.write(placed));
            return placed;
        }
    }

    /**
     * The greatest position of the epic's readable rows, or {@code -1} for an empty queue.
     *
     * @return the greatest position
     */
    private int greatestPosition() {
        return list().rows().stream().mapToInt(EpicQueueRow::position).max().orElse(-1);
    }

    /**
     * Replaces one existing row in one transaction on the epic lock, and writes that one row only. The row's identity
     * is immutable: a row whose {@code plan_id} differs from the stored one is refused.
     *
     * @param row the row to write
     * @throws StoreRefusal             if the row is absent or unreadable
     * @throws IllegalArgumentException if the stored row declares another {@code plan_id} than the one written
     * @throws UncheckedIOException     if the row cannot be read or written
     * @throws InternalFaultException   if the lock of the row must not be acquired by the transaction
     */
    public void replace(EpicQueueRow row) {
        Objects.requireNonNull(row, "row");
        var file = fileOf(row.planId());
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(epicLock);
            var storeFile = new AtomicStoreFile(file, epicLock);
            var document = storeFile.read(transaction)
                    .orElseThrow(() -> StoreRefusal.absent(file, EpicQueueRow.FORMAT_VERSION));
            var current = EpicQueueRowCodec.read(file, document);
            if (!current.planId().equals(row.planId())) {
                throw new IllegalArgumentException(
                        "The plan_id of a stored row cannot change: %s, not %s".formatted(current.planId(),
                                row.planId()));
            }
            ensureDirectory();
            storeFile.write(transaction, EpicQueueRowCodec.write(row));
        }
    }

    /**
     * Changes one row under one hold of the epic lock: the row is read, changed and written in one transaction, so a
     * write of another holder of the lock is never lost between the read and the write. The change runs under the lock,
     * so it may read this queue and write another store the epic lock guards. A change that answers an equal row writes
     * nothing.
     *
     * @param planId the row's plan id
     * @param change answers the row to write from the stored one; it keeps the {@code plan_id}
     * @return the row as it is stored afterwards; empty, without a call of the change, if it does not exist
     * @throws StoreRefusal             if the row is unreadable
     * @throws IllegalArgumentException if the change answers another {@code plan_id}
     * @throws UncheckedIOException     if the row cannot be read or written
     * @throws InternalFaultException   if the lock of the row must not be acquired by the transaction
     */
    public Optional<EpicQueueRow> update(String planId, UnaryOperator<EpicQueueRow> change) {
        Objects.requireNonNull(change, "change");
        var file = fileOf(planId);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(epicLock);
            var storeFile = new AtomicStoreFile(file, epicLock);
            var document = storeFile.read(transaction);
            if (document.isEmpty()) {
                return Optional.empty();
            }
            var current = decoded(file, document.get());
            var changed = Objects.requireNonNull(change.apply(current), "changed row");
            if (!changed.planId().equals(planId)) {
                throw new IllegalArgumentException("The plan_id of a stored row cannot change: %s, not %s"
                        .formatted(planId, changed.planId()));
            }
            if (!changed.equals(current)) {
                storeFile.write(transaction, EpicQueueRowCodec.write(changed));
            }
            return Optional.of(changed);
        }
    }

    /**
     * Reads one row without a lock. A row is readable only if the {@code plan_id} it states is the id its file name
     * carries.
     *
     * @param planId the row's plan id
     * @return the row; empty if it does not exist
     * @throws StoreRefusal         if the row exists but does not have the one shape of a queue row, or states another
     *                              {@code plan_id} than the one of its file name
     * @throws UncheckedIOException if the row exists and cannot be read
     */
    public Optional<EpicQueueRow> read(String planId) {
        var file = fileOf(planId);
        return StoreSnapshot.read(file).content().map(document -> decoded(file, document));
    }

    /**
     * Lists the rows without a lock: every file {@code <plan_id>.json} of {@code queue/} whose name is a plan id. A
     * temporary file of a write and every other name is not a row. An unreadable row is named and the other rows stay
     * readable; a path under a row's name that is no file, a directory or a symbolic link, is such a row and never
     * read; two rows that share a {@code position} are reported and neither is refused.
     *
     * @return the rows sorted by plan id, the unreadable files sorted, and the positions more than one row states
     * @throws UncheckedIOException if the directory exists and cannot be listed, or a row exists and cannot be read
     */
    public Listing list() {
        var rows = new ArrayList<EpicQueueRow>();
        var unreadable = new ArrayList<Path>();
        for (var path : rowPaths()) {
            if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                readInto(path, rows, unreadable);
            } else if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
                unreadable.add(path);
            }
        }
        rows.sort(Comparator.comparing(EpicQueueRow::planId));
        unreadable.sort(Comparator.naturalOrder());
        return new Listing(rows, unreadable, duplicatePositions(rows));
    }

    private static void readInto(Path file, List<EpicQueueRow> rows, List<Path> unreadable) {
        var document = StoreSnapshot.read(file).content();
        if (document.isEmpty()) {
            return;
        }
        try {
            rows.add(decoded(file, document.get()));
        } catch (StoreRefusal _) {
            unreadable.add(file);
        }
    }

    private void ensureDirectory() {
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            throw new UncheckedIOException("Queue directory cannot be created: " + directory, e);
        }
    }

    /** @return every path of the directory that has the name of a row, a file or not, sorted */
    private List<Path> rowPaths() {
        var paths = new ArrayList<Path>();
        try (var entries = Files.list(directory)) {
            entries.filter(entry -> planIdOf(entry).isPresent()).forEach(paths::add);
        } catch (NoSuchFileException _) {
            return paths;
        } catch (IOException e) {
            throw new UncheckedIOException("Queue rows cannot be listed: " + directory, e);
        }
        paths.sort(Comparator.naturalOrder());
        return paths;
    }

    private static Optional<String> planIdOf(Path file) {
        var name = file.getFileName().toString();
        if (!name.endsWith(FILE_SUFFIX)) {
            return Optional.empty();
        }
        var planId = name.substring(0, name.length() - FILE_SUFFIX.length());
        return EpicQueueRow.PLAN_ID.matcher(planId).matches() ? Optional.of(planId) : Optional.empty();
    }

    /**
     * Decodes a row and refuses one that states another {@code plan_id} than the one of its file name: the file name is
     * the row's key, so a document under another name is not the row the name addresses.
     */
    private static EpicQueueRow decoded(Path file, byte[] document) {
        var row = EpicQueueRowCodec.read(file, document);
        var planId = planIdOf(file).orElseThrow();
        if (!row.planId().equals(planId)) {
            throw StoreRefusal.unreadable(file, EpicQueueRow.FORMAT_VERSION,
                    "'plan_id' is '%s', not the '%s' of the file name".formatted(row.planId(), planId), null);
        }
        return row;
    }

    private static List<Integer> duplicatePositions(List<EpicQueueRow> rows) {
        Map<Integer, Long> counts = rows.stream()
                .collect(Collectors.groupingBy(EpicQueueRow::position, TreeMap::new, Collectors.counting()));
        return counts.entrySet().stream().filter(entry -> entry.getValue() > 1).map(Map.Entry::getKey).toList();
    }

    private Path fileOf(String planId) {
        Objects.requireNonNull(planId, "planId");
        if (!EpicQueueRow.PLAN_ID.matcher(planId).matches()) {
            throw new IllegalArgumentException("'plan_id' is not a plan id: " + planId);
        }
        return directory.resolve(planId + FILE_SUFFIX);
    }

    /**
     * What the lock-free listing reports beside the rows.
     *
     * @param rows               the readable rows, sorted by plan id
     * @param unreadable         the paths under a row's name that are not readable as a row, sorted
     * @param duplicatePositions the positions more than one row states, ascending
     * @since 0.1
     */
    public record Listing(List<EpicQueueRow> rows, List<Path> unreadable, List<Integer> duplicatePositions) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public Listing {
            rows = List.copyOf(Objects.requireNonNull(rows, "rows"));
            unreadable = List.copyOf(Objects.requireNonNull(unreadable, "unreadable"));
            duplicatePositions = List.copyOf(Objects.requireNonNull(duplicatePositions, "duplicatePositions"));
        }
    }
}
