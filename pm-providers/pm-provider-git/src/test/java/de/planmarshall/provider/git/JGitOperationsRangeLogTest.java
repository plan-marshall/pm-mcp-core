/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Map;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.MergeCommand;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.provider.git.GitOperations.LogRangeInput;
import de.planmarshall.provider.git.GitOperations.LoggedCommit;

/**
 * {@code git.log-range}: the commits ahead of a base that touch a prefix, a merge commit that brings such a change, a head
 * equal to the base, a missing base ref, a path outside every prefix, a glob prefix, the base as a full ref name and as a
 * full commit id, and the ambiguous and unknown refusals.
 * <p>
 * The branch names and the contents are generated; the paths, the prefix and the ref spellings are the fixture's
 * contract (the prefix is the stranded-change guard's, `.marshall/epics/`).
 */
@EnableGeneratorController
@DisplayName("JGitOperations (native git variant): the range log")
class JGitOperationsRangeLogTest extends JGitOperationsFixtures {

    /** The prefix of the stranded-change guard: a specification value, not test data. */
    private static final String PREFIX = ".marshall/epics/";

    /** The length of an abbreviated commit id: a boundary of the identity rule. */
    private static final int ABBREVIATED = 8;

    @Test
    @DisplayName("only the commit that touches the prefix is listed")
    void onlyThePrefixCommit() throws Exception {
        var base = commited(Map.of("seed.txt", text()));
        var touching = commitOn(base, Map.of(PREFIX + "epic.md", text()));
        var untouching = commitOn(touching, Map.of("src/a.txt", text()));

        var result = range(untouching, base, List.of(PREFIX), 10);

        assertAll(result.detail(),
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the range log is read"),
                () -> assertEquals(List.of(touching), ids(result.value()), "only the touching commit is listed"),
                () -> assertEquals(List.of(PREFIX + "epic.md"), result.value().getFirst().changedPaths(),
                        "the commit names the path under the prefix"));
    }

    @Test
    @DisplayName("an empty prefix is refused with the fixed non-blank detail")
    void emptyPrefixIsRefused() throws Exception {
        var base = commited(Map.of("seed.txt", text()));
        var head = commitOn(base, Map.of("src/a.txt", text()));

        var result = range(head, base, List.of(""), 10);
        // "empty path" is the contract: the fixed wording a blank path answers with

        assertAll(
                () -> assertEquals(GitOutcome.PATH_REFUSED, result.outcome(), "the empty prefix is refused"),
                () -> assertEquals("empty path", result.detail(), "the refusal names the empty prefix"));
    }

    @Test
    @DisplayName("a merge commit that brings a change under the prefix is listed")
    void mergeCommit() throws Exception {
        var base = commited(Map.of("seed.txt", text()));
        var touching = commitOn(base, Map.of(PREFIX + "epic.md", text()));
        var merged = merge(base, touching);

        var result = range(merged, base, List.of(PREFIX), 10);

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the merge range log is read"),
                () -> assertEquals(List.of(merged, touching), ids(result.value()),
                        "the merge commit and its side commit are listed"),
                () -> assertTrue(result.value().getFirst().changedPaths().contains(PREFIX + "epic.md"),
                        "the merge names the path it brings"));
    }

    @Test
    @DisplayName("a head equal to the base lists nothing")
    void headEqualsBase() throws Exception {
        var base = commited(Map.of(PREFIX + "epic.md", text()));

        var result = range(base, base, List.of(PREFIX), 10);

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the equal range is read"),
                () -> assertEquals(List.of(), result.value(), "a head equal to the base lists nothing"));
    }

    @Test
    @DisplayName("a missing base ref is an unknown revision, never an empty list")
    void missingBase() throws Exception {
        var head = commited(Map.of(PREFIX + "epic.md", text()));

        var result = range(head, "refs/remotes/origin/" + names.next(), List.of(PREFIX), 10);

        assertEquals(GitOutcome.NOT_FOUND, result.outcome(), "a missing base is an unknown revision");
    }

    @Test
    @DisplayName("a path outside every prefix is not listed")
    void outsidePrefix() throws Exception {
        var base = commited(Map.of("seed.txt", text()));
        var head = commitOn(base, Map.of("src/a.txt", text()));

        var result = range(head, base, List.of(PREFIX), 10);

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the outside range is read"),
                () -> assertEquals(List.of(), result.value(), "a path outside every prefix is not listed"));
    }

    @Test
    @DisplayName("a glob prefix is refused")
    void globPrefix() throws Exception {
        var base = commited(Map.of("seed.txt", text()));
        var head = commitOn(base, Map.of(PREFIX + "epic.md", text()));

        var result = range(head, base, List.of(PREFIX + "*"), 10);

        assertEquals(GitOutcome.PATH_REFUSED, result.outcome(), "a glob prefix is refused");
    }

    @Test
    @DisplayName("the base is a full ref name and a full commit id alike")
    void baseAsRefAndId() throws Exception {
        var base = commited(Map.of("seed.txt", text()));
        var head = commitOn(base, Map.of(PREFIX + "epic.md", text()));

        var byRef = range(head, "refs/heads/" + branch, List.of(PREFIX), 10);
        var byId = range(head, base, List.of(PREFIX), 10);

        assertAll(
                () -> assertEquals(GitOutcome.OK, byRef.outcome(), "the ref-spelled base resolves"),
                () -> assertEquals(byId.value(), byRef.value(), "the ref and the id name the same range"));
    }

    @Test
    @DisplayName("a merge on the base itself is not listed")
    void mergeOfTheBaseSide() throws Exception {
        var base = commited(Map.of("seed.txt", text()));
        var touching = commitOn(base, Map.of(PREFIX + "epic.md", text()));
        var merged = merge(base, touching);

        var result = range(merged, touching, List.of(PREFIX), 10);

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the range from the side commit is read"),
                () -> assertEquals(List.of(merged), ids(result.value()),
                        "only the commit ahead of the named base is listed"));
    }

    @Test
    @DisplayName("the maximum count bounds the list")
    void maximumCount() throws Exception {
        var base = commited(Map.of("seed.txt", text()));
        var first = commitOn(base, Map.of(PREFIX + "one.md", text()));
        var second = commitOn(first, Map.of(PREFIX + "two.md", text()));

        var result = range(second, base, List.of(PREFIX), 1);

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the bounded range is read"),
                () -> assertEquals(List.of(second), ids(result.value()), "the newest commit is the one listed"));
    }

    @Test
    @DisplayName("an ambiguous revision is refused")
    void ambiguousRevision() throws Exception {
        var head = commited(Map.of(PREFIX + "epic.md", text()));
        try (var jgit = Git.open(repo.toFile())) {
            jgit.branchCreate().setName(head).setStartPoint(head).call();
        }

        var result = range(head, head, List.of(PREFIX), 10);

        assertEquals(GitOutcome.AMBIGUOUS, result.outcome(), "an ambiguous revision is refused");
    }

    @Test
    @DisplayName("an unknown head is refused")
    void unknownHead() {
        var result = git.logRange(new LogRangeInput(repo, names.next(), HEAD, List.of(PREFIX), 10));

        assertEquals(GitOutcome.NOT_FOUND, result.outcome(), "an unknown head is an unknown revision");
    }

    @Test
    @DisplayName("an abbreviated head is refused, never widened")
    void abbreviatedHead() {
        var head = git.open(repo).value().head();

        var result = range(head.substring(0, ABBREVIATED), HEAD, List.of(PREFIX), 10);

        assertEquals(GitOutcome.NOT_FOUND, result.outcome(), "an abbreviated id is never widened");
    }

    @Test
    @DisplayName("an empty prefix list is refused")
    void emptyPrefixList() {
        var result = range(HEAD, HEAD, List.of(), 10);

        assertEquals(GitOutcome.PATH_REFUSED, result.outcome(), "a range log without a prefix is refused");
    }

    private GitResult<List<LoggedCommit>> range(String head, String base, List<String> prefixes, int maxCount) {
        return git.logRange(new LogRangeInput(repo, head, base, prefixes, maxCount));
    }

    private static List<String> ids(List<LoggedCommit> commits) {
        return commits.stream().map(entry -> entry.commit().id()).toList();
    }

    /** Writes and deletes the paths and commits them, answering the new head. */
    private String commited(Map<String, String> files) throws Exception {
        for (var entry : files.entrySet()) {
            write(entry.getKey(), entry.getValue());
        }
        return commit(text()).id();
    }

    /** Creates a branch at {@code start} when it does not exist yet, checks it out and commits the files. */
    private String commitOn(String start, Map<String, String> files) throws Exception {
        var target = names.next();
        try (var jgit = Git.open(repo.toFile())) {
            jgit.branchCreate().setName(target).setStartPoint(start).call();
            jgit.checkout().setName(target).call();
        }
        for (var entry : files.entrySet()) {
            write(entry.getKey(), entry.getValue());
        }
        return commit(text()).id();
    }

    /** Merges {@code other} into a branch cut at {@code start}, without a fast-forward. */
    private String merge(String start, String other) throws Exception {
        var target = names.next();
        try (var jgit = Git.open(repo.toFile())) {
            jgit.branchCreate().setName(target).setStartPoint(start).call();
            jgit.checkout().setName(target).call();
            jgit.merge().include(jgit.getRepository().resolve(other))
                    .setFastForward(MergeCommand.FastForwardMode.NO_FF).call();
        }
        return git.open(repo).value().head();
    }
}
