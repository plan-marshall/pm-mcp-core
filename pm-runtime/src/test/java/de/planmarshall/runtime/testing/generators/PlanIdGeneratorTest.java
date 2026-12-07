/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.testing.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Plan id generator")
@EnableGeneratorController
class PlanIdGeneratorTest {

    private static final int DRAWS = 100;

    @Test
    @DisplayName("Should yield a number, a hyphen and a short lower-case word on every draw")
    void shouldYieldTheShapeOfAPlanId() {
        var planIds = IntStream.range(0, DRAWS).mapToObj(index -> RuntimeGenerators.planIds().next()).toList();

        // The pattern is the contract of the generator: 1 to 999, a hyphen, 2 to 10 lower-case letters
        assertTrue(planIds.stream().allMatch(planId -> planId.matches("([1-9]\\d{0,2})-[a-z]{2,10}")),
                "Every plan id is a number, hyphen and word");
    }

    @Test
    @DisplayName("Should report the generated type")
    void shouldReportTheGeneratedType() {
        assertEquals(String.class, new PlanIdGenerator().getType(), "The generator names the string type");
    }
}
