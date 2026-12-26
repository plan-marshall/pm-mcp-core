/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.testing.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.ProjectMark;

/** The contract of the project mark generator: valid marks, another pair on request, and its type. */
@DisplayName("Project mark generator")
@EnableGeneratorController
class ProjectMarkGeneratorTest {

    private final ProjectMarkGenerator generator = new ProjectMarkGenerator();

    @Test
    @DisplayName("Should yield a mark of another pair on request")
    void shouldYieldAnotherPair() {
        var taken = generator.next();

        for (var count = 0; count < 200; count++) {
            assertNotEquals(taken.letters(), generator.otherThan(taken).letters(), "The pair should be another one");
        }
    }

    @Test
    @DisplayName("Should report the generated type")
    void shouldReportTheGeneratedType() {
        assertEquals(ProjectMark.class, generator.getType(), "The generator names the mark type");
    }
}
