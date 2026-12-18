/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The record of one CI wait, the member {@code ci_waits} of the workflow state store keyed by the wait's state id
 * (PM-WF-13: the composite wait facts of the finalize phase; Timeouts § CI Wait and § {@code Retry-After} Cap).
 * <p>
 * A CI wait has no deadline: a stall clock measures it against the expected duration recorded here and the instant of
 * the last observed change of what it watches, and a provider's {@code Retry-After} may defer the next observation up
 * to {@link #RETRY_AFTER_CAP} seconds from the observation that stated it. The record holds those values:
 * <ul>
 * <li>the expected duration, the value the adaptive timeout of the CI key seeds — the learned figure, else the
 * operator budget, else the compiled fallback; this record stores it and decides none;</li>
 * <li>the instant the wait began ({@code since});</li>
 * <li>the instant of the last observed change ({@code last_change}); and</li>
 * <li>the instant the last observation was taken ({@code observed_at}), the baseline the cap of a stated
 * {@code Retry-After} is measured from; and</li>
 * <li>the deferral instant ({@code retry_after}) the next observation is deferred to, or {@code null} when none is in
 * force.</li>
 * </ul>
 * <p>
 * An observation is one transition of the record through {@link #observe(Instant, boolean, Instant)}: an observation
 * that saw a change moves {@code last_change} to the observation instant, while one that saw no change leaves it
 * exactly as it was ({@code PM-WATCH-GEN-64}: a re-check only brings a deadline closer). Every observation moves
 * {@code observed_at}. A stated deferral is honoured up to {@link #RETRY_AFTER_CAP} from the observation that stated
 * it; a record built directly with a deferral beyond that cap is refused at construction, as are a negative expected
 * duration and a last change before the wait began.
 * <p>
 * The record maps onto the hold record's {@code awaited}: {@code since} is its {@code since}, {@code expectedDuration}
 * its {@code duration}, and {@code last_change} its {@code last_change}; the wait's state id is the key of the member
 * and corresponds to its {@code id}, and the kind is the wait kind. The observation instant and the deferral are the
 * record's own and have no member of {@code awaited}.
 * <p>
 * The record is immutable; every observation returns a new one. The schema is
 * {@code de/planmarshall/core/store/status.schema.json}.
 *
 * @param expectedDuration   the expected duration of the wait, in whole seconds; never negative
 * @param since              the instant the wait began
 * @param lastObservedChange the instant of the last observed change of what the wait watches; never before
 *                           {@code since}
 * @param observedAt         the instant of the last observation, the baseline of the {@code Retry-After} cap; never
 *                           before {@code lastObservedChange}
 * @param retryAfter         the deferral instant the next observation is deferred to; {@code null} when no deferral
 *                           is in force; never beyond {@link #RETRY_AFTER_CAP} after {@code observedAt}
 * @since 0.1
 */
@Builder
public record CiWaitRecord(Duration expectedDuration, Instant since, Instant lastObservedChange, Instant observedAt,
@Nullable Instant retryAfter) {

    /** The compiled cap of a {@code Retry-After} deferral from the observation that stated it: 3600 seconds. */
    public static final Duration RETRY_AFTER_CAP = Duration.ofSeconds(3_600L);

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if the expected duration is negative or has sub-second precision, the last
     *                                  observed change is before the wait began, the observation instant is before the
     *                                  last observed change, or the deferral lies beyond the cap after the observation
     */
    public CiWaitRecord {
        Objects.requireNonNull(expectedDuration, "expectedDuration");
        if (expectedDuration.isNegative()) {
            throw new IllegalArgumentException(
                    "'ci_waits.expected_duration_seconds' must not be negative: " + expectedDuration);
        }
        if (expectedDuration.getNano() != 0) {
            throw new IllegalArgumentException(
                    "'ci_waits.expected_duration_seconds' must be whole seconds: " + expectedDuration);
        }
        Objects.requireNonNull(since, "since");
        Objects.requireNonNull(lastObservedChange, "lastObservedChange");
        Objects.requireNonNull(observedAt, "observedAt");
        if (lastObservedChange.isBefore(since)) {
            throw new IllegalArgumentException("'ci_waits.last_change' is before 'ci_waits.since': %s < %s"
                    .formatted(lastObservedChange, since));
        }
        if (observedAt.isBefore(lastObservedChange)) {
            throw new IllegalArgumentException("'ci_waits.observed_at' is before 'ci_waits.last_change': %s < %s"
                    .formatted(observedAt, lastObservedChange));
        }
        if (retryAfter != null) {
            var cap = capFrom(observedAt);
            if (retryAfter.isAfter(cap)) {
                throw new IllegalArgumentException(
                        "'ci_waits.retry_after' is beyond the cap of %d seconds after 'ci_waits.observed_at': %s > %s"
                                .formatted(RETRY_AFTER_CAP.toSeconds(), retryAfter, cap));
            }
        }
    }

    private static Instant capFrom(Instant observedAt) {
        try {
            return observedAt.plus(RETRY_AFTER_CAP);
        } catch (DateTimeException | ArithmeticException e) {
            throw new IllegalArgumentException(
                    "'ci_waits.retry_after' overflows the instant range after 'ci_waits.observed_at': "
                            + observedAt, e);
        }
    }

    /**
     * Records one observation as the next transition of the record. An observation that saw a change moves the last
     * observed change to {@code observedAt}; one that saw no change leaves it exactly as it was ({@code
     * PM-WATCH-GEN-64}). The observation instant always moves to {@code observedAt}. A stated {@code Retry-After} is
     * honoured up to {@link #RETRY_AFTER_CAP} after {@code observedAt} and clears the deferral when none is stated.
     *
     * @param observedAt         the instant of the observation
     * @param changed            whether the observation saw a change of what the wait watches
     * @param statedRetryAfter   the deferral instant a provider stated ({@code Retry-After} or a rate-limit reset);
     *                           {@code null} when none was stated
     * @return the record after the observation
     * @throws NullPointerException     if {@code observedAt} is {@code null}
     * @throws IllegalArgumentException if {@code observedAt} is before the wait began or before the last observation
     */
    public CiWaitRecord observe(Instant observedAt, boolean changed, @Nullable Instant statedRetryAfter) {
        Objects.requireNonNull(observedAt, "observedAt");
        if (observedAt.isBefore(this.observedAt)) {
            throw new IllegalArgumentException("'ci_waits.observed_at' is before the previous observation: %s < %s"
                    .formatted(observedAt, this.observedAt));
        }
        var lastChange = changed ? observedAt : lastObservedChange;
        Instant deferral = null;
        if (statedRetryAfter != null) {
            var cap = capFrom(observedAt);
            deferral = statedRetryAfter.isAfter(cap) ? cap : statedRetryAfter;
        }
        return new CiWaitRecord(expectedDuration, since, lastChange, observedAt, deferral);
    }

    /**
     * Records an observation that states no deferral.
     *
     * @param observedAt the instant of the observation
     * @param changed    whether the observation saw a change of what the wait watches
     * @return the record after the observation
     * @throws NullPointerException     if {@code observedAt} is {@code null}
     * @throws IllegalArgumentException if {@code observedAt} is before the wait began or before the last observation
     */
    public CiWaitRecord observe(Instant observedAt, boolean changed) {
        return observe(observedAt, changed, null);
    }

    /** @return the deferral instant in force; empty when no deferral is in force */
    public Optional<Instant> deferral() {
        return Optional.ofNullable(retryAfter);
    }
}
