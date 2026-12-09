/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci.testing.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Locale;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Forge name generator")
@EnableGeneratorController
class ForgeNameGeneratorTest {

    private static final int DRAWS = 100;

    private final ForgeNameGenerator generator = new ForgeNameGenerator();

    @Test
    @DisplayName("Should yield lower-case names")
    void shouldYieldLowerCaseNames() {
        var names = IntStream.range(0, DRAWS).mapToObj(index -> generator.next()).toList();

        assertTrue(names.stream().allMatch(name -> name.equals(name.toLowerCase(Locale.ROOT))),
                "Every forge name is lower-case");
    }

    @Test
    @DisplayName("Should keep every name outside the letters of the target owner")
    void shouldKeepNamesOutsideTheTargetOwner() {
        var names = IntStream.range(0, DRAWS).mapToObj(index -> generator.next()).toList();

        assertTrue(names.stream().noneMatch(name -> name.contains("c") || name.contains("i") || name.contains("o")
                || name.contains("s") || name.contains("u")), "No name carries a letter of the target");
    }

    @Test
    @DisplayName("Should yield names inside the 3 to 12 bound on every draw")
    void shouldStayInsideTheLengthBound() {
        var names = IntStream.range(0, DRAWS).mapToObj(index -> generator.next()).toList();

        assertTrue(names.stream().allMatch(name -> name.length() >= 3 && name.length() <= 12),
                "Every forge name keeps the length bound");
    }

    @Test
    @DisplayName("Should be registered by the module factory")
    void shouldBeRegisteredByTheModuleFactory() {
        var name = CiGenerators.forgeNames().next();

        assertTrue(name.length() >= 3 && name.length() <= 12, "The factory yields a forge name");
    }

    @Test
    @DisplayName("Should report the generated type")
    void shouldReportTheGeneratedType() {
        assertEquals(String.class, generator.getType(), "The generator names the string type");
    }
}
