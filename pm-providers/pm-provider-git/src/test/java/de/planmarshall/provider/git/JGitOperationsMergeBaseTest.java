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

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.TreeFormatter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.provider.git.testing.generators.GitGenerators;

/**
 * {@code git.merge-base} on an initialised repository: a linear fork, a diverged pair, a revision that is its own merge
 * base, two unrelated histories ({@code NO_COMMON_ANCESTOR}), a criss-cross history with the stated deterministic base,
 * a full {@code refs/...} name, and the abbreviated, ambiguous and unknown revision refusals.
 * <p>
 * The criss-cross fixture inserts commits directly through {@link CommitBuilder}, because the contract's own commit
 * cannot build two merges with the same parent pair; the commit times are the fixture's contract, not test data.
 */
@EnableGeneratorController
@DisplayName("JGitOperations (native git variant): the merge base")
class JGitOperationsMergeBaseTest extends JGitOperationsFixtures {

    /** The length of an abbreviated commit id: a boundary of the identity rule. */
    private static final int ABBREVIATED = 8;

    /** The commit times of the criss-cross fixture, in milliseconds; {@code y1} is newer than {@code x1}. */
    private static final long X1_TIME = 1_700_000_000_000L;
    private static final long Y1_TIME = 1_700_000_100_000L;
    private static final long M1_TIME = 1_700_000_200_000L;
    private static final long M2_TIME = 1_700_000_300_000L;

    /** The equal commit time of the tie-break fixture. */
    private static final long SAME_TIME = 1_700_000_500_000L;

    @Test
    @DisplayName("a linear fork answers the common ancestor")
    void linearFork() throws Exception {
        var ancestor = git.open(repo).value().head();
        var left = commitOnBranch(names.next(), 1);
        var right = commitOnBranch(branch, 1);

        var result = git.mergeBase(new GitOperations.MergeBaseInput(repo, left, right));

        assertAll(result.detail(),
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the two branches share their ancestor"),
                () -> assertEquals(ancestor, result.value(), "the merge base is the common ancestor"));
    }

    @Test
    @DisplayName("two diverged branches answer the last common commit")
    void divergedPair() throws Exception {
        var ancestor = git.open(repo).value().head();
        var left = commitOnBranch(names.next(), 2);
        var right = commitOnBranch(branch, 2);

        assertEquals(ancestor, git.mergeBase(new GitOperations.MergeBaseInput(repo, left, right)).value(),
                "the merge base is the last common commit");
    }

    @Test
    @DisplayName("a revision that is its own merge base answers itself")
    void revisionIsItsOwnBase() {
        var head = git.open(repo).value().head();

        assertEquals(head, git.mergeBase(new GitOperations.MergeBaseInput(repo, HEAD, HEAD)).value(),
                "a revision against itself is its own base");
    }

    @Test
    @DisplayName("two unrelated histories are no common ancestor")
    void unrelatedHistories() throws Exception {
        var root = insertRootCommit();
        var head = git.open(repo).value().head();

        var result = git.mergeBase(new GitOperations.MergeBaseInput(repo, head, root.name()));

        assertEquals(GitOutcome.CONFLICT, result.outcome(), "unrelated histories have no base");
    }

    @Test
    @DisplayName("a criss-cross history answers the newest base, stable under a repeat and a swap")
    void crissCross() throws Exception {
        var commits = insertCrissCross(X1_TIME, Y1_TIME);
        var x1 = commits.get(0);
        var y1 = commits.get(1);
        var m1 = commits.get(2);
        var m2 = commits.get(3);

        var first = git.mergeBase(new GitOperations.MergeBaseInput(repo, m1.name(), m2.name()));
        var repeated = git.mergeBase(new GitOperations.MergeBaseInput(repo, m1.name(), m2.name()));
        var swapped = git.mergeBase(new GitOperations.MergeBaseInput(repo, m2.name(), m1.name()));

        assertAll(
                () -> assertEquals(GitOutcome.OK, first.outcome(), "the criss-cross pair has a base"),
                () -> assertEquals(y1.name(), first.value(), "the newest of the two bases is chosen"),
                () -> assertNotEquals(x1.name(), first.value(), "the older base is not chosen"),
                () -> assertEquals(first.value(), repeated.value(), "a repeated run answers the same base"),
                () -> assertEquals(first.value(), swapped.value(), "a swapped argument order answers the same base"));
    }

    @Test
    @DisplayName("a criss-cross history with equal base times answers the lowest id")
    void crissCrossWithEqualTimes() throws Exception {
        var commits = insertCrissCross(SAME_TIME, SAME_TIME);
        var x = commits.get(0);
        var y = commits.get(1);
        var expected = x.name().compareTo(y.name()) <= 0 ? x.name() : y.name();

        var first = git.mergeBase(new GitOperations.MergeBaseInput(repo, commits.get(2).name(), commits.get(3).name()));
        var swapped = git.mergeBase(new GitOperations.MergeBaseInput(repo, commits.get(3).name(), commits.get(2).name()));

        assertAll(
                () -> assertEquals(expected, first.value(), "the lowest id wins on equal base times"),
                () -> assertEquals(expected, swapped.value(), "the tie-break does not depend on argument order"));
    }

    @Test
    @DisplayName("a full refs/... name is a ref and resolves")
    void fullRefName() {
        var head = git.open(repo).value().head();

        var result = git.mergeBase(new GitOperations.MergeBaseInput(repo, "refs/heads/" + branch, HEAD));

        assertAll(result.detail(),
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the full ref name resolves"),
                () -> assertEquals(head, result.value(), "the full ref names the branch's commit"));
    }

    @Test
    @DisplayName("an abbreviated revision is refused, never widened")
    void abbreviatedRevision() {
        var head = git.open(repo).value().head();

        var result = git.mergeBase(
                new GitOperations.MergeBaseInput(repo, head.substring(0, ABBREVIATED), HEAD));

        assertAll(result.detail(),
                () -> assertEquals(GitOutcome.NOT_FOUND, result.outcome(),
                        "an abbreviated id is an unknown revision"),
                // the reason word of the refusal detail is the contract
                () -> assertTrue(result.detail().contains("abbreviated"), "the detail names the abbreviated id"));
    }

    @Test
    @DisplayName("an ambiguous revision is refused")
    void ambiguousRevision() throws Exception {
        var head = git.open(repo).value().head();
        try (var jgit = Git.open(repo.toFile())) {
            jgit.branchCreate().setName(head).setStartPoint(head).call();
        }

        var result = git.mergeBase(new GitOperations.MergeBaseInput(repo, head, HEAD));

        assertEquals(GitOutcome.AMBIGUOUS, result.outcome(), "a branch named like the id is ambiguous");
    }

    @Test
    @DisplayName("an unknown revision is refused")
    void unknownRevision() {
        var result = git.mergeBase(new GitOperations.MergeBaseInput(repo, names.next(), HEAD));

        assertEquals(GitOutcome.NOT_FOUND, result.outcome(), "an unknown name is an unknown revision");
    }

    @Test
    @DisplayName("a full commit id the repository does not hold is an unknown revision")
    void absentFullCommitId() {
        var absent = GitGenerators.commitIds().next();

        var result = git.mergeBase(new GitOperations.MergeBaseInput(repo, absent, HEAD));

        assertEquals(GitOutcome.NOT_FOUND, result.outcome(), "an absent full id is an unknown revision");
    }

    /**
     * Commits {@code count} commits on {@code target}, checking it out first, and returns the last commit id.
     */
    private String commitOnBranch(String target, int count) throws Exception {
        try (var jgit = Git.open(repo.toFile())) {
            if (jgit.getRepository().exactRef(
                    de.cuioss.git.document.core.GitIdentity.branchRef(target)) == null) {
                jgit.branchCreate().setName(target).call();
            }
            jgit.checkout().setName(target).call();
        }
        String last = null;
        for (var index = 0; index < count; index++) {
            write(file(), text());
            last = commit(text()).id();
        }
        return Objects.requireNonNull(last, "the last commit");
    }

    /** A root commit without a parent, the fixture of an unrelated history. */
    private ObjectId insertRootCommit() throws Exception {
        try (var jgit = Git.open(repo.toFile())) {
            var repository = jgit.getRepository();
            var inserter = repository.newObjectInserter();
            try {
                var tree = inserter.insert(new TreeFormatter());
                var id = insert(inserter, tree, List.of(), "root", X1_TIME);
                inserter.flush();
                return id;
            } finally {
                inserter.close();
            }
        }
    }

    /**
     * The criss-cross fixture: two commits {@code x1} and {@code y1} from the fixture's head, and two merges {@code m1}
     * and {@code m2} that both carry {@code x1} and {@code y1} as parents. {@code x1} and {@code y1} are therefore two
     * equally good merge bases, and {@code y1} is the newer.
     */
    private List<ObjectId> insertCrissCross(long xTime, long yTime) throws Exception {
        try (var jgit = Git.open(repo.toFile())) {
            var repository = jgit.getRepository();
            var base = Objects.requireNonNull(repository.resolve(HEAD), "the fixture head");
            var inserter = repository.newObjectInserter();
            try {
                var tree = inserter.insert(new TreeFormatter());
                var x1 = insert(inserter, tree, List.of(base), "x1", xTime);
                var y1 = insert(inserter, tree, List.of(base), "y1", yTime);
                var m1 = insert(inserter, tree, List.of(x1, y1), "m1", M1_TIME);
                var m2 = insert(inserter, tree, List.of(x1, y1), "m2", M2_TIME);
                inserter.flush();
                return List.of(x1, y1, m1, m2);
            } finally {
                inserter.close();
            }
        }
    }

    private static ObjectId insert(ObjectInserter inserter, ObjectId tree, List<ObjectId> parents, String message,
            long time) throws IOException {
        var person = new PersonIdent("Criss Cross", "criss-cross@example.org", Instant.ofEpochMilli(time),
                ZoneId.of("UTC"));
        var builder = new CommitBuilder();
        builder.setTreeId(tree);
        builder.setParentIds(parents.toArray(new ObjectId[0]));
        builder.setAuthor(person);
        builder.setCommitter(person);
        builder.setMessage(message);
        return inserter.insert(builder);
    }
}
