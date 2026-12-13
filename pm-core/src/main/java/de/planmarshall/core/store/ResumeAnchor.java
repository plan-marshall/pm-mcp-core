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

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.EpicQueueRow.Partition;
import de.planmarshall.core.store.EpicQueueRow.Status;

/**
 * The rendering of {@code resume_anchor.md} (Model Work Specification, The Epic's Ledger): the human- and clone-readable
 * queue overview and resumption summary, derived from the epic's queue rows and header and never a second store.
 * <p>
 * The anchor holds the sections the specification states: the rows by partition and status, the held rows with their
 * reason, the prerequisites, and the last landing the rows record. It is rendered from the queue rows the caller's
 * {@link EpicQueueStore} lists and the header {@link EpicHeaderStore} reads, so a conflict-free change renders the same
 * bytes again.
 * <p>
 * {@link #regenerate()} writes it by atomic replace under the epic lock. It refuses with an explicit diagnostic naming
 * the file when any {@code queue/<plan_id>.json} is unreadable, and writes nothing then: an anchor rendered without a row
 * the queue holds would hide a plan that is in flight.
 *
 * @since 0.1
 */
public final class ResumeAnchor {

    /** The name of the anchor below the epic's ledger directory. */
    public static final String FILE_NAME = "resume_anchor.md";

    /** The heading of the whole anchor. */
    private static final String TITLE = "# Resume anchor";

    private final Path ledgerDirectory;
    private final LockKey epicLock;
    private final LockManager lockManager;

    /**
     * @param ledgerDirectory the epic's ledger directory, {@code epics/<epic_id>/} of the shared epic worktree
     * @param epicLock        the epic's lock key
     * @param lockManager     the lock manager of the runtime
     * @throws IllegalArgumentException if the key is not an epic lock
     */
    public ResumeAnchor(Path ledgerDirectory, LockKey epicLock, LockManager lockManager) {
        this.ledgerDirectory = Objects.requireNonNull(ledgerDirectory, "ledgerDirectory");
        this.epicLock = Objects.requireNonNull(epicLock, "epicLock");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        if (epicLock.level() != LockLevel.EPIC) {
            throw new IllegalArgumentException("The resume anchor is guarded by the epic lock: " + epicLock.lockFile());
        }
    }

    /** @return the anchor file, absolute and normalized */
    public Path file() {
        return ledgerDirectory.resolve(FILE_NAME).toAbsolutePath().normalize();
    }

    /**
     * Renders the anchor from the queue rows and the header, and writes nothing.
     *
     * @return the anchor as Markdown, UTF-8 encoded
     * @throws StoreRefusal         if a queue row is unreadable; the refusal names the row file
     * @throws java.io.UncheckedIOException if the queue or the header cannot be read
     */
    public byte[] render() {
        var queue = new EpicQueueStore(ledgerDirectory, epicLock, lockManager).list();
        if (!queue.unreadable().isEmpty()) {
            var row = queue.unreadable().getFirst();
            throw StoreRefusal.unreadable(row, EpicQueueRow.FORMAT_VERSION,
                    "the resume anchor refuses an unreadable queue row: " + row, null);
        }
        var header = header();
        var text = new StringBuilder();
        text.append(TITLE);
        header.map(EpicHeader::title).ifPresent(title -> text.append(": ").append(title));
        text.append("\n\n");
        appendRows(text, queue.rows());
        appendHeld(text, queue.rows());
        appendPrerequisites(text, queue.rows());
        appendLastLanding(text, queue.rows());
        return text.toString().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Renders the anchor and replaces the file by atomic rename under the epic lock.
     *
     * @throws StoreRefusal           if a queue row is unreadable; nothing is written then
     * @throws java.io.UncheckedIOException if the queue, the header or the file cannot be read or written
     * @throws InternalFaultException if the lock of the epic must not be acquired by the transaction
     */
    public void regenerate() {
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(epicLock);
            var document = render();
            new AtomicStoreFile(file(), epicLock).write(transaction, document);
        }
    }

    private Optional<EpicHeader> header() {
        return new EpicHeaderStore(ledgerDirectory, epicLock, lockManager).read();
    }

    private static void appendRows(StringBuilder text, List<EpicQueueRow> rows) {
        text.append("## The rows by partition and status\n\n");
        Map<Partition, Map<Status, List<EpicQueueRow>>> grouped = new EnumMap<>(Partition.class);
        for (var row : rows) {
            grouped.computeIfAbsent(row.status().partition(), _ -> new EnumMap<>(Status.class))
                    .computeIfAbsent(row.status(), _ -> new ArrayList<>()).add(row);
        }
        for (var partition : Partition.values()) {
            var byStatus = grouped.getOrDefault(partition, Map.of());
            if (byStatus.isEmpty()) {
                continue;
            }
            text.append("### ").append(partition.wireName()).append("\n\n");
            for (var status : Status.values()) {
                var matching = byStatus.getOrDefault(status, List.of());
                if (matching.isEmpty()) {
                    continue;
                }
                text.append("- **").append(status.wireName()).append("** (")
                        .append(matching.size()).append("): ");
                text.append(String.join(", ", matching.stream()
                        .sorted(Comparator.comparing(EpicQueueRow::position))
                        .map(row -> "%s `%s`".formatted(row.planId(), row.ordinal()))
                        .toList()));
                text.append("\n");
            }
            text.append("\n");
        }
    }

    private static void appendHeld(StringBuilder text, List<EpicQueueRow> rows) {
        var held = rows.stream().filter(row -> row.held() != null)
                .sorted(Comparator.comparing(EpicQueueRow::planId)).toList();
        text.append("## The held rows\n\n");
        if (held.isEmpty()) {
            text.append("none\n\n");
            return;
        }
        for (var row : held) {
            text.append("- ").append(row.planId()).append(" — ").append(row.held().reason())
                    .append(" (held at ").append(row.held().at()).append(")\n");
        }
        text.append("\n");
    }

    private static void appendPrerequisites(StringBuilder text, List<EpicQueueRow> rows) {
        var withPrerequisites = rows.stream().filter(row -> !row.prerequisites().isEmpty()).toList();
        text.append("## The prerequisites\n\n");
        if (withPrerequisites.isEmpty()) {
            text.append("none\n\n");
            return;
        }
        for (var row : withPrerequisites) {
            text.append("- ").append(row.planId()).append(" waits on ")
                    .append(String.join(", ", row.prerequisites())).append("\n");
        }
        text.append("\n");
    }

    private static void appendLastLanding(StringBuilder text, List<EpicQueueRow> rows) {
        var lastLanding = rows.stream()
                .filter(row -> row.status() == Status.MERGED || row.status() == Status.COMPLETED)
                .max(Comparator.comparing(EpicQueueRow::updatedAt).thenComparing(EpicQueueRow::planId));
        text.append("## The last landing\n\n");
        if (lastLanding.isEmpty()) {
            text.append("none\n");
            return;
        }
        var row = lastLanding.get();
        text.append("- ").append(row.planId()).append(" — ").append(row.status().wireName())
                .append(" at ").append(row.updatedAt()).append("\n");
    }
}
