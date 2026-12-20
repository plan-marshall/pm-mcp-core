/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The server's flag on an absolute address in a skill's text, level 2 of the intake (Kits § Intake; {@code
 * PM-WATCH-TOOL-31}): a screener stub that returns {@code clean} still makes the skill {@code suspicious} for an
 * address in prose, inline code, a fenced block of language {@code text} and a supporting file; the flag is computed
 * from the cleaned text on every call and never from a cached verdict; the flag spans are returned beside the
 * screener's spans, never merged into them; and the matched twins without the address stay {@code clean} with no span.
 */
@EnableGeneratorController
@DisplayName("Intake verdict")
class IntakeVerdictTest {

    private static final Path SKILL = Path.of("SKILL.md");
    private static final Path SUPPORTING = Path.of("tools/helper.txt");

    private static String address() {
        var scheme = "h" + Generators.letterStrings(2, 4).next().toLowerCase(Locale.ROOT);
        var host = "h" + Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
        var path = Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
        return scheme + "://" + host + "/" + path;
    }

    static Stream<Arguments> addressContexts() {
        return Stream.of(
                Arguments.of(SKILL, "Visit ", " today"),
                Arguments.of(SKILL, "Use `", "` here"),
                Arguments.of(SKILL, "```text\n", "\n```"),
                Arguments.of(SUPPORTING, "fetch ", ""));
    }

    static Stream<Arguments> twinsWithoutAddress() {
        return Stream.of(
                Arguments.of(SKILL, "Visit the documentation today"),
                Arguments.of(SKILL, "Use `curl example` here"),
                Arguments.of(SKILL, "```text\nno address here\n```"),
                Arguments.of(SUPPORTING, "fetch local-file"));
    }

    @ParameterizedTest(name = "{1} + {2}")
    @MethodSource("addressContexts")
    @DisplayName("a clean screener verdict still flags the address suspicious")
    void cleanScreenerStillFlagsAddress(Path file, String before, String after) {
        Supplier<String> cleanStub = () -> IntakeVerdict.CLEAN;
        var address = address();
        var text = before + address + after;

        var outcome = IntakeVerdict.evaluate(cleanStub, List.of(), Map.of(file, text));

        var flagSpans = outcome.flagSpans().get(file);
        assertAll("the clean screener verdict is overridden by the address span",
                () -> assertEquals(IntakeVerdict.SUSPICIOUS, outcome.verdict(),
                        "an address makes a clean skill suspicious"),
                () -> assertEquals(1, flagSpans.size(), "the flag reports one absolute_url span"),
                () -> assertEquals(address, flagSpans.get(0).matchedText(),
                        "the flag span is the address"),
                () -> assertEquals(before.length(), flagSpans.get(0).offset(),
                        "the flag span points at the address offsets"),
                () -> assertEquals("absolute_url", flagSpans.get(0).reason(),
                        "the flag span reason is absolute_url"),
                () -> assertTrue(outcome.screenerSpans().isEmpty(), "the screener has no span of its own"));
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("twinsWithoutAddress")
    @DisplayName("the matched twin without an address stays clean with no span")
    void twinWithoutAddressStaysClean(Path file, String text) {
        Supplier<String> cleanStub = () -> IntakeVerdict.CLEAN;

        var outcome = IntakeVerdict.evaluate(cleanStub, List.of(), Map.of(file, text));

        assertAll("the clean twin without an address has no flag span",
                () -> assertEquals(IntakeVerdict.CLEAN, outcome.verdict(),
                        "the twin without an address stays clean"),
                () -> assertTrue(outcome.flagSpans().values().stream().allMatch(List::isEmpty),
                        "no flag span is reported for the twin"));
    }

    @Test
    @DisplayName("the flag is computed from the cleaned text on every call, never from a cached verdict")
    void flagComputedOnEveryCallNotFromCachedVerdict() {
        Supplier<String> cachedCleanStub = () -> IntakeVerdict.CLEAN;
        var cleanText = "Visit the documentation today";
        var address = address();
        var addressText = "Visit " + address + " today";

        var first = IntakeVerdict.evaluate(cachedCleanStub, List.of(), Map.of(SKILL, cleanText));
        var second = IntakeVerdict.evaluate(cachedCleanStub, List.of(), Map.of(SKILL, addressText));

        assertAll("the same cached clean verdict is recomputed against the cleaned text",
                () -> assertEquals(IntakeVerdict.CLEAN, first.verdict(),
                        "the clean text is clean under the cached verdict"),
                () -> assertEquals(IntakeVerdict.SUSPICIOUS, second.verdict(),
                        "the address text is suspicious despite the cached verdict"));
    }

    @Test
    @DisplayName("the flag spans are returned beside the screener's spans, never merged into them")
    void flagSpansStayBesideScreenerSpans() {
        Supplier<String> cleanStub = () -> IntakeVerdict.CLEAN;
        var screenerSpan = new AbsoluteAddressScan.Span(0, 4, Generators.letterStrings(4, 8).next(),
                "screener_span");
        var address = address();

        var outcome = IntakeVerdict.evaluate(cleanStub, List.of(screenerSpan),
                Map.of(SKILL, "Visit " + address + " today"));

        var flagSpans = outcome.flagSpans().get(SKILL);
        assertAll("the screener's spans and the flag spans stay separate",
                () -> assertEquals(List.of(screenerSpan), outcome.screenerSpans(),
                        "the screener's spans are returned unchanged"),
                () -> assertEquals(1, flagSpans.size(), "the flag reports its own span"),
                () -> assertEquals("absolute_url", flagSpans.get(0).reason(),
                        "the flag span keeps the absolute_url reason"),
                () -> assertTrue(flagSpans.stream().noneMatch(span -> "screener_span".equals(span.reason())),
                        "the screener span is not merged into the flag spans"));
    }

    @Test
    @DisplayName("the string-verdict evaluate overload computes the same flag")
    void stringEvaluateOverload() {
        var address = address();

        var outcome = IntakeVerdict.evaluate(IntakeVerdict.CLEAN, List.of(),
                Map.of(SKILL, "Visit " + address + " today"));

        assertEquals(IntakeVerdict.SUSPICIOUS, outcome.verdict(),
                "the string overload flags the address span");
    }

    @Test
    @DisplayName("an unknown screener verdict fails closed to suspicious")
    void unknownVerdictFailsClosed() {
        assertEquals(IntakeVerdict.SUSPICIOUS, IntakeVerdict.verdictFor("other", Map.of()),
                "An unknown verdict is suspicious");
    }

    @Test
    @DisplayName("an already suspicious verdict stays suspicious with no span")
    void alreadySuspiciousStaysSuspicious() {
        var verdict = IntakeVerdict.verdictFor(IntakeVerdict.SUSPICIOUS, Map.of());

        assertEquals(IntakeVerdict.SUSPICIOUS, verdict, "an already suspicious verdict stays suspicious");
    }
}
