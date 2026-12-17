/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import java.util.concurrent.atomic.AtomicReference;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.JobRecord.BudgetDerivation;

/**
 * The fixed budget of the speech jobs (PM-EXEC-4, Timeouts &amp; Budgets Specification § Speech Jobs): the one budget
 * key {@code speech:transcribe} at the transcription timeout of 60 s. A speech job runs in the machine scope and has
 * no project store, so its budget is never learned and never escalated: it is a compiled constant, recorded with the
 * derivation {@code floor_default}, unless a test lowers it through {@link #override} to observe a timeout without
 * waiting the compiled seconds. A speech job over its budget ends {@code timed_out} and is never retried by itself.
 *
 * @since 0.1
 */
@UtilityClass
public class SpeechBudget {

    /** The one budget key of a speech job. */
    public static final String KEY = "speech:transcribe";

    /** The transcription timeout, the fixed budget of a speech job in seconds. */
    public static final long TRANSCRIBE_SECONDS = 60;

    private static final BudgetDerivation FIXED = new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null);

    /**
     * The budget a test lowers, so a timeout test does not wait the compiled seconds; {@code null} when the compiled
     * budget is in force. The seam is an override rather than an injected clock, the same seam as the probe budgets.
     */
    private static final AtomicReference<Long> OVERRIDE = new AtomicReference<>();

    /**
     * @return the fixed budget of a speech job, or the budget a test lowered it to
     */
    public static JobBudget of() {
        var seconds = OVERRIDE.get();
        return new JobBudget(KEY, seconds == null ? TRANSCRIBE_SECONDS : seconds, FIXED);
    }

    /**
     * Lowers the budget of a speech job for a test, so the timeout is observed without waiting the compiled seconds.
     * The production runtime never calls this: the compiled constant is the budget the specification names, and
     * {@link #clearOverride()} restores it.
     *
     * @param seconds the budget the test runs a speech job with, positive and at most the compiled budget
     * @throws IllegalArgumentException if the budget is not positive or exceeds the compiled budget, because an
     *                                  override only lowers it and never escalates it
     */
    static void override(long seconds) {
        if (seconds <= 0 || seconds > TRANSCRIBE_SECONDS) {
            throw new IllegalArgumentException(
                    "an override only lowers the compiled speech budget to 1 to " + TRANSCRIBE_SECONDS + ": "
                            + seconds);
        }
        OVERRIDE.set(seconds);
    }

    /** Drops the override, so a later caller reads the compiled constant again. */
    static void clearOverride() {
        OVERRIDE.set(null);
    }
}
