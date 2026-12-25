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

import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.planmarshall.core.spi.WithheldFilesPort;

/**
 * The ignored secret files of a real repository (Job Runtime Specification § Worker Read Set, _Ignored secret files are
 * withheld_): listed in the main checkout, in every linked worktree below it and in every further root; never a tracked
 * file, never the content of a directory ignored as a whole; a link with the untracked file it names; and a listing that
 * cannot be read is a failure, while a root without git has none. The file names are the contract: the compiled list.
 */
@EnableGeneratorController
@DisplayName("Withheld files of a git project")
class GitWithheldFilesTest extends JGitOperationsFixtures {

    private GitWithheldFiles withheld;

    @BeforeEach
    void ignoreSecrets() throws IOException {
        withheld = new GitWithheldFiles(git);
        write(".gitignore", ".env*\n*.key\n*.pem\n/target/\n/worktrees/\nplain.txt\nlinked*\n");
        commit(text());
        repo = repo.toRealPath();
    }

    private List<String> listed(Path... roots) throws IOException {
        var base = temp.toRealPath();
        return withheld.withheldFiles(List.of(roots)).stream().map(file -> base.relativize(file).toString()).toList();
    }

    @ParameterizedTest
    @CsvSource({".env,true", ".env.local,true", ".envrc,true", "server.pem,true", "server.key,true", "env,false",
            "my.env,false", "server.pem.txt,false", "keys,false", ".gitignore,false"})
    @DisplayName("the compiled list is .env*, *.pem and *.key")
    void compiledNames(String name, boolean secret) {
        assertEquals(secret, WithheldFilesPort.isSecretName(name), "the name is matched against the list");
    }

    @Test
    @DisplayName("an ignored secret file is listed at any depth, in the main checkout and in a linked worktree")
    void listsMainCheckoutAndWorktrees() throws Exception {
        write(".env", text());
        write("app/.env.local", text());
        write("untracked/deep/server.key", text());
        write("plain.txt", text());
        var worktree = addWorktree(repo.resolve("worktrees").resolve(names.next()));
        Files.writeString(worktree.resolve(".env"), text());

        assertEquals(List.of("repo/.env", "repo/app/.env.local", "repo/untracked/deep/server.key",
                        "repo/worktrees/" + worktree.getFileName() + "/.env"), listed(repo),
                "each ignored secret file of each checkout is listed");
    }

    @Test
    @DisplayName("a tracked file, a file git does not ignore and a file in a wholly ignored directory are not listed")
    void leavesProjectFiles() throws Exception {
        write(".gitignore", "/target/\n");
        write("sample/.env", text());
        commit(text());
        write(".gitignore", ".env*\n/target/\n");
        write("server.pem", text());
        write("target/test.pem", text());

        assertEquals(List.of(), listed(repo), "the project's own files stay readable");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a directory that cannot be read is a failure and never a shorter listing")
    void failsOnUnreadableDirectory() throws Exception {
        write("app/.env.local", text());
        var app = repo.resolve("app");
        Files.setPosixFilePermissions(app, PosixFilePermissions.fromString("---------"));
        try {
            assertThrows(IOException.class, () -> listed(repo), "the listing of an unreadable directory fails");
        } finally {
            Files.setPosixFilePermissions(app, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a project root that cannot be entered is a failure and never one without git")
    void failsOnUnreadableRoot() throws Exception {
        var root = Files.createDirectories(temp.resolve("closed"));
        Files.setPosixFilePermissions(root, PosixFilePermissions.fromString("---------"));
        try {
            assertThrows(IOException.class, () -> listed(root), "the listing of an unreadable root fails");
        } finally {
            Files.setPosixFilePermissions(root, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a backslash in a file's name is no directory separator")
    void backslashIsPartOfAName() throws Exception {
        write("config/secret.txt", text());
        commit(text());
        write("config\\secret.txt", text());
        Files.createSymbolicLink(repo.resolve(".env"), Path.of("config\\secret.txt"));

        assertEquals(List.of("repo/.env", "repo/config\\secret.txt"), listed(repo),
                "the untracked target is listed beside its link");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a link whose target cannot be reached is a failure and never a link to nothing")
    void failsOnUnreachableTarget() throws Exception {
        write("target/secret.txt", text());
        Files.createSymbolicLink(repo.resolve(".env"), Path.of("target/secret.txt"));
        var target = repo.resolve("target");
        Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("---------"));
        try {
            assertThrows(IOException.class, () -> listed(repo), "the listing of an unreachable target fails");
        } finally {
            Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a directory ignored as a whole is not read")
    void ignoredDirectoryIsNotRead() throws Exception {
        write("target/test.pem", text());
        write(".env", text());
        var target = repo.resolve("target");
        Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("---------"));
        try {
            assertEquals(List.of("repo/.env"), listed(repo), "an unreadable ignored directory costs nothing");
        } finally {
            Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a link is listed with the untracked file it names and never with a tracked or a foreign one")
    void linksAreFollowed() throws Exception {
        write("config/linked-secret.txt", text());
        write("config/tracked.txt", text());
        commit(text());
        var foreign = Files.writeString(temp.resolve("foreign.txt"), text());
        Files.createSymbolicLink(repo.resolve(".env"), Path.of("config/linked-secret.txt"));
        Files.createSymbolicLink(repo.resolve(".env.tracked"), Path.of("config/tracked.txt"));
        Files.createSymbolicLink(repo.resolve("foreign.pem"), foreign);
        Files.createSymbolicLink(repo.resolve("nothing.pem"), Path.of("absent"));
        Files.createSymbolicLink(repo.resolve("directory.key"), Path.of("config"));

        assertEquals(List.of("repo/.env", "repo/.env.tracked", "repo/config/linked-secret.txt", "repo/foreign.pem"),
                listed(repo), "a link to a file is listed, its target when untracked");
    }

    @Test
    @DisplayName("every further project root is listed, one below a repository's root for its own files alone")
    void listsFurtherRoots() throws Exception {
        write(".env", text());
        write("module/.env", text());
        var other = temp.resolve("other");
        assertTrue(git.init(other, branch).isOk(), "the second repository is initialised");
        Files.writeString(other.resolve(".gitignore"), "*.key\n");
        Files.writeString(other.resolve("server.key"), text());
        var plain = Files.createDirectories(temp.resolve("plain"));
        Files.writeString(plain.resolve(".env"), text());

        assertAll(
                () -> assertEquals(List.of("other/server.key", "repo/.env", "repo/module/.env"),
                        listed(repo, other, repo), "the files of both projects are listed once"),
                () -> assertEquals(List.of("repo/module/.env"), listed(repo.resolve("module")),
                        "a root inside a repository has its own files"),
                () -> assertEquals(List.of(), listed(plain, temp.resolve("absent")),
                        "a root without git has no ignored file"));
    }

    @Test
    @DisplayName("a root below a repository's root has the files of a linked worktree below it and of no other")
    void listsWorktreesBelowAFurtherRoot() throws Exception {
        write(".env", text());
        write("module/.env", text());
        var within = addWorktree(repo.resolve("module/worktrees").resolve(names.next()));
        var beside = addWorktree(repo.resolve("worktrees").resolve(names.next()));
        Files.writeString(within.resolve(".env"), text());
        Files.writeString(beside.resolve(".env"), text());

        assertEquals(List.of("repo/module/.env", "repo/module/worktrees/" + within.getFileName() + "/.env"),
                listed(repo.resolve("module")), "the worktree below the root is listed with it");
    }

    private Path addWorktree(Path worktree) throws IOException {
        Files.createDirectories(worktree.getParent());
        assertTrue(git.worktreeAdd(GitOperations.WorktreeAddInput.builder().root(repo).path(worktree)
                .branch(names.next()).createBranch(true).startPoint(HEAD).build()).isOk(), "the linked worktree is added");
        return worktree;
    }

    @Test
    @DisplayName("a repository that cannot be read is a failure and never an empty listing")
    void failsOnUnreadableRepository() throws Exception {
        var damaged = Files.createDirectories(temp.resolve("damaged"));
        Files.writeString(damaged.resolve(".git"), "gitdir: " + temp.resolve("absent"));
        Files.write(repo.resolve(".git/index"), new byte[]{1, 2, 3});
        GitOperations refusing = createStrictMock(GitOperations.class);
        expect(refusing.worktreeList(repo)).andReturn(GitResult.of(GitOutcome.FAILED, "refused"));
        replay(refusing);
        var unlisted = new GitWithheldFiles(refusing);
        var damagedRoot = List.of(damaged);
        var repoRoot = List.of(repo);

        assertAll(
                () -> assertThrows(IOException.class, () -> withheld.withheldFiles(damagedRoot),
                        "a pointer to nothing is no project without git"),
                () -> assertThrows(IOException.class, () -> withheld.withheldFiles(repoRoot),
                        "a damaged index fails the listing"),
                () -> assertThrows(IOException.class, () -> unlisted.withheldFiles(repoRoot),
                        "worktrees that cannot be listed fail it"));
    }
}
