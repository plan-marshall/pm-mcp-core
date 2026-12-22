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

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.domain.ActivatableProfile;
import de.planmarshall.core.domain.ApplicabilityRule;
import de.planmarshall.core.domain.KitDeclaration;
import de.planmarshall.core.domain.WhenPredicate;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The {@link KitVocabulary} over its compiled seed, declarations, operator technologies and aliases. The label, ecosystem
 * and grammar literals below are the specification's contract values.
 */
@EnableGeneratorController
@DisplayName("Kit vocabulary")
class KitVocabularyTest {

    private static ApplicabilityRule rule(String ruleId) {
        return ApplicabilityRule.builder().ruleId(ruleId)
                .when(WhenPredicate.builder().fileExists("pom.xml").build())
                .activateProfiles(Set.of(ActivatableProfile.IMPLEMENTATION))
                .promoteOptionalSkillsToDefault(Set.of()).build();
    }

    private static String generatedName(String prefix) {
        return prefix + CoreGenerators.lowerCaseWords(4, 10).next();
    }

    private static List<String> distinctNames(String prefix, int count) {
        var names = new ArrayList<String>();
        while (names.size() < count) {
            var candidate = generatedName(prefix);
            if (!names.contains(candidate)) {
                names.add(candidate);
            }
        }
        return names;
    }

    private static KitTechnology technology(String name, String ecosystem, String parent, Set<String> concerns,
            @Nullable ApplicabilityRule rule) {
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
        var controlName = generatedName("op");
        var operators = List.of(technology("ui", "java", "java", Set.of(), rule(generatedName("rule"))));
        var refusal = assertThrows(KitVocabularyRefusal.class,
                () -> seed.withOperatorTechnologies(operators, Map.of()),
                "The operator technology on the concern label is refused");
        var control = seed.withOperatorTechnologies(
                List.of(technology(controlName, "java", "java", Set.of(), rule(generatedName("rule")))), Map.of());

        assertAll("the label on two axes",
                () -> assertEquals(KitVocabularyRefusal.Reason.LABEL_ON_TWO_AXES, refusal.reason(),
                        "The refusal is classified as a label on two axes"),
                () -> assertTrue(control.isLabelOnAxis(controlName, KitAxis.TECHNOLOGY),
                        "The matched control technology is accepted"));
    }

    @Test
    @DisplayName("a technology of two ecosystems is refused and distinct technologies are accepted")
    void technologyOfTwoEcosystemsIsRefused() {
        var names = distinctNames("tech", 3);
        var rules = Map.of(names.getFirst(), rule(generatedName("rule")));
        var declarations = List.of(declaration("java", names.getFirst(), "java", Set.of()),
                declaration("docs", names.getFirst(), "docs", Set.of()));
        var refusal = assertThrows(KitVocabularyRefusal.class,
                () -> KitVocabulary.compiled(declarations, rules, Map.of(), List.of(), Map.of()),
                "One technology in two ecosystems is refused");
        var control = KitVocabulary.compiled(
                List.of(declaration("java", names.get(1), "java", Set.of()),
                        declaration("docs", names.get(2), "docs", Set.of())),
                Map.of(names.get(1), rule(generatedName("rule")), names.get(2), rule(generatedName("rule"))),
                Map.of(), List.of(), Map.of());

        assertAll("the technology of two ecosystems",
                () -> assertEquals(KitVocabularyRefusal.Reason.TECHNOLOGY_ECOSYSTEM_CONFLICT, refusal.reason(),
                        "The refusal is classified as a technology of two ecosystems"),
                () -> assertTrue(control.technologies().containsAll(Set.of(names.get(1), names.get(2))),
                        "The matched control technologies are accepted"));
    }

    @Test
    @DisplayName("a parent outside the ecosystem is refused and a same-ecosystem parent is accepted")
    void parentOutsideEcosystemIsRefused() {
        var seed = KitVocabulary.seed();
        var refusedName = generatedName("op");
        var controlName = generatedName("op");
        var operators = List.of(technology(refusedName, "java", "svelte", Set.of(), rule(generatedName("rule"))));
        var refusal = assertThrows(KitVocabularyRefusal.class,
                () -> seed.withOperatorTechnologies(operators, Map.of()),
                "A parent of another ecosystem is refused");
        var control = seed.withOperatorTechnologies(
                List.of(technology(controlName, "java", "java", Set.of(), rule(generatedName("rule")))), Map.of());

        assertAll("the parent outside the ecosystem",
                () -> assertEquals(KitVocabularyRefusal.Reason.PARENT_OUTSIDE_ECOSYSTEM, refusal.reason(),
                        "The refusal is classified as a parent outside the ecosystem"),
                () -> assertTrue(control.technology(controlName).isPresent(),
                        "The matched control technology is accepted"));
    }

    @Test
    @DisplayName("a technology without a detection rule is refused and the matched control is accepted")
    void technologyWithoutDetectionRuleIsRefused() {
        var seed = KitVocabulary.seed();
        var refusedName = generatedName("op");
        var controlName = generatedName("op");
        var operators = List.of(technology(refusedName, "java", "java", Set.of(), null));
        var refusal = assertThrows(KitVocabularyRefusal.class,
                () -> seed.withOperatorTechnologies(operators, Map.of()),
                "A technology without a detection rule is refused");
        var control = seed.withOperatorTechnologies(
                List.of(technology(controlName, "java", "java", Set.of(), rule(generatedName("rule")))), Map.of());

        assertAll("the technology without a rule",
                () -> assertEquals(KitVocabularyRefusal.Reason.TECHNOLOGY_WITHOUT_DETECTION_RULE, refusal.reason(),
                        "The refusal is classified as a missing detection rule"),
                () -> assertTrue(control.technology(controlName).orElseThrow().detectionRuleValue().isPresent(),
                        "The matched control technology carries its rule"));
    }

    @Test
    @DisplayName("a duplicate conflicting technology definition is refused and an identical one is accepted")
    void duplicateTechnologyDefinitionIsRefused() {
        var name = generatedName("dup");
        var rules = Map.of(name, rule(generatedName("rule")));
        var conflictingDeclarations = List.of(declaration("java", name, "java", Set.of()),
                declaration("java", name, "docs", Set.of()));
        var declarationRefusal = assertThrows(KitVocabularyRefusal.class,
                () -> KitVocabulary.compiled(conflictingDeclarations, rules, Map.of(), List.of(), Map.of()),
                "Two different definitions of a technology are refused");
        var identicalDeclarations = List.of(declaration("java", name, "java", Set.of()),
                declaration("java", name, "java", Set.of()));
        var identicalControl = KitVocabulary.compiled(identicalDeclarations, rules, Map.of(), List.of(), Map.of());
        var seed = KitVocabulary.seed();
        var operator = technology(name, "java", "java", Set.of(), rule(generatedName("rule")));
        var conflictingOperators = List.of(operator,
                technology(name, "java", "docs", Set.of(), operator.detectionRule()));
        var operatorRefusal = assertThrows(KitVocabularyRefusal.class,
                () -> seed.withOperatorTechnologies(conflictingOperators, Map.of()),
                "Two different operator definitions are refused");
        var identicalOperators = seed.withOperatorTechnologies(List.of(operator, operator), Map.of());

        assertAll("the duplicate technology definition",
                () -> assertEquals(KitVocabularyRefusal.Reason.DUPLICATE_TECHNOLOGY_DEFINITION,
                        declarationRefusal.reason(), "The declaration refusal names the duplicate definition"),
                () -> assertTrue(identicalControl.technology(name).isPresent(),
                        "The identical duplicate declarations are accepted"),
                () -> assertEquals(KitVocabularyRefusal.Reason.DUPLICATE_TECHNOLOGY_DEFINITION,
                        operatorRefusal.reason(), "The operator refusal names the duplicate definition"),
                () -> assertTrue(identicalOperators.technology(name).isPresent(),
                        "The identical duplicate operators are accepted"));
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
        var controlName = generatedName("op");
        var operators = List.of(
                technology("asciidoc", "docs", "docs", Set.of(), rule(generatedName("rule"))));
        var refusal = assertThrows(KitVocabularyRefusal.class,
                () -> seed.withOperatorTechnologies(operators, Map.of()),
                "An operator technology shadowing a compiled name is refused");
        var control = seed.withOperatorTechnologies(
                List.of(technology(controlName, "java", "java", Set.of(), rule(generatedName("rule")))), Map.of());

        assertAll("the shadowing operator technology",
                () -> assertEquals(KitVocabularyRefusal.Reason.OPERATOR_TECHNOLOGY_SHADOWS_COMPILED, refusal.reason(),
                        "The refusal is classified as shadowing a compiled technology"),
                () -> assertTrue(control.technology(controlName).isPresent(),
                        "The matched control operator technology is accepted"));
    }

    @Test
    @DisplayName("a compiled vocabulary is built from declarations, rules, globs, operators and aliases")
    void compiledVocabularyCombinesAllSources() {
        var names = distinctNames("x", 3);
        var technologyName = names.getFirst();
        var aliasName = names.get(1);
        var operatorName = names.get(2);
        var rules = Map.of(technologyName, rule(generatedName("rule")));
        var globs = Map.of(technologyName, List.of("*.demo"));
        var vocabulary = KitVocabulary.compiled(
                List.of(declaration("java", technologyName, "java", Set.of("ui"))), rules, globs,
                List.of(technology(operatorName, "java", "java", Set.of(), rule(generatedName("rule")))),
                Map.of(aliasName, technologyName));
        var compiled = vocabulary.technology(technologyName).orElseThrow();

        assertAll("the compiled vocabulary sources",
                () -> assertEquals(Set.of("ui"), compiled.concerns(),
                        "The declaration concerns are carried into the technology"),
                () -> assertEquals(List.of("*.demo"), compiled.fileGlobs(),
                        "The declaration globs are carried into the technology"),
                () -> assertTrue(compiled.detectionRuleValue().isPresent(),
                        "The declaration rule is carried into the technology"),
                () -> assertEquals(KitAxis.TECHNOLOGY, vocabulary.axisOf(aliasName).orElseThrow(),
                        "The alias resolves to the declared technology"),
                () -> assertTrue(vocabulary.technology(operatorName).isPresent(),
                        "The operator technology is merged into the vocabulary"));
    }
}
