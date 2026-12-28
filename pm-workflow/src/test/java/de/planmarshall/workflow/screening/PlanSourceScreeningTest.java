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
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;


import org.easymock.Capture;
import org.easymock.CaptureType;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditEvent.ActingOperator;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.spi.CredentialIdentity;
import de.planmarshall.core.spi.GrantCheckPort;
import de.planmarshall.core.spi.ProviderReadPort;
import de.planmarshall.core.spi.ProviderReadResult;
import de.planmarshall.core.spi.PullRequestView;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.PendingEntryCreation;
import de.planmarshall.core.store.PendingEntryRecord;
import de.planmarshall.core.store.PendingEntryRecord.Bootstrap;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.PlanArchive;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.SourceManifest.Verdict;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.primitive.StartSources;
import de.planmarshall.workflow.primitive.StartSources.Repository;
import de.planmarshall.workflow.primitive.StartSources.SourceRequest;
import de.planmarshall.workflow.primitive.StartSources.StoreOutcome;
import de.planmarshall.workflow.screening.PlanSourceScreening.Outcome;
import de.planmarshall.workflow.screening.PullRequestFlags.Flag;
import de.planmarshall.workflow.screening.PullRequestFlags.Reason;
import de.planmarshall.workflow.task.TestLocks;

/**
 * The hold of a pull request once its plan exists (Model Work § A Pull Request That Changes a Protected Path; PM-SEC-1).
 * The file names below the plan, the outcomes and the audit record are contracts, as is the path of the workflow file
 * the server's rule flags; the diffs and the reason are generated.
 */
@EnableGeneratorController
@DisplayName("The hold of a plan's pull request")
class PlanSourceScreeningTest {

    private static final String PROJECT = "pm-mcp-core";
    private static final Instant NOW = Instant.parse("2026-12-17T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final ActingOperator OPERATOR = new ActingOperator("cli", null, "operator");
    private static final String PULL_REQUEST = "pr_7";
    private static final String PR_URL = "https://github.com/plan-marshall/pm-mcp-core/pull/7";
    private static final String PLAN = "plan-of-a-pull-request";
    private static final String ABSENT_PLAN = "plan-that-is-not-there";
    private static final String WORKFLOW = ".github/workflows/build.yml";
    private static final String SECOND_WORKFLOW = ".github/workflows/release.yml";
    private static final PullRequestChange CHANGE = new PullRequestChange(List.of(WORKFLOW), true, null);
    private static final EntryId ENTRY = new EntryId("ent-%016x".formatted(0x1abcL));

    @TempDir
    Path base;

    private String shown;
    private String later;
    private String reason;
    private JournalScope workspace;
    private JournalScope plan;
    private PendingEntryStore entries;
    private ProjectStore store;
    private Capture<AuditEvent> audited;
    private AuditSink audit;
    private PlanSourceScreening screening;

    @BeforeEach
    void setUp() throws IOException {
        var diffs = Generators.letterStrings(5, 40);
        shown = "+shown " + diffs.next();
        later = "+later " + diffs.next();
        reason = Generators.letterStrings(5, 40).next();
        store = new ProjectStore(base, PROJECT);
        workspace = JournalScope.workspace(base, PROJECT);
        plan = store.planScope(PLAN);
        Files.createDirectories(workspace.journalFile().getParent());
        Files.createDirectories(workspace.resolve(PendingEntryStore.DIRECTORY));
        Files.createDirectories(plan.journalFile().getParent());
        entries = new PendingEntryStore(workspace);
        audited = newCapture(CaptureType.ALL);
        audit = createNiceMock(AuditSink.class);
        audit.append(capture(audited));
        expectLastCall().anyTimes();
        replay(audit);
        screening = new PlanSourceScreening(store, new TestLocks(), audit, CLOCK);
        in(workspace, write -> entries.create(write, PendingEntryRecord.builder().entryId(ENTRY)
                .kind(PendingEntryRecord.Kind.PLAN).createdAt(NOW).updatedAt(NOW).bootstrap(Bootstrap.builder()
                .state("start.sources").callStack(List.of()).facts("{}").options("{}").build())
                .build()));
    }

    private void in(JournalScope scope, Consumer<ScopeTransaction> work) {
        try (var lock = new TestLocks().openTransaction()) {
            lock.acquire(scope.lockKey());
            var write = ScopeTransaction.open(lock, scope, audit, CLOCK);
            work.accept(write);
            write.commit();
        }
    }

    /** Stores the pull request in the entry with the diffs that are shown to the operator. */
    private void storePullRequest(List<String> changed, Map<String, String> diffs) {
        ProviderReadPort provider = createMock(ProviderReadPort.class);
        expect(provider.readPullRequest(PR_URL)).andReturn(ProviderReadResult.ok(PullRequestView.builder().url(PR_URL)
                .state(PullRequestView.State.OPEN).title("Title").body("Body").author("other").baseBranch("main")
                .headBranch("feature").headSha("abc123").headWritable(true).changedPaths(changed)
                .changedPathsComplete(true).build()));
        expect(provider.credentialIdentity("github"))
                .andReturn(Optional.of(new CredentialIdentity("github", "operator", null)));
        expect(provider.readPullRequestDiffs(eq(PR_URL), eq("abc123"), anyObject()))
                .andReturn(ProviderReadResult.ok(diffs)).anyTimes();
        replay(provider);
        var request = SourceRequest.builder().reference("7")
                .own(new Repository("github.com", "plan-marshall", "pm-mcp-core", null)).grants(GrantCheckPort.none())
                .provider(provider).validation(IngestionDoubles.validator()).build();
        in(workspace, write -> assertInstanceOf(StoreOutcome.Stored.class,
                StartSources.storePullRequest(write, entries, ENTRY, request, NOW), "the pull request should store"));
    }

    /** Releases the stored source and creates the plan from the entry, as the start does. */
    private void createPlan(Verdict verdict) {
        in(workspace, write -> entries.replaceSources(write, ENTRY, entries.readSources(ENTRY).orElseThrow()
                .withVerdict(PULL_REQUEST, verdict, verdict == Verdict.ACCEPTED ? "seen" : null)));
        try (var lock = new TestLocks().openTransaction()) {
            lock.acquire(workspace.lockKey());
            lock.acquire(plan.lockKey());
            var fromEntry = ScopeTransaction.open(lock, workspace, audit, CLOCK);
            var target = ScopeTransaction.open(lock, plan, audit, CLOCK);
            var creation = new PendingEntryCreation(workspace);
            creation.move(fromEntry, target, ENTRY, NOW);
            new WorkflowStatusStore(plan).write(target, status("phase-1-init", null));
            target.commit();
            fromEntry.commit();
            creation.finish(ENTRY);
        }
    }

    private static WorkflowStatus status(String phase, @Nullable PlanOutcome outcome) {
        return WorkflowStatus.builder().scopeType(JournalScopeType.PLAN).scopeId(PLAN).phase(phase).state("init.ready")
                .callStack(List.of()).policyCounters(Map.of()).waiverRequests(List.of())
                .retryCounters(RetryCounters.empty()).activeJobs(Map.of()).activeTasks(Map.of()).outcome(outcome)
                .createdAt(NOW).phaseEnteredAt(NOW).updatedAt(NOW).retained(Map.of()).build();
    }

    /** A plan from the pull request whose shown diff the operator accepted. */
    private void acceptedPlan() {
        storePullRequest(List.of(WORKFLOW), Map.of(WORKFLOW, shown));
        createPlan(Verdict.ACCEPTED);
    }

    private void archivePlan() {
        in(plan, write -> new WorkflowStatusStore(plan).update(write,
                _ -> status("completed", PlanOutcome.HANDED_BACK)));
        try (var lock = new TestLocks().openTransaction()) {
            lock.acquire(plan.lockKey());
            assertInstanceOf(PlanArchive.Archived.class, PlanArchive.archive(lock, store, PLAN),
                    "the ended plan should be archived");
        }
    }

    private List<Flag> recheck(String diff) {
        return screening.recheck(PLAN, PULL_REQUEST, CHANGE, Map.of(WORKFLOW, diff));
    }

    private static List<Flag> flagged(String diff) {
        return List.of(new Flag(Reason.PROTECTED_PATH, WORKFLOW, diff));
    }

    private Outcome accept(FlaggedChanges changes) {
        return screening.accept(PLAN, PULL_REQUEST, changes, changes.digest(), reason, OPERATOR);
    }

    private List<AuditEvent> acceptances() {
        return audited.getValues().stream().filter(event -> "screen_accepted".equals(event.event())).toList();
    }

    /** What is done to a store of the plan outside a transaction. */
    enum Break {
        EDITED, GONE;

        void apply(Path file) throws IOException {
            if (this == GONE) {
                Files.delete(file);
            } else {
                Files.writeString(file, Files.readString(file) + " ");
            }
        }
    }

    @Nested
    @DisplayName("compares a head with what the plan holds")
    class Recheck {

        @ParameterizedTest(name = "archived: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("passes the accepted diff and flags another one, whether the plan is live or archived")
        void acceptedAndOtherDiff(boolean archived) {
            acceptedPlan();
            if (archived) {
                archivePlan();
            }

            assertAll("the heads",
                    () -> assertFalse(Files.exists(entries.sourcesDirectory(ENTRY)), "the entry should be gone"),
                    () -> assertEquals(List.of(), recheck(shown), "the accepted diff should pass"),
                    () -> assertEquals(flagged(later), recheck(later), "another diff should be flagged"),
                    () -> assertEquals(1, screening.recheck(PLAN, PULL_REQUEST, CHANGE, Map.of()).size(),
                            "a file without a diff should be flagged"),
                    () -> assertEquals(flagged(shown), screening.recheck(PLAN, "pr_8", CHANGE,
                            Map.of(WORKFLOW, shown)), "another source has no acceptance here"));
        }

        @Test
        @DisplayName("flags everything for a plan that is not there and for one without sources")
        void planWithoutTheRecord() {
            var absent = screening.recheck(ABSENT_PLAN, PULL_REQUEST, CHANGE, Map.of(WORKFLOW, shown));
            in(plan, write -> new WorkflowStatusStore(plan).write(write, status("phase-1-init", null)));

            assertAll("nothing is accepted",
                    () -> assertEquals(flagged(shown), absent, "an absent plan accepts nothing"),
                    () -> assertEquals(flagged(shown), recheck(shown), "a plan without sources accepts nothing"));
        }

        @Test
        @DisplayName("flags the first protected file of a pull request that was clean at the creation")
        void cleanSource() {
            storePullRequest(List.of("src/A.java"), Map.of());
            createPlan(Verdict.CLEAN);

            assertEquals(flagged(shown), recheck(shown), "a later protected file should be flagged");
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Break.class)
        @DisplayName("releases nothing by a manifest that is gone or fails its digest")
        void brokenManifest(Break broken) throws Exception {
            acceptedPlan();
            broken.apply(plan.resolve("sources/sources.json"));

            assertAll("the broken manifest",
                    () -> assertEquals(flagged(shown), recheck(shown), "the accepted diff should be flagged"),
                    () -> assertEquals(Outcome.PLAN_CHANGED, accept(new FlaggedChanges("def456", flagged(later))),
                            "no word should be added to it"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Break.class)
        @DisplayName("releases nothing by a file of the shown changes that is gone or fails its digest")
        void brokenChanges(Break broken) throws Exception {
            acceptedPlan();
            assertEquals(Outcome.ACCEPTED, accept(new FlaggedChanges("def456", flagged(later))),
                    "the later diff should be accepted");
            try (var files = Files.walk(plan.resolve("sources"))) {
                broken.apply(files.filter(file -> file.endsWith("flagged-changes.json")).findFirst().orElseThrow());
            }

            assertAll("the broken file",
                    () -> assertEquals(flagged(shown), recheck(shown), "the first diff should be flagged"),
                    () -> assertEquals(flagged(later), recheck(later), "the later diff should be flagged"),
                    () -> assertEquals(Outcome.PLAN_CHANGED, accept(new FlaggedChanges("def457", flagged("+x"))),
                            "no word should be added to it"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Break.class)
        @DisplayName("releases nothing by later acceptances that are gone or fail their digest")
        void brokenLaterAcceptances(Break broken) throws Exception {
            acceptedPlan();
            assertEquals(Outcome.ACCEPTED, accept(new FlaggedChanges("def456", flagged(later))),
                    "the later diff should be accepted");
            broken.apply(plan.resolve("accepted-changes.json"));

            assertAll("the broken store",
                    () -> assertEquals(flagged(shown), recheck(shown), "the first diff should be flagged"),
                    () -> assertEquals(flagged(later), recheck(later), "the later diff should be flagged"));
        }
    }

    @Nested
    @DisplayName("releases nothing by a plan it cannot judge")
    class NotJudged {

        @Test
        @DisplayName("a store with its digest that is no such document flags everything and takes no word")
        void unreadableStore() {
            acceptedPlan();
            in(plan, write -> write.replace("accepted-changes.json", "{}".getBytes(StandardCharsets.UTF_8)));
            var changes = new FlaggedChanges("def456", flagged(later));

            assertAll("the unreadable store",
                    () -> assertEquals(flagged(shown), recheck(shown), "the accepted diff should be flagged"),
                    () -> assertThrows(StoreRefusal.class, () -> accept(changes), "the word should be refused"),
                    () -> assertEquals(List.of(), acceptances(), "nothing should be audited"));
        }

        @Test
        @DisplayName("a pull request nobody released takes no word on a later head")
        void unreleasedSource() {
            storePullRequest(List.of(WORKFLOW), Map.of(WORKFLOW, shown));
            createPlan(Verdict.SUSPICIOUS);

            assertAll("the source that was never released",
                    () -> assertEquals(flagged(shown), recheck(shown), "the shown diff was accepted by nobody"),
                    () -> assertEquals(Outcome.UNKNOWN_SOURCE, accept(new FlaggedChanges("def456", flagged(later))),
                            "the plan has no released source of the id"));
        }

        @Test
        @DisplayName("a plan directory without a status takes no word")
        void withoutAStatus() {
            assertEquals(Outcome.PLAN_CHANGED, accept(new FlaggedChanges("def456", flagged(later))),
                    "nothing says what the plan is");
        }
    }

    @Nested
    @DisplayName("takes the operator's word on a later head")
    class Accept {

        @Test
        @DisplayName("the later diff passes from then on beside the first one, also in the archive")
        void laterDiffPasses() {
            acceptedPlan();
            var before = recheck(later);
            var changes = new FlaggedChanges("def456", before);

            var outcome = accept(changes);

            var after = recheck(later);
            var first = recheck(shown);
            var third = recheck("+third");
            archivePlan();
            assertAll("the later head",
                    () -> assertEquals(flagged(later), before, "the later diff should wait"),
                    () -> assertEquals(Outcome.ACCEPTED, outcome, "the word should be taken"),
                    () -> assertEquals(List.of(), after, "the accepted later diff should pass"),
                    () -> assertEquals(List.of(), first, "the first diff should still pass"),
                    () -> assertEquals(flagged("+third"), third, "a third diff should wait again"),
                    () -> assertEquals(List.of(), recheck(later), "the archived plan should keep the word"));
        }

        @Test
        @DisplayName("audits the word once with the plan, the head, the digest of the shown diffs and the reason")
        void audited() {
            acceptedPlan();
            var changes = new FlaggedChanges("def456", flagged(later));

            accept(changes);
            var again = accept(changes);

            var events = acceptances();
            var details = new HashMap<>(events.getFirst().details());
            details.remove("transaction_id");
            assertAll("the record",
                    () -> assertEquals(Outcome.ALREADY_ACCEPTED, again, "a repeated word should change nothing"),
                    () -> assertEquals(1, events.size(), "one acceptance should be audited"),
                    () -> assertEquals(Map.of("plan_id", PLAN, "source_id", PULL_REQUEST, "head_sha", "def456",
                            "sha256", changes.digest(), "verdict", "suspicious", "reason", reason, "channel", "cli",
                            "os_principal", "operator"), details, "the record should name what was accepted"));
        }

        @Test
        @DisplayName("refuses the digest of other changes than the shown ones and audits nothing")
        void otherDigest() {
            acceptedPlan();
            var seen = new FlaggedChanges("def456", flagged(later));
            var current = new FlaggedChanges("def456", flagged("+third"));

            var outcome = screening.accept(PLAN, PULL_REQUEST, current, seen.digest(), reason, OPERATOR);

            assertAll("the refused word",
                    () -> assertEquals(Outcome.NOT_SHOWN, outcome, "the unseen diff should not be accepted"),
                    () -> assertEquals(flagged("+third"), recheck("+third"), "the unseen diff should wait"),
                    () -> assertFalse(Files.exists(plan.resolve("accepted-changes.json")), "nothing should be written"),
                    () -> assertEquals(List.of(), acceptances(), "nothing should be audited"));
        }

        @Test
        @DisplayName("covers no file without a diff and no cut list, beside one that has its diff")
        void withoutADiff() {
            acceptedPlan();
            var change = new PullRequestChange(List.of(WORKFLOW, SECOND_WORKFLOW), false, null);
            var diffs = Map.of(WORKFLOW, later);
            var waiting = screening.recheck(PLAN, PULL_REQUEST, change, diffs);
            var uncovered = List.of(new Flag(Reason.CHANGED_FILES_INCOMPLETE, null, null),
                    new Flag(Reason.PROTECTED_PATH, SECOND_WORKFLOW, null));

            var nothing = accept(new FlaggedChanges("def456", uncovered));
            var taken = accept(new FlaggedChanges("def456", waiting));

            assertAll("the uncovered flags",
                    () -> assertEquals(3, waiting.size(), "all three should wait before"),
                    () -> assertEquals(Outcome.NOTHING_TO_ACCEPT, nothing, "no diff means nothing to accept"),
                    () -> assertEquals(Outcome.ACCEPTED, taken, "the shown diff should be accepted"),
                    () -> assertEquals(Set.copyOf(uncovered), Set.copyOf(screening.recheck(PLAN, PULL_REQUEST, change,
                            diffs)), "the two without a diff should wait on"));
        }

        @Test
        @DisplayName("takes a word on a pull request that was clean at the creation")
        void cleanSource() {
            storePullRequest(List.of("src/A.java"), Map.of());
            createPlan(Verdict.CLEAN);

            var outcome = accept(new FlaggedChanges("def456", recheck(later)));

            assertAll("the clean source",
                    () -> assertEquals(Outcome.ACCEPTED, outcome, "the word should be taken"),
                    () -> assertEquals(List.of(), recheck(later), "the accepted diff should pass"));
        }

        @Test
        @DisplayName("takes no word for a plan that is not live or for a source the plan does not hold")
        void nothingToAddTo() {
            var changes = new FlaggedChanges("def456", flagged(later));
            var absent = screening.accept(ABSENT_PLAN, PULL_REQUEST, changes, changes.digest(), reason, OPERATOR);
            acceptedPlan();
            var unknown = screening.accept(PLAN, "pr_8", changes, changes.digest(), reason, OPERATOR);
            archivePlan();

            assertAll("the refused words",
                    () -> assertEquals(Outcome.NOT_LIVE, absent, "an absent plan takes no word"),
                    () -> assertEquals(Outcome.UNKNOWN_SOURCE, unknown, "an unknown source takes no word"),
                    () -> assertEquals(Outcome.NOT_LIVE, accept(changes), "an archived plan takes no word"),
                    () -> assertEquals(List.of(), acceptances(), "nothing should be audited"));
        }

        @Test
        @DisplayName("refuses a reason outside its bounds and a device on the terminal channel")
        void malformedWord() {
            acceptedPlan();
            var changes = new FlaggedChanges("def456", flagged(later));
            var digest = changes.digest();
            var tooLong = "x".repeat(SourceManifest.MAX_VERDICT_REASON + 1);
            var device = new ActingOperator("cli", "dev-0123456789ab", "operator");

            assertAll("the malformed words",
                    () -> assertThrows(IllegalArgumentException.class, () -> screening.accept(PLAN, PULL_REQUEST,
                            changes, digest, " ", OPERATOR), "a blank reason should be refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> screening.accept(PLAN, PULL_REQUEST,
                            changes, digest, tooLong, OPERATOR), "a reason over the bound should be refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> screening.accept(PLAN, PULL_REQUEST,
                            changes, digest, reason, device), "a device on the terminal is refused"),
                    () -> assertEquals(flagged(later), recheck(later), "the later diff should wait"));
        }
    }
}
