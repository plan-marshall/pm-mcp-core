/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.provider.ci.testing.generators.CiGenerators;
import de.planmarshall.provider.http.Result;

/**
 * The invariants of the value types the new finalize operations answer with. The repository, the numbers and the texts
 * are generated; the closed state and outcome names are the contract's.
 */
@EnableGeneratorController
@DisplayName("The new CI operation values")
class CiOperationValuesTest {

    private static RepositoryRef repository() {
        return CiGenerators.repositoryRefs().next();
    }

    private static int number() {
        return Generators.integers(1, 100_000).next();
    }

    private static String word() {
        return Generators.nonBlankStrings().next();
    }

    @Test
    @DisplayName("a creation carries its branches and refuses a blank one")
    void creationCarriesItsBranches() {
        var repository = repository();
        String head = word();
        String base = word();
        String title = word();
        var creation = new PullRequestCreation(repository, head, base, title, "", true);
        var createdReference = new PullRequestRef(repository, number());

        assertAll("the creation",
                () -> assertEquals(repository, creation.repository(), "the repository is carried"),
                () -> assertTrue(creation.draft(), "the draft flag is carried"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new PullRequestCreation(repository, " ", base, title, "", false),
                        "a blank head branch is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new PullRequestCreation.Created(createdReference, " "),
                        "a created answer needs its URL"));
    }

    @Test
    @DisplayName("a lookup keeps its entries and their states")
    void lookupKeepsItsEntries() {
        var repository = repository();
        var entry = new PullRequestLookup.Entry(new PullRequestRef(repository, number()),
                PullRequest.State.MERGED);

        assertAll("the lookup",
                () -> assertEquals(List.of(entry), new PullRequestLookup(List.of(entry), true).pullRequests(),
                        "the entry is carried"),
                () -> assertTrue(PullRequestLookup.none().complete(), "none found is a complete empty list"),
                () -> assertTrue(PullRequestLookup.none().pullRequests().isEmpty(),
                        "none found is an empty list of entries"));
    }

    @Test
    @DisplayName("a closure carries its comment for every outcome that posted one")
    void closureCarriesItsComment() {
        String id = word();

        assertAll("the closure",
                () -> assertEquals(PullRequestClosure.Outcome.CLOSED, PullRequestClosure.closed(id).outcome(),
                        "the closed outcome is carried"),
                () -> assertEquals(id, PullRequestClosure.closed(id).commentId(), "the comment id is carried"),
                () -> assertEquals(PullRequestClosure.Outcome.ALREADY_CLOSED,
                        PullRequestClosure.alreadyClosed().outcome(), "the already-closed outcome is carried"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new PullRequestClosure(PullRequestClosure.Outcome.CLOSED, null),
                        "a posted comment carries its id"));
    }

    @Test
    @DisplayName("a run cancellation keeps the three lists apart")
    void cancellationKeepsTheThreeLists() {
        var cancelled = new RunCancellation.Run("1", word());
        var finished = new RunCancellation.Run("2", word());
        String uncancelledName = word();
        String cause = word();
        var uncancelled = new RunCancellation.Uncancelled("3", uncancelledName, cause);

        var cancellation = new RunCancellation(List.of(cancelled), List.of(finished), List.of(uncancelled));

        assertAll("the cancellation",
                () -> assertEquals(List.of(cancelled), cancellation.cancelled(), "the cancelled runs are carried"),
                () -> assertEquals(List.of(finished), cancellation.finished(), "the finished runs are carried"),
                () -> assertEquals(List.of(uncancelled), cancellation.uncancelled(), "the uncancelled runs are carried"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new RunCancellation.Uncancelled("4", uncancelledName, " "),
                        "an uncancelled run carries its cause"));
    }

    @Test
    @DisplayName("the unsupported answer is one closed outcome")
    void unsupportedIsOneOutcome() {
        Result<String> unsupported = UnsupportedOperation.of("ci.cancel-run");

        assertAll("the unsupported answer",
                () -> assertEquals(Result.Outcome.UNSUPPORTED, unsupported.outcome(),
                        "the answer is the closed outcome"),
                () -> assertTrue(UnsupportedOperation.isUnsupported(unsupported), "it is recognised as unsupported"),
                () -> assertFalse(UnsupportedOperation.isUnsupported(Result.of(Result.Outcome.FAILED, "x")),
                        "another outcome is not unsupported"),
                () -> assertThrows(IllegalArgumentException.class, () -> UnsupportedOperation.of(" "),
                        "the answer names its operation"));
    }
}
