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
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.MergeCommand;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.PersonIdent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.provider.git.GitOperations.LogRangeInput;
import de.planmarshall.provider.git.GitOperations.LoggedCommit;

/**
 * {@code git.log-range}: the commits ahead of a base that touch a prefix, merges treesame to a parent or resolving a
 * conflict, a head equal to the base, a missing base ref, a path outside every prefix, a glob prefix, the base as a
 * full ref name and as a full commit id, and the ambiguous and unknown refusals.
 * <p>
 * The branch names and the contents are generated; the paths, the prefix and the ref spellings are the fixture's
 * contract (the prefix is the stranded-change guard's, `.marshall/epics/`).
 */
@EnableGeneratorController
@DisplayName("JGitOperations (native git variant): the range log")
class JGitOperationsRangeLogTest extends JGitOperationsFixtures {

    /** The prefix of the stranded-change guard: a specification value, not test data. */
    private static final String PREFIX = ".marshall/epics/";

    /** Second directory prefix for testing multi-prefix filtering: fixture contract path. */
    private static final String SECOND_PREFIX = "docs/";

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
    @DisplayName("an untouched intermediate commit preserves the stored parent id on a later matching commit")
    void untouchedIntermediateCommitPreservesStoredParent() throws Exception {
        // fixture paths for the intermediate-commit range
        var seed = commited(Map.of("seed.txt", text()));
        var first = commitOn(seed, Map.of(PREFIX + "one.md", text()));
        var untouching = commitOn(first, Map.of("src/a.txt", text()));
        var second = commitOn(untouching, Map.of(PREFIX + "two.md", text()));

        var result = range(second, seed, List.of(PREFIX), Generators.integers(5, 20).next());

        assertAll(result.detail(),
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the range with intermediate skip is read"),
                () -> assertEquals(List.of(second, first), ids(result.value()),
                        "matching range commits appear newest first"),
                () -> assertEquals(List.of(untouching), result.value().getFirst().commit().parents(),
                        "stored parent is preserved when intermediate skipped"));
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
    @DisplayName("a merge commit that is treesame to a parent is not listed")
    void mergeCommit() throws Exception {
        var base = commited(Map.of("seed.txt", text()));
        var touching = commitOn(base, Map.of(PREFIX + "epic.md", text()));
        var merged = merge(base, touching);

        var result = range(merged, base, List.of(PREFIX), 10);
        // Expected [touching]: merged is TREESAME to its second parent (touching) under PREFIX, so only touching
        // brings a change under PREFIX relative to base.

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the merge range log is read"),
                () -> assertEquals(List.of(touching), ids(result.value()),
                        "only the side commit is listed, not the merge"),
                () -> assertEquals(List.of(PREFIX + "epic.md"), result.value().getFirst().changedPaths(),
                        "the side commit names the path it changed"));
    }

    @Test
    @DisplayName("merging a moving base into a head without prefix changes answers empty")
    void mergeOfBaseIntoHeadWithOriginChangeIsNotListed() throws Exception {
        // fixture paths for the upstream merge range
        var seed = commited(Map.of("seed.txt", text()));
        var originTip = commitOn(seed, Map.of(PREFIX + "epic.md", text()));
        var localTip = commitOn(seed, Map.of("src/a.txt", text()));
        var merged = merge(localTip, originTip);

        var result = range(merged, originTip, List.of(PREFIX), Generators.integers(5, 20).next());
        // Expected []: merged has parents (localTip, originTip). Under PREFIX it is TREESAME to originTip (base),
        // and localTip touched only src/a.txt outside PREFIX.

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the merged head range is read"),
                () -> assertTrue(result.value().isEmpty(), "merging base into untouched head lists nothing"));
    }

    @Test
    @DisplayName("clean merge of disjoint prefix changes pins intersection rule listing only the local commit")
    void mergeOfCleanLocalAndOriginChangesListsOnlyLocalCommit() throws Exception {
        // fixture paths for the disjoint merge range
        var seed = commited(Map.of("seed.txt", text()));
        var originTip = commitOn(seed, Map.of(PREFIX + "origin.md", text()));
        var localCommit = commitOn(seed, Map.of(PREFIX + "local.md", text()));
        var merged = merge(localCommit, originTip);

        var result = range(merged, originTip, List.of(PREFIX), Generators.integers(5, 20).next());
        // Expected [localCommit]: merged differs from localCommit only on origin.md (which came from originTip)
        // and from originTip only on local.md (which came from localCommit), so merged differs from every parent
        // on nothing; only localCommit authored a change ahead of originTip under PREFIX.

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the clean merge range is read"),
                () -> assertEquals(List.of(localCommit), ids(result.value()),
                        "only the local commit is listed, not the merge"),
                () -> assertEquals(List.of(PREFIX + "local.md"), result.value().getFirst().changedPaths(),
                        "only the locally authored path is reported"));
    }

    @Test
    @DisplayName("merge resolving a prefix conflict lists only the resolved path")
    void mergeWithResolvedConflictListsOnlyResolvedPath() throws Exception {
        // fixture paths for the conflict-resolution merge range
        var seed = commited(Map.of(PREFIX + "epic.md", text()));
        var theirs = commitOn(seed, Map.of(PREFIX + "epic.md", text(), PREFIX + "theirs.md", text()));
        var ours = commitOn(seed, Map.of(PREFIX + "epic.md", text()));
        var resolvedMerge = mergeWithConflictResolution(ours, theirs, PREFIX + "epic.md", text());

        var result = range(resolvedMerge, ours, List.of(PREFIX), Generators.integers(5, 20).next());
        // Expected [resolvedMerge, theirs]: resolvedMerge differs from both ours and theirs on epic.md (resolved),
        // while theirs.md equals theirs' version, so resolvedMerge carries only [epic.md] ahead of ours, followed
        // by theirs with [epic.md, theirs.md].

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the conflict merge range is read"),
                () -> assertEquals(List.of(resolvedMerge, theirs), ids(result.value()),
                        "both the merge resolution and side commit appear"),
                () -> assertEquals(List.of(PREFIX + "epic.md"), result.value().getFirst().changedPaths(),
                        "only the conflict-resolved path is on the merge"));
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
        // Expected []: merged is TREESAME to touching (the named base) under PREFIX, so no commit ahead of
        // touching changed a path under PREFIX.

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the range from the side commit is read"),
                () -> assertTrue(result.value().isEmpty(), "a merge treesame to the base is not listed"));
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

    @Test
    @DisplayName("pins the rule as it stands: a three-parent merge lists only paths differing from each parent")
    void threeParentMergeListsOnlyPathsDifferingFromEachParent() throws Exception {
        // fixture paths for the three-parent octopus merge range
        var epicContent = text();
        var p1Content = text();
        var p2Content = text();
        var p3Content = text();
        var seed = commited(Map.of(PREFIX + "epic.md", epicContent));
        var p1 = commitOn(seed, Map.of(PREFIX + "p1.md", p1Content));
        var p2 = commitOn(seed, Map.of(PREFIX + "p2.md", p2Content));
        var p3 = commitOn(seed, Map.of(PREFIX + "p3.md", p3Content));
        var octopus = createCommitWithTree(
                List.of(p1, p2, p3),
                Map.of(
                        PREFIX + "epic.md", text(),
                        PREFIX + "p1.md", p1Content,
                        PREFIX + "p2.md", p2Content,
                        PREFIX + "p3.md", p3Content));

        var result = range(octopus, p1, List.of(PREFIX), Generators.integers(5, 20).next());
        // Hand-derived expectation: against p1, octopus differs on epic.md, p2.md, and p3.md; against p2 it differs
        // on epic.md, p1.md, and p3.md; against p3 it differs on epic.md, p1.md, and p2.md. The intersection across
        // all three parents is only epic.md. Ahead of base p1, octopus carries [epic.md], while p2 and p3 carry
        // [p2.md] and [p3.md].

        assertAll(result.detail(),
                () -> assertEquals(GitOutcome.OK, result.outcome(), "three-parent merge range is read"),
                () -> assertTrue(ids(result.value()).containsAll(List.of(octopus, p2, p3)),
                        "octopus merge and non-base parents are listed"),
                () -> assertEquals(3, result.value().size(), "only octopus and non-base parents are listed"),
                () -> assertEquals(octopus, result.value().getFirst().commit().id(),
                        "octopus merge appears first in range"),
                () -> assertEquals(List.of(PREFIX + "epic.md"), result.value().getFirst().changedPaths(),
                        "octopus merge keeps only path differing from all"),
                () -> assertEquals(List.of(PREFIX + "p2.md"), changedPathsOf(result.value(), p2),
                        "the second parent keeps its own path"),
                () -> assertEquals(List.of(PREFIX + "p3.md"), changedPathsOf(result.value(), p3),
                        "the third parent keeps its own path"));
    }

    @Test
    @DisplayName("pins the rule as it stands: a commit touching two prefixes lists paths under both prefixes")
    void commitTouchingTwoPrefixesListsPathsUnderBothPrefixes() throws Exception {
        // fixture paths for two-prefix range filtering
        var base = commited(Map.of("seed.txt", text()));
        var touching = commitOn(base, Map.of(
                PREFIX + "epic.md", text(),
                SECOND_PREFIX + "guide.adoc", text(),
                "other/ignored.txt", text()));

        var result = range(touching, base, List.of(PREFIX, SECOND_PREFIX), Generators.integers(5, 20).next());
        // Hand-derived expectation: touching changes epic.md (under PREFIX), guide.adoc (under SECOND_PREFIX),
        // and other/ignored.txt (outside both prefixes). Result lists [touching] with sorted [PREFIX + "epic.md",
        // SECOND_PREFIX + "guide.adoc"].

        assertAll(result.detail(),
                () -> assertEquals(GitOutcome.OK, result.outcome(), "two-prefix commit range is read"),
                () -> assertEquals(List.of(touching), ids(result.value()), "touching commit is listed once"),
                () -> assertEquals(List.of(PREFIX + "epic.md", SECOND_PREFIX + "guide.adoc"),
                        result.value().getFirst().changedPaths(),
                        "changed paths include both prefixes sorted"));
    }

    @Test
    @DisplayName("pins the rule as it stands: a root commit lists paths under the prefixes against the empty tree")
    void rootCommitListsPathsAgainstEmptyTree() throws Exception {
        // fixture paths for root commit range filtering
        var unrelatedBase = git.open(repo).value().head();
        var rootCommit = createCommitWithTree(
                List.of(),
                Map.of(PREFIX + "root.md", text(), "outside.txt", text()));

        var result = range(rootCommit, unrelatedBase, List.of(PREFIX), Generators.integers(5, 20).next());
        // Hand-derived expectation: rootCommit has 0 parents, so changedPaths diffs rootCommit's tree against
        // EmptyTreeIterator under PREFIX, keeping [PREFIX + "root.md"] and excluding "outside.txt".

        assertAll(result.detail(),
                () -> assertEquals(GitOutcome.OK, result.outcome(), "root commit range log is read"),
                () -> assertEquals(List.of(rootCommit), ids(result.value()),
                        "root commit is listed against unrelated base"),
                () -> assertEquals(List.of(PREFIX + "root.md"), result.value().getFirst().changedPaths(),
                        "root commit lists only paths under prefix"));
    }

    private GitResult<List<LoggedCommit>> range(String head, String base, List<String> prefixes, int maxCount) {
        return git.logRange(new LogRangeInput(repo, head, base, prefixes, maxCount));
    }

    private static List<String> changedPathsOf(List<LoggedCommit> commits, String id) {
        return commits.stream().filter(entry -> entry.commit().id().equals(id)).findFirst()
                .map(LoggedCommit::changedPaths).orElse(List.of());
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

    /** Merges {@code other} into a branch cut at {@code start}, resolving {@code conflictPath} with {@code content}. */
    private String mergeWithConflictResolution(String start, String other, String conflictPath, String content)
            throws Exception {
        var target = names.next();
        try (var jgit = Git.open(repo.toFile())) {
            jgit.branchCreate().setName(target).setStartPoint(start).call();
            jgit.checkout().setName(target).call();
            jgit.merge().include(jgit.getRepository().resolve(other))
                    .setFastForward(MergeCommand.FastForwardMode.NO_FF).call();
            write(conflictPath, content);
            jgit.add().addFilepattern(conflictPath).call();
            jgit.commit().setMessage(text()).call();
        }
        return git.open(repo).value().head();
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

    /** Creates a commit with explicit parent ids and full tree contents via JGit without starting a git process. */
    private String createCommitWithTree(List<String> parentIds, Map<String, String> files) throws Exception {
        try (var jgit = Git.open(repo.toFile())) {
            var repository = jgit.getRepository();
            try (var inserter = repository.newObjectInserter()) {
                var inCore = DirCache.newInCore();
                var builder = inCore.builder();
                for (var entry : files.entrySet()) {
                    var blobId = inserter.insert(Constants.OBJ_BLOB,
                            entry.getValue().getBytes(StandardCharsets.UTF_8));
                    var cacheEntry = new DirCacheEntry(entry.getKey());
                    cacheEntry.setFileMode(FileMode.REGULAR_FILE);
                    cacheEntry.setObjectId(blobId);
                    builder.add(cacheEntry);
                }
                builder.finish();
                var treeId = inCore.writeTree(inserter);
                var commitBuilder = new CommitBuilder();
                commitBuilder.setTreeId(treeId);
                commitBuilder.setParentIds(parentIds.stream().map(ObjectId::fromString).toArray(ObjectId[]::new));
                var ident = new PersonIdent(author.name(), author.email(),
                        Generators.localDateTimes().next().toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
                commitBuilder.setAuthor(ident);
                commitBuilder.setCommitter(ident);
                commitBuilder.setMessage(text());
                var commitId = inserter.insert(commitBuilder);
                inserter.flush();
                var refUpdate = repository.updateRef("refs/heads/" + names.next());
                refUpdate.setNewObjectId(commitId);
                refUpdate.update();
                return commitId.getName();
            }
        }
    }
}
