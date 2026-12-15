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
import de.cuioss.git.document.core.RefusingFS;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.StoredConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.provider.git.GitOperations.CommitInput;
import de.planmarshall.provider.git.GitOperations.PushInput;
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
        // generated bare repository directory name with standard .git suffix
        Path remote = temp.resolve(names.next() + ".git");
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
            config.setString("user", null, "name", author.name());
            config.setString("user", null, "email", author.email());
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
    @DisplayName("refuses a captureSnapshot status check that triggers a clean filter under the capability class")
    void captureSnapshotCapabilityRefused() throws Exception {
        var filter = names.next();
        var tracked = names.next() + ".txt";
        var initial = text();
        var modified = initial.substring(0, initial.length() - 1) + (initial.endsWith("x") ? "y" : "x");
        write(".gitattributes", "*.txt filter=" + filter + "\n");
        write(tracked, initial);
        commit(text());
        // equal byte length forces JGit status to hash via the clean filter instead of short-circuiting on size
        write(tracked, modified);
        try (Git jgit = Git.open(repo.toFile())) {
            StoredConfig config = jgit.getRepository().getConfig();
            config.setString("user", null, "name", author.name());
            config.setString("user", null, "email", author.email());
            config.setString("filter", filter, "clean", "cat");
            config.save();
        }

        var result = git.captureSnapshot(repo);

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(),
                        "a clean filter on captureSnapshot is refused"),
                () -> assertEquals("capability refused: process_execution", result.detail(),
                        "captureSnapshot carries the capability prefix"));
    }

    @Test
    @DisplayName("refuses a worktreeSha status check that triggers a clean filter under the capability class")
    void worktreeShaCapabilityRefused() throws Exception {
        var filter = names.next();
        var tracked = names.next() + ".txt";
        var initial = text();
        var modified = initial.substring(0, initial.length() - 1) + (initial.endsWith("x") ? "y" : "x");
        write(".gitattributes", "*.txt filter=" + filter + "\n");
        write(tracked, initial);
        commit(text());
        // equal byte length forces JGit status to hash via the clean filter instead of short-circuiting on size
        write(tracked, modified);
        try (Git jgit = Git.open(repo.toFile())) {
            StoredConfig config = jgit.getRepository().getConfig();
            config.setString("filter", filter, "clean", "cat");
            config.save();
        }

        var result = git.worktreeSha(repo);

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, result.outcome(),
                        "a clean filter on worktreeSha is refused"),
                () -> assertEquals("capability refused: process_execution", result.detail(),
                        "worktreeSha carries the capability prefix"));
    }

    @Test
    @DisplayName("ties every mirrored capability reason token to a real library stimulus through delegated operations")
    void mirroredTokensAreProducedByRealLibraryStimuli() throws Exception {
        // generated bare repository directory name with standard .git suffix
        Path remote = temp.resolve(names.next() + ".git");
        Git.init().setBare(true).setDirectory(remote.toFile()).setInitialBranch(branch).setFs(new RefusingFS())
                .call().close();
        try (Git jgit = Git.open(repo.toFile())) {
            StoredConfig config = jgit.getRepository().getConfig();
            config.setString("remote", ORIGIN, "url", remote.toUri().toString());
            config.setString("remote", ORIGIN, "fetch", "+refs/heads/*:refs/remotes/origin/*");
            config.setString("remote", ORIGIN, "uploadpack", "custom-upload-pack");
            config.save();
        }
        // git hook path contract: executable pre-push hook triggers RefusingFS repository_hook on push
        Path hook = repo.resolve(".git/hooks/pre-push");
        Files.createDirectories(hook.getParent());
        Files.writeString(hook, "#!/bin/sh\nexit 0\n");
        Files.setPosixFilePermissions(hook, PosixFilePermissions.fromString("rwxr-xr-x"));

        var fetchResult = git.fetch(new RemoteInput(repo, ORIGIN, List.of(), null));
        var pushResult = git.push(new PushInput(repo, ORIGIN, HEAD, "refs/heads/" + branch, null, null));

        Set<String> observed = new HashSet<>();
        for (var result : List.of(fetchResult, pushResult)) {
            if (result.outcome() == GitOutcome.REFUSED_BY_POLICY
                    && result.detail().startsWith(GitCoreMapping.CAPABILITY_REFUSED)) {
                observed.add(result.detail().substring(GitCoreMapping.CAPABILITY_REFUSED.length()));
            }
        }
        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, fetchResult.outcome(),
                        "custom uploadpack triggers process_execution refusal"),
                () -> assertEquals("capability refused: process_execution", fetchResult.detail(),
                        "fetch refusal is prefixed via mirrored set"),
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, pushResult.outcome(),
                        "pre-push hook triggers repository_hook refusal"),
                () -> assertEquals("capability refused: repository_hook", pushResult.detail(),
                        "push refusal is prefixed via mirrored set"),
                () -> assertEquals(GitCoreMapping.CAPABILITY_REASONS, observed,
                        "mirrored set matches real library emitted tokens"));
    }
}
