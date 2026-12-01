/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * A sleep span the runtime observed: the machine slept for {@link #duration()} starting at {@link #start()}, placed at
 * the start of the observation interval that found the divergence
 * (doc/specification/runtime-lifecycle/02-plan-pause-and-stalled-plans.adoc, Clock Gap).
 * <p>
 * The specification gives the divergence, not the instant, so the placement is a decision of this package and is
 * recorded in ADR 019: the previous observation is an awake instant, so the span is placed at
 * {@code [previous observation, previous observation + divergence]}, even though the divergence is known only once the
 * machine is awake again.
 *
 * @param start    the instant the span is placed at, {@code end - duration}
 * @param duration the divergence of the two clocks, always positive
 * @since 0.1
 */
public record SleepSpan(Instant start, Duration duration) {

    /** @throws NullPointerException if a component is {@code null}; a duration that is not positive is refused */
    public SleepSpan {
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(duration, "duration");
        if (duration.isNegative() || duration.isZero()) {
            throw new IllegalArgumentException("a sleep span is positive");
        }
    }

    /** @return the instant the span ends at */
    public Instant end() {
        return start.plus(duration);
    }
}
