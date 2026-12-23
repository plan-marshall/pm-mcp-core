/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import lombok.Builder;

import de.planmarshall.core.kit.KitVocabulary;

/**
 * The closed vocabulary the labeller's submission may name (PM-SKILL-6): one {@code enum} per axis, holding only the
 * machine's ecosystems, {@code general} and their technologies, so that no label of another ecosystem is ever proposed.
 *
 * @param ecosystems   the machine's ecosystems and {@code general}
 * @param technologies the technologies of those ecosystems
 * @param concerns     the concerns of the vocabulary
 * @param activities   the activities of the vocabulary
 * @since 0.1
 */
@Builder
public record KitLabelSchema(Set<String> ecosystems, Set<String> technologies, Set<String> concerns,
Set<String> activities) {

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public KitLabelSchema {
        ecosystems = ordered(ecosystems, "ecosystems");
        technologies = ordered(technologies, "technologies");
        concerns = ordered(concerns, "concerns");
        activities = ordered(activities, "activities");
    }

    private static Set<String> ordered(Set<String> labels, String name) {
        return Collections.unmodifiableSet(new TreeSet<>(Objects.requireNonNull(labels, name)));
    }

    /**
     * @param vocabulary        the merged vocabulary
     * @param machineEcosystems the ecosystems the machine has
     * @return the schema: the machine's ecosystems that the vocabulary knows, {@code general}, and their technologies
     */
    public static KitLabelSchema of(KitVocabulary vocabulary, Set<String> machineEcosystems) {
        Objects.requireNonNull(vocabulary, "vocabulary");
        Objects.requireNonNull(machineEcosystems, "machineEcosystems");
        var ecosystems = new TreeSet<>(machineEcosystems);
        ecosystems.retainAll(vocabulary.ecosystems());
        ecosystems.add(KitVocabulary.GENERAL);
        var technologies = new TreeSet<String>();
        ecosystems.forEach(ecosystem -> technologies.addAll(vocabulary.technologiesOfEcosystem(ecosystem)));
        return new KitLabelSchema(ecosystems, technologies, vocabulary.concerns(), vocabulary.activities());
    }
}
