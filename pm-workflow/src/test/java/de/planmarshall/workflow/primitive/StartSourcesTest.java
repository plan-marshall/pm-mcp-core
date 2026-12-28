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
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.spi.CredentialIdentity;
import de.planmarshall.core.spi.GrantCheckPort;
import de.planmarshall.core.spi.IssueView;
import de.planmarshall.core.spi.ProviderReadPort;
import de.planmarshall.core.spi.ProviderReadResult;
import de.planmarshall.core.spi.PullRequestView;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.Lesson;
import de.planmarshall.core.store.LessonFrontMatter;
import de.planmarshall.core.store.LessonId;
import de.planmarshall.core.store.LessonResolution;
import de.planmarshall.core.store.LessonStore;
import de.planmarshall.core.store.LessonSubmission;
import de.planmarshall.core.store.PendingEntryRecord;
import de.planmarshall.core.store.PendingEntryRecord.Bootstrap;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.PlanOverrides;
import de.planmarshall.core.store.PlanOverridesStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.SourceManifest.Kind;
import de.planmarshall.core.store.SourceManifest.Trust;
import de.planmarshall.core.store.SourceManifest.Verdict;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.primitive.StartSourceOffer.Offers;
import de.planmarshall.workflow.primitive.StartSources.LessonCheck;
import de.planmarshall.workflow.primitive.StartSources.LessonUnavailable;
import de.planmarshall.workflow.primitive.StartSources.PremiseAnswer;
import de.planmarshall.workflow.primitive.StartSources.PremiseTargets;
import de.planmarshall.workflow.primitive.StartSources.Repository;
import de.planmarshall.workflow.primitive.StartSources.SourceRequest;
import de.planmarshall.workflow.primitive.StartSources.StoreOutcome;
import de.planmarshall.workflow.screening.IngestionDoubles;
import de.planmarshall.workflow.task.TestLocks;

/**
 * The start's sources as a list and per kind: the offers and the removal, the description, the issue and the pull
 * request through the provider and grant ports, the lesson with its premise check, the local changes, the back
 * transitions and the pull request's base-branch write.
 */
@EnableGeneratorController
@DisplayName("Start sources")
class StartSourcesTest {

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
        audit = createNiceMock(AuditSink.class);
        entryId = new EntryId("ent-%016x".formatted(0x1abcL));
        inWorkspace(tx -> {
            var entryRecord = PendingEntryRecord.builder().entryId(entryId).kind(PendingEntryRecord.Kind.PLAN)
                    .createdAt(NOW).updatedAt(NOW)
                    .bootstrap(Bootstrap.builder().state("start.sources").callStack(List.of()).facts("{}")
                            .options("{}").build())
                    .build();
            entries.create(tx, entryRecord);
            return null;
        });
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

    private <T> T inLessons(JournalScope lessons, Function<ScopeTransaction, T> work) {
        try (var lock = locks.openTransaction()) {
            lock.acquire(lessons.lockKey());
            var tx = ScopeTransaction.open(lock, lessons, audit, CLOCK);
            var result = work.apply(tx);
            tx.commit();
            return result;
        }
    }

    private SourceManifest manifest() {
        return entries.readSources(entryId).orElseThrow();
    }

    @Test
    @DisplayName("Should offer the combinations and the disabled back link")
    void offersCombinationsAndBack() {
        Offers empty = StartSourceOffer.offers(Set.of(), "landing.pull-request");
        Offers withPr = StartSourceOffer.offers(Set.of(Kind.PR), "landing.pull-request");
        Offers withIssue = StartSourceOffer.offers(Set.of(Kind.ISSUE), "landing.pull-request");
        Offers withLesson = StartSourceOffer.offers(Set.of(Kind.LESSON), "landing.pull-request");
        Offers withLocal = StartSourceOffer.offers(Set.of(Kind.LOCAL_CHANGES), "landing.pull-request");
        Offers withLocalDescription = StartSourceOffer.offers(Set.of(Kind.DESCRIPTION, Kind.LOCAL_CHANGES),
                "landing.pull-request");
        Offers landingFiles = StartSourceOffer.offers(Set.of(Kind.DESCRIPTION), "landing.files");

        assertTrue(empty.offer(Kind.PR).orElseThrow().offered(), "A pr combines with an empty list");
        assertTrue(empty.offer(Kind.LOCAL_CHANGES).orElseThrow().offered(),
                "Local changes combine with an empty list");
        assertFalse(withPr.offer(Kind.ISSUE).orElseThrow().offered(), "An issue does not combine with a pr");
        assertFalse(withIssue.offer(Kind.PR).orElseThrow().offered(), "A pr does not combine with an issue");
        assertTrue(withPr.offer(Kind.DESCRIPTION).orElseThrow().offered(),
                "A description combines with a pr");
        assertTrue(withPr.offer(Kind.DOCUMENTS).orElseThrow().offered(),
                "Documents combine with a pr");
        assertFalse(withLesson.offer(Kind.PR).orElseThrow().offered(),
                "A pr does not combine with a lesson");
        assertFalse(withLocal.offer(Kind.PR).orElseThrow().offered(),
                "A pr does not combine with local changes");
        assertFalse(withLocal.offer(Kind.LOCAL_CHANGES).orElseThrow().offered(),
                "Local changes are not offered twice");
        assertFalse(withLocalDescription.offer(Kind.ISSUE).orElseThrow().offered(),
                "An issue does not combine with local changes");
        assertFalse(withLocalDescription.offer(Kind.LOCAL_CHANGES).orElseThrow().offered(), "Stored local changes should be disabled");
        assertEquals(StartSourceOffer.LANDING_SETTING,
                landingFiles.offer(Kind.LOCAL_CHANGES).orElseThrow().reason(),
                "landing.files should name the landing setting");
        assertTrue(empty.back().offered() && empty.back().enabled(),
                "back should be enabled while no source is stored");
        assertEquals(StartSourceOffer.SOURCE_STORED, withPr.back().reason(),
                "back should be disabled with its reason once stored");
    }

    @Test
    @DisplayName("Should store descriptions once per call and remove a source")
    void storesAndRemovesSources() {
        var chatOrigin = CoreGenerators.chatOrigins().next();
        var first = inWorkspace(tx -> (StoreOutcome.Stored) StartSources.storeDescription(tx, entries, entryId,
                "first description", null, NOW));
        var second = inWorkspace(tx -> (StoreOutcome.Stored) StartSources.storeDescription(tx, entries, entryId,
                "second description", chatOrigin, NOW));

        assertEquals("description-1.md", first.source().reference(),
                "The first description should be description-1.md");
        assertEquals("description-2.md", second.source().reference(),
                "A second description should be a new entry");
        assertEquals(Trust.TRUSTED, second.source().trust(), "A description should be trusted");
        assertEquals(chatOrigin, second.source().chatOrigin(), "The chat origin should name chat and turn");
        assertNull(first.source().chatOrigin(), "A description without a chat should carry none");
        assertTrue(manifest().source("description_1").isPresent(), "The first description stays stored");

        var removed = inWorkspace(tx -> StartSources.removeSource(tx, entries, entryId, "description_1"));
        assertTrue(removed.isPresent(), "Removing a stored source should return the manifest");
        assertEquals(1, manifest().sources().size(), "The removed source should be gone from the manifest");
        assertFalse(Files.exists(entries.sourcesDirectory(entryId).resolve("description-1.md")),
                "The removed source's file should be deleted");
        assertTrue(withoutCommit(tx -> StartSources.removeSource(tx, entries, entryId, "missing_id")).isEmpty(),
                "Removing an unknown source should return empty");

        var invalid = withoutCommit(tx -> StartSources.storeDescription(tx, entries, entryId, " ", null, NOW));
        var refused = assertInstanceOf(StoreOutcome.Failed.class, invalid, "A blank description should fail");
        assertEquals("invalid_description", refused.cause(), "A blank description should be refused");
    }

    @Test
    @DisplayName("Should resolve a number to the project's own issue URL and store it untrusted")
    void storesIssueByNumber() throws Exception {
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        GrantCheckPort grants = createMock(GrantCheckPort.class);
        var issueUrl = "https://github.com/plan-marshall/pm-mcp-core/issues/42";
        expect(provider.readIssue(issueUrl)).andReturn(ProviderReadResult.ok(IssueView.builder().url(issueUrl)
                .title("An issue").body("The body").state("open").labels(List.of("bug", "enhancement"))
                .milestone("1.5").assignees(List.of()).publicIssue(true).build()));
        replay(provider, grants);

        var stored = assertInstanceOf(StoreOutcome.Stored.class,
                inWorkspace(tx -> StartSources.storeIssue(tx, entries, entryId,
                        request("42", null, grants, provider), NOW)), "The issue should be stored");

        verify(provider, grants);
        assertEquals(issueUrl, stored.source().reference(), "The reference should be the issue URL");
        assertEquals(issueUrl, stored.source().origin(), "The origin should be the issue URL");
        assertEquals(Trust.UNTRUSTED, stored.source().trust(), "An issue should be stored untrusted");
        assertEquals(Verdict.UNSCREENED, stored.source().verdict(), "An issue should start unscreened");
        assertTrue(Files.exists(entries.sourcesDirectory(entryId).resolve("issues")), "The issue file exists");
        assertTrue(storedJson(stored).contains("\"milestone\":\"1.5\""),
                "The issue sidecar should keep the milestone");
    }

    @Test
    @DisplayName("Should remove a source of a nested directory with all its files and no file of another source")
    void removesANestedSource() {
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        for (var number : List.of("41", "42")) {
            var url = "https://github.com/plan-marshall/pm-mcp-core/issues/" + number;
            expect(provider.readIssue(url)).andReturn(ProviderReadResult.ok(IssueView.builder().url(url)
                    .title("An issue").body("The body").state("open").labels(List.of()).assignees(List.of())
                    .publicIssue(true).build()));
        }
        replay(provider);
        var kept = storedIssue("41", provider);
        var nested = storedIssue("42", provider);

        var removed = inWorkspace(tx -> StartSources.removeSource(tx, entries, entryId, nested.sourceId()));

        var sources = entries.sourcesDirectory(entryId);
        assertAll("the removed nested source",
                () -> assertEquals(2, nested.files().size(), "control: the issue is stored as two files"),
                () -> assertTrue(nested.files().stream().allMatch(file -> file.path().startsWith("issues/")),
                        "control: both files are nested"),
                () -> assertEquals(manifest(), removed.orElseThrow(), "The written manifest should be returned"),
                () -> assertEquals(List.of(kept), manifest().sources(), "Only the other source should stay"),
                () -> assertTrue(nested.files().stream().noneMatch(file -> Files.exists(sources.resolve(file.path()))),
                        "Every file of the source should be deleted"),
                () -> assertTrue(kept.files().stream().allMatch(file -> Files.exists(sources.resolve(file.path()))),
                        "The files of the other source should stay"));
    }

    private SourceManifest.Source storedIssue(String number, ProviderReadPort provider) {
        return assertInstanceOf(StoreOutcome.Stored.class, inWorkspace(tx -> StartSources.storeIssue(tx, entries,
                entryId, request(number, null, GrantCheckPort.none(), provider), NOW)), "The issue should be stored")
                .source();
    }

    @Test
    @DisplayName("Should refuse another repository without a grant through the port")
    void refusesAnotherRepositoryWithoutGrant() {
        GrantCheckPort grants = createMock(GrantCheckPort.class);
        var expected = GrantCheckPort.Request.builder().target("https://github.com/other/repo").access("read")
                .planId("plan-one").entryId(null).build();
        expect(grants.isGranted(expected)).andReturn(false);
        replay(grants);
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        replay(provider);

        var outcome = withoutCommit(tx -> StartSources.storeIssue(tx, entries, entryId,
                request("https://github.com/other/repo/issues/7", "plan-one", grants, provider), NOW));

        verify(grants);
        var failed = assertInstanceOf(StoreOutcome.Failed.class, outcome, "The issue source should fail");
        assertEquals(StartSources.SOURCE_ISSUE_FAILED, failed.stage(), "The failure should be source-issue.failed");
        assertEquals(StartSources.GRANT_MISSING, failed.cause(), "The cause should be grant_missing");
        assertTrue(manifest().sources().isEmpty(), "A refused issue should store no source");
    }

    @Test
    @DisplayName("Should pass an entry id for a start's source in the grant request")
    void refusesAnotherRepositoryWithoutGrantForEntry() {
        GrantCheckPort grants = createMock(GrantCheckPort.class);
        var expected = GrantCheckPort.Request.builder().target("https://github.com/other/repo").access("read")
                .planId(null).entryId(entryId.value()).build();
        expect(grants.isGranted(expected)).andReturn(false);
        replay(grants);
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        replay(provider);

        var outcome = withoutCommit(tx -> StartSources.storeIssue(tx, entries, entryId,
                request("https://github.com/other/repo/issues/8", null, grants, provider), NOW));

        verify(grants);
        var failed = assertInstanceOf(StoreOutcome.Failed.class, outcome, "The entry source should fail");
        assertEquals(StartSources.GRANT_MISSING, failed.cause(), "The start source should pass the entry id");
    }

    @Test
    @DisplayName("Should fail an unreadable issue with its cause and store nothing")
    void failsUnreadableIssue() {
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        GrantCheckPort grants = createMock(GrantCheckPort.class);
        expect(provider.readIssue("https://github.com/plan-marshall/pm-mcp-core/issues/9"))
                .andReturn(ProviderReadResult.failed("not_found"));
        replay(provider, grants);

        var outcome = withoutCommit(tx -> StartSources.storeIssue(tx, entries, entryId,
                request("9", null, grants, provider), NOW));

        verify(provider, grants);
        var failed = assertInstanceOf(StoreOutcome.Failed.class, outcome, "An unreadable issue fails");
        assertEquals(StartSources.SOURCE_ISSUE_FAILED, failed.stage(), "The stage should name the failure state");
        assertEquals("not_found", failed.cause(), "The cause should be the provider cause");
        assertTrue(manifest().sources().isEmpty(), "An unreadable issue should store nothing");
    }

    @Test
    @DisplayName("Should preserve a rate-limit reset and refuse a duplicate source")
    void preservesResetAndRefusesDuplicateSource() {
        GrantCheckPort grants = createMock(GrantCheckPort.class);
        ProviderReadPort resetProvider = createMock(ProviderReadPort.class);
        var url = "https://github.com/plan-marshall/pm-mcp-core/issues/14";
        expect(resetProvider.readIssue(url)).andReturn(new ProviderReadResult.Failed<>("rate_limited",
                "slow down", "2026-12-18T00:00:00Z"));
        replay(grants, resetProvider);

        var limited = assertInstanceOf(StoreOutcome.Failed.class, withoutCommit(tx -> StartSources.storeIssue(tx,
                entries, entryId, request("14", null, grants, resetProvider), NOW)),
                "A rate-limited issue should fail with its cause");
        assertEquals("2026-12-18T00:00:00Z", limited.resetsAt(),
                "The rate-limit reset should travel in the failure");

        ProviderReadPort provider = createMock(ProviderReadPort.class);
        expect(provider.readIssue(url)).andReturn(ProviderReadResult.ok(IssueView.builder().url(url)
                .title("issue").body("body").state("open").labels(List.of()).assignees(List.of())
                .publicIssue(true).build())).anyTimes();
        replay(provider);
        inWorkspace(tx -> StartSources.storeIssue(tx, entries, entryId, request("14", null, grants, provider), NOW));
        var duplicate = assertInstanceOf(StoreOutcome.Failed.class, withoutCommit(tx -> StartSources.storeIssue(tx,
                entries, entryId, request("14", null, grants, provider), NOW)),
                "Storing the same issue twice should fail");
        assertEquals("duplicate_source", duplicate.cause(), "The duplicate should be refused as duplicate_source");
        assertEquals(1, manifest().sources().size(), "Only one issue source should be stored");
    }

    @Test
    @DisplayName("Should refuse to create a source directory through a symbolic link")
    void refusesSymbolicLinkSourceParent(@TempDir Path outside) throws Exception {
        var sources = entries.sourcesDirectory(entryId);
        Files.createDirectories(sources);
        Files.createSymbolicLink(sources.resolve("issues"), outside);
        var url = "https://github.com/plan-marshall/pm-mcp-core/issues/15";
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        expect(provider.readIssue(url)).andReturn(ProviderReadResult.ok(IssueView.builder().url(url)
                .title("issue").body("body").state("open").labels(List.of()).assignees(List.of())
                .publicIssue(true).build())).anyTimes();
        replay(provider);

        var request = request("15", null, GrantCheckPort.none(), provider);
        Function<ScopeTransaction, StoreOutcome> work = tx -> StartSources.storeIssue(tx, entries, entryId, request, NOW);

        assertThrows(JournalScope.SymbolicLinkRefusal.class, () -> withoutCommit(work),
                "A symbolic link in the source path should be refused");
        try (var outsideEntries = Files.list(outside)) {
            assertTrue(outsideEntries.findAny().isEmpty(),
                    "No directory should be created outside the workspace");
        }
    }

    @Test
    @DisplayName("Should refuse a not-writable head and mark changed files by authorship")
    void storesPullRequestByAuthorship() throws Exception {
        var url = "https://github.com/plan-marshall/pm-mcp-core/pull/5";
        ProviderReadPort deniedProvider = createMock(ProviderReadPort.class);
        expect(deniedProvider.readPullRequest(url)).andReturn(ProviderReadResult.ok(pullRequest(url, false, "other")));
        replay(deniedProvider);
        var denied = assertInstanceOf(StoreOutcome.Failed.class, withoutCommit(tx -> StartSources.storePullRequest(tx,
                entries, entryId, request("5", null, GrantCheckPort.none(), deniedProvider), NOW)),
                "A non-writable head should fail");

        assertEquals(StartSources.HEAD_NOT_WRITABLE, denied.cause(), "A non-writable head should be refused");

        ProviderReadPort provider = createMock(ProviderReadPort.class);
        expect(provider.readPullRequest(url)).andReturn(ProviderReadResult.ok(pullRequest(url, true, "other")))
                .anyTimes();
        expect(provider.credentialIdentity("github"))
                .andReturn(Optional.of(new CredentialIdentity("github", "operator", null))).anyTimes();
        replay(provider);
        var other = assertInstanceOf(StoreOutcome.Stored.class, inWorkspace(tx -> StartSources.storePullRequest(tx,
                entries, entryId, request("5", null, GrantCheckPort.none(), provider), NOW)),
                "The other-authored pull request stores");
        var otherManifest = manifest();
        assertEquals(Trust.UNTRUSTED, other.source().trust(),
                "A pull request by another author should be untrusted");

        var ownUrl = "https://github.com/plan-marshall/pm-mcp-core/pull/6";
        ProviderReadPort ownProvider = createMock(ProviderReadPort.class);
        expect(ownProvider.readPullRequest(ownUrl))
                .andReturn(ProviderReadResult.ok(pullRequest(ownUrl, true, "operator")));
        expect(ownProvider.credentialIdentity("github"))
                .andReturn(Optional.of(new CredentialIdentity("github", "app-bot", "operator")));
        replay(ownProvider);
        var own = assertInstanceOf(StoreOutcome.Stored.class, inWorkspace(tx -> StartSources.storePullRequest(tx,
                entries, entryId, request("6", null, GrantCheckPort.none(), ownProvider), NOW)),
                "The operator-authored pull request stores");
        verify(ownProvider);

        assertTrue(otherManifest.source("pr_5").isPresent(), "The other-authored pull request is stored");
        assertEquals(Trust.UNTRUSTED, own.source().trust(),
                "A pull request's title and body should stay untrusted");
        assertEquals(Verdict.UNSCREENED, own.source().verdict(),
                "A pull request source should await screening");
        assertNotNull(own.manifest().source(own.source().sourceId()).orElseThrow().files(),
                "The stored pull request should list its files");
        assertTrue(storedJson(other).contains("\"changed_files_trusted\":false"),
                "Another author's changed files should not be trusted");
        assertTrue(storedJson(own).contains("\"changed_files_trusted\":true"),
                "The operator's changed files should be marked trusted");
    }

    @Test
    @DisplayName("Should refuse a closed, duplicate or ungranted pull request")
    void refusesClosedDuplicateAndUngrantedPullRequests() {
        var url = "https://github.com/plan-marshall/pm-mcp-core/pull/9";
        ProviderReadPort failedProvider = createMock(ProviderReadPort.class);
        expect(failedProvider.readPullRequest(url)).andReturn(new ProviderReadResult.Failed<>("rate_limited",
                "slow", "2026-12-18T00:00:00Z"));
        replay(failedProvider);
        var failed = assertInstanceOf(StoreOutcome.Failed.class, withoutCommit(tx -> StartSources.storePullRequest(
                tx, entries, entryId, new SourceRequest("9", OWN, null, GrantCheckPort.none(), failedProvider, IngestionDoubles.validator(), null), NOW)),
                "A failed pull request read should fail the source");
        assertEquals("2026-12-18T00:00:00Z", failed.resetsAt(), "The pull request reset should travel");

        var closed = pullRequest(url, true, "other");
        var closedView = new PullRequestView(closed.url(), PullRequestView.State.CLOSED, closed.title(),
                closed.body(), closed.author(), closed.baseBranch(), closed.headBranch(), closed.headSha(),
                closed.headWritable(), closed.changedPaths(), true);
        ProviderReadPort closedProvider = createMock(ProviderReadPort.class);
        expect(closedProvider.readPullRequest(url)).andReturn(ProviderReadResult.ok(closedView));
        replay(closedProvider);
        var closedOutcome = assertInstanceOf(StoreOutcome.Failed.class, withoutCommit(tx -> StartSources
                .storePullRequest(tx, entries, entryId,
                        new SourceRequest("9", OWN, null, GrantCheckPort.none(), closedProvider, IngestionDoubles.validator(), null), NOW)),
                "A closed pull request should fail the source");
        assertEquals(StartSources.PR_NOT_OPEN, closedOutcome.cause(), "The closed cause should be pr_not_open");

        ProviderReadPort unread = createMock(ProviderReadPort.class);
        replay(unread);
        var foreign = assertInstanceOf(StoreOutcome.Failed.class, withoutCommit(tx -> StartSources.storePullRequest(
                tx, entries, entryId,
                new SourceRequest("https://github.com/other/repo/pull/9", OWN, null, GrantCheckPort.none(), unread, IngestionDoubles.validator(), null),
                NOW)), "A foreign pull request should fail the source");
        assertEquals("grant_missing", foreign.cause(), "A foreign pull request should need a grant");

        ProviderReadPort provider = createMock(ProviderReadPort.class);
        expect(provider.readPullRequest(url)).andReturn(ProviderReadResult.ok(pullRequest(url, true, "other")))
                .anyTimes();
        expect(provider.credentialIdentity("github")).andReturn(Optional.empty()).anyTimes();
        replay(provider);
        inWorkspace(tx -> StartSources.storePullRequest(tx, entries, entryId,
                new SourceRequest("9", OWN, null, GrantCheckPort.none(), provider, IngestionDoubles.validator(), null), NOW));
        var duplicate = assertInstanceOf(StoreOutcome.Failed.class, withoutCommit(tx -> StartSources.storePullRequest(
                tx, entries, entryId, new SourceRequest("9", OWN, null, GrantCheckPort.none(), provider, IngestionDoubles.validator(), null), NOW)),
                "A duplicate pull request should fail the source");
        assertEquals("duplicate_source", duplicate.cause(), "The duplicate cause should be duplicate_source");
    }

    private static SourceRequest request(String reference, @Nullable String planId, GrantCheckPort grants,
            ProviderReadPort provider) {
        return new SourceRequest(reference, OWN, planId, grants, provider, IngestionDoubles.validator(), null);
    }

    private PremiseTargets targets(LessonStore store, ScopeTransaction lessonTx, LessonId lessonId,
            ScopeTransaction entryTx) {
        return PremiseTargets.builder().lessonStore(store).lessonTx(lessonTx).lessonId(lessonId)
                .entryTx(entryTx).entries(entries).entryId(entryId).validation(IngestionDoubles.validator()).build();
    }

    private String storedJson(StoreOutcome.Stored stored) throws Exception {
        var json = stored.source().files().stream().filter(file -> file.path().endsWith(".json"))
                .findFirst().orElseThrow();
        return Files.readString(entries.sourcesDirectory(entryId).resolve(json.path()));
    }

    private static PullRequestView pullRequest(String url, boolean writable, String author) {
        return PullRequestView.builder().url(url).state(PullRequestView.State.OPEN).title("PR title")
                .body("PR body").author(author).baseBranch("main").headBranch("feature").headSha("abc123")
                .headWritable(writable).changedPaths(List.of("src/A.java")).changedPathsComplete(true).build();
    }

    @Test
    @DisplayName("Should write a pr start's base branch into overrides.json")
    void writesPullRequestBaseBranch() throws Exception {
        var planId = "plan-base";
        var plan = JournalScope.plan(base, PROJECT, planId);
        Files.createDirectories(plan.journalFile().getParent());
        var store = new PlanOverridesStore(plan);
        try (var lock = locks.openTransaction()) {
            lock.acquire(plan.lockKey());
            var tx = ScopeTransaction.open(lock, plan, audit, CLOCK);
            assertThrows(IllegalArgumentException.class, () -> StartSources.writePullRequestBaseBranch(store, tx,
                    " ", NOW), "A blank base branch should be refused");
            var written = StartSources.writePullRequestBaseBranch(store, tx, "release", NOW);
            tx.commit();
            assertEquals("release", written.baseBranch(), "The write should set the base branch");
        }

        assertEquals("release", store.read().baseBranch(),
                "The base branch should be readable in overrides.json");
        assertEquals(PlanOverrides.Channel.SERVER, store.read().updatedBy().channel(),
                "The base-branch write should use the server channel");
    }

    @Test
    @DisplayName("Should drop a recipe binding and route back from start.ready")
    void dropsRecipeBindingAndRoutesBack() {
        var recipe = new PendingEntryRecord.Recipe("fix-lint", "{}");
        var entryRecord = PendingEntryRecord.builder().entryId(entryId).kind(PendingEntryRecord.Kind.PLAN)
                .createdAt(NOW).updatedAt(NOW)
                .bootstrap(Bootstrap.builder().state("start.ready").callStack(List.of()).facts("{}")
                        .options("{}").recipe(recipe).build())
                .build();

        var dropped = StartSources.dropRecipeBinding(entryRecord);
        var unbound = PendingEntryRecord.builder().entryId(entryId).kind(PendingEntryRecord.Kind.PLAN)
                .createdAt(NOW).updatedAt(NOW)
                .bootstrap(Bootstrap.builder().state("start.ready").callStack(List.of()).facts("{}")
                        .options("{}").build())
                .build();

        assertNull(dropped.bootstrap().recipe(), "The recipe binding should be dropped");
        assertEquals(unbound, StartSources.dropRecipeBinding(unbound),
                "A record without a recipe should be returned unchanged");
        assertEquals("start.choose", StartSourceOffer.readyBack(true, false).target(),
                "A recipe binding back should go to start.choose");
        assertTrue(StartSourceOffer.readyBack(true, false).dropsRecipeBinding(),
                "A plain recipe back should drop the binding");
        assertEquals("start.sources", StartSourceOffer.readyBack(false, false).target(),
                "A source start back should go to start.sources");
        assertEquals("start.sources", StartSourceOffer.readyBack(true, true).target(),
                "A request-scoped recipe back should go to start.sources");
    }

    @Test
    @DisplayName("Should check lesson availability and premise branches")
    void lessonBranches() throws Exception {
        var lessons = JournalScope.lessons(base, PROJECT);
        Files.createDirectories(lessons.pathBase());
        var store = new LessonStore(lessons);
        var remedy = new LessonFrontMatter.Remedy(LessonFrontMatter.Remedy.Kind.CHECK,
                "add a deterministic check for the trap", null);
        var submitted = LessonSubmission.Submission.builder().title("A lesson").component("core")
                .category(LessonFrontMatter.Category.BUG).rule(null).remedy(remedy)
                .provenance(LessonFrontMatter.Provenance.OPERATOR_ACTION).body("the lesson body").build();
        var facts = LessonSubmission.CreatingTransition.builder()
                .planId("plan-" + CoreGenerators.lowerCaseWords(3, 10).next())
                .references(List.of(new LessonFrontMatter.Source(LessonFrontMatter.Source.Kind.OPERATOR_ACTION,
                        "test", null)))
                .writingTaskGivenUntrustedText(false).planReadThirdPartyContent(false).build();
        var createdLesson = assertInstanceOf(LessonSubmission.Created.class,
                inLessons(lessons, tx -> new LessonSubmission(store, Set.of(), "0.1")
                        .submit(tx, submitted, facts, CLOCK)),
                "The lesson should be created through the submission").lesson();
        var lessonId = createdLesson.frontMatter().lessonId();
        LessonCheck available;
        try (var lock = locks.openTransaction()) {
            lock.acquire(lessons.lockKey());
            var tx = ScopeTransaction.open(lock, lessons, audit, CLOCK);
            available = StartSources.checkLesson(store, tx, lessonId);
        }
        assertInstanceOf(StartSources.LessonAvailable.class, available, "The lesson should be available");

        var gone = StartSources.checkPremise(List.of("src/A.java", "src/B.java"), path -> !"src/B.java".equals(path));
        assertInstanceOf(StartSources.PremiseGone.class, gone, "A missing premise should be gone");
        assertInstanceOf(StartSources.PremiseHolds.class, StartSources.checkPremise(List.of("src/A.java"), path -> true), "An intact premise should hold");

        var lesson = ((StartSources.LessonAvailable) available).lesson();
        var use = inWorkspace(tx -> (StoreOutcome.Stored) StartSources.premiseAnswer(PremiseAnswer.USE, lesson,
                "missing: src/B.java", targets(store, null, lessonId, tx), NOW));
        assertTrue(use.source().reference().contains(remedy.statement()),
                "A check remedy should travel in the manifest source");
        assertEquals("missing: src/B.java", use.source().origin(),
                "The premise evidence should travel with the used lesson");

        var remove = StartSources.premiseAnswer(PremiseAnswer.REMOVE, lesson, "evidence",
                targets(store, null, lessonId, null), NOW);
        assertInstanceOf(StoreOutcome.None.class, remove, "Remove should add nothing");

        var derived = new Lesson(lesson.frontMatter().toBuilder()
                .lessonId(new LessonId("2026-12-17-10-002")).derivedFromUntrusted(true).build(), lesson.body());
        var untrusted = inWorkspace(tx -> (StoreOutcome.Stored) StartSources.storeLesson(tx, entries, entryId,
                derived, null, IngestionDoubles.validator(), NOW));
        assertEquals(Trust.UNTRUSTED, untrusted.source().trust(),
                "A lesson derived from untrusted text should be untrusted");
        assertEquals(Verdict.UNSCREENED, untrusted.source().verdict(),
                "An untrusted lesson should be routed to screening");
        var duplicateLesson = assertInstanceOf(StoreOutcome.Failed.class, withoutCommit(tx ->
                StartSources.storeLesson(tx, entries, entryId, derived, null, IngestionDoubles.validator(), NOW)),
                "A second lesson store should fail");
        assertEquals("duplicate_source", duplicateLesson.cause(), "The duplicate lesson should be refused");

        try (var lock = locks.openTransaction()) {
            lock.acquire(lessons.lockKey());
            var tx = ScopeTransaction.open(lock, lessons, audit, CLOCK);
            var retired = StartSources.premiseAnswer(PremiseAnswer.RETIRE, lesson, "evidence",
                    targets(store, tx, lessonId, null), NOW);
            tx.commit();
            assertInstanceOf(StoreOutcome.None.class, retired, "Retire should add no source");
        }
        var afterRetire = store.get(lessonId);
        assertEquals("retired", LessonResolutionState(afterRetire), "The lesson should be retired");
    }

    private static String LessonResolutionState(LessonResolution resolution) {
        return switch (resolution) {
            case LessonResolution.Found found ->
                found.lesson().frontMatter().status() == LessonFrontMatter.Status.RETIRED ? "retired" : "found";
            default -> resolution.state().wireName();
        };
    }

    @Test
    @DisplayName("Should fail a clean checkout and store a changed one's capture request")
    void localChangesBranches() {
        var clean = withoutCommit(tx -> StartSources.storeLocalChanges(tx, entries, entryId, false, "main", NOW));
        var cleanFailed = assertInstanceOf(StoreOutcome.Failed.class, clean, "A clean checkout fails");

        assertEquals(StartSources.SOURCE_LOCAL_CHANGES_FAILED, cleanFailed.stage(),
                "A clean checkout should fail the local-changes source");
        assertEquals(StartSources.NO_LOCAL_CHANGES, cleanFailed.cause(), "The cause should be no_local_changes");
        assertTrue(manifest().sources().isEmpty(), "A clean checkout should store no source");

        var changed = assertInstanceOf(StoreOutcome.Stored.class, inWorkspace(tx ->
                StartSources.storeLocalChanges(tx, entries, entryId, true, "main", NOW)),
                "A changed checkout stores its capture");
        assertEquals(Kind.LOCAL_CHANGES, changed.source().kind(), "The stored source should be local changes");
        assertEquals(Trust.TRUSTED, changed.source().trust(), "Local changes should be trusted");
        var duplicate = assertInstanceOf(StoreOutcome.Failed.class, withoutCommit(tx ->
                StartSources.storeLocalChanges(tx, entries, entryId, true, "main", NOW)),
                "A second local-changes store should fail");
        assertEquals("duplicate_source", duplicate.cause(), "The duplicate should be refused");
        assertEquals(StartSources.NOT_NOW_TARGET, StartSources.notNow().target(),
                "not_now should return to start.sources");
    }

    @Test
    @DisplayName("Should refuse an invalid reference before reading")
    void refusesInvalidReferenceBeforeReading() {
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        GrantCheckPort grants = createMock(GrantCheckPort.class);
        replay(provider, grants);

        var issue = assertInstanceOf(StoreOutcome.Failed.class, withoutCommit(tx -> StartSources.storeIssue(tx,
                entries, entryId, request("abc", null, grants, provider), NOW)),
                "An invalid issue reference should fail");
        var pullRequest = assertInstanceOf(StoreOutcome.Failed.class, withoutCommit(tx -> StartSources.storePullRequest(
                tx, entries, entryId, request("abc", null, grants, provider), NOW)),
                "An invalid pull request reference should fail");

        assertEquals("malformed_url", issue.cause(), "The issue failure should name its cause");
        assertEquals("malformed_url", pullRequest.cause(), "The pull request failure should name its cause");
        verify(provider, grants);
    }

    @Test
    @DisplayName("Should report an unavailable lesson with its mapped cause")
    void unavailableLesson() throws Exception {
        var lessons = JournalScope.lessons(base, PROJECT);
        Files.createDirectories(lessons.pathBase());
        var store = new LessonStore(lessons);
        var lessonId = new LessonId("2026-12-17-10-999");
        LessonCheck check;
        try (var lock = locks.openTransaction()) {
            lock.acquire(lessons.lockKey());
            var tx = ScopeTransaction.open(lock, lessons, audit, CLOCK);
            check = StartSources.checkLesson(store, tx, lessonId);
        }
        var unavailable = assertInstanceOf(LessonUnavailable.class, check,
                "An absent lesson should be unavailable");
        assertEquals("absent", unavailable.cause(), "The mapped cause should be the resolution state");
    }
}
