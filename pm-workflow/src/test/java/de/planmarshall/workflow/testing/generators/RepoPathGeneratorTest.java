/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.testing.generators;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.IntStream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;

@DisplayName("Repository path generator")
@EnableGeneratorController
class RepoPathGeneratorTest {

    private static final int DRAWS = 100;
    private static final String RELATIVE_SOURCE_PATH = "([a-z]{6,12}/){0,2}[a-z]{6,12}\\.java";

    private final RepoPathGenerator generator = new RepoPathGenerator();

    @Test
    @DisplayName("Should yield relative Java source paths of at most two directories on every draw")
    void shouldYieldRelativeSourcePaths() {
        var paths = IntStream.range(0, DRAWS).mapToObj(index -> generator.next()).toList();

        // The pattern is the contract of the generator: lower-case segments, at most two directories, the suffix.
        assertAll("the generated paths",
                () -> assertTrue(paths.stream().allMatch(path -> path.matches(RELATIVE_SOURCE_PATH)),
                        "Every path is a relative Java source path"),
                () -> assertTrue(paths.stream().anyMatch(path -> path.indexOf('/') > 0),
                        "Some path names a directory"),
                () -> assertTrue(paths.stream().distinct().count() > DRAWS / 2, "Repeated draws differ"));
    }

    @Test
    @DisplayName("Should report the generated type")
    void shouldReportTheGeneratedType() {
        assertEquals(String.class, generator.getType(), "The generator names the path type");
    }

    @Test
    @DisplayName("Should be registered by the factory of the artifact")
    void shouldBeRegisteredByTheFactory() {
        assertInstanceOf(RepoPathGenerator.class, WorkflowGenerators.repoPaths(),
                "The factory yields the generator");
    }
}
