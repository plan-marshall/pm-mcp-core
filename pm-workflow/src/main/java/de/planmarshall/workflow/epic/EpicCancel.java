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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.EpicLedgerResolverPort;
import de.planmarshall.core.spi.ScopeEnd;
import de.planmarshall.core.spi.WorkerEndPort;
import de.planmarshall.core.spi.WorkerEndPort.EndRequest;
import de.planmarshall.core.spi.WorkerEndPort.EndResult;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.TerminalReason;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.task.PlanActRefusal;
import de.planmarshall.workflow.task.TaskProtocol;

/**
 * The operator's cancel of an epic (Model Work § An Epic's Actions; PM-WF-23): the reason, the choice for the epic's
 * plans (cancel them too, each through the plan end with the outcome {@code cancelled}, or let them run on detached),
 * the withdrawal of the epic's open tasks, the worker-end request of kind {@link WorkerEndPort#CANCEL}, and the archive
 * call with the terminal reason {@code cancelled}.
 * <p>
 * The cancel is refused on an ended epic through {@link EpicActGuard} with {@code epic_ended}, and with {@code
 * project_released} first when the caller hands in that the project is released now; an epic whose ledger already
 * moved is refused {@code epic_ended} because its archived ledger names it as ended. The reason travels in the audit
 * record and
 * never in the header. The header's terminal reason {@code cancelled} is written with the archive move; the epic-scope
 * machine status turns terminal only on the landed archive ({@code cancel_landed -> epic.aborted}), never on the cancel
 * itself. The integrity cancel enters {@code epic.aborted} directly, writes the epic-scope status with the terminal
 * reason {@code cancelled}, and touches no ledger, committing nothing from a tampered ledger; repeated on an epic that
 * ended so, it makes good the withdrawal and the report a failure behind the commit cut off.
 *
 * @since 0.1
 */
public final class EpicCancel {

    /** The refusal of an unknown epic status. */
    public static final String UNKNOWN_SCOPE = "unknown_scope";

    /** The refusal of an epic already ended. */
    public static final String ALREADY_ENDED = "already_ended";

    /** The refusal when a plan end of the cancel's plan choice was refused. */
    public static final String PLAN_END_REFUSED = "plan_end_refused";

    /** The audit event name of an epic cancel. */
    public static final String AUDIT_EVENT = "epic_cancelled";

    private static final String TERMINAL_REASON = "cancelled";
    private static final String AUDIT_ARGUMENT = "audit";
    private static final String WORKERS_ARGUMENT = "workers";
    private static final String REASON_ARGUMENT = "reason";

    private final Path base;
    private final String projectId;
    private final String epicId;
    private final LockManager locks;
    private final AuditSink audit;
    private final Clock clock;
    private final TaskProtocol protocol;
    private final WorkerEndPort workers;
    private final ScopeEnd planEnds;
    private final ReportSink reports;
    private final EpicArchiveLedger archiveLedger;
    @Nullable
    private final String machineTerminalReason;

    /**
     * @param base                  the base directory of the runtime
     * @param projectId             the project
     * @param epicId                the epic
     * @param locks                 the lock manager of the runtime
     * @param resolver              the resolver of the active and archived ledger directories
     * @param audit                 where the cancel's audit record is handed over
     * @param clock                 the clock of the act and the transaction ids
     * @param protocol              the task protocol that withdraws the epic's open tasks
     * @param workers               the runtime's worker end path
     * @param planEnds              the plan end the cancelled plans go through
     * @param reports               where {@code epic.ended} is reported for the integrity direct entry
     * @param machineTerminalReason the machine scope's terminal reason, or {@code null} while the epic lives
     */
    @SuppressWarnings("java:S107") // the act's runtime seams and the report sink stay explicit collaborators
    public EpicCancel(Path base, String projectId, String epicId, LockManager locks,
            EpicLedgerResolverPort resolver, AuditSink audit, Clock clock, TaskProtocol protocol,
            WorkerEndPort workers, ScopeEnd planEnds, ReportSink reports, @Nullable String machineTerminalReason) {
        this.base = Objects.requireNonNull(base, "base");
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.epicId = Objects.requireNonNull(epicId, "epicId");
        this.locks = Objects.requireNonNull(locks, "locks");
        this.audit = Objects.requireNonNull(audit, AUDIT_ARGUMENT);
        this.clock = Objects.requireNonNull(clock, "clock");
        this.protocol = Objects.requireNonNull(protocol, "protocol");
        this.workers = Objects.requireNonNull(workers, WORKERS_ARGUMENT);
        this.planEnds = Objects.requireNonNull(planEnds, "planEnds");
        this.reports = Objects.requireNonNull(reports, "reports");
        this.archiveLedger = new EpicArchiveLedger(base, projectId, epicId, locks, resolver, audit, clock);
        this.machineTerminalReason = machineTerminalReason;
    }

    /**
     * @return the epic this cancel serves
     */
    public String epicId() {
        return epicId;
    }

    /**
     * The operator's cancel of the epic.
     *
     * @param request the reason, the choice for the plans, the plans and the instant
     * @return the archived cancel, the integrity direct end, or the refusal
     */
    public Result cancel(Request request) {
        Objects.requireNonNull(request, "request");
        var header = archiveLedger.readHeader().orElse(null);
        if (header == null) {
            return missingHeaderRefusal(request);
        }
        var actRefusal = cancelRefusal(header, request);
        if (actRefusal.isPresent()) {
            return new Refused(actRefusal.get());
        }
        var archivePrecheck = archiveLedger.precheck(TerminalReason.CANCELLED, request.at());
        if (archivePrecheck.isPresent()) {
            return new Refused(archivePrecheck.get());
        }
        var cancelledPlans = new ArrayList<String>();
        var planRefusal = cancelPlans(request, cancelledPlans);
        if (planRefusal.isPresent()) {
            return new Refused(planRefusal.get());
        }
        return archiveCancelled(request, cancelledPlans);
    }

    private Result missingHeaderRefusal(Request request) {
        if (!archiveLedger.archivedLedgerExists()) {
            return new Refused(UNKNOWN_SCOPE);
        }
        var refusal = request.projectReleased() ? PlanActRefusal.PROJECT_RELEASED : PlanActRefusal.EPIC_ENDED;
        return new Refused(refusal.wireName());
    }

    private Optional<String> cancelRefusal(EpicHeader header, Request request) {
        var persisted = new WorkflowStatusStore(JournalScope.epic(base, projectId, epicId)).read().orElse(null);
        var effectiveMachineReason = persisted != null && persisted.terminalReason() != null
                ? persisted.terminalReason() : machineTerminalReason;
        return EpicActGuard.refusal(header, effectiveMachineReason, request.projectReleased(), EpicAct.CANCEL)
                .map(PlanActRefusal::wireName);
    }

    private Optional<String> cancelPlans(Request request, List<String> cancelledPlans) {
        if (request.plans() != PlanDisposition.CANCEL_PLANS) {
            return Optional.empty();
        }
        for (var planId : request.planIds()) {
            var planRequest = ScopeEnd.PlanEnd.builder()
                    .planId(planId)
                    .outcome(ScopeEnd.Outcome.CANCELLED)
                    .reason(request.reason())
                    .channel(request.channel())
                    .deviceId(request.deviceId())
                    .build();
            if (!(planEnds.endPlan(planRequest) instanceof ScopeEnd.Ended)) {
                return Optional.of(PLAN_END_REFUSED);
            }
            cancelledPlans.add(planId);
        }
        return Optional.empty();
    }

    private Result archiveCancelled(Request request, List<String> cancelledPlans) {
        var withdrawn = protocol.endEpic(epicId, request.at());
        var workersEnded = WorkersEnded.of(workers.end(EndRequest.epic(epicId, WorkerEndPort.CANCEL,
                request.at())));
        var archived = archiveLedger.archive(TerminalReason.CANCELLED, request.at());
        if (archived instanceof EpicArchiveLedger.Archived(Path archivedDirectory, EpicHeader movedHeader)) {
            var event = auditEvent("cancel", request.reason(), request.channel(), request.deviceId(),
                    request.plans(), request.at(), cancelledPlans);
            audit.append(event);
            return new Cancelled(movedHeader, archivedDirectory, event, cancelledPlans, withdrawn, workersEnded);
        }
        if (archived instanceof EpicArchiveLedger.Refused(String refusal)) {
            return new Refused(refusal);
        }
        return new Refused(UNKNOWN_SCOPE);
    }

    /**
     * The cancel the epic half of {@link ScopeEnd} delegates for a terminal reason {@code cancelled}; the port carries
     * no plan choice, so the epic's plans are left to run detached.
     *
     * @param reason why the epic ends; required, never blank
     * @return the result of the cancel
     */
    public Result cancelForPort(String reason) {
        Objects.requireNonNull(reason, REASON_ARGUMENT);
        return cancel(Request.builder()
                .reason(reason)
                .plans(PlanDisposition.DETACH_PLANS)
                .planIds(List.of())
                .channel(ScopeEnd.Channel.CLI)
                .deviceId(null)
                .at(clock.instant())
                .build());
    }

    /**
     * The integrity hold's resolution abort: ends the epic directly in {@code epic.aborted} with the machine status's
     * terminal reason {@code cancelled}, commits nothing from the tampered ledger and reports {@code epic.ended} once.
     * <p>
     * An epic that ended {@code cancelled} in {@code epic.aborted} already keeps its status, and what follows the
     * commit is made again, because a failure behind the commit can have cut it off (an unreadable queue record fails
     * the withdrawal): its tasks are withdrawn, its workers ended, and the end is reported unless the journal has the
     * report. Such a call writes no status and no audit record.
     *
     * @param reason the breach reason; may be blank, since the breach is recorded elsewhere
     * @return the direct end, or the refusal of an unknown scope or of one that ended otherwise
     */
    public Result integrityAbort(String reason) {
        Objects.requireNonNull(reason, REASON_ARGUMENT);
        var at = clock.instant();
        var scope = JournalScope.epic(base, projectId, epicId);
        var store = new WorkflowStatusStore(scope);
        final WorkflowStatus ended;
        final @Nullable AuditEvent event;
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            var current = store.read().orElse(null);
            if (current == null) {
                return new Refused(UNKNOWN_SCOPE);
            }
            // An ordinary cancel writes the same status, but only behind the move of the ledger into the archive
            var repeated = TERMINAL_REASON.equals(current.terminalReason())
                    && EpicTerminal.ABORTED_STATE.equals(current.state())
                    && !movedByACancel();
            if (current.terminalReason() != null && !repeated) {
                return new Refused(ALREADY_ENDED);
            }
            if (repeated) {
                ended = current;
                event = null;
            } else {
                ended = EpicTerminal.status(current, EpicTerminal.ABORTED_PHASE, EpicTerminal.ABORTED_STATE,
                        TERMINAL_REASON, at);
                event = auditEvent("integrity_abort", reason, ScopeEnd.Channel.CLI, null, null, at, List.of());
                var transaction = ScopeTransaction.open(lock, scope, audit, clock);
                store.write(transaction, ended);
                new QuestionLog(scope).cancelOpen(transaction, at);
                transaction.owe(event);
                transaction.commit();
            }
        }
        var workersEnded = new AtomicReference<WorkersEnded>();
        var withdrawn = protocol.endEpic(epicId, at, () -> workersEnded.set(WorkersEnded.of(workers.end(
                EndRequest.epic(epicId, WorkerEndPort.CANCEL, at)))));
        if (event != null || !EpicTerminal.reported(new ReportJournal(base, clock), locks, audit,
                ReportFrom.epic(projectId, epicId))) {
            EpicTerminal.report(reports, projectId, epicId, TERMINAL_REASON);
        }
        return new IntegrityEnded(ended, event, withdrawn, workersEnded.get());
    }

    /**
     * Whether the ledger of the ended epic is known to stand in the archive, which only a cancel moves it into. An
     * archive that cannot be searched, because the header of another epic in it is damaged, says nothing: the abort
     * is then made good, since ending the tasks and workers of an ended epic again harms nothing and the report is
     * written only when the journal has none, while a refusal would leave the workers of an aborted epic running.
     */
    private boolean movedByACancel() {
        try {
            return archiveLedger.isArchived();
        } catch (IllegalStateException _) {
            return false;
        }
    }

    private AuditEvent auditEvent(String operation, String reason, ScopeEnd.Channel channel,
            @Nullable String deviceId, @Nullable PlanDisposition disposition, Instant at,
            List<String> cancelledPlans) {
        var details = new LinkedHashMap<String, Object>();
        details.put("epic_id", epicId);
        details.put("operation", operation);
        details.put(REASON_ARGUMENT, reason);
        details.put("terminal_reason", TERMINAL_REASON);
        details.put("channel", channel.wireName());
        if (deviceId != null) {
            details.put("device_id", deviceId);
        }
        if (disposition != null) {
            details.put("plan_disposition", disposition.wireName());
        }
        details.put("cancelled_plans", List.copyOf(cancelledPlans));
        details.put("at", at.toString());
        return AuditEvent.builder()
                .event(AUDIT_EVENT)
                .category(AuditEvent.CATEGORY_TRANSITION)
                .outcome(AuditEvent.OUTCOME_SUCCEEDED)
                .details(Map.copyOf(details))
                .build();
    }

    /** The operator's choice for the epic's plans. */
    public enum PlanDisposition {
        /** Cancel the epic's plans too, each with the outcome {@code cancelled}. */
        CANCEL_PLANS("cancel_plans"),
        /** Let the epic's plans run on detached. */
        DETACH_PLANS("detach_plans");

        private final String wireName;

        PlanDisposition(String wireName) {
            this.wireName = wireName;
        }

        /** @return the choice's wire name in the audit record */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The inputs of the operator's cancel.
     *
     * @param reason          why the epic ends; required, never blank
     * @param plans           the choice for the epic's plans
     * @param planIds         the plans the choice addresses
     * @param channel         the client of the act
     * @param deviceId        the paired device of the web app; {@code null} on the cli channel
     * @param at              the instant of the act
     * @param projectReleased whether the project is released now, handed in by the caller
     */
    @Builder
    public record Request(String reason, PlanDisposition plans, List<String> planIds, ScopeEnd.Channel channel,
    @Nullable String deviceId, Instant at, boolean projectReleased) {

        /** Validates the component values and copies the plan list. */
        public Request {
            Objects.requireNonNull(reason, REASON_ARGUMENT);
            if (reason.isBlank()) {
                throw new IllegalArgumentException("The operator's cancel needs a reason");
            }
            Objects.requireNonNull(plans, "plans");
            planIds = List.copyOf(Objects.requireNonNull(planIds, "planIds"));
            Objects.requireNonNull(channel, "channel");
            Objects.requireNonNull(at, "at");
        }
    }

    /** What the cancel answered. */
    public sealed interface Result permits Cancelled, IntegrityEnded, Refused {
    }

    /**
     * The operator's cancel archived the epic.
     *
     * @param header            the terminal header in the archived ledger
     * @param archivedDirectory the archived ledger directory
     * @param audit             the audit record of the cancel
     * @param cancelledPlans    the plans ended with the outcome {@code cancelled}
     * @param withdrawnTasks    the epic's open tasks withdrawn
     * @param workers           what the worker-end request answered
     */
    @Builder
    public record Cancelled(EpicHeader header, Path archivedDirectory, AuditEvent audit,
    List<String> cancelledPlans, int withdrawnTasks, WorkersEnded workers) implements Result {

        /** Validates the non-null components and copies the plan list. */
        public Cancelled {
            Objects.requireNonNull(header, "header");
            Objects.requireNonNull(archivedDirectory, "archivedDirectory");
            Objects.requireNonNull(audit, AUDIT_ARGUMENT);
            cancelledPlans = List.copyOf(Objects.requireNonNull(cancelledPlans, "cancelledPlans"));
            Objects.requireNonNull(workers, WORKERS_ARGUMENT);
        }
    }

    /**
     * The integrity cancel ended the epic directly in {@code epic.aborted}.
     *
     * @param status         the epic-scope status written
     * @param audit          the audit record of the integrity end; {@code null} for a repeated call, which writes none
     * @param withdrawnTasks the epic's open tasks withdrawn
     * @param workers        what the worker-end request answered
     */
    @Builder
    public record IntegrityEnded(WorkflowStatus status, @Nullable AuditEvent audit, int withdrawnTasks,
    WorkersEnded workers) implements Result {

        /** @throws NullPointerException if the status or the workers' answer is {@code null} */
        public IntegrityEnded {
            Objects.requireNonNull(status, "status");
            Objects.requireNonNull(workers, WORKERS_ARGUMENT);
        }
    }

    /**
     * The cancel was refused.
     *
     * @param refusal the refusal code
     */
    public record Refused(String refusal) implements Result {

        /** @throws NullPointerException if the refusal is {@code null} */
        public Refused {
            Objects.requireNonNull(refusal, "refusal");
        }
    }

    /**
     * What the worker-end request answered: the runtime ended the epic's workers, or refused the kind.
     *
     * @param ended         whether the runtime ended the workers and jobs
     * @param refusalReason why the runtime refused the kind; {@code null} when it ended
     */
    public record WorkersEnded(boolean ended, @Nullable String refusalReason) {

        /**
         * @param result what the port answered
         * @return the mapped value
         */
        public static WorkersEnded of(EndResult result) {
            return switch (result) {
                case EndResult.Ended _ -> new WorkersEnded(true, null);
                case EndResult.Refused(String reason) -> new WorkersEnded(false, reason);
            };
        }
    }
}
