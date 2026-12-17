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

import org.jspecify.annotations.Nullable;

/**
 * The handle of one started stage job (PM-CLIENT-5, Harness Profiles § Profile Verification): what the port returns from
 * {@link StageWorkers#start(StageTask)} so the runner can wait for the settlement, read the output and cancel the job.
 * <p>
 * The runner never starts a job twice: it calls {@link #await(StageCancellation)} once, reads {@link #output()} once the
 * job has settled, and the wait itself answers a raised {@link StageCancellation} by cancelling the job. An implementation
 * reads the job's own record; it composes neither the job's budget nor its argument vector, which the {@link StageTask}
 * already names, and it answers the facts the runtime measured — the exit code and the terminating signal — so an
 * evaluator never has to trust the harness's own report of them.
 * <p>
 * An implementation may fail with any runtime exception from {@link #await(StageCancellation)}, {@link #cancel()} or
 * the observed facts; the runner cancels the stage's pending jobs, closes the stage's resource and rethrows the fault
 * (or suppresses a cancel failure onto the primary failure) rather than losing it. {@link #endObserved()} is a status
 * query read on the finish path without that guard and must not throw; a throw from it propagates in place of a
 * primary failure.
 *
 * @since 0.1
 */
public interface StageJob {

    /**
     * Waits for the job to settle and answers how it ended, cancelling the job and answering
     * {@link StageJobOutcome#CANCELLED} when the cancellation is raised before the settlement. A wait is otherwise
     * bounded by the job's budget; an interruption of the waiting thread ends the wait, restores the interrupt flag and
     * answers {@link StageJobOutcome#CANCELLED}.
     *
     * @param cancellation the run's cancel request, consulted while the job runs
     * @return the outcome of the job
     */
    StageJobOutcome await(StageCancellation cancellation);

    /** @return the output the job produced, the untrusted text its evaluator reads */
    String output();

    /** @return the exit code the runtime observed; {@code null} when it observed none */
    @Nullable
    Long exitCode();

    /** @return the signal that ended the job, as the runtime observed it; {@code null} when none ended it */
    @Nullable
    String signal();

    /**
     * @return the facts the runtime measured of the job; the unmeasured facts of a job whose adapter measured none, so a
     *         verdict reads a measurement or fails
     */
    default StageFacts facts() {
        return StageFacts.unmeasured();
    }

    /**
     * Asks the runtime to end the job; a job that already settled is not affected. Both adapters wait for the
     * settlement, so the answer reports whether a settled record was read: {@code true} when the job is known to be gone,
     * {@code false} only when no record was read within the adapter's bound. A cancel the supervisor refused because the
     * job had already settled still reads that record and answers {@code true}. The runner's
     * {@code StageRunner.PendingJob} reads this answer and keeps the probe workspace when it is {@code false}.
     *
     * @return whether a settled record was read after the cancel; {@code false} when none was read within the bound
     */
    boolean cancel();

    /**
     * @return whether the job's own end has been observed, so the worker the adapter started may no longer write the
     *         probe workspace. A job that settled at its own end answers {@code true}; an adapter whose end the runtime
     *         has not confirmed answers {@code false}, and the runner then keeps the workspace instead of removing it
     *         under a worker that may still write. A descendant that outlived the runner's bounded process-tree sweep is
     *         not part of this answer: it is audited by the runner, not measured from the worker's record. The default is
     *         {@code false}, so a new adapter errs toward keeping the workspace; a job that never started answers
     *         {@code true}.
     */
    default boolean endObserved() {
        return false;
    }
}
