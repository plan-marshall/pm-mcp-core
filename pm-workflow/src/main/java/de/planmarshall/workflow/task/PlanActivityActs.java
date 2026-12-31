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

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.spi.WorkerEndPort;
import de.planmarshall.core.spi.WorkerEndPort.EndResult;
import de.planmarshall.core.store.JournalRecovery;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.TransactionJournal;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.engine.MergeSection;
import de.planmarshall.workflow.engine.WaitSlices;
import de.planmarshall.workflow.epic.PlanFollow;

/**
 * The operator's acts on a plan's activity (PM-WF-23; Runtime Lifecycle § Pausing and Starting a Plan): {@code pause}
 * writes the plan's {@code pause} record, {@code start} clears it and withdraws a pause that has not reached its point
 * yet.
 * <p>
 * The status write and the act's audit record are one {@link ScopeTransaction} of the plan scope, opened under the
 * plan's lock, so a crash between them leaves the old status readable and the recovery completes the write. The
 * activity is derived on read from the record ({@link WorkflowStatus#activity()}): a running plan offers the pause, a
 * pausing or paused plan offers the start, and an ended plan offers neither. An act the activity does not offer is a
 * {@link Result.Refused} naming the current activity; it writes nothing and is not audited.
 * <p>
 * A pause at the point {@code now} additionally withdraws the plan's running tasks through
 * {@link TaskProtocol#pausePlan(String, Instant)} and issues one {@link WorkerEndPort} request of the kind
 * {@link WorkerEndPort#PAUSE_AT_ONCE} after the pause record is durable — unless the plan stands in one of the merge
 * path's non-waiting states ({@link MergeSection#drains(String)}): there the record stays {@code pausing}, nothing is
 * withdrawn or cancelled, and the engine holds and stamps {@code reached_at} when the plan leaves the section. A worker
 * end the runtime refuses is answered as {@link Result.WorkersNotEnded}, never as {@link Result.Done}. The points
 * {@code after_task} and
 * {@code after_phase} leave {@code reached_at} open, so the engine holds the plan when its transition reaches the
 * point. The act announces nothing: the {@code activity.changed} event and the routes belong to the assembly.
 * <p>
 * The withdrawal runs after the transaction committed and outside the plan's lock: the pause record is the durable
 * statement of the operator's intent, and {@code TaskProtocol.pausePlan} takes the queue transaction's own lock, which
 * the plan's lock precedes, never follows. A withdrawal that fails therefore leaves the pause written and audited and
 * the failure reaches the caller, which is the fail-closed direction: the plan is paused and the running tasks are not
 * silently left in a running plan.
 *
 * @since 0.1
 */
public final class PlanActivityActs {

    private final Path base;
    private final String projectId;
    private final LockManager locks;
    private final AuditSink audit;
    private final Clock clock;
    private final TaskProtocol protocol;
    private final WorkerEndPort workers;
    @Nullable
    private final PlanFollow follow;
    @Nullable
    private final WaitSlices waits;

    /**
     * @param base      the base directory of the runtime, below which the plan stores lie
     * @param projectId the project whose plan the acts address
     * @param locks     the lock manager of the runtime
     * @param audit     where the act's audit record is handed over
     * @param clock     the clock of the transaction ids
     * @param protocol  the task protocol that withdraws the running tasks of a pause at once
     * @param workers   the runtime's worker end path
     * @throws NullPointerException if an argument is {@code null}
     */
    public PlanActivityActs(Path base, String projectId, LockManager locks, AuditSink audit, Clock clock,
            TaskProtocol protocol, WorkerEndPort workers) {
        this(base, projectId, locks, audit, clock, protocol, workers, null);
    }

    /**
     * @param base      the base directory of the runtime, below which the plan stores lie
     * @param projectId the project whose plan the acts address
     * @param locks     the lock manager of the runtime
     * @param audit     where the act's audit record is handed over
     * @param clock     the clock of the transaction ids
     * @param protocol  the task protocol that withdraws the running tasks of a pause at once
     * @param workers   the runtime's worker end path
     * @param follow    the epic-follow seam; {@code null} when the plan is not followed
     * @throws NullPointerException if a required argument is {@code null}
     */
    @SuppressWarnings("java:S107") // the act's runtime seams stay explicit collaborators, as in the base constructor
    public PlanActivityActs(Path base, String projectId, LockManager locks, AuditSink audit, Clock clock,
            TaskProtocol protocol, WorkerEndPort workers, @Nullable PlanFollow follow) {
        this(base, projectId, locks, audit, clock, protocol, workers, follow, null);
    }

    /**
     * @param base      the base directory of the runtime, below which the plan stores lie
     * @param projectId the project whose plan the acts address
     * @param locks     the lock manager of the runtime
     * @param audit     where the act's audit record is handed over
     * @param clock     the clock of the transaction ids
     * @param protocol  the task protocol that withdraws the running tasks of a pause at once
     * @param workers   the runtime's worker end path
     * @param follow    the epic-follow seam; {@code null} when the plan is not followed
     * @param waits     the wait-slice seam that records the operator's pause; {@code null} when no metrics store is wired
     * @throws NullPointerException if a required argument is {@code null}
     */
    @SuppressWarnings("java:S107") // the act's runtime seams stay explicit collaborators, as in the base constructor
    public PlanActivityActs(Path base, String projectId, LockManager locks, AuditSink audit, Clock clock,
            TaskProtocol protocol, WorkerEndPort workers, @Nullable PlanFollow follow, @Nullable WaitSlices waits) {
        this.base = Objects.requireNonNull(base, "base");
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.locks = Objects.requireNonNull(locks, "locks");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.protocol = Objects.requireNonNull(protocol, "protocol");
        this.workers = Objects.requireNonNull(workers, "workers");
        this.follow = follow;
        this.waits = waits;
    }

    /**
     * Pauses the plan at the point the operator names.
     *
     * @param planId   the plan
     * @param point    where the plan holds: {@code now}, {@code after_task} or {@code after_phase}
     * @param channel  the channel of the act: {@code cli} or {@code web}
     * @param deviceId the paired device of a {@code web} act; {@code null} on the {@code cli} channel
     * @param at              the instant of the act
     * @param projectReleased whether the project is released now, handed in by the caller
     * @return the act carried out, or its refusal naming the plan's current activity
     * @throws NullPointerException     if a required argument is {@code null}
     * @throws IllegalArgumentException if the point, the channel or the device lies outside the schema; the schema is
     *                                  checked before the activity, so a malformed act is refused as such whatever the
     *                                  plan's activity
     * @throws IllegalStateException    if the plan has no status document, so it has no activity to act on
     */
    public Result pause(String planId, String point, String channel, @Nullable String deviceId, Instant at,
            boolean projectReleased) {
        return pause(planId, point, channel, deviceId, at, projectReleased, ScopeTransaction.StepHook.NONE);
    }

    /** The pause with the crash-consistency seam of the transaction, which the crash test stops at a boundary. */
    Result pause(String planId, String point, String channel, @Nullable String deviceId, Instant at,
            boolean projectReleased, ScopeTransaction.StepHook hook) {
        Objects.requireNonNull(planId, "planId");
        Objects.requireNonNull(at, "at");
        // The schema is checked before the plan is read, so both acts answer a malformed act the same way.
        var requested = PlanPauseRecord.builder()
                .point(point)
                .requestedAt(at)
                .reachedAt(PlanPauseRecord.NOW.equals(point) ? at : null)
                .channel(channel)
                .deviceId(deviceId)
                .build();
        var scope = JournalScope.plan(base, projectId, planId);
        var store = new WorkflowStatusStore(scope);
        var draining = false;
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            recover(lock, scope, planId);
            var status = requireStatus(store, planId);
            var activity = status.activity();
            if (projectReleased) {
                return new Result.Refused(PlanActRefusal.PROJECT_RELEASED, activity.orElse(null));
            }
            if (activity.isEmpty()) {
                return new Result.Refused(PlanActRefusal.PLAN_ENDED, null);
            }
            if (activity.get() != WorkflowStatus.Activity.RUNNING) {
                return new Result.Refused(PlanActRefusal.ACT_NOT_AVAILABLE, activity.get());
            }
            // A pause at once in the merge section's non-waiting states does not cancel a running rebase or merge: the
            // plan keeps the record pausing, drains the section, and holds when it leaves it. The section's waits hold
            // at once like any other state.
            draining = PlanPauseRecord.NOW.equals(point) && MergeSection.drains(status.state());
            var pause = draining
                    ? PlanPauseRecord.builder().point(point).requestedAt(at).reachedAt(null).channel(channel)
                    .deviceId(deviceId).build()
                    : requested;
            var transaction = ScopeTransaction.open(lock, scope, audit, clock, hook);
            store.write(transaction, status.withPause(pause).withUpdatedAt(at));
            transaction.owe(AuditEvent.planPaused(planId, point, channel, deviceId,
                    transaction.recordId().value()));
            transaction.commit();
        }
        Result result = new Result.Done();
        if (PlanPauseRecord.NOW.equals(point) && !draining) {
            protocol.pausePlan(planId, at);
            switch (workers.end(new WorkerEndPort.EndRequest(planId, WorkerEndPort.PAUSE_AT_ONCE, at))) {
                case EndResult.Refused(String reason) -> result = new Result.WorkersNotEnded(reason);
                case EndResult.Ended _ -> {
                    // the workers and jobs the pause ended are the port's answer; the plan's record is durable already
                }
            }
        }
        if (follow != null) {
            var newActivity = !draining && requested.reachedAt() != null
                    ? WorkflowStatus.Activity.PAUSED
                    : WorkflowStatus.Activity.PAUSING;
            follow.onActivity(planId, newActivity, channel, deviceId, at);
        }
        return result;
    }

    /**
     * Starts a paused or pausing plan: the pause record is cleared, so a withdrawn task is offered again and a job
     * state whose job the pause cancelled enters its job again.
     *
     * @param planId   the plan
     * @param channel  the channel of the act: {@code cli} or {@code web}
     * @param deviceId the paired device of a {@code web} act; {@code null} on the {@code cli} channel
     * @param at              the instant of the act
     * @param projectReleased whether the project is released now, handed in by the caller
     * @return the act carried out, or its refusal naming the plan's current activity
     * @throws NullPointerException     if a required argument is {@code null}
     * @throws IllegalArgumentException if the channel or the device lies outside the schema
     * @throws IllegalStateException    if the plan has no status document, so it has no activity to act on
     */
    public Result start(String planId, String channel, @Nullable String deviceId, Instant at, boolean projectReleased) {
        Objects.requireNonNull(planId, "planId");
        Objects.requireNonNull(at, "at");
        requireChannel(channel, deviceId);
        var scope = JournalScope.plan(base, projectId, planId);
        var store = new WorkflowStatusStore(scope);
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            recover(lock, scope, planId);
            var status = requireStatus(store, planId);
            var activity = status.activity();
            if (projectReleased) {
                return new Result.Refused(PlanActRefusal.PROJECT_RELEASED, activity.orElse(null));
            }
            if (activity.isEmpty()) {
                return new Result.Refused(PlanActRefusal.PLAN_ENDED, null);
            }
            if (activity.get() == WorkflowStatus.Activity.RUNNING) {
                return new Result.Refused(PlanActRefusal.ACT_NOT_AVAILABLE, activity.get());
            }
            var transaction = ScopeTransaction.open(lock, scope, audit, clock);
            // A pause at once cancelled the plan's jobs: the bindings it left would keep the engine from entering the job
            // state again, so the start clears them and the state starts its job once more. A pause after a task or a
            // phase cancelled nothing, and its bindings stay.
            var oldPause = status.pauseRecord();
            var cancelledJobs = oldPause.map(PlanPauseRecord::point).filter(PlanPauseRecord.NOW::equals)
                    .isPresent();
            if (waits != null && oldPause.isPresent() && oldPause.get().reachedAt() != null) {
                var phase = MetricsRow.Phase.fromWireName(status.phase()).orElse(null);
                if (phase != null) {
                    waits.close(transaction, WaitReason.PAUSED, phase, oldPause.get().reachedAt(), at);
                }
            }
            var cleared = cancelledJobs
                    ? status.toBuilder().pause(null).activeJob(null).activeJobs(Map.of()).build()
                    : status.withPause(null);
            store.write(transaction, cleared.withUpdatedAt(at));
            transaction.owe(AuditEvent.planStarted(planId, channel, deviceId, transaction.recordId().value()));
            transaction.commit();
        }
        if (follow != null) {
            follow.onActivity(planId, WorkflowStatus.Activity.RUNNING, channel, deviceId, at);
        }
        return new Result.Done();
    }

    /**
     * The act's channel and device pass the pause record's own checks, which own the schema's channel set, the web-only
     * rule and the device grammar; a start writes no record but obeys the same rule.
     */
    private static void requireChannel(String channel, @Nullable String deviceId) {
        PlanPauseRecord.requireSource(channel, deviceId);
    }

    private static WorkflowStatus requireStatus(WorkflowStatusStore store, String planId) {
        return store.read().orElseThrow(() -> new IllegalStateException(
                "The plan %s has no status document".formatted(planId)));
    }

    /**
     * Rolls a pending journal of the plan forward under the plan's lock before the act reads the status, so an act after
     * a write that stopped, or after an audit delivery that failed and left the record owed, is served instead of
     * refused by the next transaction. A journal whose roll-forward breaks its invariant is the store's refusal, and
     * nothing of the act is written.
     */
    private void recover(LockTransaction lock, JournalScope scope, String planId) {
        if (JournalRecovery.recover(lock, scope, audit) instanceof JournalRecovery.InvariantViolation violation) {
            throw StoreRefusal.unreadable(scope.journalFile(), TransactionJournal.FORMAT_VERSION,
                    "the journal of the plan %s could not be rolled forward: %s".formatted(planId, violation.stores()),
                    null);
        }
    }

    /**
     * What one act returns: carried out, or refused with the activity that refused it.
     *
     * @since 0.1
     */
    public sealed interface Result permits Result.Done, Result.Refused, Result.WorkersNotEnded {

        /**
         * The act was written; the plan's activity changed as the act names.
         *
         * @since 0.1
         */
        record Done() implements Result {
        }

        /**
         * The pause record was written, but the runtime refused the worker end it asked for: the plan is paused and the
         * refusal is the caller's, never a silent success (the port promises that no request is silently ignored).
         *
         * @param reason why the runtime maps the request kind onto no end cause
         * @since 0.1
         */
        record WorkersNotEnded(String reason) implements Result {

            /** @throws NullPointerException if the reason is {@code null} */
            public WorkersNotEnded {
                Objects.requireNonNull(reason, "reason");
            }
        }

        /**
         * The act was refused; nothing was written and nothing was audited.
         *
         * @param refusal         why the act was refused
         * @param currentActivity the plan's activity when the act arrived; {@code null} when the plan has ended
         * @since 0.1
         */
        record Refused(PlanActRefusal refusal, WorkflowStatus.@Nullable Activity currentActivity)
                implements Result {

            /**
             * @throws NullPointerException if the refusal is {@code null}
             */
            public Refused {
                Objects.requireNonNull(refusal, "refusal");
            }

            /**
             * @return the current activity by its wire name, or {@code ended} when the plan has ended and so has no
             *         activity
             */
            public String activityName() {
                return currentActivity == null ? "ended" : currentActivity.wireName();
            }
        }
    }
}
