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
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;


import org.easymock.EasyMock;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.profile.JsonDocument;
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
import de.planmarshall.workflow.primitive.StartSources.ReferenceRefused;
import de.planmarshall.workflow.primitive.StartSources.Repository;
import de.planmarshall.workflow.primitive.StartSources.Resolved;
import de.planmarshall.workflow.primitive.StartSources.ResolvedReference;
import de.planmarshall.workflow.primitive.StartSources.SourceRequest;
import de.planmarshall.workflow.primitive.StartSources.StoreOutcome;
import de.planmarshall.workflow.screening.IngestionDoubles;
import de.planmarshall.workflow.task.TestLocks;

/**
 * The issue and pull request references and read causes: every reference form becomes the issue or pull request URL,
 * a public issue reads without a credential and a private one fails naming the forge credential, and a pull request's
 * changed files are trusted only for the operator's forge login.
 */
@EnableGeneratorController
@DisplayName("Issue and pull request sources")
class StartSourceNetworkTest {

    private static final String PROJECT = "pm-mcp-core";
    private static final Instant NOW = Instant.parse("2026-12-17T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final Repository OWN = new Repository("github.com", "plan-marshall", "pm-mcp-core", null);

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
        var gitlabOwn = new Repository("gitlab.com", "team", "repo", null);
        var gitlabNumber = (Resolved) StartSources.resolveIssueReference("42", gitlabOwn);
        var gitlabMergeNumber = (Resolved) StartSources.resolvePullRequestReference("42", gitlabOwn);
        var codeberg = (Resolved) StartSources.resolvePullRequestReference("7",
                new Repository("codeberg.org", "team", "repo", null));
        var subgroup = (Resolved) StartSources.resolveIssueReference(
                "https://gitlab.com/team/sub/repo/-/issues/42", OWN);
        var withQuery = (Resolved) StartSources.resolveIssueReference(
                "https://github.com/plan-marshall/pm-mcp-core/issues/42?view=full", OWN);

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
        assertEquals("https://gitlab.com/team/repo/-/issues/42", gitlabNumber.reference().url(),
                "A GitLab issue number should use the GitLab path");
        assertEquals("https://gitlab.com/team/repo/-/merge_requests/42", gitlabMergeNumber.reference().url(),
                "A GitLab merge request number should use the GitLab path");
        assertEquals("https://codeberg.org/team/repo/pulls/7", codeberg.reference().url(),
                "A Codeberg pull request number should use the pulls path");
        assertEquals("team/sub", subgroup.reference().owner(),
                "A GitLab subgroup URL should keep its full namespace");
        assertEquals("https://gitlab.com/team/sub/repo", subgroup.reference().target(),
                "A GitLab subgroup target should include the full namespace");
        assertEquals("https://github.com/plan-marshall/pm-mcp-core/issues/42", withQuery.reference().url(),
                "A query string should not stay in the canonical source URL");
        assertInstanceOf(StartSources.ReferenceRefused.class,
                StartSources.resolveIssueReference("https://github.com/o/r/issues/0", OWN),
                "An issue number of zero should be refused");
        var other = (Resolved) StartSources.resolveIssueReference(
                "https://gitlab.example.test/team/repo/issues/9", OWN);
        assertTrue(other.reference().otherRepository(), "Another forge repository should be another one");
        assertEquals("https://gitlab.example.test/team/repo", other.reference().target(),
                "The target should name the other repository");
        var ported = (Resolved) StartSources.resolveIssueReference(
                "https://github.com:8443/plan-marshall/pm-mcp-core/issues/42", OWN);
        assertEquals("https://github.com:8443/plan-marshall/pm-mcp-core/issues/42", ported.reference().url(),
                "A non-default port should stay in the canonical URL");
        assertEquals("https://github.com:8443/plan-marshall/pm-mcp-core", ported.reference().target(),
                "A non-default port should stay in the grant target");
        assertTrue(ported.reference().otherRepository(), "A different port should be another repository");
        var defaultPortOwn = new Repository("github.com:443", "plan-marshall", "pm-mcp-core", null);
        var defaultPortUrl = (Resolved) StartSources.resolvePullRequestReference(
                "https://github.com:443/plan-marshall/pm-mcp-core/pull/7", defaultPortOwn);
        assertFalse(defaultPortUrl.reference().otherRepository(),
                "The default HTTPS port should normalize away");
        assertEquals("https://github.com/plan-marshall/pm-mcp-core/pull/7", defaultPortUrl.reference().url(),
                "The canonical URL should drop the default HTTPS port");
    }

    @Test
    @DisplayName("Should refuse an unknown provider failure cause at construction")
    void refusesUnknownProviderFailureCause() {
        assertThrows(IllegalArgumentException.class, () -> ProviderReadResult.failed("timeout"),
                "A cause outside the closed set should be refused");
        assertTrue(ProviderReadResult.ok("value").valueIfPresent().isPresent(),
                "A successful read should expose its value");
        assertTrue(ProviderReadResult.failed("not_found").valueIfPresent().isEmpty(),
                "A failed read should expose no value");
    }

    private static Stream<Arguments> malformedReferences() {
        var longOwner = "o".repeat(250);
        var longName = "r".repeat(250);
        return Stream.of(
                Arguments.of("a zero number is not_found", "0", false, "not_found"),
                Arguments.of("an over-long number is not_found", "999999999999999999999", false, "not_found"),
                Arguments.of("a non-numeric reference is malformed_url", "abc", false, "malformed_url"),
                Arguments.of("a cleartext URL is not_https", "http://github.com/o/r/issues/1", false, "not_https"),
                Arguments.of("a cleartext pull request URL is not_https", "http://github.com/o/r/pull/1", true,
                        "not_https"),
                Arguments.of("a malformed URL is malformed_url", "https://[bad", false, "malformed_url"),
                Arguments.of("a URL with user information is url_user_info",
                        "https://user:secret@github.com/o/r/issues/1", false, "url_user_info"),
                Arguments.of("user information before an unusual host is url_user_info",
                        "https://user@git_hub.com/o/r/issues/1", false, "url_user_info"),
                Arguments.of("a host without a path is malformed_url", "https://github.com", false,
                        "malformed_url"),
                Arguments.of("a root path is malformed_url", "https://github.com/", false, "malformed_url"),
                Arguments.of("an empty segment is malformed_url", "https://github.com/o//r/issues/1", false,
                        "malformed_url"),
                Arguments.of("a URL without an issue path is not_readable", "https://github.com/o/r", false,
                        "not_readable"),
                Arguments.of("a pull URL as an issue is not_readable", "https://github.com/o/r/pull/1", false,
                        "not_readable"),
                Arguments.of("a parent segment is dotted_segment", "https://github.com/o/../r/issues/1", false,
                        "dotted_segment"),
                Arguments.of("an encoded parent segment is dotted_segment",
                        "https://github.com/o/%2e%2e/r/issues/1", false, "dotted_segment"),
                Arguments.of("a segment of one dot is dotted_segment", "https://github.com/o/./r/pull/1", true,
                        "dotted_segment"),
                Arguments.of("a non-numeric issue number is not_readable",
                        "https://github.com/o/r/issues/abc", false, "not_readable"),
                Arguments.of("a prefixed issue number is not_readable", "https://github.com/o/r/issues/0x1", false,
                        "not_readable"),
                Arguments.of("an over-long issue number is not_found",
                        "https://github.com/o/r/issues/999999999999999999999", false, "not_found"),
                Arguments.of("a GitLab path without separator is not_readable",
                        "https://gitlab.com/team/repo/issues/1", false, "not_readable"),
                Arguments.of("a merge request as an issue is not_readable",
                        "https://gitlab.com/team/repo/-/merge_requests/1", false, "not_readable"),
                Arguments.of("a GitLab issue tab as a pull is not_readable",
                        "https://gitlab.com/team/repo/-/issues/1/changes", true, "not_readable"),
                Arguments.of("a GitLab unknown tab is not_readable",
                        "https://gitlab.com/team/repo/-/merge_requests/1/issues", true, "not_readable"),
                Arguments.of("a GitLab zero number is not_found", "https://gitlab.com/team/repo/-/issues/0", false,
                        "not_found"),
                Arguments.of("a GitHub unknown pull tab is not_readable",
                        "https://github.com/o/r/pull/1/unknown", true, "not_readable"),
                Arguments.of("a Codeberg pull path is not_readable", "https://codeberg.org/o/r/pull/1", true,
                        "not_readable"),
                Arguments.of("an over-long reference URL is not_readable",
                        "https://github.com/" + longOwner + "/" + longName + "/issues/1", false,
                        "not_readable"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("malformedReferences")
    @DisplayName("Should refuse every malformed or unsupported reference form")
    void refusesMalformedReferences(String label, String reference, boolean pullRequest, String cause) {
        var referenced = pullRequest ? StartSources.resolvePullRequestReference(reference, OWN)
                : StartSources.resolveIssueReference(reference, OWN);
        assertRefused(referenced, cause);
    }

    @Test
    @DisplayName("Should accept every supported URL tab and trailing slash form")
    void acceptsReferenceTabsAndTrailingSlashes() {
        assertInstanceOf(Resolved.class, StartSources.resolvePullRequestReference(
                "https://gitlab.com/team/repo/-/merge_requests/1/changes", OWN), "A GitLab MR tab should resolve");
        assertInstanceOf(Resolved.class, StartSources.resolvePullRequestReference(
                "https://github.com/o/r/pull/1/files", OWN), "A GitHub PR tab should resolve");
        assertInstanceOf(Resolved.class, StartSources.resolvePullRequestReference(
                "https://codeberg.org/o/r/pulls/1/commits", OWN), "A Codeberg PR tab should resolve");
        assertInstanceOf(Resolved.class, StartSources.resolveIssueReference(
                "https://codeberg.org/o/r/issues/1", OWN), "A Codeberg issue should resolve");
        var customPulls = (Resolved) StartSources.resolvePullRequestReference(
                "https://gitlab.example.test/team/repo/pulls/1", OWN);
        assertEquals("https://gitlab.example.test/team/repo/pulls/1", customPulls.reference().url(),
                "An unknown host pulls route should resolve");
        assertInstanceOf(Resolved.class, StartSources.resolvePullRequestReference(
                        "https://gitlab.example.test/team/repo/pulls/1/files", OWN),
                "An unknown host pull tab should resolve");
        assertInstanceOf(Resolved.class, StartSources.resolveIssueReference(
                "https://github.com/o/r/issues/1/", OWN), "A trailing slash should resolve");
        assertEquals("https://github.com/o/r",
                new Repository("github.com", "o", "r", null).webBase(),
                "The repository web base should be the HTTPS base");
        assertThrows(IllegalArgumentException.class, () -> new Repository("", "o", "r", null),
                "A blank repository host should be refused");
    }

    private static void assertRefused(StartSources.Referenced referenced, String cause) {
        var refused = assertInstanceOf(StartSources.ReferenceRefused.class, referenced,
                "The reference should be refused");
        assertEquals(cause, refused.cause(), "The refusal should name its cause");
    }

    @Test
    @DisplayName("Should name the forge credential when a non-public issue needs one")
    void namesTheForgeCredential() {
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        var url = "https://github.com/plan-marshall/pm-mcp-core/issues/11";
        expect(provider.readIssue(url)).andReturn(ProviderReadResult.failed("no_credential"));
        replay(provider);

        var outcome = withoutCommit(tx -> StartSources.storeIssue(tx, entries, entryId,
                request("11", provider), NOW));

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
        expect(provider.readIssue(url)).andReturn(ProviderReadResult.ok(issueView(url)));
        expect(provider.credentialIdentity("github")).andReturn(Optional.empty());
        replay(provider);

        var outcome = inWorkspace(tx -> StartSources.storeIssue(tx, entries, entryId,
                request("12", provider), NOW));

        assertInstanceOf(StoreOutcome.Stored.class, outcome, "A public issue should store without credential");
    }

    @Test
    @DisplayName("Should trust a pull request authored under the operator login or operator login of an App")
    void trustsOperatorAuthoredPullRequests() throws Exception {
        var url = "https://github.com/plan-marshall/pm-mcp-core/pull/8";
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        expect(provider.readPullRequest(url)).andReturn(ProviderReadResult.ok(pullRequestView(url, "operator")));
        expect(provider.credentialIdentity("github"))
                .andReturn(Optional.of(new CredentialIdentity("github", "operator", null)));
        replay(provider);

        var outcome = inWorkspace(tx -> StartSources.storePullRequest(tx, entries, entryId,
                request("8", provider), NOW));

        var stored = assertInstanceOf(StoreOutcome.Stored.class, outcome, "The owned PR should store");
        assertEquals(SourceManifest.Trust.UNTRUSTED,
                stored.source().trust(), "The PR title and body should stay untrusted");
        assertEquals(SourceManifest.Verdict.UNSCREENED,
                stored.source().verdict(), "The PR title and body should await screening");
        var json = stored.source().files().stream().filter(file -> file.path().endsWith(".json"))
                .findFirst().orElseThrow();
        var text = Files.readString(entries.sourcesDirectory(entryId).resolve(json.path()), StandardCharsets.UTF_8);
        assertTrue(text.contains("\"operator_authored\":true"),
                "The sidecar should record the operator authorship");
        assertTrue(text.contains("\"changed_files_trusted\":true"),
                "The authored changed files should be marked trusted");
    }

    @Test
    @DisplayName("Should store a GitLab subgroup issue under an encoded directory key")
    void storesGitLabSubgroupIssue() {
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        var url = "https://gitlab.com/team/sub/repo/-/issues/16";
        expect(provider.readIssue(url)).andReturn(ProviderReadResult.ok(issueView(url)));
        replay(provider);

        var own = new Repository("gitlab.com", "team/sub", "repo", null);
        var stored = assertInstanceOf(StoreOutcome.Stored.class, inWorkspace(tx -> StartSources.storeIssue(tx,
                entries, entryId, new SourceRequest(url, own, null, GrantCheckPort.none(), provider, IngestionDoubles.validator(), null), NOW)),
                "The GitLab subgroup issue should store");
        var json = stored.source().files().stream().filter(file -> file.path().endsWith(".json"))
                .findFirst().orElseThrow();
        assertTrue(json.path().contains("team-sub-repo-16-"),
                "The source directory should carry the bounded repository key");
    }

    @ParameterizedTest(name = "granted {0}: {1}")
    @CsvSource({"false, grant_missing", "true, not_readable"})
    @DisplayName("Should check the grant of a pull request of another repository and never read or adopt it")
    void refusesForeignPullRequestBeforeReading(boolean granted, String cause) {
        var otherUrl = "https://github.com/other/repo/pull/5";
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        replay(provider);
        GrantCheckPort grants = createMock(GrantCheckPort.class);
        expect(grants.isGranted(GrantCheckPort.Request.builder().target("https://github.com/other/repo")
                .access("read").entryId(entryId.value()).build())).andReturn(granted);
        replay(grants);

        var foreign = assertInstanceOf(StoreOutcome.Failed.class, withoutCommit(tx -> StartSources.storePullRequest(tx,
                entries, entryId, new SourceRequest(otherUrl, OWN, null, grants, provider, IngestionDoubles.validator(), null), NOW)),
                "A foreign pull request should be refused");

        assertEquals(cause, foreign.cause(), "The foreign pull request should name its cause");
        verify(provider, grants);
    }

    private static Stream<Arguments> authorship() {
        // The author of the pull request, the credential's login and its operator login.
        return Stream.of(Arguments.of("Operator", new CredentialIdentity("github", "operator", null), true),
                Arguments.of("operator", new CredentialIdentity("github", "app-bot", "operator"), true),
                Arguments.of("app-bot", new CredentialIdentity("github", "app-bot", "operator"), false),
                Arguments.of("operator", null, false),
                Arguments.of("", new CredentialIdentity("github", "", null), false),
                Arguments.of(" ", new CredentialIdentity("github", "app-bot", " "), false),
                Arguments.of("", new CredentialIdentity("github", "operator", null), false));
    }

    @ParameterizedTest(name = "author {0} of {1}: {2}")
    @MethodSource("authorship")
    @DisplayName("Should take a pull request for the operator's own only when both name the same login")
    void authoredByTheOperator(String author, @Nullable CredentialIdentity identity, boolean authored) {
        var pullRequest = pullRequestView("https://github.com/plan-marshall/pm-mcp-core/pull/11", author);

        assertEquals(authored, StartSources.isOperatorAuthored(pullRequest, identity),
                "Only a named, equal login makes it the operator's");
    }

    private static Stream<Arguments> answersOfAnotherReference() {
        return Stream.of(
                Arguments.of("another number", "https://github.com/plan-marshall/pm-mcp-core/%s/12"),
                Arguments.of("another repository", "https://github.com/plan-marshall/pm-mcp-other/%s/11"),
                Arguments.of("another owner", "https://github.com/other/pm-mcp-core/%s/11"),
                Arguments.of("another host", "https://codeberg.org/plan-marshall/pm-mcp-core/%s/11"),
                Arguments.of("another port", "https://github.com:8443/plan-marshall/pm-mcp-core/%s/11"),
                Arguments.of("no URL of a source", "https://github.com/plan-marshall/pm-mcp-core?%s"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("answersOfAnotherReference")
    @DisplayName("Should store nothing when the forge answers another issue or pull request than the one named")
    void refusesAnAnswerOfAnotherReference(String label, String answered) {
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        expect(provider.readIssue("https://github.com/plan-marshall/pm-mcp-core/issues/11"))
                .andReturn(ProviderReadResult.ok(issueView(answered.formatted("issues"))));
        expect(provider.readPullRequest("https://github.com/plan-marshall/pm-mcp-core/pull/11"))
                .andReturn(ProviderReadResult.ok(pullRequestView(answered.formatted("pull"), "operator")));
        expect(provider.credentialIdentity("github")).andReturn(Optional.empty()).anyTimes();
        replay(provider);

        var issue = withoutCommit(tx -> StartSources.storeIssue(tx, entries, entryId, request("11", provider), NOW));
        var pullRequest = withoutCommit(
                tx -> StartSources.storePullRequest(tx, entries, entryId, request("11", provider), NOW));

        assertEquals("not_readable", assertInstanceOf(StoreOutcome.Failed.class, issue,
                "Another issue should not be stored: " + label).cause(), "The issue should be not_readable");
        assertEquals("not_readable", assertInstanceOf(StoreOutcome.Failed.class, pullRequest,
                "Another pull request is not stored").cause(), "The pull request should be not_readable");
        verify(provider);
    }

    @Test
    @DisplayName("Should accept an answer that writes the repository in another case or names the default port")
    void acceptsAnEquivalentAnswer() {
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        expect(provider.readIssue("https://github.com/plan-marshall/pm-mcp-core/issues/11")).andReturn(
                ProviderReadResult.ok(issueView("https://github.com:443/Plan-Marshall/PM-MCP-Core/issues/11")));
        replay(provider);

        var outcome = inWorkspace(tx -> StartSources.storeIssue(tx, entries, entryId, request("11", provider), NOW));

        assertInstanceOf(StoreOutcome.Stored.class, outcome, "An equivalent URL is the same issue");
    }

    @Test
    @DisplayName("Should store an issue whose repository key is bounded and distinct")
    void boundsAndDistinguishesIssueDirectoryKeys() {
        var longGroup = "g".repeat(61);
        var longProject = "p".repeat(121);
        var longOwn = new Repository("gitlab.com", longGroup + "/" + longGroup, longProject, null);
        var longUrl = "https://gitlab.com/" + longGroup + "/" + longGroup + "/" + longProject + "/-/issues/1";
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        expect(provider.readIssue(longUrl)).andReturn(ProviderReadResult.ok(issueView(longUrl)));
        expect(provider.readIssue("https://gitlab.com/a-b/c/-/issues/22"))
                .andReturn(ProviderReadResult.ok(issueView("https://gitlab.com/a-b/c/-/issues/22")));
        expect(provider.readIssue("https://gitlab.com/a/b-c/-/issues/22"))
                .andReturn(ProviderReadResult.ok(issueView("https://gitlab.com/a/b-c/-/issues/22")));
        replay(provider);

        var bounded = inWorkspace(tx -> assertInstanceOf(StoreOutcome.Stored.class, StartSources.storeIssue(tx,
                        entries, entryId, new SourceRequest(longUrl, longOwn, null, GrantCheckPort.none(), provider, IngestionDoubles.validator(), null), NOW),
                "The long GitLab names should store"));
        var first = inWorkspace(tx -> assertInstanceOf(StoreOutcome.Stored.class, StartSources.storeIssue(tx,
                        entries, entryId,
                        new SourceRequest("https://gitlab.com/a-b/c/-/issues/22",
                                new Repository("gitlab.com", "a-b", "c", null), null, GrantCheckPort.none(), provider,
                                IngestionDoubles.validator(), null), NOW),
                "The first ambiguous repository should store"));
        var second = inWorkspace(tx -> assertInstanceOf(StoreOutcome.Stored.class, StartSources.storeIssue(tx,
                        entries, entryId,
                        new SourceRequest("https://gitlab.com/a/b-c/-/issues/22",
                                new Repository("gitlab.com", "a", "b-c", null), null, GrantCheckPort.none(), provider,
                                IngestionDoubles.validator(), null), NOW),
                "The second ambiguous repository should store"));

        var json = bounded.source().files().stream().filter(file -> file.path().endsWith(".json"))
                .findFirst().orElseThrow();
        var key = json.path().substring("issues/".length(), json.path().length() - "/issue.json".length());
        assertTrue(key.length() <= 255, "The generated directory key should fit a path segment");
        assertNotEquals(first.source().files().getFirst().path(), second.source().files().getFirst().path(), "Two ambiguous repositories should have distinct keys");
        verify(provider);
    }

    @Test
    @DisplayName("Should refuse a case-equivalent duplicate as duplicate_source")
    void refusesCaseEquivalentDuplicate() {
        var own = new Repository("github.com", "Owner", "Repo", null);
        var firstUrl = "https://github.com/Owner/Repo/issues/21";
        var secondUrl = "https://github.com/owner/repo/issues/21";
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        expect(provider.readIssue(firstUrl)).andReturn(ProviderReadResult.ok(issueView(firstUrl)));
        expect(provider.readIssue(secondUrl)).andReturn(ProviderReadResult.ok(issueView(secondUrl)));
        replay(provider);

        inWorkspace(tx -> assertInstanceOf(StoreOutcome.Stored.class, StartSources.storeIssue(tx, entries, entryId,
                        new SourceRequest(firstUrl, own, null, GrantCheckPort.none(), provider, IngestionDoubles.validator(), null), NOW),
                "The first issue should store"));
        var duplicate = assertInstanceOf(StoreOutcome.Failed.class, withoutCommit(tx -> StartSources.storeIssue(tx,
                entries, entryId, new SourceRequest(secondUrl, own, null, GrantCheckPort.none(), provider, IngestionDoubles.validator(), null), NOW)),
                "The case-equivalent issue should be refused");

        assertEquals("duplicate_source", duplicate.cause(), "The duplicate should be duplicate_source");
        assertEquals(1, entries.readSources(entryId).orElseThrow().sources().size(),
                "Only one case-equivalent source should be stored");
        verify(provider);
    }

    @Test
    @DisplayName("Should escape control characters in the stored issue JSON")
    void escapesControlCharactersInStoredIssueJson() throws Exception {
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        var url = "https://github.com/plan-marshall/pm-mcp-core/issues/13";
        expect(provider.readIssue(url)).andReturn(ProviderReadResult.ok(IssueView.builder().url(url)
                .title("title\\\b\f\u0001\r\n\tcontrol").body("body").state("open").labels(List.of("a\"b"))
                .assignees(List.of()).publicIssue(true).build()));
        replay(provider);

        var stored = inWorkspace(tx -> assertInstanceOf(StoreOutcome.Stored.class,
                StartSources.storeIssue(tx, entries, entryId, request("13", provider), NOW),
                "The issue with control characters should store"));

        var jsonPath = entries.sourcesDirectory(entryId).resolve("issues");
        var issueFile = stored.source().files().stream().filter(file -> file.path().endsWith(".json"))
                .findFirst().orElseThrow();
        var text = Files.readString(jsonPath.resolve(
                issueFile.path().substring("issues/".length())));
        assertFalse(text.contains("\\r") || text.contains("\\n"), "A line break should not stay in a title of one line");
        assertTrue(text.contains("\\t"), "The stored JSON should escape control characters");
        assertTrue(text.contains("\\\"b"), "The stored JSON should escape quotes");
        assertTrue(text.contains("\\\\\\b \\u0001"), "The stored JSON should escape other controls");
        var parsed = JsonDocument.parse(text.getBytes(StandardCharsets.UTF_8), "issue.json");
        assertTrue(parsed.isObject(), "The stored issue JSON should parse as an object");
    }

    @Test
    @DisplayName("Should read the forge of a self-hosted project from its derived provider, by number and by URL")
    void resolvesTheOwnForgeFromTheDerivedProvider() {
        // the hosts, the provider ids and the URL grammars of the forges are the contract
        var gitlab = new Repository("gitlab.example.com", "team", "repo", "gitlab");
        var forgejo = new Repository("git.example.org", "team", "repo", "forgejo");

        var issueNumber = StartSources.resolveIssueReference("7", gitlab);
        var issueUrl = StartSources.resolveIssueReference("https://gitlab.example.com/team/repo/-/issues/7", gitlab);
        var mergeNumber = StartSources.resolvePullRequestReference("7", gitlab);
        var pullNumber = StartSources.resolvePullRequestReference("7", forgejo);
        var pullUrl = StartSources.resolvePullRequestReference("https://git.example.org/team/repo/pulls/7", forgejo);

        assertAll("the own forge of a self-hosted project",
                () -> assertEquals(new Resolved(new ResolvedReference(
                        "https://gitlab.example.com/team/repo/-/issues/7", "gitlab.example.com", "team", "repo", 7,
                        false, "gitlab")), issueNumber, "a number is the GitLab issue URL"),
                () -> assertEquals(issueNumber, issueUrl, "the own issue URL resolves the same"),
                () -> assertEquals(new Resolved(new ResolvedReference(
                        "https://gitlab.example.com/team/repo/-/merge_requests/7", "gitlab.example.com", "team",
                        "repo", 7, false, "gitlab")), mergeNumber, "a number is the merge request URL"),
                () -> assertEquals(new Resolved(new ResolvedReference(
                        "https://git.example.org/team/repo/pulls/7", "git.example.org", "team", "repo", 7, false,
                        "forgejo")), pullNumber, "a number is the Forgejo pull URL"),
                () -> assertEquals(pullNumber, pullUrl, "the own pull URL resolves the same"));
    }

    @Test
    @DisplayName("Should read the own forge of a host with a port and of a host named like a forge from the provider")
    void readsTheOwnForgeBesideAPortAndAForgeName() {
        // the hosts, the provider ids and the URL grammars of the forges are the contract
        var namedLikeAForge = new Repository("gitlab", "team", "repo", "forgejo");
        var withPort = new Repository("git.example.com:8443", "team", "repo", "gitlab");

        var pull = StartSources.resolvePullRequestReference("7", namedLikeAForge);
        var issueNumber = StartSources.resolveIssueReference("7", withPort);
        var issueUrl = StartSources.resolveIssueReference("https://git.example.com:8443/team/repo/-/issues/7",
                withPort);
        var ipv6 = new Repository("[::1]:8443", "team", "repo", "gitlab");
        var ipv6Number = StartSources.resolveIssueReference("7", ipv6);
        var ipv6Url = StartSources.resolveIssueReference("https://[::1]:8443/team/repo/-/issues/7", ipv6);

        assertAll("the own forge beside a port and a forge name",
                () -> assertEquals(new Resolved(new ResolvedReference("https://gitlab/team/repo/pulls/7", "gitlab",
                        "team", "repo", 7, false, "forgejo")), pull, "the provider names the forge of the host"),
                () -> assertEquals(new Resolved(new ResolvedReference(
                        "https://git.example.com:8443/team/repo/-/issues/7", "git.example.com:8443", "team", "repo",
                        7, false, "gitlab")), issueNumber, "a number keeps the port of the host"),
                () -> assertEquals(issueNumber, issueUrl, "the own URL with the port resolves the same"),
                () -> assertInstanceOf(Resolved.class, ipv6Number, "an IPv6 host resolves its number"),
                () -> assertEquals(ipv6Number, ipv6Url, "the own URL of an IPv6 host resolves the same"));
    }

    @Test
    @DisplayName("Should keep a URL of another unknown host as it is today, also for a self-hosted project (control)")
    void keepsAnotherUnknownHost() {
        // the hosts and the URL grammar are the contract
        var gitlab = new Repository("gitlab.example.com", "team", "repo", "gitlab");

        var foreign = StartSources.resolvePullRequestReference("https://other.example.net/o/r/pull/3", gitlab);
        var foreignGitLabPath = StartSources.resolveIssueReference(
                "https://other.example.net/o/r/-/issues/3", gitlab);

        assertAll("another unknown host",
                () -> assertEquals(new Resolved(new ResolvedReference("https://other.example.net/o/r/pull/3",
                                "other.example.net", "o", "r", 3, true, "other.example.net")), foreign,
                        "the host stays its own forge key"),
                () -> assertInstanceOf(ReferenceRefused.class, foreignGitLabPath,
                        "the provider is not lent to another host"));
    }

    @Test
    @DisplayName("Should let no provider override a host whose forge is fixed, and take none outside the three forges")
    void keepsTheForgeOfAKnownHost() {
        // the hosts and the provider ids are the contract
        var mislabelled = new Repository("github.com", "team", "repo", "gitlab");

        var number = StartSources.resolveIssueReference("7", mislabelled);

        assertAll("a provider that contradicts the host",
                () -> assertEquals(new Resolved(new ResolvedReference("https://github.com/team/repo/issues/7",
                        "github.com", "team", "repo", 7, false, "github")), number, "github.com stays GitHub"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Repository("git.example.org", "team", "repo", "other.example.net"),
                        "a provider outside the three is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Repository("git.example.org", "team", "repo", "GitLab"),
                        "a provider in another case is refused"));
    }

    @Test
    @DisplayName("Should start a project on a self-hosted GitLab from its own issue, and Forgejo from its own pull")
    void storesTheOwnSourcesOfSelfHostedForges() {
        // the hosts, the provider ids and the URL grammars of the forges are the contract
        var issueUrl = "https://gitlab.example.com/team/repo/-/issues/16";
        var pullUrl = "https://git.example.org/team/repo/pulls/8";
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        expect(provider.readIssue(issueUrl)).andReturn(ProviderReadResult.ok(issueView(issueUrl))).times(2);
        expect(provider.readPullRequest(pullUrl)).andReturn(ProviderReadResult.ok(pullRequestView(pullUrl, "operator")));
        expect(provider.credentialIdentity("gitlab")).andReturn(Optional.empty()).anyTimes();
        expect(provider.credentialIdentity("forgejo"))
                .andReturn(Optional.of(new CredentialIdentity("forgejo", "operator", null)));
        replay(provider);
        var gitlab = new Repository("gitlab.example.com", "team", "repo", "gitlab");
        var forgejo = new Repository("git.example.org", "team", "repo", "forgejo");

        var byNumber = inWorkspace(tx -> StartSources.storeIssue(tx, entries, entryId, new SourceRequest("16", gitlab,
                null, GrantCheckPort.none(), provider, IngestionDoubles.validator(), null), NOW));
        var byUrl = withoutCommit(tx -> StartSources.storeIssue(tx, entries, entryId, new SourceRequest(issueUrl,
                gitlab, null, GrantCheckPort.none(), provider, IngestionDoubles.validator(), null), NOW));
        var pull = inWorkspace(tx -> StartSources.storePullRequest(tx, entries, entryId, new SourceRequest("8",
                forgejo, null, GrantCheckPort.none(), provider, IngestionDoubles.validator(), null), NOW));

        assertAll("the own sources of self-hosted forges",
                () -> assertInstanceOf(StoreOutcome.Stored.class, byNumber, "the own issue stores by its number"),
                () -> assertEquals("duplicate_source", assertInstanceOf(StoreOutcome.Failed.class, byUrl,
                        "the URL names the stored issue").cause(), "the URL reaches the same issue"),
                () -> assertInstanceOf(StoreOutcome.Stored.class, pull, "the own pull request stores"));
        verify(provider);
    }

    @Test
    @DisplayName("Should store the own issue of a self-hosted GitLab that listens on a port of its own")
    void storesTheOwnIssueOfAHostWithAPort() {
        // the host with its port, the provider id and the URL grammar are the contract
        var issueUrl = "https://git.example.com:8443/team/repo/-/issues/16";
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        expect(provider.readIssue(issueUrl)).andReturn(ProviderReadResult.ok(issueView(issueUrl)));
        expect(provider.credentialIdentity("gitlab")).andReturn(Optional.empty()).anyTimes();
        replay(provider);
        var gitlab = new Repository("git.example.com:8443", "team", "repo", "gitlab");

        var stored = inWorkspace(tx -> StartSources.storeIssue(tx, entries, entryId, new SourceRequest("16", gitlab,
                null, GrantCheckPort.none(), provider, IngestionDoubles.validator(), null), NOW));

        assertInstanceOf(StoreOutcome.Stored.class, stored, "the answer names the own issue beside the port");
        verify(provider);
    }

    @Test
    @DisplayName("Should still refuse an answer that names another repository of a self-hosted forge")
    void refusesAnotherRepositoryOfASelfHostedForge() {
        // the hosts, the provider id and the URL grammar are the contract
        var url = "https://gitlab.example.com/team/repo/-/issues/16";
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        expect(provider.readIssue(url))
                .andReturn(ProviderReadResult.ok(issueView("https://gitlab.example.com/team/other/-/issues/16")));
        expect(provider.credentialIdentity("gitlab")).andReturn(Optional.empty()).anyTimes();
        replay(provider);
        var gitlab = new Repository("gitlab.example.com", "team", "repo", "gitlab");

        var outcome = withoutCommit(tx -> StartSources.storeIssue(tx, entries, entryId, new SourceRequest("16", gitlab,
                null, GrantCheckPort.none(), provider, IngestionDoubles.validator(), null), NOW));

        assertEquals("not_readable", assertInstanceOf(StoreOutcome.Failed.class, outcome,
                "an answer of another repository is refused").cause(), "the cause is not_readable");
        verify(provider);
    }

    private static SourceRequest request(String reference, ProviderReadPort provider) {
        return new SourceRequest(reference, OWN, null, GrantCheckPort.none(), provider, IngestionDoubles.validator(), null);
    }

    private static IssueView issueView(String url) {
        return IssueView.builder().url(url).title(Generators.letterStrings(3, 12).next())
                .body(Generators.letterStrings(5, 20).next()).state("open")
                .labels(List.of(Generators.letterStrings(3, 8).next()))
                .assignees(List.of(Generators.letterStrings(3, 8).next())).publicIssue(true).build();
    }

    private static PullRequestView pullRequestView(String url, String author) {
        return PullRequestView.builder().url(url).state(PullRequestView.State.OPEN)
                .title(Generators.letterStrings(3, 12).next()).body(Generators.letterStrings(5, 20).next())
                .author(author).baseBranch(Generators.letterStrings(3, 8).next())
                .headBranch(Generators.letterStrings(3, 8).next()).headSha(Generators.letterStrings(8, 16).next())
                .headWritable(true).changedPaths(List.of("src/" + Generators.letterStrings(3, 8).next() + ".java"))
                .build();
    }
}
