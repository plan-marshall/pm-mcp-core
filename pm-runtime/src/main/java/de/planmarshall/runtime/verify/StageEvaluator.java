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

import java.util.List;
import java.util.Objects;

import de.planmarshall.core.profile.stage.StageEvaluation;

/**
 * The evaluator of one stage (PM-CLIENT-5, Harness Profiles § Profile Verification; ADR runtime-worker/036): the pure
 * function of {@code pm-core} that reads a stage's closed observations and answers its status and its one closed outcome
 * code. The runner owns the observations and calls the evaluator; it is the evaluator's implementation, not the runner,
 * that decides whether a stage passed.
 * <p>
 * A stage with one job implements {@link #evaluate(StageObservation)} and is evaluated through the default
 * {@link #evaluateAll(List)}, so every existing stage keeps its one-observation shape. A stage with several jobs
 * overrides {@code evaluateAll} and reads one observation per job, in the order the stage declared them.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface StageEvaluator {

    /**
     * @param observation the stage's closed observation
     * @return the stage evaluated, its name the observation's stage
     */
    StageEvaluation evaluate(StageObservation observation);

    /**
     * Evaluates every observation of a stage with several jobs.
     *
     * @param observations the stage's closed observations, one per job, in the order the stage declared them
     * @return the stage evaluated, its name the stage's name
     * @throws IllegalArgumentException if the observations are not exactly the one job of a single-job stage
     * @throws NullPointerException     if the list or an element is {@code null}
     */
    default StageEvaluation evaluateAll(List<StageObservation> observations) {
        Objects.requireNonNull(observations, "observations");
        if (observations.size() != 1) {
            throw new IllegalArgumentException(
                    "A single-job stage evaluates exactly one observation: " + observations.size());
        }
        return evaluate(observations.getFirst());
    }
}
