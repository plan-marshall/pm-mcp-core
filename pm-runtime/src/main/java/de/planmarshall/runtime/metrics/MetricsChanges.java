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

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.MetricValue;
import de.planmarshall.core.config.MetricsEventInterval;
import de.planmarshall.core.config.MetricsRegistry;

/**
 * The feed of the figures that changed (Runtime Lifecycle Specification § The Runtime's Metrics, "Local API"): the
 * {@code system.metrics} event's payload, at most once per metrics event interval, carrying what changed since the last
 * event.
 * <p>
 * {@link #drain()} answers the whole snapshot on the first call after a (re)connection, so a client that missed events
 * starts from the full picture; after that a call inside the interval answers nothing, and a call outside it answers
 * only the figures that differ from the last emitted set — with their latest values, because the set is captured at the
 * call, never accumulated per change. An interval in which nothing changed answers nothing.
 *
 * @since 0.1
 */
public final class MetricsChanges {

    private final MetricsRegistry registry;
    private final Clock clock;
    private @Nullable MetricsSnapshot emitted;
    private @Nullable Instant emittedAt;

    /**
     * @param registry the registry the feed reads
     */
    public MetricsChanges(MetricsRegistry registry) {
        this(registry, Clock.systemUTC());
    }

    /**
     * @param registry the registry the feed reads
     * @param clock    the clock the interval is measured with
     */
    MetricsChanges(MetricsRegistry registry, Clock clock) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Marks the feed as reconnected: the next call yields the whole snapshot, whatever its interval.
     */
    public void reconnect() {
        emitted = null;
        emittedAt = null;
    }

    /**
     * @return the figures that changed since the last emitted set — or the whole snapshot on the first call after a
     *         connection — and nothing inside the metrics event interval or in an interval without a change
     */
    public Optional<MetricsSnapshot> drain() {
        var now = clock.instant();
        var last = emittedAt;
        if (last != null && now.isBefore(last.plus(MetricsEventInterval.INTERVAL))) {
            return Optional.empty();
        }
        var current = MetricsSnapshot.capture(registry);
        var previous = emitted;
        emitted = current;
        emittedAt = now;
        if (previous == null) {
            return Optional.of(current);
        }
        var changed = current.figures().stream()
                .filter(value -> previous.figures().stream().noneMatch(earlier -> sameFigure(earlier, value)))
                .toList();
        return changed.isEmpty() ? Optional.empty() : Optional.of(MetricsSnapshot.of(changed));
    }

    /**
     * @param earlier a figure of the last emitted set
     * @param current a figure of the captured set
     * @return whether the two are the same figure of the same value; the instant differs on every re-recording of an
     *         unchanged value, and an unchanged value is no change
     */
    private static boolean sameFigure(MetricValue earlier, MetricValue current) {
        return earlier.name().equals(current.name()) && earlier.kind() == current.kind()
                && earlier.unit().equals(current.unit()) && earlier.tags().equals(current.tags())
                && Objects.equals(earlier.value(), current.value());
    }
}
