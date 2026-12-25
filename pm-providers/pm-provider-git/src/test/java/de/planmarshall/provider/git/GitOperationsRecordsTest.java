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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.net.URI;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The builders of the value records of {@link GitOperations} build the value the canonical constructor builds. The input
 * records that validate their components — {@code FetchCommitInput}, {@code ReadFileInput}, {@code WorktreeAddInput},
 * {@code StatusInput}, {@code MergeBaseInput}, {@code ReadTreeAtInput}, {@code BlameInput}, {@code DiffInput},
 * {@code LogRangeInput}, {@code MergePreviewInput} and {@code CaptureRefWriteInput} — validate them in the canonical
 * constructor; the builder carries the same refusal for the builder inputs proved here. Every value is generated; the
 * component names the refusal tests assert are contract vocabulary rather than test data.
 */
@EnableGeneratorController
@DisplayName("GitOperations value records")
class GitOperationsRecordsTest {

    private static String text() {
        return Generators.letterStrings(1, 20).next();
    }

    private static Path path() {
        return Path.of(text());
    }

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(0L, 1_900_000_000L).next());
    }

    private static GitOperations.Identity identity() {
        return new GitOperations.Identity(text(), text());
    }

    @Test
    @DisplayName("the fetch input builder builds the constructor value")
    void fetchCommitInputBuilderEqualsConstructor() {
        var cache = path();
        var url = text();
        var commit = text();
        var policy = new RemotePolicy(URI.create("https://" + text() + ".example"));

        var built = GitOperations.FetchCommitInput.builder()
                .cache(cache)
                .url(url)
                .commit(commit)
                .policy(policy)
                .build();
        var constructed = new GitOperations.FetchCommitInput(cache, url, commit, policy);

        assertEquals(constructed, built, "the builder builds the same fetch input");
    }

    @Test
    @DisplayName("the fetch input builder refuses a missing cache")
    void fetchCommitInputBuilderRefusesMissingCache() {
        var builder = GitOperations.FetchCommitInput.builder()
                .url(text())
                .commit(text())
                .policy(new RemotePolicy(null));
        var refusal = assertThrows(NullPointerException.class, builder::build,
                "the builder names the missing cache");

        assertEquals("cache", refusal.getMessage(), "the refusal names the missing cache");
    }

    @Test
    @DisplayName("the repository info builder builds the constructor value")
    void repositoryInfoBuilderEqualsConstructor() {
        var worktreeRoot = path();
        var gitDir = path();
        var commonDir = path();
        var head = text();
        var branch = text();
        var linked = Generators.booleans().next();

        var built = GitOperations.RepositoryInfo.builder()
                .worktreeRoot(worktreeRoot)
                .gitDir(gitDir)
                .commonDir(commonDir)
                .head(head)
                .branch(branch)
                .linked(linked)
                .build();
        var constructed = new GitOperations.RepositoryInfo(worktreeRoot, gitDir, commonDir, head, branch, linked);

        assertEquals(constructed, built, "the builder builds the same repository facts");
    }

    @Test
    @DisplayName("the worktree builder builds the constructor value")
    void worktreeBuilderEqualsConstructor() {
        var path = path();
        var name = text();
        var branch = text();
        var head = text();
        var main = Generators.booleans().next();
        var locked = Generators.booleans().next();
        var prunable = Generators.booleans().next();
        var lockReason = locked ? text() : null;
        var indexLocked = Generators.booleans().next();

        var built = GitOperations.Worktree.builder()
                .path(path)
                .name(name)
                .branch(branch)
                .head(head)
                .main(main)
                .locked(locked)
                .prunable(prunable)
                .lockReason(lockReason)
                .indexLocked(indexLocked)
                .build();
        var constructed = new GitOperations.Worktree(path, name, branch, head, main, locked, prunable, lockReason,
                indexLocked);

        assertEquals(constructed, built, "the builder builds the same worktree value");
    }

    @Test
    @DisplayName("the worktree add builder builds the constructor value")
    void worktreeAddInputBuilderEqualsConstructor() {
        var root = path();
        var path = path();
        var branch = text();
        var createBranch = Generators.booleans().next();
        var startPoint = text();

        var built = GitOperations.WorktreeAddInput.builder()
                .root(root)
                .path(path)
                .branch(branch)
                .createBranch(createBranch)
                .startPoint(startPoint)
                .build();
        var constructed = new GitOperations.WorktreeAddInput(root, path, branch, createBranch, startPoint);

        assertEquals(constructed, built, "the builder builds the same add input");
    }

    @Test
    @DisplayName("the worktree add builder refuses a missing root")
    void worktreeAddInputBuilderRefusesMissingRoot() {
        var builder = GitOperations.WorktreeAddInput.builder()
                .path(path())
                .createBranch(false)
                .startPoint(text());
        var refusal = assertThrows(NullPointerException.class, builder::build,
                "the builder names the missing root");

        assertEquals("root", refusal.getMessage(), "the refusal names the missing root");
    }

    @Test
    @DisplayName("the commit info builder builds the constructor value")
    void commitInfoBuilderEqualsConstructor() {
        var id = text();
        var parents = List.of(text());
        var author = identity();
        var authoredAt = instant();
        var committer = identity();
        var committedAt = instant();
        var message = text();

        var built = GitOperations.CommitInfo.builder()
                .id(id)
                .parents(parents)
                .author(author)
                .authoredAt(authoredAt)
                .committer(committer)
                .committedAt(committedAt)
                .message(message)
                .build();
        var constructed = new GitOperations.CommitInfo(id, parents, author, authoredAt, committer, committedAt,
                message);

        assertEquals(constructed, built, "the builder builds the same commit facts");
    }

    @Test
    @DisplayName("the remote input builder builds the constructor value")
    void remoteInputBuilderEqualsConstructor() {
        var root = path();
        var remote = text();
        var refSpecs = List.of(text());
        var credential = new GitOperations.GitCredential(text(), text().toCharArray());

        var built = GitOperations.RemoteInput.builder()
                .root(root)
                .remote(remote)
                .refSpecs(refSpecs)
                .credential(credential)
                .build();
        var constructed = new GitOperations.RemoteInput(root, remote, refSpecs, credential);

        assertEquals(constructed, built, "the builder builds the same remote input");
    }

    @Test
    @DisplayName("the push input builder builds the constructor value")
    void pushInputBuilderEqualsConstructor() {
        var root = path();
        var remote = text();
        var localRef = text();
        var remoteRef = text();
        var expectedRemoteHead = text();
        var credential = new GitOperations.GitCredential(text(), text().toCharArray());

        var built = GitOperations.PushInput.builder()
                .root(root)
                .remote(remote)
                .localRef(localRef)
                .remoteRef(remoteRef)
                .expectedRemoteHead(expectedRemoteHead)
                .credential(credential)
                .build();
        var constructed = new GitOperations.PushInput(root, remote, localRef, remoteRef, expectedRemoteHead,
                credential);

        assertEquals(constructed, built, "the builder builds the same push input");
    }

    @Test
    @DisplayName("the commit input builder builds the constructor value")
    void commitInputBuilderEqualsConstructor() {
        var root = path();
        var message = text();
        var author = identity();
        var committer = identity();
        var paths = List.of(text());

        var built = GitOperations.CommitInput.builder()
                .root(root)
                .message(message)
                .author(author)
                .committer(committer)
                .paths(paths)
                .build();
        var constructed = new GitOperations.CommitInput(root, message, author, committer, paths);

        assertEquals(constructed, built, "the builder builds the same commit input");
    }

    @Test
    @DisplayName("the ref update builder builds the constructor value")
    void refUpdateBuilderEqualsConstructor() {
        var ref = text();
        var oldId = text();
        var newId = text();
        var status = text();

        var built = GitOperations.RefUpdate.builder()
                .ref(ref)
                .oldId(oldId)
                .newId(newId)
                .status(status)
                .build();
        var constructed = new GitOperations.RefUpdate(ref, oldId, newId, status);

        assertEquals(constructed, built, "the builder builds the same ref update");
    }

    @Test
    @DisplayName("the worktree status builder builds the constructor value")
    void worktreeStatusBuilderEqualsConstructor() {
        var changed = new TreeSet<>(List.of(text()));
        var deleted = new TreeSet<>(List.of(text()));
        var untracked = new TreeSet<>(List.of(text()));
        var conflicting = new TreeSet<>(List.of(text()));
        var ignored = new TreeSet<>(List.of(text()));

        var built = GitOperations.WorktreeStatus.builder()
                .changed(changed)
                .deleted(deleted)
                .untracked(untracked)
                .conflicting(conflicting)
                .ignored(ignored)
                .build();
        var constructed = new GitOperations.WorktreeStatus(changed, deleted, untracked, conflicting, ignored);

        assertEquals(constructed, built, "the builder builds the same status sets");
    }

    @Test
    @DisplayName("the blame input builder builds the constructor value")
    void blameInputBuilderEqualsConstructor() {
        var root = path();
        var revision = text();
        var file = text();
        var range = new GitOperations.LineRange(1, 2);

        var built = GitOperations.BlameInput.builder()
                .root(root)
                .revision(revision)
                .path(file)
                .range(range)
                .build();
        var constructed = new GitOperations.BlameInput(root, revision, file, range);

        assertEquals(constructed, built, "the builder builds the same blame input");
    }

    @Test
    @DisplayName("the blame input builder refuses a missing path")
    void blameInputBuilderRefusesMissingPath() {
        var builder = GitOperations.BlameInput.builder().root(path()).revision(text());
        var refusal = assertThrows(NullPointerException.class, builder::build,
                "the builder names the missing path");

        assertEquals("BlameInput.path", refusal.getMessage(), "the refusal names the missing path");
    }

    @Test
    @DisplayName("the blame line builder builds the constructor value")
    void blameLineBuilderEqualsConstructor() {
        var number = Generators.integers(1, 100).next();
        var originalPath = text();
        var commit = text();
        var author = identity();
        var committedAt = instant();

        var built = GitOperations.BlameLine.builder()
                .number(number)
                .originalPath(originalPath)
                .commit(commit)
                .author(author)
                .committedAt(committedAt)
                .build();
        var constructed = new GitOperations.BlameLine(number, originalPath, commit, author, committedAt);

        assertEquals(constructed, built, "the builder builds the same blame line");
    }

    @Test
    @DisplayName("the diff input builder builds the constructor value")
    void diffInputBuilderEqualsConstructor() {
        var root = path();
        var oldRevision = text();
        var newRevision = text();
        var paths = List.of(text());

        var built = GitOperations.DiffInput.builder()
                .root(root)
                .oldRevision(oldRevision)
                .newRevision(newRevision)
                .paths(paths)
                .build();
        var constructed = new GitOperations.DiffInput(root, oldRevision, newRevision, paths);

        assertEquals(constructed, built, "the builder builds the same diff input");
    }

    @Test
    @DisplayName("the diff input builder refuses a missing old revision")
    void diffInputBuilderRefusesMissingOldRevision() {
        var builder = GitOperations.DiffInput.builder().root(path()).newRevision(text());
        var refusal = assertThrows(NullPointerException.class, builder::build,
                "the builder names the missing revision");

        assertEquals("DiffInput.oldRevision", refusal.getMessage(), "the refusal names the missing revision");
    }

    @Test
    @DisplayName("the changed file builder builds the constructor value")
    void changedFileBuilderEqualsConstructor() {
        var path = text();
        var changeKind = GitOperations.ChangeKind.MODIFIED;
        var entryKind = GitOperations.TreeEntryKind.FILE;
        var binary = Generators.booleans().next();
        var linesAdded = Generators.integers(0, 100).next();
        var linesRemoved = Generators.integers(0, 100).next();
        var hunks = List.of(new GitOperations.DiffHunk(1, 1, 1, 1));

        var built = GitOperations.ChangedFile.builder()
                .path(path)
                .changeKind(changeKind)
                .entryKind(entryKind)
                .binary(binary)
                .linesAdded(linesAdded)
                .linesRemoved(linesRemoved)
                .hunks(hunks)
                .build();
        var constructed = new GitOperations.ChangedFile(path, changeKind, entryKind, binary, linesAdded, linesRemoved,
                hunks);

        assertEquals(constructed, built, "the builder builds the same changed file");
    }

    @Test
    @DisplayName("the diff hunk builder builds the constructor value")
    void diffHunkBuilderEqualsConstructor() {
        var oldStart = Generators.integers(0, 100).next();
        var oldCount = Generators.integers(0, 100).next();
        var newStart = Generators.integers(0, 100).next();
        var newCount = Generators.integers(0, 100).next();

        var built = GitOperations.DiffHunk.builder()
                .oldStart(oldStart)
                .oldCount(oldCount)
                .newStart(newStart)
                .newCount(newCount)
                .build();
        var constructed = new GitOperations.DiffHunk(oldStart, oldCount, newStart, newCount);

        assertEquals(constructed, built, "the builder builds the same hunk");
    }

    @Test
    @DisplayName("the range log input builder builds the constructor value")
    void logRangeInputBuilderEqualsConstructor() {
        var root = path();
        var head = text();
        var base = text();
        var prefixes = List.of(text());
        var maxCount = Generators.integers(1, 100).next();

        var built = GitOperations.LogRangeInput.builder()
                .root(root)
                .head(head)
                .base(base)
                .prefixes(prefixes)
                .maxCount(maxCount)
                .build();
        var constructed = new GitOperations.LogRangeInput(root, head, base, prefixes, maxCount);

        assertEquals(constructed, built, "the builder builds the same range log input");
    }

    @Test
    @DisplayName("the range log input builder refuses a missing base")
    void logRangeInputBuilderRefusesMissingBase() {
        var builder = GitOperations.LogRangeInput.builder().root(path()).head(text()).maxCount(1);
        var refusal = assertThrows(NullPointerException.class, builder::build, "the builder names the missing base");

        assertEquals("LogRangeInput.base", refusal.getMessage(), "the refusal names the missing base");
    }

    @Test
    @DisplayName("the diff input without paths reads the whole tree")
    void diffInputWithoutPathsIsEmpty() {
        var built = GitOperations.DiffInput.builder().root(path()).oldRevision(text()).newRevision(text()).build();

        assertEquals(List.of(), built.paths(), "an absent path list is the empty list");
    }

    @Test
    @DisplayName("the changed file without hunks carries none")
    void changedFileWithoutHunksIsEmpty() {
        var built = GitOperations.ChangedFile.builder().path(text()).changeKind(GitOperations.ChangeKind.ADDED)
                .entryKind(GitOperations.TreeEntryKind.FILE).build();

        assertEquals(List.of(), built.hunks(), "an absent hunk list is the empty list");
    }

    @Test
    @DisplayName("the range log input without prefixes carries none")
    void logRangeInputWithoutPrefixesIsEmpty() {
        var built = GitOperations.LogRangeInput.builder().root(path()).head(text()).base(text()).maxCount(1).build();

        assertEquals(List.of(), built.prefixes(), "an absent prefix list is the empty list");
    }

    @Test
    @DisplayName("the merge preview takes its flag from the list and copies it")
    void mergePreviewIsTiedToItsList() {
        var conflicted = new ArrayList<>(List.of(text()));

        var dirty = new GitOperations.MergePreview(false, conflicted);
        var clean = new GitOperations.MergePreview(true, List.of());
        conflicted.add(text());

        assertAll("the preview",
                () -> assertEquals(1, dirty.conflictedPaths().size(), "the list is copied, not shared"),
                () -> assertFalse(dirty.clean(), "a listed conflict is not clean"),
                () -> assertTrue(clean.clean(), "an empty list is clean"));
    }

    @Test
    @DisplayName("the merge preview refuses a flag that contradicts its list")
    void mergePreviewRefusesAContradiction() {
        var conflicted = List.of(text());

        var cleanWithConflict = assertThrows(IllegalArgumentException.class,
                () -> new GitOperations.MergePreview(true, conflicted), "a clean preview names a conflict");
        var dirtyWithout = assertThrows(IllegalArgumentException.class,
                () -> new GitOperations.MergePreview(false, List.of()), "a dirty preview names no conflict");

        assertAll("the refusals",
                () -> assertTrue(cleanWithConflict.getMessage().contains("MergePreview.clean"),
                        "the refusal names the flag"),
                () -> assertTrue(dirtyWithout.getMessage().contains("conflictedPaths"),
                        "the refusal names the list"));
    }
}
