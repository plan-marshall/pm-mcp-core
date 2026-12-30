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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * What git reports of a linked working tree beside its commit (Job Runtime Specification § What else a new tree needs),
 * over a real repository. The names of the ignore rules and of the secret are the contract.
 */
@EnableGeneratorController
@DisplayName("The status of a new working tree")
class GitTreeStatusTest extends JGitOperationsFixtures {

    private Path tree;
    private GitTreeStatus status;

    @BeforeEach
    void addTree() throws IOException {
        write(".gitignore", ".env*\n/generated/\n/worktrees/\n");
        write("src/app.txt", text());
        commit(text());
        tree = repo.resolve("worktrees").resolve(names.next());
        Files.createDirectories(tree.getParent());
        assertTrue(git.worktreeAdd(GitOperations.WorktreeAddInput.builder().root(repo).path(tree)
                .branch(names.next()).createBranch(true).startPoint(HEAD).build()).isOk(), "the linked worktree is added");
        status = new GitTreeStatus(git);
    }

    @Test
    @DisplayName("a new tree is at its commit, also with a file in an ignored directory")
    void newTree() throws IOException {
        var fresh = status.read(tree);
        Files.createDirectories(tree.resolve("generated"));
        Files.writeString(tree.resolve("generated/client.txt"), text());

        var setUp = status.read(tree);

        assertAll(
                () -> assertTrue(fresh.atCommit(), "a new tree holds its commit alone"),
                () -> assertTrue(setUp.atCommit(), "an ignored file changes nothing git reports"),
                () -> assertEquals(git.worktreeSha(tree).value().digest(), setUp.worktreeSha(),
                        "the digest is the one of the contract"));
    }

    @Test
    @DisplayName("a changed, a deleted and a new file and an ignored secret are named by their paths")
    void leftBehind() throws IOException {
        var before = status.read(tree).worktreeSha();
        Files.writeString(tree.resolve("src/app.txt"), "changed " + text());
        Files.delete(tree.resolve("README.md"));
        Files.writeString(tree.resolve("src/new.txt"), text());
        Files.writeString(tree.resolve("src/.env.local"), text());

        var after = status.read(tree);

        assertAll(
                () -> assertFalse(after.atCommit(), "the tree is no longer at its commit"),
                () -> assertEquals(List.of("README.md", "src/app.txt"), after.changed(), "both tracked files are named"),
                () -> assertEquals(List.of("src/new.txt"), after.untracked(), "the new file is named"),
                () -> assertEquals(List.of("src/.env.local"), after.secrets(), "the ignored secret is named"),
                () -> assertNotEquals(before, after.worktreeSha(), "the digest is another one"));
    }

    @Test
    @DisplayName("a directory git does not know cannot be read")
    void noRepository() throws IOException {
        var plain = Files.createDirectories(temp.resolve(names.next()));

        assertThrows(IOException.class, () -> status.read(plain), "an unread tree is never a clean one");
    }
}
