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

import java.util.Objects;

/**
 * One stage of a run as a plan: its jobs — what the port starts — and the evaluator that reads their closed observations
 * (PM-CLIENT-5, Harness Profiles § Profile Verification; ADR runtime-worker/036).
 * <p>
 * A stage with one job keeps the shape it always had: the convenience constructor takes that one task and the evaluator
 * reads one observation, so the five process stages of {@link StandardStages} and the settings stage are unchanged. A
 * stage with several jobs declares a {@link StageJobGroup} and hands its evaluator one observation per job.
 *
 * @param stage     the stage the plan runs, the stage of every task of the group
 * @param jobs      the stage's jobs, their parallelism and their preparation
 * @param evaluator the evaluator of the stage's observations
 * @since 0.1
 */
public record StagePlan(String stage, StageJobGroup jobs, StageEvaluator evaluator) {

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if a task of the group names another stage
     */
    public StagePlan {
        Objects.requireNonNull(stage, "stage");
        Objects.requireNonNull(jobs, "jobs");
        Objects.requireNonNull(evaluator, "evaluator");
        for (var task : jobs.jobs()) {
            if (!stage.equals(task.stage())) {
                throw new IllegalArgumentException("A plan's task names its stage: " + stage + " / " + task.stage());
            }
        }
    }

    /**
     * @param stage     the stage the plan runs
     * @param task      the stage's only job
     * @param evaluator the evaluator of the stage's observation
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the task names another stage
     */
    public StagePlan(String stage, StageTask task, StageEvaluator evaluator) {
        this(stage, StageJobGroup.single(task), evaluator);
    }

    /**
     * @return the stage's only job; a plan of a stage with several jobs is read through {@link #jobs()}
     * @throws IllegalStateException if the stage declares more than one job
     */
    public StageTask task() {
        if (jobs.several()) {
            throw new IllegalStateException("A stage with several jobs is read through its group: " + stage);
        }
        return jobs.jobs().getFirst();
    }
}
