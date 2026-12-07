/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The supported-version range of a harness CLI (PM-CLIENT-5, Update Evidence): the comparators, the versions they admit,
 * the empty and contradictory ranges they refuse, and the {@value #MAX_RANGE}-character bound of a range. The version
 * strings are the contract literals of the wire format.
 */
@DisplayName("The supported version range")
class SupportedVersionsTest {

    /** The bound PLAN-V2-270 D1(d) set on a range; the range strings below are the contract. */
    private static final int MAX_RANGE = 64;

    private static final String DOCUMENT = "profile";

    private static final String POINTER = "/headless/supported_versions";

    @Test
    @DisplayName("a two-comparator range admits its versions and refuses the ones outside")
    void containsTheVersionsInTheRange() {
        var range = SupportedVersions.parse(">=2.1.0 <3.0.0", DOCUMENT, POINTER);

        assertAll(
                () -> assertTrue(range.contains("2.1.0"), "The lower bound is inside"),
                () -> assertTrue(range.contains("2.9.9"), "A version between the bounds is inside"),
                () -> assertTrue(range.contains("2.5.0-rc1"), "A suffixed version inside the bounds is inside"),
                () -> assertFalse(range.contains("2.0.9"), "A version below the lower bound is outside"),
                () -> assertFalse(range.contains("3.0.0"), "The excluded upper bound is outside"));
    }

    @Test
    @DisplayName("an exact comparator admits only its version")
    void exactComparatorAdmitsOneVersion() {
        var range = SupportedVersions.parse("=2.1.0", DOCUMENT, POINTER);

        assertAll(
                () -> assertTrue(range.contains("2.1.0"), "The named version is inside"),
                () -> assertFalse(range.contains("2.1.1"), "Another version is outside"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "2.1", ">=2.1.0 <2.1.0", ">3.0.0 <2.0.0", ">=2.0.0\t<3.0.0", "2.0.0 x"})
    @DisplayName("an empty, malformed or contradictory range is refused")
    void refusesAnInvalidRange(String range) {
        assertThrows(ProfileRefusal.class, () -> SupportedVersions.parse(range, DOCUMENT, POINTER),
                "An unusable range is refused before a run");
    }

    @Test
    @DisplayName("a range at the bound is accepted and one character more is refused")
    void theLengthBoundIsPinned() {
        var atBound = ">=1.0.0-" + "a".repeat(MAX_RANGE - 8);
        var overBound = atBound + "a";

        assertAll(
                () -> assertTrue(atBound.length() <= MAX_RANGE, "The control range names the bound"),
                () -> assertTrue(overBound.length() > MAX_RANGE, "The refused range exceeds the bound"),
                () -> SupportedVersions.parse(atBound, DOCUMENT, POINTER),
                () -> assertThrows(ProfileRefusal.class,
                        () -> SupportedVersions.parse(overBound, DOCUMENT, POINTER),
                        "A range over the profile's bound is refused"));
    }
}
