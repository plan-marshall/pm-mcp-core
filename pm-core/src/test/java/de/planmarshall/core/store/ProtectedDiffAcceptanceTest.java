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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The value the footprint check compares an accepted protected diff with: a path plus the digest of exactly that
 * accepted diff.
 */
@EnableGeneratorController
@DisplayName("ProtectedDiffAcceptance")
class ProtectedDiffAcceptanceTest {

    @Test
    @DisplayName("the acceptance keeps its path and diff digest")
    void keepsPathAndDigest() {
        var path = Generators.letterStrings(3, 20).next();
        var digest = Generators.letterStrings(8, 24).next();

        var acceptance = new ProtectedDiffAcceptance(path, digest);

        assertAll("The acceptance value",
                () -> assertEquals(path, acceptance.path(), "the path is kept by the acceptance"),
                () -> assertEquals(digest, acceptance.diffDigest(), "the diff digest is kept by the acceptance"));
    }

    @Test
    @DisplayName("two acceptances are equal only for the same path and diff digest")
    void equalityBoundsTheAcceptedDiff() {
        var path = Generators.letterStrings(3, 20).next();
        var digest = Generators.letterStrings(8, 24).next();
        var otherDigest = digest + "-changed";
        var same = new ProtectedDiffAcceptance(path, digest);

        assertAll("The acceptance equality",
                () -> assertEquals(same, new ProtectedDiffAcceptance(path, digest),
                        "the same path and digest are equal"),
                () -> assertEquals(same.hashCode(), new ProtectedDiffAcceptance(path, digest).hashCode(),
                        "the equal acceptances share their hash code"),
                () -> assertNotEquals(same, new ProtectedDiffAcceptance(path, otherDigest),
                        "a different diff digest is not accepted by it"));
    }

    @Test
    @DisplayName("a blank path or digest and a null component are refused")
    void refusesIncompleteAcceptance() {
        var value = Generators.letterStrings(3, 12).next();

        assertAll("Acceptance invariants",
                () -> assertThrows(IllegalArgumentException.class, () -> new ProtectedDiffAcceptance(" ", value),
                        "a blank path is refused by the value"),
                () -> assertThrows(IllegalArgumentException.class, () -> new ProtectedDiffAcceptance(value, " "),
                        "a blank digest is refused by the value"),
                () -> assertThrows(NullPointerException.class, () -> new ProtectedDiffAcceptance(null, value),
                        "an absent path is refused by the value"),
                () -> assertThrows(NullPointerException.class, () -> new ProtectedDiffAcceptance(value, null),
                        "an absent digest is refused by the value"));
    }
}
