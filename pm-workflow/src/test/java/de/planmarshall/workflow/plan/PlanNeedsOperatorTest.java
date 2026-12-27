/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.NeedsOperator;
import de.planmarshall.core.service.NeedsOperator.ScopeType;
import de.planmarshall.core.service.NeedsOperatorSource.Entry;
import de.planmarshall.core.service.NeedsOperatorSource.Kind;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.QuestionChannel;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.QuestionRecordCodec;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WaiverRequest;
import de.planmarshall.core.store.WaiverRequestOutcome;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The plan's {@code needs_operator} source: open questions, open waiver requests, operator waits and setup questions
 * contribute one item each; answered or closed ones contribute nothing.
 */
@EnableGeneratorController
@DisplayName("Plan needs operator source")
class PlanNeedsOperatorTest {

    private static final Instant AT = Instant.parse("2026-10-29T08:00:00Z");
    private static final String SCOPE = "/api/v1/plans/plan-fixture";
    private static final String WORKSPACE = "/api/v1/projects/project-fixture/workspace";

    private static String newPlanId() {
        return "plan-" + WorkflowGenerators.identifiers(4, 12).next().toLowerCase(Locale.ROOT);
    }

    private static String newProjectId() {
        return "project-" + WorkflowGenerators.identifiers(4, 12).next().toLowerCase(Locale.ROOT);
    }

    private static String newQuestionId(Set<String> used) {
        String id;
        do {
            id = "Q-" + Generators.integers(100, 999_999).next();
        } while (!used.add(id));
        return id;
    }

    private static String newWaiverId() {
        return "WR-" + Generators.integers(1000, 999_999).next();
    }

    private static QuestionRecord asked(String questionId, QuestionRecord.QuestionClass questionClass) {
        return asked(questionId, questionClass, AT);
    }

    private static QuestionRecord asked(String questionId, QuestionRecord.QuestionClass questionClass, Instant at) {
        return QuestionRecord.builder().event(QuestionEvent.ASKED).questionId(questionId)
                .questionClass(questionClass).origin(QuestionRecord.Origin.SERVER).sourceEntity("state")
                .questionSet(questionId).revision(1)
                .decision(new QuestionRecord.Decision("Title", "Header", "", List.of(),
                        QuestionRecord.Reversibility.REVERSIBLE))
                .envelope("{}").at(at).build();
    }

    private static QuestionRecord delivered(String questionId) {
        return delivered(questionId, 1, AT);
    }

    private static QuestionRecord delivered(String questionId, int revision, Instant at) {
        return QuestionRecord.builder().event(QuestionEvent.DELIVERED).questionId(questionId).revision(revision)
                .at(at).build();
    }

    private static QuestionRecord revised(String questionId, int revision, Instant at) {
        return QuestionRecord.builder().event(QuestionEvent.REVISED).questionId(questionId).revision(revision)
                .envelope("{}").at(at).build();
    }

    private static QuestionRecord answered(String questionId) {
        return QuestionRecord.builder().event(QuestionEvent.ANSWERED).questionId(questionId).revision(1)
                .decisionId("D-0001")
                .answer(new QuestionRecord.Answer(QuestionRecord.AnswerKind.CHOSEN, List.of("yes"), null, null, null,
                        null, false, null))
                .channel(QuestionChannel.CLI).at(AT).build();
    }

    private static WaiverRequest waiver(String requestId, WaiverRequestOutcome outcome) {
        return WaiverRequest.builder().requestId(requestId).gate("gate").rationale("rationale")
                .requestedAt(AT).outcome(outcome).build();
    }

    private static PlanNeedsOperator.Records records(List<QuestionRecord> plan, List<WaiverRequest> waivers,
            List<QuestionRecord> workspace) {
        PlanNeedsOperator.Records records = createMock(PlanNeedsOperator.Records.class);
        expect(records.scopePath()).andReturn(SCOPE).anyTimes();
        expect(records.workspacePath()).andReturn(WORKSPACE).anyTimes();
        expect(records.planQuestions()).andReturn(plan).once();
        expect(records.status()).andReturn(Optional.of(status("plan-fixture", waivers, null))).once();
        expect(records.workspaceQuestions()).andReturn(workspace).once();
        replay(records);
        return records;
    }

    @Test
    @DisplayName("open decision, waiver request, operator wait and setup each yield one item")
    void openItemsYieldOneItemEach() {
        var records = records(
                List.of(asked("Q-001", QuestionRecord.QuestionClass.TASK), delivered("Q-001"),
                        asked("Q-002", QuestionRecord.QuestionClass.ASK)),
                List.of(waiver("WR-0001", null)),
                List.of(asked("Q-003", QuestionRecord.QuestionClass.SETUP)));
        var source = new PlanNeedsOperator("plan-fixture", records);

        var entries = source.contributions();

        assertAll(
                () -> assertEquals(List.of(Kind.DECISION, Kind.WAIVER_REQUEST, Kind.OPERATOR_WAIT, Kind.SETUP),
                        entries.stream().map(Entry::kind).toList(), "the four kinds are in closed order"),
                () -> assertEquals(List.of(1L, 1L, 1L, 1L), entries.stream().map(Entry::count).toList(),
                        "each open item contributes one item"),
                () -> assertEquals(SCOPE + "/decisions/Q-001", entries.get(0).address(),
                        "the decision address names the first open question"),
                () -> assertEquals(SCOPE + "/waiver-requests/WR-0001", entries.get(1).address(),
                        "the waiver address names the first pending request"),
                () -> assertEquals(SCOPE + "/operator-waits/Q-002", entries.get(2).address(),
                        "the operator wait address names the open ask question"),
                () -> assertEquals(WORKSPACE + "/setup/Q-003", entries.get(3).address(),
                        "the setup address names the workspace setup question"));
        verify(records);
    }

    @Test
    @DisplayName("each kind waits since its oldest open item was delivered, asked or filed")
    void eachKindWaitsSinceItsOldestItem() {
        var early = AT.minusSeconds(60);
        var records = records(
                List.of(asked("Q-000", QuestionRecord.QuestionClass.TASK, early.minusSeconds(60)), answered("Q-000"),
                        asked("Q-001", QuestionRecord.QuestionClass.TASK), delivered("Q-001"),
                        asked("Q-004", QuestionRecord.QuestionClass.TASK, early), delivered("Q-004", 1, early),
                        asked("Q-002", QuestionRecord.QuestionClass.ASK, early)),
                List.of(WaiverRequest.builder().requestId("WR-0001").gate("gate").rationale("rationale")
                        .requestedAt(early).build()),
                List.of(asked("Q-003", QuestionRecord.QuestionClass.SETUP, AT.plusSeconds(60))));

        var entries = new PlanNeedsOperator("plan-fixture", records).contributions();

        assertEquals(List.of(early, early, early, AT.plusSeconds(60)), entries.stream().map(Entry::since).toList(),
                "an answered question is no longer the oldest item");
    }

    @Test
    @DisplayName("a question whose asked line the log does not hold has no instant")
    void aQuestionWithoutItsAskedLineCannotTell() {
        var delivered = QuestionRecord.builder().event(QuestionEvent.DELIVERED).questionId("Q-002").revision(1).at(AT)
                .build();
        var records = records(List.of(asked("Q-001", QuestionRecord.QuestionClass.TASK), delivered("Q-001"),
                delivered), List.of(), List.of());

        var entries = new PlanNeedsOperator("plan-fixture", records).contributions();

        assertAll("the decisions",
                () -> assertEquals(2L, entries.getFirst().count(), "both open questions are counted"),
                () -> assertTrue(entries.getFirst().waitsSince().isEmpty(), "the oldest may be the untold one"));
    }

    @Test
    @DisplayName("storeRecords reads the plan and workspace question logs and the waiver status")
    void storeRecordsReadsStores(@TempDir Path base) throws Exception {
        var projectId = "project-fixture";
        var planId = "plan-fixture";
        var planScope = JournalScope.plan(base, projectId, planId);
        var workspaceScope = JournalScope.workspace(base, projectId);
        writeLines(planScope.resolve("questions.jsonl"), List.of(asked("Q-001", QuestionRecord.QuestionClass.TASK), delivered("Q-001")));
        writeLines(workspaceScope.resolve("workspace/questions.jsonl"),
                List.of(asked("Q-003", QuestionRecord.QuestionClass.SETUP)));
        writeStatus(planScope, planId, List.of(waiver("WR-0001", null)), null);

        var records = PlanNeedsOperator.storeRecords(planScope, workspaceScope);
        var entries = new PlanNeedsOperator(planId, records).contributions();

        assertAll(
                () -> assertEquals(SCOPE, records.scopePath(), "the scope path names the plan"),
                () -> assertEquals(WORKSPACE, records.workspacePath(), "the workspace path names the workspace"),
                () -> assertEquals(List.of(Kind.DECISION, Kind.WAIVER_REQUEST, Kind.SETUP),
                        entries.stream().map(Entry::kind).toList(),
                        "the stores yield the three open kinds"),
                () -> assertEquals(1L, entries.getLast().count(), "the workspace setup is counted once"),
                () -> assertEquals(WORKSPACE + "/setup/Q-003", entries.getLast().address(),
                        "the setup address names the workspace question"));
    }

    @Test
    @DisplayName("two real plan sources sharing one workspace log count the setup once")
    void twoPlanSourcesShareOneWorkspaceSetup(@TempDir Path base) throws Exception {
        var workspaceScope = JournalScope.workspace(base, "project-fixture");
        writeLines(workspaceScope.resolve("workspace/questions.jsonl"),
                List.of(asked("Q-003", QuestionRecord.QuestionClass.SETUP)));
        var firstPlanId = newPlanId();
        var secondPlanId = newPlanId();
        while (secondPlanId.equals(firstPlanId)) {
            secondPlanId = newPlanId();
        }
        var first = new PlanNeedsOperator(firstPlanId,
                PlanNeedsOperator.storeRecords(JournalScope.plan(base, "project-fixture", firstPlanId),
                        workspaceScope));
        var second = new PlanNeedsOperator(secondPlanId,
                PlanNeedsOperator.storeRecords(JournalScope.plan(base, "project-fixture", secondPlanId),
                        workspaceScope));

        var summary = NeedsOperator.summarize(ScopeType.PROJECT, List.of(first, second));

        assertAll("the shared workspace setup is counted once",
                () -> assertEquals(1L, summary.entries().getFirst().count(),
                        "the workspace setup is not multiplied by plan count"),
                () -> assertEquals(WORKSPACE + "/setup/Q-003", summary.entries().getFirst().address(),
                        "both plan sources name the workspace setup address"));
    }

    @Test
    @DisplayName("a refused question line makes the store read fail")
    void refusedLineFailsRead(@TempDir Path base) throws Exception {
        var planScope = JournalScope.plan(base, "project-fixture", "plan-fixture");
        var workspaceScope = JournalScope.workspace(base, "project-fixture");
        var file = planScope.resolve("questions.jsonl");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "not-json\n");
        var records = PlanNeedsOperator.storeRecords(planScope, workspaceScope);

        assertThrows(UncheckedIOException.class, records::planQuestions, "a refused line fails the read");
    }

    @Test
    @DisplayName("two plans with one own setup each and one shared workspace setup count as three")
    void twoPlansWithOwnAndSharedSetupReportThree(@TempDir Path base) throws Exception {
        var projectId = "project-fixture";
        var questionIds = new LinkedHashSet<String>();
        var firstPlanId = newPlanId();
        var secondPlanId = newPlanId();
        while (secondPlanId.equals(firstPlanId)) {
            secondPlanId = newPlanId();
        }
        var firstOwnId = newQuestionId(questionIds);
        var secondOwnId = newQuestionId(questionIds);
        var workspaceId = newQuestionId(questionIds);
        var workspaceScope = JournalScope.workspace(base, projectId);
        writeLines(workspaceScope.resolve("workspace/questions.jsonl"),
                List.of(asked(workspaceId, QuestionRecord.QuestionClass.SETUP)));
        writeLines(JournalScope.plan(base, projectId, firstPlanId).resolve("questions.jsonl"),
                List.of(asked(firstOwnId, QuestionRecord.QuestionClass.SETUP)));
        writeLines(JournalScope.plan(base, projectId, secondPlanId).resolve("questions.jsonl"),
                List.of(asked(secondOwnId, QuestionRecord.QuestionClass.SETUP)));
        var first = new PlanNeedsOperator(firstPlanId,
                PlanNeedsOperator.storeRecords(JournalScope.plan(base, projectId, firstPlanId), workspaceScope));
        var second = new PlanNeedsOperator(secondPlanId,
                PlanNeedsOperator.storeRecords(JournalScope.plan(base, projectId, secondPlanId), workspaceScope));

        var summary = NeedsOperator.summarize(ScopeType.PROJECT, List.of(first, second));

        assertAll("each plan reports its own setup and the workspace setup once",
                () -> assertEquals(List.of(1L, 1L), first.contributions().stream().map(Entry::count).toList(),
                        "the source reports its own and the workspace setup"),
                () -> assertEquals(List.of("/api/v1/plans/" + firstPlanId + "/setup/" + firstOwnId,
                                WORKSPACE + "/setup/" + workspaceId),
                        first.contributions().stream().map(Entry::address).toList(),
                        "the setups keep their own and the workspace address"),
                () -> assertEquals(3L, summary.entries().getFirst().count(),
                        "the project counts the shared workspace setup once"));
    }

    @Test
    @DisplayName("one plan with one own setup and the shared workspace setup counts as two")
    void onePlanWithOwnAndSharedSetupReportsTwo(@TempDir Path base) throws Exception {
        var projectId = "project-fixture";
        var questionIds = new LinkedHashSet<String>();
        var planId = newPlanId();
        var ownId = newQuestionId(questionIds);
        var workspaceId = newQuestionId(questionIds);
        var workspaceScope = JournalScope.workspace(base, projectId);
        writeLines(workspaceScope.resolve("workspace/questions.jsonl"),
                List.of(asked(workspaceId, QuestionRecord.QuestionClass.SETUP)));
        writeLines(JournalScope.plan(base, projectId, planId).resolve("questions.jsonl"),
                List.of(asked(ownId, QuestionRecord.QuestionClass.SETUP)));
        var source = new PlanNeedsOperator(planId,
                PlanNeedsOperator.storeRecords(JournalScope.plan(base, projectId, planId), workspaceScope));

        var summary = NeedsOperator.summarize(ScopeType.PROJECT, List.of(source));

        assertAll("one plan counts its own setup and the workspace setup",
                () -> assertEquals(2L, summary.entries().getFirst().count(),
                        "the plan counts its own setup and the workspace setup"),
                () -> assertEquals(Kind.SETUP, summary.entries().getFirst().kind(),
                        "the entry is the setup kind"));
    }

    @Test
    @DisplayName("a project with only the workspace setup counts as one")
    void workspaceSetupOnlyReportsOne(@TempDir Path base) throws Exception {
        var projectId = "project-fixture";
        var questionId = newQuestionId(new LinkedHashSet<>());
        var workspaceScope = JournalScope.workspace(base, projectId);
        writeLines(workspaceScope.resolve("workspace/questions.jsonl"),
                List.of(asked(questionId, QuestionRecord.QuestionClass.SETUP)));
        var planId = newPlanId();
        var first = new PlanNeedsOperator(planId,
                PlanNeedsOperator.storeRecords(JournalScope.plan(base, projectId, planId), workspaceScope));

        var summary = NeedsOperator.summarize(ScopeType.PROJECT, List.of(first));

        assertAll("only the workspace setup is counted once",
                () -> assertEquals(1L, summary.entries().getFirst().count(),
                        "the workspace setup is counted once"),
                () -> assertEquals(WORKSPACE + "/setup/" + questionId, summary.entries().getFirst().address(),
                        "the entry addresses the workspace setup"));
    }

    @Test
    @DisplayName("a paused plan contributes its open items as a running plan does")
    void pausedPlanContributesLikeRunning(@TempDir Path base) throws Exception {
        var projectId = newProjectId();
        var planId = newPlanId();
        var questionIds = new LinkedHashSet<String>();
        var decisionId = newQuestionId(questionIds);
        var waitId = newQuestionId(questionIds);
        var planScope = JournalScope.plan(base, projectId, planId);
        var workspaceScope = JournalScope.workspace(base, projectId);
        writeLines(planScope.resolve("questions.jsonl"),
                List.of(asked(decisionId, QuestionRecord.QuestionClass.TASK), delivered(decisionId),
                        asked(waitId, QuestionRecord.QuestionClass.ASK)));
        var waivers = List.of(waiver(newWaiverId(), null));
        writeStatus(planScope, planId, waivers, pausedRecord());
        var paused = new PlanNeedsOperator(planId, PlanNeedsOperator.storeRecords(planScope, workspaceScope));

        var pausedEntries = paused.contributions();

        writeStatus(planScope, planId, waivers, null);
        var running = new PlanNeedsOperator(planId, PlanNeedsOperator.storeRecords(planScope, workspaceScope));
        var runningEntries = running.contributions();

        assertAll("a paused plan contributes its open items as a running plan does",
                () -> assertEquals(List.of(Kind.DECISION, Kind.WAIVER_REQUEST, Kind.OPERATOR_WAIT),
                        kinds(pausedEntries), "the paused plan contributes its open kinds"),
                () -> assertEquals(1L, count(pausedEntries, Kind.DECISION),
                        "the paused plan counts one open decision"),
                () -> assertEquals(kinds(runningEntries), kinds(pausedEntries),
                        "paused and running plans contribute the same kinds"),
                () -> assertEquals(runningEntries, pausedEntries,
                        "paused and running plans contribute the same entries"));
    }

    @Test
    @DisplayName("a project whose only plan is paused counts its open workspace setup")
    void pausedPlanProjectReportsWorkspaceSetup(@TempDir Path base) throws Exception {
        var projectId = newProjectId();
        var planId = newPlanId();
        var workspaceId = newQuestionId(new LinkedHashSet<>());
        var planScope = JournalScope.plan(base, projectId, planId);
        var workspaceScope = JournalScope.workspace(base, projectId);
        writeLines(workspaceScope.resolve("workspace/questions.jsonl"),
                List.of(asked(workspaceId, QuestionRecord.QuestionClass.SETUP)));
        writeStatus(planScope, planId, List.of(), pausedRecord());
        var source = new PlanNeedsOperator(planId, PlanNeedsOperator.storeRecords(planScope, workspaceScope));

        var summary = NeedsOperator.summarize(ScopeType.PROJECT, List.of(source));

        assertAll("the paused plan carries the workspace setup to the project",
                () -> assertEquals(1L, summary.entries().getFirst().count(),
                        "the project counts the workspace setup once"),
                () -> assertEquals(Kind.SETUP, summary.entries().getFirst().kind(),
                        "the project entry is the setup kind"),
                () -> assertEquals("/api/v1/projects/" + projectId + "/workspace/setup/" + workspaceId,
                        summary.entries().getFirst().address(), "the project entry addresses the workspace setup"));
    }

    @Test
    @DisplayName("a plan whose activity is PAUSING contributes as a running plan does")
    void pausingPlanContributesLikeRunning(@TempDir Path base) throws Exception {
        var projectId = newProjectId();
        var planId = newPlanId();
        var questionId = newQuestionId(new LinkedHashSet<>());
        var planScope = JournalScope.plan(base, projectId, planId);
        var workspaceScope = JournalScope.workspace(base, projectId);
        writeLines(planScope.resolve("questions.jsonl"),
                List.of(asked(questionId, QuestionRecord.QuestionClass.TASK), delivered(questionId)));
        writeStatus(planScope, planId, List.of(),
                PlanPauseRecord.builder().point(PlanPauseRecord.AFTER_TASK).requestedAt(AT)
                        .channel(PlanPauseRecord.CLI).build());
        var pausing = new PlanNeedsOperator(planId, PlanNeedsOperator.storeRecords(planScope, workspaceScope));

        var entries = pausing.contributions();

        assertAll("a pausing plan contributes its open decision",
                () -> assertEquals(List.of(Kind.DECISION), kinds(entries),
                        "the pausing plan contributes its decision kind"),
                () -> assertEquals(1L, count(entries, Kind.DECISION),
                        "the pausing plan counts its open decision"));
    }

    @Test
    @DisplayName("contributions reads the status document once per call, counted at the Records status seam")
    void contributionsReadStatusOncePerCall() {
        var projectId = newProjectId();
        var planId = newPlanId();
        var questionId = newQuestionId(new LinkedHashSet<>());
        var waiverId = newWaiverId();
        var scopePath = "/api/v1/plans/" + planId;
        var workspacePath = "/api/v1/projects/" + projectId + "/workspace";
        var status = Optional.of(status(planId, List.of(waiver(waiverId, null)), pausedRecord()));
        var statusReads = new AtomicInteger();
        PlanNeedsOperator.Records records = createMock(PlanNeedsOperator.Records.class);
        expect(records.scopePath()).andReturn(scopePath).anyTimes();
        expect(records.workspacePath()).andReturn(workspacePath).anyTimes();
        expect(records.planQuestions())
                .andReturn(List.of(asked(questionId, QuestionRecord.QuestionClass.TASK), delivered(questionId))).times(2);
        // status() is the only member of the seam that reads the status document, so each call is one read of it.
        expect(records.status()).andAnswer(() -> {
            statusReads.incrementAndGet();
            return status;
        }).anyTimes();
        expect(records.workspaceQuestions()).andReturn(List.of()).times(2);
        replay(records);
        var source = new PlanNeedsOperator(planId, records);

        var entries = source.contributions();
        var readsAfterFirstCall = statusReads.get();
        var repeated = source.contributions();

        assertAll("the status document is read once per contributions call",
                () -> assertEquals(1, readsAfterFirstCall, "one call reads the status document once"),
                () -> assertEquals(2, statusReads.get(), "a second call adds exactly one status read"),
                () -> assertEquals(List.of(Kind.DECISION, Kind.WAIVER_REQUEST), kinds(entries),
                        "the call contributes from the single status read"),
                () -> assertEquals(entries, repeated, "a repeated call contributes the same entries"));
        verify(records);
    }

    @Test
    @DisplayName("a plan with an absent status contributes as a running plan does")
    void absentStatusContributesAsRunning(@TempDir Path base) throws Exception {
        var projectId = newProjectId();
        var planId = newPlanId();
        var questionId = newQuestionId(new LinkedHashSet<>());
        var planScope = JournalScope.plan(base, projectId, planId);
        var workspaceScope = JournalScope.workspace(base, projectId);
        writeLines(planScope.resolve("questions.jsonl"),
                List.of(asked(questionId, QuestionRecord.QuestionClass.TASK), delivered(questionId)));
        var source = new PlanNeedsOperator(planId, PlanNeedsOperator.storeRecords(planScope, workspaceScope));

        var entries = source.contributions();

        assertAll("an absent status leaves the plan's open items intact",
                () -> assertEquals(List.of(Kind.DECISION), kinds(entries),
                        "an absent status still contributes the decision"),
                () -> assertEquals(1L, count(entries, Kind.DECISION),
                        "an absent status keeps one open decision"));
    }

    @Test
    @DisplayName("a plan with an unreadable status is reported unavailable by the composer")
    void unreadableStatusIsReportedUnavailable(@TempDir Path base) throws Exception {
        var projectId = newProjectId();
        var planId = newPlanId();
        var planScope = JournalScope.plan(base, projectId, planId);
        var workspaceScope = JournalScope.workspace(base, projectId);
        var statusFile = planScope.resolve("mcp/status.json");
        Files.createDirectories(statusFile.getParent());
        Files.writeString(statusFile, "not-json\n");
        var source = new PlanNeedsOperator(planId, PlanNeedsOperator.storeRecords(planScope, workspaceScope));

        var summary = NeedsOperator.summarize(ScopeType.PLAN, List.of(source));

        assertAll("an unreadable status marks the plan's kinds unavailable",
                () -> assertTrue(summary.entries().isEmpty(), "an unreadable status contributes no entries"),
                () -> assertEquals(source.ownedKinds(), summary.unavailableKinds(),
                        "every owned kind is reported unavailable"));
    }

    private static PlanPauseRecord pausedRecord() {
        return PlanPauseRecord.builder().point(PlanPauseRecord.NOW).requestedAt(AT).reachedAt(AT)
                .channel(PlanPauseRecord.CLI).build();
    }

    private static List<Kind> kinds(List<Entry> entries) {
        return entries.stream().map(Entry::kind).toList();
    }

    private static long count(List<Entry> entries, Kind kind) {
        return entries.stream().filter(entry -> entry.kind() == kind).mapToLong(Entry::count).sum();
    }

    private static WorkflowStatus status(String planId, List<WaiverRequest> waivers,
            @Nullable PlanPauseRecord pause) {
        return WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN).scopeId(planId).phase("phase-5-execute").state("execute.task")
                .callStack(List.of()).policyCounters(Map.of()).waiverRequests(waivers).pause(pause)
                .retryCounters(RetryCounters.empty()).activeJobs(Map.of()).activeTasks(Map.of())
                .createdAt(AT).phaseEnteredAt(AT).updatedAt(AT).retained(Map.of()).build();
    }

    private static void writeStatus(JournalScope planScope, String planId, List<WaiverRequest> waivers,
            @Nullable PlanPauseRecord pause) throws IOException {
        var statusFile = planScope.resolve("mcp/status.json");
        Files.createDirectories(statusFile.getParent());
        Files.write(statusFile, WorkflowStatusCodec.write(status(planId, waivers, pause)));
    }

    private static void writeLines(Path file, List<QuestionRecord> records) throws IOException {
        Files.createDirectories(file.getParent());
        var content = new StringBuilder();
        for (var entry : records) {
            content.append(new String(QuestionRecordCodec.write(entry), StandardCharsets.UTF_8)).append('\n');
        }
        Files.writeString(file, content.toString());
    }

    @Test
    @DisplayName("answered questions and closed waiver requests contribute nothing")
    void closedItemsAreAbsent() {
        var records = records(
                List.of(asked("Q-001", QuestionRecord.QuestionClass.TASK), answered("Q-001")),
                List.of(waiver("WR-0001", WaiverRequestOutcome.DECLINED)),
                List.of());
        var source = new PlanNeedsOperator("plan-fixture", records);

        var entries = source.contributions();

        assertTrue(entries.isEmpty(), "closed questions and answered requests contribute nothing");
        verify(records);
    }

    @Test
    @DisplayName("two open decisions yield one entry with count two")
    void twoOpenDecisionsCountTwo() {
        var records = records(
                List.of(asked("Q-001", QuestionRecord.QuestionClass.TASK), delivered("Q-001"),
                        asked("Q-002", QuestionRecord.QuestionClass.REVIEW), delivered("Q-002")),
                List.of(), List.of());
        var source = new PlanNeedsOperator("plan-fixture", records);

        var entries = source.contributions();

        assertAll(
                () -> assertEquals(1, entries.size(), "two open decisions form one kind entry"),
                () -> assertEquals(Kind.DECISION, entries.getFirst().kind(), "the entry is the decision kind"),
                () -> assertEquals(2L, entries.getFirst().count(), "the entry counts both open decisions"),
                () -> assertEquals(SCOPE + "/decisions/Q-001", entries.getFirst().address(),
                        "the address names the first of the two decisions"));
        verify(records);
    }

    @Test
    @DisplayName("a decision waits since the delivery of its revision in force, and an undelivered one is no item")
    void aDecisionWaitsSinceItsDelivery() {
        // the instants are the case: asked at 10:00, delivered at 10:20
        var askedAt = Instant.parse("2026-10-29T10:00:00Z");
        var deliveredAt = Instant.parse("2026-10-29T10:20:00Z");
        var revisedAt = deliveredAt.plusSeconds(Generators.integers(60, 600).next());
        var deliveredAgain = revisedAt.plusSeconds(Generators.integers(60, 600).next());
        var records = records(
                List.of(asked("Q-001", QuestionRecord.QuestionClass.TASK, askedAt),
                        delivered("Q-001", 1, deliveredAt),
                        asked("Q-002", QuestionRecord.QuestionClass.REVIEW, askedAt.minusSeconds(3600)),
                        asked("Q-003", QuestionRecord.QuestionClass.TASK, askedAt.minusSeconds(7200)),
                        delivered("Q-003", 1, askedAt.minusSeconds(7100)),
                        revised("Q-003", 2, revisedAt)),
                List.of(), List.of());

        var first = new PlanNeedsOperator("plan-fixture", records).contributions();
        var redelivered = new PlanNeedsOperator("plan-fixture", records(
                List.of(asked("Q-003", QuestionRecord.QuestionClass.TASK, askedAt),
                        delivered("Q-003", 1, deliveredAt), revised("Q-003", 2, revisedAt),
                        delivered("Q-003", 2, deliveredAgain)),
                List.of(), List.of())).contributions();

        assertAll("the delivered decisions",
                () -> assertEquals(1L, first.getFirst().count(), "an undelivered decision is no item"),
                () -> assertEquals(SCOPE + "/decisions/Q-001", first.getFirst().address(),
                        "the delivered decision is the item"),
                () -> assertEquals(Optional.of(deliveredAt), first.getFirst().waitsSince(),
                        "it waits since its delivery, not its asking"),
                () -> assertEquals(Optional.of(deliveredAgain), redelivered.getFirst().waitsSince(),
                        "a revised one waits since its last delivery"));
    }
}
