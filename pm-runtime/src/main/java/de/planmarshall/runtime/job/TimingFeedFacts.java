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

import java.time.Duration;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.queue.QueueTaskRecord.Attempt;

/**
 * The facts of a finished run that its {@link de.planmarshall.core.store.JobRecord} does not carry, read by
 * {@link TimingFeedRule}: the warm worker's attempt, which lives in the {@link Attempt queue task record}, and the time
 * the run spent deferred by a provider rate limit (Job Runtime § Adaptive Timeout Learning).
 * <p>
 * The settled record of the settlement, {@link SettlementStep.Settled}, carries neither, which is why the seam is the
 * caller's: this type is what the settlement step reads them through, and {@code JobSettlement} and
 * {@link SettlementStep} stay unedited.
 * <p>
 * The measured duration is a fact of the run as the caller observed it, because an in-process operation carries no
 * process instant to derive it from: a process job's caller measures its spawn to its exit, an in-process operation's
 * caller measures the time the operation took. The elapsed figure is {@code null} for a warm worker, whose duration is
 * the attempt's own, and for a run whose duration the caller could not measure — the rule then ignores the run rather
 * than feed a guessed figure.
 *
 * @param elapsed           the duration the run took; {@code null} when the warm attempt supplies it or when it could
 *                          not be measured
 * @param rateLimitDeferred the time the run spent deferred by a provider rate limit, at least zero
 * @param warmAttempt       the attempt of a warm worker that ended with this run; {@code null} for a fresh worker and
 *                          for every other kind of run
 * @since 0.1
 */
public record TimingFeedFacts(@Nullable Duration elapsed, Duration rateLimitDeferred,
        @Nullable Attempt warmAttempt) {

    /**
     * @throws NullPointerException     if the deferral is {@code null}
     * @throws IllegalArgumentException if the deferral is negative or the elapsed duration is not positive
     */
    public TimingFeedFacts {
        Objects.requireNonNull(rateLimitDeferred, "rateLimitDeferred");
        if (rateLimitDeferred.isNegative()) {
            throw new IllegalArgumentException("A rate-limit deferral is never negative: " + rateLimitDeferred);
        }
        if (elapsed != null && (elapsed.isZero() || elapsed.isNegative())) {
            throw new IllegalArgumentException("A measured duration is positive: " + elapsed);
        }
    }

    /**
     * @param elapsed the duration the run took
     * @return the facts of a run without a warm attempt and without a deferral
     */
    public static TimingFeedFacts of(Duration elapsed) {
        return new TimingFeedFacts(elapsed, Duration.ZERO, null);
    }

    /**
     * @param attempt the attempt of a warm worker
     * @return the facts of a warm worker: the attempt supplies the duration
     */
    public static TimingFeedFacts ofWarmAttempt(Attempt attempt) {
        return new TimingFeedFacts(null, Duration.ZERO, Objects.requireNonNull(attempt, "attempt"));
    }

    /**
     * @param elapsed           the duration the operation took
     * @param rateLimitDeferred the time it spent deferred by a provider rate limit
     * @return the facts of an in-process operation
     */
    public static TimingFeedFacts ofInProcess(Duration elapsed, Duration rateLimitDeferred) {
        return new TimingFeedFacts(elapsed, rateLimitDeferred, null);
    }

    /** @return the facts of a run nothing was measured for */
    public static TimingFeedFacts none() {
        return new TimingFeedFacts(null, Duration.ZERO, null);
    }
}
