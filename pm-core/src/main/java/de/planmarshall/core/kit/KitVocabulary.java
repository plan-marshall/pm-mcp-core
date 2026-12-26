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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;

import de.planmarshall.core.domain.ActivatableProfile;
import de.planmarshall.core.domain.ApplicabilityRule;
import de.planmarshall.core.domain.KitDeclaration;
import de.planmarshall.core.domain.WhenPredicate;

/**
 * The closed label vocabulary of the kit: the compiled seed built from {@link KitDeclaration}s plus operator
 * technologies and aliases (Kits § The Label Vocabulary).
 * <p>
 * The compiled seed carries the six compiled ecosystems ({@code KitDeclaration.ECOSYSTEMS}: {@code java}, {@code
 * javascript}, {@code python}, {@code docs}, {@code marshall-plugin}, {@code general}), their seed technologies with a
 * detection rule each, the five concerns and the five activities. A vocabulary build refuses a label claimed on two
 * axes, a technology declared in two ecosystems or with two different definitions, a parent outside the technology's
 * ecosystem or a parent cycle, a technology without a detection rule, an alias that is a second label or names an
 * unknown target, an operator technology naming an unknown label, and an operator technology shadowing a compiled one.
 * Aliases resolve one hop to a label of the vocabulary and are never labels themselves.
 *
 * @since 0.1
 */
public final class KitVocabulary {

    /** The ecosystem that holds what needs no toolchain and passes the ecosystem axis for every task. */
    public static final String GENERAL = "general";

    private static final String JAVA = "java";
    private static final String JAVASCRIPT = "javascript";
    private static final String PYTHON = "python";
    private static final String DOCS = "docs";
    private static final String SVELTE = "svelte";
    private static final String CSS = "css";
    private static final String QUARKUS = "quarkus";
    private static final String JUNIT = "junit";
    private static final String LOMBOK = "lombok";
    private static final String JAVA_CUI = "java-cui";
    private static final String SVELTEKIT = "sveltekit";
    private static final String REACT = "react";
    private static final String JEST = "jest";
    private static final String JAVASCRIPT_CUI = "javascript-cui";
    /** The coordinate fragment of the CUI libraries: the group of the Java ones, the scope of the npm ones. */
    private static final String CUI = "cuioss";
    private static final String PYTEST = "pytest";
    private static final String ASCIIDOC = "asciidoc";
    private static final String MARKDOWN = "markdown";
    private static final String PLANTUML = "plantuml";
    private static final String REQUIREMENTS = "requirements";
    private static final String OCI = "oci";
    private static final String OPERATOR_SOURCE = "operator technology";

    private static final Set<String> SEED_CONCERNS = Set.of("ui", "api", "data", "integration", "infrastructure");

    private static final Set<String> SEED_ACTIVITIES = Set.of("implementation", "module-testing",
            "integration-testing", "documentation", "review");

    private final Map<KitAxis, Set<String>> labels;
    private final Map<String, KitTechnology> technologies;
    private final Map<String, String> aliases;
    private final Set<String> compiledTechnologies;

    private KitVocabulary(Map<KitAxis, Set<String>> labels, Map<String, KitTechnology> technologies,
            Map<String, String> aliases, Set<String> compiledTechnologies) {
        this.labels = freezeLabels(labels);
        this.technologies = Collections.unmodifiableMap(new LinkedHashMap<>(technologies));
        this.aliases = Collections.unmodifiableMap(new LinkedHashMap<>(aliases));
        this.compiledTechnologies = Collections.unmodifiableSet(new LinkedHashSet<>(compiledTechnologies));
    }

    /**
     * The compiled seed over the six compiled ecosystems, their seed technologies with their detection rules, the five
     * concerns and the five activities (Kits § The Label Vocabulary, Seed).
     *
     * @return the compiled seed vocabulary
     */
    public static KitVocabulary seed() {
        return compiled(seedDeclarations(), seedRules(), seedGlobs(), List.of(), Map.of());
    }

    /**
     * Builds the compiled vocabulary from the kit declarations of the shipped descriptors, the detection rules and file
     * globs of their technologies, the operator technologies and the aliases.
     *
     * @param declarations       the kit declarations of the descriptors
     * @param detectionRules     the detection rule per compiled technology name
     * @param fileGlobs          the file globs per compiled technology name
     * @param operatorTechnologies the operator's technologies
     * @param aliases            aliases mapping an alias to a label of the vocabulary
     * @return the vocabulary
     * @throws KitVocabularyRefusal if the vocabulary breaks one of the label rules
     */
    public static KitVocabulary compiled(Collection<KitDeclaration> declarations,
            Map<String, ApplicabilityRule> detectionRules, Map<String, List<String>> fileGlobs,
            Collection<KitTechnology> operatorTechnologies, Map<String, String> aliases) {
        Objects.requireNonNull(declarations, "declarations");
        Objects.requireNonNull(detectionRules, "detectionRules");
        Objects.requireNonNull(fileGlobs, "fileGlobs");
        var labels = emptyLabels();
        SEED_CONCERNS.forEach(concern -> addLabel(labels, KitAxis.CONCERN, concern, "seed"));
        SEED_ACTIVITIES.forEach(activity -> addLabel(labels, KitAxis.ACTIVITY, activity, "seed"));
        var technologies = new LinkedHashMap<String, KitTechnology>();
        var compiledNames = new LinkedHashSet<String>();
        for (var declaration : declarations) {
            collectDeclaration(labels, technologies, compiledNames, declaration, detectionRules, fileGlobs);
        }
        mergeOperators(labels, technologies, compiledNames, operatorTechnologies);
        validateParents(technologies);
        var checkedAliases = validateAliases(labels, aliases);
        return new KitVocabulary(labels, technologies, checkedAliases, compiledNames);
    }

    private static void collectDeclaration(Map<KitAxis, Set<String>> labels,
            Map<String, KitTechnology> technologies, Set<String> compiledNames, KitDeclaration declaration,
            Map<String, ApplicabilityRule> detectionRules, Map<String, List<String>> fileGlobs) {
        addLabel(labels, KitAxis.ECOSYSTEM, declaration.ecosystem(), "declaration");
        declaration.skills().values().forEach(skill -> skill.concerns()
                .forEach(concern -> addLabel(labels, KitAxis.CONCERN, concern, "declaration skill")));
        var technology = declaration.technology();
        if (technology == null) {
            return;
        }
        addLabel(labels, KitAxis.TECHNOLOGY, technology.name(), "declaration technology");
        technology.concerns()
                .forEach(concern -> addLabel(labels, KitAxis.CONCERN, concern, "declaration technology"));
        var previous = technologies.get(technology.name());
        var rule = detectionRules.get(technology.name());
        if (rule == null) {
            throw KitVocabularyRefusal.of(KitVocabularyRefusal.Reason.TECHNOLOGY_WITHOUT_DETECTION_RULE,
                    "the technology '%s' of descriptor ecosystem '%s' has no detection rule".formatted(
                            technology.name(), declaration.ecosystem()));
        }
        var globs = fileGlobs.getOrDefault(technology.name(), List.of());
        var defined = new KitTechnology(technology.name(), declaration.ecosystem(), technology.parent(),
                technology.concerns(), rule, globs);
        if (previous != null) {
            if (!previous.ecosystem().equals(declaration.ecosystem())) {
                throw KitVocabularyRefusal.of(KitVocabularyRefusal.Reason.TECHNOLOGY_ECOSYSTEM_CONFLICT,
                        "the technology '%s' belongs to ecosystem '%s' and '%s'".formatted(technology.name(),
                                previous.ecosystem(), declaration.ecosystem()));
            }
            requireSameDefinition(previous, defined);
            compiledNames.add(technology.name());
            return;
        }
        technologies.put(technology.name(), defined);
        compiledNames.add(technology.name());
    }

    private static void requireSameDefinition(KitTechnology previous, KitTechnology defined) {
        if (!previous.equals(defined)) {
            throw KitVocabularyRefusal.of(KitVocabularyRefusal.Reason.DUPLICATE_TECHNOLOGY_DEFINITION,
                    "the technology '%s' has two different definitions".formatted(defined.name()));
        }
    }

    private static void mergeOperators(Map<KitAxis, Set<String>> labels,
            Map<String, KitTechnology> technologies, Set<String> compiledNames,
            Collection<KitTechnology> operatorTechnologies) {
        Objects.requireNonNull(operatorTechnologies, "operatorTechnologies");
        for (var operator : operatorTechnologies) {
            Objects.requireNonNull(operator, "operator");
            if (compiledNames.contains(operator.name())) {
                throw KitVocabularyRefusal.of(KitVocabularyRefusal.Reason.OPERATOR_TECHNOLOGY_SHADOWS_COMPILED,
                        "the operator technology '%s' shadows the compiled technology".formatted(operator.name()));
            }
            var previous = technologies.get(operator.name());
            if (previous != null) {
                if (!previous.ecosystem().equals(operator.ecosystem())) {
                    throw KitVocabularyRefusal.of(KitVocabularyRefusal.Reason.TECHNOLOGY_ECOSYSTEM_CONFLICT,
                            "the technology '%s' belongs to ecosystem '%s' and '%s'".formatted(operator.name(),
                                    previous.ecosystem(), operator.ecosystem()));
                }
                requireSameDefinition(previous, operator);
                continue;
            }
            requireLabel(labels, KitAxis.ECOSYSTEM, operator.ecosystem(), OPERATOR_SOURCE);
            addLabel(labels, KitAxis.TECHNOLOGY, operator.name(), OPERATOR_SOURCE);
            for (var concern : operator.concerns()) {
                requireLabel(labels, KitAxis.CONCERN, concern, OPERATOR_SOURCE);
            }
            if (operator.detectionRule() == null) {
                throw KitVocabularyRefusal.of(KitVocabularyRefusal.Reason.TECHNOLOGY_WITHOUT_DETECTION_RULE,
                        "the operator technology '%s' has no detection rule".formatted(operator.name()));
            }
            technologies.put(operator.name(), operator);
        }
    }

    private static void validateParents(Map<String, KitTechnology> technologies) {
        for (var technology : technologies.values()) {
            var parent = technology.parent();
            if (parent.equals(technology.ecosystem())) {
                continue;
            }
            var parentTechnology = technologies.get(parent);
            if (parentTechnology == null || !parentTechnology.ecosystem().equals(technology.ecosystem())) {
                throw KitVocabularyRefusal.of(KitVocabularyRefusal.Reason.PARENT_OUTSIDE_ECOSYSTEM,
                        "the technology '%s' of ecosystem '%s' names parent '%s' outside it".formatted(technology.name(),
                                technology.ecosystem(), parent));
            }
        }
        for (var technology : technologies.values()) {
            var seen = new LinkedHashSet<String>();
            var current = technology;
            while (true) {
                if (!seen.add(current.name())) {
                    throw KitVocabularyRefusal.of(KitVocabularyRefusal.Reason.PARENT_CYCLE,
                            "the technology '%s' lies on a parent cycle".formatted(technology.name()));
                }
                var parent = current.parentTechnology().orElse(null);
                if (parent == null) {
                    break;
                }
                current = technologies.get(parent);
            }
        }
    }

    private static Map<String, String> validateAliases(Map<KitAxis, Set<String>> labels,
            Map<String, String> aliases) {
        Objects.requireNonNull(aliases, "aliases");
        var result = new LinkedHashMap<String, String>();
        for (var entry : aliases.entrySet()) {
            var alias = entry.getKey();
            var target = entry.getValue();
            if (alias == null || alias.isBlank() || target == null || target.isBlank()) {
                throw new IllegalArgumentException("An alias names a non-blank alias and target");
            }
            if (isAnyLabel(labels, alias)) {
                throw KitVocabularyRefusal.of(KitVocabularyRefusal.Reason.ALIAS_IS_A_LABEL,
                        "the alias '%s' is already a label".formatted(alias));
            }
            if (!isAnyLabel(labels, target) || aliases.containsKey(target)) {
                throw KitVocabularyRefusal.of(KitVocabularyRefusal.Reason.ALIAS_TARGET_UNKNOWN,
                        "the alias '%s' names '%s', which is no label of the vocabulary".formatted(alias, target));
            }
            result.put(alias, target);
        }
        return result;
    }

    private static Map<KitAxis, Set<String>> emptyLabels() {
        var labels = new EnumMap<KitAxis, Set<String>>(KitAxis.class);
        for (var axis : KitAxis.values()) {
            labels.put(axis, new LinkedHashSet<>());
        }
        return labels;
    }

    private static Map<KitAxis, Set<String>> freezeLabels(Map<KitAxis, Set<String>> labels) {
        var frozen = new EnumMap<KitAxis, Set<String>>(KitAxis.class);
        for (var axis : KitAxis.values()) {
            frozen.put(axis, Collections.unmodifiableSet(new LinkedHashSet<>(labels.get(axis))));
        }
        return Collections.unmodifiableMap(frozen);
    }

    private static void addLabel(Map<KitAxis, Set<String>> labels, KitAxis axis, String label, String source) {
        if (label.isBlank()) {
            throw new IllegalArgumentException("A " + source + " label is non-blank");
        }
        for (var other : KitAxis.values()) {
            if (other != axis && labels.get(other).contains(label)) {
                throw KitVocabularyRefusal.of(KitVocabularyRefusal.Reason.LABEL_ON_TWO_AXES,
                        "the label '%s' is on axes '%s' and '%s'".formatted(label, other.wire(), axis.wire()));
            }
        }
        labels.get(axis).add(label);
    }

    private static void requireLabel(Map<KitAxis, Set<String>> labels, KitAxis axis, String label, String source) {
        if (labels.get(axis).contains(label)) {
            return;
        }
        if (isAnyLabel(labels, label)) {
            throw KitVocabularyRefusal.of(KitVocabularyRefusal.Reason.LABEL_ON_TWO_AXES,
                    "the %s label '%s' is on another axis".formatted(source, label));
        }
        throw KitVocabularyRefusal.of(KitVocabularyRefusal.Reason.UNKNOWN_LABEL,
                "the %s names '%s', which is no '%s' label".formatted(source, label, axis.wire()));
    }

    private static boolean isAnyLabel(Map<KitAxis, Set<String>> labels, String label) {
        for (var axis : KitAxis.values()) {
            if (labels.get(axis).contains(label)) {
                return true;
            }
        }
        return false;
    }

    /**
     * @param name a label or alias
     * @return the label the name resolves to; empty when the name is neither a label nor a known alias
     */
    public Optional<String> canonical(String name) {
        Objects.requireNonNull(name, "name");
        if (isAnyLabel(labels, name)) {
            return Optional.of(name);
        }
        return Optional.ofNullable(aliases.get(name));
    }

    /**
     * @param name a label or alias
     * @return the axis the name belongs to; empty for an unknown name
     */
    public Optional<KitAxis> axisOf(String name) {
        var resolved = canonical(name).orElse(null);
        if (resolved == null) {
            return Optional.empty();
        }
        for (var axis : KitAxis.values()) {
            if (labels.get(axis).contains(resolved)) {
                return Optional.of(axis);
            }
        }
        return Optional.empty();
    }

    /**
     * @param name a label or alias
     * @return whether the name resolves to a label of this vocabulary
     */
    public boolean isLabel(String name) {
        return canonical(name).isPresent();
    }

    /**
     * @param name a label or alias
     * @param axis the axis to check
     * @return whether the name resolves to a label of the axis
     */
    public boolean isLabelOnAxis(String name, KitAxis axis) {
        Objects.requireNonNull(axis, "axis");
        return canonical(name).filter(resolved -> labels.get(axis).contains(resolved)).isPresent();
    }

    /**
     * @param axis the axis
     * @return the labels of the axis
     */
    public Set<String> labels(KitAxis axis) {
        Objects.requireNonNull(axis, "axis");
        return labels.get(axis);
    }

    /** @return the ecosystem labels */
    public Set<String> ecosystems() {
        return labels(KitAxis.ECOSYSTEM);
    }

    /** @return the technology labels */
    public Set<String> technologies() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(technologies.keySet()));
    }

    /** @return the concern labels */
    public Set<String> concerns() {
        return labels(KitAxis.CONCERN);
    }

    /** @return the activity labels */
    public Set<String> activities() {
        return labels(KitAxis.ACTIVITY);
    }

    /** @return the aliases of the vocabulary, each resolving to a label */
    public Map<String, String> aliases() {
        return aliases;
    }

    /**
     * @param name a technology label or alias
     * @return the technology; empty when the name names no technology of the vocabulary
     */
    public Optional<KitTechnology> technology(String name) {
        return canonical(name).flatMap(resolved -> Optional.ofNullable(technologies.get(resolved)));
    }

    /**
     * @param ecosystem an ecosystem label
     * @return the technologies of the ecosystem
     */
    public Set<String> technologiesOfEcosystem(String ecosystem) {
        var result = new LinkedHashSet<String>();
        technologies.values().forEach(technology -> {
            if (technology.ecosystem().equals(ecosystem)) {
                result.add(technology.name());
            }
        });
        return Collections.unmodifiableSet(result);
    }

    /**
     * @param technology a technology label or alias
     * @return the parent technology; empty for a top-level technology
     * @throws IllegalArgumentException if the name names no technology of the vocabulary
     */
    public Optional<String> parentOf(String technology) {
        return requiredTechnology(technology).parentTechnology();
    }

    /**
     * @param technology a technology label or alias
     * @return the concerns the technology implies
     * @throws IllegalArgumentException if the name names no technology of the vocabulary
     */
    public Set<String> impliedConcerns(String technology) {
        return requiredTechnology(technology).concerns();
    }

    private KitTechnology requiredTechnology(String technology) {
        return technology(technology).orElseThrow(() -> new IllegalArgumentException(
                "'%s' is no technology of the vocabulary".formatted(technology)));
    }

    /**
     * Returns a vocabulary with the operator technologies and aliases merged into this one, refusing any operator
     * technology that shadows a compiled one and every rule the build enforces.
     *
     * @param operatorTechnologies the operator's technologies
     * @param newAliases           additional aliases
     * @return the merged vocabulary
     * @throws KitVocabularyRefusal if an operator technology or alias breaks a vocabulary rule
     */
    public KitVocabulary withOperatorTechnologies(Collection<KitTechnology> operatorTechnologies,
            Map<String, String> newAliases) {
        var labelsCopy = new EnumMap<KitAxis, Set<String>>(KitAxis.class);
        for (var axis : KitAxis.values()) {
            labelsCopy.put(axis, new LinkedHashSet<>(labels.get(axis)));
        }
        var technologiesCopy = new LinkedHashMap<>(technologies);
        mergeOperators(labelsCopy, technologiesCopy, compiledTechnologies, operatorTechnologies);
        validateParents(technologiesCopy);
        var aliasesCopy = new LinkedHashMap<>(aliases);
        aliasesCopy.putAll(Objects.requireNonNull(newAliases, "newAliases"));
        var checkedAliases = validateAliases(labelsCopy, aliasesCopy);
        return new KitVocabulary(labelsCopy, technologiesCopy, checkedAliases, compiledTechnologies);
    }

    private static List<KitDeclaration> seedDeclarations() {
        var declarations = new ArrayList<KitDeclaration>();
        for (var ecosystem : KitDeclaration.ECOSYSTEMS.stream().sorted().toList()) {
            declarations.add(KitDeclaration.builder().ecosystem(ecosystem).skills(Map.of()).build());
        }
        for (var seed : seedTechnologies()) {
            declarations.add(KitDeclaration.builder().ecosystem(seed.ecosystem())
                    .technology(new KitDeclaration.KitTechnology(seed.name(), seed.parent(), seed.concerns()))
                    .skills(Map.of()).build());
        }
        return List.copyOf(declarations);
    }

    private static Map<String, ApplicabilityRule> seedRules() {
        var rules = new LinkedHashMap<String, ApplicabilityRule>();
        for (var seed : seedTechnologies()) {
            rules.put(seed.name(), seedRule(seed.name(), seed.when()));
        }
        return rules;
    }

    private static ApplicabilityRule seedRule(String technology, WhenPredicate when) {
        return ApplicabilityRule.builder().ruleId("kit-" + technology).when(when)
                .activateProfiles(Set.of(ActivatableProfile.IMPLEMENTATION))
                .promoteOptionalSkillsToDefault(Set.of()).build();
    }

    private static Map<String, List<String>> seedGlobs() {
        var globs = new LinkedHashMap<String, List<String>>();
        for (var seed : seedTechnologies()) {
            if (!seed.globs().isEmpty()) {
                globs.put(seed.name(), seed.globs());
            }
        }
        return globs;
    }

    private static List<SeedTechnology> seedTechnologies() {
        return List.of(
                seed(JAVA, QUARKUS, JAVA, Set.of(), dependency(QUARKUS), List.of()),
                seed(JAVA, JUNIT, JAVA, Set.of(), dependency(JUNIT), List.of()),
                seed(JAVA, LOMBOK, JAVA, Set.of(), dependency(LOMBOK), List.of()),
                seed(JAVA, JAVA_CUI, JAVA, Set.of(), dependency(CUI), List.of()),
                seed(JAVASCRIPT, SVELTE, JAVASCRIPT, Set.of("ui"), dependency(SVELTE), List.of("*.svelte")),
                seed(JAVASCRIPT, SVELTEKIT, SVELTE, Set.of(), dependency("@sveltejs/kit"), List.of()),
                seed(JAVASCRIPT, REACT, JAVASCRIPT, Set.of(), dependency(REACT), List.of()),
                seed(JAVASCRIPT, JEST, JAVASCRIPT, Set.of(), dependency(JEST), List.of()),
                seed(JAVASCRIPT, CSS, JAVASCRIPT, Set.of("ui"), dependency(CSS), List.of("*.css")),
                seed(JAVASCRIPT, JAVASCRIPT_CUI, JAVASCRIPT, Set.of(), dependency(CUI), List.of()),
                seed(PYTHON, PYTEST, PYTHON, Set.of(), dependency(PYTEST), List.of()),
                seed(DOCS, ASCIIDOC, DOCS, Set.of(), documentation(), List.of("*.adoc")),
                seed(DOCS, MARKDOWN, DOCS, Set.of(), documentation(), List.of("*.md")),
                seed(DOCS, PLANTUML, DOCS, Set.of(), documentation(), List.of("*.puml", "*.plantuml")),
                seed(DOCS, REQUIREMENTS, DOCS, Set.of(), file("Requirements.adoc"), List.of()),
                seed(GENERAL, OCI, GENERAL, Set.of("infrastructure"), file("Dockerfile"), List.of()));
    }

    private static SeedTechnology seed(String ecosystem, String name, String parent, Set<String> concerns,
            WhenPredicate when, List<String> globs) {
        return SeedTechnology.builder().ecosystem(ecosystem).name(name).parent(parent).concerns(concerns).when(when)
                .globs(globs).build();
    }

    private static WhenPredicate dependency(String literal) {
        return WhenPredicate.builder().dependencyContains(literal).build();
    }

    private static WhenPredicate documentation() {
        return WhenPredicate.builder().buildSystem("documentation").build();
    }

    private static WhenPredicate file(String name) {
        return WhenPredicate.builder().fileExists(name).build();
    }

    @Builder
    private record SeedTechnology(String ecosystem, String name, String parent, Set<String> concerns,
    WhenPredicate when, List<String> globs) {
    }
}
