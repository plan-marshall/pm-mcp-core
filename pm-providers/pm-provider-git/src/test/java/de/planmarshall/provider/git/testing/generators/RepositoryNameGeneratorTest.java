/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git.testing.generators;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Repository name generator")
@EnableGeneratorController
class RepositoryNameGeneratorTest {

    private static final int DRAWS = 100;

    private final RepositoryNameGenerator generator = new RepositoryNameGenerator();

    @Test
    @DisplayName("Should yield distinct lower-case names outside the hexadecimal digits")
    void shouldYieldDistinctLowerCaseNames() {
        var names = IntStream.range(0, DRAWS).mapToObj(index -> generator.next()).toList();

        assertAll("the generated names",
                () -> assertTrue(names.stream().allMatch(name -> name.matches("[g-z]{4,12}")),
                        "Every name is four to twelve lower-case letters"),
                // The uniqueness is the contract of the generator: a test draws several names from one instance
                () -> assertEquals(DRAWS, names.stream().distinct().count(),
                        "Every draw of one generator is a new name"));
    }

    @Test
    @DisplayName("Should be registered by the module factory")
    void shouldBeRegisteredByTheModuleFactory() {
        assertTrue(GitGenerators.repositoryNames().next().matches("[g-z]{4,12}"),
                "The factory yields a repository name");
    }

    @Test
    @DisplayName("Should report the generated type")
    void shouldReportTheGeneratedType() {
        assertEquals(String.class, generator.getType(), "The generator names the string type");
    }
}
