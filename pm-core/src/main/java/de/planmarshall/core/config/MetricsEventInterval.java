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

import java.time.Duration;
import lombok.experimental.UtilityClass;

/**
 * The metrics event interval: at most one {@code system.metrics} event per second, and one {@code tokens.changed} event
 * per scope per second, each carrying what changed since the last (Timeouts &amp; Budgets Specification § Metrics Event
 * Interval; Runtime Lifecycle Specification § The Runtime's Metrics).
 * <p>
 * The value is a compiled constant and the plan of the runtime's metrics owns it; the workflow engine reads it for the
 * scope streams and the runtime's change feed for the runtime-wide one. {@code MetricsEventIntervalTest} pins it to the
 * specification's value, which the test holds as a literal.
 *
 * @since 0.1
 */
@UtilityClass
public class MetricsEventInterval {

    /** The interval of one metrics event: one second. */
    public static final Duration INTERVAL = Duration.ofSeconds(1);
}
