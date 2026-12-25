/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.primitive;

import java.time.Clock;
import java.util.List;
import java.util.Objects;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.ChatOrigin;
import de.planmarshall.core.store.JournalRecovery;
import de.planmarshall.core.store.JournalRecovery.InvariantViolation;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PendingEntryRecord;
import de.planmarshall.core.store.PendingEntryRecord.Bootstrap;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.TransactionJournal;
import de.planmarshall.workflow.chat.ChatSubject;
import de.planmarshall.workflow.chat.EndedWorkChat;
import de.planmarshall.workflow.primitive.ChatApplyPrimitive.ApplyResult;

/**
 * The apply path of a chat about ended work (state-catalogue.adoc § Chatting with the Planning Role, Apply paths,
 * <i>Ended work</i>; PM-WF-24): an accepted follow-up opens the start of a new plan in the project. The pending entry
 * is created with the accepted description stored as its first source, {@code description-1.md}, in one transaction
 * of the workspace, the chat and the turn of the accepted proposal recorded as the source's origin, and the result
 * names the entry by its {@code entry_id}. The entry rests at {@code start.sources}, where {@code start.open} leads
 * for it with the outcome {@code follow_up} ({@link StartGate#openFollowUp}).
 * <p>
 * The path writes the workspace's pending entry and nothing else: the archive, the ended plan and the ended epic are
 * never opened for a write. A subject that is no ended work and a description that is out of its bounds or does not
 * name the ended work are refused with the finding of {@link EndedWorkChat#refusal}, and nothing is created.
 *
 * @since 0.1
 */
public final class EndedWorkFollowUp implements ChatApplyPrimitive.ApplyPort {

    private final JournalScope workspace;
    private final LockManager lockManager;
    private final AuditSink auditSink;
    private final Clock clock;

    /**
     * @param workspace   the workspace scope of the project the ended work belongs to
     * @param lockManager the lock manager of the runtime
     * @param auditSink   the audit sink of the workspace's transactions
     * @param clock       the clock of the entry and its source
     */
    public EndedWorkFollowUp(JournalScope workspace, LockManager lockManager, AuditSink auditSink, Clock clock) {
        this.workspace = Objects.requireNonNull(workspace, "workspace");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public ApplyResult apply(ChatSubject subject, String proposalId, String change, ChatOrigin origin) {
        Objects.requireNonNull(proposalId, "proposalId");
        Objects.requireNonNull(origin, "origin");
        var refusal = EndedWorkChat.refusal(subject, change);
        if (refusal.isPresent()) {
            return ApplyResult.refused(refusal.get());
        }
        var entries = new PendingEntryStore(workspace);
        try (var lock = lockManager.openTransaction()) {
            lock.acquire(workspace.lockKey());
            recover(lock);
            var opened = StartSources.entryDescribedBy(entries, change, origin);
            if (opened.isPresent()) {
                return ApplyResult.applied(opened.get().value());
            }
            var transaction = ScopeTransaction.open(lock, workspace, auditSink, clock);
            var now = clock.instant();
            var entryId = entries.allocate(transaction);
            var entry = PendingEntryRecord.builder().entryId(entryId).kind(PendingEntryRecord.Kind.PLAN)
                    .createdAt(now).updatedAt(now)
                    .bootstrap(Bootstrap.builder().state(StartGate.FollowUp.NEXT_STATE).callStack(List.of())
                            .facts("{}").options("{}").build())
                    .build();
            var stored = StartSources.createWithDescription(transaction, entries, entry, change, origin, now);
            if (stored instanceof StartSources.StoreOutcome.Failed failed) {
                return ApplyResult.refused(failed.cause());
            }
            transaction.commit();
            return ApplyResult.applied(entryId.value());
        }
    }

    /**
     * Rolls a write of the workspace that stopped forward before the entries are read: a start the write opened is
     * answered with its description in place, and one it was removing is gone.
     */
    private void recover(LockTransaction lock) {
        if (JournalRecovery.recover(lock, workspace, auditSink) instanceof InvariantViolation violation) {
            throw StoreRefusal.unreadable(workspace.journalFile(), TransactionJournal.FORMAT_VERSION,
                    "the journal of the workspace could not be rolled forward: " + violation.stores(), null);
        }
    }
}
