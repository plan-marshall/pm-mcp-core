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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.provider.git.GitOperations.CaptureRefWriteInput;
import de.planmarshall.provider.git.GitOperations.ReadFileInput;
import de.planmarshall.provider.git.GitOperations.ReadTreeAtInput;
import de.planmarshall.provider.git.GitOperations.TreeEntry;
import de.planmarshall.provider.git.testing.generators.GitGenerators;

/**
 * {@code git.capture-snapshot} and {@code git.capture-ref-write}: a staged, an unstaged and an untracked file are all in
 * the snapshot's tree and an ignored file is not; the index file, {@code HEAD} and the ref list stay byte-equal; the ref
 * is written, written again with the same id without a change and refused with another id; an unborn {@code HEAD} is
 * {@code UNBORN_HEAD}.
 * <p>
 * The contents and the plan id are generated; the paths and the ref namespace {@code refs/pm-mcp/captures/} are the
 * fixture's contract (the namespace is the specification's). The repository's identity is configured by the fixture, so the
 * snapshot commit carries one.
 */
@EnableGeneratorController
@DisplayName("JGitOperations (native git variant): the capture snapshot and its ref")
class JGitOperationsSnapshotTest extends JGitOperationsFixtures {

    @BeforeEach
    void configureIdentity() throws Exception {
        try (var jgit = Git.open(repo.toFile())) {
            var config = jgit.getRepository().getConfig();
            config.setString("user", null, "name", author.name());
            config.setString("user", null, "email", author.email());
            config.save();
        }
    }

    @Test
    @DisplayName("the snapshot holds the staged, the unstaged and the untracked state, never an ignored file")
    void snapshotHoldsTheWorktreeState() throws Exception {
        write(".gitignore", "ignored.txt\n");
        commit(text());
        var staged = text();
        write("staged.txt", staged);
        try (var jgit = Git.open(repo.toFile())) {
            jgit.add().addFilepattern("staged.txt").call();
        }
        var unstaged = text();
        write("README.md", unstaged);
        var untracked = text();
        write("untracked.txt", untracked);
        write("ignored.txt", text());

        var result = git.captureSnapshot(repo);
        var tree = git.readTreeAt(new ReadTreeAtInput(repo, result.value(), null)).value();
        var info = git.open(repo).value();

        assertAll(result.detail(),
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the snapshot commit is written"),
                () -> assertTrue(has(tree, "staged.txt"), "the staged file is in the snapshot tree"),
                () -> assertTrue(has(tree, "untracked.txt"), "the untracked file is in the snapshot tree"),
                () -> assertTrue(has(tree, "README.md"), "the tracked file is in the snapshot tree"),
                () -> assertFalse(has(tree, "ignored.txt"), "the ignored file is not in the snapshot tree"),
                () -> assertEquals(unstaged, content(info.commonDir(), result.value(), "README.md"),
                        "the unstaged content is the worktree content"),
                () -> assertEquals(untracked, content(info.commonDir(), result.value(), "untracked.txt"),
                        "the untracked content is the worktree content"),
                () -> assertEquals(staged, content(info.commonDir(), result.value(), "staged.txt"),
                        "the staged content is the worktree content"));
    }

    @Test
    @DisplayName("the snapshot leaves the index, HEAD and the ref list untouched")
    void snapshotLeavesTheRepositoryState() throws Exception {
        write("staged.txt", text());
        try (var jgit = Git.open(repo.toFile())) {
            jgit.add().addFilepattern("staged.txt").call();
        }
        write("README.md", text());
        write("untracked.txt", text());
        var info = git.open(repo).value();
        var indexBefore = Files.readAllBytes(info.gitDir().resolve("index"));
        var headBefore = Files.readAllBytes(info.gitDir().resolve(Constants.HEAD));
        var refsBefore = refs();

        var result = git.captureSnapshot(repo);
        var indexAfter = Files.readAllBytes(info.gitDir().resolve("index"));
        var headAfter = Files.readAllBytes(info.gitDir().resolve(Constants.HEAD));
        var refsAfter = refs();

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the snapshot commit is written"),
                () -> assertArrayEquals(indexBefore, indexAfter,
                        "the index file is byte-equal before and after"),
                () -> assertArrayEquals(headBefore, headAfter, "HEAD is byte-equal before and after"),
                () -> assertEquals(refsBefore, refsAfter, "the ref list is unchanged by the snapshot"));
    }

    @Test
    @DisplayName("a clean tree still answers a commit")
    void cleanTreeAnswersACommit() {
        var result = git.captureSnapshot(repo);

        assertAll(result.detail(),
                () -> assertEquals(GitOutcome.OK, result.outcome(), "a clean tree still answers a snapshot"),
                () -> assertTrue(result.value().matches("[0-9a-f]{40}"), "the snapshot is a full commit id"));
    }

    @Test
    @DisplayName("the capture ref is written, idempotent and refused on another id")
    void captureRefWrite() throws Exception {
        var planId = names.next();
        var snapshot = git.captureSnapshot(repo).value();
        var other = git.open(repo).value().head();

        var written = git.captureRefWrite(new CaptureRefWriteInput(repo, planId, snapshot));
        var afterFirstWrite = refValue("refs/pm-mcp/captures/" + planId);
        var repeated = git.captureRefWrite(new CaptureRefWriteInput(repo, planId, snapshot));
        var refused = git.captureRefWrite(new CaptureRefWriteInput(repo, planId, other));
        var afterRefusal = refValue("refs/pm-mcp/captures/" + planId);

        assertAll(
                () -> assertEquals(GitOutcome.OK, written.outcome(), "the capture ref is written"),
                () -> assertEquals("refs/pm-mcp/captures/" + planId, written.value(), "the ref carries its namespace"),
                () -> assertEquals(GitOutcome.OK, repeated.outcome(), "a repeated write is idempotent"),
                () -> assertEquals(snapshot, afterFirstWrite, "the ref still names the snapshot"),
                () -> assertEquals(GitOutcome.ALREADY_EXISTS, refused.outcome(),
                        "another id is refused, never overwritten"),
                () -> assertEquals(snapshot, afterRefusal, "the refused write leaves the ref as it was"));
    }

    @Test
    @DisplayName("an unborn HEAD is a closed outcome")
    void unbornHead() throws Exception {
        var root = Files.createDirectory(temp.resolve(names.next()));
        git.init(root, names.next());

        var result = git.captureSnapshot(root);

        assertAll("the unborn head",
                () -> assertEquals(GitOutcome.FAILED, result.outcome(), "an unborn head is a closed outcome"),
                () -> assertTrue(result.detail().startsWith("unborn head:"), "the detail names the unborn head"));
    }

    @Test
    @DisplayName("a plan id that derives no ref name is refused")
    void refusedPlanId() {
        var head = git.open(repo).value().head();

        var result = git.captureRefWrite(new CaptureRefWriteInput(repo, "a/../b", head));

        assertEquals(GitOutcome.PATH_REFUSED, result.outcome(), "a plan id that derives no ref is refused");
    }

    @Test
    @DisplayName("an empty plan id is refused with the fixed non-blank detail")
    void emptyPlanIdIsRefused() {
        var head = git.open(repo).value().head();

        var result = git.captureRefWrite(new CaptureRefWriteInput(repo, "", head));
        // "empty path" is the contract: the fixed wording a blank path answers with

        assertAll(
                () -> assertEquals(GitOutcome.PATH_REFUSED, result.outcome(), "the empty plan id is refused"),
                () -> assertEquals("empty path", result.detail(), "the refusal names the empty plan id"));
    }

    @Test
    @DisplayName("a commit the repository does not hold is an unknown revision")
    void unknownCommit() {
        var planId = names.next();

        var result = git.captureRefWrite(new CaptureRefWriteInput(repo, planId,
                GitGenerators.commitIds().next()));

        assertEquals(GitOutcome.NOT_FOUND, result.outcome(), "an absent commit is an unknown revision");
    }

    @Test
    @DisplayName("a full id that is no commit is refused")
    void nonCommitId() {
        var blob = git.readTreeAt(new ReadTreeAtInput(repo, HEAD, null)).value().stream()
                .filter(entry -> "README.md".equals(entry.path())).findFirst().orElseThrow().objectId();

        var result = git.captureRefWrite(new CaptureRefWriteInput(repo, names.next(), blob));

        assertEquals(GitOutcome.NOT_FOUND, result.outcome(), "a blob id is no commit for the capture ref");
    }

    @Test
    @DisplayName("a parent link that leaves the worktree is never followed")
    void parentLinkIsNeverFollowed() throws Exception {
        write("inside/kept.txt", text());
        commit(text());
        var outside = Files.createDirectories(temp.resolve(names.next()));
        var marker = text();
        Files.writeString(outside.resolve("kept.txt"), marker, StandardCharsets.UTF_8);
        Files.delete(repo.resolve("inside/kept.txt"));
        Files.delete(repo.resolve("inside"));
        Files.createSymbolicLink(repo.resolve("inside"), outside);

        var result = git.captureSnapshot(repo);
        var info = git.open(repo).value();
        var tree = git.readTreeAt(new ReadTreeAtInput(repo, result.value(), null)).value();
        var snapshotContent = has(tree, "inside/kept.txt")
                ? content(info.commonDir(), result.value(), "inside/kept.txt") : "";

        assertAll(result.detail(),
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the snapshot of the linked tree is written"),
                () -> assertNotEquals(marker, snapshotContent,
                        "the snapshot never holds content from outside the worktree"));
    }

    @Test
    @DisplayName("a directory replacing a tracked file drops the file and captures descendants")
    void directoryReplacingTrackedFile() throws Exception {
        // fixture paths: tracked file replaced by directory holding an untracked descendant
        write("d", text());
        commit(text());
        Files.delete(repo.resolve("d"));
        Files.createDirectories(repo.resolve("d"));
        var descendant = text();
        write("d/x", descendant);

        var result = git.captureSnapshot(repo);
        var info = git.open(repo).value();
        var tree = git.readTreeAt(new ReadTreeAtInput(repo, result.value(), null)).value();

        assertAll(result.detail(),
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the snapshot commit is written"),
                () -> assertFalse(has(tree, "d"), "the replaced tracked file is dropped"),
                () -> assertTrue(has(tree, "d/x"), "the untracked file below the directory is kept"),
                () -> assertEquals(descendant, content(info.commonDir(), result.value(), "d/x"),
                        "the captured content matches the worktree file"));
    }

    @Test
    @DisplayName("a tracked gitlink directory stays untouched in the snapshot tree")
    void gitlinkDirectoryIsKeptUntouched() throws Exception {
        var targetId = git.open(repo).value().head();
        try (var jgit = Git.open(repo.toFile())) {
            var dirCache = jgit.getRepository().lockDirCache();
            var builder = dirCache.builder();
            for (int index = 0; index < dirCache.getEntryCount(); index++) {
                builder.add(dirCache.getEntry(index));
            }
            // fixture path: tracked submodule entry in the index with a matching directory on disk
            var gitlink = new DirCacheEntry("sub");
            gitlink.setFileMode(FileMode.GITLINK);
            gitlink.setObjectId(ObjectId.fromString(targetId));
            builder.add(gitlink);
            builder.commit();
            jgit.commit().setMessage(text()).call();
        }
        Files.createDirectories(repo.resolve("sub"));

        var result = git.captureSnapshot(repo);
        FileMode capturedMode;
        try (var jgit = Git.open(repo.toFile());
             var revWalk = new RevWalk(jgit.getRepository());
             var walk = TreeWalk.forPath(jgit.getRepository(), "sub",
                     revWalk.parseCommit(ObjectId.fromString(result.value())).getTree())) {
            capturedMode = walk == null ? FileMode.MISSING : walk.getFileMode(0);
        }

        assertAll(result.detail(),
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the snapshot with gitlink is written"),
                () -> assertEquals(FileMode.GITLINK, capturedMode, "the gitlink directory keeps its mode"));
    }

    @Test
    @DisplayName("a regular file replacing a tracked directory replaces its descendants")
    void fileReplacingTrackedDirectory() throws Exception {
        // fixture paths: tracked directory entry replaced by a regular file at the directory name
        write("dir/tracked.txt", text());
        commit(text());
        Files.delete(repo.resolve("dir/tracked.txt"));
        Files.delete(repo.resolve("dir"));
        var replacement = text();
        write("dir", replacement);

        var result = git.captureSnapshot(repo);
        var info = git.open(repo).value();
        var tree = git.readTreeAt(new ReadTreeAtInput(repo, result.value(), null)).value();

        assertAll(result.detail(),
                () -> assertEquals(GitOutcome.OK, result.outcome(),
                        "the snapshot replacing directory succeeds"),
                () -> assertTrue(has(tree, "dir"), "the regular file replaces the directory"),
                () -> assertFalse(has(tree, "dir/tracked.txt"),
                        "the tracked file below directory is gone"),
                () -> assertEquals(replacement, content(info.commonDir(), result.value(), "dir"),
                        "the replacing file matches worktree bytes"));
    }

    @Test
    @DisplayName("a regular file replacing a directory with a tracked gitlink clears the gitlink entry")
    void fileReplacingTrackedDirectoryWithGitlink() throws Exception {
        // fixture paths: tracked gitlink under directory d/ replaced by regular file d
        var targetId = git.open(repo).value().head();
        try (var jgit = Git.open(repo.toFile())) {
            var dirCache = jgit.getRepository().lockDirCache();
            var builder = dirCache.builder();
            for (int index = 0; index < dirCache.getEntryCount(); index++) {
                builder.add(dirCache.getEntry(index));
            }
            var gitlink = new DirCacheEntry("d/sub");
            gitlink.setFileMode(FileMode.GITLINK);
            gitlink.setObjectId(ObjectId.fromString(targetId));
            builder.add(gitlink);
            builder.commit();
            jgit.commit().setMessage(text()).call();
        }
        var replacement = text();
        write("d", replacement);

        var result = git.captureSnapshot(repo);
        var info = git.open(repo).value();
        var tree = git.readTreeAt(new ReadTreeAtInput(repo, result.value(), null)).value();

        assertAll(result.detail(),
                () -> assertEquals(GitOutcome.OK, result.outcome(),
                        "snapshot replacing gitlink dir succeeds"),
                () -> assertTrue(has(tree, "d"), "replacing file enters the snapshot"),
                () -> assertFalse(has(tree, "d/sub"), "tracked gitlink descendant is cleared"),
                () -> assertEquals(replacement, content(info.commonDir(), result.value(), "d"),
                        "replacing file matches worktree bytes"));
    }

    @Test
    @DisplayName("a bare repository has no worktree and the snapshot answers a failure that names it")
    void bareRepositoryHasNoWorktree() throws Exception {
        write("tracked.txt", text());
        commit(text());
        // generated bare repository directory name with standard .git suffix
        Path bare = temp.resolve(names.next() + ".git");
        try (var clone = Git.cloneRepository().setURI(repo.toUri().toString()).setBare(true)
                     .setDirectory(bare.toFile()).call()) {
            // the clone does not inherit the fixture's identity, and the snapshot asks for one before it reads the index
            var config = clone.getRepository().getConfig();
            config.setString("user", null, "name", author.name());
            config.setString("user", null, "email", author.email());
            config.save();

            var result = git.captureSnapshot(bare);

            assertAll(result.detail(),
                    () -> assertEquals(GitOutcome.FAILED, result.outcome(), "a bare root yields no snapshot"),
                    () -> assertTrue(result.detail().contains("no worktree"),
                            "the detail names the missing worktree"));
        }
    }

    private static boolean has(List<TreeEntry> entries, String path) {
        return entries.stream().anyMatch(entry -> entry.path().equals(path));
    }

    private String content(Path commonDir, String commit, String path) {
        return new String(git.readFile(new ReadFileInput(commonDir, commit, path)).value(), StandardCharsets.UTF_8);
    }

    private String refValue(String ref) throws IOException {
        try (var jgit = Git.open(repo.toFile())) {
            Ref found = jgit.getRepository().exactRef(ref);
            return found == null || found.getObjectId() == null ? "" : found.getObjectId().name();
        }
    }

    private Map<String, String> refs() throws IOException {
        try (var jgit = Git.open(repo.toFile())) {
            var listed = new TreeMap<String, String>();
            for (var ref : jgit.getRepository().getRefDatabase().getRefs()) {
                listed.put(ref.getName(), ref.getObjectId() == null ? "" : ref.getObjectId().name());
            }
            return listed;
        }
    }
}
