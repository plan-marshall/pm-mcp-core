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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Failing exit code generator")
@EnableGeneratorController
class FailingExitCodeGeneratorTest {

    private static final int DRAWS = 100;

    @Test
    @DisplayName("Should yield an exit code from 1 to 255 on every draw")
    void shouldYieldAFailingExitCode() {
        var codes = IntStream.range(0, DRAWS).mapToObj(index -> RuntimeGenerators.failures().next()).toList();

        assertAll("the generated exit codes",
                () -> assertTrue(codes.stream().allMatch(code -> code >= FailingExitCodeGenerator.LEAST
                        && code <= FailingExitCodeGenerator.GREATEST), "Every code lies in the failure range"),
                () -> assertTrue(codes.stream().distinct().count() > 1, "Repeated draws differ"));
    }

    @Test
    @DisplayName("Should report the generated type")
    void shouldReportTheGeneratedType() {
        assertEquals(Integer.class, new FailingExitCodeGenerator().getType(), "The generator names the integer type");
    }
}
