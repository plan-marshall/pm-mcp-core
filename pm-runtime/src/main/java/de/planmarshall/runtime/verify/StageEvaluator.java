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

import de.planmarshall.core.profile.stage.StageEvaluation;

/**
 * The evaluator of one stage (PM-CLIENT-5, Harness Profiles § Profile Verification): the pure function of
 * {@code pm-core} that reads a stage's closed observation and answers its status and its one closed outcome code. The
 * runner owns the observation and calls the evaluator; it is the evaluator's implementation, not the runner, that
 * decides whether a stage passed.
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
}
