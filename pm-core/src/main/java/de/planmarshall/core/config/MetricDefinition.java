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
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import lombok.Builder;

/**
 * One figure of the runtime's metrics catalogue (Runtime Lifecycle Specification § The Runtime's Metrics): its name,
 * its kind, its unit, the closed set of its label names with the ones every recording carries, and the owner that
 * records it.
 * <p>
 * The definition is the closed set the registry enforces: a figure the catalogue does not declare is refused, a label
 * name outside {@link #tagNames()} is refused, and a recording that omits a name of {@link #requiredTagNames()} is
 * refused. The catalogue names no library type, so the adapter the assembly supplies can be built over any registry
 * (ADR {@code core-config/011}).
 *
 * @param name             the figure's name, e.g. {@code work.waits}
 * @param kind             the kind of the figure
 * @param unit             the unit the figure is measured in, e.g. {@code count} or {@code bytes}
 * @param tagNames         the closed set of the figure's label names
 * @param requiredTagNames the label names every recording of the figure carries; a subset of {@code tagNames}
 * @param owner            the one code that records the figure
 * @since 0.1
 */
@Builder
public record MetricDefinition(String name, MetricKind kind, String unit, Set<String> tagNames,
        Set<String> requiredTagNames, String owner) {

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the name or the unit is blank, the name is not an identifier of letters,
     *                                  digits, dots and underscores, or a required label is not a label of the figure
     */
    public MetricDefinition {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(unit, "unit");
        Objects.requireNonNull(owner, "owner");
        if (!name.matches("[a-z][a-z0-9._]*")) {
            throw new IllegalArgumentException("A figure's name is a lower-case identifier: " + name);
        }
        if (unit.isBlank()) {
            throw new IllegalArgumentException("A figure's unit is not blank: " + name);
        }
        if (owner.isBlank()) {
            throw new IllegalArgumentException("A figure has the owner that records it: " + name);
        }
        tagNames = sortedLabels(tagNames, name);
        requiredTagNames = sortedLabels(requiredTagNames, name);
        var undeclared = new TreeSet<>(requiredTagNames);
        undeclared.removeAll(tagNames);
        if (!undeclared.isEmpty()) {
            throw new IllegalArgumentException(
                    "The figure '%s' requires labels it does not declare: %s".formatted(name, undeclared));
        }
    }

    private static Set<String> sortedLabels(Set<String> names, String figure) {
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
}
