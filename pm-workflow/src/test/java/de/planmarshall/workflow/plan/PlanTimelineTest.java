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
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.queue.QueueTaskRecord.Attempt;
import de.planmarshall.core.queue.QueueTaskRecord.AttemptEnd;
import de.planmarshall.core.queue.QueueTaskRecord.Kind;
import de.planmarshall.core.queue.QueueTaskRecord.Outcome;
import de.planmarshall.core.queue.QueueTaskRecord.Status;
import de.planmarshall.core.queue.QueueTaskRecord.TaskClass;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.spi.HoldIntervals;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.Confinement;
import de.planmarshall.core.store.JobRecord.Execution;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.PlanHistory;
import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.PlanHistoryLine.Event;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WaitRow;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;
import de.planmarshall.workflow.testing.LockDoubles;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The plan's timeline (Runtime &amp; Interaction Model § The Plan's Timeline): history entries with their duration,
 * step firings, job records, queue task attempts, wait slices and hold intervals merge in time order; pages are stable
 * and complete; no file is written and no audit log is read.
 */
@EnableGeneratorController
@DisplayName("Plan timeline")
class PlanTimelineTest {

    private static final Instant T0 = Instant.parse("2026-10-29T08:00:00Z");
    private static final String PLAN_ID = PlanFixtures.PLAN_ID;
    private static final String DIGEST = "0123456789abcdef".repeat(4);
    private static final String GENERATION = "l-0000000000000001";

    private static PlanInstance outline() {
        var start = PlanFixtures.perLaneComposer().compose(PlanFixtures.perLaneRequest(CompositionEvent.START,
                PlanFixtures.facts().lane(PlanInstanceHeader.Lane.DEEP).build(), null,
                InstancePosition.at("init.ready")));
        var first = ((CompositionResult.Composed) start).instance();
        var outline = PlanFixtures.perLaneComposer().compose(PlanFixtures.perLaneRequest(CompositionEvent.OUTLINE,
                PlanFixtures.facts().lane(PlanInstanceHeader.Lane.DEEP).build(), first,
                InstancePosition.at("outline.deep")));
        return ((CompositionResult.Composed) outline).instance();
    }

    private static PlanHistoryLine line(long seq, Event event, String node, String outcome, Instant at) {
        return line(seq, event, node, List.of(), outcome, at);
    }

    private static PlanHistoryLine line(long seq, Event event, String node, List<String> callPath, String outcome,
            Instant at) {
        return PlanHistoryLine.of(seq, event, node, callPath, "phase-4-plan", outcome, 2, at);
    }

    private static JobRecord endedJob() {
        return JobRecord.builder()
                .jobId(new JobId("g-0000000000000001"))
                .execution(Execution.IN_PROCESS)
                .scope(new Scope(Scope.Type.PLAN, PLAN_ID))
                .budgetKey("git:commit")
                .budgetSeconds(60L)
                .budgetDerivation(new BudgetDerivation(BudgetDerivation.Kind.LEARNED, 1L))
                .status(JobRecord.Status.ENDED)
                .fate(Fate.SUCCEEDED)
                .confinement(Confinement.NOT_APPLICABLE)
                .createdAt(T0.plusSeconds(5))
                .endedAt(T0.plusSeconds(10))
                .egressHosts(List.of())
                .outcomeRow(13)
                .clampedValues(List.of())
                .build();
    }

    private static QueueTaskRecord task() {
        var attempt = new Attempt(1, GENERATION, GENERATION, DIGEST, T0.plusSeconds(20), null,
                T0.plusSeconds(25), AttemptEnd.CLOSED, false);
        return QueueTaskRecord.builder()
                .queueTaskId("qt-0000000000000001")
                .kind(Kind.WORK)
                .role("writer")
                .taskClass(TaskClass.WRITER)
                .scope(new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, PLAN_ID))
                .entity("envelope-1")
                .stateId("execute.task")
                .formDowngraded(false)
                .status(Status.CLOSED)
                .attempts(List.of(attempt))
                .signals(List.of())
                .consultations(List.of())
                .outcome(Outcome.SUBMITTED)
                .createdAt(T0.plusSeconds(15))
                .closedAt(T0.plusSeconds(26))
                .build();
    }

    private static WaitRow waitRow() {
        return WaitRow.builder()
                .phase(MetricsRow.Phase.PHASE_5_EXECUTE)
                .waitReason(WaitReason.BUILD)
                .deliberate(false)
                .durationMs(1000L)
                .startedAt(T0.plusSeconds(30))
                .build();
    }

    private static HoldIntervals holds() {
        HoldIntervals holds = createMock(HoldIntervals.class);
        expect(holds.read(new HoldIntervals.ReadRequest(PLAN_ID))).andReturn(List.of(
                HoldIntervals.HoldInterval.builder()
                        .id("hold-1")
                        .kind("hold")
                        .nodeId("finalize.land")
                        .openedAt(T0.plusSeconds(40))
                        .closedAt(T0.plusSeconds(45))
                        .reason("merge_queue")
                        .build()));
        replay(holds);
        return holds;
    }

    private static StepFirings steps() {
        StepFirings steps = createMock(StepFirings.class);
        expect(steps.firings(PLAN_ID)).andReturn(List.of(
                StepFirings.StepFiring.builder()
                        .stepId("default:push")
                        .firedAt(T0.plusSeconds(50))
                        .outcome("done")
                        .jobId("g-0000000000000002")
                        .loopBackIteration(1L)
                        .queueTaskIds(List.of("qt-0000000000000002"))
                        .build()));
        replay(steps);
        return steps;
    }

    private static List<PlanTimeline.Entry> entries() {
        var history = List.of(
                line(1, Event.ENTERED, "init.ready", null, T0.plusSeconds(1)),
                line(2, Event.LEFT, "init.ready", "deep", T0.plusSeconds(3)));
        return PlanTimeline.of(outline(), history, List.of(endedJob()), List.of(task()), List.of(waitRow()),
                steps(), holds()).entries();
    }

    @Test
    @DisplayName("a fixture plan with entries from every source yields one ordered list")
    void mergesAllSourcesInOrder() {
        var entries = entries();

        assertAll(
                () -> assertEquals(List.of("history.entered", "history.left", "job", "queue_attempt", "wait",
                                "hold.opened", "hold.closed", "step.firing"),
                        entries.stream().map(PlanTimeline.Entry::kind).toList(),
                        "entries from all sources are ordered by instant"),
                () -> assertEquals(entries.stream().map(PlanTimeline.Entry::at).sorted().toList(),
                        entries.stream().map(PlanTimeline.Entry::at).toList(),
                        "the list is in the order it happened"),
                () -> assertEquals("init.ready", entries.getFirst().nodeId(), "the history entry names its node"),
                () -> assertEquals(2000L, entries.get(1).durationMs(), "the left entry carries its duration"),
                () -> assertEquals("g-0000000000000001", entries.get(2).jobId(), "the job entry names its job"),
                () -> assertEquals("succeeded", entries.get(2).outcome(), "the job entry carries its outcome"),
                () -> assertEquals(5000L, entries.get(2).durationMs(), "the job entry carries its elapsed time"),
                () -> assertEquals(60L, entries.get(2).budgetSeconds(), "the job entry carries its budget"),
                () -> assertEquals("qt-0000000000000001", entries.get(3).queueTaskId(),
                        "the task attempt names its task"),
                () -> assertEquals(GENERATION, entries.get(3).generationId(), "the attempt names its generation"),
                () -> assertEquals(0L, entries.get(3).reOfferCount(), "the attempt carries the re-offer count"),
                () -> assertEquals("build", entries.get(4).reason(), "the wait entry carries its reason"),
                () -> assertEquals(1000L, entries.get(4).durationMs(), "the wait entry carries its duration"),
                () -> assertEquals("finalize.land", entries.get(5).nodeId(), "the hold names its node"),
                () -> assertEquals(5000L, entries.get(6).durationMs(), "the hold close carries its duration"),
                () -> assertEquals("default:push", entries.get(7).stepId(), "the step firing names its step"),
                () -> assertEquals("g-0000000000000002", entries.get(7).jobId(),
                        "the step firing carries its job"));
    }

    @Test
    @DisplayName("pages are stable and complete")
    void pagesStableAndComplete() {
        var timeline = PlanTimeline.of(outline(), List.of(
                        line(1, Event.ENTERED, "init.ready", null, T0.plusSeconds(1)),
                        line(2, Event.LEFT, "init.ready", "deep", T0.plusSeconds(3))), List.of(endedJob()),
                List.of(task()), List.of(waitRow()), steps(), holds());
        var all = entries();
        var collected = new ArrayList<PlanTimeline.Entry>();
        long cursor = 0;
        PlanTimeline.Page page;
        do {
            page = timeline.page(cursor, 3);
            var repeat = timeline.page(cursor, 3);
            assertEquals(repeat, page, "the same cursor yields the same page");
            collected.addAll(page.entries());
            cursor = page.nextCursor();
        } while (!page.complete());

        assertAll(
                () -> assertEquals(all, collected, "the pages are complete and in order"),
                () -> assertEquals(all.size(), collected.stream().map(PlanTimeline.Entry::seq).distinct().count(),
                        "every sequence appears once"),
                () -> assertTrue(timeline.page(all.getLast().seq(), 3).complete(), "a cursor at the end is complete"),
                () -> assertTrue(timeline.page(all.getLast().seq(), 3).entries().isEmpty(),
                        "the end page is empty"),
                () -> assertNull(timeline.page(0, 3).entries().getFirst().transactionId(),
                        "a source without a transaction id carries none"));
    }

    @Test
    @DisplayName("the timeline writes no file and never reads an audit log")
    void noFileWrittenAndNoAuditLog(@TempDir Path base) throws Exception {
        Files.createDirectories(base.resolve("logs"));
        Files.writeString(base.resolve("logs/audit.jsonl"), "sentinel\n");
        var before = listing(base);
        var timeline = PlanTimeline.of(outline(), List.of(
                        line(1, Event.ENTERED, "init.ready", null, T0.plusSeconds(1))), List.of(endedJob()),
                List.of(task()), List.of(waitRow()), steps(), holds());
        timeline.page(0, 10);

        assertAll(
                () -> assertFalse(timeline.entries().isEmpty(), "the timeline derived entries"),
                () -> assertEquals(before, listing(base), "no timeline file is written to the store"),
                () -> assertEquals("sentinel\n", Files.readString(base.resolve("logs/audit.jsonl")),
                        "the audit log content stays untouched"));
    }

    @Test
    @DisplayName("called and returned history lines carry the call state node id")
    void callAndReturnHistoryNodeIds() {
        var history = List.of(
                line(1, Event.ENTERED, "phases.plan", null, T0.plusSeconds(1)),
                line(2, Event.CALLED, "phase-plan", null, T0.plusSeconds(2)),
                line(3, Event.ENTERED, "phase-plan.begin", List.of("phase-plan"), null, T0.plusSeconds(3)),
                line(4, Event.LEFT, "phase-plan.begin", List.of("phase-plan"), "done", T0.plusSeconds(4)),
                line(5, Event.RETURNED, "phase-plan", "done", T0.plusSeconds(5)),
                line(6, Event.INSTANCE, "plan", null, T0.plusSeconds(6)));
        var timeline = PlanTimeline.of(outline(), history, List.of(), List.of(), List.of(), null, null);
        var entries = timeline.entries();

        assertAll(
                () -> assertEquals("phases.plan", entries.get(0).nodeId(), "the call state names its node"),
                () -> assertEquals("phases.plan", entries.get(1).nodeId(), "the called line names the call state"),
                () -> assertEquals("phases.plan/phase-plan.begin", entries.get(2).nodeId(),
                        "the callee state names its path node"),
                () -> assertEquals("phases.plan/phase-plan.begin", entries.get(3).nodeId(),
                        "the callee left line keeps its path node"),
                () -> assertEquals("phases.plan", entries.get(4).nodeId(), "the returned line names the call state"),
                () -> assertEquals("done", entries.get(4).outcome(), "the returned line keeps its outcome"),
                () -> assertEquals("plan", entries.get(5).nodeId(), "the instance line keeps its plan node"));
    }

    @Test
    @DisplayName("a digest-bound sub-unit resolved by the caller gives its history entries the call-site path")
    void digestBoundSubUnitResolved() {
        var instance = ((CompositionResult.Composed) PlanFixtures.composer().compose(
                PlanFixtures.start(PlanFixtures.facts().build()))).instance();
        var git = PlanFixtures.subUnits().stream()
                .filter(subUnit -> "git.commit_and_push".equals(subUnit.definition().id()))
                .findFirst().orElseThrow().definition();
        var history = List.of(
                line(1, Event.ENTERED, "finalize.push-barrier", null, T0.plusSeconds(1)),
                line(2, Event.CALLED, "git.commit_and_push", null, T0.plusSeconds(2)),
                line(3, Event.ENTERED, "git.begin", List.of("git.commit_and_push"), null, T0.plusSeconds(3)),
                line(4, Event.LEFT, "git.begin", List.of("git.commit_and_push"), "done", T0.plusSeconds(4)));

        var timeline = PlanTimeline.of(instance, history, List.of(), List.of(), List.of(), null, null,
                Map.of("git.commit_and_push", git));
        var entries = timeline.entries();

        assertAll(
                () -> assertEquals("finalize.push-barrier", entries.get(0).nodeId(),
                        "the plan call state keeps its bare id"),
                () -> assertEquals("finalize.push-barrier", entries.get(1).nodeId(),
                        "the called event names the calling state"),
                () -> assertEquals("finalize.push-barrier/git.begin", entries.get(2).nodeId(),
                        "the sub-unit entry is prefixed by the call-site path"),
                () -> assertEquals("finalize.push-barrier/git.begin", entries.get(3).nodeId(),
                        "the sub-unit left entry keeps the call-site path"));
    }

    @Test
    @DisplayName("the list is the same after a restart")
    void sameAfterRestart(@TempDir Path base) throws Exception {
        var scope = JournalScope.plan(base, "project-fixture", PLAN_ID);
        Files.createDirectories(scope.journalFile().getParent());
        AuditSink audit = createNiceMock(AuditSink.class);
        replay(audit);
        var history = List.of(
                line(1, Event.ENTERED, "init.ready", null, T0.plusSeconds(1)),
                line(2, Event.LEFT, "init.ready", "deep", T0.plusSeconds(3)));
        var lock = LockDoubles.holdingEverything();
        var transaction = ScopeTransaction.open(lock, scope, audit, Clock.fixed(T0, ZoneOffset.UTC));
        new PlanHistory(scope).append(transaction, history);
        transaction.commit();
        lock.close();
        var reloaded = new PlanHistory(scope).read().records();
        var first = PlanTimeline.of(outline(), history, List.of(endedJob()), List.of(task()), List.of(waitRow()),
                steps(), holds());
        var second = PlanTimeline.of(outline(), reloaded, List.of(endedJob()), List.of(task()), List.of(waitRow()),
                steps(), holds());

        assertEquals(first.entries(), second.entries(), "reloading the history yields the same list");
    }

    @Test
    @DisplayName("late rows and closing jobs keep the stable cursor value of held entries")
    void lateChangesKeepCursorStable() {
        var history = List.of(
                line(1, Event.ENTERED, "init.ready", null, T0.plusSeconds(1)),
                line(2, Event.LEFT, "init.ready", "deep", T0.plusSeconds(3)));
        var runningJob = endedJob().toBuilder().status(JobRecord.Status.RUNNING).fate(null).endedAt(null)
                .outcomeRow(null).build();
        var openAttempt = new Attempt(1, GENERATION, GENERATION, DIGEST, T0.plusSeconds(20), null, null, null,
                false);
        var base = PlanTimeline.of(outline(), history, List.of(runningJob), List.of(taskWithAttempt(openAttempt)),
                List.of(waitRow()), steps(), holds());
        var held = base.entries().subList(0, 5);
        var baseSeq = seqByIdentity(base.entries());

        var lateWait = WaitRow.builder().phase(MetricsRow.Phase.PHASE_5_EXECUTE).waitReason(WaitReason.BUILD)
                .deliberate(false).durationMs(500L).startedAt(T0.plusSeconds(2)).build();
        var withLateWait = PlanTimeline.of(outline(), history, List.of(runningJob),
                List.of(taskWithAttempt(openAttempt)), List.of(lateWait, waitRow()), steps(), holds());
        var withEndedJob = PlanTimeline.of(outline(), history, List.of(endedJob()),
                List.of(taskWithAttempt(openAttempt)), List.of(waitRow()), steps(), holds());
        var closedAttempt = new Attempt(1, GENERATION, GENERATION, DIGEST, T0.plusSeconds(20), null,
                T0.plusSeconds(25), AttemptEnd.CLOSED, false);
        var withClosedAttempt = PlanTimeline.of(outline(), history, List.of(runningJob),
                List.of(taskWithAttempt(closedAttempt)), List.of(waitRow()), steps(), holds());

        assertAll(
                () -> assertHeldSeqsKept(baseSeq, withLateWait),
                () -> assertHeldSeqsKept(baseSeq, withEndedJob),
                () -> assertHeldSeqsKept(baseSeq, withClosedAttempt),
                () -> assertAllEntriesWalkedOnce(withLateWait),
                () -> assertAllEntriesWalkedOnce(withEndedJob),
                () -> assertAllEntriesWalkedOnce(withClosedAttempt),
                () -> assertTrue(held.stream().allMatch(entry -> withLateWait.entries().contains(entry)),
                        "held entries keep their cursor after a late row"),
                () -> assertEquals(base.entries().size(), withEndedJob.entries().size(),
                        "a job that ended stays one timeline entry"));
    }

    private static QueueTaskRecord taskWithAttempt(Attempt attempt) {
        return QueueTaskRecord.builder()
                .queueTaskId("qt-0000000000000001")
                .kind(Kind.WORK)
                .role("writer")
                .taskClass(TaskClass.WRITER)
                .scope(new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, PLAN_ID))
                .entity("envelope-1")
                .stateId("execute.task")
                .formDowngraded(false)
                .status(Status.CLOSED)
                .attempts(List.of(attempt))
                .signals(List.of())
                .consultations(List.of())
                .outcome(Outcome.SUBMITTED)
                .createdAt(T0.plusSeconds(15))
                .closedAt(T0.plusSeconds(26))
                .build();
    }

    private static String identity(PlanTimeline.Entry entry) {
        return entry.kind() + "|" + entry.nodeId() + "|" + entry.jobId() + "|" + entry.queueTaskId() + "|"
                + entry.detail() + "|" + entry.reason() + "|" + entry.stepId();
    }

    private static Map<String, Long> seqByIdentity(List<PlanTimeline.Entry> entries) {
        var map = new LinkedHashMap<String, Long>();
        entries.forEach(entry -> map.put(identity(entry), entry.seq()));
        return map;
    }

    private static void assertHeldSeqsKept(Map<String, Long> baseSeq, PlanTimeline after) {
        var afterSeq = seqByIdentity(after.entries());
        for (var entry : baseSeq.entrySet()) {
            assertEquals(entry.getValue(), afterSeq.get(entry.getKey()),
                    "every entry keeps its cursor after a late change");
        }
    }

    @Test
    @DisplayName("entries sharing an anchor microsecond and source keep log order and are each delivered once")
    void sameAnchorSameSourceKeepLogOrderAndUniqueSequences() {
        var first = WaitRow.builder().phase(MetricsRow.Phase.PHASE_5_EXECUTE).waitReason(WaitReason.BUILD)
                .deliberate(false).durationMs(1L).startedAt(T0.plusSeconds(30)).build();
        var second = WaitRow.builder().phase(MetricsRow.Phase.PHASE_5_EXECUTE).waitReason(WaitReason.BUILD)
                .deliberate(false).durationMs(2L).startedAt(T0.plusSeconds(30)).build();

        var timeline = PlanTimeline.of(outline(), List.of(), List.of(), List.of(), List.of(first, second), null,
                null);
        var entries = timeline.entries();

        assertAll("same anchor and source entries have distinct identities",
                () -> assertEquals(2, entries.size(), "both entries are present"),
                () -> assertNotEquals(entries.get(0).seq(), entries.get(1).seq(),
                        "the identity sequence is collision-free"),
                () -> assertEquals(List.of(1L, 2L), entries.stream().map(PlanTimeline.Entry::durationMs).toList(),
                        "the entries stay in their stable deterministic order"),
                () -> assertEquals(entries, walk(timeline, 1),
                        "the page boundary delivers each entry exactly once"));
    }

    @Test
    @DisplayName("a hold closing at the next opening timestamp keeps the opening sequence")
    void holdCloseAtNextOpeningKeepsOpeningSequence() {
        var firstId = identified();
        var secondId = distinctIdentifier(firstId);
        var aOpen = HoldIntervals.HoldInterval.builder().id(firstId).kind("hold").nodeId("finalize.land")
                .openedAt(T0.plusSeconds(1)).reason("merge_queue").build();
        var bOpen = HoldIntervals.HoldInterval.builder().id(secondId).kind("hold").nodeId("finalize.land")
                .openedAt(T0.plusSeconds(5)).reason("merge_queue").build();
        var aClosed = HoldIntervals.HoldInterval.builder().id(firstId).kind("hold").nodeId("finalize.land")
                .openedAt(T0.plusSeconds(1)).closedAt(T0.plusSeconds(5)).reason("merge_queue").build();
        HoldIntervals before = createMock(HoldIntervals.class);
        expect(before.read(new HoldIntervals.ReadRequest(PLAN_ID))).andReturn(List.of(aOpen, bOpen));
        replay(before);
        HoldIntervals after = createMock(HoldIntervals.class);
        expect(after.read(new HoldIntervals.ReadRequest(PLAN_ID))).andReturn(List.of(aClosed, bOpen));
        replay(after);

        var beforeTimeline = PlanTimeline.of(outline(), List.of(), List.of(), List.of(), List.of(), null, before);
        var afterTimeline = PlanTimeline.of(outline(), List.of(), List.of(), List.of(), List.of(), null, after);
        var beforeB = beforeTimeline.entries().stream()
                .filter(entry -> secondId.equals(entry.detail())).findFirst().orElseThrow();
        var afterB = afterTimeline.entries().stream()
                .filter(entry -> secondId.equals(entry.detail())).findFirst().orElseThrow();

        assertAll("a later closing hold does not renumber the next opening",
                () -> assertEquals(beforeB.seq(), afterB.seq(), "the opening keeps its identity sequence"),
                () -> assertEquals(afterTimeline.entries(), walk(afterTimeline, 1),
                        "the page walk delivers each entry exactly once"));
        verify(before, after);
    }

    @Test
    @DisplayName("history lines at one instant keep their sequence order across event kinds")
    void historyLinesAtSameInstantOrderBySequenceAcrossKinds() {
        var history = List.of(
                line(1, Event.ENTERED, "init.ready", null, T0.plusSeconds(1)),
                line(2, Event.LEFT, "init.ready", "deep", T0.plusSeconds(1)),
                line(3, Event.ENTERED, "next.state", null, T0.plusSeconds(1)));

        var timeline = PlanTimeline.of(outline(), history, List.of(), List.of(), List.of(), null, null);

        assertAll("tied history entries order by line sequence, not by event kind",
                () -> assertEquals(List.of("history.entered", "history.left", "history.entered"),
                        timeline.entries().stream().map(PlanTimeline.Entry::kind).toList(),
                        "the mixed events stay in line sequence order"),
                () -> assertEquals(timeline.entries(), walk(timeline, 1),
                        "the page boundary delivers each history line once"));
    }

    @Test
    @DisplayName("more than one hundred history lines at one microsecond keep distinct identities")
    void moreThanOneHundredTiedHistoryLinesAreAccepted() {
        var history = new ArrayList<PlanHistoryLine>();
        for (var seq = 1; seq <= 101; seq++) {
            history.add(line(seq, Event.INSTANCE, "plan", "instance", T0.plusSeconds(1)));
        }

        var timeline = PlanTimeline.of(outline(), history, List.of(), List.of(), List.of(), null, null);
        var entries = timeline.entries();

        assertAll("101 tied history lines are returned without a tie cap",
                () -> assertEquals(101, entries.size(), "all 101 history lines are present"),
                () -> assertEquals(101, entries.stream().map(PlanTimeline.Entry::seq).distinct().count(),
                        "all 101 identities are distinct"),
                () -> assertEquals(entries, walk(timeline, 17),
                        "the page walk delivers each history line exactly once"));
    }

    private static List<PlanTimeline.Entry> walk(PlanTimeline timeline, int limit) {
        var collected = new ArrayList<PlanTimeline.Entry>();
        long cursor = 0;
        PlanTimeline.Page page;
        do {
            page = timeline.page(cursor, limit);
            collected.addAll(page.entries());
            cursor = page.nextCursor();
        } while (!page.complete());
        return collected;
    }

    private static String identified() {
        return WorkflowGenerators.identifiers(4, 12).next().toLowerCase(Locale.ROOT);
    }

    private static String distinctIdentifier(String other) {
        var candidate = identified();
        while (candidate.equals(other)) {
            candidate = identified();
        }
        return candidate;
    }

    private static void assertAllEntriesWalkedOnce(PlanTimeline timeline) {
        var collected = new ArrayList<PlanTimeline.Entry>();
        long cursor = 0;
        PlanTimeline.Page page;
        do {
            page = timeline.page(cursor, 3);
            collected.addAll(page.entries());
            cursor = page.nextCursor();
        } while (!page.complete());
        assertEquals(timeline.entries(), collected, "the walk from zero lists every entry once in order");
        assertEquals(timeline.entries().size(),
                collected.stream().map(PlanTimeline.Entry::seq).distinct().count(),
                "every entry carries a distinct stable sequence");
    }

    private static List<String> listing(Path base) throws IOException {
        try (var walk = Files.walk(base)) {
            return walk.map(path -> base.relativize(path).toString()).sorted().toList();
        }
    }


    private static long entriesAt(List<PlanHistoryLine> history, String nodeId) {
        return PlanTimeline.of(CallSiteFixtures.instance(), history, List.of(), List.of(), List.of(), null, null,
                CallSiteFixtures.resolved()).entries().stream().filter(entry -> nodeId.equals(entry.nodeId())).count();
    }

    @Test
    @DisplayName("the entries of a second call of one unit stand under the second calling step")
    void secondCallUnderTheSecondStep() {
        var history = CallSiteFixtures.history(true);

        assertAll(
                () -> assertEquals(2, entriesAt(history, CallSiteFixtures.below(CallSiteFixtures.FIRST_SITE,
                        CallSiteFixtures.BEGIN)), "the first call entered and left begin"),
                () -> assertEquals(2, entriesAt(history, CallSiteFixtures.below(CallSiteFixtures.SECOND_SITE,
                        CallSiteFixtures.BEGIN)), "the second call entered and left begin"),
                () -> assertEquals(1, entriesAt(history, CallSiteFixtures.below(CallSiteFixtures.SECOND_SITE,
                        CallSiteFixtures.DELIVER)), "the second call entered deliver"));
    }

    @Test
    @DisplayName("a history without the member resolves both calls under the first calling step, as before")
    void historyWithoutTheMemberUnderTheFirstStep() {
        var history = CallSiteFixtures.history(false);

        assertAll(
                () -> assertEquals(4, entriesAt(history, CallSiteFixtures.below(CallSiteFixtures.FIRST_SITE,
                        CallSiteFixtures.BEGIN)), "both calls resolve under the first step"),
                () -> assertEquals(0, entriesAt(history, CallSiteFixtures.below(CallSiteFixtures.SECOND_SITE,
                        CallSiteFixtures.BEGIN)), "no old line resolves under the second step"));
    }
}
