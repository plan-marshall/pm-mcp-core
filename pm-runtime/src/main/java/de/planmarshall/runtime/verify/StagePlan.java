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
 * One stage of a run as a plan: its task — what the port starts — and the evaluator that reads the task's closed
 * observation (PM-CLIENT-5, Harness Profiles § Profile Verification).
 *
 * @param stage     the stage the plan runs, the task's own stage
 * @param task      what the port starts
 * @param evaluator the evaluator of the stage's observation
 * @since 0.1
 */
public record StagePlan(String stage, StageTask task, StageEvaluator evaluator) {

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the task names another stage
     */
    public StagePlan {
        Objects.requireNonNull(stage, "stage");
        Objects.requireNonNull(task, "task");
        Objects.requireNonNull(evaluator, "evaluator");
        if (!stage.equals(task.stage())) {
            throw new IllegalArgumentException("A plan's task names its stage: " + stage + " / " + task.stage());
        }
    }
}
