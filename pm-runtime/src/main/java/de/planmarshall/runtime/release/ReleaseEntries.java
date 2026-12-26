/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.release;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.spi.EntryChatEndPort;
import de.planmarshall.core.spi.EntryTaskEndPort;
import de.planmarshall.core.spi.SetupRunEndPort;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.ReleaseRecord;
import de.planmarshall.core.store.ReleaseRecord.Ending;
import de.planmarshall.core.store.ReleaseRecord.Kind;
import de.planmarshall.core.store.ScopeTransaction;

/**
 * The ends of a released project's pending entries and of its running onboarding or setup (PM-MIG-5; Credentials
 * &amp; Enrolment § Releasing Ends Work as the Operator Ends It, step 5).
 * <p>
 * An entry is ended before it is deleted: a chat about it that is still open first, so its transcript is complete and
 * no reply writes into a directory that goes, then its open tasks, withdrawn. The chat and the tasks end before the
 * workspace lock is taken, because stopping a reply takes its time. Under the lock the entry is verified and the chat
 * is asked for once more, so one opened in between is ended as well; the entry's stores then go in one transaction of
 * the workspace and its directory, the sources in it, right after the commit. A task offered in between is withdrawn
 * after the deletion. An entry whose chat cannot be ended, or whose stores were edited outside a transaction, is kept
 * whole and named.
 *
 * @since 0.1
 */
public final class ReleaseEntries {

    /** The reason of an entry kept because a store of it was edited outside a transaction. */
    public static final String NOT_VERIFIED = "the pending entry does not verify";

    private static final String SETUP_RUN = "setup_run";

    private final JournalScope workspace;
    private final LockManager lockManager;
    private final AuditSink auditSink;
    private final Clock clock;
    private final EntryChatEndPort chats;
    private final EntryTaskEndPort tasks;
    private final SetupRunEndPort runs;

    /**
     * @param workspace   the workspace scope of the project
     * @param lockManager the lock manager of the runtime
     * @param auditSink   the audit sink of the workspace's transactions
     * @param clock       the clock of the ends
     * @param chats       the engine's end of a chat about an entry
     * @param tasks       the engine's withdrawal of an entry's tasks
     * @param runs        the engine's end of an onboarding or setup run
     */
    public ReleaseEntries(JournalScope workspace, LockManager lockManager, AuditSink auditSink, Clock clock,
            EntryChatEndPort chats, EntryTaskEndPort tasks, SetupRunEndPort runs) {
        this.workspace = Objects.requireNonNull(workspace, "workspace");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.chats = Objects.requireNonNull(chats, "chats");
        this.tasks = Objects.requireNonNull(tasks, "tasks");
        this.runs = Objects.requireNonNull(runs, "runs");
    }

    /** @return the pending entries of the project, an entry whose deletion stopped halfway among them */
    List<Ending> pending() {
        return new PendingEntryStore(workspace).entryIds().stream()
                .map(entryId -> new Ending(Kind.ENTRY, entryId.value())).toList();
    }

    /**
     * Ends an entry and deletes it. One that is gone already has no store left to delete, but a task offered before its
     * deletion can still be open and is withdrawn.
     *
     * @param id an entry of the project
     * @return the entry and why it is kept; empty when it is gone
     */
    Optional<NotEnded> endEntry(String id) {
        return NotEnded.after(Kind.ENTRY.wireName(), id, () -> {
            var entryId = new EntryId(id);
            var kept = endAndDelete(new PendingEntryStore(workspace), entryId);
            if (kept.isEmpty()) {
                tasks.endEntry(entryId, clock.instant());
            }
            return kept;
        });
    }

    /**
     * Ends the onboarding or setup of the project that began before its release.
     *
     * @param projectId the released project
     * @param release   the operator's act
     * @return the run and why it goes on; empty when none runs any more
     */
    Optional<NotEnded> endRun(String projectId, ReleaseRecord release) {
        var request = new SetupRunEndPort.EndRequest(projectId, release.releasedAt(), release.reason());
        return NotEnded.after(SETUP_RUN, projectId, () -> switch (runs.end(request)) {
            case SetupRunEndPort.EndResult.Ended _ -> Optional.empty();
            case SetupRunEndPort.EndResult.Refused(String why) -> Optional.of(why);
        });
    }

    /** @return why the entry is kept; empty when it is gone */
    private Optional<String> endAndDelete(PendingEntryStore entries, EntryId entryId) {
        var openChat = endChat(entryId);
        if (openChat.isPresent()) {
            return openChat;
        }
        tasks.endEntry(entryId, clock.instant());
        try (var lock = lockManager.openTransaction()) {
            lock.acquire(workspace.lockKey());
            if (entries.verify(lock, entryId, auditSink) instanceof PendingEntryStore.Integrity.Tampered) {
                return Optional.of(NOT_VERIFIED);
            }
            var reopened = endChat(entryId);
            if (reopened.isPresent()) {
                return reopened;
            }
            var transaction = ScopeTransaction.open(lock, workspace, auditSink, clock);
            if (entries.remove(transaction, entryId)) {
                transaction.commit();
            }
            entries.discard(entryId);
            return Optional.empty();
        }
    }

    private Optional<String> endChat(EntryId entryId) {
        return switch (chats.end(new EntryChatEndPort.EndRequest(entryId, EntryChatEndPort.Event.RELEASE))) {
            case EntryChatEndPort.EndResult.Ended _ -> Optional.empty();
            case EntryChatEndPort.EndResult.Refused(String reason) -> Optional.of(reason);
        };
    }
}
