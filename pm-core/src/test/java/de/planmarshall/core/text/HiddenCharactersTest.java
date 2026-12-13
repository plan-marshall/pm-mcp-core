/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.text;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The hidden-character table: every class of the specification is detected with its position and removed, line feed and
 * tab are kept, an ANSI escape sequence is removed with its whole sequence, and a clean text is unchanged.
 */
@EnableGeneratorController
@DisplayName("Hidden characters")
class HiddenCharactersTest {

    private static String textWith(String hidden) {
        return "a" + hidden + "b";
    }

    @ParameterizedTest
    @ValueSource(strings = {"\uDB40\uDC41", "\uFE0F", "\u200B", "\uE000", "\u0378", "\u0007", "\uD800"})
    @DisplayName("every class of the table is detected with its position and removed")
    void detectsAndRemoves(String hidden) {
        var text = textWith(hidden);

        var occurrences = HiddenCharacters.detect(text);

        assertAll("the hidden character",
                () -> assertEquals(1, occurrences.size(), "the hidden character is detected"),
                () -> assertEquals(1, occurrences.getFirst().position(), "the position counts from zero"),
                () -> assertEquals("ab", HiddenCharacters.remove(text), "the hidden character is removed"),
                () -> assertTrue(HiddenCharacters.isHidden(text), "the text holds a hidden character"));
    }

    @Test
    @DisplayName("the tag block, a variation selector, a format, private-use and unassigned code point carry their class")
    void classes() {
        assertAll("the classes",
                () -> assertEquals(HiddenCharacters.Kind.TAG_BLOCK,
                        HiddenCharacters.first("\uDB40\uDC41").orElseThrow().kind(), "the tag block is its class"),
                () -> assertEquals(HiddenCharacters.Kind.VARIATION_SELECTOR,
                        HiddenCharacters.first("\uFE0F").orElseThrow().kind(), "a variation selector is its class"),
                () -> assertEquals(HiddenCharacters.Kind.FORMAT,
                        HiddenCharacters.first("\u200B").orElseThrow().kind(), "Cf is the format class"),
                () -> assertEquals(HiddenCharacters.Kind.PRIVATE_USE,
                        HiddenCharacters.first("\uE000").orElseThrow().kind(), "Co is the private-use class"),
                () -> assertEquals(HiddenCharacters.Kind.UNASSIGNED,
                        HiddenCharacters.first("\u0378").orElseThrow().kind(), "Cn is the unassigned class"),
                () -> assertEquals(HiddenCharacters.Kind.CONTROL,
                        HiddenCharacters.first("\u0007").orElseThrow().kind(), "a control is its class"),
                () -> assertEquals(HiddenCharacters.Kind.LONE_SURROGATE,
                        HiddenCharacters.first("\uD800").orElseThrow().kind(), "a lone surrogate is its class"),
                () -> assertEquals(HiddenCharacters.Kind.ANSI_SEQUENCE,
                        HiddenCharacters.first("\u001B[31m").orElseThrow().kind(), "an escape sequence is its class"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"a\nb", "a\tb", "a b", "äöü", "😀"})
    @DisplayName("line feed, tab and ordinary text are kept")
    void keepsOrdinaryText(String text) {
        assertAll("the ordinary text",
                () -> assertFalse(HiddenCharacters.isHidden(text), "the text holds no hidden character"),
                () -> assertEquals(text, HiddenCharacters.remove(text), "the text is unchanged"));
    }

    @Test
    @DisplayName("an ANSI escape sequence is removed with its whole sequence")
    void removesTheWholeEscapeSequence() {
        var text = "before\u001B[1;31mred\u001B[0mafter";

        assertAll("the escape sequence",
                () -> assertEquals(2, HiddenCharacters.detect(text).size(), "both sequences are detected"),
                () -> assertEquals("beforeredafter", HiddenCharacters.remove(text),
                        "both sequences are removed with their parameters"));
    }

    @Test
    @DisplayName("removal is stable under a second run")
    void removalIsStable() {
        var text = textWith("\u200B") + "\u001B[31m" + textWith("\uFE0F");

        var once = HiddenCharacters.remove(text);

        assertEquals(once, HiddenCharacters.remove(once), "the second run changes nothing");
    }

    @Test
    @DisplayName("the position after an escape sequence counts the sequence's code points")
    void positionAfterEscapeSequence() {
        var text = "\u001B[31mX\u200B";

        var occurrences = HiddenCharacters.detect(text);

        assertAll("the position",
                () -> assertEquals(6, occurrences.get(1).position(), "U+200B follows the five characters"),
                () -> assertEquals("X", HiddenCharacters.remove(text), "the sequence and the hidden character go"));
    }

    @Test
    @DisplayName("a Mongolian variation selector is detected and removed")
    void mongolianVariationSelectors() {
        for (var codePoint : List.of(0x180B, 0x180C, 0x180D, 0x180F)) {
            var hidden = new String(Character.toChars(codePoint));
            assertAll("the Mongolian selector U+" + Integer.toHexString(codePoint),
                    () -> assertTrue(HiddenCharacters.isHidden("a" + hidden + "b"),
                            "the selector is detected"),
                    () -> assertEquals("ab", HiddenCharacters.remove("a" + hidden + "b"),
                            "the selector is removed"));
        }
    }

    @Test
    @DisplayName("an OSC sequence is removed with its payload and terminator")
    void removesOscSequence() {
        var withBell = "before\u001B]0;title\u0007after";
        var withStringTerminator = "before\u001B]0;title\u001B\\after";

        assertAll("the OSC sequence",
                () -> assertEquals("beforeafter", HiddenCharacters.remove(withBell),
                        "the BEL-terminated payload is removed"),
                () -> assertEquals("beforeafter", HiddenCharacters.remove(withStringTerminator),
                        "the ST-terminated payload is removed"),
                () -> assertEquals(1, HiddenCharacters.detect(withBell).size(), "the sequence is one occurrence"));
    }

    @Test
    @DisplayName("a clean text is returned unchanged")
    void cleanText() {
        var text = CoreGenerators.lowerCaseWords(6, 20).next() + " with spaces";

        assertAll("the clean text",
                () -> assertTrue(HiddenCharacters.detect(text).isEmpty(), "no hidden character is detected"),
                () -> assertTrue(HiddenCharacters.first(text).isEmpty(), "there is no first occurrence"),
                () -> assertEquals(text, HiddenCharacters.remove(text), "the text is unchanged"));
    }

    @Test
    @DisplayName("the occurrences are in the order of the text")
    void orderOfOccurrences() {
        var text = "x\u200By\uFE0Fz";

        List<HiddenCharacters.Occurrence> occurrences = HiddenCharacters.detect(text);

        assertAll("the order",
                () -> assertEquals(1, occurrences.get(0).position(), "the first occurrence is the first one"),
                () -> assertEquals(3, occurrences.get(1).position(), "the second occurrence follows it"));
    }
}
