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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The key of the findings registry over the store's source vocabulary (PM-IMPL-1).
 */
@EnableGeneratorController
@DisplayName("Finding source key")
class FindingSourceKeyTest {

    // static: the "p" prefix keeps it apart from OTHER_PROVIDER whatever the seed draws
    private static final String PROVIDER = "p" + CoreGenerators.lowerCaseWords(3, 10).next();
    // static: the "q" prefix keeps it apart from PROVIDER whatever the seed draws
    private static final String OTHER_PROVIDER = "q" + CoreGenerators.lowerCaseWords(3, 10).next();

    @Nested
    @DisplayName("accepted")
    class Accepted {

        @Test
        @DisplayName("a review key takes any provider id, because only an analysis provider has a waiver key of its own")
        void reviewKeyWithTheNameOfASource() {
            var name = FindingSourceKind.REVIEW.wireName();

            assertEquals(name, FindingSourceKey.review(name).provider(), "the review key keeps the provider id");
        }

        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {"a", "ab", "abc", "analysis-provider", "a1-b2", "trailing-"})
        @DisplayName("an analysis key carries a provider id of the pattern")
        void analysisKey(String provider) {
            var key = FindingSourceKey.analysis(provider);

            assertAll(
                    () -> assertEquals(FindingSourceKind.ANALYSIS, key.kind(),
                            "analysis key carries the analysis kind"),
                    () -> assertEquals(provider, key.provider(), "analysis key keeps its provider id"),
                    () -> assertTrue(FindingSourceKey.isProviderId(provider),
                            "provider id matches the pattern"));
        }

        @Test
        @DisplayName("a review key carries the provider id of its forge")
        void reviewKey() {
            var key = FindingSourceKey.review(PROVIDER);

            assertAll(
                    () -> assertEquals(FindingSourceKind.REVIEW, key.kind(), "review key carries the review kind"),
                    () -> assertEquals(PROVIDER, key.provider(), "review key keeps its provider id"),
                    () -> assertNotEquals(key, FindingSourceKey.review(OTHER_PROVIDER),
                            "review keys of two forges differ"),
                    () -> assertNotEquals(key, FindingSourceKey.analysis(PROVIDER),
                            "a review key is no analysis key"));
        }

        @Test
        @DisplayName("the kinds that carry a provider are analysis and review alone")
        void kindsThatCarryAProvider() {
            var carrying = Arrays.stream(FindingSourceKind.values()).filter(FindingSourceKind::carriesProvider)
                    .toList();

            assertEquals(List.of(FindingSourceKind.ANALYSIS, FindingSourceKind.REVIEW), carrying,
                    "only analysis and review carry a provider");
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = FindingSourceKind.class, mode = EnumSource.Mode.EXCLUDE, names = {"ANALYSIS", "REVIEW"})
        @DisplayName("a key of every other kind has no provider")
        void otherKind(FindingSourceKind kind) {
            assertEquals(new FindingSourceKey(kind, null), FindingSourceKey.of(kind),
                    "key of another kind has no provider");
        }

        @Test
        @DisplayName("valid keys are equal by value")
        void equalByValue() {
            assertAll(
                    () -> assertEquals(FindingSourceKey.analysis(PROVIDER),
                            new FindingSourceKey(FindingSourceKind.ANALYSIS, PROVIDER),
                            "keys with the same content are equal"),
                    () -> assertEquals(FindingSourceKey.analysis(PROVIDER).hashCode(),
                            FindingSourceKey.analysis(PROVIDER).hashCode(), "equal keys share their hash code"),
                    () -> assertNotEquals(FindingSourceKey.analysis(PROVIDER),
                            FindingSourceKey.analysis(OTHER_PROVIDER), "keys of different providers differ"),
                    () -> assertEquals(FindingSourceKey.of(FindingSourceKind.QGATE),
                            FindingSourceKey.of(FindingSourceKind.QGATE), "qgate keys of the same kind are equal"),
                    () -> assertNotEquals(FindingSourceKey.of(FindingSourceKind.QGATE),
                            FindingSourceKey.of(FindingSourceKind.CI), "qgate and ci keys differ"));
        }
    }

    @Nested
    @DisplayName("refusals")
    class Refusals {

        @Test
        @DisplayName("an analysis key without a provider is refused")
        void analysisWithoutProvider() {
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> FindingSourceKey.of(FindingSourceKind.ANALYSIS),
                            "analysis key without a provider is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> FindingSourceKey.analysis(null),
                            "analysis key with a null provider is refused"));
        }

        @ParameterizedTest
        @EnumSource(FindingSourceKind.class)
        @DisplayName("an analysis key with the name of a finding source is refused")
        void analysisUnderTheNameOfASource(FindingSourceKind named) {
            var provider = named.wireName();

            assertThrows(IllegalArgumentException.class, () -> FindingSourceKey.analysis(provider),
                    "the name of a finding source is no provider");
        }

        @Test
        @DisplayName("a review key without a provider is refused")
        void reviewWithoutProvider() {
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> FindingSourceKey.of(FindingSourceKind.REVIEW),
                            "review key without a provider is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> FindingSourceKey.review(null),
                            "review key with a null provider is refused"));
        }

        @ParameterizedTest(name = "\"{0}\"")
        // the wire names of the two forge-specific review sources that the one source review replaced
        @ValueSource(strings = {"github_pr", "gitlab_mr", "GITHUB_PR", "GITLAB_MR"})
        @DisplayName("the old names of the review sources are no source kind")
        void oldReviewSourceNamesAreGone(String name) {
            assertAll(
                    () -> assertTrue(FindingSourceKind.fromWireName(name).isEmpty(),
                            "the old name is no wire name any more"),
                    () -> assertTrue(Arrays.stream(FindingSourceKind.values())
                                    .noneMatch(kind -> kind.name().equals(name)),
                            "the old name is no constant any more"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = FindingSourceKind.class, mode = EnumSource.Mode.EXCLUDE, names = {"ANALYSIS", "REVIEW"})
        @DisplayName("a key of another kind with a provider is refused")
        void otherKindWithProvider(FindingSourceKind kind) {
            assertThrows(IllegalArgumentException.class, () -> new FindingSourceKey(kind, PROVIDER),
                    "other kind with a provider is refused");
        }

        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {"", "1abc", "0x9", "Upper", "-leading", "with space", "under_score"})
        @DisplayName("a provider outside the pattern is refused")
        void providerPattern(String provider) {
            assertAll(
                    () -> assertFalse(FindingSourceKey.isProviderId(provider),
                            "provider outside the id pattern is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> FindingSourceKey.analysis(provider),
                            "analysis key of an invalid provider is refused"));
        }

        @Test
        @DisplayName("a provider of 33 characters is refused, one of 32 accepted")
        void providerLength() {
            var longest = "a".repeat(32);
            var tooLong = "a".repeat(33);

            assertAll(
                    () -> assertTrue(FindingSourceKey.isProviderId(longest),
                            "32-character provider id is accepted"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> FindingSourceKey.analysis(tooLong),
                            "33-character provider id is refused"));
        }

        @Test
        @DisplayName("a key without a kind is refused")
        void missingKind() {
            assertThrows(NullPointerException.class, () -> new FindingSourceKey(null, null),
                    "key without a kind is refused");
        }
    }

    @Nested
    @DisplayName("source kinds")
    class SourceKinds {

        @Test
        @DisplayName("the source vocabulary is the ten wire names of the store, each found by its name")
        void wireNames() {
            var expected = new String[]{"analysis", "review", "ci", "self_review", "arch_gate",
                    "compiler", "qgate", "security_audit", "code_review", "mutation"};

            var actual = Arrays.stream(FindingSourceKind.values()).map(FindingSourceKind::wireName)
                    .toArray(String[]::new);

            assertAll(
                    () -> assertEquals(Arrays.asList(expected), Arrays.asList(actual),
                            "wire names are the ten source kinds"),
                    () -> assertTrue(Arrays.stream(FindingSourceKind.values()).allMatch(
                                    kind -> FindingSourceKind.fromWireName(kind.wireName()).equals(Optional.of(kind))),
                            "every source kind round-trips its wire name"),
                    () -> assertEquals(Optional.empty(), FindingSourceKind.fromWireName("unknown"),
                            "unknown wire name answers empty"));
        }

        // The wire names are contract literals: the three sources the specification removed.
        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {"dependency_delta", "fix_proof", "added_lines"})
        @DisplayName("the removed pre-merge wire names answer empty")
        void removedWireNames(String wireName) {
            assertEquals(Optional.empty(), FindingSourceKind.fromWireName(wireName),
                    "removed source wire name answers empty");
        }
    }
}
