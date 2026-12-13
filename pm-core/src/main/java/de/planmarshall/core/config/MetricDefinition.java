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

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import lombok.Builder;

/**
 * One figure of the runtime's metrics catalogue (Runtime Lifecycle Specification § The Runtime's Metrics): its name,
 * its kind, its unit, the closed set of its label names with the ones every recording carries, the label values it
 * closes, and the owner that records it.
 * <p>
 * The definition is the closed set the registry enforces: a figure the catalogue does not declare is refused, a label
 * name outside {@link #tagNames()} is refused, a recording that omits a name of {@link #requiredTagNames()} is refused,
 * and a value outside {@link #closedValues()} is refused. The catalogue names no library type, so the adapter the
 * assembly supplies can be built over any registry (ADR {@code core-config/011}).
 *
 * @param name             the figure's name, e.g. {@code work.waits}
 * @param kind             the kind of the figure
 * @param unit             the unit the figure is measured in, e.g. {@code count} or {@code bytes}
 * @param tagNames         the closed set of the figure's label names
 * @param requiredTagNames the label names every recording of the figure carries; a subset of {@code tagNames}
 * @param closedValues     the closed value set of the labels whose values the catalogue fixes; a key is a label name
 * @param owner            the one code that records the figure
 * @since 0.1
 */
@Builder
public record MetricDefinition(String name, MetricKind kind, String unit, Set<String> tagNames,
Set<String> requiredTagNames, Map<String, Set<String>> closedValues, String owner) {

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the name or the unit is blank, the name is not an identifier of letters,
     *                                  digits, dots and underscores, a required label or a closed-value key is not a
     *                                  label of the figure, or a closed value is blank
     */
    public MetricDefinition {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(unit, "unit");
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(closedValues, "closedValues");
        if (!name.matches("[a-z][a-z0-9._]*")) {
            throw new IllegalArgumentException("A figure's name is a lower-case identifier: " + name);
        }
        if (unit.isBlank()) {
            throw new IllegalArgumentException("A figure's unit is not blank: " + name);
        }
        if (owner.isBlank()) {
            throw new IllegalArgumentException("A figure has the owner that records it: " + name);
        }
        tagNames = sortedLabels(tagNames);
        requiredTagNames = sortedLabels(requiredTagNames);
        var undeclared = new TreeSet<>(requiredTagNames);
        undeclared.removeAll(tagNames);
        if (!undeclared.isEmpty()) {
            throw new IllegalArgumentException(
                    "The figure '%s' requires labels it does not declare: %s".formatted(name, undeclared));
        }
        closedValues = closedValues(closedValues);
        var undeclaredValues = new TreeSet<>(closedValues.keySet());
        undeclaredValues.removeAll(tagNames);
        if (!undeclaredValues.isEmpty()) {
            throw new IllegalArgumentException(
                    "The figure '%s' closes values of labels it does not declare: %s"
                            .formatted(name, undeclaredValues));
        }
    }

    private static Set<String> sortedLabels(Set<String> names) {
        Objects.requireNonNull(names, "tagNames");
        var sorted = new TreeSet<>(names);
        for (var tagName : sorted) {
            if (!tagName.matches("[a-z][a-z_]*")) {
                throw new IllegalArgumentException(
                        "A figure's label name is a lower-case identifier: %s".formatted(tagName));
            }
        }
        return Collections.unmodifiableSortedSet(sorted);
    }

    private static Map<String, Set<String>> closedValues(Map<String, Set<String>> declared) {
        var sorted = new TreeMap<String, Set<String>>();
        declared.forEach((label, values) -> {
            Objects.requireNonNull(values, "closedValues");
            var sortedValues = new TreeSet<>(values);
            for (var value : sortedValues) {
                if (value.isBlank()) {
                    throw new IllegalArgumentException("A closed label value is not blank: " + label);
                }
            }
            if (sortedValues.isEmpty()) {
                throw new IllegalArgumentException("A closed label declares at least one value: " + label);
            }
            sorted.put(label, Collections.unmodifiableSortedSet(sortedValues));
        });
        return Collections.unmodifiableSortedMap(sorted);
    }
}
