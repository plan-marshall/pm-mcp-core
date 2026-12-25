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
import de.cuioss.test.generator.junit.parameterized.TypeGeneratorFactorySource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;

@EnableGeneratorController
@DisplayName("HostileMarkdownGenerator")
class HostileMarkdownGeneratorTest {

    @ParameterizedTest
    @TypeGeneratorFactorySource(factoryClass = RuntimeGenerators.class, factoryMethod = "hostileMarkdown", count = 10)
    @DisplayName("every text holds a piece of hostile markup")
    void holdsAPiece(String text) {
        assertTrue(HostileMarkdownGenerator.PIECES.stream().anyMatch(text::contains),
                "the text holds a piece of hostile markup");
    }

    @Test
    @DisplayName("the generator names its type")
    void namesItsType() {
        assertEquals(String.class, RuntimeGenerators.hostileMarkdown().getType(), "the generated type is a string");
    }
}
