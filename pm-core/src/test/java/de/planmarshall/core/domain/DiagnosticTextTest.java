/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * {@link DiagnosticText} is the one sanitiser of every text a resolver takes from outside into its notes and its
 * diagnostic message: single-line, stripped of control, separator and format characters including the bidirectional
 * overrides, and bounded to 200 characters without cutting a surrogate pair.
 */
@EnableGeneratorController
@DisplayName("Diagnostic text sanitiser")
class DiagnosticTextTest {

    @Test
    @DisplayName("keeps a hostile script status on one line and never at a merge-note prefix")
    void hostileStatusStaysOneLine() {
        var status = "x\nmerge: dropped edge (a -> b)";

        var sanitized = DiagnosticText.sanitize(status);

        assertAll("The sanitised script status",
                () -> assertFalse(sanitized.contains("\n"), "The line break is removed"),
                () -> assertFalse(sanitized.startsWith("merge: "), "The text never starts a merge note"));
    }

    @Test
    @DisplayName("strips control, separator and format characters including bidirectional overrides")
    void stripsControlSeparatorAndFormatCharacters() {
        var hostile = "a\u0000b\u0007c\u0085d\u2028e\u2029f\u202Ag\u202Eh\u2066i\u2069j";

        var sanitized = DiagnosticText.sanitize(hostile);

        assertAll("The stripped characters",
                () -> assertTrue(sanitized.chars().noneMatch(Character::isISOControl),
                        "No control character remains"),
                () -> assertFalse(sanitized.contains("\u0085"), "The NEL separator is stripped"),
                () -> assertFalse(sanitized.contains("\u2028"), "The line separator is stripped"),
                () -> assertFalse(sanitized.contains("\u2029"), "The paragraph separator is stripped"),
                () -> assertTrue(sanitized.chars().noneMatch(character -> Character.getType(
                        character) == Character.FORMAT), "No format character remains"));
    }

    @Test
    @DisplayName("bounds to 200 characters without cutting a surrogate pair")
    void boundsWithoutCuttingSurrogatePair() {
        var emoji = "\uD83D\uDE00";
        var text = "a".repeat(196) + emoji + "b".repeat(1000);

        var bounded = DiagnosticText.sanitize(text);

        assertAll("The bounded text",
                () -> assertTrue(bounded.length() <= DiagnosticText.MAX_LENGTH,
                        "The result stays inside the bound"),
                () -> assertTrue(bounded.endsWith("..."), "A truncated text carries the marker"),
                () -> assertFalse(Character.isHighSurrogate(bounded.charAt(bounded.length() - 4)),
                        "The cut never leaves a dangling high surrogate"),
                () -> assertFalse(Character.isLowSurrogate(bounded.charAt(bounded.length() - 4)),
                        "The cut never leaves a dangling low surrogate"));
    }

    @Test
    @DisplayName("echoes null as null and formats a failure by simple class name and message")
    void echoesAndFormatsFailures() {
        var message = CoreGenerators.lowerCaseWords(3, 4).next();

        var echoed = DiagnosticText.echo(null);
        var failure = DiagnosticText.failure(new IllegalArgumentException(message + "\nline two"));

        assertAll("The echo and failure forms",
                () -> assertEquals("null", echoed, "A null echo reads as null"),
                () -> assertTrue(failure.startsWith("IllegalArgumentException: "),
                        "The failure names the simple class"),
                () -> assertFalse(failure.contains("\n"), "The failure is single-line"));
    }
}
