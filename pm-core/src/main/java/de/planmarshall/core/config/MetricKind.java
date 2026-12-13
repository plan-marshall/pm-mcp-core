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

/**
 * The kind of a figure of the runtime's metrics (Runtime Lifecycle Specification § The Runtime's Metrics): a counter
 * that only grows, a gauge that is set to the figure of an instant, or a timer that accumulates the measured durations
 * of one event.
 * <p>
 * The set is closed; a figure of the catalogue names exactly one of them, and the registry refuses an operation of
 * another kind on it.
 *
 * @since 0.1
 */
public enum MetricKind {

    /** A figure that only grows, by one increment at a time. */
    COUNTER("counter"),
    /** A figure set to the value of an instant; never set is {@code unavailable}, never {@code 0}. */
    GAUGE("gauge"),
    /** A figure that accumulates the measured duration of one event, in milliseconds. */
    TIMER("timer");

    private final String wireName;

    MetricKind(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the kind in a document or a client rendering */
    public String wireName() {
        return wireName;
    }
}
