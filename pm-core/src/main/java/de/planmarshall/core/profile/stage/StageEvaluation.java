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

/**
 * One evaluated stage of the profile verification (PM-CLIENT-5, Harness Profiles § Profile Verification): the stage, its
 * status, and the one closed outcome code it records. Every implementation is a pure function over the observation values
 * it was built with; none of them runs anything.
 *
 * @since 0.1
 */
public interface StageEvaluation {

    /** @return the name of the stage, one of {@code VerificationStages.ORDERED_STAGES} */
    String stage();

    /** @return the status of the stage */
    StageStatus status();

    /** @return the closed outcome code of the stage, one of {@code VerificationStages.codesOf(stage())} */
    String code();

    /** @return whether the stage settled its values */
    default boolean passed() {
        return status() == StageStatus.PASSED;
    }
}
