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
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.domain.ApplicabilityRule;

/**
 * One technology of the kit vocabulary: its name, the ecosystem it belongs to, its parent (the ecosystem name for a
 * top-level technology, or another technology of the same ecosystem), the concerns it implies, its detection rule in
 * the predicate grammar of a domain's applicability rules, and its optional file globs.
 *
 * @param name          the technology label
 * @param ecosystem     the ecosystem label it belongs to
 * @param parent        the ecosystem name for a top-level technology, or the parent technology of the same ecosystem
 * @param concerns      the concerns the technology implies
 * @param detectionRule the detection rule; {@code null} only in an input the vocabulary refuses
 * @param fileGlobs     the file globs of the technology
 * @since 0.1
 */
@Builder
public record KitTechnology(String name, String ecosystem, String parent, Set<String> concerns,
@Nullable ApplicabilityRule detectionRule, List<String> fileGlobs) {

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public KitTechnology {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(ecosystem, "ecosystem");
        Objects.requireNonNull(parent, "parent");
        concerns = Collections.unmodifiableSet(new LinkedHashSet<>(Objects.requireNonNull(concerns, "concerns")));
        fileGlobs = List.copyOf(Objects.requireNonNull(fileGlobs, "fileGlobs"));
    }

    /** @return the parent technology; empty for a top-level technology whose parent is its ecosystem */
    public Optional<String> parentTechnology() {
        return parent.equals(ecosystem) ? Optional.empty() : Optional.of(parent);
    }

    /** @return the detection rule; empty only for an input the vocabulary refuses */
    public Optional<ApplicabilityRule> detectionRuleValue() {
        return Optional.ofNullable(detectionRule);
    }
}
