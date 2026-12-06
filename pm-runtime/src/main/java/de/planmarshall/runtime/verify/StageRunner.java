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
 *
 * @since 0.1
 */
public final class StageRunner {

    private StageRunner() {
    }

    /**
     * Runs the stages of one verification run.
     *
     * @param request everything the run needs
     * @return the status of every stage of the run and the evaluation of every stage that ran
     * @throws UncheckedIOException     if the probe workspace cannot be created, observed or removed, or a stage's job
     *                                  cannot be started
     * @throws NullPointerException     if an evaluator of a stage that runs is missing
     * @throws IllegalArgumentException if the requested stages are not a valid selection
     */
    public static StageRun run(StageRunRequest request) {
        var stages = VerificationStages.select(request.stages());
        var executionOrder = executionOrder(stages);
        var statuses = new LinkedHashMap<String, String>();
        var evaluations = new LinkedHashMap<String, StageEvaluation>();
        try (var workspace = ProbeWorkspace.create(request.workspaceParent())) {
            for (var stage : executionOrder) {
                if (request.cancellation().cancelled() || !prerequisitesPassed(stage, statuses)) {
                    statuses.put(stage, VerificationStages.NOT_RUN);
                    continue;
                }
                var task = request.tasks().get(stage);
                if (task == null || !request.consent().granted(task.consent())) {
                    statuses.put(stage, VerificationStages.NOT_RUN);
                    continue;
                }
                var evaluation = evaluate(stage, task, request, workspace);
                if (evaluation == null) {
                    statuses.put(stage, VerificationStages.NOT_RUN);
                    continue;
                }
                if (!evaluation.stage().equals(stage)) {
                    throw new IllegalStateException("The evaluator of " + stage + " answered for " + evaluation.stage());
                }
                evaluations.put(stage, evaluation);
                statuses.put(stage, evaluation.status().wireName());
            }
            return new StageRun(VerificationStages.resolve(stages, statuses), evaluations);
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
     * @return the stage's evaluation; {@code null} when the run was cancelled while the job ran, so the cancelled stage
     *         is recorded {@code not_run} and no observation of it is evaluated
     */
    private static StageEvaluation evaluate(String stage, StageTask task, StageRunRequest request,
            ProbeWorkspace workspace) throws IOException {
        StageJob job;
        try {
            job = request.workers().start(task);
        } catch (IOException e) {
            throw new UncheckedIOException("The job of the stage " + stage + " could not be started", e);
        }
        var outcome = job.await(request.cancellation());
        if (request.cancellation().cancelled()) {
            job.cancel();
            return null;
        }
        var output = job.output();
        var observation = StageObservation.builder()
                .stage(stage)
                .outcome(outcome)
                .output(output)
                .workspace(workspace.observe(output))
                .build();
        return request.evaluators().get(stage).evaluate(observation);
    }

    /**
     * @return whether every prerequisite of the stage passed, a prerequisite outside the run counting as not passed
     */
    private static boolean prerequisitesPassed(String stage, Map<String, String> statuses) {
        return VerificationStages.prerequisites(stage).stream()
                .allMatch(prerequisite -> VerificationStages.PASSED.equals(statuses.get(prerequisite)));
    }
}
