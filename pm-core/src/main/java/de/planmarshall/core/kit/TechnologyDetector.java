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

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.domain.TechnologyEvidence;

/**
 * Runs the detection rules of the vocabulary's technologies over the facts of one module (PM-SKILL-6).
 * <p>
 * The detector is pure: it reads the module's facts and the vocabulary and nothing else. A module's ecosystems are those
 * of its build systems ({@link #ecosystemOfBuildSystem(String)}). A technology is evaluated on a module of its own
 * ecosystem, and a technology of {@code general} on every module, because a technology belongs to one ecosystem: the
 * dependency that shows {@code java-cui} on a Maven module does not show it on an npm module. Per detected technology
 * the result carries the {@link TechnologyEvidence}: the first predicate of the rule, in the order of the predicate
 * grammar, of a rule that holds. A rule holds or does not; nothing is derived from the kind of its predicate.
 *
 * @param vocabulary the vocabulary whose technologies are detected
 * @since 0.1
 */
public record TechnologyDetector(KitVocabulary vocabulary) {

    /** The ecosystem each compiled build system belongs to (Kits § What Makes an Ecosystem). */
    private static final Map<String, String> BUILD_SYSTEM_ECOSYSTEMS = Map.of(
            "maven", "java",
            "gradle", "java",
            "npm", "javascript",
            "pyproject", "python",
            "documentation", "docs",
            "marshall-plugin", "marshall-plugin");

    /**
     * @throws NullPointerException if the vocabulary is {@code null}
     */
    public TechnologyDetector {
        Objects.requireNonNull(vocabulary, "vocabulary");
    }

    /**
     * @param buildSystem the wire name of a build system, as a module record's {@code build_systems} states it
     * @return the ecosystem the build system belongs to; empty for a build system no ecosystem has
     */
    public static Optional<String> ecosystemOfBuildSystem(String buildSystem) {
        return Optional.ofNullable(BUILD_SYSTEM_ECOSYSTEMS.get(Objects.requireNonNull(buildSystem, "buildSystem")));
    }

    /**
     * Evaluates the detection rule of one technology on one module, whatever the ecosystems of the two.
     *
     * @param technology the technology
     * @param facts      the discovered facts of the module
     * @return the evidence of the rule; empty where the rule does not hold
     * @throws KitVocabularyRefusal if the technology carries no detection rule, so it could never be derived
     */
    public static Optional<TechnologyEvidence> evidence(KitTechnology technology, DiscoveredModuleFacts facts) {
        Objects.requireNonNull(technology, "technology");
        Objects.requireNonNull(facts, "facts");
        var rule = technology.detectionRuleValue().orElseThrow(() -> KitVocabularyRefusal.of(
                KitVocabularyRefusal.Reason.TECHNOLOGY_WITHOUT_DETECTION_RULE,
                "the technology '%s' has no detection rule".formatted(technology.name())));
        return rule.when().evidence(facts);
    }

    /**
     * @param facts the discovered facts of the module
     * @return the ecosystems of the module's build systems that the vocabulary holds
     */
    public Set<String> ecosystems(DiscoveredModuleFacts facts) {
        var ecosystems = new LinkedHashSet<String>();
        for (var buildSystem : facts.buildSystems()) {
            ecosystemOfBuildSystem(buildSystem).filter(vocabulary.ecosystems()::contains).ifPresent(ecosystems::add);
        }
        return Set.copyOf(ecosystems);
    }

    /**
     * @param facts the discovered facts of the module
     * @return the technologies of the module's ecosystems and of {@code general} whose rule holds, each with its
     *         evidence, keyed by the technology label
     */
    public Map<String, TechnologyEvidence> technologies(DiscoveredModuleFacts facts) {
        var ecosystems = ecosystems(facts);
        var detected = new TreeMap<String, TechnologyEvidence>();
        for (var name : vocabulary.technologies()) {
            var technology = vocabulary.technology(name).orElseThrow();
            if (KitVocabulary.GENERAL.equals(technology.ecosystem()) || ecosystems.contains(technology.ecosystem())) {
                evidence(technology, facts).ifPresent(evidence -> detected.put(name, evidence));
            }
        }
        return Map.copyOf(detected);
    }

    /**
     * @param facts the discovered facts of the module, as the crawl read them
     * @return the same facts with the module's ecosystems and detected technologies
     */
    public DiscoveredModuleFacts detect(DiscoveredModuleFacts facts) {
        return facts.withKit(ecosystems(facts), technologies(facts));
    }
}
