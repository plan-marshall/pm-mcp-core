/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import de.cuioss.tools.logging.CuiLogger;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.runtime.job.JobLog;
import de.planmarshall.runtime.job.TerminationProtocol;
import de.planmarshall.runtime.job.WorkerStart;
import de.planmarshall.runtime.log.RuntimeLogMessages;

/**
 * The production {@link StageWorkers} adapter for worker jobs (PM-CLIENT-5, Harness Profiles § Profile Verification; ADR
 * runtime-worker/033): it starts the worker the caller composed through the supervisor, holds the {@code launch} stage's
 * worker for the configured wait and ends it with the supervisor's {@code SIGTERM}, and hands the runner the facts only
 * the runtime can know.
 * <p>
 * The launch composition is the assembly's: it holds the enrolment and the profile, so the adapter takes a
 * {@link Launches} that answers the {@link WorkerStart} for a task and refuses with {@link #NO_LAUNCH} when none is
 * composed. The stream facts — the activity kinds, the usage figures, the pointer resolution and the settings timeouts
 * per {@code inline_settings} key — come from a {@link StreamFacts}, because reading them is the profile's own mapping;
 * the adapter never invents one. The relay measure comes from a {@link Relays}, because the supervisor's descendant
 * observation is the only source of it. A fact no source measured stays {@code null}, and the stage's verdict then fails:
 * the model's report block raises no verdict here.
 * <p>
 * This adapter measures the exit code from the job's own record, the terminating signal from the same record, the
 * held-wait end from whether the runtime sent the {@code SIGTERM} and how the record settled, the relay through the
 * caller's observer, and every stream fact the caller's reader measured. The record of an end the runtime asked for
 * settles with the fate {@code CANCELLED} (the engine cancel, outcome row 2); when the runtime sent the held-wait
 * {@code SIGTERM}, the adapter maps that record to {@link StageJobOutcome#ENDED_AT_HELD_WAIT}, so the {@code launch}
 * stage reads the worker's report instead of failing it as a user cancel. The fate stays {@code CANCELLED}: the
 * held-wait end is never recorded as a second fate such as {@code SUCCEEDED}. An explicit cancel that arrives before
 * the settled record is read answers {@link StageJobOutcome#CANCELLED}, and a harness that exits within the settle
 * grace after the {@code SIGTERM} is credited as that end too.
 *
 * @since 0.1
 */
public final class StageWorkerJobs implements StageWorkers {

    private static final CuiLogger LOGGER = new CuiLogger(StageWorkerJobs.class);

    /** The refusal of a worker task no composition answered for. */
    public static final String NO_LAUNCH = "worker_launch_absent";

    /** The refusal of a probe handed to this adapter; the probe adapter owns that job kind. */
    public static final String PROBE_NOT_HERE = "probe_adapter_only";

    /** How long one bounded wait is, so a raised cancel and the held wait are read while the job still runs. */
    static final Duration POLL = Duration.ofSeconds(1);

    /** How long past the task's settle timeout the adapter waits, so the supervisor's own bound is the one read. */
    static final Duration SETTLE_MARGIN = Duration.ofSeconds(30);

    /**
     * The lead before the job's budget at which the held wait ends: the supervisor's termination grace plus a margin, so
     * a worker that handles the {@code SIGTERM} itself still ends before the job's own budget does.
     */
    static final Duration HELD_WAIT_LEAD = TerminationProtocol.GRACE_PERIOD.plusSeconds(1);

    /** How long a cancel is waited for: the longest termination and the drain's margin, so the workspace goes last. */
    static final Duration CANCEL_SETTLE = TerminationProtocol.LONGEST_TERMINATION.plusSeconds(10);

    private final WorkerJobs jobs;

    private final Launches launches;

    private final StreamFacts streamFacts;

    private final Relays relays;

    private final Duration holdWait;

    private final @Nullable Duration settleTimeout;

    /**
     * @param jobs          the supervisor operations
     * @param launches      the composition of a worker task's start
     * @param streamFacts   the reader of the job's own stream facts; none measured when absent
     * @param relays        the observer of the relay a worker left behind; none measured when absent
     * @param holdWait      how long the {@code launch} stage's worker is held before the {@code SIGTERM}; zero sends
     *                      none and a non-positive value sends it on the first read that still finds the job running (a
     *                      test hook)
     * @param settleTimeout how long one job is waited for
     * @throws NullPointerException if a required argument is {@code null}
     */
    @Builder
    public StageWorkerJobs(WorkerJobs jobs, Launches launches, @Nullable StreamFacts streamFacts,
            @Nullable Relays relays, @Nullable Duration holdWait, @Nullable Duration settleTimeout) {
        this.jobs = Objects.requireNonNull(jobs, "jobs");
        this.launches = Objects.requireNonNull(launches, "launches");
        this.streamFacts = streamFacts == null ? StreamFacts.unmeasured() : streamFacts;
        this.relays = relays == null ? Relays.unmeasured() : relays;
        this.holdWait = holdWait == null ? Duration.ZERO : holdWait;
        this.settleTimeout = settleTimeout;
    }

    @Override
    public StageJob start(StageTask task) {
        Objects.requireNonNull(task, "task");
        if (task.probe()) {
            return StageJobSupport.refused(PROBE_NOT_HERE);
        }
        var request = launches.compose(task);
        if (request == null) {
            return StageJobSupport.refused(NO_LAUNCH);
        }
        var startedAt = Instant.now();
        var result = jobs.start(request);
        if (result instanceof JobRunner.StartResult.Refused(var reason)) {
            return StageJobSupport.refused(reason);
        }
        var started = (JobRunner.StartResult.Started) result;
        var settle = settleTimeout != null ? settleTimeout
                : Duration.ofSeconds(request.budgetSeconds()).plus(SETTLE_MARGIN);
        // The held wait is the launch row's: every other stage reads its worker to the end. The budget counts from the
        // spawn, so the time the start call spent waiting for the launch report is not available to the held wait.
        var budget = Duration.ofSeconds(request.budgetSeconds());
        var startup = Duration.between(startedAt, Instant.now());
        var hold = VerificationStages.LAUNCH.equals(task.stage()) ? heldWait(holdWait, budget.minus(startup))
                : Duration.ZERO;
        return new WorkerJob(jobs, started.jobId(), task, streamFacts, relays, new JobLimits(hold, settle, budget));
    }

    /**
     * The boundary of the held wait. A wait past the job's budget would time the job out before the runtime's
     * {@code SIGTERM}, so the fact the launch row measures could never be taken: the wait ends the termination grace and
     * a margin before the budget instead, so the worker still ends after the {@code SIGTERM}. A zero or negative wait is
     * the caller's own hook and is kept.
     *
     * @param hold   the configured held wait
     * @param budget the job's budget
     * @return the held wait as the adapter sends the {@code SIGTERM}
     */
    static Duration heldWait(Duration hold, Duration budget) {
        if (hold.isZero() || hold.isNegative()) {
            return hold;
        }
        var latest = budget.minus(HELD_WAIT_LEAD);
        if (latest.isZero() || latest.isNegative()) {
            latest = Duration.ofMillis(1);
        }
        return hold.compareTo(latest) > 0 ? latest : hold;
    }

    /**
     * The facts of one worker job: the exit code and the terminating signal from its own record, the held-wait
     * {@code SIGTERM} from whether the runtime sent one, the relay the caller observed, and every stream fact the
     * caller's reader measured. A fact no source measured stays unmeasured, so the stage's verdict fails rather than
     * reads the model's block.
     *
     * @param fate       the settled record's fate; {@code null} when the job did not settle
     * @param exitCode   the settled record's exit code; {@code null} when the job did not settle
     * @param signal     the settled record's terminating signal; {@code null} when none ended it
     * @param sigtermSent    whether the runtime sent the {@code SIGTERM} of a held wait
     * @param stream         the facts the caller's reader measured of the job's log
     * @param relayLeft      whether the caller observed a relay or a descendant left behind; {@code null} when it could
     *                       not
     * @return the measured facts
     */
    static StageFacts measuredFacts(@Nullable Fate fate, @Nullable Long exitCode, @Nullable String signal,
            boolean sigtermSent, StageFacts stream, @Nullable Boolean relayLeft) {
        return StageFacts.builder()
                .exitCode(exitCode)
                .sigtermExitedInHeldWait(heldWaitEnd(fate, exitCode, signal, sigtermSent))
                .relayLeft(relayLeft)
                .resultParsed(stream.resultParsed())
                .everyLineDeclaredFormat(stream.everyLineDeclaredFormat())
                .environmentNames(stream.environmentNames())
                .eventKinds(stream.eventKinds())
                .usageFigures(stream.usageFigures())
                .pointerResolved(stream.pointerResolved())
                .settingsTimeoutsMillis(stream.settingsTimeoutsMillis())
                .settingsBudgetMillis(stream.settingsBudgetMillis())
                .sessionId(stream.sessionId())
                .servedModels(stream.servedModels())
                .build();
    }

    /**
     * The held-wait end the runtime measured. Only a record of an end the runtime asked for — the engine cancel, whose
     * fate is {@code CANCELLED} — is a held-wait end: it ended on the runtime's {@code SIGTERM}, or (for a worker that
     * handled the signal and exited cleanly) with no terminating signal within the settle grace. A record of another
     * fate, such as a budget-timeout termination that also ran through the {@code SIGTERM}, did not end at the held wait,
     * whatever signal ended it.
     *
     * @param fate        the settled record's fate; {@code null} when it named none
     * @param exitCode    the settled record's exit code; {@code null} when it named none
     * @param signal      the settled record's terminating signal; {@code null} when none ended it
     * @param sigtermSent whether the runtime sent the {@code SIGTERM} of a held wait
     * @return the measure; {@code null} when the runtime sent no {@code SIGTERM} or the job did not settle
     */
    private static @Nullable Boolean heldWaitEnd(@Nullable Fate fate, @Nullable Long exitCode,
            @Nullable String signal, boolean sigtermSent) {
        if (!sigtermSent || (fate == null && signal == null && exitCode == null)) {
            return null;
        }
        return fate == Fate.CANCELLED && ("SIGTERM".equals(signal) || signal == null);
    }

    /** The composition of one worker task's start, from the assembly that holds the enrolment and the profile. */
    @FunctionalInterface
    public interface Launches {

        /**
         * @param task the stage's worker task, whose working directory the runner bound to the probe workspace
         * @return the composed start; {@code null} when this assembly cannot compose one
         */
        @Nullable
        WorkerStart compose(StageTask task);
    }

    /** The reader of the facts a worker's own log carries, through the profile's mapping. */
    @FunctionalInterface
    public interface StreamFacts {

        /**
         * @param task the stage's task
         * @param log  the settled job's own log
         * @return the facts the log measured; the unmeasured facts when the reader finds none
         * @throws RuntimeException if the reader fails; an implementation may fail with any runtime exception, which
         *                          the adapter logs as a failed measure (never a failed run) and answers unmeasured
         */
        StageFacts read(StageTask task, Path log);

        /** @return a reader that measures no stream fact */
        static StreamFacts unmeasured() {
            return (task, log) -> StageFacts.unmeasured();
        }
    }

    /** The observer of the relay a worker left behind, from the supervisor's descendant observation. */
    @FunctionalInterface
    public interface Relays {

        /**
         * @param jobId the settled job
         * @return whether a relay or a descendant was left behind; empty when the observation could not be made
         * @throws RuntimeException if the observer fails; an implementation may fail with any runtime exception, which
         *                          the adapter logs as a failed measure (never a failed run) and answers no relay
         */
        Optional<Boolean> leftBehind(JobId jobId);

        /** @return an observer that measures no relay */
        static Relays unmeasured() {
            return jobId -> Optional.empty();
        }
    }

    /** The bounds of one worker job: the held wait, the settle timeout and the job's budget. */
    record JobLimits(Duration holdWait, Duration settleTimeout, Duration budget) {

        /** @throws NullPointerException if a bound is {@code null} */
        JobLimits {
            Objects.requireNonNull(holdWait, "holdWait");
            Objects.requireNonNull(settleTimeout, "settleTimeout");
            Objects.requireNonNull(budget, "budget");
        }
    }

    /** The job of a started worker: its record's facts, its log as the output, the held wait and the runner's cancel. */
    static final class WorkerJob implements StageJob {

        private final WorkerJobs jobs;

        private final JobId jobId;

        private final StageTask task;

        private final StreamFacts streamFacts;

        private final Relays relays;

        private final JobLimits limits;

        private final AtomicReference<JobRecord> settled = new AtomicReference<>();

        private boolean sigtermSent;

        private boolean cancelRefused;

        /** Whether a cancel has already spent its full settlement wait, so a cleanup check polls instead of waiting again. */
        private boolean cancelAttempted;

        /** Whether the adapter's own settle deadline ended the wait, so the end is no evidence of the harness's answer. */
        private boolean deadlineReached;

        WorkerJob(WorkerJobs jobs, JobId jobId, StageTask task, StreamFacts streamFacts, Relays relays,
                JobLimits limits) {
            this.jobs = jobs;
            this.jobId = jobId;
            this.task = task;
            this.streamFacts = streamFacts;
            this.relays = relays;
            this.limits = limits;
        }

        /** @return the bounds this job runs under, so a test pins the held wait and the default settle */
        JobLimits limits() {
            return limits;
        }

        @Override
        public StageJobOutcome await(StageCancellation cancellation) {
            var deadline = Instant.now().plus(limits.settleTimeout());
            var held = Instant.now().plus(limits.holdWait());
            while (!cancellation.cancelled()) {
                if (!sigtermSent && !limits.holdWait().isZero() && !Instant.now().isBefore(held)) {
                    // The held wait: the runtime sends the SIGTERM itself and reads the end off the job's record. A
                    // refused cancel (another caller ended the job first) leaves the fact unmeasured, not credited.
                    sigtermSent = jobs.cancel(jobId, JobRunner.CancelCause.ENGINE_CANCEL);
                    cancelRefused = !sigtermSent;
                }
                var entry = jobs.awaitSettled(jobId, pollBefore(held));
                if (entry.isPresent()) {
                    settled.set(entry.get());
                    var outcome = StageJobSupport.outcome(entry.get().fate());
                    // The engine's cancel is also the user cancel's fate; the held-wait SIGTERM the runtime sent is
                    // what separates the two, so the launch row reads the report of an end the runtime asked for.
                    return sigtermSent && outcome == StageJobOutcome.CANCELLED
                            ? StageJobOutcome.ENDED_AT_HELD_WAIT : outcome;
                }
                if (Thread.currentThread().isInterrupted()) {
                    // The settle wait of a cancel returns empty at once on an interrupted thread, so the workspace
                    // would go while the worker is still in its SIGTERM grace. The flag is cleared for that wait and
                    // restored afterwards, so the end is observed before the caller can remove the directory.
                    Thread.interrupted();
                    try {
                        cancel();
                    } finally {
                        Thread.currentThread().interrupt();
                    }
                    return StageJobOutcome.CANCELLED;
                }
                if (Instant.now().isAfter(deadline)) {
                    deadlineReached = true;
                    cancel();
                    return StageJobOutcome.FAILED;
                }
            }
            cancel();
            return StageJobOutcome.CANCELLED;
        }

        /** @return a poll bounded by the held-wait boundary, so a worker that settles before it is read as it ended */
        private Duration pollBefore(Instant held) {
            if (sigtermSent || limits.holdWait().isZero() || cancelRefused) {
                return POLL;
            }
            var remaining = Duration.between(Instant.now(), held);
            if (remaining.compareTo(Duration.ofMillis(1)) < 0) {
                return Duration.ofMillis(1);
            }
            return remaining.compareTo(POLL) < 0 ? remaining : POLL;
        }

        @Override
        public String output() {
            return StageJobSupport.output(new JobLog(jobs.logPath(jobId)), "");
        }

        @Override
        public @Nullable Long exitCode() {
            var entry = settled.get();
            return entry == null ? null : entry.exitCode();
        }

        @Override
        public @Nullable String signal() {
            var entry = settled.get();
            return entry == null ? null : entry.signal();
        }

        @Override
        public boolean cancel() {
            // A held-wait SIGTERM the runtime already sent is the cancel: the supervisor refuses a second one as
            // "already cancelled". A cancel refused for a job that has already settled is no end either, so the record
            // is read after the refusal: the answer then tells a settled job from an unsettled worker, and facts() is
            // measured for the settled one.
            if (!sigtermSent) {
                jobs.cancel(jobId, JobRunner.CancelCause.ENGINE_CANCEL);
            }
            // A cancel is asynchronous: the runner removes the probe workspace after this returns, and the worker's
            // working directory is that workspace, so the end is waited for before the directory can go. The first cancel
            // spends the full bound; a cleanup check after that bound already expired polls for a newly available record
            // instead of waiting a second full bound. The interrupt is cleared for that wait and restored afterwards, so a
            // wait on an interrupted thread still observes the end — the probe adapter's contract. A wait that times out
            // leaves the worker unsettled, and the answer says so instead of claiming an end nobody observed.
            var bound = cancelAttempted ? POLL : CANCEL_SETTLE;
            cancelAttempted = true;
            var wasInterrupted = Thread.interrupted();
            try {
                var entry = jobs.awaitSettled(jobId, bound);
                entry.ifPresent(settled::set);
                return entry.isPresent();
            } finally {
                if (wasInterrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        @Override
        public boolean endObserved() {
            return settled.get() != null;
        }

        @Override
        public StageFacts facts() {
            var entry = settled.get();
            if (entry == null) {
                // The job did not settle: the log may still change and the supervisor may still end descendants, so no
                // reader is called and every fact stays unmeasured.
                return StageFacts.unmeasured();
            }
            return measuredFacts(entry.fate(), entry.exitCode(), entry.signal(), sigtermSent,
                    streamFacts().withSettingsBudget(limits.budget().toMillis()), relayLeft())
                    .withDeadlineReached(deadlineReached);
        }

        /**
         * @return the caller's stream facts; the unmeasured facts when the untrusted log makes the reader throw, so a
         *         failing seam fails its stage and never the run
         */
        @SuppressWarnings("java:S112") // last-resort handler recorded in ADR 035 class (c): the seam is the assembly's,
        // and a throwing read is a failed measure, not a failed run; ADR runtime-worker/033 and Harness Profiles §
        // Profile Verification are context only
        private StageFacts streamFacts() {
            try {
                return streamFacts.read(task, jobs.logPath(jobId));
                // cui-rewrite:disable InvalidExceptionUsageRecipe
            } catch (RuntimeException cause) {
                LOGGER.warn(cause, RuntimeLogMessages.WARN.STAGE_MEASURE_FAILED, task.stage());
                return StageFacts.unmeasured();
            }
        }

        /**
         * @return the caller's relay answer; {@code null} when the observation throws, so the launch row fails on the
         *         missing measure instead of the run ending
         */
        @SuppressWarnings("java:S112") // last-resort handler recorded in ADR 035 class (c): the seam is the assembly's,
        // and a throwing observation is no measure, not a failed run; ADR runtime-worker/033 and Harness Profiles §
        // Profile Verification are context only
        private @Nullable Boolean relayLeft() {
            try {
                return relays.leftBehind(jobId).orElse(null);
                // cui-rewrite:disable InvalidExceptionUsageRecipe
            } catch (RuntimeException cause) {
                LOGGER.warn(cause, RuntimeLogMessages.WARN.STAGE_MEASURE_FAILED, task.stage());
                return null;
            }
        }
    }
}
