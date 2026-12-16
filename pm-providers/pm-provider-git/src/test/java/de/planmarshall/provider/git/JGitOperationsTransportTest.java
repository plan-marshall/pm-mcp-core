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
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RefusingFS;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.transport.URIish;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import de.planmarshall.provider.git.GitOperations.CommitInfo;
import de.planmarshall.provider.git.GitOperations.FetchCommitInput;
import de.planmarshall.provider.git.GitOperations.GitCredential;
import de.planmarshall.provider.git.GitOperations.PushInput;
import de.planmarshall.provider.git.GitOperations.RemoteInput;
import de.planmarshall.provider.git.testing.generators.GitGenerators;

/**
 * The transport of {@link JGitOperations} over {@code file://}: push, fetch, the non-fast-forward and lease refusals,
 * the remote policy, and the credential's equality.
 */
@EnableGeneratorController
@DisplayName("JGitOperations (native git variant): fetch and push over file://")
class JGitOperationsTransportTest extends JGitOperationsFixtures {

    private Path remote;

    private String remoteHead;

    @BeforeEach
    void bareRemote() throws GitAPIException, IOException, URISyntaxException {
        remoteHead = "refs/heads/" + branch;
        // generated bare repository directory name with standard .git suffix
        remote = temp.resolve(names.next() + ".git");
        Git.init().setBare(true).setDirectory(remote.toFile()).setInitialBranch(branch).setFs(new RefusingFS())
                .call().close();
        try (Git jgit = Git.open(repo.toFile())) {
            jgit.remoteAdd().setName(ORIGIN).setUri(new URIish(remote.toUri().toString())).call();
        }
    }

    private GitResult<GitOperations.RefUpdate> push(Path root, String expected) {
        return git.push(new PushInput(root, ORIGIN, HEAD, remoteHead, expected,
                null));
    }

    @Test
    @DisplayName("pushes, fetches into a second clone, and rejects a non-fast-forward and a stale lease")
    void pushFetchReject() throws Exception {
        String head = git.open(repo).value().head();
        var pushed = push(repo, null);
        assertAll(pushed.detail(),
                () -> assertEquals(GitOutcome.OK, pushed.outcome(), "the first push is accepted"));
        assertEquals(head, pushed.value().newId(), "the remote now holds the head");

        Path other = temp.resolve("other");
        Git.cloneRepository().setURI(remote.toUri().toString()).setDirectory(other.toFile()).setFs(new RefusingFS())
                .call().close();
        Files.writeString(other.resolve(file()), text());
        CommitInfo otherCommit = commitIn(other, text());
        var leased = push(other, head);
        assertAll(leased.detail(),
                () -> assertEquals(GitOutcome.OK, leased.outcome(), "lease on the expected head holds"));

        write(file(), text());
        commit(text());
        assertEquals(GitOutcome.REJECTED, push(repo, null).outcome(),
                "a push behind the remote is no fast-forward");
        assertEquals(GitOutcome.LEASE_REFUSED, push(repo, head).outcome(), "a stale lease is rejected");

        var fetched = git.fetch(new RemoteInput(repo, ORIGIN, List.of(), null));
        assertAll(fetched.detail(),
                () -> assertEquals(GitOutcome.OK, fetched.outcome(), "the fetch from the remote succeeds"));
        assertEquals(otherCommit.id(), fetched.value().stream()
                .filter(u -> ("refs/remotes/" + ORIGIN + "/" + branch).equals(u.ref())).findFirst().orElseThrow()
                .newId(), "the tracking ref holds the other clone's commit");
    }

    @Test
    @DisplayName("refuses remotes outside the policy before sending anything, and unknown remotes")
    void refusesRemotes() {
        // the https origin of the credential entry is the contract of the remote policy
        var httpsOnly = new JGitOperations(RemotePolicy.httpsOrigin(URI.create("https://github.com")));
        var generated = GitGenerators.credentials().next();
        var secret = new String(generated.secret());
        var credential = generated;

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY,
                        httpsOnly.fetch(new RemoteInput(repo, ORIGIN, List.of(), credential)).outcome(),
                        "a fetch outside the policy is refused"),
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, httpsOnly.push(new PushInput(repo, ORIGIN,
                                HEAD, remoteHead, null, credential)).outcome(),
                        "a push outside the policy is refused"),
                () -> assertEquals(GitOutcome.NOT_FOUND,
                        git.fetch(new RemoteInput(repo, names.next(), List.of(), null)).outcome(),
                        "a fetch from an unknown remote is refused"),
                () -> assertEquals(GitOutcome.NOT_FOUND, git.push(new PushInput(repo, ORIGIN, names.next(),
                                remoteHead, null, null)).outcome(),
                        "a push of an unknown ref is refused"),
                () -> assertFalse(credential.toString().contains(secret),
                        "the credential's text hides the secret"));
    }

    @Test
    @DisplayName("a remote the policy refuses passes the library detail through without a remote-refused prefix")
    void refusedRemoteCarriesNoMappingPrefix() {
        // the https origin of the credential entry is the contract of the remote policy
        var httpsOnly = new JGitOperations(RemotePolicy.httpsOrigin(URI.create("https://github.com")));
        var fetch = httpsOnly.fetch(new RemoteInput(repo, ORIGIN, List.of(), null));
        var push = httpsOnly.push(new PushInput(repo, ORIGIN, HEAD, remoteHead, null, null));

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, fetch.outcome(),
                        "the fetch outside the policy is refused"),
                () -> assertFalse(String.valueOf(fetch.detail()).startsWith("remote refused: "),
                        "the fetch detail carries no remote-refused prefix"),
                () -> assertTrue(String.valueOf(fetch.detail()).contains("outside the remote policy"),
                        "the fetch detail preserves the library reason"),
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, push.outcome(),
                        "the push outside the policy is refused"),
                () -> assertFalse(String.valueOf(push.detail()).startsWith("remote refused: "),
                        "the push detail carries no remote-refused prefix"),
                () -> assertTrue(String.valueOf(push.detail()).contains("outside the remote policy"),
                        "the push detail preserves the library reason"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a push with a present pre-push hook is a capability refusal, never remote refused")
    void pushWithPrePushHookIsCapabilityRefusal() throws Exception {
        Path hook = repo.resolve(".git/hooks/pre-push");
        var marker = names.next();
        Files.createDirectories(hook.getParent());
        Files.writeString(hook, "#!/bin/sh\ntouch " + marker + "\n");
        Files.setPosixFilePermissions(hook, PosixFilePermissions.fromString("rwxr-xr-x"));

        var pushed = push(repo, null);

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, pushed.outcome(),
                        "a present pre-push hook is refused by policy"),
                () -> assertEquals("capability refused: repository_hook", pushed.detail(),
                        "the hook refusal carries the capability prefix"),
                () -> assertFalse(Files.exists(repo.resolve(marker)), "the pre-push hook never runs"));
    }

    @Test
    @DisplayName("a push with more than one push destination passes the library detail un-prefixed")
    void pushWithMultipleDestinationsCarriesNoMappingPrefix() throws Exception {
        // generated bare repository directory name with standard .git suffix
        Path secondRemote = temp.resolve(names.next() + ".git");
        Git.init().setBare(true).setDirectory(secondRemote.toFile()).setInitialBranch(branch).setFs(new RefusingFS())
                .call().close();
        try (Git jgit = Git.open(repo.toFile())) {
            StoredConfig config = jgit.getRepository().getConfig();
            config.setStringList("remote", ORIGIN, "pushurl",
                    List.of(remote.toUri().toString(), secondRemote.toUri().toString()));
            config.save();
        }

        var pushed = push(repo, null);

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, pushed.outcome(),
                        "multiple push destinations are refused by policy"),
                () -> assertFalse(String.valueOf(pushed.detail()).startsWith("remote refused: "),
                        "the push-destination limit carries no remote prefix"),
                () -> assertFalse(String.valueOf(pushed.detail()).startsWith("capability refused: "),
                        "the push-destination limit carries no capability prefix"),
                () -> assertTrue(String.valueOf(pushed.detail()).contains("more than one push destination"),
                        "the detail preserves the library limit reason"));
    }

    @Test
    @DisplayName("a remote text that is not a URL passes the library detail un-prefixed on fetch and push")
    void invalidRemoteUrlCarriesNoMappingPrefix() throws Exception {
        var malformedRemote = names.next();
        try (Git jgit = Git.open(repo.toFile())) {
            StoredConfig config = jgit.getRepository().getConfig();
            // literal contract: empty URL in git remote config triggers URISyntaxException in URIish
            config.setString("remote", malformedRemote, "url", "");
            config.save();
        }

        var fetched = git.fetch(new RemoteInput(repo, malformedRemote, List.of(), null));
        var pushed = git.push(new PushInput(repo, malformedRemote, HEAD, remoteHead, null, null));

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, fetched.outcome(),
                        "a non-URL fetch remote is refused by policy"),
                () -> assertEquals("remote " + malformedRemote + " has no valid URL", fetched.detail(),
                        "the fetch detail preserves the invalid-URL reason"),
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, pushed.outcome(),
                        "a non-URL push remote is refused by policy"),
                () -> assertEquals("remote " + malformedRemote + " has no valid URL", pushed.detail(),
                        "the push detail preserves the invalid-URL reason"));
    }

    @Test
    @DisplayName("fetchCommit answers a refused remote and non-URL text by the same rule as fetch")
    void fetchCommitRefusedRemoteMatchesFetchRule() {
        // generated bare repository directory name with standard .git suffix
        Path cache = temp.resolve(names.next() + ".git");
        assertTrue(git.initCache(cache).isOk(), "the bare cache is initialised");
        var httpsOnly = RemotePolicy.httpsOrigin(URI.create("https://github.com"));
        var commit = commitId();

        var outsidePolicy = git.fetchCommit(new FetchCommitInput(cache, remote.toUri().toString(), commit, httpsOnly));
        var notAUrl = git.fetchCommit(new FetchCommitInput(cache, "", commit, RemotePolicy.localOnly()));

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, outsidePolicy.outcome(),
                        "fetchCommit outside policy is refused"),
                () -> assertFalse(String.valueOf(outsidePolicy.detail()).startsWith("remote refused: "),
                        "fetchCommit detail carries no remote-refused prefix"),
                () -> assertTrue(String.valueOf(outsidePolicy.detail()).contains("outside the remote policy"),
                        "fetchCommit detail preserves the outside-policy reason"),
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, notAUrl.outcome(),
                        "fetchCommit with non-URL text is refused"),
                () -> assertFalse(String.valueOf(notAUrl.detail()).startsWith("remote refused: "),
                        "fetchCommit non-URL detail carries no remote-refused prefix"),
                () -> assertEquals("not a URL", notAUrl.detail(),
                        "fetchCommit preserves the library non-URL detail"));
    }

    @Test
    @DisplayName("compares credentials by the content of the secret")
    void credentialEquality() {
        var credential = GitGenerators.credentials().next();
        var same = new GitCredential(credential.username(), credential.secret().clone());
        // the other values extend the generated ones, so they differ whatever was generated
        var otherSecret = (new String(credential.secret()) + text()).toCharArray();
        var otherUser = credential.username() + text();

        assertAll(
                () -> assertEquals(credential, same, "an equal secret in another array is equal"),
                () -> assertEquals(credential.hashCode(), same.hashCode(), "equal credentials share a hash code"),
                () -> assertNotEquals(credential, new GitCredential(credential.username(), otherSecret),
                        "another secret makes another credential"),
                () -> assertNotEquals(credential, new GitCredential(otherUser, credential.secret().clone()),
                        "another user makes another credential"),
                () -> assertNotEquals(credential, (Object) new String(credential.secret()),
                        "a credential never equals its secret text"));
    }
}
