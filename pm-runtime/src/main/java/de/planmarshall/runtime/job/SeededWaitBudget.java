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
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.BuildTimings.KeyTimings;
import de.planmarshall.core.store.BuildTimings.Learned;
import de.planmarshall.core.store.BuildTimingsStore;
import de.planmarshall.core.store.ProjectEnrolment;

/**
 * The seeded expected duration of a wait (Job Runtime § Adaptive Timeout Learning, Seeded Wait Budgets; Timeouts &amp;
 * Budgets § CI wait): the learned figure of the CI key, else the operator budget of the key, else the compiled fallback
 * {@value #COMPILED_FALLBACK_SECONDS} seconds.
 * <p>
 * The answer is an expected duration only. A CI wait is re-polled and continues, so the figure sets the duration
 * recorded with the wait and the span after which the stall-watched wait is shown as the hold {@code overdue}; it is
 * never a failure deadline, and this type returns no deadline at all.
 * <p>
 * A review-bot wait is never bound by a learned or seeded figure: it is bounded by the bot's rate window, re-review
 * timeout and attempt ceiling, so the answer for it is empty — an answered absence, never a figure.
 *
 * @since 0.1
 */
@UtilityClass
public class SeededWaitBudget {

    /** The compiled fallback of the CI wait's expected duration in seconds. */
    public static final long COMPILED_FALLBACK_SECONDS = 3600;

    /**
     * The kind of wait the expected duration is seeded for.
     *
     * @since 0.1
     */
    public enum WaitKind {

        /** A CI wait: re-polled window by window, its expected duration seeded from the three sources. */
        CI,

        /** A review-bot wait: bounded by the bot's own windows, never by a learned or seeded figure. */
        REVIEW_BOT
    }

    /**
     * The expected duration of a wait, pure over its three sources.
     *
     * @param kind           the kind of wait
     * @param learnedSeconds the learned figure of the key; {@code null} when the key has none
     * @param operatorSeconds the operator budget of the key; {@code null} when the project enrolls none
     * @return the expected duration of a CI wait, in the order learned, operator, compiled fallback; empty for a
     *         review-bot wait
     * @throws NullPointerException     if the kind is {@code null}
     * @throws IllegalArgumentException if a supplied figure is below one second
     */
    public static Optional<Duration> expectedDuration(WaitKind kind, @Nullable Long learnedSeconds,
            @Nullable Long operatorSeconds) {
        Objects.requireNonNull(kind, "kind");
        if (kind == WaitKind.REVIEW_BOT) {
            return Optional.empty();
        }
        var seconds = learnedSeconds != null ? learnedSeconds : operatorSeconds;
        if (seconds == null) {
            seconds = COMPILED_FALLBACK_SECONDS;
        }
        if (seconds < 1) {
            throw new IllegalArgumentException("An expected duration is at least one second: " + seconds);
        }
        return Optional.of(Duration.ofSeconds(seconds));
    }

    /**
     * The expected duration of a wait, read from the project's stores: the learned figure of the key from the build
     * timings store, and the operator budget of the key from the project's enrolment.
     *
     * @param kind       the kind of wait
     * @param key        the budget key of the wait: the key of the CI operation the wait re-polls, in the grammar
     *                   {@code <kind>:<operation>} of a {@code ci} operation (Timeouts &amp; Budgets § Job Budgets), for
     *                   example {@code ci:checks}, the key of the contract operation {@code checks}
     * @param timings    the build timings store of the project
     * @param enrolment  the verified enrolment of the project
     * @return the expected duration of a CI wait, or the empty answer of a review-bot wait
     * @throws NullPointerException if a component is {@code null}
     */
    public static Optional<Duration> expectedDuration(WaitKind kind, String key, BuildTimingsStore timings,
            ProjectEnrolment enrolment) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(timings, "timings");
        Objects.requireNonNull(enrolment, "enrolment");
        if (kind == WaitKind.REVIEW_BOT) {
            // the store is not read: a review-bot wait has no expected duration, whatever the key holds
            return Optional.empty();
        }
        var learnedSeconds = timings.timings(key).map(KeyTimings::learned).map(Learned::seconds).orElse(null);
        return expectedDuration(kind, learnedSeconds, enrolment.commandBudgets().get(key));
    }
}
