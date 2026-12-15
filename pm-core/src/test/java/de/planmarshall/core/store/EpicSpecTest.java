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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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

    @Test
    @DisplayName("each claim section parses to its own state")
    void claimSectionStates() {
        assertAll("the four states",
                () -> assertEquals(ClaimSectionState.ABSENT,
                        EpicSpec.claimSectionState("### Deliverables\n\n1. the first deliverable\n"),
                        "no claim section is absent"),
                () -> assertEquals(ClaimSectionState.EMPTY,
                        EpicSpec.claimSectionState("### Claim Labels\n\n   \n"),
                        "a blank claim section is empty"),
                () -> assertEquals(ClaimSectionState.UNREADABLE,
                        EpicSpec.claimSectionState("### Claim Labels\n\nprose where a list belongs\n"),
                        "prose where a list belongs is unreadable"),
                () -> assertEquals(ClaimSectionState.UNREADABLE,
                        EpicSpec.claimSectionState("### Claim Labels\n\n| label | text |\n| --- | --- |\n"),
                        "a table is unreadable"),
                () -> assertEquals(ClaimSectionState.UNREADABLE,
                        EpicSpec.claimSectionState("### claim labels\n\n- OBSERVED: the case differs\n"),
                        "a case-only heading variant is unreadable"),
                () -> assertEquals(ClaimSectionState.PARSED,
                        EpicSpec.claimSectionState("### Claim Labels\n\n- OBSERVED: a claim\n- HYPOTHESIS: another\n"),
                        "a bullet list is parsed"));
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

    @Test
    @DisplayName("the deliverable count reads the numbered deliverables")
    void deliverableCount() {
        var six = "### Deliverables\n\n" + String.join("\n", IntStream.rangeClosed(1, 6)
                .mapToObj(index -> index + ". **The deliverable " + index + ".**").toList()) + "\n";
        var seven = six + "7. **The deliverable seven.**\n";

        assertAll("the deliverable count",
                () -> assertEquals(0, EpicSpec.deliverableCount("### Claim Labels\n\n- OBSERVED: no list\n"),
                        "a section without deliverables counts zero"),
                () -> assertEquals(6, EpicSpec.deliverableCount(six), "six deliverables are counted"),
                () -> assertEquals(7, EpicSpec.deliverableCount(seven), "seven deliverables are counted"),
                () -> assertTrue(EpicSpec.deliverableCount(seven) > EpicSpec.MAX_DELIVERABLES,
                        "seven exceeds the limit of six"));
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
