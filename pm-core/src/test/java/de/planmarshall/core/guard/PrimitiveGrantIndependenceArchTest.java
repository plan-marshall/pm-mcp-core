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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.store.GrantAct;
import de.planmarshall.core.store.GrantLog;
import de.planmarshall.core.store.PendingEntryCreation;
import de.planmarshall.core.store.ProjectStore;

/**
 * Guards that the access grant is the operator channel's alone (PM-SEC-2, PM-SEC-6; Store Schemas § Access Grant
 * Record, "no link or primitive writes it"). Two rules over {@code pm-core}: the main classes that depend on the grant
 * store ({@link GrantLog}) or on the operator's act ({@link GrantAct}) are a closed list, so nothing else of the module
 * reaches a grant write, directly or as a helper of a primitive; and no class assignable to {@link Primitive} on the
 * class path depends on either. The main classes of {@code pm-core} hold no implementation of {@code Primitive}, so
 * the second rule is asked of the test doubles as well, which keeps it from being empty; the implementations of
 * {@code pm-workflow} and of the git provider are guarded by a test of their own module, which has no ArchUnit. The
 * fixture control proves that a class reaching the store is reported. The registered set of primitives and links is
 * the assembly's.
 */
@DisplayName("No primitive depends on the access grant store or act")
class PrimitiveGrantIndependenceArchTest {

    private static final Set<String> GRANT_WRITERS = Set.of(GrantLog.class.getName(), GrantAct.class.getName());

    private static final DescribedPredicate<JavaClass> A_GRANT_WRITER =
            DescribedPredicate.describe("the grant store or the grant act",
                    javaClass -> GRANT_WRITERS.contains(javaClass.getName())
                            || GRANT_WRITERS.stream().anyMatch(writer -> javaClass.getName().startsWith(writer + "$")));

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        classes = new ClassFileImporter().importPackages("de.planmarshall.core");
    }

    private static ArchRule primitivesAreIndependent() {
        return classes().that().areAssignableTo(Primitive.class).should().onlyDependOnClassesThat(
                DescribedPredicate.not(A_GRANT_WRITER));
    }

    @Test
    @DisplayName("no implementation of Primitive on the class path reaches the grant store or the act")
    void noPrimitiveReachesTheGrant() {
        var implementations = classes.stream().filter(javaClass -> javaClass.isAssignableTo(Primitive.class)
                && !javaClass.isInterface()).count();

        var result = primitivesAreIndependent().evaluate(classes);

        assertAll(
                () -> assertTrue(implementations > 0, "the rule should be asked of implementations"),
                () -> assertFalse(result.hasViolation(), "no primitive should reach the grant: "
                        + result.getFailureReport().getDetails()));
    }

    @Test
    @DisplayName("the main classes that depend on the grant store or the act are the closed list of its owners")
    void theDependentsAreAClosedList() {
        var main = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("de.planmarshall.core");

        var dependents = main.stream()
                .filter(javaClass -> !A_GRANT_WRITER.test(javaClass))
                .filter(javaClass -> javaClass.getDirectDependenciesFromSelf().stream()
                        .anyMatch(dependency -> A_GRANT_WRITER.test(dependency.getTargetClass())))
                .map(JavaClass::getName).collect(Collectors.toCollection(TreeSet::new));

        assertEquals(Set.of(PendingEntryCreation.class.getName(), ProjectStore.class.getName()), dependents,
                "only the move and the enrolment's cut reach the store");
    }

    @Test
    @DisplayName("the project store reads the grants for the enrolment's cut and calls no write of theirs")
    void theProjectStoreOnlyReadsTheGrants() {
        var called = classes.get(ProjectStore.class).getMethodCallsFromSelf().stream()
                .filter(call -> A_GRANT_WRITER.test(call.getTargetOwner()))
                .map(call -> call.getTarget().getName()).collect(Collectors.toCollection(TreeSet::new));

        assertEquals(Set.of("ofWorkspace", "read", "records"), called, "the project store should only read grants");
    }

    @Test
    @DisplayName("the rule fails on a class that reaches the grant store (fixture control)")
    void theRuleSeesADependency() {
        var fixture = classes().that().haveFullyQualifiedName(GrantStoreCallerFixture.class.getName())
                .should().onlyDependOnClassesThat(DescribedPredicate.not(A_GRANT_WRITER));

        var result = fixture.evaluate(classes);

        assertTrue(result.hasViolation(), "a class that reaches the grant store should violate");
    }
}
