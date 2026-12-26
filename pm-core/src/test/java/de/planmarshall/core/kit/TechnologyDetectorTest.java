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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.discovery.DiscoveryParsers;
import de.planmarshall.core.domain.ActivatableProfile;
import de.planmarshall.core.domain.ApplicabilityRule;
import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.domain.TechnologyEvidence;
import de.planmarshall.core.domain.WhenPredicate;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The {@link TechnologyDetector} over one module's facts (PM-SKILL-6): per technology the evidence of the first
 * predicate of a rule that held, none where the rule does not hold, and a refusal of a technology without a rule. The
 * build-system, ecosystem, technology and predicate names below are the specification's contract values.
 */
@EnableGeneratorController
@DisplayName("Technology detector")
class TechnologyDetectorTest {

    /** The SHA-256 of no bytes: the descriptor hash of a module without a descriptor (the wire value, not data). */
    private static final String DESCRIPTOR_HASH = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

    private static String word() {
        return CoreGenerators.lowerCaseWords(4, 10).next();
    }

    private static DiscoveredModuleFacts.DiscoveredModuleFactsBuilder module(String path) {
        return DiscoveredModuleFacts.builder()
                .moduleId("mod-" + word())
                .path(path)
                .declaredDependencies(List.of())
                .buildSystems(Set.of())
                .files(Set.of())
                .coordinates(Map.of())
                .componentRefs(List.of())
                .descriptorHash(DESCRIPTOR_HASH);
    }

    private static KitTechnology technology(String name, String ecosystem, @Nullable WhenPredicate when) {
        var rule = when == null ? null : ApplicabilityRule.builder().ruleId("kit-" + name).when(when)
                .activateProfiles(Set.of(ActivatableProfile.IMPLEMENTATION))
                .promoteOptionalSkillsToDefault(Set.of()).build();
        return new KitTechnology(name, ecosystem, ecosystem, Set.of(), rule, List.of());
    }

    static Stream<Arguments> predicateKinds() {
        var path = "services/" + word();
        var coordinate = "io." + word() + ":" + word() + ":1.0";
        var file = word() + ".cfg";
        var packaging = word();
        // A coordinate with digits, which no generated word holds, so the fragment matches the generated one alone.
        var other = "org.x1:y2:2.0";
        return Stream.of(
                Arguments.of("build system", WhenPredicate.builder().buildSystem("maven").build(),
                        module(path).buildSystems(Set.of("maven")).build(),
                        new TechnologyEvidence(TechnologyEvidence.Kind.BUILD_SYSTEM, "maven")),
                Arguments.of("packaging", WhenPredicate.builder().packagingEquals(packaging).build(),
                        module(path).packaging(packaging).build(),
                        new TechnologyEvidence(TechnologyEvidence.Kind.PACKAGING, packaging)),
                Arguments.of("dependency coordinate",
                        WhenPredicate.builder().dependencyContains(coordinate.substring(3, 9)).build(),
                        module(path).declaredDependencies(List.of(other, coordinate)).build(),
                        new TechnologyEvidence(TechnologyEvidence.Kind.DEPENDENCY_COORDINATE, coordinate)),
                Arguments.of("module path glob", WhenPredicate.builder().pathMatches("services/*").build(),
                        module(path).build(),
                        new TechnologyEvidence(TechnologyEvidence.Kind.MODULE_PATH_GLOB, path)),
                Arguments.of("file existence", WhenPredicate.builder().fileExists(file).build(),
                        module(path).files(Set.of(file)).build(),
                        new TechnologyEvidence(TechnologyEvidence.Kind.FILE_EXISTENCE, path + "/" + file)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("predicateKinds")
    @DisplayName("a rule of one predicate kind yields that kind's evidence and what it matched")
    void predicateKindYieldsItsEvidence(String kind, WhenPredicate when, DiscoveredModuleFacts facts,
            TechnologyEvidence expected) {
        var evidence = TechnologyDetector.evidence(technology(word(), "general", when), facts);

        assertEquals(Optional.of(expected), evidence, "The evidence names the predicate and its match");
    }

    @Test
    @DisplayName("the evidence is the first predicate of the rule's order, not a later one that also held")
    void firstPredicateOfTheRuleIsTheEvidence() {
        var file = word() + ".cfg";
        var when = WhenPredicate.builder().fileExists(file).buildSystem("npm").build();
        var facts = module(".").buildSystems(Set.of("npm")).files(Set.of(file)).build();

        var evidence = TechnologyDetector.evidence(technology(word(), "general", when), facts);

        assertEquals(Optional.of(new TechnologyEvidence(TechnologyEvidence.Kind.BUILD_SYSTEM, "npm")), evidence,
                "The build system precedes the file predicate");
    }

    @Test
    @DisplayName("a file of the root module is matched by its repository-relative path without the dot")
    void rootModuleFileIsRepositoryRelative() {
        var file = word() + ".cfg";
        var facts = module(".").files(Set.of(file)).build();

        var evidence = TechnologyDetector.evidence(
                technology(word(), "general", WhenPredicate.builder().fileExists(file).build()), facts);

        assertEquals(Optional.of(new TechnologyEvidence(TechnologyEvidence.Kind.FILE_EXISTENCE, file)), evidence,
                "The root module's file carries no dot prefix");
    }

    @Test
    @DisplayName("a negative packaging predicate matches the module's packaging, or none where it has no packaging")
    void negativePackagingNamesThePackaging() {
        var refused = word();
        var actual = refused + "x";
        var when = WhenPredicate.builder().packagingNotEquals(refused).build();

        assertAll("the negative packaging predicate",
                () -> assertEquals(Optional.of(new TechnologyEvidence(TechnologyEvidence.Kind.PACKAGING, actual)),
                        TechnologyDetector.evidence(technology(word(), "general", when),
                                module(".").packaging(actual).build()),
                        "The other packaging is what the rule matched"),
                () -> assertEquals(Optional.of(new TechnologyEvidence(TechnologyEvidence.Kind.PACKAGING, "none")),
                        TechnologyDetector.evidence(technology(word(), "general", when), module(".").build()),
                        "A module without packaging matches as none"));
    }

    @Test
    @DisplayName("a rule whose predicates all fail yields no evidence, and so does a rule with one failing predicate")
    void failingRuleYieldsNone() {
        var file = word() + ".cfg";
        var allFail = WhenPredicate.builder().buildSystem("maven").packagingEquals("jar")
                .dependencyContains(word()).pathMatches("services/*").fileExists(file).build();
        var oneFails = WhenPredicate.builder().buildSystem("npm").fileExists(file).build();
        var facts = module("apps/" + word()).buildSystems(Set.of("npm")).build();

        assertAll("a rule that does not hold",
                () -> assertTrue(TechnologyDetector.evidence(technology(word(), "general", allFail), facts).isEmpty(),
                        "A rule with no holding predicate yields none"),
                () -> assertTrue(TechnologyDetector.evidence(technology(word(), "general", oneFails), facts)
                        .isEmpty(), "A rule with one failing predicate yields none"));
    }

    @Test
    @DisplayName("a rule without a predicate holds for no module, so no technology is on every module")
    void emptyRuleYieldsNone() {
        var evidence = TechnologyDetector.evidence(technology(word(), "general", WhenPredicate.builder().build()),
                module(".").buildSystems(Set.of("maven")).build());

        assertTrue(evidence.isEmpty(), "A rule without a predicate yields no evidence");
    }

    @Test
    @DisplayName("a technology without a rule is refused with technology_without_detection_rule")
    void technologyWithoutRuleIsRefused() {
        var technology = technology(word(), "general", null);
        var facts = module(".").build();

        var refusal = assertThrows(KitVocabularyRefusal.class, () -> TechnologyDetector.evidence(technology, facts),
                "A technology without a rule is refused");

        assertEquals(KitVocabularyRefusal.Reason.TECHNOLOGY_WITHOUT_DETECTION_RULE, refusal.reason(),
                "The refusal names the missing detection rule");
    }

    @Test
    @DisplayName("the seed detects junit and quarkus on a maven module with their coordinates as evidence")
    void seedDetectsTechnologiesOfTheModulesEcosystem() {
        var junit = "org.junit.jupiter:junit-jupiter:5.0";
        var quarkus = "io.quarkus:quarkus-core:3.0";
        var facts = module("service").buildSystems(Set.of("maven")).declaredDependencies(List.of(quarkus, junit))
                .build();

        var detected = new TechnologyDetector(KitVocabulary.seed()).detect(facts);

        assertAll("the detected kit facts of a maven module",
                () -> assertEquals(Set.of("java"), detected.ecosystems(), "A maven module is of the ecosystem java"),
                () -> assertEquals(Map.of("junit",
                                new TechnologyEvidence(TechnologyEvidence.Kind.DEPENDENCY_COORDINATE, junit), "quarkus",
                                new TechnologyEvidence(TechnologyEvidence.Kind.DEPENDENCY_COORDINATE, quarkus)),
                        detected.technologies(), "Each technology carries the coordinate that matched"),
                () -> assertEquals(facts.moduleId(), detected.moduleId(), "The module's own facts are kept"));
    }

    @Test
    @DisplayName("a module built without kit facts carries none, and so does one given none explicitly")
    void moduleWithoutKitFactsCarriesNone() {
        var built = module("service").build();
        var cleared = new TechnologyDetector(KitVocabulary.seed())
                .detect(module("service").buildSystems(Set.of("maven")).build()).withKit(Set.of(), Map.of());

        assertAll("the kit facts before the detection",
                () -> assertEquals(Set.of(), built.ecosystems(), "A built module has no ecosystem yet"),
                () -> assertEquals(Map.of(), built.technologies(), "A built module has no technology yet"),
                () -> assertEquals(Set.of(), cleared.ecosystems(), "The kit facts can be replaced by none"));
    }

    @Test
    @DisplayName("a technology of another ecosystem is not detected: a cui dependency on npm is javascript-cui alone")
    void technologyIsBoundToItsEcosystem() {
        var facts = module("web").buildSystems(Set.of("npm")).declaredDependencies(List.of("@cuioss/cui-web"))
                .build();

        var detected = new TechnologyDetector(KitVocabulary.seed()).detect(facts);

        assertAll("the technologies of an npm module",
                () -> assertEquals(Set.of("javascript"), detected.ecosystems(),
                        "An npm module is of the ecosystem javascript"),
                () -> assertEquals(Set.of("javascript-cui"), detected.technologies().keySet(),
                        "The java technology of the same rule is not detected"));
    }

    @Test
    @DisplayName("a general technology is detected on a module of any ecosystem, and a module without a build system has none")
    void generalTechnologyIsDetectedEverywhere() {
        var detector = new TechnologyDetector(KitVocabulary.seed());
        var python = detector.detect(module("tool").buildSystems(Set.of("pyproject")).files(Set.of("Dockerfile"))
                .build());
        var bare = detector.detect(module("misc").build());

        assertAll("the general technology oci",
                () -> assertEquals(Set.of("python"), python.ecosystems(), "A pyproject module is of python"),
                () -> assertEquals(Map.of("oci",
                                new TechnologyEvidence(TechnologyEvidence.Kind.FILE_EXISTENCE, "tool/Dockerfile")),
                        python.technologies(), "The Dockerfile is the evidence of oci"),
                () -> assertTrue(bare.ecosystems().isEmpty(), "A module with no build system has no ecosystem"),
                () -> assertTrue(bare.technologies().isEmpty(), "A module with no facts has no technology"));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("buildSystemEcosystems")
    @DisplayName("each compiled build system names its ecosystem")
    void buildSystemNamesItsEcosystem(String buildSystem, String ecosystem) {
        assertEquals(Optional.of(ecosystem), TechnologyDetector.ecosystemOfBuildSystem(buildSystem),
                "The build system belongs to its ecosystem");
    }

    static Stream<Arguments> buildSystemEcosystems() {
        return Stream.of(Arguments.of("maven", "java"), Arguments.of("gradle", "java"),
                Arguments.of("npm", "javascript"), Arguments.of("pyproject", "python"),
                Arguments.of("documentation", "docs"), Arguments.of("marshall-plugin", "marshall-plugin"));
    }

    @Test
    @DisplayName("every compiled discovery family has an ecosystem, so no catalogue record is left without one")
    void everyDiscoveryFamilyHasAnEcosystem() {
        var without = DiscoveryParsers.compiled().ids().stream()
                .filter(family -> TechnologyDetector.ecosystemOfBuildSystem(family).isEmpty()).toList();

        assertEquals(List.of(), without, "No discovery family lacks an ecosystem");
    }

    @Test
    @DisplayName("a build system the vocabulary gives no ecosystem names none")
    void unknownBuildSystemNamesNoEcosystem() {
        assertTrue(TechnologyDetector.ecosystemOfBuildSystem("bs-" + word()).isEmpty(),
                "An unknown build system has no ecosystem");
    }

    @Test
    @DisplayName("the asked files are those of the rules evaluated on the module; a present one counts and is not stored")
    void askedFilesCountForTheRulesAlone() {
        var file = word() + ".cfg";
        var general = word();
        var asking = WhenPredicate.builder().fileExists(file).build();
        var elsewhere = WhenPredicate.builder().fileExists(word() + ".toml").build();
        var vocabulary = KitVocabulary.seed().withOperatorTechnologies(
                List.of(technology(general, "general", asking), technology("py" + word(), "python", elsewhere)),
                Map.of());
        var detector = new TechnologyDetector(vocabulary);
        var facts = module("service").buildSystems(Set.of("maven")).build();

        var detected = detector.detect(facts, Set.of(file));

        // the Dockerfile is the rule of the compiled technology oci
        assertAll("the files of the rules",
                () -> assertEquals(Set.of("Dockerfile", file), detector.askedFiles(facts),
                        "no file of another ecosystem's rule is asked for"),
                () -> assertEquals(Map.of(general, new TechnologyEvidence(TechnologyEvidence.Kind.FILE_EXISTENCE,
                        "service/" + file)), detected.technologies(), "the present file is the evidence"),
                () -> assertEquals(facts.files(), detected.files(), "the facts keep their own files"));
    }

    @ParameterizedTest(name = "{0} shows {1}")
    @MethodSource("mavenCoordinates")
    @DisplayName("a maven module shows java-cui by the group of the CUI libraries alone")
    void cuiIsShownByItsGroup(String dependency, Set<String> expected) {
        var facts = module("service").buildSystems(Set.of("maven")).declaredDependencies(List.of(dependency)).build();

        assertEquals(expected, new TechnologyDetector(KitVocabulary.seed()).detect(facts).technologies().keySet(),
                "the technologies the coordinate shows");
    }

    static Stream<Arguments> mavenCoordinates() {
        return Stream.of(
                Arguments.of("de.cuioss:cui-java-tools", Set.of("java-cui")),
                Arguments.of("com.example:circuit-breaker", Set.of()));
    }
}
