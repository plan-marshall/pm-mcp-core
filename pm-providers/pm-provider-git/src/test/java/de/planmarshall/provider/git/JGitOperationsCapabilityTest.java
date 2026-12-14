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

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RefusingFS;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.git.document.core.worktrees.WorktreeOperations;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import org.easymock.EasyMock;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.StoredConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.provider.git.GitOperations.CommitInput;
import de.planmarshall.provider.git.GitOperations.FetchCommitInput;
import de.planmarshall.provider.git.GitOperations.RemoteInput;
import de.planmarshall.provider.git.GitOperations.WorktreeAddInput;

/**
 * The refusing file system of {@link JGitOperations}: a repository hook and a filter driver are a missing capability,
 * never a process that starts.
 */
@EnableGeneratorController
@DisplayName("JGitOperations (native git variant): refusing file system")
class JGitOperationsCapabilityTest extends JGitOperationsFixtures {

    @Test
    @DisplayName("refuses a commit when a repository hook is present, writing nothing")
    void hookPresent() throws Exception {
        // the hook name and the refusal detail are the contract of git and of the outcome
        Path hook = repo.resolve(".git/hooks/pre-commit");
        var marker = names.next();
        Files.createDirectories(hook.getParent());
        Files.writeString(hook, "#!/bin/sh\ntouch " + marker + "\n");
        Files.setPosixFilePermissions(hook, PosixFilePermissions.fromString("rwxr-xr-x"));
        String before = git.open(repo).value().head();
        write(file(), text());

        var result = git.commit(new CommitInput(repo, text(), author, agent, List.of()));

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(),
                        "a present hook is a missing capability"),
                () -> assertEquals("capability refused: repository_hook", result.detail(),
                        "the detail names the repository hook under its class"),
                () -> assertEquals(before, git.open(repo).value().head(),
                        "the refused commit leaves HEAD unchanged"),
                () -> assertFalse(Files.exists(repo.resolve(marker)), "the hook is never run"));
    }

    @Test
    @DisplayName("refuses filter drivers instead of running them")
    void filterDriver() throws Exception {
        // the attribute and configuration keys of a git filter driver, and the refusal detail, are the contract
        var filter = names.next();
        write(".gitattributes", "*.txt filter=" + filter + "\n");
        try (Git jgit = Git.open(repo.toFile())) {
            StoredConfig config = jgit.getRepository().getConfig();
            config.setString("filter", filter, "clean", "tr a-z A-Z");
            config.save();
        }
        write(file(), text());

        var result = git.commit(new CommitInput(repo, text(), author, agent, List.of()));

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(),
                        "a filter driver is a missing capability"),
                () -> assertEquals("capability refused: process_execution", result.detail(),
                        "the detail names the process execution under its class"));
    }

    @Test
    @DisplayName("refuses a fetch that would run a custom upload-pack process under the capability class")
    void fetchCapabilityRefused() throws Exception {
        Path remote = temp.resolve("remote.git");
        Git.init().setBare(true).setDirectory(remote.toFile()).setInitialBranch(branch).setFs(new RefusingFS())
                .call().close();
        try (Git jgit = Git.open(repo.toFile())) {
            StoredConfig config = jgit.getRepository().getConfig();
            config.setString("remote", ORIGIN, "url", remote.toUri().toString());
            config.setString("remote", ORIGIN, "fetch", "+refs/heads/*:refs/remotes/origin/*");
            // non-default uploadpack forces JGit TransportLocal to spawn a shell process via FS.runInShell
            config.setString("remote", ORIGIN, "uploadpack", "custom-upload-pack");
            config.save();
        }

        var result = git.fetch(new RemoteInput(repo, ORIGIN, List.of(), null));

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(),
                        "a custom uploadpack on fetch is a capability refusal"),
                () -> assertEquals("capability refused: process_execution", result.detail(),
                        "the fetch detail carries the capability prefix"));
    }

    @Test
    @DisplayName("refuses a worktreeAdd checkout that triggers a smudge filter under the capability class")
    void worktreeAddCapabilityRefused() throws Exception {
        var filter = names.next();
        write(".gitattributes", "*.txt filter=" + filter + "\n");
        write(file(), text());
        commit(text());
        try (Git jgit = Git.open(repo.toFile())) {
            StoredConfig config = jgit.getRepository().getConfig();
            config.setString("filter", filter, "smudge", "cat");
            config.save();
        }

        var result = git.worktreeAdd(new WorktreeAddInput(repo, repo.resolve(".marshall/local/worktrees/" + names.next()),
                names.next(), true, HEAD));

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(),
                        "a smudge filter during worktreeAdd is a capability refusal"),
                () -> assertEquals("capability refused: process_execution", result.detail(),
                        "the worktreeAdd detail carries the capability prefix"));
    }

    @Test
    @DisplayName("refuses a worktreeRemove status check that triggers a clean filter under the capability class")
    void worktreeRemoveCapabilityRefused() throws Exception {
        var filter = names.next();
        var tracked = file();
        write(".gitattributes", "*.txt filter=" + filter + "\n");
        write(tracked, text());
        commit(text());
        var wtPath = repo.resolve(".marshall/local/worktrees/" + names.next());
        var added = git.worktreeAdd(new WorktreeAddInput(repo, wtPath, names.next(), true, HEAD));
        assertEquals(GitOutcome.OK, added.outcome(), "the worktree is added before configuring the filter");
        Files.writeString(wtPath.resolve(tracked), text() + text());
        try (Git jgit = Git.open(repo.toFile())) {
            StoredConfig config = jgit.getRepository().getConfig();
            config.setString("filter", filter, "clean", "cat");
            config.save();
        }

        var result = git.worktreeRemove(repo, wtPath);

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(),
                        "a clean filter during worktreeRemove is a capability refusal"),
                () -> assertEquals("capability refused: process_execution", result.detail(),
                        "the worktreeRemove detail carries the capability prefix"));
    }

    @Test
    @DisplayName("prefixes a capability refusal returned by worktreeList with the capability class")
    void worktreeListCapabilityRefused() {
        RepositoryOperations repositories = EasyMock.mock(RepositoryOperations.class);
        WorktreeOperations worktrees = EasyMock.mock(WorktreeOperations.class);
        // literal contract: RefusingFS emits the documented "process_execution" token
        EasyMock.expect(worktrees.worktreeList(repo))
                .andReturn(GitResult.of(GitOutcome.REFUSED_BY_POLICY, "process_execution"));
        EasyMock.replay(repositories, worktrees);
        var facade = new JGitOperations(repositories, worktrees);

        var result = facade.worktreeList(repo);

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(),
                        "a capability refusal on worktreeList is refused by policy"),
                () -> assertEquals("capability refused: process_execution", result.detail(),
                        "the worktreeList detail carries the capability prefix"));
        EasyMock.verify(repositories, worktrees);
    }

    @Test
    @DisplayName("prefixes a capability refusal returned by fetchCommit with the capability class")
    void fetchCommitCapabilityRefused() {
        RepositoryOperations repositories = EasyMock.mock(RepositoryOperations.class);
        WorktreeOperations worktrees = EasyMock.mock(WorktreeOperations.class);
        var cache = temp.resolve("cache.git");
        var commit = commitId();
        var url = "file://" + temp.resolve("remote.git");
        // literal contract: RefusingFS emits the documented "repository_hook" token
        EasyMock.expect(repositories.fetchCommit(RepositoryOperations.GitFetchCommitInput.builder()
                .cache(cache).url(url).commit(commit).policy(RemotePolicy.localOnly()).build()))
                .andReturn(GitResult.of(GitOutcome.REFUSED_BY_POLICY, "repository_hook"));
        EasyMock.replay(repositories, worktrees);
        var facade = new JGitOperations(repositories, worktrees);

        var result = facade.fetchCommit(new FetchCommitInput(cache, url, commit, RemotePolicy.localOnly()));

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(),
                        "a capability refusal on fetchCommit is refused by policy"),
                () -> assertEquals("capability refused: repository_hook", result.detail(),
                        "the fetchCommit detail carries the capability prefix"));
        EasyMock.verify(repositories, worktrees);
    }

    @Test
    @DisplayName("prefixes a capability refusal returned by releaseBranchReservation with the capability class")
    void releaseBranchReservationCapabilityRefused() {
        RepositoryOperations repositories = EasyMock.mock(RepositoryOperations.class);
        WorktreeOperations worktrees = EasyMock.mock(WorktreeOperations.class);
        var targetBranch = names.next();
        // literal contract: RefusingFS emits the documented "process_execution" token
        EasyMock.expect(worktrees.releaseBranchReservation(repo, targetBranch))
                .andReturn(GitResult.of(GitOutcome.REFUSED_BY_POLICY, "process_execution"));
        EasyMock.replay(repositories, worktrees);
        var facade = new JGitOperations(repositories, worktrees);

        var result = facade.releaseBranchReservation(repo, targetBranch);

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(),
                        "a capability refusal on release is refused"),
                () -> assertEquals("capability refused: process_execution", result.detail(),
                        "releaseBranchReservation carries capability prefix"));
        EasyMock.verify(repositories, worktrees);
    }
}
