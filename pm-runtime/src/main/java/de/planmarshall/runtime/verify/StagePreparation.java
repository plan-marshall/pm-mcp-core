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

import java.io.IOException;

import de.planmarshall.runtime.worker.ProbeWorkspace;

/**
 * What a stage opens before its first job and closes after its last evaluation is read (PM-CLIENT-5, Harness Profiles §
 * Profile Verification; ADR runtime-worker/036): the decoys the {@code isolation} and {@code paths} stages place, the
 * egress proxy the {@code egress} stage runs, or a resource a later stage needs.
 * <p>
 * The runner opens the preparation once, keeps it open across the stage's jobs and its evaluation, and closes it in a
 * {@code finally} on every exit of the stage: a stage that throws, a cancelled run and a stage whose job did not settle
 * alike. That is what makes a placement's safety contract (ADR runtime-worker/034) an obligation of the runner instead
 * of a discipline of the caller.
 * <p>
 * The preparation is a function of the run's {@link ProbeWorkspace}, because a stage that places decoys uses the run's
 * canary and a manifest beside the run's workspace. A preparation that cannot open refuses the stage: the runner records
 * the stage {@code not_run} with the refusal as its reason, so a refused placement is never read as a measurement.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface StagePreparation {

    /**
     * Opens the stage's preparation.
     *
     * @param workspace the run's probe workspace
     * @return the resource the runner closes when the stage ends
     * @throws IOException              if the resource cannot be opened, a failure of the run
     * @throws IllegalStateException    if the preparation is refused, which leaves its stage {@code not_run} with the
     *                                  refusal as the reason
     * @throws IllegalArgumentException if the preparation is refused for a malformed input, with the same effect
     */
    StageResource prepare(ProbeWorkspace workspace) throws IOException;
}
