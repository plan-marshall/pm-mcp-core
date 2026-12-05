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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Punctuated text generator")
@EnableGeneratorController
class PunctuatedTextGeneratorTest {

    private final PunctuatedTextGenerator generator = new PunctuatedTextGenerator(20, 60);

    @Test
    @DisplayName("Should yield bounded text carrying a space, a quote, a backslash and a non-ASCII letter")
    void shouldYieldPunctuatedBoundedText() {
        var text = generator.next();

        assertAll("the punctuated text",
                () -> assertTrue(text.contains(" "), "The text carries a space"),
                () -> assertTrue(text.contains("\""), "The text carries a double quote"),
                () -> assertTrue(text.contains("\\"), "The text carries a backslash"),
                () -> assertTrue(text.chars().anyMatch(character -> character > 127),
                        "The text carries a non-ASCII character"),
                () -> assertTrue(text.length() >= 20, "The text is at least the minimum length"),
                () -> assertTrue(text.length() <= 60, "The text is at most the maximum length"));
    }

    @Test
    @DisplayName("Should yield distinct values and report the generated type")
    void shouldYieldDistinctValuesAndType() {
        var first = generator.next();
        var second = generator.next();

        assertAll("the generator contract",
                () -> assertNotEquals(first, second, "Two calls yield distinct texts"),
                () -> assertEquals(String.class, generator.getType(), "The generator names the text type"),
                () -> assertInstanceOf(String.class, new PunctuatedTextGenerator(5, 40).next(),
                        "A shorter bound still yields text"));
    }

    @Test
    @DisplayName("Should be registered by the factory of the artifact")
    void shouldBeRegisteredByTheFactory() {
        assertInstanceOf(PunctuatedTextGenerator.class, CoreGenerators.punctuatedTexts(20, 60),
                "The factory yields the generator");
    }

    @Test
    @DisplayName("Should refuse bounds too small for the punctuation")
    void shouldRefuseBoundsTooSmallForThePunctuation() {
        assertThrows(IllegalArgumentException.class, () -> new PunctuatedTextGenerator(1, 5),
                "The bounds must leave room for the punctuation");
    }
}
