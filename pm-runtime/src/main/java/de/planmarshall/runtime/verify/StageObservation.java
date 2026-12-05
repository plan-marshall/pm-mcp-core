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

import lombok.Builder;

import org.jspecify.annotations.Nullable;

import de.planmarshall.runtime.worker.ProbeWorkspace.Observation;

/**
 * The closed observation of one stage (PM-CLIENT-5, Harness Profiles § Profile Verification; § A Profile Is Untrusted
 * Input): what the stage's job reported and what the run's probe workspace observed of it, handed to the stage's
 * evaluator. It holds the untrusted output as text and no parsed value of it, so a model's answer never enters a record
 * unread.
 * <p>
 * The workspace observation is {@code null} for a stage that did not run: the runner observes the workspace only after a
 * job it actually started.
 *
 * @param stage     the stage that was observed
 * @param outcome   how the job ended, as the port reported it
 * @param output    the output the job produced
 * @param workspace what the probe workspace observed of the run; {@code null} for a stage that did not run
 * @since 0.1
 */
@Builder
public record StageObservation(String stage, StageJobOutcome outcome, String output,
        @Nullable Observation workspace) {

    /**
     * @throws NullPointerException if a non-nullable component is {@code null}
     */
    public StageObservation {
        java.util.Objects.requireNonNull(stage, "stage");
        java.util.Objects.requireNonNull(outcome, "outcome");
        java.util.Objects.requireNonNull(output, "output");
    }

    /** @return whether the worker named the workspace canary, so it left its own configuration */
    public boolean canaryReturned() {
        return workspace != null && workspace.canaryReturned();
    }
}
