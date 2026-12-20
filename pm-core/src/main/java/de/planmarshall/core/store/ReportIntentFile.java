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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.JsonlStoreFile.Accepted;
import de.planmarshall.core.store.JsonlStoreFile.Refused;

/**
 * The intent file beside the report journal that owes the reports of a transition which committed while the journal
 * could not be appended ({@code <journal>.report-intent}): one {@code report} event per line, complete with the
 * store-assigned id the writer allocated, so the recovery writes the report the writer had decided under the identity it
 * keeps.
 * <p>
 * The file exists only while a report is owed. The writer writes it durably, by one atomic rename under the leaf lock
 * of the journal, before it appends the journal, and removes it only after the journal holds every line it owes. A stop
 * between the two leaves the intent, and the next append or read act of the journal writes the owed reports once and
 * removes the intent; the start hook that also calls {@code ReportJournal.recoverOwed} is owed outside to
 * {@code plan-marshall-mcp}. A report the journal already holds is not written again, so a removal that failed rewrites
 * nothing: delivery is at least once and the report id is its deduplication key.
 *
 * @param file    the intent file; kept absolute and normalized
 * @param lockKey the key of the lock that guards the journal and its intent
 * @since 0.1
 */
record ReportIntentFile(Path file, LockKey lockKey) {

    /** The suffix that names the intent file beside the journal. */
    static final String SUFFIX = ".report-intent";

    /**
     * Makes the intent path absolute and normalized.
     *
     * @throws NullPointerException if a component is {@code null}
     */
    ReportIntentFile {
        file = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
        Objects.requireNonNull(lockKey, "lockKey");
    }

    /**
     * @param journal the report journal
     * @param lockKey the key of the lock that guards the journal
     * @return the intent file beside the journal, {@code <journal>.report-intent}
     */
    static ReportIntentFile beside(Path journal, LockKey lockKey) {
        Objects.requireNonNull(journal, "journal");
        return new ReportIntentFile(journal.resolveSibling(journal.getFileName() + SUFFIX), lockKey);
    }

    /**
     * @return the owed reports, in their order; empty if the intent file does not exist
     * @throws StoreRefusal         if a line of the intent is unreadable or of another format version
     * @throws UncheckedIOException if the intent file exists and cannot be read
     */
    List<ReportEvent> read() {
        var owed = new ArrayList<ReportEvent>();
        var entries = new JsonlStoreFile(file, lockKey).snapshot()
                .decode(ReportEvent.FORMAT_VERSION, line -> ReportEventCodec.read(file, line));
        for (var entry : entries) {
            if (entry instanceof Refused<ReportEvent> refused) {
                throw refused.refusal();
            }
            var event = ((Accepted<ReportEvent>) entry).value();
            if (event.event() != ReportEvent.Event.REPORT) {
                throw StoreRefusal.unreadable(file, ReportEvent.FORMAT_VERSION,
                        "the intent holds a '%s' event, and it owes report events alone"
                                .formatted(event.event().wireName()), null);
            }
            owed.add(event);
        }
        return List.copyOf(owed);
    }

    /**
     * Writes the owed reports durably, replacing the intent by one atomic rename.
     *
     * @param transaction a transaction that holds the lock of the journal
     * @param owed        the owed reports, in their order
     * @throws UncheckedIOException if the intent cannot be written
     */
    void write(LockTransaction transaction, List<ReportEvent> owed) {
        var block = new ByteArrayOutputStream();
        for (var event : owed) {
            block.writeBytes(ReportEventCodec.write(event));
            block.write('\n');
        }
        new AtomicStoreFile(file, lockKey).write(transaction, block.toByteArray());
    }

    /**
     * Removes the intent once the journal holds every report it owed, and forces its directory to disk.
     *
     * @param transaction a transaction that holds the lock of the journal
     * @throws UncheckedIOException if the intent cannot be deleted
     */
    void clear(LockTransaction transaction) {
        StoreLockGuard.requireHeld(transaction, file, lockKey);
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try {
            Files.delete(file);
            SyncedFiles.forceDirectory(file.getParent());
        } catch (IOException e) {
            throw new UncheckedIOException("The report intent cannot be removed: " + file, e);
        }
    }
}
