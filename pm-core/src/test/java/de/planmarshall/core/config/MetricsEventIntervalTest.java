/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The metrics event interval (Timeouts &amp; Budgets Specification § Metrics Event Interval): at most one event per
 * second.
 */
@DisplayName("Metrics event interval")
class MetricsEventIntervalTest {

    /**
     * The interval, the contract: the row {@code metrics-event-interval} of Timeouts &amp; Budgets
     * ({@code doc/specification/timeouts/02-runtime-leases-operator-web.adoc}), at most one event per second.
     */
    private static final Duration SPECIFIED_INTERVAL = Duration.ofSeconds(1);

    @Test
    @DisplayName("is one second, the value the specification states")
    void oneSecond() {
        assertEquals(SPECIFIED_INTERVAL, MetricsEventInterval.INTERVAL,
                "the metrics event interval should be one second");
    }

    @Test
    @DisplayName("leaves no sub-second interval to a caller's choice")
    void noSubSecondChoice() {
        assertEquals(List.of(1L, 0L, 0L),
                List.of(MetricsEventInterval.INTERVAL.toSeconds(),
                        (long) MetricsEventInterval.INTERVAL.toMillisPart(),
                        (long) MetricsEventInterval.INTERVAL.toNanosPart()),
                "the interval should be exactly one second");
    }
}
