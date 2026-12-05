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

/**
 * The handle of one started stage job (PM-CLIENT-5, Harness Profiles § Profile Verification): what the port returns from
 * {@link StageWorkers#start(StageTask)} so the runner can wait for the settlement, read the output and cancel the job.
 * <p>
 * The runner never starts a job twice: it calls {@link #await()} once, reads {@link #output()} once the job has settled,
 * and calls {@link #cancel()} only when the run was cancelled. An implementation reads the job's own record; it composes
 * neither the job's budget nor its argument vector, which the {@link StageTask} already names.
 *
 * @since 0.1
 */
public interface StageJob {

    /**
     * Waits for the job to settle and answers how it ended. A wait is bounded by the job's budget; an interruption ends
     * the wait, restores the interrupt flag and answers {@link StageJobOutcome#CANCELLED}.
     *
     * @return the outcome of the job
     */
    StageJobOutcome await();

    /** @return the output the job produced, the untrusted text its evaluator reads */
    String output();

    /**
     * Asks the runtime to end the job; a job that already settled is not affected. Answers whether a cancel was issued.
     *
     * @return whether the job was still running and is now cancelled
     */
    boolean cancel();
}
