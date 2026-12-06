/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The scope of a finding source and the target of code analysis (PM-IMPL-1).
 */
@EnableGeneratorController
@DisplayName("Finding scope")
class FindingScopeTest {

    // static: its 40-digit length is its role, and the hash is only echoed back by the scope
    private static final String SHA_1 = "%040x".formatted(Generators.longs().next() | 0xaL);
    // static: its 64-digit length is its role, and the hash is only echoed back by the scope
    private static final String SHA_256 = "%064x".formatted(Generators.longs().next() | 0xaL);

    static Stream<String> commitHashes() {
        return Stream.of(SHA_1, SHA_256);
    }

    @Nested
    @DisplayName("accepted")
    class Accepted {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.findings.FindingScopeTest#commitHashes")
        @DisplayName("a commit scope of a 40- or 64-digit commit has no pull-request number")
        void commit(String sha) {
            var scope = FindingScope.commit(sha);

            assertAll(
                    () -> assertEquals(FindingScope.Kind.COMMIT, scope.kind(),
                            "commit scope carries the commit kind"),
                    () -> assertEquals(sha, scope.commitSha(), "commit scope keeps the commit hash"),
                    () -> assertNull(scope.prNumber(), "commit scope has no pull-request number"));
        }

        @Test
        @DisplayName("a pull-request scope carries its number")
        void pullRequest() {
            var prNumber = Generators.integers(1, 99_999).next();
            var scope = FindingScope.pullRequest(SHA_1, prNumber);

            assertAll(
                    () -> assertEquals(FindingScope.Kind.PULL_REQUEST, scope.kind(),
                            "pull-request scope carries its kind"),
                    () -> assertEquals(prNumber, scope.prNumber(),
                            "pull-request scope keeps its number"));
        }

        @Test
        @DisplayName("a pull-request scope accepts the documented minimum number 1")
        void pullRequestMinimumNumber() {
            assertEquals(1, FindingScope.pullRequest(SHA_1, 1).prNumber(),
                    "The minimum pull-request number is 1");
        }

        @ParameterizedTest(name = "{0} is {1} on the wire")
        @CsvSource({"COMMIT, commit", "PULL_REQUEST, pull_request"})
        @DisplayName("the kinds carry their wire names and are found by them")
        void wireNames(FindingScope.Kind kind, String wireName) {
            assertAll(
                    () -> assertEquals(wireName, kind.wireName(), "kind carries its wire name"),
                    () -> assertEquals(Optional.of(kind), FindingScope.Kind.fromWireName(wireName),
                            "kind is found by its wire name"));
        }
    }

    @Nested
    @DisplayName("refusals")
    class Refusals {

        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {"0123456789abcdef", "0123456789abcdef0123456789abcdef012345678",
                "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcde"})
        @DisplayName("a commit of a wrong digest length is refused")
        void wrongLength(String sha) {
            assertThrows(IllegalArgumentException.class, () -> FindingScope.commit(sha),
                    "commit of a wrong digest length is refused");
        }

        @Test
        @DisplayName("a commit in upper-case hexadecimal digits is refused")
        void upperCase() {
            var upper = SHA_1.toUpperCase();

            assertThrows(IllegalArgumentException.class, () -> FindingScope.commit(upper),
                    "upper-case commit hash is refused");
        }

        @Test
        @DisplayName("a pull-request scope without its number is refused")
        void missingPrNumber() {
            assertThrows(IllegalArgumentException.class,
                    () -> new FindingScope(FindingScope.Kind.PULL_REQUEST, SHA_1, null),
                    "pull-request scope without a number is refused");
        }

        @Test
        @DisplayName("a commit scope with a pull-request number is refused")
        void extraPrNumber() {
            var prNumber = Generators.integers(1, 9_999).next();

            assertThrows(IllegalArgumentException.class,
                    () -> new FindingScope(FindingScope.Kind.COMMIT, SHA_1, prNumber),
                    "commit scope with a number is refused");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(ints = {0, -1})
        @DisplayName("a pull-request number below 1 is refused")
        void prNumberBelowOne(int prNumber) {
            assertThrows(IllegalArgumentException.class, () -> FindingScope.pullRequest(SHA_1, prNumber),
                    "pull-request number below 1 is refused");
        }

        @Test
        @DisplayName("a missing kind or commit is refused")
        void missingMembers() {
            assertAll(
                    () -> assertThrows(NullPointerException.class,
                            () -> new FindingScope(null, SHA_1, null), "scope without a kind is refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> FindingScope.commit(null), "commit without a hash is refused"));
        }
    }
}
