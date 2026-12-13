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
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.queue.QueueTaskRecord.Attempt;

/**
 * The facts of a finished run that its {@link de.planmarshall.core.store.JobRecord} does not carry, read by
 * {@link TimingFeedRule}: the attempts of a warm worker, which live in the {@link Attempt queue task record}, and the
 * time the run spent deferred by a provider rate limit (Job Runtime § Adaptive Timeout Learning).
 * <p>
 * The settled record of the settlement, {@link SettlementStep.Settled}, carries neither, which is why the seam is the
 * caller's: this type is what the settlement step reads them through, and {@code JobSettlement} and
 * {@link SettlementStep} stay unedited. A warm worker serves several tasks in one run, so its facts carry every attempt
 * the run made, and the rule feeds the ones that closed their task.
 * <p>
 * The measured duration is a fact of the run as the caller observed it, because an in-process operation carries no
 * process instant to derive it from: a process job's caller measures its spawn to its exit, an in-process operation's
 * caller measures the time the operation took. The elapsed figure is {@code null} for a warm worker, whose durations are
 * the attempts' own, and for a run whose duration the caller could not measure — the rule then ignores the run rather
 * than feed a guessed figure.
 *
 * @param elapsed           the duration the run took; {@code null} when the warm attempts supply it or when it could
 *                          not be measured
 * @param rateLimitDeferred the time the run spent deferred by a provider rate limit, at least zero
 * @param warmAttempts      the attempts a warm worker's run made, in their order; empty for a fresh worker and for every
 *                          other kind of run
 * @since 0.1
 */
public record TimingFeedFacts(@Nullable Duration elapsed, Duration rateLimitDeferred, List<Attempt> warmAttempts) {

    /**
     * @throws NullPointerException     if the deferral or the attempts are {@code null}
     * @throws IllegalArgumentException if the deferral is negative or the elapsed duration is not positive
     */
    public TimingFeedFacts {
        Objects.requireNonNull(rateLimitDeferred, "rateLimitDeferred");
        warmAttempts = List.copyOf(Objects.requireNonNull(warmAttempts, "warmAttempts"));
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
        return new TimingFeedFacts(elapsed, Duration.ZERO, List.of());
    }

    /**
     * @param attempts the attempts a warm worker's run made
     * @return the facts of a warm worker: the attempts supply the durations
     */
    public static TimingFeedFacts ofWarmAttempts(List<Attempt> attempts) {
        return new TimingFeedFacts(null, Duration.ZERO, attempts);
    }

    /**
     * @param attempt the one attempt a warm worker's run made
     * @return the facts of a warm worker with a single attempt
     */
    public static TimingFeedFacts ofWarmAttempt(Attempt attempt) {
        return ofWarmAttempts(List.of(Objects.requireNonNull(attempt, "attempt")));
    }

    /**
     * @param elapsed           the duration the operation took
     * @param rateLimitDeferred the time it spent deferred by a provider rate limit
     * @return the facts of an in-process operation
     */
    public static TimingFeedFacts ofInProcess(Duration elapsed, Duration rateLimitDeferred) {
        return new TimingFeedFacts(elapsed, rateLimitDeferred, List.of());
    }

    /** @return the facts of a run nothing was measured for */
    public static TimingFeedFacts none() {
        return new TimingFeedFacts(null, Duration.ZERO, List.of());
    }
}
