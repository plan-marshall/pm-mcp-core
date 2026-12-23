/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.spi.ShortLandingGitPort.PrepareRequest;
import de.planmarshall.core.spi.ShortLandingGitPort.Result;
import de.planmarshall.core.spi.ShortLandingGitPort.UnitChange;
import de.planmarshall.core.spi.ShortLandingGitPort.UnitExpectation;

/**
 * The shared values of a short landing (PM-WF-16): the one closed set of failure causes, the removal request with
 * the digest of each stored document, the request of the git half with its explicit unit change, and the path
 * confinement that keeps the git directory outside every change set.
 */
@EnableGeneratorController
@DisplayName("The short landing's shared values")
class ShortLandingValuesTest {

    private static final String DIGEST = "ab".repeat(32);

    private static String name() {
        return Generators.letterStrings(4, 12).next();
    }

    private static PrepareRequest.PrepareRequestBuilder request(ShortLandingKind kind) {
        return PrepareRequest.builder().kind(kind).landing("landing.files").primaryCheckout(Path.of(name()))
                .baseBranch(name()).message(name());
    }

    @Nested
    @DisplayName("the failure causes")
    class Causes {

        @Test
        @DisplayName("the set is the six causes of the hold landing_failed, by their wire names")
        void wireNamesAreTheContract() {
            // the wire names are the contract of State Catalogue, Holds and Their Acts
            assertEquals(List.of("ejected", "closed", "timed_out", "cancelled", "refused_merge", "refused_push"),
                    Arrays.stream(LandingFailureCause.values()).map(LandingFailureCause::wireName).toList(),
                    "the wire names are the closed set");
        }

        @ParameterizedTest
        @EnumSource(LandingFailureCause.class)
        @DisplayName("a wire name reads back as its cause")
        void wireNameReadsBack(LandingFailureCause cause) {
            assertEquals(Optional.of(cause), LandingFailureCause.ofWireName(cause.wireName()),
                    "the wire name names its cause");
        }

        @ParameterizedTest
        @ValueSource(strings = {"merge_refused", "push_refused", ""})
        @DisplayName("a name outside the set, the former spellings included, is no cause")
        void foreignNameIsNoCause(String foreign) {
            assertEquals(Optional.empty(), LandingFailureCause.ofWireName(foreign), "a foreign name is no cause");
        }
    }

    @Nested
    @DisplayName("the removal request")
    class Removal {

        @Test
        @DisplayName("the documents are sorted by path and carry the digest of the stored content")
        void documentsCarryTheirDigest() {
            var first = new RemovalRequest.Document("a/" + name() + ".md", DIGEST);
            var second = new RemovalRequest.Document("b/" + name() + ".md", "cd".repeat(32));

            var removal = new RemovalRequest(List.of(second, first, first));

            assertAll("the removal request",
                    () -> assertEquals(List.of(first, second), removal.documents(), "sorted, each path once"),
                    () -> assertEquals(List.of(first.path(), second.path()), removal.paths(), "the paths come in sorted order"),
                    () -> assertEquals(Map.of(first.path(), DIGEST, second.path(), second.sha256()),
                            removal.digests(), "each path has the digest of its stored copy"),
                    () -> assertEquals(removal.paths(), List.copyOf(removal.digests().keySet()),
                            "the digests keep the order of the paths"),
                    () -> assertFalse(removal.isEmpty(), "a request with documents is not empty"),
                    () -> assertTrue(RemovalRequest.none().isEmpty(), "the empty request removes nothing"));
        }

        @Test
        @DisplayName("one path named with two digests is no request")
        void twoDigestsForOnePathAreRefused() {
            var path = name() + ".md";
            var documents = List.of(new RemovalRequest.Document(path, DIGEST),
                    new RemovalRequest.Document(path, "cd".repeat(32)));

            assertThrows(IllegalArgumentException.class, () -> new RemovalRequest(documents),
                    "two digests for one path are refused");
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", "/absolute.md", "a/../b.md", "a//b.md", "a\\b.md"})
        @DisplayName("a path that is not confined and repository-relative is no document")
        void unconfinedPathIsRefused(String path) {
            assertThrows(IllegalArgumentException.class, () -> new RemovalRequest.Document(path, DIGEST),
                    "an unconfined path is refused");
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "abc", "ABABABABABABABABABABABABABABABABABABABABABABABABABABABABABABABAB"})
        @DisplayName("a digest that is not a lower-case SHA-256 is no document")
        void malformedDigestIsRefused(String digest) {
            var path = name() + ".md";

            assertThrows(IllegalArgumentException.class, () -> new RemovalRequest.Document(path, digest),
                    "a malformed digest is refused");
        }
    }

    @Nested
    @DisplayName("the request of the git half")
    class Prepare {

        @Test
        @DisplayName("the builder builds the value the constructor builds, with the change and the digests")
        void builderBuildsTheConstructorsValue() {
            var path = name() + ".md";
            var checkout = Path.of(name());
            var change = new UnitChange.Write(name());
            var base = name();
            var branch = name();
            var message = name();

            var built = PrepareRequest.builder().kind(ShortLandingKind.UNIT).landing("landing.main")
                    .primaryCheckout(checkout).baseBranch(base).branch(branch).message(message).paths(List.of(path))
                    .unitChange(change).removalDigests(Map.of(path, DIGEST))
                    .unitExpectation(UnitExpectation.holding(DIGEST)).build();

            assertEquals(new PrepareRequest(ShortLandingKind.UNIT, "landing.main", checkout, base, branch, message,
                            List.of(path), change, Map.of(path, DIGEST), new UnitExpectation(DIGEST)), built,
                    "builder and constructor agree");
        }

        @Test
        @DisplayName("an expectation is the digest of the expected bytes, or the absence of the file")
        void expectationIsADigestOrAbsence() {
            assertAll("the unit expectation",
                    () -> assertEquals(new UnitExpectation(null), UnitExpectation.absent(),
                            "absence carries no digest"),
                    () -> assertEquals(DIGEST, UnitExpectation.holding(DIGEST).sha256(),
                            "a held version carries its digest"));
        }

        @Test
        @DisplayName("a unit landing with a path names its change: absence is never a removal")
        void unitWithoutChangeIsRefused() {
            var builder = request(ShortLandingKind.UNIT).paths(List.of(name() + ".pmwf"));

            assertThrows(IllegalArgumentException.class, builder::build, "a unit path needs its change");
        }

        @Test
        @DisplayName("a unit landing accepts each of the two changes, and no change without a path")
        void unitChangesAreAccepted() {
            var path = List.of(name() + ".pmwf");
            var text = name();

            var write = request(ShortLandingKind.UNIT).paths(path).unitChange(new UnitChange.Write(text)).build();
            var remove = request(ShortLandingKind.UNIT).paths(path).unitChange(new UnitChange.Remove()).build();
            var empty = request(ShortLandingKind.UNIT).paths(List.of()).build();

            assertAll("the unit requests",
                    () -> assertEquals(new UnitChange.Write(text), write.unitChange(), "the text to write is carried"),
                    () -> assertEquals(new UnitChange.Remove(), remove.unitChange(), "the removal is carried"),
                    () -> assertEquals(Map.of(), empty.removalDigests(), "absent digests read as none"));
        }

        @Test
        @DisplayName("a removal names the digest of every path, and a setup needs none")
        void removalNeedsEveryDigest() {
            var path = name() + ".md";
            var missing = request(ShortLandingKind.REMOVAL).paths(List.of(path));

            var removal = request(ShortLandingKind.REMOVAL).paths(List.of(path))
                    .removalDigests(Map.of(path, DIGEST)).build();
            var setup = request(ShortLandingKind.SETUP).paths(List.of(".marshall/config/project.json")).build();

            assertAll("the digests of a request",
                    () -> assertThrows(IllegalArgumentException.class, missing::build,
                            "a removal path without a digest is refused"),
                    () -> assertEquals(Map.of(path, DIGEST), removal.removalDigests(), "the digest is carried"),
                    () -> assertEquals(Map.of(), setup.removalDigests(), "a setup carries no digest"));
        }

        @Test
        @DisplayName("a result without kept documents reads an empty list")
        void resultKeepsNothingByDefault() {
            var kept = List.of(name() + ".md");

            var plain = Result.builder().outcome(ShortLandingGitPort.Outcome.LEFT).build();
            var withKept = Result.builder().outcome(ShortLandingGitPort.Outcome.LEFT).kept(kept).build();

            assertAll("the kept documents of a result",
                    () -> assertEquals(List.of(), plain.kept(), "no kept document by default"),
                    () -> assertEquals(kept, withKept.kept(), "the kept documents are named"));
        }
    }

    @Nested
    @DisplayName("the git directory")
    class GitDirectory {

        @ParameterizedTest
        @EnumSource(ShortLandingKind.class)
        @DisplayName("a path with a .git segment is outside the change set of every kind")
        void gitSegmentIsOutsideEveryKind(ShortLandingKind kind) {
            assertAll("the git directory",
                    () -> assertFalse(kind.admits(".git/config"), ".git/config is never admitted"),
                    () -> assertFalse(kind.admits(".GIT/config"), "the spelling does not matter"),
                    () -> assertFalse(kind.admits(".marshall/config/.git/hooks/x"), "nor a nested git directory"));
        }

        @Test
        @DisplayName("a removal still admits a document whose name only starts like the git directory")
        void similarNameIsAdmitted() {
            assertTrue(ShortLandingKind.REMOVAL.admits("doc/.gitignore-notes.md"),
                    "a name that only resembles .git is admitted");
        }
    }
}
