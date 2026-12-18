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

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.provider.ci.testing.generators.CiGenerators;
import de.planmarshall.provider.http.PagedResult;
import de.planmarshall.provider.http.Response;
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

        String reasonWord = word();
        String reason = reasonWord + " " + word();
        String unrelatedMarkedBody = PullRequestClosure.CLOSE_MARKER + "\n" + word() + " " + reasonWord;

        assertAll("the closure",
                () -> assertEquals(PullRequestClosure.Outcome.CLOSED, PullRequestClosure.closed(id).outcome(),
                        "the closed outcome is carried"),
                () -> assertEquals(id, PullRequestClosure.closed(id).commentId(), "the comment id is carried"),
                () -> assertEquals(PullRequestClosure.Outcome.ALREADY_CLOSED,
                        PullRequestClosure.alreadyClosed().outcome(), "the already-closed outcome is carried"),
                () -> assertEquals(PullRequestClosure.Outcome.COMMENT_POSTED_CLOSE_FAILED,
                        PullRequestClosure.commentPostedCloseFailed(id).outcome(),
                        "the close-failed posted outcome is carried"),
                () -> assertTrue(PullRequestClosure.matchesCloseReason(
                                PullRequestClosure.markedReason(reason), reason),
                        "marked reason matches its own text"),
                () -> assertFalse(PullRequestClosure.matchesCloseReason(unrelatedMarkedBody, reasonWord),
                        "unrelated marked comment does not match substring"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new PullRequestClosure(PullRequestClosure.Outcome.CLOSED, null),
                        "a posted comment carries its id"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new PullRequestClosure(PullRequestClosure.Outcome.COMMENT_POSTED_CLOSE_FAILED, null),
                        "a close-failed posted comment carries its id"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> PullRequestClosure.commentPostedCloseFailed(" "),
                        "a blank comment id is always refused"));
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
    @DisplayName("the granted target is one organisation or one repository")
    void grantedTargetIsTyped() {
        var repository = repository();
        String organisation = Generators.letterStrings(4, 12).next();

        assertAll("the granted target",
                () -> assertEquals(organisation,
                        ((GrantedTarget.Organisation) GrantedTarget.organisation(organisation)).name(),
                        "an organisation target carries its name"),
                () -> assertEquals(repository,
                        ((GrantedTarget.Repository) GrantedTarget.repository(repository)).repository(),
                        "a repository target carries the repository"),
                () -> assertThrows(IllegalArgumentException.class, () -> GrantedTarget.organisation("../x"),
                        "a traversal name is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> GrantedTarget.organisation(" "),
                        "a blank organisation name is refused"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"../secret", "/etc/passwd", "src//a.txt", "src/./a.txt"})
    @DisplayName("a repository file refuses a path outside the repository")
    void repositoryFileRefusesForeignPaths(String path) {
        assertTrue(RepositoryFile.pathRefusal(path).isPresent(), "a foreign path is refused");
    }

    @Test
    @DisplayName("a repository file accepts a plain path and names its own")
    void repositoryFileAcceptsAPlainPath() {
        var unnamedPath = RepositoryFile.builder().path(" ").ref("main").objectId("x").content("")
                .completeness(CheckRuns.Completeness.COMPLETE);

        assertAll("the plain path",
                () -> assertTrue(RepositoryFile.pathRefusal("src/a.txt").isEmpty(), "a plain path is accepted"),
                () -> assertThrows(IllegalArgumentException.class, unnamedPath::build,
                        "a repository file names its path"));
    }

    @Test
    @DisplayName("a code-search match names its path")
    void codeSearchMatchNamesItsPath() {
        var repository = repository();
        String path = Generators.letterStrings(4, 12).next();

        assertAll("the code-search match",
                () -> assertEquals(path, new CodeSearchMatch(repository, path, "").path(),
                        "the match carries its path"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new CodeSearchMatch(repository, " ", "excerpt"), "a blank path is refused"));
    }

    @Test
    @DisplayName("a repository file decodes the forge's base64 content")
    void repositoryFileDecodes() {
        String path = Generators.letterStrings(4, 12).next();
        String ref = Generators.letterStrings(4, 12).next();
        String objectId = Generators.letterStrings(8, 20).next();

        var read = RepositoryFile.read(path, ref, objectId, "base64", "aGVsbG8=\n");

        assertAll("the decoded file",
                () -> assertTrue(read.isOk(), "a base64 answer is a value"),
                () -> assertTrue(read.complete(), "a decoded file result is complete"),
                () -> assertEquals("hello", read.value().content(), "the base64 content is decoded"),
                () -> assertEquals(path, read.value().path(), "the path the read addressed is carried"),
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, read.value().completeness(),
                        "a file the forge returned inline is complete"),
                () -> assertEquals(Optional.empty(), RepositoryFile.readRefusal(path, ref),
                        "a plain path and a ref are accepted"));
    }

    @Test
    @DisplayName("a repository file without inline content is provider_result_cap")
    void repositoryFileWithoutInlineContent() {
        var read = RepositoryFile.read("big.bin", "main", "abc", "none", "");

        assertAll("the file without content",
                () -> assertTrue(read.isOk(), "a file beyond the inline limit is a value"),
                () -> assertFalse(read.complete(), "an unencoded file result is incomplete"),
                () -> assertEquals(CheckRuns.Completeness.PROVIDER_RESULT_CAP, read.value().completeness(),
                        "a file without inline content is provider_result_cap"),
                () -> assertTrue(read.value().content().isEmpty(), "no content is claimed for it"));
    }

    @Test
    @DisplayName("a repository file refuses an answer without a member or a base64 content")
    void repositoryFileRefusesABrokenAnswer() {
        assertAll("the broken answers",
                () -> assertEquals(Result.Outcome.FAILED,
                        RepositoryFile.read("a.txt", "main", null, "base64", "aGVsbG8=").outcome(),
                        "an answer without an identity is a failure"),
                () -> assertEquals(Result.Outcome.FAILED,
                        RepositoryFile.read("a.txt", "main", "abc", "base64", "a").outcome(),
                        "a content that is no base64 is a failure"),
                () -> assertEquals(Optional.of("the ref is never blank"), RepositoryFile.readRefusal("a.txt", " "),
                        "a blank ref is refused before sending"));
    }

    @Test
    @DisplayName("a label list is read from a paged answer with its completeness")
    void labelsAreReadFromThePages() {
        var complete = RepositoryLabels.read(pages(true, "[{\"name\":\"bug\"},{\"name\":\"docs\"}]"));
        var cut = RepositoryLabels.read(pages(false, "[{\"name\":\"bug\"}]"));

        assertAll("the label reads",
                () -> assertEquals(List.of("bug", "docs"), complete.value().labels(),
                        "the label names are read in order"),
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, complete.value().completeness(),
                        "a whole page of labels is complete"),
                () -> assertEquals(CheckRuns.Completeness.PAGE_CAP, cut.value().completeness(),
                        "a cut page of labels is page_cap"));
    }

    @Test
    @DisplayName("a label list refuses a broken page and a label without a name")
    void labelsRefuseABrokenPage() {
        assertAll("the broken label pages",
                () -> assertEquals(Result.Outcome.FAILED, RepositoryLabels.read(pages(true, "{}")).outcome(),
                        "a page that is no array is a failure"),
                () -> assertEquals(Result.Outcome.FAILED,
                        RepositoryLabels.read(pages(true, "[{\"color\":\"#fff\"}]")).outcome(),
                        "a label without a name is a failure"),
                () -> assertEquals(Result.Outcome.FAILED, RepositoryLabels.read(failedPage()).outcome(),
                        "a failed page read is its own outcome"));
    }

    /** @return a paged answer of one page, complete or cut */
    private static PagedResult pages(boolean complete, String body) {
        return new PagedResult(List.of(body), complete, okResponse(body));
    }

    private static PagedResult failedPage() {
        return new PagedResult(List.of(), false,
                new Response(Response.Outcome.HTTP_ERROR, 500, "", null, null, null, "HTTP 500"));
    }

    private static Response okResponse(String body) {
        return new Response(Response.Outcome.OK, 200, body, null, null, null, "");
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
