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
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One figure of the runtime's metrics at an instant: its identity — name, kind, unit and the labels of the instance —
 * and the value it had, or the answered absence {@code unavailable}.
 * <p>
 * A figure that was never measured carries no value and no instant ({@code unavailable}), and that is never a
 * {@code 0}: the specification keeps the two apart (Runtime Lifecycle Specification § The Runtime's Metrics, "A figure
 * the platform does not give is {@code unavailable}, never {@code 0}"). A measured {@code 0} is a value of its own.
 *
 * @param name       the figure's name, one the catalogue declares
 * @param kind       the kind of the figure
 * @param unit       the unit the value is measured in
 * @param tags       the labels of the instance, one per name in the declared order, each name at most once
 * @param value      the measured value; {@code null} when the figure is {@code unavailable}
 * @param measuredAt the instant the value was taken at; {@code null} when the figure is {@code unavailable}
 * @since 0.1
 */
@Builder
public record MetricValue(String name, MetricKind kind, String unit, List<MetricTag> tags, @Nullable Double value,
@Nullable Instant measuredAt) {

    /**
     * @throws NullPointerException     if a name, kind, unit or tag list is {@code null}
     * @throws IllegalArgumentException if a label name appears twice, a measured value carries no instant, or an
     *                                  unavailable figure carries a value or an instant
     */
    public MetricValue {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(unit, "unit");
        Objects.requireNonNull(tags, "tags");
        var sorted = new ArrayList<>(tags);
        sorted.sort((left, right) -> left.name().compareTo(right.name()));
        var names = new HashSet<String>();
        for (var tag : sorted) {
            if (!names.add(tag.name())) {
                throw new IllegalArgumentException(
                        "The figure '%s' carries the label '%s' twice".formatted(name, tag.name()));
            }
        }
        tags = List.copyOf(sorted);
        if (value == null && measuredAt != null) {
            throw new IllegalArgumentException("An unavailable figure carries no instant: " + name);
        }
        if (value != null && measuredAt == null) {
            throw new IllegalArgumentException("A measured figure carries the instant it was taken at: " + name);
        }
        if (value != null && !Double.isFinite(value)) {
            throw new IllegalArgumentException("A measured figure is a finite number: " + name);
        }
    }

    /**
     * @param name       the figure's name
     * @param kind       the kind of the figure
     * @param unit       the unit the value is measured in
     * @param tags       the labels of the instance
     * @return the answered absence of the figure
     */
    public static MetricValue unavailable(String name, MetricKind kind, String unit, List<MetricTag> tags) {
        return new MetricValue(name, kind, unit, tags, null, null);
    }

    /** @return whether the figure carries a measured value */
    public boolean isMeasured() {
        return value != null;
    }

    /** @return the measured value; empty for the answered absence {@code unavailable} */
    public OptionalDouble measuredValue() {
        return value == null ? OptionalDouble.empty() : OptionalDouble.of(value);
    }

    /**
     * @param name the label's name
     * @return the label's value; empty when the instance does not carry that label
     */
    public Optional<String> tag(String name) {
        Objects.requireNonNull(name, "name");
        return tags.stream().filter(tag -> tag.name().equals(name)).map(MetricTag::value).findFirst();
    }
}
