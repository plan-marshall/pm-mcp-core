/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.guard;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMember;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.EvaluationResult;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.guard.fixtures.GitHubNamedFixture;
import de.planmarshall.core.guard.fixtures.ProviderNamedMemberFixture;

/**
 * Guards that nothing in {@code pm-core} names a provider (PM-IMPL-1).
 * <p>
 * The hazard: the foundation is provider-neutral, and a code analysis provider, a CI system or a review platform is
 * added as a provider module that implements the contracts of {@code pm-core}. A class of {@code pm-core} that depends
 * on a provider module, or a class, package or member named after a provider, ties the foundation to that provider,
 * and the store vocabulary would start to carry provider identities instead of the provider id apart from it.
 * <p>
 * The rule imports the main classes of {@code de.planmarshall.core} and fails on a dependency on
 * {@code de.planmarshall.provider..} and on a class, package or member name that contains one of
 * {@link #PROVIDER_NAMES}, ignoring case. Nothing is exempt: a review comment has the one source
 * {@link FindingSourceKind#REVIEW}, and the forge it came from is the provider id beside it. Each control fixture of
 * {@code de.planmarshall.core.guard.fixtures} that this rule is applied to proves that the rule fails where it must.
 */
// Every datum in this class is a contract: provider names, package names and fixture names.
@DisplayName("Provider neutrality of pm-core")
class ProviderNeutralityArchTest {

    /** The provider names no class, package or member of {@code pm-core} may contain, compared in lower case. */
    private static final List<String> PROVIDER_NAMES = List.of("github", "gitlab", "forgejo", "sonar", "codeql");

    private static final String PROVIDER_PACKAGE = "de.planmarshall.provider";

    private static JavaClasses mainClasses;

    @BeforeAll
    static void importMainClasses() {
        mainClasses = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("de.planmarshall.core");
    }

    private static ArchRule rule() {
        return classes().should(nameNoProvider());
    }

    private static ArchCondition<JavaClass> nameNoProvider() {
        return new ArchCondition<>("depend on no provider module and name no provider") {
            @Override
            public void check(JavaClass javaClass, ConditionEvents events) {
                javaClass.getDirectDependenciesFromSelf().stream()
                        .filter(dependency -> isProviderPackage(dependency.getTargetClass().getPackageName()))
                        .forEach(dependency -> events.add(
                                SimpleConditionEvent.violated(dependency, dependency.getDescription())));
                providerName(javaClass.getName()).ifPresent(name -> events.add(SimpleConditionEvent.violated(
                        javaClass, "Class %s names the provider '%s'".formatted(javaClass.getName(), name))));
                for (JavaMember member : javaClass.getMembers()) {
                    providerName(member.getName()).ifPresent(name -> events.add(SimpleConditionEvent.violated(
                            member, "Member %s names the provider '%s'".formatted(member.getFullName(), name))));
                }
            }
        };
    }

    private static boolean isProviderPackage(String packageName) {
        return PROVIDER_PACKAGE.equals(packageName) || packageName.startsWith(PROVIDER_PACKAGE + ".");
    }

    private static Optional<String> providerName(String name) {
        var lowerCase = name.toLowerCase(Locale.ROOT);
        return PROVIDER_NAMES.stream().filter(lowerCase::contains).findFirst();
    }

    private static EvaluationResult evaluate(Class<?>... types) {
        return rule().evaluate(new ClassFileImporter().importClasses(types));
    }

    @Nested
    @DisplayName("on the main classes of pm-core")
    class MainClasses {

        @Test
        @DisplayName("the rule holds without an exemption")
        void ruleHolds() {
            assertTrue(mainClasses.contain(FindingSourceKind.class),
                    "The import must contain the main classes of pm-core");

            rule().check(mainClasses);
        }

        @Test
        @DisplayName("no constant of the findings store's source vocabulary names a provider")
        void sourceVocabularyNamesNoProvider() {
            var named = Arrays.stream(FindingSourceKind.values())
                    .filter(kind -> providerName(kind.name()).isPresent()
                            || providerName(kind.wireName()).isPresent())
                    .toList();

            assertEquals(List.of(), named, "no source constant or wire name names a provider");
        }
    }

    @Nested
    @DisplayName("on the control fixtures")
    class Controls {

        @Test
        @DisplayName("fails on a class named after a provider")
        void providerNamedClass() {
            var result = evaluate(GitHubNamedFixture.class);

            assertTrue(result.hasViolation(), "The rule must fail on GitHubNamedFixture");
            assertTrue(result.getFailureReport().getDetails().stream()
                            .anyMatch(detail -> detail.contains("Class " + GitHubNamedFixture.class.getName())),
                    "The failure report names the provider-named class");
        }

        @Test
        @DisplayName("fails on a constant named after a provider, which nothing exempts any more")
        void providerNamedConstant() {
            var result = evaluate(ProviderNamedMemberFixture.class);

            assertTrue(result.hasViolation(), "The rule must fail on ProviderNamedMemberFixture");
            assertTrue(result.getFailureReport().getDetails().stream().anyMatch(
                            detail -> detail.contains(ProviderNamedMemberFixture.class.getName() + ".GITHUB_PR")),
                    "The failure report names the provider-named constant");
        }

        @Test
        @DisplayName("holds on FindingSourceKind alone")
        void sourceVocabularyAccepted() {
            assertFalse(evaluate(FindingSourceKind.class).hasViolation(),
                    "the source vocabulary names no provider");
        }
    }
}
