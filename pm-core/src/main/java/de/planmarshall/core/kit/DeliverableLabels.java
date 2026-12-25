/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import lombok.Builder;

/**
 * The labels of one deliverable, each with its source (PM-SKILL-6). A technology is named without its parents, which the
 * task's closure adds; a concern a technology or one of its parents implies is named with that technology.
 *
 * @param deliverable       the deliverable's id
 * @param labels            the labels with their sources, ordered by axis and label
 * @param leftOutEcosystems the ecosystems the module or a changed file shows and the machine does not hold, sorted; none
 *                          of their labels is in {@code labels}
 * @param findings          what the outline gate finds about the labels the role added
 * @since 0.1
 */
@Builder
public record DeliverableLabels(String deliverable, List<SourcedLabel> labels, Set<String> leftOutEcosystems,
List<KitFinding> findings) {

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public DeliverableLabels {
        Objects.requireNonNull(deliverable, "deliverable");
        labels = List.copyOf(Objects.requireNonNull(labels, "labels"));
        leftOutEcosystems = Collections.unmodifiableSet(
                new TreeSet<>(Objects.requireNonNull(leftOutEcosystems, "leftOutEcosystems")));
        findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
    }

    /**
     * @param axis an axis
     * @return the labels of the axis, in order, each once
     */
    public Set<String> on(KitAxis axis) {
        Objects.requireNonNull(axis, "axis");
        var names = new LinkedHashSet<String>();
        labels.stream().filter(label -> label.axis() == axis).map(SourcedLabel::label).forEach(names::add);
        return Collections.unmodifiableSet(names);
    }
}
