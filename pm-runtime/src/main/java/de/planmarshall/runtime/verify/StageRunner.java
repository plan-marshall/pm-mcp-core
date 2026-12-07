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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.experimental.UtilityClass;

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
 * alike. It opens no connection and runs no program of its own.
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
     * @return the status of every stage of the run, the evaluation of every stage that ran and its closed observation
     * @throws UncheckedIOException     if the probe workspace cannot be created, observed or removed, or a stage's job
     *                                  cannot be started
     * @throws IllegalArgumentException if the requested stages are not a valid selection
     */
    public static StageRun run(StageRunRequest request) {
        var stages = VerificationStages.select(request.stages());
        var statuses = new LinkedHashMap<String, String>();
        var evaluations = new LinkedHashMap<String, StageEvaluation>();
        var observations = new LinkedHashMap<String, StageObservation>();
        try (var workspace = ProbeWorkspace.create(request.workspaceParent())) {
            for (var stage : executionOrder(stages)) {
                var state = new RunState(statuses, evaluations, observations);
                statuses.put(stage, runStage(stage, request, workspace, state));
            }
            return new StageRun(VerificationStages.resolve(stages, statuses), evaluations, observations);
        } catch (IOException e) {
            throw new UncheckedIOException("The stage run could not manage its probe workspace", e);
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
        var observation = observe(stage, task, request, workspace);
        if (observation.isEmpty()) {
            return VerificationStages.NOT_RUN;
        }
        state.observations().put(stage, observation.get());
        var evaluation = evaluator.evaluate(observation.get());
        if (!evaluation.stage().equals(stage)) {
            throw new IllegalStateException("The evaluator of " + stage + " answered for " + evaluation.stage());
        }
        state.evaluations().put(stage, evaluation);
        return evaluation.status().wireName();
    }

    /**
     * @return the stage's closed observation; empty when the run was cancelled while the job ran, so the cancelled stage
     *         is recorded {@code not_run} and no observation of it is evaluated
     */
    @SuppressWarnings("java:S1163") // a throwing seam is a runtime failure; the cancel's failure is attached, not masked
    private static Optional<StageObservation> observe(String stage, StageTask task, StageRunRequest request,
            ProbeWorkspace workspace) throws IOException {
        if (request.cancellation().cancelled()) {
            return Optional.empty();
        }
        StageJob job;
        try {
            job = request.workers().start(bound(task, workspace));
        } catch (IOException e) {
            throw new UncheckedIOException("The job of the stage " + stage + " could not be started", e);
        }
        Optional<StageObservation> observation = Optional.empty();
        var settled = false;
        Throwable failed = null;
        try {
            var outcome = job.await(request.cancellation());
            if (!request.cancellation().cancelled()) {
                var output = job.output();
                observation = Optional.of(StageObservation.builder()
                        .stage(stage)
                        .outcome(outcome)
                        .output(output)
                        .exitCode(job.exitCode())
                        .signal(job.signal())
                        .workspace(workspace.observe(output))
                        .facts(job.facts())
                        .build());
                settled = true;
            }
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException | IOException e) {
            failed = e;
        }
        if (settled) {
            return observation;
        }
        // A job whose wait or observation failed, and a run cancelled while it waited, leaves no job running behind the
        // runner: the started job is cancelled, and a cancel that throws is attached to the failure it would otherwise
        // mask, so the caller reads the original exception instead of the cleanup's.
        try {
            job.cancel();
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException cancelFailure) {
            if (failed != null) {
                failed.addSuppressed(cancelFailure);
            } else {
                failed = cancelFailure;
            }
        }
        if (failed instanceof RuntimeException runtimeFailure) {
            throw runtimeFailure;
        }
        if (failed instanceof IOException ioFailure) {
            throw ioFailure;
        }
        return Optional.empty();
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

    /** The maps one run fills while it executes its stages. */
    private record RunState(Map<String, String> statuses, Map<String, StageEvaluation> evaluations,
    Map<String, StageObservation> observations) {
    }
}
