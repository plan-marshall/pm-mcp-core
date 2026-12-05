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

import java.util.LinkedHashSet;
import java.util.Set;

import de.planmarshall.core.profile.VerificationStages;

/**
 * The stage {@code detection} evaluated (PM-CLIENT-5, Harness Profiles § Profile Verification, row {@code detection}):
 * the environment variables the harness added, which are the candidate signals of {@code detection.primary_signals}, and
 * whether the harness reaches them.
 * <p>
 * Only the names are observed, never a value: the two environment listings the caller compares are the names of the
 * variables the harness inherited and the names of the variables it added. Each measured outcome has the code that names
 * it: a run that adds no name settles no signal and fails the stage with {@code no_signal_added}; added names the probe
 * command was measured not to reach the harness by fail it with {@code added_not_reached}; and added names it reaches by
 * pass it with {@code added_for_commands_only}, the measurement proposed to the operator at install. The evaluation always
 * carries a measured {@code reaches}, so it never writes {@code reaches_not_measured}.
 *
 * @param inheritedNames the environment variable names the harness was started with
 * @param observedNames  the environment variable names the harness's own record shows
 * @param reaches        whether the harness's record shows the probe command reaching it by these names
 * @since 0.1
 */
public record DetectionEvaluation(Set<String> inheritedNames, Set<String> observedNames, boolean reaches)
        implements StageEvaluation {

    /**
     * @throws NullPointerException     if a set or one name is {@code null}
     * @throws IllegalArgumentException if a name is not a bounded token
     */
    public DetectionEvaluation {
        inheritedNames = Observations.tokens(inheritedNames, "inheritedNames", Observations.MAX_NAME);
        observedNames = Observations.tokens(observedNames, "observedNames", Observations.MAX_NAME);
    }

    /** @return the names the harness added, which are the candidate signals, in the order they were observed */
    public Set<String> addedNames() {
        var added = new LinkedHashSet<String>(observedNames);
        added.removeAll(inheritedNames);
        return added;
    }

    @Override
    public String stage() {
        return VerificationStages.DETECTION;
    }

    @Override
    public StageStatus status() {
        return addedNames().isEmpty() || !reaches ? StageStatus.FAILED : StageStatus.PASSED;
    }

    @Override
    public String code() {
        if (addedNames().isEmpty()) {
            return "no_signal_added";
        }
        return reaches ? "added_for_commands_only" : "added_not_reached";
    }
}
