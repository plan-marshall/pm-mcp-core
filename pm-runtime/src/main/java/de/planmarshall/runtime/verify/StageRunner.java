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
 * The runner of the profile verification's stages (PM-CLIENT-5, Harness Profiles § Profile Verification, How It Runs):
 * it runs the selected stages in the order and with the prerequisites of {@link VerificationStages}, starts each stage's
 * job exactly once through the injected {@link StageWorkers} port, hands the job's closed observation to the stage's
 * {@link StageEvaluator}, and records the status of every stage of the run.
 * <p>
 * Before it starts anything the runner asks the {@link StageConsent}: a refused kind leaves its stage {@code not_run}
 * without a start, so no consent is ever bypassed. A stage whose prerequisite is not part of the run did not pass, exactly
 * as {@link VerificationStages#resolve} reads it, so the stage is {@code not_run} and nothing of it is started. A
 * cancelled run starts no further job, cancels the job that is running through its {@link StageJob#await}, and records
 * the cancelled stage and the remaining ones {@code not_run}. A probe is never retried: an outcome, a timeout included,
 * is an observation and never a reason to start the task again.
 * <p>
 * The runner owns the run's {@link ProbeWorkspace}: it creates it before the first stage, observes it after every job it
 * started, and removes it in a {@code finally} — on a clean run, on a refused consent, on a cancel and on a failure
 * alike. The one exception is a worker the supervisor did not confirm ended: the workspace may still be written, so the
 * runner removes nothing it may write, stops the run, records the stage {@code not_run} with a reason naming the
 * unsettled worker and hands the workspace to the caller ({@link StageRun#retained()}). It opens no connection and runs
 * no program of its own.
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
     * @return the status of every stage of the run, the evaluation of every stage that ran and its closed observation,
     *         and the probe workspace the run kept when a worker was not confirmed ended
     * @throws UncheckedIOException     if the probe workspace cannot be created, observed or removed, or a stage's job
     *                                  cannot be started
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
     *         whose task the request does not name or that the cancel stopped
     */
    private static String runStage(String stage, StageRunRequest request, ProbeWorkspace workspace, RunState state)
            throws IOException {
        if (request.cancellation().cancelled() || !prerequisitesPassed(stage, state.statuses())) {
            return VerificationStages.NOT_RUN;
        }
        var task = request.tasks().get(stage);
        var evaluator = request.evaluators().get(stage);
        if (task == null || evaluator == null || !request.consent().granted(task.consent())) {
            return VerificationStages.NOT_RUN;
        }
        var observation = observe(stage, task, request, workspace, state);
        if (observation.isEmpty()) {
            return VerificationStages.NOT_RUN;
        }
        state.putObservation(stage, observation.get());
        var evaluation = evaluator.evaluate(observation.get());
        if (!evaluation.stage().equals(stage)) {
            throw new IllegalStateException("The evaluator of " + stage + " answered for " + evaluation.stage());
        }
        state.putEvaluation(stage, evaluation);
        return evaluation.status().wireName();
    }

    /**
     * @return the stage's closed observation; empty when the run was cancelled while the job ran, or when the worker was
     *         not confirmed ended, so the stage is recorded {@code not_run} (with a reason in the unsettled case) and no
     *         observation of it is evaluated
     */
    @SuppressWarnings("java:S112") // a last-resort handler: the cancellation must see any runtime exception before it
                                   // is rethrown, so the catch cannot name a narrower type (CLAUDE.md Code Standards)
    private static Optional<StageObservation> observe(String stage, StageTask task, StageRunRequest request,
            ProbeWorkspace workspace, RunState state) throws IOException {
        if (request.cancellation().cancelled()) {
            return Optional.empty();
        }
        StageJob job;
        try {
            job = request.workers().start(bound(task, workspace));
        } catch (IOException e) {
            throw new UncheckedIOException("The job of the stage " + stage + " could not be started", e);
        }
        // The resource reads the cancel answer on every exit that did not settle the job; a worker the supervisor did not
        // confirm ended keeps the workspace, and the stage is reported not_run with the reason the resource records. On a
        // failure it attaches the retained workspace path to the primary failure, so the caller reads the original
        // exception and can still own the retained workspace.
        try (var pending = new PendingJob(job, stage, state, workspace)) {
            try {
                var outcome = job.await(request.cancellation());
                if (request.cancellation().cancelled()) {
                    return Optional.empty();
                }
                if (!job.endObserved()) {
                    // The worker's end was not observed: it may still write, so no observation is built from its output
                    // and the stage is recorded not_run with the reason. Whether the workspace is kept is the resource's
                    // decision, from the cancel answer it reads on close.
                    state.noteUnsettled(stage);
                    return Optional.empty();
                }
                var output = job.output();
                var observation = Optional.of(StageObservation.builder()
                        .stage(stage)
                        .outcome(outcome)
                        .output(output)
                        .exitCode(job.exitCode())
                        .signal(job.signal())
                        .workspace(workspace.observe(output))
                        .facts(job.facts())
                        .build());
                pending.settled();
                return observation;
                // A last-resort handler: the cancellation must see any runtime exception before it is rethrown, so the
                // catch cannot name a narrower type (CLAUDE.md Code Standards, the stated suppression). A checked
                // exception of this block reaches nothing here; it leaves through the method's own declaration.
                // cui-rewrite:disable InvalidExceptionUsageRecipe
            } catch (RuntimeException e) {
                pending.fail(e);
                throw e;
            }
        }
    }

    /** The started job, cancelled by its finish unless the observation settled; an unsettled worker keeps the workspace. */
    private static final class PendingJob implements AutoCloseable {

        private final StageJob job;

        private final String stage;

        private final RunState state;

        private final ProbeWorkspace workspace;

        private boolean done;

        private PendingJob(StageJob job, String stage, RunState state, ProbeWorkspace workspace) {
            this.job = job;
            this.stage = stage;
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
        private void fail(RuntimeException primary) {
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
        @SuppressWarnings("java:S112") // a last-resort handler: the cancel's failure is suppressed onto the primary,
                                       // never swallowed, so the catch cannot name a narrower type
        private void finish(@Nullable RuntimeException primary) {
            boolean endRead;
            try {
                endRead = job.cancel();
                // cui-rewrite:disable InvalidExceptionUsageRecipe
            } catch (RuntimeException e) {
                if (!job.endObserved()) {
                    state.retain(stage);
                    if (primary != null) {
                        primary.addSuppressed(retainedNote());
                    } else {
                        e.addSuppressed(retainedNote());
                    }
                }
                if (primary == null) {
                    throw e;
                }
                primary.addSuppressed(e);
                return;
            }
            if (!endRead && !job.endObserved()) {
                // The worker is not confirmed ended: it may still write the workspace, so the run keeps the workspace
                // and records the stage not_run with a reason naming the unsettled worker.
                state.retain(stage);
                if (primary != null) {
                    primary.addSuppressed(retainedNote());
                }
            }
        }

        private IllegalStateException retainedNote() {
            return new IllegalStateException("The probe workspace was retained: " + workspace.root());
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
     * A worker task runs in the run's probe workspace, which is the worker's project root: the runner binds it there
     * before the port starts it, so the adapter never composes a working directory of its own. A probe runs in its own
     * job-private directory and keeps the task's directory.
     *
     * @param task      the stage's task
     * @param workspace the run's probe workspace
     * @return the task as the port starts it
     */
    private static StageTask bound(StageTask task, ProbeWorkspace workspace) {
        return task.probe() ? task
                : new StageTask(task.stage(), task.consent(), task.probeKind(), task.argv(),
                workspace.root().toAbsolutePath(), task.input());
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

        private final Map<String, StageObservation> observations = new LinkedHashMap<>();

        private final Map<String, String> notRunReasons = new LinkedHashMap<>();

        private boolean workspaceRetained;

        private Map<String, String> statuses() {
            return statuses;
        }

        private void putStatus(String stage, String status) {
            statuses.put(stage, status);
        }

        private void putObservation(String stage, StageObservation observation) {
            observations.put(stage, observation);
        }

        private void putEvaluation(String stage, StageEvaluation evaluation) {
            evaluations.put(stage, evaluation);
        }

        private void noteUnsettled(String stage) {
            notRunReasons.put(stage, unsettledReason(stage));
        }

        private void retain(String stage) {
            workspaceRetained = true;
            notRunReasons.put(stage, unsettledReason(stage));
        }

        /** @return the reason the run records for a stage whose worker it could not confirm ended when its wait bounded */
        private static String unsettledReason(String stage) {
            return "the worker of stage '" + stage + "' had not ended when its wait bounded";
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
