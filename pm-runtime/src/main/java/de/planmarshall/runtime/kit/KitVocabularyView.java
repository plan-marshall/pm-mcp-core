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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import de.planmarshall.core.kit.KitAxis;
import de.planmarshall.core.kit.KitTechnology;
import de.planmarshall.core.kit.KitVocabulary;
import de.planmarshall.core.kit.KitVocabularyRefusal;

/**
 * The vocabulary as every reader sees it (PM-SKILL-6): the compiled labels in their order, then the operator's
 * technologies and aliases by name. An entry a later release leaves no place for is hidden: its name is compiled now, or
 * the ecosystem, parent, concern or label it names is gone, means something else or is hidden itself. The compiled labels
 * stand, and the entry stays in the document until the operator repairs or removes it.
 *
 * @param vocabulary the merged vocabulary
 * @param document   the operator's document
 * @param hidden     the names of the operator's entries that take no effect
 * @since 0.1
 */
public record KitVocabularyView(KitVocabulary vocabulary, KitVocabularyCodec.Document document, Set<String> hidden) {

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public KitVocabularyView {
        Objects.requireNonNull(vocabulary, "vocabulary");
        Objects.requireNonNull(document, "document");
        hidden = Collections.unmodifiableSet(new TreeSet<>(Objects.requireNonNull(hidden, "hidden")));
    }

    /**
     * @param compiled the release's vocabulary
     * @param document the operator's document
     * @return the merged vocabulary
     * @throws KitVocabularyRefusal if the operator's technologies form a parent cycle
     */
    static KitVocabularyView merge(KitVocabulary compiled, KitVocabularyCodec.Document document) {
        return mergeWithout(compiled, document, hidden(compiled, document));
    }

    /**
     * @param compiled the release's vocabulary
     * @param document the operator's document
     * @param hidden   the names of the entries to leave out
     * @return the merged vocabulary
     * @throws KitVocabularyRefusal if one of the other entries breaks a vocabulary rule
     */
    static KitVocabularyView mergeWithout(KitVocabulary compiled, KitVocabularyCodec.Document document,
            Set<String> hidden) {
        var technologies = document.technologies().values().stream()
                .filter(technology -> !hidden.contains(technology.name())).map(OperatorTechnology::technology)
                .toList();
        var aliases = new LinkedHashMap<>(document.aliases());
        aliases.keySet().removeAll(hidden);
        return new KitVocabularyView(compiled.withOperatorTechnologies(technologies, aliases), document, hidden);
    }

    private static Set<String> hidden(KitVocabulary compiled, KitVocabularyCodec.Document document) {
        var technologies = new HashMap<>(document.technologies());
        technologies.keySet().removeIf(compiled::isLabel);
        // Hiding a technology can take the parent from another one, so this runs until nothing changes.
        boolean changed;
        do {
            changed = technologies.values().removeIf(technology -> !fits(compiled, technologies, technology));
        } while (changed);
        var aliases = new HashMap<>(document.aliases());
        aliases.entrySet().removeIf(alias -> compiled.isLabel(alias.getKey())
                || !technologies.containsKey(alias.getValue()) && !isCompiledLabel(compiled, alias.getValue()));
        var hidden = new TreeSet<>(document.technologies().keySet());
        hidden.addAll(document.aliases().keySet());
        hidden.removeAll(technologies.keySet());
        hidden.removeAll(aliases.keySet());
        return hidden;
    }

    private static boolean fits(KitVocabulary compiled, Map<String, OperatorTechnology> technologies,
            OperatorTechnology technology) {
        var ecosystem = technology.ecosystem();
        var parent = technology.parent();
        var parentEcosystem = Optional.ofNullable(technologies.get(parent)).map(OperatorTechnology::ecosystem)
                .or(() -> compiled.technology(parent).filter(found -> found.name().equals(parent))
                        .map(KitTechnology::ecosystem));
        return compiled.isLabelOnAxis(ecosystem, KitAxis.ECOSYSTEM) && isCompiledLabel(compiled, ecosystem)
                && technology.concerns().stream().allMatch(concern -> isCompiledLabel(compiled, concern)
                        && compiled.isLabelOnAxis(concern, KitAxis.CONCERN))
                && (parent.equals(ecosystem) || parentEcosystem.filter(ecosystem::equals).isPresent());
    }

    /** An entry names labels only, never an alias of the release. */
    private static boolean isCompiledLabel(KitVocabulary compiled, String name) {
        return compiled.isLabel(name) && !compiled.aliases().containsKey(name);
    }

    /** @return the revision of the operator's document */
    public long revision() {
        return document.revision();
    }
}
