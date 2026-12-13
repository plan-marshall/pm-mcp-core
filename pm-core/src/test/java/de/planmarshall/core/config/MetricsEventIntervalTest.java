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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The metrics event interval pinned to the specification (Timeouts &amp; Budgets Specification § Metrics Event Interval):
 * at most one event per second. The specification's path and the row that states the value are contracts of this test.
 */
@DisplayName("Metrics event interval")
class MetricsEventIntervalTest {

    private static final Path SPECIFICATION = Path.of("../doc/specification/timeouts/02-runtime-leases-operator-web.adoc");

    private static String intervalRow() throws IOException {
        var lines = Files.readAllLines(SPECIFICATION, StandardCharsets.UTF_8);
        for (var index = 0; index < lines.size(); index++) {
            if (lines.get(index).contains("[[metrics-event-interval]]")) {
                return String.join(" ", lines.subList(index, Math.min(lines.size(), index + 4)));
            }
        }
        throw new IllegalStateException("the specification declares no metrics event interval");
    }

    @Test
    @DisplayName("is one second, the value the specification states")
    void oneSecond() throws IOException {
        var row = intervalRow().toLowerCase(Locale.ROOT);

        assertAll(
                () -> assertEquals(1, MetricsEventInterval.INTERVAL.toSeconds(),
                        "the metrics event interval should be one second"),
                () -> assertTrue(row.contains("per second"),
                        "the specification's row should state one event per second"),
                () -> assertTrue(row.contains("system.metrics"),
                        "the specification's row should name the system.metrics event"));
    }

    @Test
    @DisplayName("is the compiled constant the specification calls fixed")
    void fixedConstant() throws IOException {
        assertTrue(intervalRow().contains("fixed (compiled constant)"),
                "the specification should make the interval a compiled constant");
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
