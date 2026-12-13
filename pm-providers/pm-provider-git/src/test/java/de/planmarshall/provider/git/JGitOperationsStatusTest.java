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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.TreeSet;
import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code git.status} on an initialised repository: the flat sorted sets of two changed, two deleted and four untracked
 * paths (an untracked directory expanded per file), a conflicting and an ignored path, the ignored directory collapsed
 * as git reports it, the ignored set empty unless asked, the working-tree digest hashing the union of the four
 * non-ignored sets, and a path that is no worktree refused.
 */
@EnableGeneratorController
@DisplayName("JGitOperations (native git variant): the status sets and the ignored listing")
class JGitOperationsStatusTest extends JGitOperationsFixtures {

    /** The ignored file name and directory name are the fixture's own; only their ignore status is the contract. */
    private static final String IGNORED_FILE = "ignored.txt";
    private static final String IGNORED_DIR = "ignoredDir";

    @Test
    @DisplayName("reports each member of the status, sorted, the ignored directory collapsed")
    void reportsEverySet() throws Exception {
        write(".gitignore", IGNORED_FILE + "\n" + IGNORED_DIR + "/\n");
        write("changed.txt", text());
        write("also-changed.txt", text());
        write("deleted.txt", text());
        write("also-deleted.txt", text());
        write("conflict.txt", text());
        commit(text());
        conflict("conflict.txt");
        Files.writeString(repo.resolve("changed.txt"), text(), StandardCharsets.UTF_8);
        Files.writeString(repo.resolve("also-changed.txt"), text(), StandardCharsets.UTF_8);
        Files.delete(repo.resolve("deleted.txt"));
        Files.delete(repo.resolve("also-deleted.txt"));
        write("untracked.txt", text());
        write("another-untracked.txt", text());
        write("untrackedDir/inside-a.txt", text());
        write("untrackedDir/inside-b.txt", text());
        write(IGNORED_FILE, text());
        write(IGNORED_DIR + "/inside.txt", text());

        var status = git.status(new GitOperations.StatusInput(repo, true)).value();

        assertAll(
                () -> assertEquals(List.of("also-changed.txt", "changed.txt"), List.copyOf(status.changed()),
                        "the worktree changes are sorted in changed"),
                () -> assertEquals(List.of("also-deleted.txt", "deleted.txt"), List.copyOf(status.deleted()),
                        "the missing files are sorted in deleted"),
                () -> assertEquals(List.of("another-untracked.txt", "untracked.txt", "untrackedDir/inside-a.txt",
                                "untrackedDir/inside-b.txt"), List.copyOf(status.untracked()),
                        "each untracked file is listed individually and sorted"),
                () -> assertEquals(List.of("conflict.txt"), List.copyOf(status.conflicting()),
                        "the merge conflict is reported"),
                () -> assertEquals(List.of(IGNORED_FILE, IGNORED_DIR + "/"), List.copyOf(status.ignored()),
                        "the ignored file and the collapsed directory are sorted"));
    }

    @Test
    @DisplayName("lists no ignored path unless it is asked for")
    void ignoredOnlyWhenAsked() throws Exception {
        write(".gitignore", IGNORED_FILE + "\n");
        commit(text());
        write(IGNORED_FILE, text());

        var withoutIgnored = git.status(new GitOperations.StatusInput(repo, false)).value();
        var withIgnored = git.status(new GitOperations.StatusInput(repo, true)).value();

        assertAll(
                () -> assertTrue(withoutIgnored.ignored().isEmpty(), "the ignored set is empty unless asked"),
                () -> assertEquals(List.of(IGNORED_FILE), List.copyOf(withIgnored.ignored()),
                        "the asked listing carries the ignored file"));
    }

    @Test
    @DisplayName("the working-tree digest hashes the union of the four non-ignored sets")
    void digestIsTheUnionOfTheSets() throws Exception {
        write("changed.txt", text());
        write("deleted.txt", text());
        commit(text());
        Files.writeString(repo.resolve("changed.txt"), text(), StandardCharsets.UTF_8);
        Files.delete(repo.resolve("deleted.txt"));
        write("untracked.txt", text());
        var head = git.open(repo).value().head();

        var status = git.status(new GitOperations.StatusInput(repo, false)).value();
        var union = new TreeSet<String>();
        union.addAll(status.changed());
        union.addAll(status.deleted());
        union.addAll(status.untracked());
        union.addAll(status.conflicting());

        assertEquals(WorktreeShaDigest.digest(head, repo, union), git.worktreeSha(repo).value().digest(),
                "the digest hashes the union of the status sets");
    }

    @Test
    @DisplayName("reports a directory outside any repository")
    void notARepository() throws Exception {
        Path plain = Files.createDirectories(temp.resolve(names.next()));

        assertEquals(GitOutcome.NOT_A_REPOSITORY, git.status(new GitOperations.StatusInput(plain, false)).outcome(),
                "the status refuses a plain directory");
    }

    @Test
    @DisplayName("a bare repository has no worktree and is refused")
    void bareRepository() throws Exception {
        Path bare = temp.resolve(names.next() + ".git");
        try (var _ = Git.init().setBare(true).setDirectory(bare.toFile()).call()) {
            var result = git.status(new GitOperations.StatusInput(bare, false));

            assertEquals(GitOutcome.NOT_A_REPOSITORY, result.outcome(), "a bare repository has no status");
        }
    }

    /**
     * Builds an unresolved merge of {@code path}: a commit on a second branch, a different commit on the fixture branch,
     * and their merge, whose conflict stays in the index and the worktree.
     */
    private void conflict(String path) throws Exception {
        var other = names.next();
        try (var jgit = Git.open(repo.toFile())) {
            jgit.branchCreate().setName(other).call();
            jgit.checkout().setName(other).call();
            Files.writeString(repo.resolve(path), text(), StandardCharsets.UTF_8);
            jgit.add().addFilepattern(path).call();
            commitThroughGit(jgit);
            jgit.checkout().setName(branch).call();
            Files.writeString(repo.resolve(path), text(), StandardCharsets.UTF_8);
            jgit.add().addFilepattern(path).call();
            commitThroughGit(jgit);
            var merge = jgit.merge().include(jgit.getRepository().resolve(other)).call();
            assertTrue(merge.getConflicts() != null && merge.getConflicts().containsKey(path),
                    "the merge leaves the conflict in the index");
        }
    }
}
