/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.screening;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.isNull;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.reset;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import org.easymock.Capture;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditEvent.ActingOperator;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.CredentialIdentity;
import de.planmarshall.core.spi.GrantCheckPort;
import de.planmarshall.core.spi.IssueView;
import de.planmarshall.core.spi.ProviderReadPort;
import de.planmarshall.core.spi.ProviderReadResult;
import de.planmarshall.core.spi.PullRequestView;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.PendingEntryRecord;
import de.planmarshall.core.store.PendingEntryRecord.Bootstrap;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.SourceManifest.Kind;
import de.planmarshall.core.store.SourceManifest.Source;
import de.planmarshall.core.store.SourceManifest.SourceFile;
import de.planmarshall.core.store.SourceManifest.Trust;
import de.planmarshall.core.store.SourceManifest.Verdict;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.model.ModelCallResult;
import de.planmarshall.workflow.primitive.StartSources;
import de.planmarshall.workflow.primitive.StartSources.Repository;
import de.planmarshall.workflow.primitive.StartSources.SourceRequest;
import de.planmarshall.workflow.primitive.StartSources.StoreOutcome;
import de.planmarshall.workflow.screening.PullRequestFlags.Reason;
import de.planmarshall.workflow.screening.ScreenerAnswer.ItemVerdict;
import de.planmarshall.workflow.screening.ScreenerAnswer.Lost;
import de.planmarshall.workflow.screening.ScreenerAnswer.Returned;
import de.planmarshall.workflow.screening.ScreeningVerdicts.Span;
import de.planmarshall.workflow.screening.SourceScreening.Clean;
import de.planmarshall.workflow.screening.SourceScreening.Delivered;
import de.planmarshall.workflow.screening.SourceScreening.Flagged;
import de.planmarshall.workflow.screening.SourceScreening.NotGuarded;
import de.planmarshall.workflow.screening.SourceScreening.Settled;
import de.planmarshall.workflow.screening.SourceScreening.ToScreen;
import de.planmarshall.workflow.screening.SourceScreening.Undisturbed;
import de.planmarshall.workflow.screening.SourceScreening.Unscreened;
import de.planmarshall.workflow.screening.SourceScreening.Withheld;
import de.planmarshall.workflow.task.TestLocks;

/**
 * The screening of a stored source of a start (Model Work § Screened Once Stored; PM-SEC-1). The verdicts, causes and
 * reasons are the contract's own words; the repository and the paths are the ones the sources are stored under.
 */
@EnableGeneratorController
@DisplayName("Screening of a stored source")
class SourceScreeningTest {

    private static final String PROJECT = "pm-mcp-core";
    private static final Instant NOW = Instant.parse("2026-12-17T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final Repository OWN = new Repository("github.com", "plan-marshall", "pm-mcp-core", null);
    private static final ActingOperator OPERATOR = new ActingOperator("cli", null, "operator");
    private static final String ISSUE = "issue_7";
    private static final String PULL_REQUEST = "pr_7";
    private static final String PR_URL = "https://github.com/plan-marshall/pm-mcp-core/pull/7";
    private static final String WORKFLOW = ".github/workflows/build.yml";
    private static final EntryId ENTRY = new EntryId("ent-%016x".formatted(0x1abcL));

    @TempDir
    Path base;

    private String body;
    private JournalScope workspace;
    private PendingEntryStore entries;
    private ScreeningVerdicts verdicts;
    private Capture<AuditEvent> audited;
    private AuditSink audit;
    private ReportSink reports;
    private SourceScreening screening;

    @BeforeEach
    void setUp() throws IOException {
        body = Generators.letterStrings(20, 60).next();
        workspace = JournalScope.workspace(base, PROJECT);
        Files.createDirectories(workspace.journalFile().getParent());
        Files.createDirectories(workspace.resolve(PendingEntryStore.DIRECTORY));
        entries = new PendingEntryStore(workspace);
        audited = newCapture(CaptureType.ALL);
        audit = createNiceMock(AuditSink.class);
        audit.append(capture(audited));
        expectLastCall().anyTimes();
        replay(audit);
        reports = createMock(ReportSink.class);
        replay(reports);
        verdicts = new ScreeningVerdicts();
        screening = screening();
        inWorkspace(write -> {
            new WorkflowStatusStore(workspace).write(write, WorkflowStatus.builder()
                    .scopeType(JournalScopeType.WORKSPACE).phase("workspace").state("workspace.idle").callStack(List.of())
                    .policyCounters(Map.of()).waiverRequests(List.of()).retryCounters(RetryCounters.empty())
                    .activeJobs(Map.of()).activeTasks(Map.of()).createdAt(NOW).phaseEnteredAt(NOW).updatedAt(NOW)
                    .retained(Map.of()).build());
            entries.create(write, PendingEntryRecord.builder().entryId(ENTRY).kind(PendingEntryRecord.Kind.PLAN)
                    .createdAt(NOW).updatedAt(NOW).bootstrap(Bootstrap.builder().state("start.sources")
                    .callStack(List.of()).facts("{}").options("{}").build())
                    .build());
        });
    }

    /** A new flow over the same stores, as after a restart. */
    private SourceScreening screening() {
        return screening(new TestLocks());
    }

    private SourceScreening screening(LockManager locks) {
        return new SourceScreening(SourceScreening.Ports.builder().projectId(PROJECT).workspace(workspace)
                .entries(entries).validation(IngestionDoubles.validator()).verdicts(verdicts).reports(reports)
                .locks(locks).audit(audit).clock(CLOCK).build());
    }

    private void inWorkspace(Consumer<ScopeTransaction> work) {
        try (var lock = new TestLocks().openTransaction()) {
            lock.acquire(workspace.lockKey());
            var write = ScopeTransaction.open(lock, workspace, audit, CLOCK);
            work.accept(write);
            write.commit();
        }
    }

    private SourceRequest request(ProviderReadPort provider) {
        return SourceRequest.builder().reference("7").own(OWN).grants(GrantCheckPort.none()).provider(provider)
                .validation(IngestionDoubles.validator()).build();
    }

    private void storeIssue() {
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        expect(provider.readIssue(anyObject(String.class))).andReturn(ProviderReadResult.ok(IssueView.builder()
                .url("https://github.com/plan-marshall/pm-mcp-core/issues/7").title("Title")
                .body(body + IngestionDoubles.REMOVED).state("open").labels(List.of()).assignees(List.of())
                .publicIssue(true).build()));
        replay(provider);
        inWorkspace(write -> assertInstanceOf(StoreOutcome.Stored.class,
                StartSources.storeIssue(write, entries, ENTRY, request(provider), NOW), "the issue should store"));
    }

    private void storePullRequest(String author, List<String> changed, Map<String, String> diffs) {
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        expect(provider.readPullRequest(PR_URL)).andReturn(ProviderReadResult.ok(PullRequestView.builder().url(PR_URL)
                .state(PullRequestView.State.OPEN).title("Title").body(body).author(author).baseBranch("main")
                .headBranch("feature").headSha("abc123").headWritable(true).changedPaths(changed)
                .changedPathsComplete(true).build()));
        expect(provider.credentialIdentity("github"))
                .andReturn(Optional.of(new CredentialIdentity("github", "operator", null)));
        if (!diffs.isEmpty()) {
            expect(provider.readPullRequestDiffs(eq(PR_URL), eq("abc123"), anyObject()))
                    .andReturn(ProviderReadResult.ok(diffs));
        }
        replay(provider);
        inWorkspace(write -> assertInstanceOf(StoreOutcome.Stored.class, StartSources.storePullRequest(write, entries,
                ENTRY, request(provider), NOW), "the pull request should store"));
        verify(provider);
    }

    private void storeText(String sourceId, Kind kind, Trust trust, String text) {
        var content = text.getBytes(StandardCharsets.UTF_8);
        var path = sourceId + ".md";
        inWorkspace(write -> {
            entries.createSourceParent(ENTRY, path);
            entries.replaceSources(write, ENTRY, entries.readSources(ENTRY).orElseThrow().withSource(Source.builder()
                    .sourceId(sourceId).kind(kind).reference("lesson").origin("lesson-store").trust(trust)
                    .files(List.of(new SourceFile(path, content.length, StoreDigest.of(content).sha256())))
                    .addedAt(NOW).verdict(trust == Trust.UNTRUSTED ? Verdict.UNSCREENED : null).build()));
            write.create(PendingEntryStore.entryPath(ENTRY, PendingEntryStore.SOURCES + "/" + path), content);
        });
    }

    private Source source(String sourceId) {
        return entries.readSources(ENTRY).orElseThrow().source(sourceId).orElseThrow();
    }

    /** The digest of a source as the contract states it: the SHA-256 of one line per file, its digest and its path. */
    private String digest(String sourceId) {
        var listing = source(sourceId).files().stream().map(file -> file.sha256() + "  " + file.path() + "\n")
                .collect(Collectors.joining());
        return StoreDigest.of(listing.getBytes(StandardCharsets.UTF_8)).sha256();
    }

    private Unscreened changedText(String sourceId) {
        return new Unscreened("stored_file_changed", null, List.of(), digest(sourceId));
    }

    private SourceBatch batch(String sourceId) {
        return assertInstanceOf(ToScreen.class, screening.open(ENTRY, sourceId), "a batch should be waiting").batch();
    }

    private static Returned answer(SourceBatch part, ScreeningVerdicts.Verdict verdict) {
        return new Returned(part.items().stream().map(item -> new ItemVerdict(item.itemId(), verdict,
                verdict == ScreeningVerdicts.Verdict.CLEAN ? List.of() : List.of(new Span(0, 4, "override")))).toList());
    }

    private Settled settleAll(String sourceId, ScreeningVerdicts.Verdict verdict) {
        var batch = batch(sourceId);
        return screening.settle(ENTRY, sourceId, batch,
                batch.parts().stream().<ScreenerAnswer>map(part -> answer(part, verdict)).toList());
    }

    private void expectOneReport(String sourceId) {
        reset(reports);
        expect(reports.report(eq(ReportKind.SOURCE_FLAGGED), eq(ReportFrom.project(PROJECT)),
                eq(Map.of("source_id", sourceId)), eq(Map.of("entry_id", ENTRY.value(), "source_id", sourceId)),
                isNull())).andAnswer(() -> {
            assertEquals(Verdict.SUSPICIOUS, source(sourceId).verdict(), "the verdict is committed by now");
            return null;
        }).once();
        replay(reports);
    }

    private List<AuditEvent> acceptances() {
        return audited.getValues().stream().filter(event -> "screen_accepted".equals(event.event())).toList();
    }

    @Nested
    @DisplayName("once it is stored")
    class OnceStored {

        @Test
        @DisplayName("a manifest edited by hand releases nothing, and no verdict is written over it")
        void editedManifest() throws Exception {
            storeIssue();
            var file = entries.sourcesDirectory(ENTRY).resolve("sources.json");
            var edited = Files.readString(file).replace("\"unscreened\"", "\"clean\"");
            Files.writeString(file, edited);
            var digest = digest(ISSUE);

            assertAll("the edited entry",
                    () -> assertEquals(Verdict.CLEAN, source(ISSUE).verdict(), "the edit names another verdict"),
                    () -> assertEquals(new Withheld(SourceScreening.ENTRY_CHANGED), screening.read(ENTRY, ISSUE),
                            "no model reads the source"),
                    () -> assertThrows(IllegalStateException.class, () -> screening.accept(ENTRY, ISSUE, digest, "reason", OPERATOR),
                            "an acceptance does not cover the edit"),
                    () -> assertThrows(IllegalStateException.class, () -> screening.open(ENTRY, ISSUE),
                            "a screening does not start over the edit"),
                    () -> assertEquals(edited, Files.readString(file), "the edited manifest is not signed"));
        }

        @Test
        @DisplayName("builds the batch from the cleaned, stored files, each between its delimiters")
        void batchFromTheStoredFiles() throws Exception {
            storeIssue();

            var batch = batch(ISSUE);

            var files = source(ISSUE).files();
            var first = batch.items().getFirst();
            var stored = Files.readString(entries.sourcesDirectory(ENTRY).resolve(files.getFirst().path()));
            assertAll("the batch",
                    () -> assertEquals("BT-1", batch.batchId(), "the batch should be counted"),
                    () -> assertEquals(files.stream().map(SourceFile::sha256).toList(),
                            batch.items().stream().map(SourceBatch.Item::sha256).toList(), "each file is one item"),
                    () -> assertEquals(IngestionDoubles.enclosed(stored), first.text(), "the stored text is enclosed"),
                    () -> assertTrue(stored.contains(body), "the text of the issue should be stored"),
                    () -> assertFalse(stored.contains(IngestionDoubles.REMOVED), "the stored text is the cleaned one"),
                    () -> assertEquals("issue", first.kind(), "the kind should be the schema's"),
                    () -> assertEquals("github.com", first.source(), "the forge should be named"));
        }

        @Test
        @DisplayName("withholds the text until every file is clean, then delivers it marked untrusted, and reports nothing")
        void cleanIsReadable() {
            storeIssue();
            var before = screening.read(ENTRY, ISSUE);

            var settled = settleAll(ISSUE, ScreeningVerdicts.Verdict.CLEAN);

            var texts = assertInstanceOf(Delivered.class, screening.read(ENTRY, ISSUE), "a clean source is readable")
                    .texts();
            assertAll("a clean source",
                    () -> assertEquals(new Withheld("unscreened"), before, "nothing is read before the verdict"),
                    () -> assertEquals(new Clean(), settled, "the flow should say so"),
                    () -> assertEquals(Verdict.CLEAN, source(ISSUE).verdict(), "the manifest should say so"),
                    () -> assertEquals(2, texts.size(), "both files should be delivered"),
                    () -> assertTrue(texts.values().stream().allMatch(text -> text.startsWith("[untrusted]")),
                            "each text should stay marked untrusted"));
            verify(reports);
        }

        @Test
        @DisplayName("withholds a flagged source, reports it once after the commit, and delivers it once accepted")
        void flaggedThenAccepted() {
            storeIssue();
            expectOneReport(ISSUE);
            var batch = batch(ISSUE);
            var answers = batch.parts().stream()
                    .<ScreenerAnswer>map(part -> answer(part, ScreeningVerdicts.Verdict.SUSPICIOUS)).toList();

            var flagged = assertInstanceOf(Flagged.class, screening.settle(ENTRY, ISSUE, batch, answers),
                    "the source should be flagged");
            var again = screening.settle(ENTRY, ISSUE, batch, answers);
            var withheld = screening.read(ENTRY, ISSUE);
            var reason = Generators.letterStrings(5, 60).next();
            var accepted = screening.accept(ENTRY, ISSUE, digest(ISSUE), reason, OPERATOR);

            assertAll("a flagged source",
                    () -> assertEquals(List.of(new Span(0, 4, "override")),
                            flagged.spans().get(source(ISSUE).files().getFirst().path()), "the flagged spans are shown"),
                    () -> assertEquals(flagged, again, "a second settle shows the same"),
                    () -> assertEquals(new Withheld("suspicious"), withheld, "no model should read it"),
                    () -> assertEquals(Optional.of(Verdict.SUSPICIOUS), accepted, "the acceptance should be taken"),
                    () -> assertEquals(Verdict.ACCEPTED, source(ISSUE).verdict(), "the manifest should say so"),
                    () -> assertEquals(reason, source(ISSUE).verdictReason(), "the reason should be kept"),
                    () -> assertInstanceOf(Delivered.class, screening.read(ENTRY, ISSUE), "the source is readable now"));
            verify(reports);
        }

        @Test
        @DisplayName("sends the files again after a restart, from the stored copy")
        void resumesFromTheStoredCopy() {
            storeIssue();
            var first = batch(ISSUE);
            verdicts = new ScreeningVerdicts();
            screening = screening();

            assertEquals(first.items(), batch(ISSUE).items(), "the same items should wait for the screener");
        }

        @Test
        @DisplayName("never puts a trusted description or lesson in a batch, but a lesson derived from untrusted text")
        void onlyUntrustedSourcesAreScreened() {
            storeText("description_1", Kind.DESCRIPTION, Trust.TRUSTED, body);
            storeText("lesson_1", Kind.LESSON, Trust.TRUSTED, body);
            storeText("lesson_2", Kind.LESSON, Trust.UNTRUSTED, body);

            assertAll("what is screened",
                    () -> assertEquals(new Undisturbed(null), screening.open(ENTRY, "description_1"),
                            "the operator's text is never screened"),
                    () -> assertEquals(new Undisturbed(null), screening.open(ENTRY, "lesson_1"),
                            "a trusted lesson is never screened"),
                    () -> assertEquals(new NotGuarded(Trust.TRUSTED), screening.read(ENTRY, "lesson_1"),
                            "a trusted lesson is not guarded"),
                    () -> assertEquals("lesson", batch("lesson_2").items().getFirst().kind(),
                            "the derived lesson should be screened"));
        }

        @Test
        @DisplayName("takes a cached verdict and asks no screener for the same text again")
        void cachedVerdict() {
            storeText("lesson_1", Kind.LESSON, Trust.UNTRUSTED, body);
            storeText("lesson_2", Kind.LESSON, Trust.UNTRUSTED, body);
            settleAll("lesson_1", ScreeningVerdicts.Verdict.CLEAN);

            assertEquals(new Clean(), screening.open(ENTRY, "lesson_2"), "the cached verdict should settle it");
        }

        @Test
        @DisplayName("withholds and never clears a source whose stored file was changed")
        void changedFile() throws Exception {
            storeIssue();
            var batch = batch(ISSUE);
            var file = entries.sourcesDirectory(ENTRY).resolve(source(ISSUE).files().getFirst().path());
            Files.writeString(file, body + "x");
            var opened = screening.open(ENTRY, ISSUE);
            var settled = screening.settle(ENTRY, ISSUE, batch, batch.parts().stream()
                    .<ScreenerAnswer>map(part -> answer(part, ScreeningVerdicts.Verdict.CLEAN)).toList());

            assertAll("a changed file",
                    () -> assertEquals(changedText(ISSUE), settled,
                            "the verdict on the old text clears nothing"),
                    () -> assertEquals(Verdict.UNSCREENED, source(ISSUE).verdict(), "the source stays unscreened"),
                    () -> assertEquals(changedText(ISSUE), opened,
                            "the change should be the cause"),
                    () -> assertEquals(new Withheld("unscreened"), screening.read(ENTRY, ISSUE),
                            "the changed text should not be delivered"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(ScreeningVerdicts.Verdict.class)
        @DisplayName("writes no verdict for a source that took the id of the judged one before the write")
        void replacedBeforeTheWrite(ScreeningVerdicts.Verdict verdict) {
            storeIssue();
            var batch = batch(ISSUE);
            var answers = batch.parts().stream().<ScreenerAnswer>map(part -> answer(part, verdict)).toList();
            LockManager locks = createMock(LockManager.class);
            // The first transaction reads the source that is judged, the second one writes the verdict
            expect(locks.openTransaction()).andAnswer(new TestLocks()::openTransaction);
            expect(locks.openTransaction()).andAnswer(() -> {
                inWorkspace(write -> StartSources.removeSource(write, entries, ENTRY, ISSUE));
                storeText(ISSUE, Kind.LESSON, Trust.UNTRUSTED, body + "unseen");
                return new TestLocks().openTransaction();
            });
            expect(locks.openTransaction()).andAnswer(new TestLocks()::openTransaction).anyTimes();
            replay(locks);

            var settled = screening(locks).settle(ENTRY, ISSUE, batch, answers);

            assertAll("the replacement",
                    () -> assertEquals(changedText(ISSUE), settled,
                            "the replacement waits for a screening"),
                    () -> assertEquals(Verdict.UNSCREENED, source(ISSUE).verdict(), "it has no verdict of its own"),
                    () -> assertEquals(new Withheld("unscreened"), screening.read(ENTRY, ISSUE),
                            "its text should not be delivered"));
        }

        @Test
        @DisplayName("answers for a source that is not there")
        void unknownSource() {
            assertAll("no such source",
                    () -> assertEquals(new Undisturbed(null), screening.open(ENTRY, ISSUE), "there is nothing to screen"),
                    () -> assertEquals(new Withheld("unknown_source"), screening.read(ENTRY, ISSUE), "there is nothing to read"),
                    () -> assertEquals(Optional.empty(), screening.accept(ENTRY, ISSUE, "0".repeat(64), "reason", OPERATOR),
                            "nothing should be accepted"));
        }
    }

    static Stream<ScreenerAnswer> failures() {
        var closes = Stream.of(ModelCallResult.ROLE_UNQUALIFIED, ModelCallResult.ROLE_UNDEFINED,
                ModelCallResult.ROLE_UNAVAILABLE).map(reason -> new Lost(reason, null));
        return Stream.concat(closes, Stream.of(new Lost("timed_out", null), ScreenerAnswer.read("no verdict")));
    }

    @Nested
    @DisplayName("fails closed")
    class FailsClosed {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.screening.SourceScreeningTest#failures")
        @DisplayName("a close of the role or a failed screener leaves the source unscreened with the cause")
        void staysUnscreened(ScreenerAnswer failure) {
            storeIssue();
            var before = entries.readSources(ENTRY).orElseThrow();
            var batch = batch(ISSUE);

            var settled = screening.settle(ENTRY, ISSUE, batch, List.of(failure));

            assertAll("a failure",
                    () -> assertEquals(((Lost) failure).cause(), assertInstanceOf(Unscreened.class, settled,
                            "the source should stay unscreened").cause(), "the cause should be named"),
                    () -> assertEquals(before, entries.readSources(ENTRY).orElseThrow(), "the manifest is unchanged"),
                    () -> assertEquals(new Withheld("unscreened"), screening.read(ENTRY, ISSUE), "no model reads the source"));
            verify(reports);
        }

        @Test
        @DisplayName("a retry screens only what has no verdict yet")
        void retryScreensTheRest() {
            storeText("lesson_1", Kind.LESSON, Trust.UNTRUSTED, body);
            storeIssue();
            var batch = batch(ISSUE);
            var firstItem = batch.items().getFirst();
            verdicts.keep(firstItem.sha256(),
                    new ScreeningVerdicts.Decision(ScreeningVerdicts.Verdict.CLEAN, List.of()));
            screening.settle(ENTRY, ISSUE, batch, List.of(new Lost("timed_out", null)));

            var retry = batch(ISSUE);

            assertAll("the retry",
                    () -> assertEquals(List.of(batch.items().getLast().sha256()),
                            retry.items().stream().map(SourceBatch.Item::sha256).toList(), "only the rest is sent"),
                    () -> assertEquals(new Clean(), screening.settle(ENTRY, ISSUE, retry,
                            List.of(answer(retry, ScreeningVerdicts.Verdict.CLEAN))), "the retry should settle it"));
        }

        @Test
        @DisplayName("a failed part keeps the source unscreened while the other part's verdicts are kept")
        void onePartFails() {
            body = "x".repeat(SourceBatch.SPLIT_BOUND_BYTES);
            storeIssue();
            var batch = batch(ISSUE);
            var parts = batch.parts();

            var settled = screening.settle(ENTRY, ISSUE, batch,
                    List.of(answer(parts.getFirst(), ScreeningVerdicts.Verdict.CLEAN), new Lost("timed_out", null)));

            var none = List.<ScreenerAnswer>of();
            assertAll("one part of two",
                    () -> assertEquals(2, parts.size(), "the oversized text should be its own part"),
                    () -> assertInstanceOf(Unscreened.class, settled, "the source should stay unscreened"),
                    () -> assertEquals(parts.getLast().items().stream().map(SourceBatch.Item::sha256).toList(),
                            batch(ISSUE).items().stream().map(SourceBatch.Item::sha256).toList(),
                            "only the failed part should be sent again"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> screening.settle(ENTRY, ISSUE, batch, none), "each part needs its answer"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Disorder.class)
        @DisplayName("an answer that misses, repeats or adds an item is suspicious, and nothing of it is cached")
        void disorderedAnswer(Disorder disorder) {
            storeIssue();
            expectOneReport(ISSUE);
            var batch = batch(ISSUE);
            var items = new ArrayList<>(answer(batch, ScreeningVerdicts.Verdict.CLEAN).items());
            switch (disorder) {
                case MISSING -> items.removeLast();
                case REPEATED -> items.add(items.getFirst());
                case EXTRA -> items.add(new ItemVerdict("other", ScreeningVerdicts.Verdict.CLEAN, List.of()));
            }

            var settled = screening.settle(ENTRY, ISSUE, batch, List.of(new Returned(items)));

            assertAll("a disordered answer",
                    () -> assertInstanceOf(Flagged.class, settled, "the source should be flagged"),
                    () -> assertEquals(0, verdicts.cachedCount(), "no verdict of it should be cached"));
        }

        @Test
        @DisplayName("a verdict on other files clears nothing")
        void answerForAnotherBatch() {
            storeIssue();
            storeText("lesson_1", Kind.LESSON, Trust.UNTRUSTED, "other " + body);
            var other = batch("lesson_1");

            var settled = screening.settle(ENTRY, ISSUE, other,
                    List.of(answer(other, ScreeningVerdicts.Verdict.CLEAN)));

            assertEquals("verdict_missing", assertInstanceOf(Unscreened.class, settled,
                    "the source should stay unscreened").cause(), "the missing verdict should be the cause");
        }

        @Test
        @DisplayName("the operator accepts an unscreened source explicitly, recorded and audited with the reason")
        void acceptUnscreened() {
            storeIssue();
            var reason = Generators.letterStrings(5, 60).next();

            var accepted = screening.accept(ENTRY, ISSUE, digest(ISSUE), reason, OPERATOR);

            var event = acceptances().getFirst();
            assertAll("the acceptance",
                    () -> assertEquals(Optional.of(Verdict.UNSCREENED), accepted, "the acceptance should be taken"),
                    () -> assertEquals(1, acceptances().size(), "one record should be audited"),
                    () -> assertEquals("security", event.category(), "it is a security record"),
                    () -> assertEquals(Set.of("entry_id", "source_id", "sha256", "verdict", "reason", "channel",
                            "os_principal", "transaction_id"), event.details().keySet(), "the details are the schema's"),
                    () -> assertEquals("unscreened", event.details().get("verdict"), "the verdict should be named"),
                    () -> assertEquals(reason, event.details().get("reason"), "the reason should be audited"),
                    () -> assertEquals(reason, source(ISSUE).verdictReason(), "the reason should be recorded"),
                    () -> assertEquals(Optional.empty(), screening.accept(ENTRY, ISSUE, digest(ISSUE), reason, OPERATOR),
                            "a second acceptance changes nothing"));
        }

        @Test
        @DisplayName("an acceptance names the paired device of the web app, and refuses one on the terminal client")
        void acceptFromADevice() {
            storeIssue();
            var device = "dev-0123456789ab";
            var digest = digest(ISSUE);
            var onTheTerminal = new ActingOperator("cli", device, "operator");
            var onTheDevice = new ActingOperator("web", device, "operator");

            assertThrows(IllegalArgumentException.class,
                    () -> screening.accept(ENTRY, ISSUE, digest, "reason", onTheTerminal), "the terminal has no device");
            var untouched = source(ISSUE).verdict();
            screening.accept(ENTRY, ISSUE, digest(ISSUE), "reason", onTheDevice);

            assertAll("the identity of the act",
                    () -> assertEquals(Verdict.UNSCREENED, untouched, "a refused act changes nothing"),
                    () -> assertEquals("web", acceptances().getFirst().details().get("channel"), "the channel should be named"),
                    () -> assertEquals(device, acceptances().getFirst().details().get("device_id"),
                            "the device should be named"));
        }

        @Test
        @DisplayName("refuses an acceptance without a reason and one that is too long, and changes nothing")
        void acceptNeedsAReason() {
            storeIssue();
            var longest = "r".repeat(SourceManifest.MAX_VERDICT_REASON);
            var digest = digest(ISSUE);

            assertAll("the reason",
                    () -> assertThrows(IllegalArgumentException.class, () -> screening.accept(ENTRY, ISSUE, digest, " ", OPERATOR),
                            "a blank reason should be refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> screening.accept(ENTRY, ISSUE, digest, longest + "r", OPERATOR), "2001 characters are refused"),
                    () -> assertEquals(Verdict.UNSCREENED, source(ISSUE).verdict(), "the verdict is unchanged"),
                    () -> assertTrue(screening.accept(ENTRY, ISSUE, digest(ISSUE), longest, OPERATOR).isPresent(), "2000 characters are accepted"));
        }

        @Test
        @DisplayName("the operator removes the source: its manifest entry and files go, and nothing is audited")
        void removeUnscreened() {
            storeIssue();
            var file = entries.sourcesDirectory(ENTRY).resolve(source(ISSUE).files().getFirst().path());

            inWorkspace(write -> StartSources.removeSource(write, entries, ENTRY, ISSUE));

            assertAll("the removal",
                    () -> assertTrue(entries.readSources(ENTRY).orElseThrow().sources().isEmpty(), "the source is gone from the entry"),
                    () -> assertFalse(Files.exists(file), "the stored file should be gone"),
                    () -> assertTrue(acceptances().isEmpty(), "no acceptance should be audited"));
        }
    }

    @Nested
    @DisplayName("takes an acceptance only for the source that was shown")
    class ShownSource {

        private void replaceIssue() {
            inWorkspace(write -> StartSources.removeSource(write, entries, ENTRY, ISSUE));
            storeText(ISSUE, Kind.LESSON, Trust.UNTRUSTED, body + "unseen");
        }

        private String shown(boolean flagged) {
            if (flagged) {
                expectOneReport(ISSUE);
                return assertInstanceOf(Flagged.class, settleAll(ISSUE, ScreeningVerdicts.Verdict.SUSPICIOUS),
                        "the source should be flagged").digest();
            }
            var batch = batch(ISSUE);
            return assertInstanceOf(Unscreened.class, screening.settle(ENTRY, ISSUE, batch,
                    List.of(new Lost("timed_out", null))), "the source should stay unscreened").digest();
        }

        @ParameterizedTest(name = "flagged: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("the digest of a replaced source is refused and audited nowhere; control: the current one is taken")
        void replacedSource(boolean flagged) {
            storeIssue();
            var shown = shown(flagged);
            replaceIssue();

            var refused = screening.accept(ENTRY, ISSUE, shown, "reviewed", OPERATOR);
            var untouched = source(ISSUE).verdict();
            var auditedBefore = acceptances().size();
            var taken = screening.accept(ENTRY, ISSUE, digest(ISSUE), "reviewed", OPERATOR);

            assertAll("the acceptance",
                    () -> assertEquals(Optional.empty(), refused, "the replaced source is not accepted"),
                    () -> assertEquals(Verdict.UNSCREENED, untouched, "the replacement should be unchanged"),
                    () -> assertEquals(0, auditedBefore, "nothing should be audited"),
                    () -> assertEquals(Optional.of(Verdict.UNSCREENED), taken, "the current digest is accepted"),
                    () -> assertEquals(1, acceptances().size(), "the acceptance should be audited"),
                    () -> assertEquals(digest(ISSUE), acceptances().getFirst().details().get("sha256"),
                            "the audit names the accepted source"));
        }

        @ParameterizedTest(name = "flagged: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("the digest an answer carries is the one of the stored source, and it is accepted")
        void shownSource(boolean flagged) {
            storeIssue();

            var shown = shown(flagged);

            assertAll("the shown digest",
                    () -> assertEquals(digest(ISSUE), shown, "the answer names the stored source"),
                    () -> assertTrue(screening.accept(ENTRY, ISSUE, shown, "reviewed", OPERATOR).isPresent(),
                            "the shown source should be accepted"));
        }

        @Test
        @DisplayName("a flagged source is shown again after a restart, with its files and its digest")
        void shownAgainAfterARestart() {
            storePullRequest("other", List.of(WORKFLOW), Map.of(WORKFLOW, "+x"));
            expectOneReport(PULL_REQUEST);
            var before = assertInstanceOf(Flagged.class,
                    settleAll(PULL_REQUEST, ScreeningVerdicts.Verdict.CLEAN), "the source should be flagged");
            verdicts = new ScreeningVerdicts();
            screening = screening();

            assertEquals(before, screening.open(ENTRY, PULL_REQUEST), "the same should be shown again");
            verify(reports);
        }
    }

    enum Disorder {
        MISSING, REPEATED, EXTRA
    }

    @Nested
    @DisplayName("of a pull request that changes a flagged file")
    class FlaggedPullRequest {

        @Test
        @DisplayName("flags it with the files and diffs although the screener finds its text clean")
        void flaggedWhateverTheScreenerSays() {
            var diff = Generators.letterStrings(10, 40).next();
            storePullRequest("other", List.of("src/A.java", "sub/CLAUDE.md", WORKFLOW),
                    Map.of("sub/CLAUDE.md", diff, WORKFLOW, diff));
            expectOneReport(PULL_REQUEST);
            var sent = batch(PULL_REQUEST);

            var flagged = assertInstanceOf(Flagged.class, settleAll(PULL_REQUEST, ScreeningVerdicts.Verdict.CLEAN),
                    "the pull request should be flagged");

            assertAll("the flags",
                    () -> assertEquals(List.of("sub/CLAUDE.md", WORKFLOW),
                            flagged.flags().stream().map(PullRequestFlags.Flag::path).toList(), "both files are named"),
                    () -> assertEquals(List.of(Reason.INSTRUCTION_FILE, Reason.PROTECTED_PATH),
                            flagged.flags().stream().map(PullRequestFlags.Flag::reason).toList(), "each file has its reason"),
                    () -> assertTrue(flagged.flags().stream().allMatch(flag -> diff.equals(flag.diff())),
                            "each file has its diff"),
                    () -> assertEquals(2, sent.items().size(), "the diffs should not go to the screener"),
                    () -> assertEquals(new Withheld("suspicious"), screening.read(ENTRY, PULL_REQUEST),
                            "no model should read it"));
            verify(reports);
        }

        @Test
        @DisplayName("clears a pull request that changes none, and one the operator authored (the matched controls)")
        void notFlagged() {
            storePullRequest("other", List.of("src/A.java"), Map.of());
            var foreign = settleAll(PULL_REQUEST, ScreeningVerdicts.Verdict.CLEAN);
            inWorkspace(write -> StartSources.removeSource(write, entries, ENTRY, PULL_REQUEST));
            body = body + "x";
            storePullRequest("Operator", List.of("CLAUDE.md", WORKFLOW), Map.of());

            assertAll("nothing to flag",
                    () -> assertEquals(new Clean(), foreign, "an ordinary pull request should be clean"),
                    () -> assertEquals(new Clean(), settleAll(PULL_REQUEST, ScreeningVerdicts.Verdict.CLEAN),
                            "the operator's own should be clean"));
        }

        @Test
        @DisplayName("an acceptance covers the shown diff at a later head and flags a changed one again")
        void acceptanceCoversTheShownDiff() {
            var diff = Generators.letterStrings(10, 40).next();
            var change = new PullRequestChange(List.of(WORKFLOW), true, null);
            storePullRequest("other", List.of(WORKFLOW), Map.of(WORKFLOW, diff));
            expectOneReport(PULL_REQUEST);
            settleAll(PULL_REQUEST, ScreeningVerdicts.Verdict.CLEAN);
            var beforeAcceptance = screening.recheck(ENTRY, PULL_REQUEST, change, Map.of(WORKFLOW, diff));
            screening.accept(ENTRY, PULL_REQUEST, digest(PULL_REQUEST), "reviewed", OPERATOR);

            assertAll("the recheck",
                    () -> assertEquals(1, beforeAcceptance.size(), "nothing is covered before the acceptance"),
                    () -> assertEquals(List.of(), screening.recheck(ENTRY, PULL_REQUEST, change,
                            Map.of(WORKFLOW, diff)), "a head with the shown diff is covered"),
                    () -> assertEquals(1, screening.recheck(ENTRY, PULL_REQUEST, change,
                            Map.of(WORKFLOW, diff + "+")).size(), "a changed diff is flagged again"),
                    () -> assertEquals(1, screening.recheck(ENTRY, PULL_REQUEST, change, Map.of()).size(),
                            "a diff that was not read is not covered"));
        }

        @Test
        @DisplayName("an acceptance covers neither a file without a diff nor a cut list, also at the accepted head")
        void acceptanceCoversNothingUnshown() {
            var diff = Generators.letterStrings(10, 40).next();
            var changed = List.of("CLAUDE.md", WORKFLOW);
            storePullRequest("other", changed, Map.of(WORKFLOW, diff));
            expectOneReport(PULL_REQUEST);
            settleAll(PULL_REQUEST, ScreeningVerdicts.Verdict.CLEAN);
            screening.accept(ENTRY, PULL_REQUEST, digest(PULL_REQUEST), "reviewed", OPERATOR);

            var waiting = screening.recheck(ENTRY, PULL_REQUEST, new PullRequestChange(changed, false, null),
                    Map.of(WORKFLOW, diff));

            assertEquals(List.of(new PullRequestFlags.Flag(Reason.CHANGED_FILES_INCOMPLETE, null, null),
                            new PullRequestFlags.Flag(Reason.INSTRUCTION_FILE, "CLAUDE.md", null)), waiting,
                    "what was not shown should wait for the operator");
        }

        @Test
        @DisplayName("a failed screener leaves it unscreened with the cause and shows the flagged files too")
        void failedScreener() {
            storePullRequest("other", List.of(WORKFLOW), Map.of(WORKFLOW, "+x"));

            var settled = assertInstanceOf(Unscreened.class, screening.settle(ENTRY, PULL_REQUEST,
                    batch(PULL_REQUEST), List.of(new Lost("role_unavailable", null))), "it should stay unscreened");

            assertAll("the wait",
                    () -> assertEquals("role_unavailable", settled.cause(), "the cause should be named"),
                    () -> assertEquals(1, settled.flags().size(), "the flagged file should be shown"));
        }

        @Test
        @DisplayName("a changed file of the diffs never clears the pull request")
        void changedDiffFile() throws Exception {
            storePullRequest("other", List.of(WORKFLOW), Map.of(WORKFLOW, "+x"));
            var stored = source(PULL_REQUEST).files().getLast().path();
            Files.writeString(entries.sourcesDirectory(ENTRY).resolve(stored), "{}");

            assertInstanceOf(Unscreened.class, settleAll(PULL_REQUEST, ScreeningVerdicts.Verdict.CLEAN),
                    "the pull request should stay unscreened");
        }

        @Test
        @DisplayName("a flagged one whose diffs file was damaged is answered as a changed file and is not accepted")
        void damagedDiffFileOfAFlaggedSource() throws Exception {
            storePullRequest("other", List.of(WORKFLOW), Map.of(WORKFLOW, "+x"));
            expectOneReport(PULL_REQUEST);
            settleAll(PULL_REQUEST, ScreeningVerdicts.Verdict.CLEAN);
            var stored = source(PULL_REQUEST).files().getLast().path();
            Files.writeString(entries.sourcesDirectory(ENTRY).resolve(stored), "{}");

            var shown = screening.open(ENTRY, PULL_REQUEST);
            var accepted = screening.accept(ENTRY, PULL_REQUEST, digest(PULL_REQUEST), "reviewed", OPERATOR);

            assertAll("the flagged source without its diffs",
                    () -> assertEquals(changedText(PULL_REQUEST), shown, "it is answered as a changed file"),
                    () -> assertEquals(Optional.empty(), accepted, "nothing unseen is accepted"),
                    () -> assertEquals(Verdict.SUSPICIOUS, source(PULL_REQUEST).verdict(),
                            "the source stays suspicious"));
        }

        @Test
        @DisplayName("an unscreened one whose diffs file was damaged is not accepted either")
        void damagedDiffFileOfAnUnscreenedSource() throws Exception {
            storePullRequest("other", List.of(WORKFLOW), Map.of(WORKFLOW, "+x"));
            var stored = source(PULL_REQUEST).files().getLast().path();
            Files.writeString(entries.sourcesDirectory(ENTRY).resolve(stored), "{}");

            var accepted = screening.accept(ENTRY, PULL_REQUEST, digest(PULL_REQUEST), "reviewed", OPERATOR);

            assertAll("the unscreened source without its diffs",
                    () -> assertEquals(Optional.empty(), accepted, "nothing unseen is accepted"),
                    () -> assertEquals(Verdict.UNSCREENED, source(PULL_REQUEST).verdict(),
                            "the source stays unscreened"));
        }
    }
}
