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
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import lombok.experimental.UtilityClass;
import org.eclipse.jgit.api.BlameCommand;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.blame.BlameResult;
import org.eclipse.jgit.diff.DiffEntry;
import org.eclipse.jgit.diff.DiffFormatter;
import org.eclipse.jgit.diff.RawText;
import org.eclipse.jgit.diff.RawTextComparator;
import org.eclipse.jgit.diff.RenameDetector;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.merge.MergeAlgorithm;
import org.eclipse.jgit.merge.MergeStrategy;
import org.eclipse.jgit.merge.ResolveMerger;
import org.eclipse.jgit.patch.FileHeader;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevTree;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.revwalk.filter.RevFilter;
import org.eclipse.jgit.treewalk.EmptyTreeIterator;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.AndTreeFilter;
import org.eclipse.jgit.treewalk.filter.PathFilterGroup;
import org.eclipse.jgit.treewalk.filter.TreeFilter;
import org.eclipse.jgit.util.io.DisabledOutputStream;
import org.jspecify.annotations.Nullable;

import de.planmarshall.provider.git.GitOperations.BlameInput;
import de.planmarshall.provider.git.GitOperations.BlameLine;
import de.planmarshall.provider.git.GitOperations.ChangeKind;
import de.planmarshall.provider.git.GitOperations.ChangedFile;
import de.planmarshall.provider.git.GitOperations.CommitInfo;
import de.planmarshall.provider.git.GitOperations.DiffHunk;
import de.planmarshall.provider.git.GitOperations.DiffInput;
import de.planmarshall.provider.git.GitOperations.LineRange;
import de.planmarshall.provider.git.GitOperations.LogRangeInput;
import de.planmarshall.provider.git.GitOperations.LoggedCommit;
import de.planmarshall.provider.git.GitOperations.MergeBaseInput;
import de.planmarshall.provider.git.GitOperations.MergePreview;
import de.planmarshall.provider.git.GitOperations.MergePreviewInput;
import de.planmarshall.provider.git.GitOperations.ReadTreeAtInput;
import de.planmarshall.provider.git.GitOperations.TreeEntry;
import de.planmarshall.provider.git.GitOperations.TreeEntryKind;

/**
 * The project operations the native variant serves over an opened repository: the merge base, the tree at a revision, the
 * blame, the trial merge, the diff between two revisions and the range log.
 *
 * <p>
 * They live beside {@link JGitOperations} rather than inside it so the variant stays within its class-dependency budget
 * (ADR provider-git/010, whose rule adds a future read to this helper; ADR provider-git/012 records the trial merge).
 *
 * @since 0.1
 */
@UtilityClass
final class ProjectReads {

    /** git's default similarity of a rename, in percent. */
    private static final int RENAME_SIMILARITY = 50;

    /** git's default rename limit of one detection; above it only exact renames are paired. */
    private static final int RENAME_LIMIT = 7000;

    /**
     * The facts of a commit, the one mapping {@code git.log} and {@code git.log-range} share.
     *
     * @param commit the commit
     * @return its facts
     */
    static CommitInfo commitInfo(RevCommit commit) {
        var parents = Arrays.stream(commit.getParents()).map(RevCommit::name).toList();
        PersonIdent author = commit.getAuthorIdent();
        PersonIdent committer = commit.getCommitterIdent();
        return CommitInfo.builder()
                .id(commit.name())
                .parents(parents)
                .author(new GitOperations.Identity(author.getName(), author.getEmailAddress()))
                .authoredAt(author.getWhenAsInstant())
                .committer(new GitOperations.Identity(committer.getName(), committer.getEmailAddress()))
                .committedAt(committer.getWhenAsInstant())
                .message(commit.getFullMessage())
                .build();
    }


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
        return mergeBaseOf(repository, Objects.requireNonNull(first.value(), "first"),
                Objects.requireNonNull(second.value(), "second"), input.revision(), input.other());
    }

    /**
     * The merge base of two commits already resolved: the first base of {@code RevFilter.MERGE_BASE} under the
     * deterministic tie-break. The ids are read once, so a call that resolved them for its own work uses the same pair —
     * a ref that moves between two reads can no longer make the base and the operation disagree.
     */
    private static GitResult<String> mergeBaseOf(Repository repository, ObjectId first, ObjectId second,
            String firstDetail, String secondDetail) throws IOException {
        try (RevWalk walk = new RevWalk(repository)) {
            walk.setRevFilter(RevFilter.MERGE_BASE);
            walk.markStart(walk.parseCommit(first));
            walk.markStart(walk.parseCommit(second));
            RevCommit best = null;
            for (RevCommit candidate : walk) {
                if (best == null || isPreferredBase(candidate, best)) {
                    best = candidate;
                }
            }
            if (best == null) {
                return GitCoreMapping.noCommonAncestor(firstDetail + " and " + secondDetail);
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
            return CommitPathRefusals.refusedPath(path);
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
            return CommitPathRefusals.refusedPath(input.path());
        }
        var revision = GitIdentity.resolveCommit(repository, input.revision());
        if (!revision.isOk()) {
            return GitResult.of(revision.outcome(), revision.detail());
        }
        ObjectId commitId = Objects.requireNonNull(revision.value(), "revision");
        var content = blobAt(repository, commitId, input.path());
        if (content.isEmpty()) {
            return GitCoreMapping.pathNotFound(input.path() + " at " + commitId.name());
        }
        byte[] bytes = content.get();
        if (RawText.isBinary(bytes)) {
            return GitCoreMapping.binaryFile(input.path() + " at " + commitId.name());
        }
        int lineCount = new RawText(bytes).size();
        int from = 1;
        int to = lineCount;
        LineRange range = input.range();
        if (range != null) {
            long end = (long) range.start() + range.count() - 1;
            if (range.start() < 1 || range.count() < 1 || end > lineCount) {
                return GitCoreMapping.rangeRefused(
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
            return blob(repository, walk.parseCommit(commitId).getTree(), path);
        }
    }

    /**
     * The bytes of a regular file at a tree, empty when the path is absent or no file.
     */
    private static Optional<byte[]> blob(Repository repository, RevTree tree, String path) throws IOException {
        try (TreeWalk walk = TreeWalk.forPath(repository, path, tree)) {
            if (walk == null || (walk.getRawMode(0) & FileMode.TYPE_MASK) != FileMode.TYPE_FILE) {
                return Optional.empty();
            }
            return Optional.of(repository.open(walk.getObjectId(0), Constants.OBJ_BLOB).getBytes());
        }
    }

    /**
     * The trial merge of two revisions, in memory and writing nothing.
     *
     * @param repository the opened repository
     * @param input      the input
     * @return the preview, or the refusal
     * @throws IOException       if the object store cannot be read
     */
    static GitResult<MergePreview> mergePreview(Repository repository, MergePreviewInput input)
            throws IOException {
        var ours = GitIdentity.resolveCommit(repository, input.revision());
        if (!ours.isOk()) {
            return GitResult.of(ours.outcome(), ours.detail());
        }
        var theirs = GitIdentity.resolveCommit(repository, input.other());
        if (!theirs.isOk()) {
            return GitResult.of(theirs.outcome(), theirs.detail());
        }
        ObjectId oursId = Objects.requireNonNull(ours.value(), "ours");
        ObjectId theirsId = Objects.requireNonNull(theirs.value(), "theirs");
        // the base is computed from the ids this call already resolved, so a ref that moves between two reads cannot make
        // the probe and the merge below disagree about the pair
        var base = mergeBaseOf(repository, oursId, theirsId, input.revision(), input.other());
        if (!base.isOk()) {
            return GitResult.of(base.outcome(), base.detail());
        }
        ObjectId baseId = ObjectId.fromString(Objects.requireNonNull(base.value(), "base"));
        ResolveMerger merger = (ResolveMerger) MergeStrategy.RECURSIVE.newMerger(repository, true);
        var conflicts = new TreeSet<String>();
        try (var inserter = new InMemoryInserter(repository)) {
            // the inserter keeps every object the merge computes in memory, so neither the merge result nor the virtual
            // base of a criss-cross history reaches the object database (the loose-object count of the fixture proves it)
            merger.setObjectInserter(inserter);
            merger.merge(oursId, theirsId);
            merger.getMergeResults().forEach((path, result) -> {
                if (result.containsConflicts()) {
                    conflicts.add(path);
                }
            });
            conflicts.addAll(merger.getUnmergedPaths());
            if (merger.getFailingPaths() != null) {
                conflicts.addAll(merger.getFailingPaths().keySet());
            }
        }
        dischargeRenamedDeletes(repository, baseId, oursId, theirsId, conflicts);
        return GitResult.ok(new MergePreview(conflicts.isEmpty(), List.copyOf(conflicts)));
    }

    /**
     * The rename post-processing of the trial merge: a delete/modify conflict whose deleting side renamed the file leaves
     * the conflict list when the other side's edit merges cleanly into the rename target.
     */
    private static void dischargeRenamedDeletes(Repository repository, ObjectId baseId, ObjectId oursId,
            ObjectId theirsId, Set<String> conflicts) throws IOException {
        if (conflicts.isEmpty()) {
            return;
        }
        try (RevWalk walk = new RevWalk(repository)) {
            var base = walk.parseCommit(baseId).getTree();
            var ours = walk.parseCommit(oursId).getTree();
            var theirs = walk.parseCommit(theirsId).getTree();
            for (var path : List.copyOf(conflicts)) {
                if (renameMerge(repository, base, ours, theirs, path)) {
                    conflicts.remove(path);
                }
            }
        }
    }

    /**
     * Whether the path's delete/modify conflict is discharged by a rename of the deleting side: the file was renamed
     * there, and the other side's edit merges cleanly into the rename target.
     */
    private static boolean renameMerge(Repository repository, RevTree base, RevTree ours, RevTree theirs, String path)
            throws IOException {
        boolean oursAbsent = !contains(repository, ours, path);
        if (!contains(repository, base, path) || oursAbsent == !contains(repository, theirs, path)) {
            return false;
        }
        var renamingSide = oursAbsent ? ours : theirs;
        var otherSide = oursAbsent ? theirs : ours;
        var target = renamedTarget(repository, base, renamingSide, path);
        if (target.isEmpty()) {
            return false;
        }
        var baseContent = blob(repository, base, path);
        var renamedContent = blob(repository, renamingSide, target.get());
        var editedContent = blob(repository, otherSide, path);
        if (baseContent.isEmpty() || renamedContent.isEmpty() || editedContent.isEmpty()) {
            return false;
        }
        // a binary conflict is never discharged: the text merge cannot see the bytes a binary version changed, so it
        // would report a clean merge of content it never compared
        if (RawText.isBinary(baseContent.get()) || RawText.isBinary(renamedContent.get())
                || RawText.isBinary(editedContent.get())) {
            return false;
        }
        var merged = new MergeAlgorithm().merge(RawTextComparator.DEFAULT, new RawText(baseContent.get()),
                new RawText(renamedContent.get()), new RawText(editedContent.get()));
        return !merged.containsConflicts();
    }

    /**
     * The path the deleting side renamed {@code path} to, empty when the file was deleted without a rename.
     */
    private static Optional<String> renamedTarget(Repository repository, RevTree base, RevTree renamingSide,
            String path) throws IOException {
        var detector = new RenameDetector(repository);
        detector.setRenameScore(RENAME_SIMILARITY);
        detector.setRenameLimit(RENAME_LIMIT);
        try (TreeWalk walk = new TreeWalk(repository)) {
            walk.addTree(base);
            walk.addTree(renamingSide);
            walk.setRecursive(true);
            detector.addAll(DiffEntry.scan(walk));
        }
        for (var entry : detector.compute()) {
            if (entry.getChangeType() == DiffEntry.ChangeType.RENAME && path.equals(entry.getOldPath())) {
                return Optional.of(entry.getNewPath());
            }
        }
        return Optional.empty();
    }

    /** Whether the tree holds an entry at the path. */
    private static boolean contains(Repository repository, RevTree tree, String path) throws IOException {
        try (TreeWalk walk = TreeWalk.forPath(repository, path, tree)) {
            return walk != null;
        }
    }

    /**
     * The changed files between two revisions, read from the objects, with zero context and no rename detection.
     *
     * @param repository the opened repository
     * @param input      the input
     * @return the changed files, or the refusal
     * @throws IOException if the object store cannot be read
     */
    static GitResult<List<ChangedFile>> diff(Repository repository, DiffInput input) throws IOException {
        for (var path : input.paths()) {
            if (GitPathRule.isRefused(path)) {
                return CommitPathRefusals.refusedPath(path);
            }
        }
        var oldSide = GitIdentity.resolveCommit(repository, input.oldRevision());
        if (!oldSide.isOk()) {
            return GitResult.of(oldSide.outcome(), oldSide.detail());
        }
        var newSide = GitIdentity.resolveCommit(repository, input.newRevision());
        if (!newSide.isOk()) {
            return GitResult.of(newSide.outcome(), newSide.detail());
        }
        try (RevWalk walk = new RevWalk(repository); var formatter = new DiffFormatter(DisabledOutputStream.INSTANCE)) {
            formatter.setRepository(repository);
            formatter.setDetectRenames(false);
            formatter.setContext(0);
            if (!input.paths().isEmpty()) {
                formatter.setPathFilter(PathFilterGroup.createFromStrings(input.paths()));
            }
            var oldTree = walk.parseCommit(Objects.requireNonNull(oldSide.value(), "old")).getTree();
            var newTree = walk.parseCommit(Objects.requireNonNull(newSide.value(), "new")).getTree();
            var files = new ArrayList<ChangedFile>();
            for (var entry : formatter.scan(oldTree, newTree)) {
                files.add(changedFile(formatter, entry));
            }
            files.sort(Comparator.comparing(ChangedFile::path));
            return GitResult.ok(List.copyOf(files));
        }
    }

    /** One changed file of a scanned diff. */
    private static ChangedFile changedFile(DiffFormatter formatter, DiffEntry entry) throws IOException {
        var changeKind = switch (entry.getChangeType()) {
            case ADD -> ChangeKind.ADDED;
            case DELETE -> ChangeKind.DELETED;
            case MODIFY, RENAME, COPY -> ChangeKind.MODIFIED;
        };
        var mode = changeKind == ChangeKind.DELETED ? entry.getOldMode() : entry.getNewMode();
        var entryKind = kindOf(mode.getBits()).orElse(TreeEntryKind.FILE);
        var path = changeKind == ChangeKind.DELETED ? entry.getOldPath() : entry.getNewPath();
        if (entryKind != TreeEntryKind.FILE) {
            return ChangedFile.builder().path(path).changeKind(changeKind).entryKind(entryKind).binary(false)
                    .linesAdded(0).linesRemoved(0).hunks(List.of()).build();
        }
        var header = formatter.toFileHeader(entry);
        var binary = header.getPatchType() != FileHeader.PatchType.UNIFIED;
        var hunks = binary ? List.<DiffHunk>of() : hunksOf(header);
        return ChangedFile.builder().path(path).changeKind(changeKind).entryKind(entryKind).binary(binary)
                .linesAdded(hunks.stream().mapToInt(DiffHunk::newCount).sum())
                .linesRemoved(hunks.stream().mapToInt(DiffHunk::oldCount).sum())
                .hunks(hunks).build();
    }

    /**
     * The hunks of a file header in the coordinates of a unified diff header without context lines: the start is the
     * edit's first line, counted from 1, and 0 for an empty range, as git prints it.
     */
    private static List<DiffHunk> hunksOf(FileHeader header) {
        var hunks = new ArrayList<DiffHunk>();
        for (var hunk : header.getHunks()) {
            for (var edit : hunk.toEditList()) {
                int oldCount = edit.getEndA() - edit.getBeginA();
                int newCount = edit.getEndB() - edit.getBeginB();
                hunks.add(DiffHunk.builder()
                        .oldStart(oldCount == 0 ? edit.getBeginA() : edit.getBeginA() + 1)
                        .oldCount(oldCount)
                        .newStart(newCount == 0 ? edit.getBeginB() : edit.getBeginB() + 1)
                        .newCount(newCount)
                        .build());
            }
        }
        return List.copyOf(hunks);
    }

    /**
     * The commits reachable from a head and not from a base that change a path under one of the prefixes, newest first.
     *
     * @param repository the opened repository
     * @param input      the input
     * @return the commits, or the refusal
     * @throws IOException if the object store cannot be read
     */
    static GitResult<List<LoggedCommit>> logRange(Repository repository, LogRangeInput input) throws IOException {
        if (input.prefixes().isEmpty()) {
            return GitResult.of(GitOutcome.PATH_REFUSED, "no path prefix");
        }
        var prefixes = new ArrayList<String>(input.prefixes().size());
        for (var prefix : input.prefixes()) {
            // the directory spelling of the same prefix: the guard names .marshall/epics/ for .marshall/epics/**
            var normalized = prefix.endsWith("/") ? prefix.substring(0, prefix.length() - 1) : prefix;
            if (GitPathRule.isRefused(normalized)) {
                return CommitPathRefusals.refusedPath(prefix);
            }
            prefixes.add(normalized);
        }
        var head = GitIdentity.resolveCommit(repository, input.head());
        if (!head.isOk()) {
            return GitResult.of(head.outcome(), head.detail());
        }
        var base = GitIdentity.resolveCommit(repository, input.base());
        if (!base.isOk()) {
            return GitResult.of(base.outcome(), base.detail());
        }
        try (RevWalk walk = new RevWalk(repository)) {
            walk.setTreeFilter(AndTreeFilter.create(PathFilterGroup.createFromStrings(prefixes), TreeFilter.ANY_DIFF));
            walk.setRewriteParents(false);
            walk.markStart(walk.parseCommit(Objects.requireNonNull(head.value(), "head")));
            walk.markUninteresting(walk.parseCommit(Objects.requireNonNull(base.value(), "base")));
            var commits = new ArrayList<LoggedCommit>();
            int limit = Math.max(1, input.maxCount());
            for (RevCommit commit : walk) {
                // history simplification above prunes merges treesame to any parent; for any remaining merge, retain
                // only the intersection of per-parent diffs (paths in which the merge differs from each parent)
                var changed = changedPaths(repository, walk, commit, prefixes);
                if (!changed.isEmpty()) {
                    commits.add(new LoggedCommit(commitInfo(commit), changed));
                    if (commits.size() >= limit) {
                        break;
                    }
                }
            }
            return GitResult.ok(List.copyOf(commits));
        }
    }

    /**
     * The paths of a commit under one of the prefixes in which the commit differs from each of its parents — the
     * intersection of the per-parent diffs under the prefixes (or against the empty tree for a root commit).
     */
    private static List<String> changedPaths(Repository repository, RevWalk revWalk, RevCommit commit,
            List<String> prefixes) throws IOException {
        if (commit.getParentCount() == 0) {
            return List.copyOf(diffPaths(repository, commit.getTree(), null, prefixes));
        }
        var paths = diffPaths(repository, commit.getTree(), revWalk.parseCommit(commit.getParent(0)).getTree(),
                prefixes);
        for (int index = 1; index < commit.getParentCount() && !paths.isEmpty(); index++) {
            paths.retainAll(diffPaths(repository, commit.getTree(),
                    revWalk.parseCommit(commit.getParent(index)).getTree(), prefixes));
        }
        return List.copyOf(paths);
    }

    private static Set<String> diffPaths(Repository repository, RevTree commitTree, @Nullable RevTree parentTree,
            List<String> prefixes) throws IOException {
        try (TreeWalk walk = new TreeWalk(repository)) {
            walk.addTree(commitTree);
            if (parentTree != null) {
                walk.addTree(parentTree);
            } else {
                walk.addTree(new EmptyTreeIterator());
            }
            walk.setRecursive(true);
            walk.setFilter(PathFilterGroup.createFromStrings(prefixes));
            var paths = new TreeSet<String>();
            for (var entry : DiffEntry.scan(walk)) {
                paths.add(entry.getChangeType() == DiffEntry.ChangeType.DELETE ? entry.getOldPath()
                        : entry.getNewPath());
            }
            return paths;
        }
    }
}
