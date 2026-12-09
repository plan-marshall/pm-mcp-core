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

@DisplayName("Version generator")
@EnableGeneratorController
class VersionGeneratorTest {

    private static final int DRAWS = 100;

    private final VersionGenerator generator = new VersionGenerator();

    @Test
    @DisplayName("Should yield major, minor and patch on every draw")
    void shouldYieldMajorMinorAndPatch() {
        var versions = IntStream.range(0, DRAWS).mapToObj(index -> generator.next()).toList();

        assertAll("the generated versions",
                // The pattern is the contract of the generator: the form a harness reports and a range compares, and a
                // part carries no leading zero
                () -> assertTrue(versions.stream()
                                .allMatch(version -> version.matches("1\\.(0|[1-9]\\d?)\\.(0|[1-9]\\d?)")),
                        "Every version is major, minor and patch"),
                () -> assertTrue(versions.stream().distinct().count() > 1, "Repeated draws differ"));
    }

    @Test
    @DisplayName("Should stay inside the supported range of a harness profile")
    void shouldStayInsideTheSupportedRange() {
        var versions = IntStream.range(0, DRAWS).mapToObj(index -> generator.next()).toList();

        // The range >=1.0.0 <2.0.0 admits the major 1 alone; the literal is the range, not the constant under test
        assertTrue(versions.stream().allMatch(version -> version.startsWith("1.")),
                "Every version keeps the supported major");
    }

    @Test
    @DisplayName("Should be registered in the runtime generator factory")
    void shouldBeRegisteredInTheFactory() {
        assertTrue(RuntimeGenerators.versions().next().matches("1\\.(0|[1-9]\\d?)\\.(0|[1-9]\\d?)"),
                "The factory yields a major.minor.patch version");
    }

    @Test
    @DisplayName("Should report the generated type")
    void shouldReportTheGeneratedType() {
        assertEquals(String.class, generator.getType(), "The generator names the string type");
    }
}
