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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The pure absolute-address scan (Kits § Intake, Level 2; {@code PM-WATCH-TOOL-31}): every scheme followed by
 * {@code ://} in a skill's cleaned text yields a span `(offset, length, matched text, reason absolute_url)` in prose,
 * inline code, a fenced block of any language and a supporting file; the scan returns spans and decides nothing else.
 */
@EnableGeneratorController
@DisplayName("Absolute address scan")
class AbsoluteAddressScanTest {

    private static final Path SKILL = Path.of("SKILL.md");
    private static final Path SUPPORTING = Path.of("support/helper.sh");

    /** The length of the adversarial runs: a quadratic scan of this many characters takes minutes, a linear one none. */
    private static final int LONG_RUN = 200_000;

    /** The time a linear scan of a long run stays far below and a quadratic one far above. */
    private static final Duration LINEAR_BOUND = Duration.ofSeconds(5);

    private static String address() {
        var scheme = "h" + Generators.letterStrings(2, 4).next().toLowerCase(Locale.ROOT);
        var host = "h" + Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
        var path = Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
        return scheme + "://" + host + "/" + path;
    }

    static Stream<Arguments> addressContexts() {
        return Stream.of(
                Arguments.of("prose", SKILL, "Visit ", " today"),
                Arguments.of("inline code", SKILL, "Run `", "` now"),
                Arguments.of("fenced text block", SKILL, "```text\n", "\n```"),
                Arguments.of("fenced other language block", SKILL, "```sh\necho ", "\n```"),
                Arguments.of("supporting file", SUPPORTING, "source=", ""));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("addressContexts")
    @DisplayName("finds the address in the context and reports its exact span")
    void findsAddressInContext(String contextName, Path file, String before, String after) {
        var address = address();
        var text = before + address + after;
        Map<Path, String> files = new LinkedHashMap<>();
        files.put(file, text);

        var result = AbsoluteAddressScan.scan(files);

        assertTrue(result.containsKey(file), "The scan returns a row for every cleaned file");
        var spans = result.get(file);
        assertEquals(1, spans.size(), "The scan finds the one absolute address in the text");
        var span = spans.get(0);
        assertAll("the span names the address and its offsets in the cleaned file",
                () -> assertEquals(before.length(), span.offset(), "the offset is the address's start"),
                () -> assertEquals(address.length(), span.length(), "the length is the address's length"),
                () -> assertEquals(address, span.matchedText(), "the matched text is the address"),
                () -> assertEquals("absolute_url", span.reason(), "the reason is absolute_url"),
                () -> assertEquals(address, text.substring(span.offset(), span.offset() + span.length()),
                        "the offsets select the matched text in the cleaned file"));
    }

    @Test
    @DisplayName("finds every address in a file in text order")
    void findsEveryAddressInOrder() {
        var first = address();
        var second = address();
        var text = "First " + first + ", later `" + second + "`.";
        Map<Path, String> files = Map.of(SKILL, text);

        var spans = AbsoluteAddressScan.scan(files).get(SKILL);

        assertAll("every address is reported in text order",
                () -> assertEquals(2, spans.size(), "both addresses yield a span"),
                () -> assertEquals(first, spans.get(0).matchedText(), "the first span is the first address"),
                () -> assertEquals(second, spans.get(1).matchedText(), "the second span is the second address"),
                () -> assertTrue(spans.get(0).offset() < spans.get(1).offset(),
                        "the spans are in text order"));
    }

    static Stream<Arguments> twinsWithoutAddress() {
        return Stream.of(
                Arguments.of("prose", SKILL, "Visit the documentation today"),
                Arguments.of("inline code", SKILL, "Run `curl example` now"),
                Arguments.of("fenced text block", SKILL, "```text\nno address here\n```"),
                Arguments.of("relative link", SKILL, "Read [the guide](docs/guide.md) now"),
                Arguments.of("supporting file", SUPPORTING, "source=local-file"));
    }

    @Test
    @DisplayName("an absolute link destination is a span too; the scan decides nothing else")
    void absoluteLinkDestinationIsASpan() {
        var address = address();
        var text = "Read [the guide](" + address + ") now";
        Map<Path, String> files = Map.of(SKILL, text);

        var spans = AbsoluteAddressScan.scan(files).get(SKILL);

        assertAll("the scan returns the address span and leaves the link decision to level 1",
                () -> assertEquals(1, spans.size(), "the absolute destination yields one span"),
                () -> assertEquals(address, spans.get(0).matchedText(), "the matched text is the address"),
                () -> assertEquals(text.indexOf(address), spans.get(0).offset(),
                        "the span offset is the destination's start"));
    }

    @Test
    @DisplayName("a scheme marker without a following address character is still a span")
    void schemeMarkerAloneIsASpan() {
        var address = address();
        var marker = address.substring(0, address.indexOf("://") + 3);
        var text = "Marker " + marker + " alone";

        var spans = AbsoluteAddressScan.scan(Map.of(SKILL, text)).get(SKILL);

        assertAll("the bare scheme marker is reported as an absolute address",
                () -> assertEquals(1, spans.size(), "the marker yields one span"),
                () -> assertEquals(marker, spans.get(0).matchedText(), "the matched text is the scheme marker"),
                () -> assertEquals("Marker ".length(), spans.get(0).offset(),
                        "the span offset is the marker's start"));
    }

    @Test
    @DisplayName("bracketed authorities and balanced path parentheses stay in the address")
    void bracketsAndBalancedParenthesesStay() {
        var text = "Visit https://[::1]/api and https://example.test/a(b)c) now";

        var spans = AbsoluteAddressScan.scan(Map.of(SKILL, text)).get(SKILL);

        assertAll("address delimiters stay while enclosing closers are trimmed",
                () -> assertEquals(2, spans.size(), "both addresses yield a span"),
                () -> assertEquals("https://[::1]/api", spans.get(0).matchedText(),
                        "the bracketed IPv6 authority stays whole"),
                () -> assertEquals("https://example.test/a(b)c", spans.get(1).matchedText(),
                        "balanced path parentheses stay and the closer is trimmed"));
    }

    @Test
    @DisplayName("a span rejects a negative offset and a non-positive length")
    void spanValidation() {
        var text = address();
        var reason = "absolute_url";
        assertAll("the span contract validates its offsets",
                () -> assertTrue(assertThrows(IllegalArgumentException.class,
                                () -> new AbsoluteAddressScan.Span(-1, 1, text, reason),
                                "a negative offset is refused").getMessage().contains("negative"),
                        "Negative offset is refused"),
                () -> assertTrue(assertThrows(IllegalArgumentException.class,
                                () -> new AbsoluteAddressScan.Span(0, 0, text, reason),
                                "a non-positive length is refused").getMessage().contains("positive"),
                        "Zero length is refused"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("twinsWithoutAddress")
    @DisplayName("the matched twin without an address yields no span")
    void twinWithoutAddressYieldsNoSpan(String contextName, Path file, String text) {
        Map<Path, String> files = Map.of(file, text);

        var result = AbsoluteAddressScan.scan(files);

        assertTrue(result.containsKey(file), "The scan returns a row for every cleaned file");
        assertAll("a text without an absolute address has no span",
                () -> assertEquals(0, result.get(file).size(), "the twin without an address has no span"));
    }

    static Stream<Arguments> longRunsWithoutAddress() {
        return Stream.of(
                Arguments.of("scheme letters", "a".repeat(LONG_RUN)),
                Arguments.of("scheme letters before a lone colon", "a".repeat(LONG_RUN) + ":/"),
                Arguments.of("scheme marks without a letter", "+.-1".repeat(LONG_RUN / 4) + "://"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("longRunsWithoutAddress")
    @DisplayName("a long run of scheme characters without an address is scanned in linear time (the run is the input)")
    void longSchemeRunIsLinear(String runName, String text) {
        var spans = assertTimeoutPreemptively(LINEAR_BOUND,
                () -> AbsoluteAddressScan.scan(Map.of(SKILL, text)).get(SKILL),
                "A long scheme run is scanned within the bound");

        assertEquals(List.of(), spans, "A scheme run without an address has no span");
    }

    @Test
    @DisplayName("a long scheme run before an address is one span from the run's first letter")
    void longSchemeRunBeforeAddressIsOneSpan() {
        var address = "1+" + "a".repeat(LONG_RUN) + address();
        var text = "See " + address + " now";

        var spans = assertTimeoutPreemptively(LINEAR_BOUND,
                () -> AbsoluteAddressScan.scan(Map.of(SKILL, text)).get(SKILL),
                "A long scheme before its address is scanned in time");

        assertAll("the scheme starts at the first letter of the run",
                () -> assertEquals(1, spans.size(), "the long scheme yields one span"),
                () -> assertEquals("See 1+".length(), spans.get(0).offset(),
                        "the span starts at the run's first letter"),
                () -> assertEquals(address.substring(2), spans.get(0).matchedText(),
                        "the matched text is the scheme and its address"));
    }

    static Stream<Arguments> addressBoundaries() {
        // The characters around the address are the contract: what may start a scheme and what ends an address.
        return Stream.of(
                Arguments.of("a tab ends the address", "See ", "\tnow"),
                Arguments.of("a line break ends the address", "See ", "\r\nnow"),
                Arguments.of("a form feed ends the address", "See ", "\fnow"),
                Arguments.of("an underscore starts no scheme", "See _", " now"),
                Arguments.of("an at sign starts no scheme", "See @", " now"),
                Arguments.of("a brace starts no scheme", "See {", " now"),
                Arguments.of("a slash starts no scheme", "See /", " now"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("addressBoundaries")
    @DisplayName("the address starts at its scheme's first letter and ends at white space")
    void addressBoundariesAreExact(String boundary, String before, String after) {
        var address = address();
        var text = before + address + after;

        var spans = AbsoluteAddressScan.scan(Map.of(SKILL, text)).get(SKILL);

        assertAll("the span is the address and nothing around it",
                () -> assertEquals(1, spans.size(), "the address yields one span"),
                () -> assertEquals(before.length(), spans.get(0).offset(), "the span starts at the scheme"),
                () -> assertEquals(address, spans.get(0).matchedText(), "the matched text is the address"));
    }

    @Test
    @DisplayName("a control character below the white space range and a balanced bracket stay in the address")
    void controlCharacterAndBalancedBracketStay() {
        // U+0001 is no white space of the address rule, and the bracket of an IPv6 authority closes its opener.
        var withControl = address() + "\u0001x";
        var bracketed = "https://[::1]";
        var text = withControl + " " + bracketed;

        var spans = AbsoluteAddressScan.scan(Map.of(SKILL, text)).get(SKILL);

        assertAll("neither character ends or trims the address",
                () -> assertEquals(2, spans.size(), "both addresses yield a span"),
                () -> assertEquals(withControl, spans.get(0).matchedText(),
                        "the control character stays in the address"),
                () -> assertEquals(bracketed, spans.get(1).matchedText(),
                        "the balanced closing bracket stays"));
    }

    static Stream<Arguments> closerRuns() {
        return Stream.of(
                Arguments.of("parentheses", ")".repeat(LONG_RUN)),
                Arguments.of("brackets", "]".repeat(LONG_RUN)),
                Arguments.of("closers mixed with punctuation", ").].".repeat(LONG_RUN / 4)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("closerRuns")
    @DisplayName("an address followed by a long run of closers is trimmed in linear time (the run is the input)")
    void longCloserRunIsLinear(String runName, String closers) {
        var address = address();
        var text = address + closers;

        var spans = assertTimeoutPreemptively(LINEAR_BOUND,
                () -> AbsoluteAddressScan.scan(Map.of(SKILL, text)).get(SKILL),
                "A long run of closers is trimmed within the bound");

        assertAll("every unbalanced closer is trimmed from the address",
                () -> assertEquals(1, spans.size(), "the address yields one span"),
                () -> assertEquals(address, spans.get(0).matchedText(),
                        "the matched text is the address without closers"));
    }

    @Test
    @DisplayName("a long run of balanced closers stays in the address")
    void longBalancedRunStays() {
        var address = address() + "(".repeat(LONG_RUN) + ")".repeat(LONG_RUN);
        var text = address + ").";

        var spans = assertTimeoutPreemptively(LINEAR_BOUND,
                () -> AbsoluteAddressScan.scan(Map.of(SKILL, text)).get(SKILL),
                "A long balanced run is trimmed within the bound");

        assertAll("balanced closers stay and the one unbalanced closer goes",
                () -> assertEquals(1, spans.size(), "the address yields one span"),
                () -> assertEquals(address.length(), spans.get(0).length(),
                        "the span keeps every balanced closer"));
    }

    @Test
    @DisplayName("offsets count UTF-16 code units: a supplementary character before an address counts two")
    void offsetsCountUtf16CodeUnits() {
        // U+1F600, one character to the reader, one code point, two UTF-16 code units, four UTF-8 bytes.
        var supplementary = new String(Character.toChars(0x1F600));
        var address = address();
        var text = supplementary + " " + address + " " + supplementary + address;

        var spans = AbsoluteAddressScan.scan(Map.of(SKILL, text)).get(SKILL);

        assertAll("the offsets are indexes into the cleaned text as a Java string",
                () -> assertEquals(2, spans.size(), "both addresses yield a span"),
                () -> assertEquals(3, spans.get(0).offset(), "the supplementary character counts two units"),
                () -> assertEquals(address.length(), spans.get(0).length(),
                        "the length counts the address's code units"),
                () -> assertEquals(3 + address.length() + 3, spans.get(1).offset(),
                        "the second offset counts both pairs as two units"),
                () -> assertEquals(address, text.substring(spans.get(1).offset(),
                                spans.get(1).offset() + spans.get(1).length()),
                        "the offsets select the address in the Java string"));
    }
}
