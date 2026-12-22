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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import lombok.Builder;

import de.planmarshall.core.domain.ActivatableProfile;
import de.planmarshall.core.domain.ApplicabilityRule;
import de.planmarshall.core.domain.WhenPredicate;
import de.planmarshall.core.kit.KitTechnology;
import de.planmarshall.core.kit.KitVocabularyRefusal;

/**
 * A technology the operator added to the vocabulary (PM-SKILL-6). It holds the predicates that detect the technology on
 * a module and nothing else of a domain's applicability rule, because a kit technology activates no profile.
 *
 * @param name          the technology's label
 * @param ecosystem     the ecosystem it belongs to
 * @param parent        the ecosystem for a top-level technology, or another technology of the ecosystem
 * @param concerns      the concerns the technology implies
 * @param detectionRule the predicates that detect it, at least one
 * @param fileGlobs     the globs of its files
 * @since 0.1
 */
@Builder(toBuilder = true)
public record OperatorTechnology(String name, String ecosystem, String parent, Set<String> concerns,
WhenPredicate detectionRule, List<String> fileGlobs) {

    private static final String RULE_ID_PREFIX = "kit-";

    /**
     * @throws NullPointerException if a component is {@code null}
     * @throws KitRefusal           if a name is outside the label grammar, or a predicate or a glob is blank
     * @throws KitVocabularyRefusal if the detection rule names no predicate, so it would match every module
     */
    public OperatorTechnology {
        requireLabel(Objects.requireNonNull(name, "name"));
        requireLabel(Objects.requireNonNull(ecosystem, "ecosystem"));
        requireLabel(Objects.requireNonNull(parent, "parent"));
        concerns = Collections.unmodifiableSet(new LinkedHashSet<>(Objects.requireNonNull(concerns, "concerns")));
        concerns.forEach(OperatorTechnology::requireLabel);
        if (Objects.requireNonNull(detectionRule, "detectionRule").isEmpty()) {
            throw KitVocabularyRefusal.of(KitVocabularyRefusal.Reason.TECHNOLOGY_WITHOUT_DETECTION_RULE,
                    "the detection rule of '%s' names no predicate".formatted(name));
        }
        if (predicates(detectionRule).anyMatch(String::isBlank)) {
            throw KitRefusal.of(KitRefusal.Reason.VOCABULARY_INVALID, "a predicate of '%s' is blank".formatted(name));
        }
        fileGlobs = List.copyOf(Objects.requireNonNull(fileGlobs, "fileGlobs"));
        if (fileGlobs.stream().anyMatch(String::isBlank)) {
            throw KitRefusal.of(KitRefusal.Reason.VOCABULARY_INVALID, "a glob of '%s' is blank".formatted(name));
        }
    }

    private static Stream<String> predicates(WhenPredicate rule) {
        return Stream.of(rule.buildSystem(), rule.packagingEquals(), rule.packagingNotEquals(),
                rule.dependencyContains(), rule.pathMatches(), rule.fileExists()).filter(Objects::nonNull);
    }

    static void requireLabel(String name) {
        if (!KitGrammar.LABEL.matcher(name).matches()) {
            throw KitRefusal.of(KitRefusal.Reason.VOCABULARY_INVALID, "'%s' is outside the label grammar"
                    .formatted(name));
        }
    }

    /** @return the technology as the vocabulary holds it, its rule in the form of the compiled ones */
    public KitTechnology technology() {
        var rule = ApplicabilityRule.builder().ruleId(RULE_ID_PREFIX + name).when(detectionRule)
                .activateProfiles(Set.of(ActivatableProfile.IMPLEMENTATION))
                .promoteOptionalSkillsToDefault(Set.of()).build();
        return KitTechnology.builder().name(name).ecosystem(ecosystem).parent(parent).concerns(concerns)
                .detectionRule(rule).fileGlobs(fileGlobs).build();
    }
}
