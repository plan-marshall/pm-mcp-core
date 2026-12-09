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
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Commit id generator")
@EnableGeneratorController
class CommitIdGeneratorTest {

    private static final int DRAWS = 100;

    private final CommitIdGenerator generator = new CommitIdGenerator();

    @Test
    @DisplayName("Should yield full lower-case commit ids on every draw")
    void shouldYieldFullLowerCaseCommitIds() {
        var commitIds = IntStream.range(0, DRAWS).mapToObj(index -> generator.next()).toList();

        assertAll("the generated commit ids",
                // The pattern is the contract: a git object name is 40 lower-case hex characters
                () -> assertTrue(commitIds.stream().allMatch(commitId -> commitId.matches("[0-9a-f]{40}")),
                        "Every commit id is a full object name"),
                () -> assertTrue(commitIds.stream().distinct().count() > 1, "Repeated draws differ"));
    }

    @Test
    @DisplayName("Should draw from the whole hex alphabet, not a narrowed one")
    void shouldDrawFromTheWholeHexAlphabet() {
        var alphabet = IntStream.range(0, DRAWS).mapToObj(index -> generator.next())
                .flatMap(commitId -> commitId.chars().mapToObj(character -> (char) character))
                .distinct()
                .sorted()
                .map(String::valueOf)
                .collect(Collectors.joining());

        assertEquals("0123456789abcdef", alphabet, "every hex digit is drawn, so no alphabet is narrowed");
    }

    @Test
    @DisplayName("Should be registered by the module factory")
    void shouldBeRegisteredByTheModuleFactory() {
        assertTrue(GitGenerators.commitIds().next().matches("[0-9a-f]{40}"),
                "The factory yields a full commit id");
    }

    @Test
    @DisplayName("Should report the generated type")
    void shouldReportTheGeneratedType() {
        assertEquals(String.class, generator.getType(), "The generator names the string type");
    }
}
