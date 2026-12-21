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

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import lombok.Builder;

/**
 * A task's closed label set (Kits § The Match Rule): its ecosystems, its technologies with their parents, its concerns
 * with those its technologies imply, and its activities. The closure adds parents and implied concerns and never adds an
 * ecosystem or a technology through another label.
 *
 * @param ecosystems   the task's ecosystems
 * @param technologies the task's technologies, closed over their same-ecosystem parents
 * @param concerns     the task's concerns, closed over those implied by its technologies
 * @param activities   the task's activities
 * @since 0.1
 */
@Builder
public record TaskLabels(Set<String> ecosystems, Set<String> technologies, Set<String> concerns,
Set<String> activities) {

    /**
     * @throws NullPointerException if a label collection is {@code null}
     */
    public TaskLabels {
        ecosystems = Collections.unmodifiableSet(new LinkedHashSet<>(Objects.requireNonNull(ecosystems, "ecosystems")));
        technologies = Collections.unmodifiableSet(new LinkedHashSet<>(
                Objects.requireNonNull(technologies, "technologies")));
        concerns = Collections.unmodifiableSet(new LinkedHashSet<>(Objects.requireNonNull(concerns, "concerns")));
        activities = Collections.unmodifiableSet(new LinkedHashSet<>(
                Objects.requireNonNull(activities, "activities")));
    }

    /**
     * Closes a task's labels against the vocabulary: every technology is checked against the technology axis and its
     * same-ecosystem parents are added; the concerns implied by the resulting technologies are added; the ecosystems,
     * technologies and activities are never derived from another axis. Labels are canonicalised through the
     * vocabulary's aliases.
     *
     * @param vocabulary   the closed label vocabulary
     * @param ecosystems   the task's ecosystem labels
     * @param technologies the task's technology labels
     * @param concerns     the task's concern labels
     * @param activities   the task's activity labels
     * @return the closed task labels
     * @throws IllegalArgumentException if a label is not a label of its axis in the vocabulary
     */
    public static TaskLabels close(KitVocabulary vocabulary, Set<String> ecosystems, Set<String> technologies,
            Set<String> concerns, Set<String> activities) {
        Objects.requireNonNull(vocabulary, "vocabulary");
        var closedEcosystems = canonical(vocabulary, KitAxis.ECOSYSTEM, ecosystems);
        var closedTechnologies = canonical(vocabulary, KitAxis.TECHNOLOGY, technologies);
        var closedConcerns = canonical(vocabulary, KitAxis.CONCERN, concerns);
        var closedActivities = canonical(vocabulary, KitAxis.ACTIVITY, activities);
        var pending = new ArrayDeque<>(closedTechnologies);
        while (!pending.isEmpty()) {
            var technology = pending.poll();
            var parent = vocabulary.parentOf(technology).orElse(null);
            if (parent != null && closedTechnologies.add(parent)) {
                pending.add(parent);
            }
        }
        for (var technology : closedTechnologies) {
            closedConcerns.addAll(vocabulary.impliedConcerns(technology));
        }
        return new TaskLabels(closedEcosystems, closedTechnologies, closedConcerns, closedActivities);
    }

    private static Set<String> canonical(KitVocabulary vocabulary, KitAxis axis, Set<String> labels) {
        var canonical = new LinkedHashSet<String>();
        for (var label : Objects.requireNonNull(labels, "labels")) {
            var name = vocabulary.canonical(label)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "'%s' is no label of axis '%s'".formatted(label, axis.wire())));
            if (vocabulary.axisOf(name).filter(axis::equals).isEmpty()) {
                throw new IllegalArgumentException(
                        "'%s' is not a '%s' label".formatted(label, axis.wire()));
            }
            canonical.add(name);
        }
        return canonical;
    }

    /**
     * @param item the item's labels
     * @return whether the item matches the task on every axis; an unlabelled item matches no task
     */
    public boolean matches(ItemLabels item) {
        Objects.requireNonNull(item, "item");
        if (item.unlabelled()) {
            return false;
        }
        return matchesOn(KitAxis.ECOSYSTEM, item) && matchesOn(KitAxis.TECHNOLOGY, item)
                && matchesOn(KitAxis.CONCERN, item) && matchesOn(KitAxis.ACTIVITY, item);
    }

    /**
     * Evaluates one axis of the match rule: an item with no label on the axis matches it; otherwise the item must
     * share a label with the task. On the ecosystem axis an item of the ecosystem {@code general} passes for every
     * task.
     *
     * @param axis the axis to evaluate
     * @param item the item's labels
     * @return whether the item passes this axis
     */
    public boolean matchesOn(KitAxis axis, ItemLabels item) {
        Objects.requireNonNull(axis, "axis");
        Objects.requireNonNull(item, "item");
        return switch (axis) {
            case ECOSYSTEM -> item.ecosystem() == null || KitVocabulary.GENERAL.equals(item.ecosystem())
                    || ecosystems.contains(item.ecosystem());
            case TECHNOLOGY -> item.technologies().isEmpty()
                    || !Collections.disjoint(technologies, item.technologies());
            case CONCERN -> item.concerns().isEmpty() || !Collections.disjoint(concerns, item.concerns());
            case ACTIVITY -> item.activities().isEmpty() || !Collections.disjoint(activities, item.activities());
        };
    }
}
