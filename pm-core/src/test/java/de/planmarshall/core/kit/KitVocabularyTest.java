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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.domain.ActivatableProfile;
import de.planmarshall.core.domain.ApplicabilityRule;
import de.planmarshall.core.domain.KitDeclaration;
import de.planmarshall.core.domain.WhenPredicate;

/**
 * The {@link KitVocabulary} over its compiled seed, declarations, operator technologies and aliases. The label, ecosystem
 * and grammar literals below are the specification's contract values.
 */
@DisplayName("Kit vocabulary")
class KitVocabularyTest {

    private static ApplicabilityRule rule(String ruleId) {
        return ApplicabilityRule.builder().ruleId(ruleId)
                .when(WhenPredicate.builder().fileExists("pom.xml").build())
                .activateProfiles(Set.of(ActivatableProfile.IMPLEMENTATION))
                .promoteOptionalSkillsToDefault(Set.of()).build();
    }

    private static KitTechnology technology(String name, String ecosystem, String parent, Set<String> concerns,
            ApplicabilityRule rule) {
        return new KitTechnology(name, ecosystem, parent, concerns, rule, List.of());
    }

    private static KitDeclaration declaration(String ecosystem, String technology, String parent,
            Set<String> concerns) {
        return KitDeclaration.builder().ecosystem(ecosystem)
                .technology(new KitDeclaration.KitTechnology(technology, parent, concerns)).skills(Map.of()).build();
    }

    @Test
    @DisplayName("the compiled seed over the six compiled ecosystems is valid")
    void compiledSeedIsValid() {
        var vocabulary = KitVocabulary.seed();

        assertAll("the compiled seed",
                () -> assertEquals(Set.of("java", "javascript", "python", "docs", "marshall-plugin", "general"),
                        vocabulary.ecosystems(), "The seed carries the six compiled ecosystems"),
                () -> assertEquals(Set.of("implementation", "module-testing", "integration-testing", "documentation",
                        "review"), vocabulary.activities(), "The seed carries the five activities"),
                () -> assertEquals(Set.of("ui", "api", "data", "integration", "infrastructure"),
                        vocabulary.concerns(), "The seed carries the five concerns"),
                () -> assertTrue(vocabulary.technologies().containsAll(Set.of("quarkus", "junit", "lombok",
                                "java-cui", "svelte", "sveltekit", "react", "jest", "css", "javascript-cui", "pytest",
                                "asciidoc", "markdown", "plantuml", "requirements", "oci")),
                        "The seed carries the seed technologies"),
                () -> assertTrue(vocabulary.technologies().stream()
                                .allMatch(name -> vocabulary.technology(name).orElseThrow().detectionRuleValue().isPresent()),
                        "Every seed technology carries a detection rule"),
                () -> assertEquals("svelte", vocabulary.parentOf("sveltekit").orElseThrow(),
                        "The sveltekit technology has parent svelte"),
                () -> assertTrue(vocabulary.parentOf("quarkus").isEmpty(),
                        "A top-level technology has no parent technology"),
                () -> assertEquals(Set.of("ui"), vocabulary.impliedConcerns("svelte"),
                        "The svelte technology implies ui"),
                () -> assertEquals(Set.of("infrastructure"), vocabulary.impliedConcerns("oci"),
                        "The oci technology implies infrastructure"));
    }

    @Test
    @DisplayName("a label on two axes is refused and the matched control is accepted")
    void labelOnTwoAxesIsRefused() {
        var seed = KitVocabulary.seed();
        var operators = List.of(technology("ui", "java", "java", Set.of(), rule("kit-ui")));
        var refusal = assertThrows(KitVocabularyRefusal.class,
                () -> seed.withOperatorTechnologies(operators, Map.of()),
                "The operator technology on the concern label is refused");
        var control = seed.withOperatorTechnologies(
                List.of(technology("kotlin", "java", "java", Set.of(), rule("kit-kotlin"))), Map.of());

        assertAll("the label on two axes",
                () -> assertEquals(KitVocabularyRefusal.Reason.LABEL_ON_TWO_AXES, refusal.reason(),
                        "The refusal is classified as a label on two axes"),
                () -> assertTrue(control.isLabelOnAxis("kotlin", KitAxis.TECHNOLOGY),
                        "The matched control technology is accepted"));
    }

    @Test
    @DisplayName("a technology of two ecosystems is refused and distinct technologies are accepted")
    void technologyOfTwoEcosystemsIsRefused() {
        var rules = Map.of("shared-tech", rule("kit-shared"));
        var declarations = List.of(declaration("java", "shared-tech", "java", Set.of()),
                declaration("docs", "shared-tech", "docs", Set.of()));
        var refusal = assertThrows(KitVocabularyRefusal.class,
                () -> KitVocabulary.compiled(declarations, rules, Map.of(), List.of(), Map.of()),
                "One technology in two ecosystems is refused");
        var control = KitVocabulary.compiled(
                List.of(declaration("java", "java-tech", "java", Set.of()),
                        declaration("docs", "docs-tech", "docs", Set.of())),
                Map.of("java-tech", rule("kit-java-tech"), "docs-tech", rule("kit-docs-tech")), Map.of(), List.of(),
                Map.of());

        assertAll("the technology of two ecosystems",
                () -> assertEquals(KitVocabularyRefusal.Reason.TECHNOLOGY_ECOSYSTEM_CONFLICT, refusal.reason(),
                        "The refusal is classified as a technology of two ecosystems"),
                () -> assertTrue(control.technologies().containsAll(Set.of("java-tech", "docs-tech")),
                        "The matched control technologies are accepted"));
    }

    @Test
    @DisplayName("a parent outside the ecosystem is refused and a same-ecosystem parent is accepted")
    void parentOutsideEcosystemIsRefused() {
        var seed = KitVocabulary.seed();
        var operators = List.of(technology("kotlin", "java", "svelte", Set.of(), rule("kit-kotlin")));
        var refusal = assertThrows(KitVocabularyRefusal.class,
                () -> seed.withOperatorTechnologies(operators, Map.of()),
                "A parent of another ecosystem is refused");
        var control = seed.withOperatorTechnologies(
                List.of(technology("kotlin", "java", "java", Set.of(), rule("kit-kotlin"))), Map.of());

        assertAll("the parent outside the ecosystem",
                () -> assertEquals(KitVocabularyRefusal.Reason.PARENT_OUTSIDE_ECOSYSTEM, refusal.reason(),
                        "The refusal is classified as a parent outside the ecosystem"),
                () -> assertTrue(control.technology("kotlin").isPresent(),
                        "The matched control technology is accepted"));
    }

    @Test
    @DisplayName("a technology without a detection rule is refused and the matched control is accepted")
    void technologyWithoutDetectionRuleIsRefused() {
        var seed = KitVocabulary.seed();
        var operators = List.of(technology("kotlin", "java", "java", Set.of(), null));
        var refusal = assertThrows(KitVocabularyRefusal.class,
                () -> seed.withOperatorTechnologies(operators, Map.of()),
                "A technology without a detection rule is refused");
        var control = seed.withOperatorTechnologies(
                List.of(technology("kotlin", "java", "java", Set.of(), rule("kit-kotlin"))), Map.of());

        assertAll("the technology without a rule",
                () -> assertEquals(KitVocabularyRefusal.Reason.TECHNOLOGY_WITHOUT_DETECTION_RULE, refusal.reason(),
                        "The refusal is classified as a missing detection rule"),
                () -> assertTrue(control.technology("kotlin").orElseThrow().detectionRuleValue().isPresent(),
                        "The matched control technology carries its rule"));
    }

    @Test
    @DisplayName("an alias that is a second label is refused and a free alias is accepted")
    void aliasThatIsALabelIsRefused() {
        var seed = KitVocabulary.seed();
        var aliases = Map.of("ui", "asciidoc");
        var refusal = assertThrows(KitVocabularyRefusal.class,
                () -> seed.withOperatorTechnologies(List.of(), aliases),
                "An alias naming an existing label is refused");
        var control = seed.withOperatorTechnologies(List.of(), Map.of("adoc", "asciidoc"));

        assertAll("the alias that is a label",
                () -> assertEquals(KitVocabularyRefusal.Reason.ALIAS_IS_A_LABEL, refusal.reason(),
                        "The refusal is classified as an alias on a label"),
                () -> assertEquals("asciidoc", control.canonical("adoc").orElseThrow(),
                        "The matched control alias resolves to its target"),
                () -> assertEquals(KitAxis.TECHNOLOGY, control.axisOf("adoc").orElseThrow(),
                        "The matched control alias belongs to its target axis"));
    }

    @Test
    @DisplayName("an operator technology shadowing a compiled one is refused and a new one is accepted")
    void operatorTechnologyShadowingCompiledIsRefused() {
        var seed = KitVocabulary.seed();
        var operators = List.of(technology("asciidoc", "docs", "docs", Set.of(), rule("kit-asciidoc")));
        var refusal = assertThrows(KitVocabularyRefusal.class,
                () -> seed.withOperatorTechnologies(operators, Map.of()),
                "An operator technology shadowing a compiled name is refused");
        var control = seed.withOperatorTechnologies(
                List.of(technology("kotlin", "java", "java", Set.of(), rule("kit-kotlin"))), Map.of());

        assertAll("the shadowing operator technology",
                () -> assertEquals(KitVocabularyRefusal.Reason.OPERATOR_TECHNOLOGY_SHADOWS_COMPILED, refusal.reason(),
                        "The refusal is classified as shadowing a compiled technology"),
                () -> assertTrue(control.technology("kotlin").isPresent(),
                        "The matched control operator technology is accepted"));
    }

    @Test
    @DisplayName("a compiled vocabulary is built from declarations, rules, globs, operators and aliases")
    void compiledVocabularyCombinesAllSources() {
        var rules = Map.of("label-demo", rule("kit-label-demo"));
        var globs = Map.of("label-demo", List.of("*.demo"));
        var vocabulary = KitVocabulary.compiled(
                List.of(declaration("java", "label-demo", "java", Set.of("ui"))), rules, globs,
                List.of(technology("kotlin", "java", "java", Set.of(), rule("kit-kotlin"))),
                Map.of("demo", "label-demo"));
        var compiled = vocabulary.technology("label-demo").orElseThrow();

        assertAll("the compiled vocabulary sources",
                () -> assertEquals(Set.of("ui"), compiled.concerns(),
                        "The declaration concerns are carried into the technology"),
                () -> assertEquals(List.of("*.demo"), compiled.fileGlobs(),
                        "The declaration globs are carried into the technology"),
                () -> assertTrue(compiled.detectionRuleValue().isPresent(),
                        "The declaration rule is carried into the technology"),
                () -> assertEquals(KitAxis.TECHNOLOGY, vocabulary.axisOf("demo").orElseThrow(),
                        "The alias resolves to the declared technology"),
                () -> assertTrue(vocabulary.technology("kotlin").isPresent(),
                        "The operator technology is merged into the vocabulary"));
    }
}
