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

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.eclipse.jgit.api.BlameCommand;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.blame.BlameResult;
import org.eclipse.jgit.diff.RawText;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.revwalk.filter.RevFilter;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.PathFilterGroup;

import de.planmarshall.provider.git.GitOperations.BlameInput;
import de.planmarshall.provider.git.GitOperations.BlameLine;
import de.planmarshall.provider.git.GitOperations.LineRange;
import de.planmarshall.provider.git.GitOperations.MergeBaseInput;
import de.planmarshall.provider.git.GitOperations.ReadTreeAtInput;
import de.planmarshall.provider.git.GitOperations.TreeEntry;
import de.planmarshall.provider.git.GitOperations.TreeEntryKind;

/**
 * The three project reads the native variant serves — the merge base, the tree at a revision and the blame — over an
 * opened repository.
 * <p>
 * They live beside {@link JGitOperations} rather than inside it so the variant stays within its class-dependency budget
 * (ADR provider-git/010): the operations open the repository, catch the outcome and delegate here, and every read still
 * goes through {@link GitIdentity#resolveCommit} and {@link GitPathRule} and reads the objects without a checkout.
 *
 * @since 0.1
 */
@UtilityClass
final class ProjectReads {

    /**
     * The merge base of two revisions, the first base of {@code RevFilter.MERGE_BASE} under the deterministic tie-break.
     *
     * @param repository the opened repository
     * @param input      the input
     * @return the merge base's commit id, or the refusal
     * @throws IOException if the object store cannot be read
     */
    static GitResult<String> mergeBase(Repository repository, MergeBaseInput input) throws IOException {
        var first = GitIdentity.resolveCommit(repository, input.revision());
        if (!first.isOk()) {
            return GitResult.of(first.outcome(), first.detail());
        }
        var second = GitIdentity.resolveCommit(repository, input.other());
        if (!second.isOk()) {
            return GitResult.of(second.outcome(), second.detail());
        }
        try (RevWalk walk = new RevWalk(repository)) {
            walk.setRevFilter(RevFilter.MERGE_BASE);
            walk.markStart(walk.parseCommit(Objects.requireNonNull(first.value(), "first")));
            walk.markStart(walk.parseCommit(Objects.requireNonNull(second.value(), "second")));
            RevCommit best = null;
            for (RevCommit candidate : walk) {
                if (best == null || isPreferredBase(candidate, best)) {
                    best = candidate;
                }
            }
            if (best == null) {
                return GitResult.of(GitOutcome.NO_COMMON_ANCESTOR, input.revision() + " and " + input.other());
            }
            return GitResult.ok(best.name());
        }
    }

    /**
     * The order-independent tie-break of a criss-cross history: the newest commit time wins, and among equal times the
     * lowest commit id. Neither reading depends on the argument order or on the walk's order, so a repeated call answers
     * the same base.
     */
    private static boolean isPreferredBase(RevCommit candidate, RevCommit current) {
        int byTime = Integer.compare(candidate.getCommitTime(), current.getCommitTime());
        return byTime > 0 || (byTime == 0 && candidate.name().compareTo(current.name()) < 0);
    }

    /**
     * The entries of the tree at a revision, read from the objects.
     *
     * @param repository the opened repository
     * @param input      the input
     * @return the entries, or the refusal
     * @throws IOException if the object store cannot be read
     */
    static GitResult<List<TreeEntry>> readTreeAt(Repository repository, ReadTreeAtInput input) throws IOException {
        String path = input.path();
        if (path != null && GitPathRule.isRefused(path)) {
            return GitResult.of(GitOutcome.PATH_REFUSED, path);
        }
        var revision = GitIdentity.resolveCommit(repository, input.revision());
        if (!revision.isOk()) {
            return GitResult.of(revision.outcome(), revision.detail());
        }
        try (RevWalk walk = new RevWalk(repository); TreeWalk tree = new TreeWalk(repository)) {
            RevCommit commit = walk.parseCommit(Objects.requireNonNull(revision.value(), "revision"));
            tree.addTree(commit.getTree());
            tree.setRecursive(true);
            if (path != null) {
                tree.setFilter(PathFilterGroup.createFromStrings(path));
            }
            var entries = new ArrayList<TreeEntry>();
            while (tree.next()) {
                kindOf(tree.getRawMode(0)).ifPresent(kind ->
                        entries.add(new TreeEntry(tree.getPathString(), kind, tree.getObjectId(0).name())));
            }
            return GitResult.ok(List.copyOf(entries));
        }
    }

    /**
     * The kind of a tree entry from its raw mode: a file, a symbolic link or a submodule (gitlink). A directory never
     * reaches this method, because the walk is recursive, so the remaining modes answer nothing.
     */
    private static Optional<TreeEntryKind> kindOf(int rawMode) {
        int type = rawMode & FileMode.TYPE_MASK;
        if (type == FileMode.TYPE_FILE) {
            return Optional.of(TreeEntryKind.FILE);
        }
        if (type == FileMode.TYPE_SYMLINK) {
            return Optional.of(TreeEntryKind.SYMLINK);
        }
        if (type == FileMode.TYPE_GITLINK) {
            return Optional.of(TreeEntryKind.SUBMODULE);
        }
        return Optional.empty();
    }

    /**
     * The attribution of the lines of one path at a revision, read from the objects.
     *
     * @param repository the opened repository
     * @param input      the input
     * @return the lines, or the refusal
     * @throws IOException       if the object store cannot be read
     * @throws GitAPIException   if the blame cannot be computed
     */
    static GitResult<List<BlameLine>> blame(Repository repository, BlameInput input)
            throws IOException, GitAPIException {
        if (GitPathRule.isRefused(input.path())) {
            return GitResult.of(GitOutcome.PATH_REFUSED, input.path());
        }
        var revision = GitIdentity.resolveCommit(repository, input.revision());
        if (!revision.isOk()) {
            return GitResult.of(revision.outcome(), revision.detail());
        }
        ObjectId commitId = Objects.requireNonNull(revision.value(), "revision");
        var content = blobAt(repository, commitId, input.path());
        if (content.isEmpty()) {
            return GitResult.of(GitOutcome.PATH_NOT_FOUND, input.path() + " at " + commitId.name());
        }
        byte[] bytes = content.get();
        if (RawText.isBinary(bytes)) {
            return GitResult.of(GitOutcome.BINARY_FILE, input.path() + " at " + commitId.name());
        }
        int lineCount = new RawText(bytes).size();
        int from = 1;
        int to = lineCount;
        LineRange range = input.range();
        if (range != null) {
            long end = (long) range.start() + range.count() - 1;
            if (range.start() < 1 || range.count() < 1 || end > lineCount) {
                return GitResult.of(GitOutcome.RANGE_REFUSED,
                        range.start() + "+" + range.count() + " of " + lineCount + " lines");
            }
            from = range.start();
            to = (int) end;
        }
        BlameResult result = new BlameCommand(repository)
                .setFilePath(input.path())
                .setStartCommit(commitId)
                .setFollowFileRenames(true)
                .call();
        var lines = new ArrayList<BlameLine>();
        for (var number = from; number <= to; number++) {
            int index = number - 1;
            RevCommit origin = result.getSourceCommit(index);
            PersonIdent author = result.getSourceAuthor(index);
            lines.add(BlameLine.builder()
                    .number(number)
                    .originalPath(result.getSourcePath(index))
                    .commit(origin.name())
                    .author(new GitOperations.Identity(author.getName(), author.getEmailAddress()))
                    .committedAt(origin.getCommitterIdent().getWhenAsInstant())
                    .build());
        }
        return GitResult.ok(List.copyOf(lines));
    }

    /**
     * The bytes of a regular file at a commit, empty when the path is absent or no file (a directory, a link or a
     * submodule).
     */
    private static Optional<byte[]> blobAt(Repository repository, ObjectId commitId, String path) throws IOException {
        try (RevWalk walk = new RevWalk(repository)) {
            RevCommit commit = walk.parseCommit(commitId);
            try (TreeWalk tree = TreeWalk.forPath(repository, path, commit.getTree())) {
                if (tree == null || (tree.getRawMode(0) & FileMode.TYPE_MASK) != FileMode.TYPE_FILE) {
                    return Optional.empty();
                }
                return Optional.of(repository.open(tree.getObjectId(0), Constants.OBJ_BLOB).getBytes());
            }
        }
    }
}
