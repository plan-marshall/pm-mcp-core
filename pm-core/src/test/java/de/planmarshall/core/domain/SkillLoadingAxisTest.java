/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;

/**
 * Axis A as the declarative implementation evaluates it (Domain Extensions § Declarative Domain Descriptor Schema,
 * {@code when} predicates, the profile and applicability semantics the Core Domain Developer Guide states): all
 * predicates of one rule hold, a module matches when any rule matches, an empty {@code when} matches every module, a
 * match activates exactly the listed profiles and promotes the named optionals, {@code core} is prepended into every
 * profile and never activated, a verification task resolves the universal core skill alone, and an additive domain
 * applies only where its parent applies with its skills following the parent's.
 * <p>
 * The descriptor fixtures are golden files written for the test; the module ids, paths and dependency coordinates are
 * the fixture's own, and the profile names, skill URIs and build-system values are the wire format.
 */
@DisplayName("Axis A applicability")
class SkillLoadingAxisTest {

    private static final String JAVA = "java";
    private static final String JAVA_CUI = "java-cui";
    private static final String FULL = "full";

    private static DeclarativeDomainAxisA axis(String domain) {
        var fileName = domain + ".json";
        return new DeclarativeDomainAxisA(DomainDescriptorValidator
                .validate(SchemaResource.text("domains/" + fileName).getBytes(UTF_8), fileName,
                        DomainDescriptorValidatorTest.REGISTRIES));
    }

    private static DeclarativeDomainAxisA synthetic(Consumer<DomainDescriptor.DomainDescriptorBuilder> customizer) {
        var builder = DomainDescriptor.builder()
                .formatVersion(1)
                .domainId("synthetic")
                .displayName("Synthetic")
                .providesFileGlobs(List.of())
                .skillsByProfile(Map.of(
                        DomainDescriptor.CORE_PROFILE, new ProfileSkills(List.of("skill://pm/domain/synthetic/core"),
                                List.of()),
                        "implementation", new ProfileSkills(List.of("skill://pm/domain/synthetic/impl"), List.of())))
                .minimalProfiles(Set.of(ActivatableProfile.MODULE_TESTING, ActivatableProfile.INTEGRATION_TESTING,
                        ActivatableProfile.QUALITY, ActivatableProfile.SECURITY, ActivatableProfile.DOCUMENTATION))
                .applicabilityRules(List.of())
                .techniquePreconditions(List.of())
                .edgeResolvers(Set.of())
                .claimPaths(List.of())
                .domainVerbs(Set.of());
        customizer.accept(builder);
        return new DeclarativeDomainAxisA(builder.build());
    }

    private static ApplicabilityRule rule(String id, WhenPredicate when, Set<ActivatableProfile> profiles) {
        return new ApplicabilityRule(id, when, profiles, Set.of());
    }

    private static DiscoveredModuleFacts facts(String path, @Nullable String packaging, Set<String> buildSystems,
            List<String> dependencies, Set<String> files) {
        return DiscoveredModuleFacts.builder()
                .moduleId("module")
                .path(path)
                .packaging(packaging)
                .declaredDependencies(dependencies)
                .buildSystems(buildSystems)
                .testDirectoryPresent(true)
                .files(files)
                .coordinates(Map.of())
                .componentRefs(List.of())
                .descriptorHash("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855")
                .build();
    }

    private static DiscoveredModuleFacts mavenModule() {
        return facts("pm-core", null, Set.of("maven"), List.of("de.cuioss:cui-java-tools:1.0"), Set.of("pom.xml"));
    }

    @Nested
    @DisplayName("the when predicates")
    class Predicates {

        @Test
        @DisplayName("build_system holds for a member of the module's build systems")
        void buildSystemHoldsForAMember() {
            var match = axis(JAVA).evaluateApplicability(mavenModule());

            assertAll(
                    () -> assertTrue(match.applicable(), "The maven rule matches the module"),
                    () -> assertEquals(List.of("maven-module"), match.matchedRuleIds(),
                            "The maven rule is the one that matched"),
                    () -> assertEquals(Set.of(ActivatableProfile.IMPLEMENTATION, ActivatableProfile.MODULE_TESTING,
                                    ActivatableProfile.DOCUMENTATION), match.activatedProfiles(),
                            "The rule activates exactly its three profiles"));
        }

        @Test
        @DisplayName("build_system none holds only for a module without a build system")
        void buildSystemNoneHoldsWithoutABuildSystem() {
            var none = synthetic(builder -> builder.applicabilityRules(List.of(rule("none-rule",
                    WhenPredicate.builder().buildSystem("none").build(), Set.of(ActivatableProfile.QUALITY)))));

            assertAll(
                    () -> assertTrue(none.evaluateApplicability(facts("free", null, Set.of(), List.of(), Set.of()))
                            .applicable(), "An unattributed module matches none"),
                    () -> assertFalse(none.evaluateApplicability(mavenModule()).applicable(),
                            "A maven module does not match none"));
        }

        @Test
        @DisplayName("packaging_equals compares the discovered packaging exactly")
        void packagingEqualsComparesExactly() {
            var axis = synthetic(builder -> builder.applicabilityRules(List.of(rule("jar-rule",
                    WhenPredicate.builder().packagingEquals("jar").build(), Set.of(ActivatableProfile.IMPLEMENTATION)))));

            assertAll(
                    () -> assertTrue(axis.evaluateApplicability(
                                    facts("m", "jar", Set.of("maven"), List.of(), Set.of())).applicable(),
                            "The jar packaging matches"),
                    () -> assertFalse(axis.evaluateApplicability(
                                    facts("m", "pom", Set.of("maven"), List.of(), Set.of())).applicable(),
                            "Another packaging does not match"),
                    () -> assertFalse(axis.evaluateApplicability(
                                    facts("m", null, Set.of("maven"), List.of(), Set.of())).applicable(),
                            "An absent packaging does not match equals"));
        }

        @Test
        @DisplayName("packaging_not_equals holds for a module without packaging")
        void packagingNotEqualsHoldsWithoutPackaging() {
            var axis = synthetic(builder -> builder.applicabilityRules(List.of(rule("not-jar",
                    WhenPredicate.builder().packagingNotEquals("jar").build(),
                    Set.of(ActivatableProfile.IMPLEMENTATION)))));

            assertAll(
                    () -> assertTrue(axis.evaluateApplicability(
                                    facts("m", null, Set.of("maven"), List.of(), Set.of())).applicable(),
                            "An absent packaging satisfies the negative form"),
                    () -> assertFalse(axis.evaluateApplicability(
                                    facts("m", "jar", Set.of("maven"), List.of(), Set.of())).applicable(),
                            "The named packaging does not satisfy the negative form"));
        }

        @Test
        @DisplayName("dependency_contains is a substring test over the coordinates")
        void dependencyContainsIsASubstringTest() {
            var axis = synthetic(builder -> builder.applicabilityRules(List.of(rule("cui",
                    WhenPredicate.builder().dependencyContains("cuioss").build(),
                    Set.of(ActivatableProfile.IMPLEMENTATION)))));

            assertAll(
                    () -> assertTrue(axis.evaluateApplicability(facts("m", null, Set.of("maven"),
                                    List.of("de.cuioss:cui-java-tools:1.0"), Set.of())).applicable(),
                            "A coordinate contains the fragment"),
                    () -> assertFalse(axis.evaluateApplicability(facts("m", null, Set.of("maven"),
                                    List.of("org.junit:junit:1.0"), Set.of())).applicable(),
                            "No coordinate contains the fragment"));
        }

        @Test
        @DisplayName("file_exists tests a module-relative path")
        void fileExistsTestsAModuleRelativePath() {
            var axis = synthetic(builder -> builder.applicabilityRules(List.of(rule("pom",
                    WhenPredicate.builder().fileExists("pom.xml").build(), Set.of(ActivatableProfile.IMPLEMENTATION)))));

            assertAll(
                    () -> assertTrue(axis.evaluateApplicability(
                                    facts("m", null, Set.of("maven"), List.of(), Set.of("pom.xml"))).applicable(),
                            "The module carries the path"),
                    () -> assertFalse(axis.evaluateApplicability(
                                    facts("m", null, Set.of("maven"), List.of(), Set.of("build.gradle"))).applicable(),
                            "The module carries no such path"));
        }

        @Test
        @DisplayName("the asked files are the file_exists names of the rules, and looked-up files meet the rule")
        void askedFilesAreLookedUpByTheCaller() {
            // Dockerfile and compose.yaml are the contract of the rules; the stored facts name neither
            var axis = synthetic(builder -> builder.applicabilityRules(List.of(
                    rule("image", WhenPredicate.builder().fileExists("Dockerfile").buildSystem("maven").build(),
                            Set.of(ActivatableProfile.IMPLEMENTATION)),
                    rule("compose", WhenPredicate.builder().fileExists("compose.yaml").build(),
                            Set.of(ActivatableProfile.QUALITY)),
                    rule("jar", WhenPredicate.builder().packagingEquals("jar").build(),
                            Set.of(ActivatableProfile.SECURITY)))));
            var stored = mavenModule();
            var catalog = DomainCatalog.of(List.of(axis.descriptor(),
                    synthetic(builder -> builder.domainId("child").additiveTo("synthetic").applicabilityRules(
                            List.of(rule("chart", WhenPredicate.builder().fileExists("Chart.yaml").build(),
                                    Set.of(ActivatableProfile.QUALITY))))).descriptor()));

            assertAll(
                    () -> assertEquals(Set.of("Dockerfile", "compose.yaml"), axis.askedFiles(),
                            "Only the rules on a file name an asked file"),
                    () -> assertEquals(List.of("Chart.yaml", "Dockerfile", "compose.yaml"),
                            List.copyOf(catalog.askedFiles()), "The catalogue joins the names of all links"),
                    () -> assertEquals(Set.of(), DomainCatalog.of(List.of(axis(JAVA).descriptor())).askedFiles(),
                            "A catalogue without a file rule asks none"),
                    () -> assertFalse(axis.evaluateApplicability(stored).applicable(),
                            "The stored facts alone do not hold the file"),
                    () -> assertEquals(List.of("image"), axis.evaluateApplicability(
                                    stored.withFiles(Set.of("Dockerfile"))).matchedRuleIds(),
                            "The facts with the found file meet the rule"),
                    () -> assertEquals(Set.of("pom.xml"), stored.files(), "The stored facts keep their files"));
        }

        @Test
        @DisplayName("path_matches uses the detection glob dialect")
        void pathMatchesUsesTheDetectionGlob() {
            var axis = synthetic(builder -> builder.applicabilityRules(List.of(rule("pm",
                    WhenPredicate.builder().pathMatches("pm-*").build(), Set.of(ActivatableProfile.IMPLEMENTATION)))));

            assertAll(
                    () -> assertTrue(axis.evaluateApplicability(
                                    facts("pm-core", null, Set.of("maven"), List.of(), Set.of())).applicable(),
                            "The bare basename matches the module path"),
                    () -> assertTrue(axis.evaluateApplicability(
                                    facts("pm-providers/pm-github", null, Set.of("maven"), List.of(), Set.of())).applicable(),
                            "A bare basename matches at any depth"),
                    () -> assertFalse(axis.evaluateApplicability(
                                    facts("tools", null, Set.of("maven"), List.of(), Set.of())).applicable(),
                            "Another path does not match"));
        }

        @Test
        @DisplayName("an empty when matches every module")
        void emptyWhenMatchesEveryModule() {
            var match = axis(FULL).evaluateApplicability(facts("anything", null, Set.of(), List.of(), Set.of()));

            assertAll(
                    () -> assertTrue(match.applicable(), "The empty rule matches the module"),
                    () -> assertEquals(Set.of(ActivatableProfile.IMPLEMENTATION, ActivatableProfile.MODULE_TESTING,
                                    ActivatableProfile.QUALITY), match.activatedProfiles(),
                            "The empty rule activates its profiles"));
        }
    }

    @Nested
    @DisplayName("the rule composition")
    class Composition {

        @Test
        @DisplayName("all predicates of one rule must hold")
        void allPredicatesOfOneRuleMustHold() {
            var axis = synthetic(builder -> builder.applicabilityRules(List.of(rule("maven-cui",
                    WhenPredicate.builder().buildSystem("maven").dependencyContains("cuioss").build(),
                    Set.of(ActivatableProfile.IMPLEMENTATION)))));

            assertAll(
                    () -> assertTrue(axis.evaluateApplicability(facts("m", null, Set.of("maven"),
                                    List.of("de.cuioss:cui-java-tools:1.0"), Set.of())).applicable(),
                            "Both predicates hold"),
                    () -> assertFalse(axis.evaluateApplicability(facts("m", null, Set.of("maven"),
                                    List.of("org.junit:junit:1.0"), Set.of())).applicable(),
                            "The dependency predicate fails"),
                    () -> assertFalse(axis.evaluateApplicability(facts("m", null, Set.of("npm"),
                                    List.of("de.cuioss:cui-java-tools:1.0"), Set.of())).applicable(),
                            "The build-system predicate fails"));
        }

        @Test
        @DisplayName("any matching rule activates its own profiles")
        void anyRuleActivatesItsOwnProfiles() {
            var match = axis(JAVA).evaluateApplicability(
                    facts("m", null, Set.of("gradle"), List.of(), Set.of("build.gradle")));

            assertAll(
                    () -> assertTrue(match.applicable(), "The gradle rule matches"),
                    () -> assertEquals(List.of("gradle-module"), match.matchedRuleIds(),
                            "The gradle rule is the one that matched"),
                    () -> assertEquals(Set.of(ActivatableProfile.IMPLEMENTATION), match.activatedProfiles(),
                            "The gradle rule activates only the implementation profile"));
        }
    }

    @Nested
    @DisplayName("the profile resolution")
    class Profiles {

        @Test
        @DisplayName("core is prepended and a duplicate keeps the first occurrence")
        void coreIsPrependedFirstKept() {
            var axis = synthetic(builder -> {
                builder.skillsByProfile(Map.of(
                        DomainDescriptor.CORE_PROFILE,
                        new ProfileSkills(List.of("skill://pm/domain/synthetic/core"), List.of()),
                        "implementation",
                        new ProfileSkills(List.of("skill://pm/domain/synthetic/core",
                                "skill://pm/domain/synthetic/impl"), List.of())));
                builder.applicabilityRules(List.of(rule("all",
                        WhenPredicate.builder().build(), Set.of(ActivatableProfile.IMPLEMENTATION))));
            });
            var match = axis.evaluateApplicability(mavenModule());
            var resolved = axis.resolveProfile(ActivatableProfile.IMPLEMENTATION, match);

            assertEquals(List.of("skill://pm/domain/synthetic/core", "skill://pm/domain/synthetic/impl"),
                    resolved.defaults(), "The core skill precedes, the duplicate is removed");
        }

        @Test
        @DisplayName("a promoted optional appears in the defaults")
        void promotedOptionalAppearsInTheDefaults() {
            var axis = axis(FULL);
            var match = axis.evaluateApplicability(mavenModule());
            var resolved = axis.resolveProfile(ActivatableProfile.QUALITY, match);

            assertAll(
                    () -> assertTrue(resolved.defaults().contains("skill://pm/domain/full/lint"),
                            "The promoted skill is a default"),
                    () -> assertFalse(resolved.optionals().contains("skill://pm/domain/full/lint"),
                            "The promoted skill is no longer an optional"),
                    () -> assertEquals(List.of("skill://pm/domain/full/core", "skill://pm/domain/full/lint"),
                            resolved.defaults(), "Core precedes the promoted skill"));
        }

        @Test
        @DisplayName("a minimal profile renders its core, never empty")
        void minimalProfileRendersItsCore() {
            var axis = axis(FULL);
            var match = axis.evaluateApplicability(mavenModule());
            var security = axis.resolveProfile(ActivatableProfile.SECURITY, match);
            var documentation = axis.resolveProfile(ActivatableProfile.DOCUMENTATION, match);
            var quality = axis.resolveProfile(ActivatableProfile.QUALITY, match);

            assertAll(
                    () -> assertEquals(List.of("skill://pm/domain/full/core"), security.defaults(),
                            "A minimal profile renders its core"),
                    () -> assertEquals(List.of("skill://pm/domain/full/core"), documentation.defaults(),
                            "A minimal documentation profile renders its core"),
                    () -> assertTrue(quality.defaults().contains("skill://pm/domain/full/lint"),
                            "A listed profile receives its own skills"));
        }

        @Test
        @DisplayName("a profile neither listed nor minimal still receives core")
        void profileNeitherListedNorMinimalReceivesCore() {
            var axis = synthetic(builder -> {
                builder.minimalProfiles(Set.of(ActivatableProfile.MODULE_TESTING, ActivatableProfile.INTEGRATION_TESTING,
                        ActivatableProfile.QUALITY, ActivatableProfile.DOCUMENTATION));
                builder.applicabilityRules(List.of(rule("all", WhenPredicate.builder().build(),
                        Set.of(ActivatableProfile.IMPLEMENTATION))));
            });
            var security = axis.resolveProfile(ActivatableProfile.SECURITY,
                    axis.evaluateApplicability(mavenModule()));

            assertEquals(List.of("skill://pm/domain/synthetic/core"), security.defaults(),
                    "An unlisted, non-minimal profile receives core");
        }

        @Test
        @DisplayName("a documentation-only deliverable resolves its documentation skills")
        void documentationOnlyDeliverableResolvesItsSkills() {
            var axis = axis("documentation");
            var match = axis.evaluateApplicability(
                    facts("docs", null, Set.of("documentation"), List.of(), Set.of("index.adoc")));
            var documentation = axis.resolveProfile(ActivatableProfile.DOCUMENTATION, match);
            var implementation = axis.resolveProfile(ActivatableProfile.IMPLEMENTATION, match);

            assertAll(
                    () -> assertTrue(match.activates(ActivatableProfile.DOCUMENTATION),
                            "The documentation profile activates"),
                    () -> assertEquals(List.of("skill://pm/domain/documentation/doc-core",
                                    "skill://pm/domain/documentation/asciidoc"), documentation.defaults(),
                            "The documentation skills follow the domain's core"),
                    () -> assertEquals(List.of("skill://pm/domain/documentation/narrative-styles"),
                            documentation.optionals(), "The documentation optionals are carried"),
                    () -> assertEquals(List.of("skill://pm/domain/documentation/doc-core"), implementation.defaults(),
                            "A minimal profile renders its core, never empty"));
        }

        @Test
        @DisplayName("an inapplicable match resolves no skill")
        void inapplicableMatchResolvesNoSkill() {
            var resolved = axis(FULL).resolveProfile(ActivatableProfile.QUALITY, ApplicabilityMatch.none());

            assertTrue(resolved.isEmpty(), "An inapplicable match resolves no skill");
        }

        @Test
        @DisplayName("a verification task resolves only the universal core skill")
        void verificationResolvesOnlyTheUniversalCoreSkill() {
            var axis = axis(JAVA);
            var verification = axis.verificationSkills();

            assertAll(
                    () -> assertEquals(List.of(SkillLoadingAxis.VERIFICATION_SKILL_URI), verification.defaults(),
                            "The verification skill is the universal one"),
                    () -> assertTrue(verification.optionals().isEmpty(), "A verification task has no optionals"),
                    () -> assertFalse(verification.defaults().contains("skill://pm/domain/java/java-core"),
                            "The domain's core skill is not resolved"));
        }
    }

    @Nested
    @DisplayName("the additive chain")
    class Additive {

        private DomainCatalog catalog() {
            return DomainCatalog.of(List.of(axis(JAVA).descriptor(), axis(JAVA_CUI).descriptor()));
        }

        private DiscoveredModuleFacts cuiModule() {
            return facts("pm-core", "jar", Set.of("maven"), List.of("de.cuioss:cui-java-tools:1.0"), Set.of("pom.xml"));
        }

        @Test
        @DisplayName("the child applies only where the parent applies")
        void childAppliesOnlyWhereTheParentApplies() {
            var catalog = catalog();

            assertAll(
                    () -> assertTrue(catalog.applies(JAVA_CUI, cuiModule()).applicable(),
                            "The child applies beside its matching parent"),
                    () -> assertFalse(catalog.applies(JAVA_CUI,
                            facts("free", null, Set.of(), List.of("de.cuioss:cui-java-tools:1.0"), Set.of()))
                            .applicable(), "The child does not apply where the parent does not"),
                    () -> assertFalse(catalog.applies(JAVA_CUI,
                            facts("m", null, Set.of("maven"), List.of("org.junit:junit:1.0"), Set.of()))
                            .applicable(), "The child does not apply without its own rule"));
        }

        @Test
        @DisplayName("the child's skills follow the parent's")
        void childSkillsFollowTheParents() {
            var catalog = catalog();
            var resolved = catalog.resolveProfile(JAVA_CUI, ActivatableProfile.IMPLEMENTATION, cuiModule());

            assertAll(
                    () -> assertEquals(List.of("skill://pm/domain/java/java-core",
                                    "skill://pm/domain/java/java-lombok",
                                    "skill://pm/domain/java-cui/cui-logging",
                                    "skill://pm/domain/java-cui/cui-java",
                                    "skill://pm/domain/java-cui/cui-http-testing"), resolved.defaults(),
                            "The parent's skills precede the child's"),
                    () -> assertEquals(List.of("skill://pm/domain/java/java-cdi"), resolved.optionals(),
                            "The child's promotion moves only the promoted skill"));
        }

        @Test
        @DisplayName("a domain that does not apply resolves no skill")
        void inapplicableDomainResolvesNoSkill() {
            var catalog = catalog();
            var resolved = catalog.resolveProfile(JAVA_CUI, ActivatableProfile.IMPLEMENTATION,
                    facts("m", null, Set.of("maven"), List.of("org.junit:junit:1.0"), Set.of()));

            assertTrue(resolved.isEmpty(), "An inapplicable domain resolves nothing");
        }

        @Test
        @DisplayName("the catalog refuses an unknown parent")
        void catalogRefusesAnUnknownParent() {
            var orphan = synthetic(builder -> builder.domainId("orphan").additiveTo("absent")).descriptor();
            var descriptors = List.of(orphan);

            assertThrows(IllegalArgumentException.class, () -> DomainCatalog.of(descriptors),
                    "A held parent is required by the catalog");
        }

        @Test
        @DisplayName("the catalog refuses a cyclic chain")
        void catalogRefusesACyclicChain() {
            var first = synthetic(builder -> builder.domainId("first").additiveTo("second")).descriptor();
            var second = synthetic(builder -> builder.domainId("second").additiveTo("first")).descriptor();
            var descriptors = List.of(first, second);

            assertThrows(IllegalArgumentException.class, () -> DomainCatalog.of(descriptors),
                    "A cyclic additive chain is refused by the catalog");
        }

        @Test
        @DisplayName("the catalog refuses a chain that reaches no held domain")
        void catalogRefusesAnAbsentGrandparent() {
            var first = synthetic(builder -> builder.domainId("first").additiveTo("second")).descriptor();
            var second = synthetic(builder -> builder.domainId("second").additiveTo("zz")).descriptor();
            var descriptors = List.of(first, second);

            var refusal = assertThrows(IllegalArgumentException.class, () -> DomainCatalog.of(descriptors),
                    "A chain to no held domain is refused");
            assertTrue(refusal.getMessage().contains("zz"), "The refusal names the absent domain");
        }
    }
}
