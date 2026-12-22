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
import java.util.List;
import java.util.Map;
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

    @Test
    @DisplayName("an acceptance covers exactly its own path and its own diff digest")
    void acceptanceCoversExactlyItsPathAndDiff() {
        var first = ".github/workflows/ci.yml";
        var second = ".claude/settings.json";
        var digest = Generators.letterStrings(8, 24).next();
        var otherDigest = digest + "-other";
        var diffs = Map.of(first, digest, second, digest);

        var samePathAccepted = ProtectedDiffAcceptance.unacceptedDiffs(List.of(first), diffs,
                List.of(new ProtectedDiffAcceptance(first, digest)), ProtectedPaths.MatchInputs.none());
        var otherPathSameDigest = ProtectedDiffAcceptance.unacceptedDiffs(List.of(first), diffs,
                List.of(new ProtectedDiffAcceptance(second, digest)), ProtectedPaths.MatchInputs.none());
        var oneOfTwoAccepted = ProtectedDiffAcceptance.unacceptedDiffs(List.of(first, second), diffs,
                List.of(new ProtectedDiffAcceptance(first, digest)), ProtectedPaths.MatchInputs.none());
        var otherDigestAccepted = ProtectedDiffAcceptance.unacceptedDiffs(List.of(first), diffs,
                List.of(new ProtectedDiffAcceptance(first, otherDigest)), ProtectedPaths.MatchInputs.none());
        var withoutDiff = ProtectedDiffAcceptance.unacceptedDiffs(List.of(first, "README.md"), Map.of(),
                List.of(new ProtectedDiffAcceptance(first, digest)), ProtectedPaths.MatchInputs.none());

        assertAll("The exact-diff comparison",
                () -> assertEquals(Map.of(), samePathAccepted, "the accepted diff of the path is covered"),
                () -> assertEquals(Map.of(first, digest), otherPathSameDigest,
                        "another path's acceptance does not cover it"),
                () -> assertEquals(Map.of(second, digest), oneOfTwoAccepted,
                        "the unaccepted second path still breaches"),
                () -> assertEquals(Map.of(first, digest), otherDigestAccepted,
                        "another diff digest of the path asks again"),
                () -> assertEquals(Map.of(first, ""), withoutDiff,
                        "a protected path without a diff fails closed"));
    }
}
