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
 * runtime-worker/032): it starts the worker the caller composed through the supervisor, holds the {@code launch} stage's
 * worker for the configured wait and ends it with the supervisor's {@code SIGTERM}, and hands the runner the facts only
 * the runtime can know.
 * <p>
 * The launch composition is the assembly's: it holds the enrolment and the profile, so the adapter takes a
 * {@link Launches} that answers the {@link WorkerStart} for a task and refuses with {@link #NO_LAUNCH} when none is
 * composed. The stream facts — the activity kinds, the usage figures, the pointer resolution and the settings timeout —
 * come from a {@link StreamFacts}, because reading them is the profile's own mapping; the adapter never invents one. A
 * fact no source measured stays {@code null}, and the stage's verdict then fails: the model's report block raises no
 * verdict here.
 * <p>
 * This adapter measures the exit code and the terminating signal from the job's own record, the held-wait
 * {@code SIGTERM}, and the structured result and line format the caller's {@link StreamFacts} read from the job log. It
 * does not measure the relay a worker leaves behind, so the {@code launch} row stays failed on that fact until the
 * supervisor's descendant observation reaches it (ADR runtime-worker/032, Consequences).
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

    private final Duration holdWait;

    private final Duration settleTimeout;

    /**
     * @param jobs         the supervisor operations
     * @param launches     the composition of a worker task's start
     * @param streamFacts  the reader of the job's own stream facts; none measured when absent
     * @param holdWait     how long the {@code launch} stage's worker is held before the {@code SIGTERM}; zero sends none
     * @param settleTimeout how long one job is waited for
     * @throws NullPointerException if a required argument is {@code null}
     */
    @Builder
    public StageWorkerJobs(WorkerJobs jobs, Launches launches, @Nullable StreamFacts streamFacts,
            @Nullable Duration holdWait, @Nullable Duration settleTimeout) {
        this.jobs = Objects.requireNonNull(jobs, "jobs");
        this.launches = Objects.requireNonNull(launches, "launches");
        this.streamFacts = streamFacts == null ? StreamFacts.unmeasured() : streamFacts;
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
        if (!(result instanceof JobRunner.StartResult.Started(var jobId))) {
            return new NotStarted();
        }
        return new WorkerJob(jobs, jobId, task, streamFacts, holdWait, settleTimeout);
    }

    /**
     * The facts of one worker job: the exit code and the terminating signal from its own record, the held-wait
     * {@code SIGTERM} from whether the runtime sent one, and every stream fact the caller's reader measured. A fact no
     * source measured stays unmeasured, so the stage's verdict fails rather than reads the model's block.
     *
     * @param record      the settled record; {@code null} when the job did not settle
     * @param sigtermSent whether the runtime sent the {@code SIGTERM} of a held wait
     * @param stream      the facts the caller's reader measured of the job's log
     * @return the measured facts
     */
    static StageFacts measuredFacts(@Nullable JobRecord record, boolean sigtermSent, StageFacts stream) {
        return StageFacts.builder()
                .exitCode(record == null ? null : record.exitCode())
                .signal(record == null ? null : record.signal())
                .sigtermExitedInHeldWait(sigtermSent ? "SIGTERM".equals(record == null ? null : record.signal()) : null)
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
    private static final class WorkerJob implements StageJob {

        private final WorkerJobs jobs;

        private final JobId jobId;

        private final StageTask task;

        private final StreamFacts streamFacts;

        private final Duration holdWait;

        private final Duration settleTimeout;

        private final AtomicReference<JobRecord> settled = new AtomicReference<>();

        private boolean sigtermSent;

        private WorkerJob(WorkerJobs jobs, JobId jobId, StageTask task, StreamFacts streamFacts, Duration holdWait,
                Duration settleTimeout) {
            this.jobs = jobs;
            this.jobId = jobId;
            this.task = task;
            this.streamFacts = streamFacts;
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
            return measuredFacts(settled.get(), sigtermSent, streamFacts.read(task, jobs.logPath(jobId)));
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
