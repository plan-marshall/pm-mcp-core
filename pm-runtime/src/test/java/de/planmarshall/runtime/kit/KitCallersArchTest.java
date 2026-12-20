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

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.EvaluationResult;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.runtime.kit.fixtures.IntakeCallerFixture;
import de.planmarshall.runtime.start.fixtures.StartCallerFixture;

/**
 * Guards the kit fetcher against becoming a self-starting call (Credentials &amp; Enrolment § The Kit's Fetches,
 * {@code PM-WATCH-TOOL-30}): the fetcher is a plain class called only by the kit's operator-act path, never by a
 * start-up, plan-run or schedule class. The rule allows only the kit package to reference it; the matched control is the
 * intake's own caller inside the kit package, which the rule allows, beside a start-up fixture it refuses.
 */
@DisplayName("The kit fetcher has no start-up, plan-run or schedule caller")
class KitCallersArchTest {

    private static final String KIT_PACKAGE = "de.planmarshall.runtime.kit";

    private static final List<String> CALLED_TYPES = List.of(ArchiveFetcher.class.getName(),
            ReleaseLookup.class.getName());

    private static final ArchCondition<JavaClass> ONLY_THE_KIT_PACKAGE_CALLS = new ArchCondition<>(
            "be referenced only by the kit's operator-act path") {
        @Override
        public void check(JavaClass javaClass, ConditionEvents events) {
            if (javaClass.getPackageName().equals(KIT_PACKAGE)
                    || javaClass.getPackageName().startsWith(KIT_PACKAGE + ".")) {
                return;
            }
            javaClass.getDirectDependenciesFromSelf().stream()
                    .filter(dependency -> CALLED_TYPES.contains(dependency.getTargetClass().getName()))
                    .forEach(dependency -> events.add(SimpleConditionEvent.violated(javaClass,
                            dependency.getDescription())));
        }
    };

    private static JavaClasses mainClasses;

    @BeforeAll
    static void importMainClasses() {
        mainClasses = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("de.planmarshall.runtime");
    }

    private static EvaluationResult evaluate(Class<?>... fixtures) {
        return classes().should(ONLY_THE_KIT_PACKAGE_CALLS)
                .evaluate(new ClassFileImporter().importClasses(fixtures));
    }

    @Test
    @DisplayName("no main class outside the kit package references the kit fetcher")
    void noMainCallerOutsideKit() {
        assertTrue(mainClasses.contain(ArchiveFetcher.class) && mainClasses.contain(ReleaseLookup.class),
                "The import contains both kit classes");

        var result = classes().should(ONLY_THE_KIT_PACKAGE_CALLS).evaluate(mainClasses);

        assertFalse(result.hasViolation(), () -> "no main caller outside the kit: " + result.getFailureReport());
    }

    @Test
    @DisplayName("the intake's own caller is allowed and a start-up caller is refused")
    void matchedControls() {
        var allowed = evaluate(IntakeCallerFixture.class);
        var refused = evaluate(StartCallerFixture.class);

        assertAll("the matched controls of the caller guard",
                () -> assertFalse(allowed.hasViolation(),
                        () -> "the intake caller in the kit is allowed: " + allowed.getFailureReport()),
                () -> assertTrue(refused.hasViolation(),
                        () -> "the start-up caller is refused: " + refused.getFailureReport()),
                () -> assertTrue(refused.getFailureReport().getDetails().stream()
                                .anyMatch(detail -> detail.contains(ArchiveFetcher.class.getName())),
                        "the refusal names the called fetcher"));
    }
}
