/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.discovery.BuildMap;
import de.planmarshall.core.discovery.BuildMapEntry;
import de.planmarshall.core.discovery.RoutePrecedence;
import de.planmarshall.core.domain.BuildClass;
import de.planmarshall.core.domain.BuildMapRole;
import de.planmarshall.core.domain.BuildMapRoute;

/**
 * The build-row members of the change ledger (ADR core-store/093; Phase Workflows § Sanity Check, fix-proof): a
 * failure inside a {@code @Nested} test class resolves to its outer test class's repository-relative test path.
 */
@EnableGeneratorController
@DisplayName("Build-row members")
class BuildRowMembersTest {

    @Test
    @DisplayName("a failure inside a nested test class resolves to its outer test path")
    void nestedTestFailureResolvesToOuterTestPath() {
        var path = "pm-core/src/test/java/de/planmarshall/core/build/FooTest.java";
        var diff = "@@ -1 +1 @@\n+assertTrue(true);\n";
        var parsed = ParsedBuild.builder()
                .diagnostics(List.of(Diagnostic.builder().file("FooTest.java")
                        .message("de.planmarshall.core.build.FooTest$Inner.fails:42 expected: <a> but was: <b>")
                        .category(Category.TEST_FAILURE).severity(Severity.ERROR).build()))
                .status(BuildStatus.FAILURE).successMarker(false).noTestsRan(false).skippedTests(List.of())
                .examinedPopulation(ExaminedPopulation.unknown()).build();
        var precedence = new RoutePrecedence(new BuildMap(Map.of("java", List.of(
                new BuildMapEntry(new BuildMapRoute("*/src/test/*", BuildMapRole.TEST), BuildClass.MODULE_TESTS)))));

        var derived = BuildRowMembers.derive("8888888888888888888888888888888888888888", List.of(),
                Map.of(path, diff), precedence, parsed);

        assertEquals(List.of(path
                        + ":de.planmarshall.core.build.FooTest$Inner.fails:42 expected: <a> but was: <b>"),
                derived.failedTests(), "the nested failure resolves to its outer test path");
    }
}
