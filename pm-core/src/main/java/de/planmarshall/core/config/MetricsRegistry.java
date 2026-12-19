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

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * The seam through which the runtime records its figures (Runtime Lifecycle Specification § The Runtime's Metrics): a
 * port for counters, gauges and timers over a closed catalogue, naming no library type.
 * <p>
 * The port is plain Java on purpose. The Micrometer registry behind it is the assembly's
 * ({@code pm-mcp-server} of {@code plan-marshall-mcp}), so {@code pm-core} and {@code pm-runtime} carry no metrics
 * dependency and no type of it (ADR {@code core-config/011}; operator decision 2026-11-30). Every recording is checked
 * against the figure's {@link MetricDefinition}: a figure outside the catalogue, a label name outside the figure's
 * closed set, a required label that is missing and an operation of the wrong kind are refused, and none of them
 * silently records nothing.
 * <p>
 * A figure that was never measured is {@code unavailable} — see {@link MetricValue} — and never {@code 0}.
 *
 * @since 0.1
 */
public interface MetricsRegistry {

    /** @return the closed catalogue this registry enforces, in name order */
    List<MetricDefinition> definitions();

    /**
     * Adds to a counter.
     *
     * @param name   the figure's name, one of {@link #definitions()}
     * @param tags   the labels of the instance
     * @param amount the amount to add, not negative; {@code 0} records a measured zero
     * @throws IllegalArgumentException if the figure is no counter, is outside the catalogue, a label is outside its
     *                                  closed set, a required label is missing, or the amount is negative
     */
    void increment(String name, List<MetricTag> tags, long amount);

    /**
     * Adds one to a counter.
     *
     * @param name the figure's name, one of {@link #definitions()}
     * @param tags the labels of the instance
     * @throws IllegalArgumentException if the figure is no counter or a label is refused
     */
    default void increment(String name, List<MetricTag> tags) {
        increment(name, tags, 1);
    }

    /**
     * Sets a gauge to the value of an instant.
     *
     * @param name  the figure's name, one of {@link #definitions()}
     * @param tags  the labels of the instance
     * @param value the measured value
     * @throws IllegalArgumentException if the figure is no gauge or a label is refused
     */
    void setGauge(String name, List<MetricTag> tags, double value);

    /**
     * Sets a gauge to a value that carries the instant it was measured at — the machine's store size is set from the
     * sweep's own measurement, not from the moment the recorder runs.
     *
     * @param name       the figure's name, one of {@link #definitions()}
     * @param tags       the labels of the instance
     * @param value      the measured value
     * @param measuredAt the instant the value belongs to
     * @throws IllegalArgumentException if the figure is no gauge or a label is refused
     */
    void setGauge(String name, List<MetricTag> tags, double value, Instant measuredAt);

    /**
     * Marks a gauge as {@code unavailable}: nothing measured it, and the answer is never a {@code 0}.
     *
     * @param name the figure's name, one of {@link #definitions()}
     * @param tags the labels of the instance
     * @throws IllegalArgumentException if the figure is no gauge or a label is refused
     */
    void setGaugeUnavailable(String name, List<MetricTag> tags);

    /**
     * Adds the measured duration of one event to a timer, in milliseconds.
     *
     * @param name       the figure's name, one of {@link #definitions()}
     * @param tags       the labels of the instance
     * @param durationMs the measured duration, not negative
     * @throws IllegalArgumentException if the figure is no timer or a label is refused
     */
    void recordTimer(String name, List<MetricTag> tags, long durationMs);

    /**
     * @param name the figure's name
     * @param tags the labels of the instance
     * @return the figure of that instance; the answered absence {@code unavailable} when no instance was recorded yet
     * @throws IllegalArgumentException if the figure is outside the catalogue or a label is refused
     */
    MetricValue figure(String name, List<MetricTag> tags);

    /** @return every recorded instance of every figure, in name and label order */
    List<MetricValue> figures();

    /**
     * @param name the figure's name
     * @return the definition of that figure; empty when the catalogue declares no figure of that name
     */
    Optional<MetricDefinition> definition(String name);
}
