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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Everything one verification run needs (PM-CLIENT-5, Harness Profiles § Profile Verification; ADR
 * runtime-worker/036): the stages to run, the operator's consent, the port that starts the jobs, the job group and the
 * evaluator of each stage, where the probe workspace is created, and the cancel request.
 * <p>
 * A stage with one job is named through {@link #tasks()} exactly as it always was; a stage with several jobs names its
 * group through {@link #jobGroups()}. A stage named in both maps is refused, because one stage has one observation list.
 * A stage the run selects and the request names no job for is recorded {@code not_run}: the runner starts nothing it was
 * not given. The evaluators are required for the stages that run, because a stage's status is the evaluator's decision
 * and the runner invents none.
 *
 * @param stages         the stages the run selects; empty selects every stage of the table
 * @param consent        the operator's consent, asked before every start
 * @param workers        the port that starts a stage's job
 * @param tasks          the only job of each stage with one job, by stage name
 * @param jobGroups      the jobs of each stage with several jobs, by stage name; {@code null} and empty both mean no
 *                       several-job stage, so a one-job caller keeps its old request
 * @param evaluators     the evaluator of each stage that may run, by stage name
 * @param workspaceParent the directory the run's probe workspace is created in
 * @param cancellation   the cancel request of the run
 * @since 0.1
 */
@Builder
public record StageRunRequest(List<String> stages, StageConsent consent, StageWorkers workers,
Map<String, StageTask> tasks, @Nullable Map<String, StageJobGroup> jobGroups,
Map<String, StageEvaluator> evaluators, Path workspaceParent, StageCancellation cancellation) {

    /**
     * @throws NullPointerException     if a component other than {@code jobGroups} is {@code null}
     * @throws IllegalArgumentException if a stage is named both as a single task and as a job group
     */
    public StageRunRequest {
        stages = List.copyOf(Objects.requireNonNull(stages, "stages"));
        Objects.requireNonNull(consent, "consent");
        Objects.requireNonNull(workers, "workers");
        tasks = Map.copyOf(Objects.requireNonNull(tasks, "tasks"));
        // The one-job form of the request is unchanged: a caller that names no group declares no several-job stage.
        jobGroups = jobGroups == null ? Map.of() : Map.copyOf(jobGroups);
        for (var stage : jobGroups.keySet()) {
            if (tasks.containsKey(stage)) {
                throw new IllegalArgumentException("A stage names its jobs once: " + stage);
            }
        }
        evaluators = Map.copyOf(Objects.requireNonNull(evaluators, "evaluators"));
        Objects.requireNonNull(workspaceParent, "workspaceParent");
        Objects.requireNonNull(cancellation, "cancellation");
    }
}
