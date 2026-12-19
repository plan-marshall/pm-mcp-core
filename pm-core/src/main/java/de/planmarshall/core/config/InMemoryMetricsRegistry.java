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

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The in-memory {@link MetricsRegistry}: the runtime's registry until the assembly supplies the Micrometer adapter, and
 * the registry the tests of every module record into.
 * <p>
 * Every recording is checked against the closed catalogue the registry was built from, so a figure outside it, a label
 * name outside the figure's set, a missing required label and an operation of the wrong kind are refused with the
 * figure or the label named. A counter's and a timer's accumulation is atomic per instance
 * ({@link ConcurrentHashMap#compute}), so concurrent callers never lose an increment; a gauge carries the instant it
 * was set at, and the figure of an instance that was never set reads {@code unavailable}.
 * <p>
 * The registry keeps no thread of its own and no timer: it is a value the caller records into and reads.
 *
 * @since 0.1
 */
public final class InMemoryMetricsRegistry implements MetricsRegistry {

    private final SortedMap<String, MetricDefinition> definitions;
    private final ConcurrentHashMap<Instance, MetricValue> figures = new ConcurrentHashMap<>();
    private final Clock clock;

    private InMemoryMetricsRegistry(Collection<MetricDefinition> definitions, Clock clock) {
        Objects.requireNonNull(definitions, "definitions");
        this.clock = Objects.requireNonNull(clock, "clock");
        var byName = new TreeMap<String, MetricDefinition>();
        for (var definition : definitions) {
            if (byName.put(definition.name(), definition) != null) {
                throw new IllegalArgumentException(
                        "The metrics catalogue declares the figure '%s' twice".formatted(definition.name()));
            }
        }
        this.definitions = Collections.unmodifiableSortedMap(byName);
    }

    /**
     * @param definitions the closed catalogue the registry enforces
     * @return the registry, its gauges stamped with the system clock
     * @throws IllegalArgumentException if the catalogue declares a figure twice
     */
    public static InMemoryMetricsRegistry of(Collection<MetricDefinition> definitions) {
        return new InMemoryMetricsRegistry(definitions, Clock.systemUTC());
    }

    /**
     * @param definitions the closed catalogue the registry enforces
     * @param clock       the clock the gauges' instants are taken from
     * @return the registry
     */
    static InMemoryMetricsRegistry of(Collection<MetricDefinition> definitions, Clock clock) {
        return new InMemoryMetricsRegistry(definitions, clock);
    }

    @Override
    public List<MetricDefinition> definitions() {
        return List.copyOf(definitions.values());
    }

    @Override
    public Optional<MetricDefinition> definition(String name) {
        Objects.requireNonNull(name, "name");
        return Optional.ofNullable(definitions.get(name));
    }

    @Override
    public void increment(String name, List<MetricTag> tags, long amount) {
        var definition = require(name, tags, MetricKind.COUNTER);
        if (amount < 0) {
            throw new IllegalArgumentException("A counter increment is not negative: " + amount);
        }
        accumulate(definition, List.copyOf(tags), amount);
    }

    @Override
    public void setGauge(String name, List<MetricTag> tags, double value) {
        setGauge(name, tags, value, clock.instant());
    }

    @Override
    public void setGauge(String name, List<MetricTag> tags, double value, Instant measuredAt) {
        var definition = require(name, tags, MetricKind.GAUGE);
        Objects.requireNonNull(measuredAt, "measuredAt");
        figures.put(Instance.of(name, tags),
                new MetricValue(definition.name(), definition.kind(), definition.unit(), tags, value, measuredAt));
    }

    @Override
    public void setGaugeUnavailable(String name, List<MetricTag> tags) {
        var definition = require(name, tags, MetricKind.GAUGE);
        figures.put(Instance.of(name, tags),
                MetricValue.unavailable(definition.name(), definition.kind(), definition.unit(), tags));
    }

    @Override
    public void recordTimer(String name, List<MetricTag> tags, long durationMs) {
        var definition = require(name, tags, MetricKind.TIMER);
        if (durationMs < 0) {
            throw new IllegalArgumentException("A timer records a duration that is not negative: " + durationMs);
        }
        accumulate(definition, List.copyOf(tags), durationMs);
    }

    @Override
    public MetricValue figure(String name, List<MetricTag> tags) {
        Objects.requireNonNull(name, "name");
        var definition = definition(name).orElseThrow(
                () -> new IllegalArgumentException("The metrics catalogue declares no figure '%s'".formatted(name)));
        requireLabels(definition, tags);
        var stored = figures.get(Instance.of(name, tags));
        return stored == null
                ? MetricValue.unavailable(definition.name(), definition.kind(), definition.unit(), tags)
                : stored;
    }

    @Override
    public List<MetricValue> figures() {
        var values = new ArrayList<>(figures.values());
        values.sort(Comparator.comparing(MetricValue::name).thenComparing(InMemoryMetricsRegistry::tagKey));
        return List.copyOf(values);
    }

    private static String tagKey(MetricValue value) {
        var joined = new StringBuilder();
        for (var tag : value.tags()) {
            joined.append(tag.name()).append('=').append(tag.value()).append(';');
        }
        return joined.toString();
    }

    /** The definition of a figure the operation may record, or the named refusal. */
    private MetricDefinition require(String name, List<MetricTag> tags, MetricKind kind) {
        Objects.requireNonNull(name, "name");
        var definition = definitions.get(name);
        if (definition == null) {
            throw new IllegalArgumentException("The metrics catalogue declares no figure '%s'".formatted(name));
        }
        if (definition.kind() != kind) {
            throw new IllegalArgumentException("The figure '%s' is a %s, not a %s"
                    .formatted(name, definition.kind().wireName(), kind.wireName()));
        }
        requireLabels(definition, tags);
        return definition;
    }

    /** The figure's closed label set, every declared name at most once, every required name present, every closed value kept. */
    private static void requireLabels(MetricDefinition definition, List<MetricTag> tags) {
        Objects.requireNonNull(tags, "tags");
        var seen = new HashSet<String>();
        for (var tag : tags) {
            if (!definition.tagNames().contains(tag.name())) {
                throw new IllegalArgumentException("The figure '%s' has no label '%s'"
                        .formatted(definition.name(), tag.name()));
            }
            if (!seen.add(tag.name())) {
                throw new IllegalArgumentException("The figure '%s' carries the label '%s' twice"
                        .formatted(definition.name(), tag.name()));
            }
            var closed = definition.closedValues().get(tag.name());
            if (closed != null && !closed.contains(tag.value())) {
                throw new IllegalArgumentException("The figure '%s' declares no value '%s' of the label '%s'"
                        .formatted(definition.name(), tag.value(), tag.name()));
            }
        }
        for (var required : definition.requiredTagNames()) {
            if (!seen.contains(required)) {
                throw new IllegalArgumentException("The figure '%s' requires the label '%s'"
                        .formatted(definition.name(), required));
            }
        }
    }

    /** The largest integer a {@code double} holds exactly (2^53). */
    private static final double MAX_EXACT = 9_007_199_254_740_992D;

    /** Adds to a counter's or a timer's figure in one atomic step per instance. */
    private void accumulate(MetricDefinition definition, List<MetricTag> tags, long amount) {
        if (amount > (long) MAX_EXACT) {
            throw new IllegalArgumentException(
                    "An increment past 2^53 is no exact figure any more: " + definition.name());
        }
        var instance = Instance.of(definition.name(), tags);
        figures.compute(instance, (key, current) -> {
            var previous = current == null || !current.isMeasured() ? 0D : current.value();
            if (previous > MAX_EXACT - amount) {
                throw new IllegalArgumentException(
                        "A figure whose total passes 2^53 is no exact count any more: " + definition.name());
            }
            var next = previous + amount;
            return new MetricValue(definition.name(), definition.kind(), definition.unit(), tags, next,
                    clock.instant());
        });
    }

    /** The identity of one recorded instance: the figure's name and its labels, the labels in name order. */
    private record Instance(String name, List<MetricTag> tags) {

        static Instance of(String name, List<MetricTag> tags) {
            var sorted = new ArrayList<>(Objects.requireNonNull(tags, "tags"));
            sorted.sort(Comparator.comparing(MetricTag::name));
            return new Instance(name, List.copyOf(sorted));
        }
    }
}
