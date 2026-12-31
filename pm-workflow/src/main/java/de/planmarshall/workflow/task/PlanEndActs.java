/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.task;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.cuioss.tools.logging.CuiLogger;
import de.planmarshall.core.log.CoreLogMessages;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.HoldIntervals;
import de.planmarshall.core.spi.ScopeEnd;
import de.planmarshall.core.spi.SleepSpans;
import de.planmarshall.core.spi.WorkerEndPort;
import de.planmarshall.core.store.HoldWaitRows;
import de.planmarshall.core.store.JournalRecovery;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LessonClaimEnd;
import de.planmarshall.core.store.LessonResolution;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.PlanArchive;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.TransactionJournal;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WaitRow;
import de.planmarshall.core.store.WaiverRequestOutcome;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.engine.WaitSlices;
import de.planmarshall.workflow.epic.PlanFollow;
import de.planmarshall.workflow.log.WorkflowLogMessages;

/**
 * The operator's end of a plan and the end transaction behind it (PM-WF-23, PM-WF-25; State Catalogue § Plan Terminal
 * States, § Cancelling and Abandoning Archive): cancel and abandon are one end, named by the state the plan was in —
 * {@link PlanOutcome#classify(WorkflowStatus)} decides between cancelled and abandoned, and a plan held by an integrity
 * hold ends as the abort. The end port {@link ScopeEnd} is implemented here for plans, so the release of a project ends
 * each of its plans with the outcome {@code released}.
 * <p>
 * The transaction is engine-owned and scope-wide: from every state of every phase, a paused plan included, it enters
 * {@code plan.aborted} in the next transaction. It writes the typed outcome and never {@code terminal_reason} (that
 * member is the epic's alone), closes the pending waiver requests and the open decisions {@code cancelled}, clears the bindings of the aborted
 * position, then moves the plan into the archive by {@link PlanArchive} under the same plan lock, so a crash between the
 * status write and the rename is finished by {@link de.planmarshall.core.store.PlanArchiveRecovery PlanArchiveRecovery}.
 * After the commit it withdraws the plan's open queue tasks, ends its workers and cancels its jobs through
 * {@link WorkerEndPort}, ends every claim of the plan on a lesson by what the plan did, and hands the report {@code plan.ended} to
 * {@link ReportSink}. Telling the epic through {@link PlanFollow} is the last step, below the plan lock and after the
 * report, so a follow that fails leaves the end carried out; it is made also when an earlier step behind the commit
 * failed. A claimed lesson that differs from its digest is released by nobody and is named in the result.
 * <p>
 * An end asked for again on a plan this transaction ended is still refused, and makes good what a failure behind the
 * commit cut off: the withdrawal, the end of the workers and of the lesson claims, the archive and the report, which is
 * handed over unless the journal has it. A plan whose archive is refused ends its tasks and workers in the same call.
 * <p>
 * The operator's reason is required and is written into the audit record and the report, besides the outcome; the plan
 * calls no provider operation, so the operator's choice about an open pull request is recorded in the audit record
 * {@code planEnded} (the detail {@code pull_request}) — where a later reader finds it after a crash, not only in the
 * returned confirmation — and acting on it is the assembly's. The branch is kept either way.
 *
 * @since 0.1
 */
public final class PlanEndActs implements ScopeEnd {

    private static final CuiLogger LOGGER = new CuiLogger(PlanEndActs.class);

    private final Path base;
    private final String projectId;
    private final LockManager locks;
    private final AuditSink audit;
    private final Clock clock;
    private final TaskProtocol protocol;
    private final WorkerEndPort workers;
    private final ReportSink reports;
    @Nullable
    private final PlanFollow follow;
    private final SleepSpans sleepSpans;
    private final HoldIntervals holds;

    /** The name of the plan argument, shared by the act's entry points and its non-null checks. */
    private static final String PLAN_ID_ARGUMENT = "planId";

    /** The report's argument names of the plan end. */
    private static final String REPORT_PLAN_ARGUMENT = "plan_id";
    private static final String REPORT_OUTCOME_ARGUMENT = "outcome";
    private static final String REPORT_REASON_ARGUMENT = "reason";

    /** The names of the end's own arguments, shared by its entry points, its non-null checks and their records. */
    private static final String REASON_ARGUMENT = "reason";
    private static final String OUTCOME_ARGUMENT = "outcome";
    private static final String REQUEST_ARGUMENT = "request";

    /** The state the end transaction enters. */
    private static final String ABORTED_STATE = "plan.aborted";

    /** The condition kind of an integrity breach, the wire name the status store persists. */
    private static final String INTEGRITY_BREACH = "integrity_breach";

    /**
     * @param base      the base directory of the runtime, below which the plan stores lie
     * @param projectId the project whose plan the acts address
     * @param locks     the lock manager of the runtime
     * @param audit     where the end's audit record is handed over
     * @param clock     the clock of the transaction ids
     * @param protocol  the task protocol that withdraws the plan's open tasks at its end
     * @param workers   the runtime's worker end path
     * @param reports   where the report {@code plan.ended} is handed over after the commit
     * @throws NullPointerException if an argument is {@code null}
     */
    @SuppressWarnings("java:S107") // the end act is built once by the assembly from its six runtime seams and its report
    // sink; the seams stay explicit collaborators so no class of pm-workflow reaches into pm-runtime.
    public PlanEndActs(Path base, String projectId, LockManager locks, AuditSink audit, Clock clock,
            TaskProtocol protocol, WorkerEndPort workers, ReportSink reports) {
        this(base, projectId, locks, audit, clock, protocol, workers, reports, null);
    }

    /**
     * @param base      the base directory of the runtime, below which the plan stores lie
     * @param projectId the project whose plan the acts address
     * @param locks     the lock manager of the runtime
     * @param audit     where the end's audit record is handed over
     * @param clock     the clock of the transaction ids
     * @param protocol  the task protocol that withdraws the plan's open tasks at its end
     * @param workers   the runtime's worker end path
     * @param reports   where the report {@code plan.ended} is handed over after the commit
     * @param follow    the epic-follow seam; {@code null} when the plan is not followed
     * @throws NullPointerException if a required argument is {@code null}
     */
    @SuppressWarnings("java:S107") // the nine collaborators are the act's seams plus the epic-follow seam
    public PlanEndActs(Path base, String projectId, LockManager locks, AuditSink audit, Clock clock,
            TaskProtocol protocol, WorkerEndPort workers, ReportSink reports, @Nullable PlanFollow follow) {
        this(base, projectId, locks, audit, clock, protocol, workers, reports, follow, SleepSpans.NONE);
    }

    /**
     * @param base       the base directory of the runtime, below which the plan stores lie
     * @param projectId  the project whose plan the acts address
     * @param locks      the lock manager of the runtime
     * @param audit      where the end's audit record is handed over
     * @param clock      the clock of the transaction ids
     * @param protocol   the task protocol that withdraws the plan's open tasks at its end
     * @param workers    the runtime's worker end path
     * @param reports    where the report {@code plan.ended} is handed over after the commit
     * @param follow     the epic-follow seam; {@code null} when the plan is not followed
     * @param sleepSpans the sleep spans the runtime observed, which are cut out of the rows of a pause and of an
     *                   integrity hold the end closes; without them such a row covers the whole wait
     * @throws NullPointerException if a required argument is {@code null}
     */
    @SuppressWarnings("java:S107") // the nine collaborators above plus the sleep spans of the wait rows
    public PlanEndActs(Path base, String projectId, LockManager locks, AuditSink audit, Clock clock,
            TaskProtocol protocol, WorkerEndPort workers, ReportSink reports, @Nullable PlanFollow follow,
            SleepSpans sleepSpans) {
        this(base, projectId, locks, audit, clock, protocol, workers, reports, follow, sleepSpans, HoldIntervals.NONE);
    }

    /**
     * @param base       the base directory of the runtime, below which the plan stores lie
     * @param projectId  the project whose plan the acts address
     * @param locks      the lock manager of the runtime
     * @param audit      where the end's audit record is handed over
     * @param clock      the clock of the transaction ids
     * @param protocol   the task protocol that withdraws the plan's open tasks at its end
     * @param workers    the runtime's worker end path
     * @param reports    where the report {@code plan.ended} is handed over after the commit
     * @param follow     the epic-follow seam; {@code null} when the plan is not followed
     * @param sleepSpans the sleep spans the runtime observed, which are cut out of the rows of the waits the end closes
     * @param holds      the holds of the plan, for the stall no store keeps; read before the plan's lock is taken
     * @throws NullPointerException if a required argument is {@code null}
     */
    @SuppressWarnings("java:S107") // the collaborators above plus the holds of the wait rows
    public PlanEndActs(Path base, String projectId, LockManager locks, AuditSink audit, Clock clock,
            TaskProtocol protocol, WorkerEndPort workers, ReportSink reports, @Nullable PlanFollow follow,
            SleepSpans sleepSpans, HoldIntervals holds) {
        this.base = Objects.requireNonNull(base, "base");
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.locks = Objects.requireNonNull(locks, "locks");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.protocol = Objects.requireNonNull(protocol, "protocol");
        this.workers = Objects.requireNonNull(workers, "workers");
        this.reports = Objects.requireNonNull(reports, "reports");
        this.follow = follow;
        this.sleepSpans = Objects.requireNonNull(sleepSpans, "sleepSpans");
        this.holds = Objects.requireNonNull(holds, "holds");
    }

    /**
     * Prepares the operator's end: it classifies the end, refuses an ended plan, and answers the confirmation facts.
     * Nothing is written; the confirmation is the request's own step, the transaction is {@link #end}.
     *
     * @param planId      the plan
     * @param reason      why the plan ends; required, never blank
     * @param channel     the channel of the act: {@code cli} or {@code web}
     * @param deviceId    the paired device of a {@code web} act; {@code null} on the {@code cli} channel
     * @param pullRequest the operator's choice about an open pull request
     * @param at              the instant of the act
     * @param projectReleased whether the project is released now, handed in by the caller
     * @return the prepared end with its confirmation, or the refusal naming why the plan ends not
     * @throws NullPointerException     if a required argument is {@code null}
     * @throws IllegalArgumentException if the reason is blank, or the channel or the device lies outside the schema
     * @throws IllegalStateException    if the plan has no status document
     */
    public Decision prepare(String planId, String reason, ScopeEnd.Channel channel, @Nullable String deviceId,
            PullRequestDisposition pullRequest, Instant at, boolean projectReleased) {
        Objects.requireNonNull(planId, PLAN_ID_ARGUMENT);
        Objects.requireNonNull(at, "at");
        requireReason(reason, null);
        requireChannel(channel, deviceId);
        var scope = JournalScope.plan(base, projectId, planId);
        var store = new WorkflowStatusStore(scope);
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            recover(lock, scope, planId);
            var status = store.read().orElseThrow(() -> new IllegalStateException(
                    "The plan %s has no status document".formatted(planId)));
            if (projectReleased) {
                return new Refused(PlanActRefusal.PROJECT_RELEASED);
            }
            if (status.activity().isEmpty()) {
                return new Refused(PlanActRefusal.PLAN_ENDED);
            }
            return new Prepared(confirmation(planId, status, null, reason, pullRequest));
        }
    }

    /**
     * The end transaction of the operator's act: it writes the outcome and the archive, releases the lessons, and hands
     * the report over.
     *
     * @param planId      the plan
     * @param reason      why the plan ends; required, never blank
     * @param channel     the channel of the act
     * @param deviceId    the paired device of a {@code web} act; {@code null} on the {@code cli} channel
     * @param pullRequest the operator's choice about an open pull request
     * @param at          the instant of the act
     * @return the carried-out end with its confirmation and its archive, or the refusal
     * @throws NullPointerException     if a required argument is {@code null}
     * @throws IllegalArgumentException if the reason is blank, or the channel or the device lies outside the schema
     * @throws IllegalStateException    if the ended status is committed but the archive refuses it (the plan's journal
     *                                  is still open, or the archive target exists): the end is durable, the plan's
     *                                  tasks and workers are ended and the end is reported, and the archive is owed
     */
    public Ended end(String planId, String reason, ScopeEnd.Channel channel, @Nullable String deviceId,
            PullRequestDisposition pullRequest, Instant at) {
        return end(planId, reason, channel, deviceId, pullRequest, at, ScopeTransaction.StepHook.NONE,
                AfterCommit.NONE);
    }

    /**
     * Makes up what follows the end of a plan whose end is asked for again, because a failure or a stop can have cut
     * it off behind the commit (an unreadable queue record fails the withdrawal): the withdrawal of the plan's tasks,
     * the end of its workers, the end of its lesson claims by the outcome the end wrote, the move into the archive,
     * and the report {@code plan.ended}, unless the journal has it. Each may be made twice. The archive comes last,
     * behind the ends and the report, as in the first call, so one that refuses keeps no worker of the plan and loses
     * no report. The refusal the caller gets stays the one of an ended
     * plan.
     *
     * @param refused the refusal of the repeated end
     * @param only    the outcome the plan must have ended with; {@code null} for every outcome of an end
     * @return whether the plan ended in {@code plan.aborted}, with that outcome when one is given; any other plan is
     *         left as it is
     */
    private boolean madeGood(ScopeEnd.Cause refused, String planId, String reason, @Nullable PlanOutcome only) {
        if (refused != ScopeEnd.Cause.ALREADY_ENDED && refused != ScopeEnd.Cause.UNKNOWN_SCOPE) {
            return false;
        }
        var scope = JournalScope.plan(base, projectId, planId);
        final Optional<PlanOutcome> live;
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            live = endedOutcome(new WorkflowStatusStore(scope).read());
        }
        var outcome = live.or(() -> endedOutcome(archivedStatus(planId))).orElse(null);
        if (outcome == null || only != null && outcome != only) {
            return false;
        }
        endWork(planId, outcome, clock.instant());
        if (!reported(planId)) {
            report(planId, outcome, reason);
        }
        if (live.isPresent()) {
            try (var lock = locks.openTransaction()) {
                lock.acquire(scope.lockKey());
                archived(PlanArchive.archive(lock, new ProjectStore(base, projectId), planId), planId);
            }
        }
        return true;
    }

    /** The outcome of a plan the end transaction ended; a plan that ended otherwise, or lives, has none here. */
    private static Optional<PlanOutcome> endedOutcome(Optional<WorkflowStatus> status) {
        return status.filter(ended -> ABORTED_STATE.equals(ended.state())).map(WorkflowStatus::outcome);
    }

    /** The end with the crash-consistency seams of the transaction and of the move, which the crash test stops at. */
    @SuppressWarnings("java:S107") // the private body of end() with its two test seams; the public call has seven.
    Ended end(String planId, String reason, ScopeEnd.Channel channel, @Nullable String deviceId,
            PullRequestDisposition pullRequest, Instant at, ScopeTransaction.StepHook hook, AfterCommit afterCommit) {
        return endWith(planId, null, reason, channel, deviceId, pullRequest, at, hook, afterCommit, null);
    }

    /**
     * The one end body: the operator's act and the hold-conditioned cancel pass no outcome and the end is classified
     * from the status under the end lock, while the engine port passes the outcome its caller decided.
     */
    @SuppressWarnings("java:S107") // the private body of end() with its outcome and hold-precondition parameters
    private Ended endWith(String planId, @Nullable PlanOutcome explicit, String reason, ScopeEnd.Channel channel,
            @Nullable String deviceId, PullRequestDisposition pullRequest, Instant at, ScopeTransaction.StepHook hook,
            AfterCommit afterCommit, ScopeEnd.@Nullable PlanCancel holdPrecondition) {
        // Told last, when every other step is done or one of them failed. The failure of the step is the one the
        // caller sees; that of the follow is suppressed in it.
        final Ended ended;
        try (var epic = new EpicTold()) {
            ended = endWith(planId, explicit, reason, channel, deviceId, pullRequest, at, hook, afterCommit,
                    holdPrecondition, epic);
        }
        if (ended instanceof Ended.Refused(ScopeEnd.Cause cause) && explicit != PlanOutcome.RELEASED) {
            // the release makes its own end good and answers it as ended (endPlan)
            madeGood(cause, planId, reason, null);
        }
        return ended;
    }

    @SuppressWarnings("java:S107") // the steps of the end, with the epic that is told when they are left
    private Ended endWith(String planId, @Nullable PlanOutcome explicit, String reason, ScopeEnd.Channel channel,
            @Nullable String deviceId, PullRequestDisposition pullRequest, Instant at, ScopeTransaction.StepHook hook,
            AfterCommit afterCommit, ScopeEnd.@Nullable PlanCancel holdPrecondition, EpicTold epic) {
        Objects.requireNonNull(planId, PLAN_ID_ARGUMENT);
        Objects.requireNonNull(at, "at");
        requireReason(reason, explicit);
        requireChannel(channel, deviceId);
        var scope = JournalScope.plan(base, projectId, planId);
        var store = new WorkflowStatusStore(scope);
        var intervals = intervalsOf(planId);
        final Confirmation confirmation;
        final PlanArchive.Outcome moved;
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            recover(lock, scope, planId);
            var found = store.read();
            if (found.isEmpty()) {
                return new Ended.Refused(ScopeEnd.Cause.UNKNOWN_SCOPE);
            }
            var status = found.get();
            if (status.activity().isEmpty()) {
                return new Ended.Refused(ScopeEnd.Cause.ALREADY_ENDED);
            }
            if (holdPrecondition != null && !holdStands(status, holdPrecondition)) {
                return new Ended.Refused(ScopeEnd.Cause.HOLD_CHANGED);
            }
            confirmation = confirmation(planId, status, explicit, reason, pullRequest);
            var transaction = ScopeTransaction.open(lock, scope, audit, clock, hook);
            closeWaits(transaction, scope, status, isStalled(status, holdPrecondition, intervals), at);
            store.write(transaction, endedStatus(status, confirmation.outcome(), at));
            new QuestionLog(scope).cancelOpen(transaction, at);
            transaction.owe(AuditEvent.planEnded(planId, confirmation.outcome().wireName(), reason,
                    channel.wireName(), deviceId, pullRequest.wireName(), transaction.recordId().value()));
            transaction.commit();
            if (follow != null) {
                epic.owe(() -> follow.onOutcome(planId, confirmation.outcome(), reason, channel.wireName(), deviceId,
                        at));
            }
            afterCommit.afterCommit();
            moved = PlanArchive.archive(lock, new ProjectStore(base, projectId), planId);
        }
        // The plan has ended, whatever the archive answered: its tasks and workers end and the end is reported in this
        // call, before a refused archive fails it.
        var lessons = endWork(planId, confirmation.outcome(), at);
        report(planId, confirmation.outcome(), reason);
        return new Ended.Done(confirmation, archived(moved, planId), lessons.released(), lessons.left());
    }

    private static Path archived(PlanArchive.Outcome moved, String planId) {
        return switch (moved) {
            case PlanArchive.Archived(Path directory) -> directory;
            case PlanArchive.Refused(PlanArchive.Refusal refusal) -> throw new IllegalStateException(
                    "The ended plan %s could not be archived: %s".formatted(planId, refusal.wireName()));
        };
    }

    /** Below the plan lock: each step takes the lock of its own store, which the plan's lock precedes, never follows. */
    private LessonRelease endWork(String planId, PlanOutcome outcome, Instant at) {
        var kind = outcome == PlanOutcome.RELEASED ? WorkerEndPort.RELEASED : WorkerEndPort.PLAN_ENDED;
        protocol.endPlan(planId, at, () -> workers.end(new WorkerEndPort.EndRequest(planId, kind, at)));
        return releaseLessons(planId, outcome);
    }

    private void report(String planId, PlanOutcome outcome, String reason) {
        reports.report(ReportKind.PLAN_ENDED, ReportFrom.plan(projectId, planId),
                Map.of(REPORT_PLAN_ARGUMENT, planId),
                Map.of(REPORT_OUTCOME_ARGUMENT, outcome.wireName(), REPORT_REASON_ARGUMENT, reason),
                ReportKind.PLAN_ENDED.detailPath(planId));
    }

    /** The epic of a committed end, told when the act is left: by its return or by a step that failed. */
    private static final class EpicTold implements AutoCloseable {

        private @Nullable Runnable owed;

        void owe(Runnable told) {
            owed = told;
        }

        @Override
        public void close() {
            if (owed != null) {
                owed.run();
            }
        }
    }

    /**
     * The plan end of the engine port: the runtime calls it, for the release of the project ({@code released}) and the
     * integrity abort ({@code aborted}).
     *
     * @param request the plan, the outcome, the reason and the operator's channel
     * @return {@code ended}, or the refusal and its cause
     */
    @Override
    public Result endPlan(PlanEnd request) {
        Objects.requireNonNull(request, REQUEST_ARGUMENT);
        var outcome = PlanOutcome.of(request.outcome().wireName()).orElseThrow(
                () -> new IllegalArgumentException("not a plan end outcome: " + request.outcome().wireName()));
        var ended = endWith(request.planId(), outcome, request.reason(), request.channel(), request.deviceId(),
                PullRequestDisposition.LEAVE_OPEN, clock.instant(), ScopeTransaction.StepHook.NONE, AfterCommit.NONE,
                null);
        return switch (ended) {
            case Ended.Done _ -> Result.ended();
            case Ended.Refused(ScopeEnd.Cause cause) when outcome == PlanOutcome.RELEASED
                    && (cause == ScopeEnd.Cause.ALREADY_ENDED || cause == ScopeEnd.Cause.UNKNOWN_SCOPE)
                    && madeGood(cause, request.planId(), request.reason(), PlanOutcome.RELEASED) -> Result.ended();
            case Ended.Refused(ScopeEnd.Cause cause) -> Result.refused(cause);
        };
    }

    private boolean reported(String planId) {
        var journal = new ReportJournal(base, clock);
        try (var lock = locks.openTransaction()) {
            lock.acquire(journal.lockKey());
            return !journal.recorded(lock, audit, ReportKind.PLAN_ENDED, ReportFrom.plan(projectId, planId)).isEmpty();
        }
    }

    private Optional<WorkflowStatus> archivedStatus(String planId) {
        var file = new ProjectStore(base, projectId).directory(ProjectStore.Directory.ARCHIVE).resolve(planId)
                .resolve(JournalScope.plan(base, projectId, planId).pathBase()
                        .relativize(new WorkflowStatusStore(JournalScope.plan(base, projectId, planId)).store()));
        try {
            return Optional.of(WorkflowStatusCodec.read(file, Files.readAllBytes(file)));
        } catch (NoSuchFileException _) {
            return Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException("The archived status cannot be read: " + file, e);
        }
    }

    /**
     * The hold-conditioned cancel of a plan: checks under the end lock that the presented hold still stands and
     * classifies the end from the status as it then is, so a breach raised after the act's preflight ends the plan
     * {@code aborted}, and a hold released in between is refused rather than ended on stale authority.
     *
     * @param request the plan, the presented hold, the reason and the operator's channel
     * @return {@code ended}, or the refusal and its cause
     */
    @Override
    public Result cancelPlan(ScopeEnd.PlanCancel request) {
        Objects.requireNonNull(request, REQUEST_ARGUMENT);
        var ended = endWith(request.planId(), null, request.reason(), request.channel(), request.deviceId(),
                PullRequestDisposition.LEAVE_OPEN, clock.instant(), ScopeTransaction.StepHook.NONE, AfterCommit.NONE,
                request);
        return switch (ended) {
            case Ended.Done _ -> Result.ended();
            case Ended.Refused(ScopeEnd.Cause cause) -> Result.refused(cause);
        };
    }

    /** Whether the hold the cancel was conditioned on still stands on the status read under the end lock. */
    private static boolean holdStands(WorkflowStatus status, ScopeEnd.PlanCancel hold) {
        if (status.activity().isEmpty()) {
            return false;
        }
        var callPath = status.callStack().stream().map(WorkflowStatus.CallFrame::callerStateId).toList();
        var breach = status.condition().filter(condition -> INTEGRITY_BREACH.equals(condition.kind()));
        if ("integrity_hold".equals(hold.holdKind())) {
            return breach.map(condition -> hold.holdId().equals("integrity_hold:"
                    + status.scopeType().wireName() + ":" + status.scopeId() + ":"
                    + condition.raisedAt().toEpochMilli())).orElse(false);
        }
        if (breach.isPresent()) {
            // a breach raised after the preflight is a stronger hold of the same scope: the cancel proceeds and
            // classifies the plan aborted under the end lock instead of refusing stale authority
            return true;
        }
        if (!hold.state().equals(status.state()) || !hold.callPath().equals(callPath)
                || !Objects.equals(hold.instanceVersion(), status.instanceVersion())) {
            return false;
        }
        return !"stalled".equals(hold.holdKind())
                || status.updatedAt().toEpochMilli() == hold.since().toEpochMilli();
    }

    /**
     * The epic end is not this plan's: its own acts end an epic, and the epic's unit is not part of this plan's surface.
     * The port refuses it here instead of claiming an end it does not perform.
     *
     * @param request the epic end
     * @return the refusal {@code not_offered}
     */
    @Override
    public Result endEpic(EpicEnd request) {
        Objects.requireNonNull(request, REQUEST_ARGUMENT);
        return Result.refused(Cause.NOT_OFFERED);
    }

    /**
     * Reads the holds of the plan, before its lock is taken: the port belongs to another module, which may take locks
     * of its own. Holds that cannot be read cost the row of a stall and never the end.
     */
    private List<HoldIntervals.HoldInterval> intervalsOf(String planId) {
        try {
            return holds.read(new HoldIntervals.ReadRequest(planId));
        } catch (StoreRefusal | UncheckedIOException | IllegalStateException e) {
            LOGGER.warn(e, CoreLogMessages.WARN.HOLD_WAIT_UNRECORDED, WaitReason.STALLED.wireName(), planId,
                    e.getMessage());
            return List.of();
        }
    }

    /**
     * @return whether the plan ends while it is stalled: the cancelled hold or a hold of the port is a stall that
     *         opened with the last progress of the stored status; a stall the plan has moved on from is over, and its
     *         row is the detector's, which reads the plan before the end or never
     */
    private static boolean isStalled(WorkflowStatus status, ScopeEnd.@Nullable PlanCancel cancelled,
            List<HoldIntervals.HoldInterval> intervals) {
        var progress = status.updatedAt().toEpochMilli();
        if (cancelled != null && WaitReason.STALLED.wireName().equals(cancelled.holdKind())
                && cancelled.since().toEpochMilli() == progress) {
            return true;
        }
        return intervals.stream().anyMatch(interval -> interval.closedAt() == null
                && WaitReason.STALLED.wireName().equals(interval.reason())
                && interval.openedAt().toEpochMilli() == progress);
    }

    /**
     * Closes the rows of the waits the ended status no longer holds: the pause the plan had reached, its integrity or
     * condition hold, and its stall, each from its own beginning to the end, in the transaction of the end.
     * {@link #endedStatus} drops the pause record and the condition, and no store keeps a stall, so without the rows
     * the reading of the time has nothing left to tell the wait by, and it would count as the runtime's or a build's.
     * A phase the metrics do not know gets no row.
     *
     * <p>The rows of all waits are appended in one step: a plan can be paused and held at once, and a transaction
     * takes one replacement of the store. Metrics that cannot be read, or that differ from their recorded digest, do
     * not stop the end, since they can be the very store the integrity hold is about: the file stays as it is, the
     * rows are not written, and the loss is logged.
     */
    private void closeWaits(ScopeTransaction transaction, JournalScope scope, WorkflowStatus status, boolean stalled,
            Instant at) {
        var phase = MetricsRow.Phase.fromWireName(status.phase()).orElse(null);
        if (phase == null) {
            return;
        }
        var metrics = new MetricsStore(scope);
        var waits = new WaitSlices(metrics, sleepSpans);
        var rows = new ArrayList<WaitRow>();
        status.pauseRecord().map(PlanPauseRecord::reachedAt)
                .ifPresent(reached -> rows.addAll(waits.rows(WaitReason.PAUSED, phase, reached, at)));
        status.condition().filter(condition -> INTEGRITY_BREACH.equals(condition.kind()))
                .ifPresent(condition -> rows.addAll(waits.rows(WaitReason.INTEGRITY_HOLD, phase,
                        condition.raisedAt(), at)));
        status.condition().filter(WorkflowStatus.PendingCondition::awaitsOperator)
                .ifPresent(condition -> rows.addAll(waits.rows(WaitReason.CONDITION_HOLD, phase,
                        condition.raisedAt(), at)));
        if (rows.isEmpty() && !stalled) {
            return;
        }
        try {
            if (HoldWaitRows.isEdited(scope)) {
                LOGGER.warn(WorkflowLogMessages.WARN.END_WAITS_UNRECORDED, scope.scopeId(), HoldWaitRows.EDITED);
                return;
            }
            if (stalled) {
                rows.addAll(waits.rows(WaitReason.STALLED, phase,
                        HoldWaitRows.stalledSince(metrics.snapshot().waitRows(), status.updatedAt()), at));
            }
            if (!rows.isEmpty()) {
                metrics.append(transaction, rows);
            }
        } catch (StoreRefusal | UncheckedIOException | JournalScope.SymbolicLinkRefusal e) {
            LOGGER.warn(e, WorkflowLogMessages.WARN.END_WAITS_UNRECORDED, scope.scopeId(), e.getMessage());
        }
    }

    /**
     * The status of the ended plan: {@code plan.aborted} with its typed outcome, the aborted phase, no bindings of the
     * state it left, every pending waiver request closed {@code cancelled}, and no queued revision, which lapses with
     * the plan's end. The open decisions are lines of the question log and are cancelled there in the same transaction.
     * {@code terminal_reason} stays {@code null}: it is the epic's alone.
     */
    private static WorkflowStatus endedStatus(WorkflowStatus status, PlanOutcome outcome, Instant at) {
        var waivers = status.waiverRequests().stream()
                .map(request -> request.outcome() == null
                        ? request.toBuilder().outcome(WaiverRequestOutcome.CANCELLED).build()
                        : request)
                .toList();
        return status.toBuilder()
                .phase(outcome.phase())
                .state(ABORTED_STATE)
                .callStack(List.of())
                .outcome(outcome)
                .waiverRequests(waivers)
                .activeJob(null)
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .pendingCondition(null)
                .pause(null)
                .queuedRevision(null)
                .phaseEnteredAt(at)
                .updatedAt(at)
                .build();
    }

    private static Confirmation confirmation(String planId, WorkflowStatus status, @Nullable PlanOutcome explicit,
            String reason, PullRequestDisposition pullRequest) {
        var activity = status.activity().orElseThrow(() -> new IllegalArgumentException(
                "The plan %s has ended, so no end is classified for it".formatted(planId)));
        var outcome = explicit == null ? PlanOutcome.classify(status) : explicit;
        return new Confirmation(planId, outcome, activity, status.state(), pullRequest, reason);
    }

    /**
     * Ends the plan's lesson claims through {@link LessonClaimEnd}, by the outcome the end wrote. A claimed lesson that
     * differs from its digest stays as it is and is named. A lesson that cannot be read shows no claim, so it is not
     * known as the plan's: it keeps no other claim from being ended, and the stalled lessons list it.
     *
     * @return the number of released claims and the lessons left as they are
     */
    private LessonRelease releaseLessons(String planId, PlanOutcome outcome) {
        var ended = new LessonClaimEnd(base, projectId, locks, audit, clock).ended(planId, outcome.wireName());
        var released = (int) ended.stream().filter(LessonResolution.Released.class::isInstance).count();
        var left = ended.stream().filter(LessonResolution.Unavailable.class::isInstance)
                .map(LessonResolution.Unavailable.class::cast)
                .filter(unavailable -> unavailable.refusal().namesLessonState()).toList();
        return new LessonRelease(released, left);
    }

    /** What the end of the plan's claims did: the released claims, and the lessons left as they are. */
    private record LessonRelease(int released, List<LessonResolution.Unavailable> left) {
    }

    /**
     * A blank reason is no reason: the operator's end states why. The integrity abort is the one end that takes no
     * operator reason (its breach is recorded elsewhere), so a blank reason is refused for every other outcome, before
     * any store is read, as the pause's own schema is.
     */
    private static void requireReason(String reason, @Nullable PlanOutcome explicit) {
        Objects.requireNonNull(reason, REASON_ARGUMENT);
        if (reason.isBlank() && explicit != PlanOutcome.ABORTED) {
            throw new IllegalArgumentException("The operator's end needs a reason");
        }
    }

    /** The act's channel and device pass the pause record's own checks, which own the schema's channel set. */
    private static void requireChannel(ScopeEnd.Channel channel, @Nullable String deviceId) {
        PlanPauseRecord.requireSource(channel.wireName(), deviceId);
    }

    /**
     * Rolls a pending journal of the plan forward under the plan's lock before the act reads the status, so an act after
     * a write that stopped, or after an audit delivery that failed and left the record owed, is served instead of
     * refused by the next transaction.
     */
    private void recover(LockTransaction lock, JournalScope scope, String planId) {
        if (JournalRecovery.recover(lock, scope, audit) instanceof JournalRecovery.InvariantViolation violation) {
            throw StoreRefusal.unreadable(scope.journalFile(), TransactionJournal.FORMAT_VERSION,
                    "the journal of the plan %s could not be rolled forward: %s".formatted(planId, violation.stores()),
                    null);
        }
    }

    /**
     * Called between the commit of the ended status and the archive move, the crash window the recovery closes. The
     * tests stop a run there by throwing; production passes {@link #NONE}.
     *
     * @since 0.1
     */
    @FunctionalInterface
    interface AfterCommit {

        /** The seam that does nothing. */
        AfterCommit NONE = () -> {
            // production: the window is not observed
        };

        /** Called once the ended status is committed and before the plan is moved. */
        void afterCommit();
    }

    /**
     * The operator's choice about an open pull request of the plan (State Catalogue § Cancelling and Abandoning
     * Archive): closed with a comment naming the reason, or left open. The branch stays either way, and the plan records
     * only the choice — acting on it with the provider is the assembly's.
     *
     * @since 0.1
     */
    public enum PullRequestDisposition {
        /** The open pull request is closed with a comment naming the reason. */
        CLOSE_WITH_COMMENT("close_with_comment"),

        /** The open pull request is left open. */
        LEAVE_OPEN("leave_open");

        private final String wireName;

        PullRequestDisposition(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the choice in the plan's record */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * What the prepared end answered: the confirmation, or the refusal.
     *
     * @since 0.1
     */
    public sealed interface Decision permits PlanEndActs.Prepared, PlanEndActs.Refused {
    }

    /**
     * The end is offered and classified; the confirmation names what it stops.
     *
     * @param confirmation what the end stops and who chose the pull request's fate
     * @since 0.1
     */
    public record Prepared(Confirmation confirmation) implements Decision {

        /** @throws NullPointerException if the confirmation is {@code null} */
        public Prepared {
            Objects.requireNonNull(confirmation, "confirmation");
        }
    }

    /**
     * The end is not offered.
     *
     * @param refusal why the plan ends not
     * @since 0.1
     */
    public record Refused(PlanActRefusal refusal) implements Decision {

        /** @throws NullPointerException if the refusal is {@code null} */
        public Refused {
            Objects.requireNonNull(refusal, "refusal");
        }
    }

    /**
     * What the end transaction answered: the carried-out end, or the refusal.
     *
     * @since 0.1
     */
    public sealed interface Ended permits Ended.Done, Ended.Refused {

        /**
         * The plan ended: the outcome is written, the directory is archived, the claims on lessons are ended, and the
         * report is handed over. A claim that stays, because the status leaves open whether the plan's files were
         * written, is in neither count and is logged by {@code LessonClaimEnd}.
         *
         * @param confirmation     what the end stopped
         * @param archiveDirectory the archived plan directory {@code archive/<plan_id>/}
         * @param lessonsReleased  the number of lesson claims released
         * @param lessonsLeft      the lessons found claimed by the plan that differed from their digest or could not be
         *                         read by the time they were released, each with its state; they stay as they are. A
         *                         lesson damaged before the end is not among them, because its claim is not trusted, so an
         *                         empty list does not say that every lesson was released: {@code LessonStore.claims()}
         *                         lists the unreadable ones and {@code LessonStore.list()} also those that differ from
         *                         their digest, both without the plan they belong to
         * @since 0.1
         */
        @Builder
        record Done(Confirmation confirmation, Path archiveDirectory, int lessonsReleased,
        List<LessonResolution.Unavailable> lessonsLeft) implements Ended {

            /** @throws NullPointerException if a required component is {@code null} */
            public Done {
                Objects.requireNonNull(confirmation, "confirmation");
                Objects.requireNonNull(archiveDirectory, "archiveDirectory");
                lessonsLeft = List.copyOf(Objects.requireNonNull(lessonsLeft, "lessonsLeft"));
            }
        }

        /**
         * The plan was not ended.
         *
         * @param cause why the end was refused
         * @since 0.1
         */
        record Refused(ScopeEnd.Cause cause) implements Ended {

            /** @throws NullPointerException if the cause is {@code null} */
            public Refused {
                Objects.requireNonNull(cause, "cause");
            }
        }
    }

    /**
     * The facts of the confirmation the operator sees before the end: the outcome the plan will carry, the running work
     * it stops, the operator's choice about the open pull request, and the reason.
     *
     * @param planId      the plan
     * @param outcome     the outcome the end writes
     * @param activity    the plan's activity when the act arrived
     * @param state       the state the plan holds, the position of the running work
     * @param pullRequest the operator's choice about an open pull request
     * @param reason      the operator's reason
     * @since 0.1
     */
    @Builder
    public record Confirmation(String planId, PlanOutcome outcome, WorkflowStatus.Activity activity, String state,
    PullRequestDisposition pullRequest, String reason) {

        /** @throws NullPointerException if a component is {@code null} */
        public Confirmation {
            Objects.requireNonNull(planId, PLAN_ID_ARGUMENT);
            Objects.requireNonNull(outcome, OUTCOME_ARGUMENT);
            Objects.requireNonNull(activity, "activity");
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(pullRequest, "pullRequest");
            Objects.requireNonNull(reason, REASON_ARGUMENT);
        }
    }
}
