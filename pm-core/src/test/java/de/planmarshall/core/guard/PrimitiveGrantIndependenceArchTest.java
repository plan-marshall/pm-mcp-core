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

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.store.GrantAct;
import de.planmarshall.core.store.GrantLog;

/**
 * Guards that the access grant is the operator channel's alone (PM-SEC-2, PM-SEC-6; Store Schemas § Access Grant
 * Record, "no link or primitive writes it"): no implementation of {@link Primitive} on the class path of
 * {@code pm-core} depends on the grant store ({@link GrantLog}) or on the operator's act ({@link GrantAct}). The
 * fixture control proves the rule fails on a class that reaches the store, and the population control proves it is
 * asked of the implementations there are. The implementations of {@code pm-workflow} and of the git provider are
 * guarded by a test of their own module, which has no ArchUnit; the registered set of primitives and links is the
 * assembly's.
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
        return classes().that().implement(Primitive.class).should().onlyDependOnClassesThat(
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
    @DisplayName("the rule fails on a class that reaches the grant store (fixture control)")
    void theRuleSeesADependency() {
        var fixture = classes().that().haveFullyQualifiedName(GrantStoreCallerFixture.class.getName())
                .should().onlyDependOnClassesThat(DescribedPredicate.not(A_GRANT_WRITER));

        var result = fixture.evaluate(classes);

        assertTrue(result.hasViolation(), "a class that reaches the grant store should violate");
    }
}
