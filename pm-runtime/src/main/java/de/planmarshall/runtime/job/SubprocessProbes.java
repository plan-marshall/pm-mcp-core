/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import lombok.Builder;

import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.runtime.job.ProbeCandidate.DigestedFile;
import de.planmarshall.runtime.job.ProbeCandidate.JobPrivate;
import de.planmarshall.runtime.verify.StageCancellation;
import de.planmarshall.runtime.verify.StageFacts;
import de.planmarshall.runtime.verify.StageJob;
import de.planmarshall.runtime.verify.StageJobOutcome;
import de.planmarshall.runtime.verify.StageTask;
import de.planmarshall.runtime.verify.StageWorkers;

/**
 * The production {@link StageWorkers} adapter for probe jobs (PM-CLIENT-5, Harness Profiles § Profile Verification;
 * PM-EXEC-1, PM-EXEC-3): it digests the task's executable, verifies the probe against its candidate record and starts it
 * through {@link SubprocessJobRunner#startProbe}, or starts nothing when the executable is not a regular file.
 * <p>
 * The probe runs under the fixed budget of its {@link ProbeCandidate.Kind} ({@link ProbeBudget}), never under a learned
 * one: a probe runs before its program is enrolled. A probe of the machine always runs in its own job-private directory,
 * so the task's working directory does not reach the job. The port is reached only after the runner's or the scanner's
 * consent gate, so the start passes {@code consented = true}: this adapter is never called for an unconsented probe.
 * <p>
 * A worker job is not a probe and is refused: the supervisor starts the stages' worker jobs, and this adapter names the
 * one job kind it owns.
 *
 * @since 0.1
 */
public final class SubprocessProbes implements StageWorkers {

    /** How long past its budget a settled record is awaited, so the budget's own end is read and not a shorter wait. */
    static final Duration SETTLE_MARGIN = Duration.ofSeconds(30);

    /** The output of a probe that never started. */
    static final String NEVER_STARTED = "";

    private final SubprocessJobRunner runner;

    private final Scope scope;

    private final JobRecordStore store;

    /**
     * @param runner the job runner that starts the probe
     * @param scope  the scope that owns the probe job: the machine, or an onboarding entry
     * @param base   the base directory of the runtime, below which the probe's record and log lie
     * @throws IllegalArgumentException if the scope is neither the machine nor an onboarding entry
     * @throws NullPointerException     if an argument is {@code null}
     */
    @Builder
    public SubprocessProbes(SubprocessJobRunner runner, Scope scope, Path base) {
        this.runner = Objects.requireNonNull(runner, "runner");
        this.scope = Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(base, "base");
        this.store = switch (scope.type()) {
            case MACHINE -> JobRecordStore.ofMachine(base);
            case ENTRY -> JobRecordStore.ofEntry(base, Objects.requireNonNull(scope.id(), "scope.id"));
            default -> throw new IllegalArgumentException("A probe belongs to the machine or an onboarding entry: "
                    + scope.type().wireName());
        };
    }

    @Override
    public StageJob start(StageTask task) {
        Objects.requireNonNull(task, "task");
        if (!task.probe()) {
            return new NeverStarted("worker_adapter_absent");
        }
        var executable = resolve(Path.of(task.argv().getFirst()));
        if (!(FileDigest.of(executable) instanceof FileDigest.Regular(var sha256))) {
            return new NeverStarted();
        }
        var candidate = ProbeCandidate.builder()
                .kind(Objects.requireNonNull(task.probeKind(), "probeKind"))
                .executable(new DigestedFile(executable, sha256))
                .arguments(task.argv().subList(1, task.argv().size()))
                .successExitCodes(Set.of(0))
                .scope(scope)
                .workingDirectory(new JobPrivate())
                .build();
        var result = runner.startProbe(new JobRunner.ProbeRequest<>(candidate, true));
        if (result instanceof JobRunner.StartResult.Refused(var reason)) {
            return new NeverStarted(reason);
        }
        if (!(result instanceof JobRunner.StartResult.Started(var jobId))) {
            return new NeverStarted();
        }
        return new ProbeJob(runner, store, jobId, ProbeBudget.of(candidate.kind()).duration().plus(SETTLE_MARGIN));
    }

    /**
     * @return the executable's real path, so an installation that is a symbolic link is probed and not reported as
     *         absent; the path itself when it cannot be resolved
     */
    private static Path resolve(Path executable) {
        try {
            return executable.toRealPath();
        } catch (IOException _) {
            return executable;
        }
    }

    /** The job of a probe that never started: no process, no record and no output. */
    private static final class NeverStarted implements StageJob {

        private final String output;

        private NeverStarted() {
            this(NEVER_STARTED);
        }

        private NeverStarted(String output) {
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

    /** The job of a started probe: its record's fate and facts, its log as the output and the runner's cancel. */
    private static final class ProbeJob implements StageJob {

        /** How long one bounded wait is, so a raised cancel is read while the job still runs. */
        private static final Duration POLL = Duration.ofSeconds(1);

        private final SubprocessJobRunner runner;

        private final JobRecordStore store;

        private final JobId jobId;

        private final Duration settleTimeout;

        private final AtomicReference<JobRecord> settled = new AtomicReference<>();

        private ProbeJob(SubprocessJobRunner runner, JobRecordStore store, JobId jobId, Duration settleTimeout) {
            this.runner = runner;
            this.store = store;
            this.jobId = jobId;
            this.settleTimeout = settleTimeout;
        }

        @Override
        public StageJobOutcome await(StageCancellation cancellation) {
            var deadline = Instant.now().plus(settleTimeout);
            while (!cancellation.cancelled()) {
                var entry = runner.awaitSettled(jobId, POLL);
                if (entry.isPresent()) {
                    settled.set(entry.get());
                    return outcomeOf(entry.get().fate());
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
            if (new JobLog(store.logPath(jobId)).readWhole(0) instanceof JobLog.Complete complete) {
                return jobOutput(complete.reading());
            }
            return NEVER_STARTED;
        }

        private static String jobOutput(LaunchReport.Reading reading) {
            return switch (reading) {
                case LaunchReport.Reported reported -> reported.jobOutput();
                case LaunchReport.Unreported unreported -> unreported.jobOutput();
            };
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
            return runner.cancel(jobId, JobRunner.CancelCause.ENGINE_CANCEL);
        }

        @Override
        public StageFacts facts() {
            var entry = settled.get();
            return StageFacts.builder().exitCode(entry == null ? null : entry.exitCode())
                    .signal(entry == null ? null : entry.signal()).build();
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
