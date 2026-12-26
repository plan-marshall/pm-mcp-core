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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.domain.TechnologyEvidence;

/**
 * Runs the detection rules of the vocabulary's technologies over the facts of one module (PM-SKILL-6).
 * <p>
 * The detector is pure: it reads the module's facts and the vocabulary and nothing else. A module's ecosystems are those
 * of its build systems ({@link #ecosystemOfBuildSystem(String)}), read through the discovery family of the build-system
 * record, so an operator's {@code mvnd} record with the family {@code maven} is of {@code java}. A technology is evaluated on a module of its own
 * ecosystem, and a technology of {@code general} on every module, because a technology belongs to one ecosystem: the
 * dependency that shows {@code java-cui} on a Maven module does not show it on an npm module. Per detected technology
 * the result carries the {@link TechnologyEvidence}: the first predicate of the rule, in the order of the predicate
 * grammar, of a rule that holds. A rule holds or does not; nothing is derived from the kind of its predicate.
 *
 * @param vocabulary        the vocabulary whose technologies are detected
 * @param discoveryFamilies the discovery family of each build-system record, keyed by the record's id; a build system
 *                          without an entry is its own family
 * @since 0.1
 */
public record TechnologyDetector(KitVocabulary vocabulary, Map<String, String> discoveryFamilies) {

    /** The ecosystem each discovery family belongs to (Kits § What Makes an Ecosystem). */
    private static final Map<String, String> BUILD_SYSTEM_ECOSYSTEMS = Map.of(
            "maven", "java",
            "gradle", "java",
            "npm", "javascript",
            "pyproject", "python",
            "documentation", "docs",
            "marshall-plugin", "marshall-plugin");

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public TechnologyDetector {
        Objects.requireNonNull(vocabulary, "vocabulary");
        discoveryFamilies = Map.copyOf(Objects.requireNonNull(discoveryFamilies, "discoveryFamilies"));
    }

    /**
     * A detector for the compiled build systems, each of which is its own discovery family.
     *
     * @param vocabulary the vocabulary whose technologies are detected
     */
    public TechnologyDetector(KitVocabulary vocabulary) {
        this(vocabulary, Map.of());
    }

    /**
     * @param buildSystem the discovery family of a build system, which is the id of a compiled one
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
            ecosystemOfBuildSystem(discoveryFamilies.getOrDefault(buildSystem, buildSystem))
                    .filter(vocabulary.ecosystems()::contains).ifPresent(ecosystems::add);
        }
        return Set.copyOf(ecosystems);
    }

    /**
     * @param facts the discovered facts of the module
     * @return the technologies of the module's ecosystems and of {@code general} whose rule holds, each with its
     *         evidence, keyed by the technology label
     */
    public Map<String, TechnologyEvidence> technologies(DiscoveredModuleFacts facts) {
        var detected = new TreeMap<String, TechnologyEvidence>();
        for (var technology : evaluated(facts)) {
            evidence(technology, facts).ifPresent(evidence -> detected.put(technology.name(), evidence));
        }
        return Map.copyOf(detected);
    }

    /**
     * The files a caller with access to the module's directory looks up before
     * {@link #detect(DiscoveredModuleFacts, Set)}: the {@code file_exists} predicates of the rules evaluated on the
     * module. The facts' own {@code files} hold what the crawl reads for its descriptors, not every file of the
     * directory.
     *
     * @param facts the discovered facts of the module
     * @return the module-relative paths the rules ask for
     */
    public Set<String> askedFiles(DiscoveredModuleFacts facts) {
        return evaluated(facts).stream().map(KitTechnology::detectionRuleValue).flatMap(Optional::stream)
                .map(rule -> rule.when().fileExists()).filter(Objects::nonNull)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** A technology is evaluated on a module of its ecosystem, and one of {@code general} on every module. */
    private List<KitTechnology> evaluated(DiscoveredModuleFacts facts) {
        var ecosystems = ecosystems(facts);
        return vocabulary.technologies().stream().map(name -> vocabulary.technology(name).orElseThrow())
                .filter(technology -> KitVocabulary.GENERAL.equals(technology.ecosystem())
                        || ecosystems.contains(technology.ecosystem()))
                .toList();
    }

    /**
     * @param facts the discovered facts of the module, as the crawl read them
     * @return the same facts with the module's ecosystems and detected technologies
     */
    public DiscoveredModuleFacts detect(DiscoveredModuleFacts facts) {
        return detect(facts, Set.of());
    }

    /**
     * Detects with files the caller found in the module's directory. They count for the rules alone: the returned facts
     * keep their own {@code files}, which the store holds and the drift report compares.
     *
     * @param facts        the discovered facts of the module, as the crawl read them
     * @param presentFiles the {@linkplain #askedFiles asked files} that exist in the module, module-relative
     * @return the same facts with the module's ecosystems and detected technologies
     */
    public DiscoveredModuleFacts detect(DiscoveredModuleFacts facts, Set<String> presentFiles) {
        return facts.withKit(ecosystems(facts), technologies(facts.withFiles(presentFiles)));
    }
}
