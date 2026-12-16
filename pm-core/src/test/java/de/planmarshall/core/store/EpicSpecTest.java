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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.store.EpicSpec.ClaimSectionState;

/**
 * {@link EpicSpec} reads and writes the staged plan sections of {@code spec.md} by anchor and parses each claim section
 * into exactly one of the four states of the specification.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds its value under test in the assertion, by design
@DisplayName("Epic spec")
class EpicSpecTest {

    @TempDir
    Path base;

    private static String section(String anchor) {
        return "### Claim Labels\n\n- OBSERVED: the anchor " + anchor + " is read";
    }

    @Test
    @DisplayName("sections round-trip through spec.md by anchor")
    void roundTripsByAnchor() {
        var first = "plan-" + Generators.integers(1_000, 999_999).next();
        var second = "slice-" + Generators.integers(1_000, 999_999).next();
        var sections = new LinkedHashMap<String, String>();
        sections.put(first, section(first));
        sections.put(second, section(second));
        var file = base.resolve("spec.md");

        EpicSpec.write(file, sections);

        assertAll("the spec round trip",
                () -> assertEquals(sections, EpicSpec.read(file), "the sections are read back as written"),
                () -> assertEquals(sections, EpicSpec.parse(EpicSpec.render(sections)),
                        "the rendered document parses to the sections"),
                () -> assertTrue(Files.readString(file, UTF_8).contains("## " + first),
                        "the anchor is a level-two heading"));
    }

    @Test
    @DisplayName("a duplicate anchor is refused")
    void duplicateAnchorIsRefused() {
        var text = "## same-anchor\n\nfirst body\n\n## same-anchor\n\nsecond body\n";

        var refusal = assertThrows(IllegalArgumentException.class, () -> EpicSpec.parse(text),
                "a duplicate anchor is refused");

        assertTrue(refusal.getMessage().contains("same-anchor"), "the refusal names the anchor");
    }

    @Test
    @DisplayName("an anchor outside its grammar is refused")
    void invalidAnchorIsRefused() {
        var refusal = assertThrows(IllegalArgumentException.class,
                () -> EpicSpec.parse("## Bad Anchor\n\nbody\n"), "a bad anchor is refused");

        assertTrue(refusal.getMessage().contains("Bad Anchor"), "the refusal names the anchor");
    }

    @ParameterizedTest(name = "{2}")
    @MethodSource("claimSectionCases")
    @DisplayName("each claim section parses to its own state")
    void claimSectionStates(String text, ClaimSectionState expected, String message) {
        assertEquals(expected, EpicSpec.claimSectionState(text), message);
    }

    static Stream<Arguments> claimSectionCases() {
        return Stream.of(
                Arguments.of("### Deliverables\n\n1. the first deliverable\n", ClaimSectionState.ABSENT,
                        "no claim section is absent"),
                Arguments.of("### Claim Labels\n\n   \n", ClaimSectionState.EMPTY,
                        "a blank claim section is empty"),
                Arguments.of("### Claim Labels\n\nprose where a list belongs\n", ClaimSectionState.UNREADABLE,
                        "prose where a list belongs is unreadable"),
                Arguments.of("### Claim Labels\n\n| label | text |\n| --- | --- |\n",
                        ClaimSectionState.UNREADABLE, "a table is unreadable"),
                Arguments.of("### claim labels\n\n- OBSERVED: the case differs\n", ClaimSectionState.UNREADABLE,
                        "a case-only heading variant is unreadable"),
                Arguments.of("### Claim Labels\n\n- OBSERVED: a claim\n- HYPOTHESIS: another\n",
                        ClaimSectionState.PARSED, "a bullet list is parsed"));
    }

    @Test
    @DisplayName("the claims of a parsed section are the top-level bullets")
    void parsedClaims() {
        var claims = EpicSpec.claims("""
                ### Claim Labels

                - OBSERVED: a claim
                  - verdict: corroborated
                - HYPOTHESIS: another
                """);

        assertEquals(List.of("OBSERVED: a claim", "HYPOTHESIS: another"), claims,
                "the top-level bullets are the claims");
    }

    private static String numberedDeliverables(int count) {
        return "### Deliverables\n\n" + String.join("\n", IntStream.rangeClosed(1, count)
                .mapToObj(index -> index + ". **The deliverable " + index + ".**").toList()) + "\n";
    }

    @ParameterizedTest(name = "{2}")
    @MethodSource("deliverableCountCases")
    @DisplayName("the deliverable count reads the numbered deliverables")
    void deliverableCount(String section, int expected, String message) {
        assertEquals(expected, EpicSpec.deliverableCount(section), message);
    }

    static Stream<Arguments> deliverableCountCases() {
        var nested = "### Deliverables\n\n1. **The deliverable one.**\n#### Details\n\n"
                + String.join("\n", IntStream.rangeClosed(2, 7)
                .mapToObj(index -> index + ". **The deliverable " + index + ".**").toList()) + "\n";
        return Stream.of(
                Arguments.of("### Claim Labels\n\n- OBSERVED: no list\n", 0,
                        "a section without deliverables counts zero"),
                Arguments.of(numberedDeliverables(6), 6, "six deliverables are counted"),
                Arguments.of(numberedDeliverables(7), 7, "seven deliverables are counted"),
                Arguments.of(nested, 7, "deliverables count through deeper subsections"));
    }

    @Test
    @DisplayName("seven deliverables exceed the limit of six")
    void sevenDeliverablesExceedTheLimit() {
        assertTrue(EpicSpec.deliverableCount(numberedDeliverables(7)) > EpicSpec.MAX_DELIVERABLES,
                "seven exceeds the limit of six");
    }

    @Test
    @DisplayName("a hidden character in a section is refused and nothing is written")
    void hiddenCharacterIsRefused() {
        var file = base.resolve("spec.md");
        var sections = Map.of("plan-one", "### Claim Labels\n\n- OBSERVED: bad \u200B text\n");

        var refusal = assertThrows(IllegalArgumentException.class, () -> EpicSpec.write(file, sections),
                "a hidden character is refused");

        assertAll("the hidden-character refusal",
                () -> assertTrue(refusal.getMessage().contains("hidden"), "the refusal names hidden characters"),
                () -> assertFalse(Files.exists(file), "nothing is written to the spec file"));
    }

    @Test
    @DisplayName("an absent spec file reads as no sections")
    void absentSpecReadsEmpty() {
        assertEquals(Map.of(), EpicSpec.read(base.resolve("absent.md")), "an absent file has no sections");
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    @DisplayName("a dangling symlink is a read failure, not an absent specification")
    void danglingSymlinkIsUnreadable() throws Exception {
        var file = base.resolve("spec.md");
        Files.createSymbolicLink(file, base.resolve("missing.md"));

        assertThrows(UncheckedIOException.class, () -> EpicSpec.read(file),
                "a dangling symlink is a read failure");
    }

    @Test
    @DisplayName("a section body may not open a heading of its own or leave a fence open")
    void sectionBoundaryInvariant() {
        assertAll("the section boundary",
                () -> assertFalse(EpicSpec.hasValidBoundary(
                                "### Claim Labels\n\n- OBSERVED: a claim\n\n## injected\n"),
                        "an unfenced level-two heading breaks the boundary"),
                () -> assertFalse(EpicSpec.hasValidBoundary("### Claim Labels\n\n- OBSERVED: a claim\n\n```\n"),
                        "an unterminated code fence breaks the boundary"),
                () -> assertTrue(EpicSpec.hasValidBoundary(
                                "### Claim Labels\n\n- OBSERVED: a claim\n\n```\n## quoted heading\n```\n"),
                        "a heading inside a closed code fence is allowed"));
    }

    @Test
    @DisplayName("a CRLF document parses like its LF twin")
    void crlfTwinParses() {
        var lf = "## plan-one\n\n### Claim Labels\n\n- OBSERVED: a claim\n";
        var crlf = lf.replace("\n", "\r\n");

        assertAll("the CRLF twin",
                () -> assertEquals(EpicSpec.parse(lf), EpicSpec.parse(crlf), "the sections match the LF twin"),
                () -> assertEquals(EpicSpec.claimSectionState(lf.substring(lf.indexOf("###"))),
                        EpicSpec.claimSectionState(crlf.substring(crlf.indexOf("###"))),
                        "the claim state matches the LF twin"));
    }
}
