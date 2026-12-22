/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.WaitSlicePort;
import de.planmarshall.core.store.CiWaitRecord;
import de.planmarshall.core.store.WaitReason;

/**
 * The observing writer of the CI-wait record ({@link CiWaitRecord}, the {@code ci_waits} member of the workflow state
 * store) and the wait-slice writer of the CI, analysis and merge-queue waits (Phase Workflows § Merge Path item 4;
 * Timeouts § CI Wait, § {@code Retry-After} Cap, § Merge-Queue Landing Wait; Job Runtime § Wait Attribution).
 * <p>
 * On entry into a CI or analysis wait, {@link #open(Instant, Duration)} opens the record with the instant the wait
 * began and the expected duration taken as a value from the seeded CI wait budget. After that,
 * {@link #observe(CiWaitRecord, Instant, boolean, Instant, String, WaitSlicePort)} writes each observed change of the
 * head's check runs, or of the provider's analysis, as the record's last observed change, leaves it as it was on an
 * unchanged observation, and records a stated {@code Retry-After} or rate-limit reset as a deferral honoured up to the
 * cap {@link CiWaitRecord#RETRY_AFTER_CAP}, which is 3600 seconds. The deferred time is handed to the
 * {@link WaitSlicePort} as a {@link WaitReason#PROVIDER_RATE_LIMIT} slice that stays open until the next observation
 * or the end of the wait closes it.
 * <p>
 * The CI and analysis waits keep no deadline and their route unchanged ({@link WaitKind#CI}, {@link WaitKind#ANALYSIS});
 * the merge-queue landing wait keeps its stall-based deadline ({@link #mergeQueueWait}) and enters
 * {@code finalize.merge-queue-exit} on {@code timed_out}, which records no merge verdict
 * ({@link QueueOutcome#verdict()}, {@link QueueOutcome#recorded()}): only an observed {@code merged}, {@code ejected}
 * or {@code closed} is a verdict, and a membership that cannot be observed, as after an
 * {@code enqueued_indeterminate} enqueue, is never progress and runs into the stall bound. The detection of a stall
 * over the CI-wait record, the hold {@code overdue} and {@code PM-WATCH-LIFE-2} stay {@code PLAN-CL-19}'s.
 * <p>
 * The type returns records and calls the {@link WaitSlicePort}; it writes no store itself. The caller stores the
 * returned {@link CiWaitRecord} in the workflow state store.
 *
 * @since 0.1
 */
@UtilityClass
public class CiWaitObservation {

    /** The state a CI wait keeps resting in. */
    public static final String CI_WAIT_STATE = "finalize.concurrent-wait";

    /** The state an analysis wait keeps resting in. */
    public static final String ANALYSIS_WAIT_STATE = "finalize.concurrent-wait";

    /** The state of the merge-queue landing wait. */
    public static final String MERGE_QUEUE_WAIT_STATE = "finalize.merge-queue-wait";

    /** The state the merge-queue landing wait enters on {@code timed_out}. */
    public static final String MERGE_QUEUE_EXIT_STATE = "finalize.merge-queue-exit";

    /** The selector a merged queue entry continues at. */
    public static final String NEXT_STEP_STATE = "finalize.next-step";

    /** The compiled stall fallback of the merge-queue landing wait: 3600 seconds. */
    public static final Duration MERGE_QUEUE_STALL_FALLBACK = Duration.ofSeconds(3_600L);

    /** The recorded form of an outcome that is no verdict. */
    public static final String NO_VERDICT = "no_verdict";

    /** What one poll of the merge-queue landing wait observed of the pull request and its queue entry. */
    public enum QueueObservation {
        /** The pull request is observed in the queue. */
        QUEUED,
        /** The pull request is observed merged. */
        MERGED,
        /** The pull request is observed open and not queued. */
        EJECTED,
        /** The pull request is observed closed. */
        CLOSED,
        /** The queue membership cannot be observed. */
        UNOBSERVABLE
    }

    /** The closed outcomes of one poll of the merge-queue landing wait. */
    public enum QueueOutcome {
        /** The wait goes on: no terminal outcome was observed and the stall deadline is not reached. */
        WAITING("waiting", false),
        /** The pull request merged. */
        MERGED("merged", true),
        /** The pull request left the queue and is still open. */
        EJECTED("ejected", true),
        /** The pull request was closed. */
        CLOSED("closed", true),
        /** No progress was observed for the stall span: a no-verdict outcome. */
        TIMED_OUT("timed_out", false);

        private final String wireName;
        private final boolean verdict;

        QueueOutcome(String wireName, boolean verdict) {
            this.wireName = wireName;
            this.verdict = verdict;
        }

        /** @return the wire name of the outcome */
        public String wireName() {
            return wireName;
        }

        /** @return whether the outcome is a verdict on the merge; a running wait and {@code timed_out} are none */
        public boolean verdict() {
            return verdict;
        }

        /** @return the outcome as recorded: {@code timed_out} is recorded {@code no_verdict}, every other its wire name */
        public String recorded() {
            return this == TIMED_OUT ? NO_VERDICT : wireName;
        }
    }

    /** The closed waits whose slices the writer records. */
    public enum WaitKind {
        /** The CI constituent of the composite waits. */
        CI("ci"),
        /** The analysis constituent of the composite waits. */
        ANALYSIS("analysis"),
        /** The merge-queue landing wait. */
        MERGE_QUEUE("merge_queue");

        private final String wireName;

        WaitKind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the wait kind */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The route of a wait kind: the state it rests in and whether it has a deadline.
     *
     * @param state       the state the wait rests in
     * @param hasDeadline whether the wait has a deadline
     * @since 0.1
     */
    public record WaitRoute(String state, boolean hasDeadline) {

        /**
         * @throws NullPointerException if the state is {@code null}
         */
        public WaitRoute {
            Objects.requireNonNull(state, "state");
        }
    }

    /**
     * The outcome of observing a merge-queue landing wait.
     *
     * @param outcome        the closed outcome of the poll
     * @param targetState    the state the wait routes to
     * @param lastProgressAt the instant of the last observed progress, restarted by progress
     * @param stallDeadline  the instant the stall deadline is reached
     * @since 0.1
     */
    @Builder
    public record MergeQueueWait(QueueOutcome outcome, String targetState, Instant lastProgressAt,
    Instant stallDeadline) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public MergeQueueWait {
            Objects.requireNonNull(outcome, "outcome");
            Objects.requireNonNull(targetState, "targetState");
            Objects.requireNonNull(lastProgressAt, "lastProgressAt");
            Objects.requireNonNull(stallDeadline, "stallDeadline");
        }

        /** @return whether the stall deadline expired */
        public boolean timedOut() {
            return outcome == QueueOutcome.TIMED_OUT;
        }
    }

    /**
     * Opens the CI-wait record on entry into a CI or analysis wait.
     *
     * @param beganAt          the instant the wait began
     * @param expectedDuration the expected duration, a value from the seeded budget
     * @return the opened record
     */
    public static CiWaitRecord open(Instant beganAt, Duration expectedDuration) {
        Objects.requireNonNull(beganAt, "beganAt");
        Objects.requireNonNull(expectedDuration, "expectedDuration");
        return CiWaitRecord.builder().expectedDuration(expectedDuration).since(beganAt)
                .lastObservedChange(beganAt).observedAt(beganAt).retryAfter(null).build();
    }

    /**
     * Writes one observation of the CI or analysis wait. An observed change moves the last observed change; an
     * unchanged observation leaves it; a stated deferral is honoured up to the cap and handed to the port as a
     * {@link WaitReason#PROVIDER_RATE_LIMIT} slice.
     *
     * @param current           the current record
     * @param observedAt        the instant of the observation
     * @param changed           whether the observation saw a change
     * @param statedRetryAfter  the stated deferral instant; {@code null} when none
     * @param slicePrefix       the prefix of the wait's slice id
     * @param port              the wait-slice port
     * @return the record after the observation
     */
    public static CiWaitRecord observe(CiWaitRecord current, Instant observedAt, boolean changed,
            @Nullable Instant statedRetryAfter, String slicePrefix, WaitSlicePort port) {
        Objects.requireNonNull(current, "current");
        Objects.requireNonNull(observedAt, "observedAt");
        Objects.requireNonNull(slicePrefix, "slicePrefix");
        Objects.requireNonNull(port, "port");
        var next = current.observe(observedAt, changed, statedRetryAfter);
        var priorDeferral = current.deferral();
        if (priorDeferral.isPresent() && priorDeferral.get().isAfter(current.observedAt())) {
            var endedAt = priorDeferral.get().isBefore(observedAt) ? priorDeferral.get() : observedAt;
            port.close(deferralSliceId(slicePrefix, current.observedAt()), endedAt);
        }
        var deferral = next.deferral();
        if (deferral.isPresent() && deferral.get().isAfter(observedAt)) {
            port.open(deferralSliceId(slicePrefix, observedAt), WaitReason.PROVIDER_RATE_LIMIT, observedAt);
        }
        return next;
    }

    /**
     * Closes an open deferral slice when the wait ends before polling resumes.
     *
     * @param slicePrefix the prefix of the wait's slice id
     * @param waitRecord  the current CI-wait record; closes nothing when no deferral is in force
     * @param endedAt     the instant the wait ended
     * @param port        the wait-slice port
     */
    public static void closeDeferral(String slicePrefix, CiWaitRecord waitRecord, Instant endedAt, WaitSlicePort port) {
        Objects.requireNonNull(slicePrefix, "slicePrefix");
        Objects.requireNonNull(waitRecord, "waitRecord");
        Objects.requireNonNull(endedAt, "endedAt");
        Objects.requireNonNull(port, "port");
        var deferral = waitRecord.deferral();
        if (deferral.isPresent() && deferral.get().isAfter(waitRecord.observedAt())) {
            var closeAt = deferral.get().isBefore(endedAt) ? deferral.get() : endedAt;
            port.close(deferralSliceId(slicePrefix, waitRecord.observedAt()), closeAt);
        }
    }

    private static String deferralSliceId(String slicePrefix, Instant statedAt) {
        return slicePrefix + ":" + WaitReason.PROVIDER_RATE_LIMIT.wireName() + "@"
                + statedAt.getEpochSecond() + "." + statedAt.getNano();
    }

    /**
     * Opens a wait slice on entry into a wait.
     *
     * @param sliceId the stable id of the wait
     * @param kind    the wait kind
     * @param at      the instant the wait began
     * @param port    the wait-slice port
     */
    public static void enter(String sliceId, WaitKind kind, Instant at, WaitSlicePort port) {
        Objects.requireNonNull(sliceId, "sliceId");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(port, "port");
        port.open(sliceId, reasonOf(kind), at);
    }

    /**
     * Closes a wait slice on leaving the wait.
     *
     * @param sliceId the stable id of the wait
     * @param at      the instant the wait ended
     * @param port    the wait-slice port
     */
    public static void leave(String sliceId, Instant at, WaitSlicePort port) {
        Objects.requireNonNull(sliceId, "sliceId");
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(port, "port");
        port.close(sliceId, at);
    }

    /**
     * @param kind a wait kind
     * @return the route of that wait: the resting state and whether it has a deadline
     */
    public static WaitRoute route(WaitKind kind) {
        Objects.requireNonNull(kind, "kind");
        return switch (kind) {
            case CI -> new WaitRoute(CI_WAIT_STATE, false);
            case ANALYSIS -> new WaitRoute(ANALYSIS_WAIT_STATE, false);
            case MERGE_QUEUE -> new WaitRoute(MERGE_QUEUE_WAIT_STATE, true);
        };
    }

    /**
     * Observes one poll of the merge-queue landing wait whose pull request is observed in the queue: progress
     * restarts the stall clock, and no progress for twice the queue's check-response timeout (the compiled fallback
     * when the provider states none) ends it {@code timed_out} in {@code finalize.merge-queue-exit}.
     *
     * @param lastProgressAt      the instant of the last observed progress
     * @param progress            whether this observation saw progress (a change of queue position or entry state)
     * @param now                 the instant of the observation
     * @param checkResponseTimeout the queue's check-response timeout; {@code null} when the provider states none
     * @return the wait outcome
     */
    public static MergeQueueWait mergeQueueWait(Instant lastProgressAt, boolean progress, Instant now,
            @Nullable Duration checkResponseTimeout) {
        return mergeQueueWait(lastProgressAt, QueueObservation.QUEUED, progress, now, checkResponseTimeout);
    }

    /**
     * Observes one poll of the merge-queue landing wait. An observed {@code merged}, an open pull request that is not
     * queued ({@code ejected}) and a closed one are terminal verdicts. A queued pull request restarts the stall clock
     * on progress; a membership that cannot be observed is never progress, whatever the caller states, so a wait
     * entered after {@code enqueued_indeterminate} ends {@code timed_out} when nothing is observed for the stall span,
     * never {@code merged} or {@code ejected}.
     *
     * @param lastProgressAt      the instant of the last observed progress
     * @param observation         what this poll observed of the pull request and its queue entry
     * @param progress            whether this observation saw progress (a change of queue position or entry state)
     * @param now                 the instant of the observation
     * @param checkResponseTimeout the queue's check-response timeout; {@code null} when the provider states none
     * @return the wait outcome
     */
    public static MergeQueueWait mergeQueueWait(Instant lastProgressAt, QueueObservation observation,
            boolean progress, Instant now, @Nullable Duration checkResponseTimeout) {
        Objects.requireNonNull(lastProgressAt, "lastProgressAt");
        Objects.requireNonNull(observation, "observation");
        Objects.requireNonNull(now, "now");
        var span = stallSpan(checkResponseTimeout);
        var observedProgress = progress && observation == QueueObservation.QUEUED;
        var effectiveLastProgress = observedProgress ? now : lastProgressAt;
        var deadline = effectiveLastProgress.plus(span);
        var outcome = switch (observation) {
            case MERGED -> QueueOutcome.MERGED;
            case EJECTED -> QueueOutcome.EJECTED;
            case CLOSED -> QueueOutcome.CLOSED;
            case QUEUED, UNOBSERVABLE -> !observedProgress && !now.isBefore(deadline) ? QueueOutcome.TIMED_OUT
                    : QueueOutcome.WAITING;
        };
        var targetState = switch (outcome) {
            case WAITING -> MERGE_QUEUE_WAIT_STATE;
            case MERGED -> NEXT_STEP_STATE;
            case EJECTED, CLOSED, TIMED_OUT -> MERGE_QUEUE_EXIT_STATE;
        };
        return new MergeQueueWait(outcome, targetState, effectiveLastProgress, deadline);
    }

    private static Duration stallSpan(@Nullable Duration checkResponseTimeout) {
        if (checkResponseTimeout == null || checkResponseTimeout.isZero() || checkResponseTimeout.isNegative()) {
            return MERGE_QUEUE_STALL_FALLBACK;
        }
        return checkResponseTimeout.multipliedBy(2);
    }

    private static WaitReason reasonOf(WaitKind kind) {
        return switch (kind) {
            case CI, ANALYSIS -> WaitReason.CI;
            case MERGE_QUEUE -> WaitReason.MERGE_QUEUE;
        };
    }
}
