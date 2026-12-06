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

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.runtime.job.JobLog;
import de.planmarshall.runtime.job.LaunchReport;
import de.planmarshall.runtime.job.WorkerStart;

/**
 * The production {@link StageWorkers} adapter for worker jobs (PM-CLIENT-5, Harness Profiles § Profile Verification; ADR
 * runtime-worker/033): it starts the worker the caller composed through the supervisor, holds the {@code launch} stage's
 * worker for the configured wait and ends it with the supervisor's {@code SIGTERM}, and hands the runner the facts only
 * the runtime can know.
 * <p>
 * The launch composition is the assembly's: it holds the enrolment and the profile, so the adapter takes a
 * {@link Launches} that answers the {@link WorkerStart} for a task and refuses with {@link #NO_LAUNCH} when none is
 * composed. The stream facts — the activity kinds, the usage figures, the pointer resolution and the settings timeout —
 * come from a {@link StreamFacts}, because reading them is the profile's own mapping; the adapter never invents one. The
 * relay measure comes from a {@link Relays}, because the supervisor's descendant observation is the only source of it.
 * A fact no source measured stays {@code null}, and the stage's verdict then fails: the model's report block raises no
 * verdict here.
 * <p>
 * This adapter measures the exit code from the job's own record, the terminating signal from the same record, the
 * held-wait {@code SIGTERM} from whether the runtime sent one and the record's signal, the relay through the caller's
 * observer, and every stream fact the caller's reader measured.
 *
 * @since 0.1
 */
public final class StageWorkerJobs implements StageWorkers {

    /** The refusal of a worker task no composition answered for. */
    public static final String NO_LAUNCH = "worker_launch_absent";

    /** The refusal of a probe handed to this adapter; the probe adapter owns that job kind. */
    public static final String PROBE_NOT_HERE = "probe_adapter_only";

    /** How long one bounded wait is, so a raised cancel and the held wait are read while the job still runs. */
    static final Duration POLL = Duration.ofSeconds(1);

    /** How long past the task's settle timeout the adapter waits, so the supervisor's own bound is the one read. */
    static final Duration SETTLE_MARGIN = Duration.ofSeconds(30);

    private final WorkerJobs jobs;

    private final Launches launches;

    private final StreamFacts streamFacts;

    private final Relays relays;

    private final Duration holdWait;

    private final Duration settleTimeout;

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
        this.settleTimeout = settleTimeout == null ? Duration.ofMinutes(10).plus(SETTLE_MARGIN) : settleTimeout;
    }

    @Override
    public StageJob start(StageTask task) {
        Objects.requireNonNull(task, "task");
        if (task.probe()) {
            return new NotStarted(PROBE_NOT_HERE);
        }
        var request = launches.compose(task);
        if (request == null) {
            return new NotStarted(NO_LAUNCH);
        }
        var result = jobs.start(request);
        if (result instanceof JobRunner.StartResult.Refused(var reason)) {
            return new NotStarted(reason);
        }
        var started = (JobRunner.StartResult.Started) result;
        return new WorkerJob(jobs, started.jobId(), task, streamFacts, relays, holdWait, settleTimeout);
    }

    /**
     * The facts of one worker job: the exit code and the terminating signal from its own record, the held-wait
     * {@code SIGTERM} from whether the runtime sent one, the relay the caller observed, and every stream fact the
     * caller's reader measured. A fact no source measured stays unmeasured, so the stage's verdict fails rather than
     * reads the model's block.
     *
     * @param exitCode   the settled record's exit code; {@code null} when the job did not settle
     * @param signal     the settled record's terminating signal; {@code null} when none ended it
     * @param sigtermSent whether the runtime sent the {@code SIGTERM} of a held wait
     * @param stream     the facts the caller's reader measured of the job's log
     * @param relayLeft  whether the caller observed a relay or a descendant left behind; {@code null} when it could not
     * @return the measured facts
     */
    static StageFacts measuredFacts(@Nullable Long exitCode, @Nullable String signal, boolean sigtermSent,
            StageFacts stream, @Nullable Boolean relayLeft) {
        return StageFacts.builder()
                .exitCode(exitCode)
                .sigtermExitedInHeldWait(sigtermSent && (signal != null || exitCode != null)
                        ? "SIGTERM".equals(signal) : null)
                .relayLeft(relayLeft)
                .resultParsed(stream.resultParsed())
                .everyLineDeclaredFormat(stream.everyLineDeclaredFormat())
                .environmentNames(stream.environmentNames())
                .eventKinds(stream.eventKinds())
                .usageFigures(stream.usageFigures())
                .pointerResolved(stream.pointerResolved())
                .settingsTimeoutMillis(stream.settingsTimeoutMillis())
                .build();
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
         */
        Optional<Boolean> leftBehind(JobId jobId);

        /** @return an observer that measures no relay */
        static Relays unmeasured() {
            return jobId -> Optional.empty();
        }
    }

    /** The job of a worker that never started: no process, no record and no output. */
    private static final class NotStarted implements StageJob {

        private final String output;

        private NotStarted() {
            this("");
        }

        private NotStarted(String output) {
            this.output = output;
        }

        @Override
        public StageJobOutcome await(StageCancellation cancellation) {
            return StageJobOutcome.FAILED;
        }

        @Override
        public String output() {
            return output;
        }

        @Override
        public Long exitCode() {
            return null;
        }

        @Override
        public String signal() {
            return null;
        }

        @Override
        public boolean cancel() {
            return false;
        }
    }

    /** The job of a started worker: its record's facts, its log as the output, the held wait and the runner's cancel. */
    static final class WorkerJob implements StageJob {

        private final WorkerJobs jobs;

        private final JobId jobId;

        private final StageTask task;

        private final StreamFacts streamFacts;

        private final Relays relays;

        private final Duration holdWait;

        private final Duration settleTimeout;

        private final AtomicReference<JobRecord> settled = new AtomicReference<>();

        private boolean sigtermSent;

        WorkerJob(WorkerJobs jobs, JobId jobId, StageTask task, StreamFacts streamFacts, Relays relays,
                Duration holdWait, Duration settleTimeout) {
            this.jobs = jobs;
            this.jobId = jobId;
            this.task = task;
            this.streamFacts = streamFacts;
            this.relays = relays;
            this.holdWait = holdWait;
            this.settleTimeout = settleTimeout;
        }

        @Override
        public StageJobOutcome await(StageCancellation cancellation) {
            var deadline = Instant.now().plus(settleTimeout);
            var held = Instant.now().plus(holdWait);
            while (!cancellation.cancelled()) {
                var entry = jobs.awaitSettled(jobId, POLL);
                if (entry.isPresent()) {
                    settled.set(entry.get());
                    return outcomeOf(entry.get().fate());
                }
                if (!sigtermSent && !holdWait.isZero() && Instant.now().isAfter(held)) {
                    // The held wait: the runtime sends the SIGTERM itself and reads the end off the job's record.
                    jobs.cancel(jobId, JobRunner.CancelCause.ENGINE_CANCEL);
                    sigtermSent = true;
                }
                if (Thread.currentThread().isInterrupted()) {
                    Thread.currentThread().interrupt();
                    cancel();
                    return StageJobOutcome.CANCELLED;
                }
                if (Instant.now().isAfter(deadline)) {
                    cancel();
                    return StageJobOutcome.FAILED;
                }
            }
            cancel();
            return StageJobOutcome.CANCELLED;
        }

        @Override
        public String output() {
            if (new JobLog(jobs.logPath(jobId)).readWhole(0) instanceof JobLog.Complete complete) {
                return switch (complete.reading()) {
                    case LaunchReport.Reported reported -> reported.jobOutput();
                    case LaunchReport.Unreported unreported -> unreported.jobOutput();
                };
            }
            return "";
        }

        @Override
        public Long exitCode() {
            var entry = settled.get();
            return entry == null ? null : entry.exitCode();
        }

        @Override
        public String signal() {
            var entry = settled.get();
            return entry == null ? null : entry.signal();
        }

        @Override
        public boolean cancel() {
            return jobs.cancel(jobId, JobRunner.CancelCause.ENGINE_CANCEL);
        }

        @Override
        public StageFacts facts() {
            var entry = settled.get();
            return measuredFacts(entry == null ? null : entry.exitCode(), entry == null ? null : entry.signal(),
                    sigtermSent, streamFacts.read(task, jobs.logPath(jobId)), relays.leftBehind(jobId).orElse(null));
        }

        private static StageJobOutcome outcomeOf(Fate fate) {
            return switch (fate) {
                case SUCCEEDED -> StageJobOutcome.SUCCEEDED;
                case TIMED_OUT -> StageJobOutcome.TIMED_OUT;
                case CANCELLED -> StageJobOutcome.CANCELLED;
                default -> StageJobOutcome.FAILED;
            };
        }
    }
}
