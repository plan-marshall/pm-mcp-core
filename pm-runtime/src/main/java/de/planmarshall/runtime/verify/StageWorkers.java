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

/**
 * The injected port of the stage runner (PM-CLIENT-5, Harness Profiles § Profile Verification; HYPOTHESIS of
 * PLAN-V2-148): it starts a stage's probe or worker job and returns the handle the runner reads. The runner sits behind
 * this port so that it is testable without the job runtime, against a scripted fixture harness.
 * <p>
 * The production adapters are two: the probe adapter verifies the probe against its candidate record and starts it
 * through {@link de.planmarshall.runtime.job.SubprocessJobRunner#startProbe}, and the worker adapter starts a composed
 * worker through the supervisor ({@code StageWorkerJobs}). Each starts no program of its own; a worker task handed to the
 * probe adapter starts nothing, and a probe handed to the worker adapter is refused.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface StageWorkers {

    /**
     * Starts the stage's job exactly once.
     *
     * @param task what to start
     * @return the handle of the started job
     * @throws IOException if the job cannot be started
     */
    StageJob start(StageTask task) throws IOException;
}
