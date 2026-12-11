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
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.EvaluationResult;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.architecture.DerivationMerge;
import de.planmarshall.core.architecture.EnrichmentOffer;
import de.planmarshall.core.domain.DeclarativeDomainAxisD;
import de.planmarshall.core.domain.DomainArchitectureImportFixture;
import de.planmarshall.core.domain.DomainDescriptor;

/**
 * Guards the one direction between the domain and the architecture packages (Domain Extensions § Edge Derivation Merge,
 * rule 8; PM-EXT-2).
 * <p>
 * The hazard: what an Axis-C resolver returns and what an Axis-D attributor claims is part of the contract of
 * {@code core.domain}, and the merges over those values live in {@code core.architecture}. A class of
 * {@code core.domain} that imports the architecture package reverses that direction: the contract would then read the
 * merge that consumes it, the two packages would grow a cycle, and the domain would no longer be usable without the
 * merge.
 * <p>
 * The rule fails on a dependency of a class of {@code de.planmarshall.core.domain} on any class of
 * {@code de.planmarshall.core.architecture}. It is silent on the real tree, and the control fixtures prove that it
 * fails where it must and that it constrains the domain package alone.
 */
@DisplayName("One direction between core.domain and core.architecture")
class DomainArchitectureDirectionArchTest {

    private static final String DOMAIN_PACKAGE = "de.planmarshall.core.domain";

    private static final String ARCHITECTURE_PACKAGE = "de.planmarshall.core.architecture";

    private static final ArchCondition<JavaClass> DEPENDS_ON_NO_ARCHITECTURE_CLASS =
            new ArchCondition<>("depend on no class of " + ARCHITECTURE_PACKAGE) {
                @Override
                public void check(JavaClass javaClass, ConditionEvents events) {
                    javaClass.getDirectDependenciesFromSelf().stream()
                            .filter(dependency -> isArchitectureClass(dependency.getTargetClass()))
                            .forEach(dependency -> events.add(
                                    SimpleConditionEvent.violated(dependency, dependency.getDescription())));
                }
            };

    private static JavaClasses domainClasses;

    @BeforeAll
    static void importDomainClasses() {
        domainClasses = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(DOMAIN_PACKAGE);
    }

    private static ArchRule rule() {
        // An evaluation over a class outside the domain package selects nothing and is the deliberate empty case of
        // the second control; the main test and the fixture control prove that the selector reaches a domain class.
        return classes().that().resideInAPackage(DOMAIN_PACKAGE + "..")
                .should(DEPENDS_ON_NO_ARCHITECTURE_CLASS)
                .allowEmptyShould(true);
    }

    private static boolean isArchitectureClass(JavaClass javaClass) {
        var packageName = javaClass.getPackageName();
        return ARCHITECTURE_PACKAGE.equals(packageName) || packageName.startsWith(ARCHITECTURE_PACKAGE + ".");
    }

    private static EvaluationResult evaluate(Class<?>... types) {
        return rule().evaluate(new ClassFileImporter().importClasses(types));
    }

    @Nested
    @DisplayName("on the main classes of core.domain")
    class MainClasses {

        @Test
        @DisplayName("the direction rule holds")
        void ruleHolds() {
            assertTrue(domainClasses.contain(DomainDescriptor.class) && domainClasses.contain(DeclarativeDomainAxisD.class),
                    "The import must contain the main classes of core.domain");

            rule().check(domainClasses);
        }
    }

    @Nested
    @DisplayName("on the control fixtures")
    class Controls {

        @Test
        @DisplayName("fails on a domain class that imports core.architecture")
        void failsOnAnArchitectureImport() {
            var result = evaluate(DomainArchitectureImportFixture.class);

            assertTrue(result.hasViolation(), "The direction rule must fail on the fixture");
            assertTrue(result.getFailureReport().getDetails().stream()
                            .anyMatch(detail -> detail.contains(EnrichmentOffer.class.getName())),
                    "The failure report names the architecture class it reached");
        }

        @Test
        @DisplayName("holds on a class of core.architecture only because the rule selects the domain package")
        void constrainsTheDomainPackageAlone() {
            var architectureSide = evaluate(DerivationMerge.class);
            var widened = classes().that()
                    .resideInAnyPackage(DOMAIN_PACKAGE + "..", ARCHITECTURE_PACKAGE + "..")
                    .should(DEPENDS_ON_NO_ARCHITECTURE_CLASS)
                    .evaluate(new ClassFileImporter().importClasses(DerivationMerge.class));

            assertAll("The selector of the direction rule",
                    () -> assertFalse(architectureSide.hasViolation(),
                            "The domain-only rule is silent on an architecture class"),
                    () -> assertTrue(widened.hasViolation(),
                            "The same condition does fire on an architecture class"));
        }
    }
}
