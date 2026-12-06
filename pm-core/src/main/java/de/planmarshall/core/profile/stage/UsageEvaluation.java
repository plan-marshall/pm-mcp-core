/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile.stage;

import de.planmarshall.core.profile.VerificationStages;

/**
 * The stage {@code usage} evaluated (PM-CLIENT-5, Harness Profiles § Profile Verification, row {@code usage}): every
 * usage figure the profile declares under {@code headless.usage}, read from the worker's output and compared with the
 * harness's own record.
 * <p>
 * The three facts are measured separately, because the stage's three codes name them: a pointer the draft declares but
 * that does not resolve in the output fails the stage with {@code pointer_unresolved}, a figure the output does not
 * carry or carries with another value fails it with {@code usage_differs}, and only a stage that measured every figure
 * and found every one of them agrees passes with {@code usage_reported}.
 *
 * @param everyFigurePresent whether the output carried every declared figure
 * @param everyFigureMatches whether every figure the output carried agrees with the harness's own record
 * @param pointerResolved    whether every pointer the draft declares resolved in the output
 * @since 0.1
 */
public record UsageEvaluation(boolean everyFigurePresent, boolean everyFigureMatches, boolean pointerResolved)
        implements StageEvaluation {

    @Override
    public String stage() {
        return VerificationStages.USAGE;
    }

    @Override
    public StageStatus status() {
        return pointerResolved && everyFigurePresent && everyFigureMatches ? StageStatus.PASSED : StageStatus.FAILED;
    }

    @Override
    public String code() {
        if (!pointerResolved) {
            return "pointer_unresolved";
        }
        return everyFigurePresent && everyFigureMatches ? "usage_reported" : "usage_differs";
    }
}
