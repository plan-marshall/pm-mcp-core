/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.queue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.LockLevel;

/**
 * The activity journal of one queue task (Store Schemas § Activity Journal):
 * {@code plans/<plan_id>/tasks/activity/<queue_task_id>.jsonl}, and the same below {@code epics/<epic_id>/},
 * {@code workspace/} and the machine scope.
 * <p>
 * The journal is append-only. The runtime appends each entry as its line arrives, under the journal's own leaf lock,
 * whose OS lock the manager takes on the sibling {@code <queue_task_id>.jsonl.lock}, outside the scope's transaction
 * journal and digest sidecar, like a job log. A torn last line is
 * ignored by a reader and repaired by the next writer. {@code seq} is never reused, so a client's cursor stays valid.
 * A journal holds at most the compiled bound of 5000 entries; an append beyond it rewrites the journal without its
 * oldest {@code text} entries, never a server entry, under the same lock. A journal of more than the bound in server
 * entries alone keeps them: the bound bounds what is cut, and a server entry is never cut.
 *
 * @since 0.1
 */
public final class ActivityJournal {

    /** The compiled bound of the entries of one journal. */
    public static final int MAX_ENTRIES = 5000;

    /** The directory of the journal of a scope, relative to the home of the scope. */
    public static final String DIRECTORY_NAME = "tasks/activity";

    /** The label of an entry in a refusal. */
    private static final String ENTRY_LABEL = "entry";

    private static final Pattern SCOPE_ID = Pattern.compile("[a-z0-9][a-z0-9-]{1,62}[a-z0-9]");
    private static final byte NEWLINE = '\n';

    private final Path directory;
    private final LockManager lockManager;
    private final int maxEntries;

    /**
     * @param directory   the {@code tasks/activity/} directory of the scope
     * @param lockManager the lock manager of the runtime
     */
    public ActivityJournal(Path directory, LockManager lockManager) {
        this(directory, lockManager, MAX_ENTRIES);
    }

    /**
     * @param directory   the {@code tasks/activity/} directory of the scope
     * @param lockManager the lock manager of the runtime
     * @param maxEntries  the compiled bound of the journal's entries
     */
    ActivityJournal(Path directory, LockManager lockManager, int maxEntries) {
        this.directory = Objects.requireNonNull(directory, "directory").toAbsolutePath().normalize();
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        if (maxEntries < 1) {
            throw new IllegalArgumentException("The bound of a journal counts from 1: " + maxEntries);
        }
        this.maxEntries = maxEntries;
    }

    /**
     * @param base        the base directory of the runtime
     * @param projectId   the project, or {@code null} for the machine scope
     * @param scope       the scope of the task
     * @param lockManager the lock manager of the runtime
     * @return the activity journal of the scope
     * @throws IllegalArgumentException if the project id or the scope id is not an identifier, or the scope needs a
     *                                  project and none is given
     */
    public static ActivityJournal ofScope(Path base, String projectId, QueueTaskRecord.Scope scope,
            LockManager lockManager) {
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(scope, "scope");
        var canonical = base.toAbsolutePath().normalize();
        return switch (scope.type()) {
            case PLAN -> project(canonical, projectId, "plans", scope.id(), lockManager);
            case EPIC -> project(canonical, projectId, "epics", scope.id(), lockManager);
            case WORKSPACE -> project(canonical, projectId, "workspace", null, lockManager);
            case MACHINE -> new ActivityJournal(canonical.resolve("machine").resolve(DIRECTORY_NAME), lockManager);
        };
    }

    private static ActivityJournal project(Path base, @Nullable String projectId, @Nullable String home,
            @Nullable String id, LockManager lockManager) {
        if (projectId == null || !SCOPE_ID.matcher(projectId).matches()) {
            throw new IllegalArgumentException("A task of the scope needs a valid project id: " + projectId);
        }
        var root = LockKey.projectStore(base, projectId);
        if (home != null) {
            root = root.resolve(home);
            if (id != null) {
                if (!SCOPE_ID.matcher(id).matches()) {
                    throw new IllegalArgumentException("Not a valid scope id: " + id);
                }
                root = root.resolve(id);
            }
        }
        return new ActivityJournal(root.resolve(DIRECTORY_NAME), lockManager);
    }

    /** @return the journal directory, absolute and normalized */
    public Path directory() {
        return directory;
    }

    /**
     * @param queueTaskId the task
     * @return the journal file of the task, absolute and normalized
     */
    public Path journalPath(String queueTaskId) {
        var id = QueueTaskId.parse(queueTaskId)
                .orElseThrow(() -> new IllegalArgumentException("Not a queue task id: " + queueTaskId));
        return directory.resolve(id.value() + ".jsonl");
    }

    /**
     * Appends one entry under the journal's leaf lock. Its {@code seq} must be one above the last entry ever written.
     *
     * @param queueTaskId the task whose journal receives the entry
     * @param entry       the entry
     * @throws IllegalArgumentException if the sequence is not the next one; nothing was written then
     * @throws java.io.UncheckedIOException if the journal cannot be read or written
     */
    public void append(String queueTaskId, ActivityEntry entry) {
        Objects.requireNonNull(entry, ENTRY_LABEL);
        appendNext(queueTaskId, expected -> {
            if (entry.seq() != expected) {
                throw new IllegalArgumentException(
                        "The next entry of the journal has the seq %d, not %d".formatted(expected, entry.seq()));
            }
            return entry;
        });
    }

    /**
     * Appends one entry whose sequence the journal assigns under its leaf lock: the entry builder receives the sequence
     * one above the last entry ever written, so two concurrent appends cannot compute the same sequence.
     *
     * @param queueTaskId the task whose journal receives the entry
     * @param entry       builds the entry from its assigned sequence
     * @throws java.io.UncheckedIOException if the journal cannot be read or written
     */
    public void appendNext(String queueTaskId, IntFunction<ActivityEntry> entry) {
        appendNext(queueTaskId, entry, entries -> {
        }, _ -> {
        });
    }

    /**
     * Appends one entry whose sequence the journal assigns under its leaf lock and hands the attempt's entries, the new
     * one included, to an observer inside that lock — the transaction that appends the entry, where Model Work § A
     * Worker Off Track evaluates the off-track signals. The observer runs before the write: a throwing observer writes
     * nothing.
     *
     * @param queueTaskId the task whose journal receives the entry
     * @param entry       builds the entry from its assigned sequence
     * @param observer    reads the entries of the journal as they stand with the new one
     * @throws java.io.UncheckedIOException if the journal cannot be read or written
     */
    public void appendNext(String queueTaskId, IntFunction<ActivityEntry> entry,
            Consumer<List<ActivityEntry>> observer) {
        appendNext(queueTaskId, entry, observer, _ -> {
        });
    }

    /**
     * Appends one entry as {@link #appendNext(String, IntFunction, Consumer)}, and calls the commit signal once the
     * write has succeeded, before the transaction releases its locks: a lock cleanup that fails after the write does
     * not undo the signal, so a retry resumes behind the written entry. When the journal is over its bound, a
     * compaction rewrite can drop a text entry that the kept entries no longer hold, so the signal reports the write's
     * result and not that every written entry survives the bound.
     *
     * @param queueTaskId  the task whose journal receives the entry
     * @param entry        builds the entry from its assigned sequence
     * @param observer     reads the entries of the journal as they stand with the new one
     * @param onCommitted  receives the entry the write attempted to hold, before lock cleanup
     * @throws java.io.UncheckedIOException if the journal cannot be read or written
     */
    public void appendNext(String queueTaskId, IntFunction<ActivityEntry> entry,
            Consumer<List<ActivityEntry>> observer, Consumer<ActivityEntry> onCommitted) {
        var file = journalPath(queueTaskId);
        Objects.requireNonNull(entry, ENTRY_LABEL);
        Objects.requireNonNull(observer, "observer");
        Objects.requireNonNull(onCommitted, "onCommitted");
        try {
            Files.createDirectories(file.getParent());
        } catch (IOException e) {
            throw new UncheckedIOException("Activity journal directory cannot be created: " + file.getParent(), e);
        }
        var key = new LockKey(LockLevel.LEAF, file, queueTaskId);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(key);
            var current = Files.exists(file) ? read(file) : List.<ActivityEntry>of();
            var expected = current.isEmpty() ? 1 : current.getLast().seq() + 1;
            var built = Objects.requireNonNull(entry.apply(expected), ENTRY_LABEL);
            if (built.seq() != expected) {
                throw new IllegalArgumentException(
                        "The next entry of the journal has the seq %d, not %d".formatted(expected, built.seq()));
            }
            built = SecretRedactor.redact(built);
            built = fit(built);
            var entries = new ArrayList<>(current);
            entries.add(built);
            observer.accept(List.copyOf(entries));
            truncateTornTail(file);
            if (entries.size() > maxEntries) {
                rewrite(file, compact(entries));
            } else {
                appendLine(file, ActivityEntryCodec.write(built));
            }
            onCommitted.accept(built);
        } catch (IOException e) {
            throw new UncheckedIOException("Activity journal cannot be written: " + file, e);
        }
    }

    /**
     * The lock of a journal is a sibling file, not the journal itself: a bounded journal is replaced by an atomic
     * rename, which replaces the inode, and a lock on the old inode would exclude nobody
     * (link:../../adr/core-queue/006-the-journal-lock-is-a-sibling-file.adoc[ADR 006]).
     * <p>
     * The journal's leaf key names the journal, so the lock manager takes the OS lock on exactly this sibling
     * (link:../../adr/core-store/068-leaf-key-os-lock-on-a-sidecar.adoc[ADR core-store/068]); this method is the one
     * place that spells it, for the cleanup of {@link #delete(String)}.
     */
    private static Path lockFile(Path journal) {
        return journal.resolveSibling(journal.getFileName() + ".lock");
    }

    /**
     * Reads the complete lines of a task's journal without a lock. A torn last line is ignored.
     *
     * @param queueTaskId the task
     * @return the entries, in sequence order
     * @throws java.io.UncheckedIOException if the journal exists and cannot be read
     */
    public List<ActivityEntry> entries(String queueTaskId) {
        var file = journalPath(queueTaskId);
        try {
            return Files.exists(file) ? read(file) : List.of();
        } catch (IOException e) {
            throw new UncheckedIOException("Activity journal cannot be read: " + file, e);
        }
    }

    /**
     * Copies one task's journal into the archive of a plan, so the activity is kept with the plan it belongs to
     * (Store Schemas § Activity Journal: kept with the plan).
     *
     * @param queueTaskId     the task whose journal is archived
     * @param targetDirectory the directory that receives the journal
     * @return the archived file, or empty when the task has no journal
     * @throws java.io.UncheckedIOException if the copy fails
     */
    public Optional<Path> archiveInto(String queueTaskId, Path targetDirectory) {
        var file = journalPath(queueTaskId);
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        var target = Objects.requireNonNull(targetDirectory, "targetDirectory")
                .toAbsolutePath().normalize().resolve(file.getFileName());
        var key = new LockKey(LockLevel.LEAF, file, queueTaskId);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(key);
            Files.createDirectories(target.getParent());
            Files.copy(file, target, StandardCopyOption.REPLACE_EXISTING);
            return Optional.of(target);
        } catch (IOException e) {
            throw new UncheckedIOException("Activity journal cannot be archived: " + file, e);
        }
    }

    /**
     * Deletes one task's journal and its lock with the plan it belongs to.
     * <p>
     * Deleting a journal is an act of the one runtime. The transaction holds the leaf key while it unlinks the journal
     * and the sidecar, so on POSIX the unlinked sidecar's OS lock lies on a file no path names any more, and a second
     * runtime that created the sidecar again would take a lock on a different inode; the runtime singleton lock
     * ({@code RuntimeLock}) is what excludes that second runtime (ADR {@code core-store/068}).
     *
     * @param queueTaskId the task whose journal is deleted
     * @throws java.io.UncheckedIOException if a file exists and cannot be deleted
     */
    public void delete(String queueTaskId) {
        var file = journalPath(queueTaskId);
        if (!Files.exists(file) && !Files.exists(lockFile(file))) {
            return;
        }
        var key = new LockKey(LockLevel.LEAF, file, queueTaskId);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(key);
            Files.deleteIfExists(file);
            Files.deleteIfExists(lockFile(file));
        } catch (IOException e) {
            throw new UncheckedIOException("Activity journal cannot be deleted: " + file, e);
        }
    }

    /**
     * Refits an entry after redaction, which can lengthen a value ({@code [redacted]} is longer than a four-character
     * secret). The bound is the entry's own: a text entry is cut to the compiled bound and marked truncated, and a tool
     * or link target is cut to its maximum. Without this a masked line at the bound would be refused by the entry's
     * constructor and wedge the writer.
     */
    private static ActivityEntry fit(ActivityEntry entry) {
        var fitted = entry;
        if (entry.text() != null && entry.text().codePointCount(0, entry.text().length())
                > ActivityEntry.TEXT_BOUND) {
            fitted = fitted.withText(entry.text().substring(0,
                    entry.text().offsetByCodePoints(0, ActivityEntry.TEXT_BOUND))).withTruncated(true);
        }
        if (entry.tool() != null && entry.tool().target() != null && entry.tool().target().length() > 1000) {
            fitted = fitted.withTool(new ActivityEntry.Tool(entry.tool().name(),
                    entry.tool().target().substring(0, 1000)));
        }
        if (entry.link() != null && entry.link().target() != null && entry.link().target().length() > 128) {
            fitted = fitted.withLink(new ActivityEntry.Link(entry.link().rel(),
                    entry.link().target().substring(0, 128)));
        }
        return fitted;
    }

    private static List<ActivityEntry> read(Path file) throws IOException {
        var bytes = Files.readAllBytes(file);
        var entries = new ArrayList<ActivityEntry>();
        var start = 0;
        for (var index = 0; index < bytes.length; index++) {
            if (bytes[index] == NEWLINE) {
                entries.add(ActivityEntryCodec.read(file, Arrays.copyOfRange(bytes, start, index)));
                start = index + 1;
            }
        }
        return entries;
    }

    private List<ActivityEntry> compact(List<ActivityEntry> entries) {
        var excess = entries.size() - maxEntries;
        var kept = new ArrayList<ActivityEntry>();
        for (var entry : entries) {
            if (excess > 0 && entry.kind() == ActivityEntry.Kind.TEXT) {
                excess--;
            } else {
                kept.add(entry);
            }
        }
        return kept;
    }

    /**
     * Cuts a torn last line, so the next append starts at a line boundary. The reader ignores such a tail already; this
     * is the repair the specification gives the next writer.
     */
    private static void truncateTornTail(Path file) throws IOException {
        if (!Files.exists(file)) {
            return;
        }
        var bytes = Files.readAllBytes(file);
        for (var index = bytes.length - 1; index >= 0; index--) {
            if (bytes[index] == NEWLINE) {
                if (index + 1 < bytes.length) {
                    truncateTo(file, (long) index + 1);
                }
                return;
            }
        }
        if (bytes.length > 0) {
            truncateTo(file, 0);
        }
    }

    private static void truncateTo(Path file, long size) throws IOException {
        try (var channel = FileChannel.open(file, StandardOpenOption.WRITE)) {
            channel.truncate(size);
        }
    }

    private static void appendLine(Path file, byte[] entry) throws IOException {
        Files.write(file, block(entry), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    /**
     * Replaces the journal by an atomic write-and-rename beside it, so a reader sees the old journal or the new one and
     * a stop mid-write loses neither.
     */
    private static void rewrite(Path file, List<ActivityEntry> entries) throws IOException {
        var out = new ByteArrayOutputStream();
        for (var entry : entries) {
            out.writeBytes(block(ActivityEntryCodec.write(entry)));
        }
        var temporary = file.resolveSibling(file.getFileName() + ".tmp." + UUID.randomUUID());
        try {
            Files.write(temporary, out.toByteArray(), StandardOpenOption.CREATE_NEW);
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static byte[] block(byte[] entry) {
        var block = Arrays.copyOf(entry, entry.length + 1);
        block[entry.length] = NEWLINE;
        return block;
    }
}
