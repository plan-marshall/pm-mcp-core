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
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The labels of a kit item (Kits § The Match Rule): at most one ecosystem, the technologies of it, its concerns and its
 * activities. An item that carries no label at all matches no task and is delivered only to the roles and states that
 * name it; an item of the ecosystem {@code general} without another label is universal.
 * <p>
 * Callers must canonicalise an item's aliases through {@link KitVocabulary#canonical(String)} and validate every label
 * against its axis before constructing an {@code ItemLabels}; {@link TaskLabels#matchesOn(KitAxis, ItemLabels)}
 * compares the labels directly against canonical task labels. The import adapter that will perform this validation is
 * future work and is not built in this plan.
 *
 * @param ecosystem    the item's ecosystem label, or {@code null} where the item names none
 * @param technologies the item's technology labels
 * @param concerns     the item's concern labels
 * @param activities   the item's activity labels
 * @since 0.1
 */
@Builder
public record ItemLabels(@Nullable String ecosystem, Set<String> technologies, Set<String> concerns,
Set<String> activities) {

    /**
     * @throws NullPointerException if a label collection is {@code null}
     */
    public ItemLabels {
        technologies = Collections.unmodifiableSet(new LinkedHashSet<>(
                Objects.requireNonNull(technologies, "technologies")));
        concerns = Collections.unmodifiableSet(new LinkedHashSet<>(Objects.requireNonNull(concerns, "concerns")));
        activities = Collections.unmodifiableSet(new LinkedHashSet<>(Objects.requireNonNull(activities, "activities")));
    }

    /** @return the item's ecosystem label; empty where it names none */
    public Optional<String> ecosystemLabel() {
        return Optional.ofNullable(ecosystem);
    }

    /** @return whether the item carries no label on any axis */
    public boolean unlabelled() {
        return ecosystem == null && technologies.isEmpty() && concerns.isEmpty() && activities.isEmpty();
    }

    /**
     * @return whether the item is a {@code general} item without another label, which is in every task's kit
     */
    public boolean universal() {
        return KitVocabulary.GENERAL.equals(ecosystem) && technologies.isEmpty() && concerns.isEmpty()
                && activities.isEmpty();
    }

    /** @return the item's layer: technology when it names a technology, else general or its ecosystem's layer */
    public KitLayer layer() {
        if (!technologies.isEmpty()) {
            return KitLayer.TECHNOLOGY;
        }
        return ecosystem == null || KitVocabulary.GENERAL.equals(ecosystem) ? KitLayer.GENERAL : KitLayer.ECOSYSTEM;
    }
}
