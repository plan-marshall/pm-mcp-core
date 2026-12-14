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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.provider.git.GitOperations.ChangeKind;
import de.planmarshall.provider.git.GitOperations.ChangedFile;
import de.planmarshall.provider.git.GitOperations.DiffHunk;
import de.planmarshall.provider.git.GitOperations.DiffInput;
import de.planmarshall.provider.git.GitOperations.TreeEntryKind;

/**
 * {@code git.diff} between two revisions: the coordinates of two hunks, an added and a deleted file, a mode-only change,
 * a symbolic link and a submodule with their entry kind and no hunk, a rename as a deletion and an addition, a binary
 * file, the path filter, the glob and escaping refusals, the whole tree, two equal revisions, the ambiguous and unknown
 * revisions, and the untouched worktree.
 * <p>
 * The branch names and most contents are generated; the paths, the hunk coordinates and the few contents a case needs
 * literal are the fixture's contract, because they are what the case asserts (a unified diff header without context
 * lines).
 */
@EnableGeneratorController
@DisplayName("JGitOperations (native git variant): the diff between two revisions")
class JGitOperationsDiffTest extends JGitOperationsFixtures {

    /** The length of an abbreviated commit id: a boundary of the identity rule. */
    private static final int ABBREVIATED = 8;

    @Test
    @DisplayName("a modification with two hunks gives their exact coordinates")
    void twoHunks() throws Exception {
        var base = committed(Map.of("shared.txt", lines()));
        var head = committed(Map.of("shared.txt", linesReplaced(1, 18)));

        var result = diff(base, head, List.of());

        assertAll(result.detail(),
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the two-hunk diff of the file is read"),
                () -> assertEquals(List.of(new DiffHunk(2, 1, 2, 1), new DiffHunk(19, 1, 19, 1)),
                        only(result.value(), "shared.txt").hunks(),
                        "both hunks carry their exact coordinates"),
                () -> assertEquals(2, only(result.value(), "shared.txt").linesAdded(), "two lines are added here"),
                () -> assertEquals(2, only(result.value(), "shared.txt").linesRemoved(), "two lines are removed"));
    }

    @Test
    @DisplayName("an added and a deleted file are named with their kind")
    void addedAndDeleted() throws Exception {
        var base = committed(Map.of("deleted.txt", "one\ntwo\n"));
        var head = committed(Map.of("added.txt", "one\n"), List.of("deleted.txt"));

        var result = diff(base, head, List.of());

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the added and deleted diff is read"),
                () -> assertEquals(ChangeKind.ADDED, only(result.value(), "added.txt").changeKind(),
                        "the new file is an addition"),
                () -> assertEquals(List.of(new DiffHunk(0, 0, 1, 1)), only(result.value(), "added.txt").hunks(),
                        "an addition starts at the empty old range"),
                () -> assertEquals(ChangeKind.DELETED, only(result.value(), "deleted.txt").changeKind(),
                        "the removed file is a deletion"),
                () -> assertEquals(List.of(new DiffHunk(1, 2, 0, 0)), only(result.value(), "deleted.txt").hunks(),
                        "a deletion ends at the empty new range"));
    }

    @Test
    @DisplayName("a mode-only change is modified with no hunk")
    void modeOnlyChange() throws Exception {
        var base = committed(Map.of("script.txt", "echo\n"));
        Files.setPosixFilePermissions(repo.resolve("script.txt"),
                PosixFilePermissions.fromString("rwxr-xr-x"));
        var head = commit(text()).id();
        Files.setPosixFilePermissions(repo.resolve("script.txt"),
                PosixFilePermissions.fromString("rw-r--r--"));

        var result = diff(base, head, List.of());

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the mode-only diff is read"),
                () -> assertEquals(ChangeKind.MODIFIED, only(result.value(), "script.txt").changeKind(),
                        "a mode change is a modification"),
                () -> assertEquals(List.of(), only(result.value(), "script.txt").hunks(), "a mode change has no hunk"),
                () -> assertEquals(0, only(result.value(), "script.txt").linesAdded(), "a mode change adds no line"));
    }

    @Test
    @DisplayName("a symbolic link and a submodule carry their entry kind and no hunk")
    void linkAndSubmodule() throws Exception {
        var base = committed(Map.of("seed.txt", text()));
        var link = names.next();
        var submodule = names.next();
        Path nested = repo.resolve(submodule);
        try (var inner = Git.init().setDirectory(nested.toFile()).call()) {
            Files.writeString(nested.resolve(file()), text(), StandardCharsets.UTF_8);
            inner.add().addFilepattern(".").call();
            commitThroughGit(inner);
            Files.createSymbolicLink(repo.resolve(link), Path.of("seed.txt"));
            try (var outer = Git.open(repo.toFile())) {
                outer.add().addFilepattern(link).call();
                recordGitlink(outer.getRepository(), inner.getRepository(), submodule);
                commitThroughGit(outer);
            }
        }
        var head = git.open(repo).value().head();

        var result = diff(base, head, List.of());

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the link and submodule diff is read"),
                () -> assertEquals(TreeEntryKind.SYMLINK, only(result.value(), link).entryKind(),
                        "the symbolic link is a link entry"),
                () -> assertEquals(List.of(), only(result.value(), link).hunks(), "a link carries no hunk"),
                () -> assertEquals(TreeEntryKind.SUBMODULE, only(result.value(), submodule).entryKind(),
                        "the submodule is a submodule entry"),
                () -> assertEquals(List.of(), only(result.value(), submodule).hunks(), "a submodule has no hunk"));
    }

    @Test
    @DisplayName("a rename is a deletion and an addition, never one entry")
    void renameAsDeleteAndAdd() throws Exception {
        var base = committed(Map.of("before.txt", text()));
        var content = Files.readString(repo.resolve("before.txt"), StandardCharsets.UTF_8);
        var head = committed(Map.of("after.txt", content), List.of("before.txt"));

        var result = diff(base, head, List.of());

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the rename diff is read"),
                () -> assertEquals(2, result.value().size(), "a rename is two entries"),
                () -> assertEquals(ChangeKind.DELETED, only(result.value(), "before.txt").changeKind(),
                        "the source of the rename is a deletion"),
                () -> assertEquals(ChangeKind.ADDED, only(result.value(), "after.txt").changeKind(),
                        "the target of the rename is an addition"));
    }

    @Test
    @DisplayName("a binary file is named and counts no line")
    void binaryFile() throws Exception {
        var base = committed(Map.of("binary.bin", binary(0)));
        var head = committed(Map.of("binary.bin", binary(1)));

        var result = diff(base, head, List.of());

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the binary diff is read"),
                () -> assertTrue(only(result.value(), "binary.bin").binary(), "the file is reported binary"),
                () -> assertEquals(List.of(), only(result.value(), "binary.bin").hunks(), "a binary file has no hunk"),
                () -> assertEquals(0, only(result.value(), "binary.bin").linesAdded(), "a binary file adds no line"),
                () -> assertEquals(0, only(result.value(), "binary.bin").linesRemoved(),
                        "a binary file removes no line"));
    }

    @Test
    @DisplayName("the path filter narrows the result to a segment")
    void pathFilter() throws Exception {
        var base = committed(Map.of("seed.txt", text()));
        var head = committed(Map.of("src/a.txt", text(), "src2/b.txt", text()), List.of("seed.txt"));

        var result = diff(base, head, List.of("src"));

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the filtered diff is read"),
                () -> assertEquals(List.of("src/a.txt"), paths(result.value()), "the prefix lists src only"));
    }

    @Test
    @DisplayName("a glob and an escaping path are refused")
    void refusedPaths() throws Exception {
        var base = committed(Map.of("seed.txt", text()));
        var head = committed(Map.of("src/a.txt", text()));

        var glob = diff(base, head, List.of("src/*"));
        var escaping = diff(base, head, List.of("../outside"));

        assertAll(
                () -> assertEquals(GitOutcome.PATH_REFUSED, glob.outcome(), "a glob is no literal prefix"),
                () -> assertEquals(GitOutcome.PATH_REFUSED, escaping.outcome(), "an escaping path is refused"));
    }

    @Test
    @DisplayName("an empty path set lists the whole tree and equal revisions nothing")
    void emptyPathsAndEqualRevisions() throws Exception {
        var base = committed(Map.of("kept.txt", text()));
        var head = committed(Map.of("first.txt", text(), "second.txt", text()));

        var whole = diff(base, head, List.of());
        var equal = diff(base, base, List.of());

        assertAll(
                () -> assertEquals(GitOutcome.OK, whole.outcome(), "the whole-tree diff is read"),
                () -> assertEquals(List.of("first.txt", "second.txt"), paths(whole.value()),
                        "the empty set lists every changed path"),
                () -> assertEquals(GitOutcome.OK, equal.outcome(), "the equal-revision diff is read"),
                () -> assertEquals(List.of(), equal.value(), "two equal revisions change nothing"));
    }

    @Test
    @DisplayName("an empty path is refused with the fixed non-blank detail")
    void emptyPathIsRefused() throws Exception {
        var base = committed(Map.of("seed.txt", text()));
        var head = committed(Map.of("src/a.txt", text()));

        var result = diff(base, head, List.of(""));
        // "empty path" is the contract: the fixed wording a blank path answers with

        assertAll(
                () -> assertEquals(GitOutcome.PATH_REFUSED, result.outcome(), "the empty path is refused"),
                () -> assertEquals("empty path", result.detail(), "the refusal names the empty path"));
    }

    @Test
    @DisplayName("an ambiguous revision is refused")
    void ambiguousRevision() throws Exception {
        var head = committed(Map.of("a.txt", text()));
        try (var jgit = Git.open(repo.toFile())) {
            jgit.branchCreate().setName(head).setStartPoint(head).call();
        }

        var result = diff(head, HEAD, List.of());

        assertEquals(GitOutcome.AMBIGUOUS, result.outcome(), "an ambiguous revision is refused");
    }

    @Test
    @DisplayName("an unknown revision is refused")
    void unknownRevision() {
        var result = git.diff(new DiffInput(repo, names.next(), HEAD, List.of()));

        assertEquals(GitOutcome.NOT_FOUND, result.outcome(), "an unknown revision is refused");
    }

    @Test
    @DisplayName("an abbreviated revision is refused, never widened")
    void abbreviatedRevision() {
        var head = git.open(repo).value().head();

        var result = git.diff(new DiffInput(repo, head.substring(0, ABBREVIATED), HEAD, List.of()));

        assertEquals(GitOutcome.NOT_FOUND, result.outcome(), "an abbreviated revision is never widened");
    }

    @Test
    @DisplayName("the diff reads the objects and leaves the worktree unchanged")
    void untouchedWorktree() throws Exception {
        var base = committed(Map.of("a.txt", "one\ntwo\n"));
        var head = committed(Map.of("a.txt", "one\nchanged\n"));
        var before = sha(repo);

        var result = diff(base, head, List.of());
        var after = sha(repo);

        assertAll(
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the diff of the fixture is read"),
                () -> assertEquals(before, after, "the worktree digest is unchanged by the diff"),
                () -> assertFalse(Files.readString(repo.resolve("a.txt"), StandardCharsets.UTF_8).isEmpty(),
                        "the worktree keeps the head content"));
    }

    private GitResult<List<ChangedFile>> diff(String oldRevision, String newRevision, List<String> paths) {
        return git.diff(new DiffInput(repo, oldRevision, newRevision, paths));
    }

    /** Writes and deletes the paths and commits them, answering the new head. */
    private String committed(Map<String, String> files) throws Exception {
        return committed(files, List.of());
    }

    /** Writes and deletes the paths and commits them, answering the new head. */
    private String committed(Map<String, String> files, List<String> deletes) throws Exception {
        for (var path : deletes) {
            Files.delete(repo.resolve(path));
        }
        for (var entry : files.entrySet()) {
            write(entry.getKey(), entry.getValue());
        }
        return commit(text()).id();
    }

    private static ChangedFile only(List<ChangedFile> files, String path) {
        return files.stream().filter(file -> file.path().equals(path)).findFirst()
                .orElseThrow(() -> new AssertionError("no changed file named " + path));
    }

    private static List<String> paths(List<ChangedFile> files) {
        return files.stream().map(ChangedFile::path).sorted().toList();
    }

    /** The 21 lines of the two-hunk fixture. */
    private static String lines() {
        var lines = new ArrayList<String>();
        for (var index = 0; index < 21; index++) {
            lines.add("line-" + index);
        }
        return String.join("\n", lines) + "\n";
    }

    /** The fixture's lines with the two named 0-based lines replaced. */
    private static String linesReplaced(int first, int second) {
        var lines = new ArrayList<>(List.of(lines().split("\n", -1)));
        lines.set(first, "changed-" + first);
        lines.set(second, "changed-" + second);
        return String.join("\n", lines);
    }

    /** The contents of a binary file, with a NUL byte so JGit's heuristic reports it binary. */
    private static String binary(int marker) {
        return "bin\u0000" + marker + "\u0000tail";
    }
}
