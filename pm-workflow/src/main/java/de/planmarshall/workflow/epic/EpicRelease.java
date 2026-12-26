/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.EpicReleasePort;
import de.planmarshall.core.spi.ScopeEnd;
import de.planmarshall.core.spi.WorkerEndPort;
import de.planmarshall.core.spi.WorkerEndPort.EndRequest;
import de.planmarshall.core.store.JournalRecovery;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.TransactionJournal;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.task.TaskProtocol;

/**
 * The end of an epic by the release of its project (PM-MIG-5; State Catalogue § Epic, {@code epic.aborted}): an
 * engine-owned transition from every state of the epic into {@code epic.aborted} with the terminal reason
 * {@value #TERMINAL_REASON}. It is written into the epic's machine store alone. The class takes no resolver of the
 * ledger, no queue-row store and no Git port, so it can touch neither: the ledger stays in
 * {@code .marshall/epics/<epic_id>/}, its rows keep their status and nothing is landed.
 * <p>
 * After the status committed, the epic's open tasks are withdrawn, its workers and jobs are ended with the kind
 * {@link WorkerEndPort#RELEASED}, and {@code epic.ended} is reported once. An epic that ended otherwise is refused and
 * stays as it is; for one that ended {@code released}, what follows the commit is made again.
 *
 * @since 0.1
 */
public final class EpicRelease implements EpicReleasePort {

    /** The audit event of the end. */
    public static final String AUDIT_EVENT = "epic_released";

    /** The terminal reason of a released epic. */
    public static final String TERMINAL_REASON = "released";

    private final Path base;
    private final String projectId;
    private final LockManager locks;
    private final AuditSink audit;
    private final Clock clock;
    private final TaskProtocol protocol;
    private final WorkerEndPort workers;
    private final ReportSink reports;

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @param locks     the lock manager of the runtime
     * @param audit     where the audit record of the end is handed over
     * @param clock     the clock of the end and of the transaction ids
     * @param protocol  the task protocol that withdraws the epic's open tasks
     * @param workers   the runtime's worker end path
     * @param reports   where {@code epic.ended} is reported
     */
    @SuppressWarnings("java:S107") // the act's runtime seams stay explicit collaborators, as in EpicCancel
    public EpicRelease(Path base, String projectId, LockManager locks, AuditSink audit, Clock clock,
            TaskProtocol protocol, WorkerEndPort workers, ReportSink reports) {
        this.base = Objects.requireNonNull(base, "base");
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.locks = Objects.requireNonNull(locks, "locks");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.protocol = Objects.requireNonNull(protocol, "protocol");
        this.workers = Objects.requireNonNull(workers, "workers");
        this.reports = Objects.requireNonNull(reports, "reports");
    }

    /**
     * {@inheritDoc}
     * <p>
     * An epic that ended {@code released} already keeps its status; what follows the commit is made again, because a
     * stop can have cut it off: its tasks are withdrawn, its workers ended, and the end is reported unless the journal
     * has the report.
     *
     * @throws StoreRefusal if the epic's journal cannot be rolled forward or its status cannot be read; nothing was
     *                      written then
     */
    @Override
    public ScopeEnd.Result release(ReleaseRequest request) {
        Objects.requireNonNull(request, "request");
        var epicId = request.epicId();
        var at = clock.instant();
        var scope = JournalScope.epic(base, projectId, epicId);
        var store = new WorkflowStatusStore(scope);
        final boolean repeated;
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            if (JournalRecovery.recover(lock, scope, audit) instanceof JournalRecovery.InvariantViolation violation) {
                throw StoreRefusal.unreadable(scope.journalFile(), TransactionJournal.FORMAT_VERSION,
                        "the journal of the epic %s could not be rolled forward: %s".formatted(epicId,
                                violation.stores()),
                        null);
            }
            var current = store.read().orElse(null);
            if (current == null) {
                return ScopeEnd.Result.refused(ScopeEnd.Cause.UNKNOWN_SCOPE);
            }
            repeated = TERMINAL_REASON.equals(current.terminalReason());
            if (current.terminalReason() != null && !repeated) {
                return ScopeEnd.Result.refused(ScopeEnd.Cause.ALREADY_ENDED);
            }
            if (!repeated) {
                var transaction = ScopeTransaction.open(lock, scope, audit, clock);
                store.write(transaction, EpicTerminal.status(current, EpicTerminal.ABORTED_PHASE,
                        EpicTerminal.ABORTED_STATE, TERMINAL_REASON, at));
                new QuestionLog(scope).cancelOpen(transaction, at);
                transaction.owe(auditEvent(request, at));
                transaction.commit();
            }
        }
        protocol.endEpic(epicId, at);
        workers.end(EndRequest.epic(epicId, WorkerEndPort.RELEASED, at));
        if (!repeated || !reported(epicId)) {
            EpicTerminal.report(reports, projectId, epicId, TERMINAL_REASON);
        }
        return ScopeEnd.Result.ended();
    }

    /** Whether the report of the epic's end is in the journal; a stop behind the commit can have cut it off. */
    private boolean reported(String epicId) {
        var journal = new ReportJournal(base, clock);
        try (var lock = locks.openTransaction()) {
            lock.acquire(journal.lockKey());
            return !journal.recorded(lock, audit, ReportKind.EPIC_ENDED, ReportFrom.epic(projectId, epicId)).isEmpty();
        }
    }

    private static AuditEvent auditEvent(ReleaseRequest request, Instant at) {
        var details = new LinkedHashMap<String, Object>();
        details.put("epic_id", request.epicId());
        details.put("reason", request.reason());
        details.put("terminal_reason", TERMINAL_REASON);
        details.put("channel", request.channel().wireName());
        if (request.deviceId() != null) {
            details.put("device_id", request.deviceId());
        }
        details.put("at", at.toString());
        return AuditEvent.builder()
                .event(AUDIT_EVENT)
                .category(AuditEvent.CATEGORY_TRANSITION)
                .outcome(AuditEvent.OUTCOME_SUCCEEDED)
                .details(Map.copyOf(details))
                .build();
    }
}
