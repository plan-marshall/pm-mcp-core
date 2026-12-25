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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.spi.CredentialIdentity;
import de.planmarshall.core.spi.GrantCheckPort;
import de.planmarshall.core.spi.IngestionValidationPort.Report;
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
import de.planmarshall.workflow.log.WorkflowLogMessages;
import de.planmarshall.workflow.primitive.StartSources.Repository;
import de.planmarshall.workflow.primitive.StartSources.SourceRequest;
import de.planmarshall.workflow.primitive.StartSources.StoreOutcome;
import de.planmarshall.workflow.screening.FlaggedChanges;
import de.planmarshall.workflow.screening.IngestionDoubles;
import de.planmarshall.workflow.task.TestLocks;

/**
 * The fetch of an issue and of a pull request: a forge that refuses for its rate limit fails the source with the reset
 * instant and is read exactly once, and the level-1 validator runs over every external text before it is stored.
 * <p>
 * The cause codes, the file names and the forge URLs are the contract; texts and instants are generated.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("The fetch of an external source")
class StartSourceFetchTest {

    private static final Repository OWN = new Repository("github.com", "plan-marshall", "pm-mcp-core");
    private static final String ISSUE = "https://github.com/plan-marshall/pm-mcp-core/issues/42";
    private static final String PULL_REQUEST = "https://github.com/plan-marshall/pm-mcp-core/pull/7";

    @TempDir
    Path base;

    private Instant now;
    private EntryId entryId;
    private JournalScope workspace;
    private PendingEntryStore entries;
    private TestLocks locks;
    private AuditSink audit;
    private ProviderReadPort provider;

    @BeforeEach
    void createEntry() throws Exception {
        now = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        workspace = JournalScope.workspace(base, "pm-mcp-core");
        Files.createDirectories(workspace.journalFile().getParent());
        Files.createDirectories(workspace.resolve(PendingEntryStore.DIRECTORY));
        entries = new PendingEntryStore(workspace);
        locks = new TestLocks();
        audit = createNiceMock(AuditSink.class);
        provider = createMock(ProviderReadPort.class);
        entryId = new EntryId("ent-" + Generators.strings("0123456789abcdef", 16, 16).next());
        inWorkspace(tx -> {
            entries.create(tx, PendingEntryRecord.builder().entryId(entryId).kind(PendingEntryRecord.Kind.PLAN)
                    .createdAt(now).updatedAt(now)
                    .bootstrap(Bootstrap.builder().state("start.sources").callStack(List.of()).facts("{}")
                            .options("{}").build())
                    .build());
            return entryId;
        });
    }

    private <T> T inWorkspace(Function<ScopeTransaction, T> work) {
        try (var lock = locks.openTransaction()) {
            lock.acquire(workspace.lockKey());
            var tx = ScopeTransaction.open(lock, workspace, audit, Clock.fixed(now, ZoneOffset.UTC));
            var result = work.apply(tx);
            if (!(result instanceof StoreOutcome.Failed)) {
                tx.commit();
            }
            return result;
        }
    }

    private SourceRequest request(String reference) {
        GrantCheckPort grants = createMock(GrantCheckPort.class);
        replay(grants);
        return new SourceRequest(reference, OWN, null, grants, provider, IngestionDoubles.validator(), null);
    }

    private StoreOutcome storeIssue() {
        return inWorkspace(tx -> StartSources.storeIssue(tx, entries, entryId, request("42"), now));
    }

    private StoreOutcome storePullRequest() {
        return inWorkspace(tx -> StartSources.storePullRequest(tx, entries, entryId, request("7"), now));
    }

    private String stored(StoreOutcome.Stored outcome, String name) throws Exception {
        var file = outcome.source().files().stream().filter(each -> each.path().endsWith("/" + name)).findFirst()
                .orElseThrow();
        return Files.readString(entries.sourcesDirectory(entryId).resolve(file.path()));
    }

    @Nested
    @DisplayName("a forge that refuses for its rate limit")
    class RateLimited {

        @Test
        @DisplayName("fails the issue with rate_limited and the reset instant, logged, read once, nothing stored")
        void issue() {
            var reset = now.plusSeconds(Generators.longs(60, 3600).next()).toString();
            expect(provider.readIssue(ISSUE)).andReturn(new ProviderReadResult.Failed<>("rate_limited", null, reset))
                    .once();
            replay(provider);

            var outcome = storeIssue();

            assertRateLimited(outcome, StartSources.SOURCE_ISSUE_FAILED, reset);
        }

        @Test
        @DisplayName("fails the pull request with rate_limited and the reset instant, logged, read once")
        void pullRequest() {
            var reset = now.plusSeconds(Generators.longs(60, 3600).next()).toString();
            expect(provider.readPullRequest(PULL_REQUEST))
                    .andReturn(new ProviderReadResult.Failed<>("rate_limited", null, reset)).once();
            replay(provider);

            var outcome = storePullRequest();

            assertRateLimited(outcome, StartSources.SOURCE_PR_FAILED, reset);
        }

        private void assertRateLimited(StoreOutcome outcome, String stage, String reset) {
            verify(provider);
            var failed = assertInstanceOf(StoreOutcome.Failed.class, outcome, "The rate-limited source should fail");
            assertAll(
                    () -> assertEquals(stage, failed.stage(), "The failure should name its stage"),
                    () -> assertEquals("rate_limited", failed.cause(), "The cause should be rate_limited"),
                    () -> assertEquals(reset, failed.resetsAt(), "The failure should carry the reset instant"),
                    () -> assertTrue(entries.readSources(entryId).orElseThrow().sources().isEmpty(),
                            "A rate-limited source should store nothing"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    WorkflowLogMessages.WARN.SOURCE_RATE_LIMITED.resolveIdentifierString());
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, reset);
        }

        @Test
        @DisplayName("a rate limit without a reset instant is logged in words")
        void withoutReset() {
            expect(provider.readIssue(ISSUE)).andReturn(ProviderReadResult.failed("rate_limited")).once();
            replay(provider);

            var failed = assertInstanceOf(StoreOutcome.Failed.class, storeIssue(), "The rate-limited source should fail");

            assertNull(failed.resetsAt(), "No reset instant should be invented");
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, "does not name");
        }

        @Test
        @DisplayName("matched control: an unreadable issue keeps its own cause without a reset and logs no rate limit")
        void ordinaryFailure() {
            expect(provider.readIssue(ISSUE)).andReturn(ProviderReadResult.failed("not_found")).once();
            replay(provider);

            var failed = assertInstanceOf(StoreOutcome.Failed.class, storeIssue(), "The unreadable issue should fail");

            verify(provider);
            assertAll(
                    () -> assertEquals("not_found", failed.cause(), "The cause should stay not_found"),
                    () -> assertNull(failed.resetsAt(), "Another failure should carry no reset"));
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN,
                    WorkflowLogMessages.WARN.SOURCE_RATE_LIMITED.resolveIdentifierString());
        }
    }

    @Nested
    @DisplayName("the level-1 validator before the store")
    class Cleaned {

        private String hidden() {
            return Generators.letterStrings(3, 12).next() + IngestionDoubles.REMOVED;
        }

        @Test
        @DisplayName("cleans title, body, label and milestone of an issue and reports every change")
        void issue() throws Exception {
            expect(provider.readIssue(ISSUE)).andReturn(ProviderReadResult.ok(IssueView.builder().url(ISSUE)
                    .title(hidden()).body(hidden()).state("open").labels(List.of(hidden())).milestone(hidden())
                    .assignees(List.of()).publicIssue(true).build()));
            replay(provider);

            var outcome = assertInstanceOf(StoreOutcome.Stored.class, storeIssue(), "The issue should be stored");

            var text = stored(outcome, "issue.md") + stored(outcome, "issue.json");
            assertAll(
                    () -> assertFalse(text.contains(IngestionDoubles.REMOVED), "No stored text keeps what was removed"),
                    () -> assertEquals(4, outcome.cleaning().size(), "Every changed text should be reported"),
                    () -> assertEquals(new Report("html_comment", IngestionDoubles.REMOVED),
                            outcome.cleaning().getFirst(), "The report should say what was removed"));
        }

        @Test
        @DisplayName("cleans title and body of a pull request and reports every change")
        void pullRequest() throws Exception {
            var view = pullRequest(List.of("src/A.java"));
            expect(provider.readPullRequest(PULL_REQUEST)).andReturn(ProviderReadResult.ok(view));
            expect(provider.credentialIdentity("github")).andReturn(Optional.<CredentialIdentity>empty());
            replay(provider);

            var outcome = assertInstanceOf(StoreOutcome.Stored.class, storePullRequest(), "The pr should be stored");

            verify(provider);
            var text = stored(outcome, "pull-request.md");
            assertAll(
                    () -> assertFalse(text.contains(IngestionDoubles.REMOVED), "No stored text keeps what was removed"),
                    () -> assertEquals(2, outcome.cleaning().size(), "Title and body should both be reported"),
                    () -> assertTrue(outcome.source().files().stream()
                                    .noneMatch(file -> file.path().endsWith(FlaggedChanges.FILE_NAME)),
                            "An ordinary change should hold no flagged file"));
        }

        @Test
        @DisplayName("an instruction file whose diff the forge does not answer is flagged without a diff")
        void failedDiffRead() throws Exception {
            var view = pullRequest(List.of("CLAUDE.md"));
            expect(provider.readPullRequest(PULL_REQUEST)).andReturn(ProviderReadResult.ok(view));
            expect(provider.credentialIdentity("github")).andReturn(Optional.<CredentialIdentity>empty());
            expect(provider.readPullRequestDiffs(PULL_REQUEST, view.headSha(), List.of("CLAUDE.md")))
                    .andReturn(ProviderReadResult.failed("provider_unavailable")).once();
            replay(provider);

            var outcome = assertInstanceOf(StoreOutcome.Stored.class, storePullRequest(), "The pr should be stored");

            verify(provider);
            var flag = FlaggedChanges.read(Path.of(FlaggedChanges.FILE_NAME),
                    stored(outcome, FlaggedChanges.FILE_NAME).getBytes(UTF_8)).flags()
                    .getFirst();
            assertAll(
                    () -> assertEquals("CLAUDE.md", flag.path(), "The instruction file should be flagged"),
                    () -> assertNull(flag.diff(), "The flag should say that no diff was read"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    WorkflowLogMessages.WARN.FLAGGED_DIFFS_UNREAD.resolveIdentifierString());
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, "provider_unavailable");
        }

        @Test
        @DisplayName("a hidden character in a branch name is stored as its escape, so the file shows it")
        void hiddenInAnIdentifier() throws Exception {
            var zeroWidth = Character.toString(0x200B);
            var tag = Character.toString(0xE0041);
            var branch = "feature" + zeroWidth + tag;
            var view = pullRequest(List.of("src/A.java"), branch);
            expect(provider.readPullRequest(PULL_REQUEST)).andReturn(ProviderReadResult.ok(view));
            expect(provider.credentialIdentity("github")).andReturn(Optional.<CredentialIdentity>empty());
            replay(provider);

            var outcome = assertInstanceOf(StoreOutcome.Stored.class, storePullRequest(), "The pr should be stored");

            var text = stored(outcome, "pull-request.json");
            assertAll(
                    () -> assertFalse(text.contains(zeroWidth), "No hidden character should be stored"),
                    () -> assertTrue(text.contains("feature\\u200b\\udb40\\udc41"), "The name should be kept as escapes"));
        }

        private PullRequestView pullRequest(List<String> paths) {
            return pullRequest(paths, "feature");
        }

        private PullRequestView pullRequest(List<String> paths, String headBranch) {
            return PullRequestView.builder().url(PULL_REQUEST).state(PullRequestView.State.OPEN).title(hidden())
                    .body(hidden()).author("someone").baseBranch("main").headBranch(headBranch)
                    .headSha(Generators.strings("0123456789abcdef", 40, 40).next()).headWritable(true)
                    .changedPaths(paths).changedPathsComplete(true).build();
        }
    }
}
