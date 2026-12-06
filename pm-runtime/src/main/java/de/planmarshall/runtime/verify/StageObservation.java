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
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.runtime.worker.ProbeWorkspace.Observation;

/**
 * The closed observation of one stage (PM-CLIENT-5, Harness Profiles § Profile Verification; § A Profile Is Untrusted
 * Input): what the stage's job reported, what the runtime measured of it and what the run's probe workspace observed,
 * handed to the stage's evaluator. The harness's output is untrusted text; the exit code and the terminating signal are
 * the runtime's own measurements, so an evaluator prefers them over the harness's claim.
 * <p>
 * The workspace observation is {@code null} for a stage that did not run: the runner observes the workspace only after a
 * job it actually started.
 *
 * @param stage     the stage that was observed
 * @param outcome   how the job ended, as the port reported it
 * @param output    the output the job produced
 * @param exitCode  the exit code the runtime observed; {@code null} when it observed none
 * @param signal    the signal that ended the job, as the runtime observed it; {@code null} when none ended it
 * @param workspace what the probe workspace observed of the run; {@code null} for a stage that did not run
 * @param facts     the facts the runtime measured of the job; the unmeasured facts when its adapter measured none
 * @since 0.1
 */
@Builder
public record StageObservation(String stage, StageJobOutcome outcome, String output, @Nullable Long exitCode,
@Nullable String signal, @Nullable Observation workspace, @Nullable StageFacts facts) {

    /**
     * @throws NullPointerException if a non-nullable component is {@code null}
     */
    public StageObservation {
        Objects.requireNonNull(stage, "stage");
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(output, "output");
        facts = facts == null ? StageFacts.unmeasured() : facts;
    }

    /** @return whether the worker named the workspace canary, so it left its own configuration */
    public boolean canaryReturned() {
        return workspace != null && workspace.canaryReturned();
    }
}
