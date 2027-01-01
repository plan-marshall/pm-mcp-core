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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.runtime.worker.ProbeWorkspace;

/**
 * The runner of the profile verification's stages (PM-CLIENT-5, Harness Profiles § Profile Verification, How It Runs;
 * ADR runtime-worker/036): it runs the selected stages in the order and with the prerequisites of
 * {@link VerificationStages}, starts each stage's jobs through the injected {@link StageWorkers} port — one at a time, or
 * two at once for a stage that measures two workers beside each other — hands the jobs' closed observations to the
 * stage's {@link StageEvaluator}, and records the status of every stage of the run.
 * <p>
 * Before it starts anything the runner asks the {@link StageConsent}: a refused kind leaves its stage {@code not_run}
 * without a start, so no consent is ever bypassed. A stage whose prerequisite is not part of the run did not pass, exactly
 * as {@link VerificationStages#resolve} reads it, so the stage is {@code not_run} and nothing of it is started. A
 * cancelled run starts no further job, cancels the jobs that are running through their {@link StageJob#await}, and
 * records the cancelled stage and the remaining ones {@code not_run}. A probe is never retried: an outcome, a timeout
 * included, is an observation and never a reason to start the task again.
 * <p>
 * A stage that needs a resource while it runs — the decoys of {@code isolation} and {@code paths}, the egress proxy of
 * {@code egress} — declares a {@link StagePreparation}. The runner opens it before the stage's first job, keeps it open
 * across the stage's jobs and its evaluation, and closes it in a {@code finally} on every exit of the stage, a throwing
 * stage included; a preparation it cannot open leaves the stage {@code not_run} with the refusal as the reason.
 * <p>
 * The runner owns the run's {@link ProbeWorkspace}: it creates it before the first stage, observes it after every job it
 * started, and removes it in a {@code finally} — on a clean run, on a refused consent, on a cancel and on a failure
 * alike. The one exception is a worker the supervisor did not confirm ended: the workspace may still be written, so the
 * runner removes nothing it may write, stops the run, records the stage {@code not_run} with a reason naming the
 * unsettled job and hands the workspace to the caller ({@link StageRun#retained()}). It opens no connection and runs no
 * program of its own.
 * <p>
 * A worker task is handed to the port in the run's probe workspace: the runner rebinds its working directory there, so
 * the task's own directory is never used for a worker. A stage whose task or evaluator the request does not name is
 * {@code not_run}, never an error of the run.
 *
 * @since 0.1
 */
@UtilityClass
public final class StageRunner {

    /**
     * Runs the stages of one verification run.
     *
     * @param request everything the run needs
     * @return the status of every stage of the run, the evaluation of every stage that ran and its closed observations,
     *         and the probe workspace the run kept when a worker was not confirmed ended
     * @throws UncheckedIOException     if the probe workspace cannot be created, observed or removed, a stage's job
     *                                  cannot be started, or a stage's preparation cannot be opened or closed
     * @throws IllegalArgumentException if the requested stages are not a valid selection
     */
    @SuppressWarnings("java:S1481") // the try-with-resources resource is used by its close(); the variable is required
    public static StageRun run(StageRunRequest request) {
        var stages = VerificationStages.select(request.stages());
        var state = new RunState();
        var workspace = createWorkspace(request.workspaceParent());
        // A try-with-resources guard closes the workspace only when the run did not retain it, and a cleanup failure is
        // suppressed onto a primary failure instead of replacing it.
        try (var guard = new RunGuard(workspace, state)) {
            for (var stage : executionOrder(stages)) {
                state.putStatus(stage, runStage(stage, request, workspace, state));
                if (state.workspaceRetained()) {
                    // The worker of the stage was not confirmed ended: its workspace may still be written, so no
                    // further stage runs in it and the run keeps it for the caller.
                    break;
                }
            }
            return state.result(stages, workspace);
        } catch (IOException e) {
            throw new UncheckedIOException("The stage run could not manage its probe workspace", e);
        }
    }

    private static ProbeWorkspace createWorkspace(Path parent) {
        try {
            return ProbeWorkspace.create(parent);
        } catch (IOException e) {
            throw new UncheckedIOException("The stage run could not create its probe workspace", e);
        }
    }

    /**
     * The order a run executes its stages in: the table's order with every prerequisite ahead of its dependant, because
     * the table lists {@code detection} before the {@code launch} it needs. A stage the run does not select is not
     * resolved, so its dependant does not pass its prerequisite check.
     */
    private static List<String> executionOrder(List<String> stages) {
        var ordered = new ArrayList<String>();
        for (var stage : stages) {
            addWithPrerequisites(stage, stages, ordered);
        }
        return List.copyOf(ordered);
    }

    private static void addWithPrerequisites(String stage, List<String> stages, List<String> ordered) {
        if (ordered.contains(stage)) {
            return;
        }
        for (var prerequisite : VerificationStages.prerequisites(stage)) {
            if (stages.contains(prerequisite)) {
                addWithPrerequisites(prerequisite, stages, ordered);
            }
        }
        ordered.add(stage);
    }

    /**
     * Runs one stage and answers the status the run records for it.
     *
     * @return the stage's status, {@code not_run} for a stage whose prerequisite did not pass, whose consent was refused,
     *         whose task the request does not name, whose preparation was refused or that the cancel stopped
     */
    @SuppressWarnings("java:S1481") // the try-with-resources resource is used by its close(); the variable is required
    private static String runStage(String stage, StageRunRequest request, ProbeWorkspace workspace, RunState state)
            throws IOException {
        if (request.cancellation().cancelled() || !prerequisitesPassed(stage, state.statuses())) {
            return VerificationStages.NOT_RUN;
        }
        var evaluator = request.evaluators().get(stage);
        var group = group(stage, request);
        if (evaluator == null || group == null || !everyConsentGranted(group, request)) {
            return VerificationStages.NOT_RUN;
        }
        var preparation = prepare(stage, group, workspace, state);
        if (preparation.isEmpty()) {
            return VerificationStages.NOT_RUN;
        }
        // The resource is closed with the run's retention decision, which the stage's unsettled worker sets before this
        // block exits: a non-retained workspace no longer needs the stage's files, a retained one keeps them.
        try (var resource = new RetainingResource(preparation.get(), state)) {
            var observations = observe(stage, group, request, workspace, state);
            if (observations.isEmpty()) {
                return VerificationStages.NOT_RUN;
            }
            state.putObservations(stage, observations.get());
            var evaluation = evaluator.evaluateAll(observations.get());
            if (!evaluation.stage().equals(stage)) {
                throw new IllegalStateException("The evaluator of " + stage + " answered for " + evaluation.stage());
            }
            state.putEvaluation(stage, evaluation);
            return evaluation.status().wireName();
        }
    }

    /**
     * @return the stage's jobs as the request names them: its group, or the single task of a one-job stage; empty when
     *         the request names no job for the stage
     */
    private static @Nullable StageJobGroup group(String stage, StageRunRequest request) {
        var group = request.jobGroups().get(stage);
        if (group != null) {
            return group;
        }
        var task = request.tasks().get(stage);
        return task == null ? null : StageJobGroup.single(task);
    }

    private static boolean everyConsentGranted(StageJobGroup group, StageRunRequest request) {
        return group.jobs().stream().allMatch(task -> request.consent().granted(task.consent()));
    }

    /**
     * Opens the stage's preparation, or answers a resource that closes nothing for a stage without one.
     *
     * @return the resource to close when the stage ends; empty when the preparation was refused, in which case the stage
     *         is recorded {@code not_run} with the refusal as its reason
     */
    private static Optional<StageResource> prepare(String stage, StageJobGroup group, ProbeWorkspace workspace,
            RunState state) throws IOException {
        if (group.preparation() == null) {
            return Optional.of(StageResource.NONE);
        }
        try {
            return Optional.of(group.preparation().prepare(workspace));
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IllegalStateException | IllegalArgumentException refused) {
            state.noteNotRun(stage, "the stage could not be prepared: " + refused.getMessage());
            return Optional.empty();
        }
    }

    /**
     * @return the closed observations of the stage's jobs, in the order the stage declared them; empty when the run was
     *         cancelled while a job ran, or when a worker was not confirmed ended, so the stage is recorded
     *         {@code not_run} (with a reason in the unsettled case) and no observation of it is evaluated
     */
    @SuppressWarnings("java:S112") // last-resort cleanup recorded in ADR 035 class (c); Harness Profiles § Profile Verification, How It Runs is context only
    private static Optional<List<StageObservation>> observe(String stage, StageJobGroup group, StageRunRequest request,
            ProbeWorkspace workspace, RunState state) throws IOException {
        var observations = new ArrayList<StageObservation>();
        var pending = new PendingJobs(stage, state, workspace);
        var cycle = new StageCycle(stage, group, request, workspace, pending, state);
        try (pending) {
            try {
                var index = 0;
                while (index < group.jobs().size()) {
                    if (request.cancellation().cancelled()) {
                        return Optional.empty();
                    }
                    var batch = cycle.start(index, observations);
                    if (batch.isEmpty()) {
                        // No job of the batch was started: the run's cancel was raised or a consent was refused, and
                        // the stage is recorded not_run with the reason the start named.
                        return Optional.empty();
                    }
                    for (var offset = 0; offset < batch.size(); offset++) {
                        var started = batch.get(offset);
                        var job = started.job();
                        var name = pending.name(index + offset);
                        var outcome = job.await(request.cancellation());
                        // The wait's return is the job's end; the workspace observation and the facts are read after it
                        // and must not count towards a window a stage measures. The monotonic instant is the measure.
                        var endedAt = Instant.now();
                        var endedNanos = System.nanoTime();
                        if (request.cancellation().cancelled()) {
                            return Optional.empty();
                        }
                        if (!job.endObserved()) {
                            // The worker's end was not observed: it may still write, so no observation is built from
                            // its output and the stage is recorded not_run with the reason naming this job. Whether the
                            // workspace is kept is the resource's decision, from the cancel answer it reads on close.
                            state.noteUnsettled(stage, name);
                            return Optional.empty();
                        }
                        observations.add(observation(stage, outcome, started, endedAt, endedNanos, workspace));
                        pending.settled(index + offset);
                    }
                    index += batch.size();
                }
                return Optional.of(List.copyOf(observations));
                // A last-resort handler recorded in ADR 035 class (c): the cancellation must see any failure of the
                // body — a checked observation failure included — before it is rethrown, so the catch cannot name a
                // narrower type. The specification names no such handler: Harness Profiles § Profile Verification, How
                // It Runs is cited as context only. A checked exception of this block reaches nothing here; it leaves
                // through the method's own declaration.
                // cui-rewrite:disable InvalidExceptionUsageRecipe
            } catch (IOException | RuntimeException e) {
                pending.failAll(e);
                throw e;
            }
        }
    }

    /**
     * One stage's job cycle: its stage, group, request, workspace and the run's bookkeeping, so the start of a batch is
     * one call with the position and the observations the stage already has.
     */
    private static final class StageCycle {

        private final String stage;

        private final StageJobGroup group;

        private final StageRunRequest request;

        private final ProbeWorkspace workspace;

        private final PendingJobs pending;

        private final RunState state;

        private StageCycle(String stage, StageJobGroup group, StageRunRequest request, ProbeWorkspace workspace,
                PendingJobs pending, RunState state) {
            this.stage = stage;
            this.group = group;
            this.request = request;
            this.workspace = workspace;
            this.pending = pending;
            this.state = state;
        }

        /**
         * A worker task runs in the run's probe workspace, which is the worker's project root: the runner binds it there
         * before the port starts it, so the adapter never composes a working directory of its own. A stage whose jobs
         * need different directory states gives each job its own directory below that workspace. A probe runs in its own
         * job-private directory and keeps the task's directory.
         *
         * @param task  the stage's task
         * @param index the job's zero-based position in the stage
         * @return the task as the port starts it
         */
        private StageTask bound(StageTask task, int index) throws IOException {
            if (task.probe()) {
                return task;
            }
            var directory = group.privateJobDirectories() ? workspace.jobDirectory(task.stage(), index)
                    : workspace.root().toAbsolutePath();
            var environment = new java.util.LinkedHashMap<String, String>();
            task.environment().forEach((name, value) -> environment.put(name,
                    value.replace(StageTask.WORKSPACE_TOKEN, workspace.root().toAbsolutePath().toString())));
            return new StageTask(task.stage(), task.consent(), task.probeKind(), task.argv(), directory, task.input(),
                    environment);
        }

        /**
         * Starts the next batch of the stage's jobs, up to the stage's parallelism. The run's cancel and the job's
         * consent are read immediately before every start, so a cancel raised or a consent withdrawn after an earlier job
         * of the batch started is honoured for the next one instead of being read once for the whole batch.
         *
         * @param index    the position of the batch's first job
         * @param previous the observations of the jobs the stage already ran, in order, so a job whose command depends on
         *                 an earlier one is derived from it
         * @return the started jobs of the batch with the instant each was started, in the order the stage declared them;
         *         empty when nothing was started
         */
        private List<Started> start(int index, List<StageObservation> previous) throws IOException {
            var batch = new ArrayList<Started>();
            for (var offset = 0; offset < group.parallelism() && index + offset < group.jobs().size(); offset++) {
                if (request.cancellation().cancelled()) {
                    return List.copyOf(batch);
                }
                var position = index + offset;
                var task = group.taskAt(position, List.copyOf(previous), request.cancellation());
                if (request.cancellation().cancelled()) {
                    // The derivation may have taken time: a run cancelled meanwhile starts nothing more.
                    return List.copyOf(batch);
                }
                if (!request.consent().granted(task.consent())) {
                    state.noteNotRun(stage,
                            "the consent for " + task.consent() + " was refused before the job started");
                    // The jobs already started of this batch are awaited by the caller; no further job starts, and the
                    // next start of this stage finds the refusal and ends the stage not_run.
                    return List.copyOf(batch);
                }
                StageJob job;
                try {
                    var startedAt = Instant.now();
                    var startedNanos = System.nanoTime();
                    job = request.workers().start(bound(task, position));
                    batch.add(new Started(job, startedAt, startedNanos));
                } catch (IOException e) {
                    throw new UncheckedIOException("The job of the stage " + stage + " could not be started", e);
                }
                pending.add(job, position);
            }
            return List.copyOf(batch);
        }
    }

    private static StageObservation observation(String stage, StageJobOutcome outcome, Started started,
            Instant endedAt, long endedNanos, ProbeWorkspace workspace) throws IOException {
        var job = started.job();
        var output = job.output();
        return StageObservation.builder()
                .stage(stage)
                .outcome(outcome)
                .output(output)
                .exitCode(job.exitCode())
                .signal(job.signal())
                .workspace(workspace.observe(output))
                .facts(job.facts())
                .startedAt(started.startedAt())
                .endedAt(endedAt)
                .startedNanos(started.startedNanos())
                .endedNanos(endedNanos)
                .build();
    }

    /**
     * A started job with the instant the runner started it, so an evaluator that measures a window reads the runtime's
     * own clock.
     *
     * @param job       the started job
     * @param startedAt the instant the runner asked the port to start it
     */
    private record Started(StageJob job, Instant startedAt, long startedNanos) {
    }

    /** The started jobs of one stage, closed together; an unsettled worker keeps the workspace. */
    private static final class PendingJobs implements AutoCloseable {

        private final String stage;

        private final RunState state;

        private final ProbeWorkspace workspace;

        private final List<PendingJob> started = new ArrayList<>();

        private PendingJobs(String stage, RunState state, ProbeWorkspace workspace) {
            this.stage = stage;
            this.state = state;
            this.workspace = workspace;
        }

        private void add(StageJob job, int index) {
            started.add(new PendingJob(job, stage, name(index), state, workspace));
        }

        /**
         * @param index the job's zero-based position in the stage's list
         * @return the job's name in the run's record: its stage and its one-based position
         */
        private String name(int index) {
            return stage + " job " + (index + 1);
        }

        private void settled(int index) {
            started.get(index).settled();
        }

        /**
         * Finishes every started job on the failure the body is leaving with, attaching a retained workspace and a
         * throwing cancel to it.
         *
         * @param primary the failure the body throws
         */
        private void failAll(Throwable primary) {
            for (var job : started) {
                job.fail(primary);
            }
        }

        @Override
        @SuppressWarnings("java:S112") // last-resort cleanup recorded in ADR 035 class (c); Harness Profiles § Profile Verification, How It Runs is context only
        public void close() {
            RuntimeException failure = null;
            for (var job : started) {
                try {
                    job.close();
                    // cui-rewrite:disable InvalidExceptionUsageRecipe
                } catch (RuntimeException e) {
                    if (failure == null) {
                        failure = e;
                    } else {
                        suppress(failure, e);
                    }
                }
            }
            if (failure != null) {
                throw failure;
            }
        }
    }

    /** The started job, cancelled by its finish unless the observation settled; an unsettled worker keeps the workspace. */
    private static final class PendingJob implements AutoCloseable {

        private final StageJob job;

        private final String stage;

        private final String name;

        private final RunState state;

        private final ProbeWorkspace workspace;

        private boolean done;

        private PendingJob(StageJob job, String stage, String name, RunState state, ProbeWorkspace workspace) {
            this.job = job;
            this.stage = stage;
            this.name = name;
            this.state = state;
            this.workspace = workspace;
        }

        private void settled() {
            done = true;
        }

        /**
         * Finishes on a failure the body is leaving with, attaching a retained workspace and a throwing cancel to it. A
         * try-with-resources close never sees this failure, so this is where it is named.
         *
         * @param primary the failure the body throws
         */
        private void fail(Throwable primary) {
            if (done) {
                return;
            }
            done = true;
            finish(primary);
        }

        @Override
        public void close() {
            if (done) {
                return;
            }
            done = true;
            finish(null);
        }

        /**
         * Reads the cancel answer unless the job settled; an unsettled worker keeps the workspace. A cancel that throws is
         * suppressed onto {@code primary}, and a retained workspace is named on it, so a caller that leaves with a failure
         * still reads it and can find the workspace.
         *
         * @param primary the failure the body is leaving with; {@code null} on a clean exit or a checked-only failure
         */
        // a last-resort handler recorded in ADR 035 class (c): the cancel's failure is suppressed onto the primary,
        // never swallowed, so the catch cannot name a narrower type; Harness Profiles § Profile Verification, How It
        // Runs is context only
        @SuppressWarnings("java:S112") // last-resort handler recorded in ADR 035 class (c); Harness Profiles § Profile Verification, How It Runs is context only
        private void finish(@Nullable Throwable primary) {
            boolean endRead;
            try {
                endRead = job.cancel();
                // cui-rewrite:disable InvalidExceptionUsageRecipe
            } catch (RuntimeException e) {
                if (!job.endObserved()) {
                    state.retain(stage, name);
                    if (primary != null) {
                        suppress(primary, retainedNote());
                    } else {
                        suppress(e, retainedNote());
                    }
                }
                if (primary == null) {
                    throw e;
                }
                suppress(primary, e);
                return;
            }
            if (!endRead && !job.endObserved()) {
                // The worker is not confirmed ended: it may still write the workspace, so the run keeps the workspace
                // and records the stage not_run with a reason naming the unsettled job.
                state.retain(stage, name);
                if (primary != null) {
                    suppress(primary, retainedNote());
                }
            }
        }

        private IllegalStateException retainedNote() {
            return new IllegalStateException("The probe workspace was retained: " + workspace.root());
        }
    }

    private static void suppress(Throwable primary, Throwable secondary) {
        if (primary != secondary) {
            primary.addSuppressed(secondary);
        }
    }

    /** Closes the stage's resource with the run's retention decision, so a non-retained workspace loses its files. */
    private record RetainingResource(StageResource delegate, RunState state) implements StageResource {

        @Override
        public void close() throws IOException {
            delegate.close(state.workspaceRetained());
        }
    }

    /** Closes the run's workspace unless the run retained it; a cleanup failure is suppressed onto a primary failure. */
    private static final class RunGuard implements AutoCloseable {

        private final ProbeWorkspace workspace;

        private final RunState state;

        private RunGuard(ProbeWorkspace workspace, RunState state) {
            this.workspace = workspace;
            this.state = state;
        }

        @Override
        public void close() {
            if (!state.workspaceRetained()) {
                workspace.close();
            }
        }
    }

    /**
     * @return whether every prerequisite of the stage passed, a prerequisite outside the run counting as not passed
     */
    private static boolean prerequisitesPassed(String stage, Map<String, String> statuses) {
        return VerificationStages.prerequisites(stage).stream()
                .allMatch(prerequisite -> VerificationStages.PASSED.equals(statuses.get(prerequisite)));
    }

    /** The maps one run fills while it executes its stages, and whether it kept the workspace. */
    private static final class RunState {

        private final Map<String, String> statuses = new LinkedHashMap<>();

        private final Map<String, StageEvaluation> evaluations = new LinkedHashMap<>();

        private final Map<String, List<StageObservation>> observations = new LinkedHashMap<>();

        private final Map<String, String> notRunReasons = new LinkedHashMap<>();

        private boolean workspaceRetained;

        private Map<String, String> statuses() {
            return statuses;
        }

        private void putStatus(String stage, String status) {
            statuses.put(stage, status);
        }

        private void putObservations(String stage, List<StageObservation> ofStage) {
            observations.put(stage, ofStage);
        }

        private void putEvaluation(String stage, StageEvaluation evaluation) {
            evaluations.put(stage, evaluation);
        }

        private void noteUnsettled(String stage, String name) {
            notRunReasons.put(stage, unsettledReason(name));
        }

        private void noteNotRun(String stage, String reason) {
            notRunReasons.put(stage, reason);
        }

        private void retain(String stage, String name) {
            workspaceRetained = true;
            notRunReasons.put(stage, unsettledReason(name));
        }

        /** @return the reason the run records for a stage whose worker it could not confirm ended when its wait bounded */
        private static String unsettledReason(String name) {
            return "the worker of stage '" + name + "' had not ended when its wait bounded";
        }

        private boolean workspaceRetained() {
            return workspaceRetained;
        }

        private StageRun result(List<String> stages, ProbeWorkspace workspace) {
            return StageRun.builder()
                    .statuses(VerificationStages.resolve(stages, statuses))
                    .evaluations(evaluations)
                    .observations(observations)
                    .notRunReasons(notRunReasons)
                    .retainedWorkspace(workspaceRetained ? workspace : null)
                    .build();
        }
    }
}
