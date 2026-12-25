/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.execute;

import java.util.Arrays;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.engine.RemediationCallSites;
import de.planmarshall.workflow.engine.RemediationOutcome;

/**
 * Where each outcome of the call state {@code execute.remediate-build} continues: the outcomes
 * {@code remediation.build-failure} admits and the control outcome {@code stepped_out}. No outcome writes or clears
 * the remediation cause: the routers do that, and an entry overwrites it.
 *
 * @since 0.1
 */
public enum RemediateBuildExit {

    /** The build is green after a re-run: the cause says where the plan continues. */
    RESOLVED(RemediationOutcome.RESOLVED.wireName(), RouteBuildCause.STATE_ID, null),

    /** The unit asks for a fix: {@link AllocateRemediation} allocates its tasks. */
    FIX_REQUESTED(RemediationOutcome.FIX_REQUESTED.wireName(), AllocateRemediation.STATE_ID, null),

    /** The budgets are spent: the plan is re-planned with the trigger {@code ceiling}, handed on as a value. */
    EXHAUSTED(RemediationOutcome.EXHAUSTED.wireName(), RemediationCallSites.EXECUTE_REPLAN.state(),
            RemediationCallSites.EXECUTE_REPLAN.trigger()),

    /** The server stepped out of the unit: the phase ends at its exit {@code hand_back}. */
    STEPPED_OUT("stepped_out", RemediateBuildExit.HAND_BACK, null);

    /** The id of the state. */
    public static final String STATE_ID = "execute.remediate-build";

    /** The exit of the phase a step-out takes; an exit of the sub-workflow, not a state. */
    public static final String HAND_BACK = "hand_back";

    private final String outcome;
    private final String target;
    private final @Nullable String trigger;

    RemediateBuildExit(String outcome, String target, @Nullable String trigger) {
        this.outcome = outcome;
        this.target = target;
        this.trigger = trigger;
    }

    /** @return the outcome as the state catalogue spells it */
    public String outcome() {
        return outcome;
    }

    /** @return the state the plan continues at, or the exit {@value #HAND_BACK} of the phase */
    public String target() {
        return target;
    }

    /** @return the trigger handed to the re-planning; set for {@link #EXHAUSTED} alone */
    public Optional<String> trigger() {
        return Optional.ofNullable(trigger);
    }

    /**
     * @param outcome an outcome of the call
     * @return its exit; empty for an outcome the state does not route, for example {@code waived}, which the unit does
     *         not admit
     */
    public static Optional<RemediateBuildExit> of(String outcome) {
        return Arrays.stream(values()).filter(exit -> exit.outcome.equals(outcome)).findFirst();
    }
}
