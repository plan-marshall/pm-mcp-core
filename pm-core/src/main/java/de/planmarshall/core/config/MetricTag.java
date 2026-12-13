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

import java.util.Objects;

/**
 * One label of a figure of the runtime's metrics: a name and its value.
 * <p>
 * The label names are the closed set the figure's {@link MetricDefinition} declares — {@code project}, {@code role},
 * {@code harness}, {@code model}, {@code kind} and {@code state} are the ones the specification lists (Runtime
 * Lifecycle Specification § The Runtime's Metrics) — and a name outside that set is refused by the registry. A label
 * never carries content of a plan or a task, a secret, or a cost.
 *
 * @param name  the label's name, a lower-case identifier of letters and underscores
 * @param value the label's value
 * @since 0.1
 */
public record MetricTag(String name, String value) {

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the name is no lower-case identifier or a value is blank
     */
    public MetricTag {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(value, "value");
        if (!name.matches("[a-z][a-z_]*")) {
            throw new IllegalArgumentException("A metrics label name is a lower-case identifier: " + name);
        }
        if (value.isBlank()) {
            throw new IllegalArgumentException("A metrics label value is not blank: " + name);
        }
    }
}
