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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Locale;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Word generator")
@EnableGeneratorController
class WordGeneratorTest {

    private static final int DRAWS = 100;

    private final WordGenerator generator = new WordGenerator(3, 12);

    @Test
    @DisplayName("Should yield lower-case letters within the requested bounds on every draw")
    void shouldYieldLowerCaseLettersWithinTheBounds() {
        var words = IntStream.range(0, DRAWS).mapToObj(index -> generator.next()).toList();

        assertAll("the generated words",
                () -> assertTrue(words.stream().allMatch(word -> word.length() >= 3 && word.length() <= 12),
                        "Every word is within the requested bounds"),
                () -> assertTrue(words.stream().allMatch(word -> word.equals(word.toLowerCase(Locale.ROOT))),
                        "Every word is lower-case with Locale.ROOT"),
                () -> assertTrue(words.stream().allMatch(word -> word.chars().allMatch(Character::isLetter)),
                        "Every word holds letters only"),
                () -> assertTrue(words.stream().distinct().count() > 1, "Repeated draws differ"));
    }

    @Test
    @DisplayName("Should accept a single-character bound as the shortest word")
    void shouldAcceptTheShortestBound() {
        var word = new WordGenerator(1, 1).next();

        assertEquals(1, word.length(), "The shortest bound yields one character");
    }

    @Test
    @DisplayName("Should refuse a minimum below one and a maximum below the minimum")
    void shouldRefuseInvalidBounds() {
        assertAll("the refused bounds",
                () -> assertThrows(IllegalArgumentException.class, () -> new WordGenerator(0, 5),
                        "A minimum below one is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new WordGenerator(5, 4),
                        "A maximum below the minimum is refused"));
    }

    @Test
    @DisplayName("Should report the generated type")
    void shouldReportTheGeneratedType() {
        assertEquals(String.class, generator.getType(), "The generator names the word type");
    }

    @Test
    @DisplayName("Should be registered by the factory of the artifact")
    void shouldBeRegisteredByTheFactory() {
        assertInstanceOf(WordGenerator.class, CoreGenerators.lowerCaseWords(3, 12),
                "The factory yields the generator");
    }
}
