/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The value of an epic's identity mark (Provenance item 2): two letters and a colour that is a tone of the project's
 * hue ({@code tone:1} to {@code tone:6}) or one of the ten identity hue names.
 */
@DisplayName("Epic mark")
class EpicMarkTest {

    /** The six tones of the project's hue, kept literally as the specification's wire contract. */
    private static final List<String> TONES = List.of("tone:1", "tone:2", "tone:3", "tone:4", "tone:5", "tone:6");

    static Stream<String> invalidLetters() {
        return Stream.of("", "I", "IMM", "iM", "Im", "I-", "-M", "M1 ", "11");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidLetters")
    @DisplayName("refuses letters outside an upper-case letter and an upper-case letter or digit")
    void refusesLetters(String letters) {
        assertThrows(IllegalArgumentException.class,
                () -> new EpicMark(letters, EpicColour.TONE_1),
                "An invalid epic letters pair should be refused");
    }

    @Test
    @DisplayName("keeps the pair and tone and refuses a missing colour")
    void keepsValues() {
        var mark = new EpicMark("IM", EpicColour.TONE_1);

        assertAll("the epic mark values",
                () -> assertEquals("IM", mark.letters(), "The pair should be kept"),
                () -> assertEquals(EpicColour.TONE_1, mark.colour(), "The tone should be kept"),
                () -> assertThrows(NullPointerException.class, () -> new EpicMark("IM", null),
                        "A missing epic colour should be refused"));
    }

    @Test
    @DisplayName("the colours are the ten hues and six tones and nothing else")
    void closedColourList() {
        var expected = new ArrayList<String>();
        Arrays.stream(IdentityColour.values()).map(IdentityColour::wireName).forEach(expected::add);
        expected.addAll(TONES);
        var actual = Arrays.stream(EpicColour.values()).map(EpicColour::wireName).toList();

        assertAll("the closed epic colour set",
                () -> assertEquals(expected, actual, "The epic colours should equal the contract list"),
                () -> assertTrue(EpicColour.fromWireName("tone:7").isEmpty(),
                        "A tone above six should not be found"),
                () -> assertEquals(EpicColour.TONE_6, EpicColour.fromWireName("tone:6").orElseThrow(),
                        "Tone six should be found by its wire name"),
                () -> assertEquals(6, EpicColour.tones().size(), "There should be six tones"));
    }
}
