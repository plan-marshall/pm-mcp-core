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
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

import de.planmarshall.core.kit.KitVocabulary;
import de.planmarshall.core.kit.KitVocabularyRefusal;

/**
 * The vocabulary as every reader sees it (PM-SKILL-6): the compiled labels in their order, then the operator's
 * technologies and aliases by name. An operator's name that a later release compiles is hidden: the compiled label
 * stands, and the entry stays in the document until the operator removes it.
 *
 * @param vocabulary the merged vocabulary
 * @param document   the operator's document
 * @param hidden     the operator's names that a compiled label hides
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
     * @throws KitVocabularyRefusal if an entry names a label neither of them has, or breaks another vocabulary rule
     */
    static KitVocabularyView merge(KitVocabulary compiled, KitVocabularyCodec.Document document) {
        var hidden = new TreeSet<String>();
        document.technologies().keySet().stream().filter(compiled::isLabel).forEach(hidden::add);
        document.aliases().keySet().stream().filter(compiled::isLabel).forEach(hidden::add);
        var technologies = document.technologies().values().stream()
                .filter(technology -> !hidden.contains(technology.name())).map(OperatorTechnology::technology)
                .toList();
        var aliases = new LinkedHashMap<>(document.aliases());
        aliases.keySet().removeAll(hidden);
        return new KitVocabularyView(compiled.withOperatorTechnologies(technologies, aliases), document, hidden);
    }

    /** @return the revision of the operator's document */
    public long revision() {
        return document.revision();
    }
}
