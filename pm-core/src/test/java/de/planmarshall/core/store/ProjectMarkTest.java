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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The value of a project's identity mark (Provenance item 1): two letters, one of the ten closed identity colours and
 * an optional glyph name of the closed 24. The wire-name lists are the specification's contract.
 */
@DisplayName("Project mark")
class ProjectMarkTest {

    static Stream<String> invalidLetters() {
        return Stream.of("", "C", "CRR", "cR", "Cr", "C-", "-C", "C_", "CC ", "1C", "C", "c2");
    }

    static Stream<String> acceptedLetters() {
        return Stream.of("CR", "C2", "A0", "ZZ", "PM");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("acceptedLetters")
    @DisplayName("accepts a pair of an upper-case letter and an upper-case letter or digit")
    void acceptsLetters(String letters) {
        var mark = new ProjectMark(letters, IdentityColour.INDIGO, null);

        assertEquals(letters, mark.letters(), "The accepted pair should be kept");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidLetters")
    @DisplayName("refuses a pair outside two upper-case characters")
    void refusesLetters(String letters) {
        assertThrows(IllegalArgumentException.class,
                () -> new ProjectMark(letters, IdentityColour.INDIGO, null),
                "A pair outside the grammar should be refused");
    }

    @Test
    @DisplayName("refuses a missing colour and accepts a mark with or without a glyph")
    void colourAndGlyph() {
        var plain = new ProjectMark("CR", IdentityColour.PLUM, null);
        var withGlyph = new ProjectMark("CR", IdentityColour.PLUM, IdentityGlyph.ANCHOR);

        assertAll("the colour and the optional glyph",
                () -> assertEquals(IdentityColour.PLUM, plain.colour(), "The colour should be kept"),
                () -> assertNull(plain.glyph(), "An absent glyph should read as null"),
                () -> assertEquals(IdentityGlyph.ANCHOR, withGlyph.glyph(), "The glyph should be kept"),
                () -> assertThrows(NullPointerException.class, () -> new ProjectMark("CR", null, null),
                        "A missing colour should be refused"));
    }

    @Test
    @DisplayName("the ten identity colours are the closed wire list and nothing else")
    void closedColourList() {
        var actual = Arrays.stream(IdentityColour.values()).map(IdentityColour::wireName).toList();
        // The contract: the ten identity colours of Store Schemas § Project Enrolment Store, in its order
        // (doc/specification/store-schemas/11-enrolment-store.adoc, the bullet of letters, colour and glyph).
        var specified = List.of("indigo", "ocean", "lagoon", "pine", "moss", "ochre", "rust", "brick", "plum",
                "slate");

        assertAll("the closed colour set",
                () -> assertEquals(specified, actual, "The colours should equal the contract list"),
                () -> assertTrue(IdentityColour.fromWireName("teal").isEmpty(),
                        "An undeclared colour should not be found"),
                () -> assertEquals(IdentityColour.OCHRE, IdentityColour.fromWireName("ochre").orElseThrow(),
                        "A declared colour should be found by its wire name"));
    }

    @Test
    @DisplayName("the 24 glyph names are the closed wire list and nothing else")
    void closedGlyphList() {
        var actual = Arrays.stream(IdentityGlyph.values()).map(IdentityGlyph::wireName).toList();
        // The contract: the 24 glyph names of the same bullet of the enrolment store, in its order. They are the
        // glyphs the clients draw: pm-mcp-clients, doc/design/web-app/components-identity.adoc § The Glyph Set.
        var drawn = List.of("anchor", "bolt", "bridge", "cloud", "compass", "cup", "drop", "feather", "fish", "flame",
                "gem", "key", "kite", "lantern", "leaf", "moon", "mountain", "planet", "rocket", "shell", "spark",
                "sprout", "tree", "wave");

        assertAll("the closed glyph set",
                () -> assertEquals(drawn, actual, "The glyphs should be the ones the clients draw"),
                () -> assertTrue(IdentityGlyph.fromWireName("comet").isEmpty(),
                        "An undeclared glyph should not be found"),
                () -> assertEquals(IdentityGlyph.ROCKET, IdentityGlyph.fromWireName("rocket").orElseThrow(),
                        "A declared glyph should be found by its wire name"));
    }
}
