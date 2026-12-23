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

@DisplayName("Commit id generator")
@EnableGeneratorController
class CommitShaGeneratorTest {

    private static final int DRAWS = 100;

    private final CommitShaGenerator generator = new CommitShaGenerator();

    @Test
    @DisplayName("Should yield forty lower-case hexadecimal digits on every draw")
    void shouldYieldFullCommitIds() {
        var shas = IntStream.range(0, DRAWS).mapToObj(index -> generator.next()).toList();

        // The pattern is the contract of a full commit id.
        assertAll("the generated commit ids",
                () -> assertTrue(shas.stream().allMatch(sha -> sha.matches("[0-9a-f]{40}")),
                        "Every commit id is forty hex digits"),
                () -> assertEquals(DRAWS, shas.stream().distinct().count(), "Repeated draws differ"));
    }

    @Test
    @DisplayName("Should report the generated type")
    void shouldReportTheGeneratedType() {
        assertEquals(String.class, generator.getType(), "The generator names the commit id type");
    }

    @Test
    @DisplayName("Should be registered by the factory of the artifact")
    void shouldBeRegisteredByTheFactory() {
        assertInstanceOf(CommitShaGenerator.class, WorkflowGenerators.commitShas(),
                "The factory yields the generator");
    }
}
