/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.start;

import java.time.Clock;
import java.util.Objects;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.spi.EntryChatEndPort;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.ScopeTransaction;

/**
 * The abandonment of a pending entry ({@code start.abandoned}; State Catalogue § Starting a Plan): the entry is deleted
 * with its sources and its transcript. A chat about the entry that is still open is ended first, through
 * {@link EntryChatEndPort} with the event {@code ABANDONMENT}, so the transcript that goes with the entry is complete
 * and no reply writes into a directory that is being deleted; a chat that cannot be ended keeps the entry whole.
 * <p>
 * The entry's stores are deleted in one transaction of the workspace, and its directory, the transcript in it, right
 * after the commit and under the same lock ({@link PendingEntryStore#remove}, {@link PendingEntryStore#discard}).
 *
 * @since 0.1
 */
public final class EntryAbandonment {

    private final JournalScope workspace;
    private final LockManager lockManager;
    private final AuditSink auditSink;
    private final Clock clock;
    private final EntryChatEndPort chatEnd;

    /**
     * What the abandonment did.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits Deleted, Kept {
    }

    /**
     * The entry is gone, with its sources and its transcript.
     *
     * @param existed whether the entry's record existed when it was deleted
     * @since 0.1
     */
    public record Deleted(boolean existed) implements Outcome {
    }

    /**
     * The entry is kept whole, because its chat could not be ended.
     *
     * @param reason why the chat is still open
     * @since 0.1
     */
    public record Kept(String reason) implements Outcome {

        /** @throws NullPointerException if the reason is {@code null} */
        public Kept {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * @param workspace   the workspace scope of the entry's project
     * @param lockManager the lock manager of the runtime
     * @param auditSink   the audit sink of the workspace's transactions
     * @param clock       the clock of the transaction
     * @param chatEnd     the port that ends a chat about the entry
     */
    public EntryAbandonment(JournalScope workspace, LockManager lockManager, AuditSink auditSink, Clock clock,
            EntryChatEndPort chatEnd) {
        this.workspace = Objects.requireNonNull(workspace, "workspace");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.chatEnd = Objects.requireNonNull(chatEnd, "chatEnd");
    }

    /**
     * Abandons an entry.
     *
     * @param entryId the entry
     * @return whether the entry was deleted or kept
     */
    public Outcome abandon(EntryId entryId) {
        Objects.requireNonNull(entryId, "entryId");
        var ended = chatEnd.end(new EntryChatEndPort.EndRequest(entryId, EntryChatEndPort.Event.ABANDONMENT));
        if (ended instanceof EntryChatEndPort.EndResult.Refused(String reason)) {
            return new Kept(reason);
        }
        var entries = new PendingEntryStore(workspace);
        try (var lock = lockManager.openTransaction()) {
            lock.acquire(workspace.lockKey());
            var transaction = ScopeTransaction.open(lock, workspace, auditSink, clock);
            var existed = entries.remove(transaction, entryId);
            if (existed) {
                transaction.commit();
            }
            entries.discard(entryId);
            return new Deleted(existed);
        }
    }
}
