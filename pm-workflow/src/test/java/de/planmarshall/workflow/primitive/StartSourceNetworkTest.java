/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.primitive;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;


import org.junit.jupiter.api.BeforeEach;

import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.spi.CredentialIdentity;
import de.planmarshall.core.spi.GrantCheckPort;
import de.planmarshall.core.spi.IssueView;
import de.planmarshall.core.spi.ProviderReadPort;
import de.planmarshall.core.spi.ProviderReadResult;
import de.planmarshall.core.spi.PullRequestView;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PendingEntryRecord;
import de.planmarshall.core.store.PendingEntryRecord.Bootstrap;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.workflow.primitive.StartSources.Repository;
import de.planmarshall.workflow.primitive.StartSources.Resolved;
import de.planmarshall.workflow.primitive.StartSources.StoreOutcome;
import de.planmarshall.workflow.task.TestLocks;

/**
 * The issue and pull request references and read causes: every reference form becomes the issue or pull request URL,
 * a public issue reads without a credential and a private one fails naming the forge credential, and a pull request's
 * changed files are trusted only for the operator's forge login.
 */
@DisplayName("Issue and pull request sources")
class StartSourceNetworkTest {

    private static final String PROJECT = "pm-mcp-core";
    private static final Instant NOW = Instant.parse("2026-12-17T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final Repository OWN = new Repository("github.com", "plan-marshall", "pm-mcp-core");

    @TempDir
    Path base;

    private EntryId entryId;
    private JournalScope workspace;
    private PendingEntryStore entries;
    private TestLocks locks;
    private AuditSink audit;

    @BeforeEach
    void setUp() throws Exception {
        workspace = JournalScope.workspace(base, PROJECT);
        Files.createDirectories(workspace.journalFile().getParent());
        Files.createDirectories(workspace.resolve(PendingEntryStore.DIRECTORY));
        entries = new PendingEntryStore(workspace);
        locks = new TestLocks();
        audit = EasyMock.createNiceMock(AuditSink.class);
        entryId = new EntryId("ent-%016x".formatted(0x2abcL));
        try (var lock = locks.openTransaction()) {
            lock.acquire(workspace.lockKey());
            var tx = ScopeTransaction.open(lock, workspace, audit, CLOCK);
            entries.create(tx, PendingEntryRecord.builder().entryId(entryId)
                    .kind(PendingEntryRecord.Kind.PLAN).createdAt(NOW).updatedAt(NOW)
                    .bootstrap(Bootstrap.builder().state("start.sources").callStack(List.of()).facts("{}")
                            .options("{}").build())
                    .build());
            tx.commit();
        }
    }

    private <T> T inWorkspace(Function<ScopeTransaction, T> work) {
        try (var lock = locks.openTransaction()) {
            lock.acquire(workspace.lockKey());
            var tx = ScopeTransaction.open(lock, workspace, audit, CLOCK);
            var result = work.apply(tx);
            tx.commit();
            return result;
        }
    }

    private <T> T withoutCommit(Function<ScopeTransaction, T> work) {
        try (var lock = locks.openTransaction()) {
            lock.acquire(workspace.lockKey());
            return work.apply(ScopeTransaction.open(lock, workspace, audit, CLOCK));
        }
    }

    @Test
    @DisplayName("Should resolve every issue and pull request reference form to its URL")
    void resolvesEveryReferenceForm() {
        var number = (Resolved) StartSources.resolveIssueReference("42", OWN);
        var ownUrl = (Resolved) StartSources.resolveIssueReference(
                "https://github.com/plan-marshall/pm-mcp-core/issues/42", OWN);
        var prNumber = (Resolved) StartSources.resolvePullRequestReference("7", OWN);
        var prUrl = (Resolved) StartSources.resolvePullRequestReference(
                "https://gitlab.example.test/team/repo/pull/7", OWN);
        var gitlabIssue = (Resolved) StartSources.resolveIssueReference(
                "https://gitlab.com/team/repo/-/issues/9", OWN);
        var gitlabMerge = (Resolved) StartSources.resolvePullRequestReference(
                "https://gitlab.com/team/repo/-/merge_requests/9", OWN);

        assertEquals("https://github.com/plan-marshall/pm-mcp-core/issues/42", number.reference().url(),
                "A number should become the project issue URL");
        assertFalse(number.reference().otherRepository(), "The own repository is not another one");
        assertEquals("https://github.com/plan-marshall/pm-mcp-core/issues/42", ownUrl.reference().url(),
                "An issue URL should stay its URL");
        assertEquals("https://github.com/plan-marshall/pm-mcp-core/pull/7", prNumber.reference().url(),
                "A pull request number should become the pull URL");
        assertEquals("https://gitlab.example.test/team/repo/pull/7", prUrl.reference().url(),
                "A pull request URL should stay its URL");
        assertEquals("https://gitlab.com/team/repo/-/issues/9", gitlabIssue.reference().url(),
                "A GitLab issue URL should stay its URL");
        assertEquals("https://gitlab.com/team/repo/-/merge_requests/9", gitlabMerge.reference().url(),
                "A GitLab merge request URL should stay its URL");
        assertInstanceOf(StartSources.ReferenceRefused.class,
                StartSources.resolveIssueReference("https://github.com/o/r/issues/0", OWN),
                "An issue number of zero should be refused");
        var other = (Resolved) StartSources.resolveIssueReference(
                "https://gitlab.example.test/team/repo/issues/9", OWN);
        assertTrue(other.reference().otherRepository(), "Another forge repository should be another one");
        assertEquals("https://gitlab.example.test/team/repo", other.reference().target(),
                "The target should name the other repository");
    }

    @Test
    @DisplayName("Should name the forge credential when a non-public issue needs one")
    void namesTheForgeCredential() {
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        var url = "https://github.com/plan-marshall/pm-mcp-core/issues/11";
        expect(provider.readIssue(url)).andReturn(ProviderReadResult.failed("no_credential"));
        replay(provider);

        var outcome = withoutCommit(tx -> StartSources.storeIssue(tx, entries, entryId, "11", OWN, null,
                GrantCheckPort.none(), provider, NOW));

        var failed = assertInstanceOf(StoreOutcome.Failed.class, outcome, "A private issue without credential fails");
        assertEquals("no_credential", failed.cause(), "The cause should be no_credential");
        assertTrue(failed.detail().contains("github") && failed.detail().contains("credential"),
                "The detail should name the forge credential");
    }

    @Test
    @DisplayName("Should read a public issue without a credential")
    void readsPublicIssueWithoutCredential() {
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        var url = "https://github.com/plan-marshall/pm-mcp-core/issues/12";
        expect(provider.readIssue(url)).andReturn(ProviderReadResult.ok(IssueView.builder().url(url)
                .title("public").body("body").state("open").labels(List.of()).assignees(List.of())
                .publicIssue(true).build()));
        expect(provider.credentialIdentity("github")).andReturn(Optional.empty());
        replay(provider);

        var outcome = inWorkspace(tx -> StartSources.storeIssue(tx, entries, entryId, "12", OWN, null,
                GrantCheckPort.none(), provider, NOW));

        assertInstanceOf(StoreOutcome.Stored.class, outcome, "A public issue should store without credential");
    }

    @Test
    @DisplayName("Should trust a pull request authored under the operator login or operator login of an App")
    void trustsOperatorAuthoredPullRequests() {
        var url = "https://github.com/plan-marshall/pm-mcp-core/pull/8";
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        expect(provider.readPullRequest(url)).andReturn(ProviderReadResult.ok(PullRequestView.builder().url(url)
                .state(PullRequestView.State.OPEN).title("pr").body("body").author("operator")
                .baseBranch("main").headBranch("feature").headSha("abc").headWritable(true)
                .changedPaths(List.of("src/A.java")).build()));
        expect(provider.credentialIdentity("github"))
                .andReturn(Optional.of(new CredentialIdentity("github", "operator", null)));
        replay(provider);

        var outcome = inWorkspace(tx -> StartSources.storePullRequest(tx, entries, entryId, "8", OWN, null,
                GrantCheckPort.none(), provider, NOW));

        var stored = assertInstanceOf(StoreOutcome.Stored.class, outcome, "The owned PR should store");
        assertEquals(SourceManifest.Trust.TRUSTED,
                stored.source().trust(), "An operator-authored PR should be trusted");
    }

    @Test
    @DisplayName("Should store pull requests of two repositories with the same number")
    void storesSameNumberFromTwoRepositories() {
        var ownUrl = "https://github.com/plan-marshall/pm-mcp-core/pull/5";
        var otherUrl = "https://github.com/other/repo/pull/5";
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        expect(provider.readPullRequest(ownUrl)).andReturn(ProviderReadResult.ok(pull(ownUrl)));
        expect(provider.readPullRequest(otherUrl)).andReturn(ProviderReadResult.ok(pull(otherUrl)));
        expect(provider.credentialIdentity("github")).andReturn(Optional.empty()).anyTimes();
        replay(provider);
        GrantCheckPort grants = createMock(GrantCheckPort.class);
        expect(grants.isGranted(GrantCheckPort.Request.builder()
                .target("https://github.com/other/repo").access("read").planId(null).entryId(entryId.value())
                .build())).andReturn(true);
        replay(grants);

        inWorkspace(tx -> StartSources.storePullRequest(tx, entries, entryId, "5", OWN, null, grants, provider,
                NOW));
        var second = inWorkspace(tx -> assertInstanceOf(StoreOutcome.Stored.class,
                StartSources.storePullRequest(tx, entries, entryId, otherUrl, OWN, null, grants, provider, NOW),
                "The second repository PR should store"));

        assertEquals(2, second.manifest().sources().size(),
                "Two repositories with the same PR number should both store");
    }

    @Test
    @DisplayName("Should escape control characters in the stored issue JSON")
    void escapesControlCharactersInStoredIssueJson() throws Exception {
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        var url = "https://github.com/plan-marshall/pm-mcp-core/issues/13";
        expect(provider.readIssue(url)).andReturn(ProviderReadResult.ok(IssueView.builder().url(url)
                .title("title\r\n\tcontrol").body("body").state("open").labels(List.of("a\"b"))
                .assignees(List.of()).publicIssue(true).build()));
        replay(provider);

        var stored = inWorkspace(tx -> assertInstanceOf(StoreOutcome.Stored.class,
                StartSources.storeIssue(tx, entries, entryId, "13", OWN, null,
                        de.planmarshall.core.spi.GrantCheckPort.none(), provider, NOW),
                "The issue with control characters should store"));

        var jsonPath = entries.sourcesDirectory(entryId).resolve("issues");
        var issueFile = stored.source().files().stream().filter(file -> file.path().endsWith(".json"))
                .findFirst().orElseThrow();
        var text = Files.readString(jsonPath.resolve(
                issueFile.path().substring("issues/".length())));
        assertTrue(text.contains("\\r\\n\\t"), "The stored JSON should escape control characters");
        assertTrue(text.contains("\\\"b"), "The stored JSON should escape quotes");
        var parsed = de.planmarshall.core.profile.JsonDocument.parse(text.getBytes(java.nio.charset.StandardCharsets.UTF_8), "issue.json");
        assertTrue(parsed.isObject(), "The stored issue JSON should parse as an object");
    }

    private static PullRequestView pull(String url) {
        return PullRequestView.builder().url(url).state(PullRequestView.State.OPEN).title("pr").body("body")
                .author("other").baseBranch("main").headBranch("feature").headSha("abc").headWritable(true)
                .changedPaths(List.of("src/A.java")).build();
    }
}
