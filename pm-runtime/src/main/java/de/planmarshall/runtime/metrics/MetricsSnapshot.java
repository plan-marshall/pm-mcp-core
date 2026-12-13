/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.metrics;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.config.MetricTag;
import de.planmarshall.core.config.MetricValue;
import de.planmarshall.core.config.MetricsRegistry;

/**
 * Every figure of the catalogue at one instant (Runtime Lifecycle Specification § The Runtime's Metrics, "Local API"): the
 * answer of the status resource's metrics view, and the first thing a client that reconnects receives.
 * <p>
 * A figure of the catalogue that nothing recorded is in the snapshot as {@code unavailable}, so the snapshot lists every
 * figure the catalogue declares and never omits an unmeasured one.
 *
 * @since 0.1
 */
public final class MetricsSnapshot {

    private final List<MetricValue> figures;

    /**
     * @param figures the figures of the snapshot
     */
    private MetricsSnapshot(List<MetricValue> figures) {
        this.figures = List.copyOf(figures);
    }

    /**
     * @param registry the registry to capture
     * @return every figure of the registry's catalogue at this instant; a figure nothing recorded reads
     *         {@code unavailable}
     */
    public static MetricsSnapshot capture(MetricsRegistry registry) {
        Objects.requireNonNull(registry, "registry");
        var recorded = registry.figures();
        var figures = new ArrayList<MetricValue>();
        for (var definition : registry.definitions()) {
            var instances = recorded.stream().filter(value -> value.name().equals(definition.name())).toList();
            if (instances.isEmpty()) {
                figures.add(MetricValue.unavailable(definition.name(), definition.kind(), definition.unit(),
                        List.of()));
            } else {
                figures.addAll(instances);
            }
        }
        return new MetricsSnapshot(figures);
    }

    /**
     * @param figures the figures of a change set
     * @return the snapshot of exactly those figures
     */
    static MetricsSnapshot of(List<MetricValue> figures) {
        return new MetricsSnapshot(figures);
    }

    /** @return every figure of the snapshot, in name and label order */
    public List<MetricValue> figures() {
        return figures;
    }

    /**
     * @param name the figure's name
     * @param tags the labels of the instance, in any order
     * @return the figure of that instance; empty when the snapshot does not carry it
     */
    public Optional<MetricValue> figure(String name, List<MetricTag> tags) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(tags, "tags");
        var sorted = new ArrayList<>(tags);
        sorted.sort((left, right) -> left.name().compareTo(right.name()));
        var wanted = List.copyOf(sorted);
        return figures.stream().filter(value -> value.name().equals(name) && value.tags().equals(wanted))
                .findFirst();
    }

    /**
     * @param value the figure
     * @return whether the snapshot carries exactly that figure
     */
    public boolean contains(MetricValue value) {
        return figures.contains(value);
    }
}
