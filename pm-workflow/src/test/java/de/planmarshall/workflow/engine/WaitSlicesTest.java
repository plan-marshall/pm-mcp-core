/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.planmarshall.core.log.CoreLogMessages;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.spi.JobStarter;
import de.planmarshall.core.spi.SleepSpans;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.PauseSlices;
import de.planmarshall.core.store.PlanHistory;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SleepSpan;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WaitRow;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.plan.PlanTime;
import de.planmarshall.workflow.plan.StateWaits.StateWait;
import de.planmarshall.workflow.plan.TimeGroup;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * The wait-slice writer seam and its callers (ADR {@code core-store/108}; Job Runtime § Wait Attribution): the seam
 * writes one wait row per ended interval and slices it over the sleep-span port; the engine wires an operator wait,
 * the operator's pause and the server-retry backoff; no row is written while a wait is open or before the transaction
 * commits.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Wait slices")
class WaitSlicesTest {

    private static final Instant T0 = Instant.parse("2026-10-12T10:00:00Z");
    private static final String PROJECT = "pm-mcp-core";
    private static final String PLAN_ID = EngineFixtures.PLAN_ID;
    private static final String OPERATOR_PLAN = """
            state execute.wait
                link next proceed ()
                    do test.proceed
                        done -> completed
                        failed -> handed_back
            """;
    private static final String BACKOFF_PLAN = """
            state execute.backoff
                composite_job test.backoff
                    succeeded -> completed
                    failed -> handed_back
                    cancelled -> handed_back
            """;
    private static final String CONTROL_PLAN = """
            state execute.simple
                auto test.step
                    done -> completed
                    failed -> handed_back
            """;
    private static final String BUILD_PLAN = """
            state execute.build
                job test.build
                    succeeded -> completed
                    failed -> handed_back
                    cancelled -> handed_back
            """;
    private static final String MODEL_JOB_PLAN = """
            state execute.review
                job llm change role reviewer
                    approved -> completed
                    lost -> handed_back
            """;

    @TempDir
    Path base;

    private JournalScope scope;
    private MetricsStore store;
    private WorkflowStatusStore statuses;
    private PlanHistory history;
    private AuditSink audit;

    @BeforeEach
    void createStore() throws IOException {
        scope = JournalScope.plan(base, PROJECT, PLAN_ID);
        Files.createDirectories(scope.journalFile().getParent());
        store = new MetricsStore(scope);
        statuses = new WorkflowStatusStore(scope);
        history = new PlanHistory(scope);
        audit = createNiceMock(AuditSink.class);
        replay(audit);
    }

    private void commit(Consumer<ScopeTransaction> work) {
        var lock = LockDoubles.holdingEverything();
        var transaction = ScopeTransaction.open(lock, scope, audit, Clock.fixed(T0, ZoneOffset.UTC));
        work.accept(transaction);
        transaction.commit();
        lock.close();
    }

    private PlanHistory history() {
        return history;
    }

    private WaitSlices waits(SleepSpans spans) {
        return new WaitSlices(store, spans);
    }

    private static WorkflowDefinition plan(String start, String states) {
        return EngineFixtures.plan(start, states);
    }

    private static WorkflowEngine engine(EngineFixtures fixtures, WorkflowDefinition unit, WaitSlices waits) {
        return engine(fixtures, unit, waits, fixtures.jobStarter);
    }

    private static WorkflowEngine engine(EngineFixtures fixtures, WorkflowDefinition unit, WaitSlices waits,
            JobStarter jobs) {
        var ports = WorkflowEngine.Ports.builder()
                .jobs(jobs)
                .tasks(fixtures.taskCreator)
                .questions(fixtures.questionReader)
                .clock(fixtures.clock)
                .ids(fixtures.ids)
                .waits(waits)
                .build();
        return fixtures.engine(unit, ports);
    }

    private void startCommitted(WorkflowEngine engine) {
        var lock = LockDoubles.holdingEverything();
        var start = ScopeTransaction.open(lock, scope, audit, Clock.fixed(T0, ZoneOffset.UTC));
        engine.start(JournalScopeType.PLAN, PLAN_ID, statuses, start, history());
        start.commit();
        lock.close();
    }

    private void advanceCommitted(WorkflowEngine engine, EngineEvent event) {
        var status = statuses.read().orElseThrow();
        commit(transaction -> engine.advance(status, event, statuses, transaction, history()));
    }

    @Test
    @DisplayName("an operator wait entered and left appends one wait row with its reason, phase, start and duration")
    void operatorWaitAppendsOneRow() {
        var fixtures = new EngineFixtures();
        var unit = plan("execute.wait", OPERATOR_PLAN);
        var waits = waits(SleepSpans.NONE);
        var engine = engine(fixtures, unit, waits);
        var lock = LockDoubles.holdingEverything();
        var start = ScopeTransaction.open(lock, scope, audit, Clock.fixed(T0, ZoneOffset.UTC));
        engine.start(JournalScopeType.PLAN, PLAN_ID, statuses, start, history());
        start.commit();
        lock.close();
        fixtures.clock.tick(Duration.ofSeconds(30));
        var status = statuses.read().orElseThrow();

        commit(transaction -> engine.advance(status, new EngineEvent.OperatorAct("execute.wait", "proceed"),
                statuses, transaction, history()));

        var rows = store.snapshot().waitRows();
        assertAll(
                () -> assertEquals(1, rows.size(), "the ended operator wait appends one row"),
                () -> assertEquals(WaitReason.OPERATOR_WAIT, rows.getFirst().waitReason(),
                        "the row carries the operator wait reason"),
                () -> assertEquals(MetricsRow.Phase.PHASE_5_EXECUTE, rows.getFirst().phase(),
                        "the row carries the phase"),
                () -> assertEquals(T0, rows.getFirst().startedAt(), "the row carries the entry instant"),
                () -> assertEquals(30_000L, rows.getFirst().durationMs(), "the row carries the span"),
                () -> assertTrue(rows.getFirst().deliberate(), "an operator wait is deliberate"));
    }

    @Test
    @DisplayName("a build job entered and left appends exactly one build wait row")
    void buildWaitAppendsOneRow() {
        var fixtures = new EngineFixtures();
        var engine = engine(fixtures, plan("execute.build", BUILD_PLAN), waits(SleepSpans.NONE));
        startCommitted(engine);
        fixtures.clock.tick(Duration.ofSeconds(30));

        advanceCommitted(engine, new EngineEvent.JobSettled("b-0000000000000001", "succeeded"));

        var rows = store.snapshot().waitRows();
        assertAll(
                () -> assertEquals(1, rows.size(), "the build job appends one wait row"),
                () -> assertEquals(WaitReason.BUILD, rows.getFirst().waitReason(), "the row carries the build reason"),
                () -> assertEquals(MetricsRow.Phase.PHASE_5_EXECUTE, rows.getFirst().phase(),
                        "the row carries the phase"),
                () -> assertEquals(T0, rows.getFirst().startedAt(), "the row carries the entry instant"),
                () -> assertEquals(30_000L, rows.getFirst().durationMs(), "the row carries the job span"));
    }

    @Test
    @DisplayName("a model job entered and left appends exactly one model_job wait row")
    void modelJobWaitAppendsOneRow() {
        var fixtures = new EngineFixtures();
        var engine = engine(fixtures, plan("execute.review", MODEL_JOB_PLAN), waits(SleepSpans.NONE));
        startCommitted(engine);
        fixtures.clock.tick(Duration.ofSeconds(30));

        advanceCommitted(engine, new EngineEvent.TasksSettled(Map.of("change", "submitted"), Map.of(), "approved"));

        var rows = store.snapshot().waitRows();
        assertAll(
                () -> assertEquals(1, rows.size(), "the model job appends one wait row"),
                () -> assertEquals(WaitReason.MODEL_JOB, rows.getFirst().waitReason(),
                        "the row carries the model job reason"),
                () -> assertEquals(MetricsRow.Phase.PHASE_5_EXECUTE, rows.getFirst().phase(),
                        "the row carries the phase"),
                () -> assertEquals(T0, rows.getFirst().startedAt(), "the row carries the entry instant"),
                () -> assertEquals(30_000L, rows.getFirst().durationMs(), "the row carries the task span"));
    }

    @Test
    @DisplayName("a git operation entered and left appends exactly one git wait row")
    void gitWaitAppendsOneRow() {
        JobStarter jobs = createMock(JobStarter.class);
        expect(jobs.start(anyObject(JobStarter.StartRequest.class)))
                .andReturn(new JobStarter.StartResult.Started("g-0000000000000001"));
        replay(jobs);
        var fixtures = new EngineFixtures();
        var engine = engine(fixtures, plan("execute.build", BUILD_PLAN), waits(SleepSpans.NONE), jobs);
        startCommitted(engine);
        fixtures.clock.tick(Duration.ofSeconds(30));

        advanceCommitted(engine, new EngineEvent.JobSettled("g-0000000000000001", "succeeded"));

        var rows = store.snapshot().waitRows();
        assertAll(
                () -> assertEquals(1, rows.size(), "the git operation appends one wait row"),
                () -> assertEquals(WaitReason.GIT, rows.getFirst().waitReason(), "the row carries the git reason"),
                () -> assertEquals(MetricsRow.Phase.PHASE_5_EXECUTE, rows.getFirst().phase(),
                        "the row carries the phase"),
                () -> assertEquals(T0, rows.getFirst().startedAt(), "the row carries the entry instant"),
                () -> assertEquals(30_000L, rows.getFirst().durationMs(), "the row carries the operation span"));
    }

    @Test
    @DisplayName("the hand-over append writes one review-bot row and skips a zero slice")
    void appendWritesOneRowAndSkipsZeroSlice() {
        var waits = waits(SleepSpans.NONE);
        var slice = new PauseSlices.WaitSlice(WaitReason.REVIEW_BOT_WINDOW, true, 1_500L, T0);

        commit(transaction -> waits.append(transaction, MetricsRow.Phase.PHASE_6_FINALIZE, slice));
        withoutCommit(transaction -> waits.append(transaction, MetricsRow.Phase.PHASE_6_FINALIZE,
                new PauseSlices.WaitSlice(WaitReason.BUILD, false, 0L, T0)));

        var rows = store.snapshot().waitRows();
        assertAll(
                () -> assertEquals(1, rows.size(), "one non-zero hand-over row is appended"),
                () -> assertEquals(WaitReason.REVIEW_BOT_WINDOW, rows.getFirst().waitReason(),
                        "the hand-over row carries its reason"),
                () -> assertEquals(MetricsRow.Phase.PHASE_6_FINALIZE, rows.getFirst().phase(),
                        "the hand-over row carries its phase"),
                () -> assertEquals(1_500L, rows.getFirst().durationMs(), "the row carries its slice duration"),
                () -> assertTrue(rows.getFirst().deliberate(), "the review-bot slice is deliberate"));
    }

    @Test
    @DisplayName("a wait still open appends none and a crash before commit leaves no row")
    void openWaitAndUncommittedLeaveNoRow() {
        var fixtures = new EngineFixtures();
        var unit = plan("execute.wait", OPERATOR_PLAN);
        var waits = waits(SleepSpans.NONE);
        var engine = engine(fixtures, unit, waits);
        var lock = LockDoubles.holdingEverything();
        var start = ScopeTransaction.open(lock, scope, audit, Clock.fixed(T0, ZoneOffset.UTC));
        engine.start(JournalScopeType.PLAN, PLAN_ID, statuses, start, history());
        start.commit();
        lock.close();

        assertTrue(store.snapshot().waitRows().isEmpty(), "a wait still open appends no row");
        fixtures.clock.tick(Duration.ofSeconds(30));
        var status = statuses.read().orElseThrow();
        var uncommittedLock = LockDoubles.holdingEverything();
        var uncommitted = ScopeTransaction.open(uncommittedLock, scope, audit, Clock.fixed(T0, ZoneOffset.UTC));
        engine.advance(status, new EngineEvent.OperatorAct("execute.wait", "proceed"), statuses, uncommitted,
                history());
        assertTrue(store.snapshot().waitRows().isEmpty(), "a crash before the commit leaves no row");
        uncommittedLock.close();
    }

    @Test
    @DisplayName("a wait open over a restart appends one row with the instant it was entered")
    void restartUsesTrueEntryInstant() {
        var first = new EngineFixtures();
        var unit = plan("execute.wait", OPERATOR_PLAN);
        var waits = waits(SleepSpans.NONE);
        var firstEngine = engine(first, unit, waits);
        var lock = LockDoubles.holdingEverything();
        var start = ScopeTransaction.open(lock, scope, audit, Clock.fixed(T0, ZoneOffset.UTC));
        firstEngine.start(JournalScopeType.PLAN, PLAN_ID, statuses, start, history());
        start.commit();
        lock.close();

        var second = new EngineFixtures();
        second.clock.tick(Duration.ofSeconds(45));
        var restarted = engine(second, unit, waits);
        var status = statuses.read().orElseThrow();
        commit(transaction -> restarted.advance(status,
                new EngineEvent.OperatorAct("execute.wait", "proceed"), statuses, transaction, history()));

        var rows = store.snapshot().waitRows();
        assertAll(
                () -> assertEquals(1, rows.size(), "the restarted wait appends one row"),
                () -> assertEquals(T0, rows.getFirst().startedAt(), "the row carries the true entry instant"),
                () -> assertEquals(45_000L, rows.getFirst().durationMs(), "the row carries the full span"));
    }

    @Test
    @DisplayName("the server-retry backoff appends one server_retry row")
    void serverRetryAppendsOneRow() {
        var fixtures = new EngineFixtures();
        var unit = plan("execute.backoff", BACKOFF_PLAN);
        var waits = waits(SleepSpans.NONE);
        var engine = engine(fixtures, unit, waits);
        var lock = LockDoubles.holdingEverything();
        var start = ScopeTransaction.open(lock, scope, audit, Clock.fixed(T0, ZoneOffset.UTC));
        engine.start(JournalScopeType.PLAN, PLAN_ID, statuses, start, history());
        start.commit();
        lock.close();
        fixtures.clock.tick(Duration.ofSeconds(60));
        var status = statuses.read().orElseThrow();

        commit(transaction -> engine.advance(status, new EngineEvent.TimeElapsed(T0.plusSeconds(60)), statuses,
                transaction, history()));

        var rows = store.snapshot().waitRows();
        assertAll(
                () -> assertEquals(1, rows.size(), "the backoff appends one row"),
                () -> assertEquals(WaitReason.SERVER_RETRY, rows.getFirst().waitReason(),
                        "the row carries the server retry reason"),
                () -> assertEquals(T0, rows.getFirst().startedAt(), "the row carries the entry instant"),
                () -> assertEquals(60_000L, rows.getFirst().durationMs(), "the row carries the backoff span"),
                () -> assertFalse(rows.getFirst().deliberate(), "a server retry is not deliberate"));
    }

    @ParameterizedTest(name = "{0}: {1} row(s)")
    @DisplayName("the fallback of a spent budget closes a condition hold, and no other condition")
    @CsvSource({"precondition_unmet, 1", "job_incomplete, 0"})
    void fallbackClosesAConditionHold(String kind, int expected) {
        fallBackFrom(kind);

        var rows = store.snapshot().waitRows();
        assertEquals(expected, rows.size(), "only a hold of the operator leaves a row");
        assertTrue(rows.stream().allMatch(row -> row.waitReason() == WaitReason.CONDITION_HOLD
                && row.startedAt().equals(T0) && row.durationMs() == 90_000L), "the row spans the hold");
    }

    @Test
    @DisplayName("the fallback is taken beside metrics that are no document, which stay as they are")
    void fallbackBesideBrokenMetrics() throws Exception {
        Files.createDirectories(store.store().getParent());
        Files.writeString(store.store(), "{");

        fallBackFrom("precondition_unmet");

        assertEquals("execute.fallback", statuses.read().orElseThrow().state(), "the plan leaves the hold");
        assertEquals("{", Files.readString(store.store()), "the broken file stays as it is");
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                CoreLogMessages.WARN.HOLD_WAIT_UNRECORDED.resolveIdentifierString());
    }

    /** Raises the condition, lets 90 seconds pass and takes the fallback. */
    private void fallBackFrom(String kind) {
        var fixtures = new EngineFixtures();
        var engine = engine(fixtures, plan("execute.wait", """
                state execute.wait
                    link next proceed ()
                        do test.proceed
                            done -> completed
                            failed -> execute.fallback
                state execute.fallback
                    link next proceed ()
                        do test.proceed
                            done -> completed
                            failed -> handed_back
                """), waits(SleepSpans.NONE));
        startCommitted(engine);
        commit(transaction -> statuses.write(transaction,
                engine.raise(statuses.read().orElseThrow(), kind, Map.of()).status()));
        fixtures.clock.tick(Duration.ofSeconds(90));
        commit(transaction -> engine.unwindToFallback(statuses.read().orElseThrow(), "execute.fallback", statuses,
                transaction, history()));
    }

    @Test
    @DisplayName("the matched control of a transition that is no wait appends no row")
    void noWaitNoRow() {
        var fixtures = new EngineFixtures();
        var unit = plan("execute.simple", CONTROL_PLAN);
        var waits = waits(SleepSpans.NONE);
        var engine = engine(fixtures, unit, waits);
        var lock = LockDoubles.holdingEverything();
        var start = ScopeTransaction.open(lock, scope, audit, Clock.fixed(T0, ZoneOffset.UTC));
        engine.start(JournalScopeType.PLAN, PLAN_ID, statuses, start, history());
        start.commit();
        lock.close();

        assertTrue(store.snapshot().waitRows().isEmpty(), "a transition that is no wait appends nothing");
    }

    @Test
    @DisplayName("the seam called for each of the six remaining reasons appends one row of that reason")
    void seamReadyForRemainingReasons() {
        var waits = waits(SleepSpans.NONE);
        var reasons = List.of(WaitReason.CI, WaitReason.MERGE_QUEUE, WaitReason.MERGE_MUTEX,
                WaitReason.PROVIDER_RATE_LIMIT, WaitReason.PREREQUISITE, WaitReason.REVIEW_BOT_WINDOW);
        for (var index = 0; index < reasons.size(); index++) {
            var reason = reasons.get(index);
            var startAt = T0.plusSeconds(100L * index);
            commit(transaction -> waits.open(reason, MetricsRow.Phase.PHASE_5_EXECUTE, startAt)
                    .close(transaction, startAt.plusSeconds(5)));
        }

        var rows = store.snapshot().waitRows();
        assertAll(
                () -> assertEquals(reasons, rows.stream().map(WaitRow::waitReason).toList(),
                        "the seam appends one row for each remaining reason"),
                () -> assertTrue(rows.stream().allMatch(row -> row.durationMs() == 5_000L),
                        "each seam row carries its span"),
                () -> assertEquals(WaitReason.REVIEW_BOT_WINDOW.deliberate(), rows.getLast().deliberate(),
                        "the deliberate flag is the reason's"));
    }

    @Test
    @DisplayName("a sleep span inside the wait becomes an asleep slice and the rest keeps the wait reason")
    void sleepSpanSlicesWait() {
        SleepSpans spans = createMock(SleepSpans.class);
        expect(spans.spans()).andReturn(List.of(
                new SleepSpan(T0.plusSeconds(10), Duration.ofSeconds(10), T0.plusSeconds(20))));
        replay(spans);
        var waits = waits(spans);

        commit(transaction -> waits.open(WaitReason.BUILD, MetricsRow.Phase.PHASE_5_EXECUTE, T0)
                .close(transaction, T0.plusSeconds(30)));

        var rows = store.snapshot().waitRows();
        assertAll(
                () -> assertEquals(List.of(WaitReason.BUILD, WaitReason.ASLEEP, WaitReason.BUILD),
                        rows.stream().map(WaitRow::waitReason).toList(), "the sleep span becomes an asleep slice"),
                () -> assertEquals(List.of(10_000L, 10_000L, 10_000L),
                        rows.stream().map(WaitRow::durationMs).toList(), "the slices are contiguous"),
                () -> assertEquals(T0, rows.getFirst().startedAt(), "the first slice starts at the wait"),
                () -> assertEquals(T0.plusSeconds(10), rows.get(1).startedAt(), "the asleep slice starts at the span"),
                () -> assertEquals(T0.plusSeconds(20), rows.get(2).startedAt(), "the wait resumes after the span"),
                () -> assertFalse(rows.getFirst().deliberate(), "the own slice keeps the wait's flag"),
                () -> assertTrue(rows.get(1).deliberate(), "the asleep slice is deliberate"),
                () -> assertEquals(30_000L, rows.stream().mapToLong(WaitRow::durationMs).sum(),
                        "the slices sum to the wait"));
    }

    @Test
    @DisplayName("a wait shorter than one millisecond appends nothing and a backward clock step closes it cleanly")
    void shortAndBackwardWait() {
        var waits = waits(SleepSpans.NONE);
        var shortWait = waits.open(WaitReason.BUILD, MetricsRow.Phase.PHASE_5_EXECUTE, T0);
        var shortRows = withoutCommit(transaction -> shortWait.close(transaction, T0.plusNanos(500_000)));
        var backward = waits.open(WaitReason.GIT, MetricsRow.Phase.PHASE_5_EXECUTE, T0);
        var backwardRows = withoutCommit(transaction -> backward.close(transaction, T0.minusSeconds(1)));

        assertAll(
                () -> assertTrue(shortRows.isEmpty(), "a wait shorter than one millisecond appends no row"),
                () -> assertFalse(shortWait.isOpen(), "the short wait is closed"),
                () -> assertTrue(backwardRows.isEmpty(), "a backward clock step produces no negative interval"),
                () -> assertFalse(backward.isOpen(), "the backward wait is closed"),
                () -> assertThrows(IllegalStateException.class,
                        () -> withoutCommit(transaction -> backward.close(transaction, T0.plusSeconds(1))),
                        "a wait ends at most once"),
                () -> assertTrue(store.snapshot().waitRows().isEmpty(), "neither wait appended a row"));
    }

    /** An engine whose clock moves with every reading, as a real one does while an advance runs. */
    private WorkflowEngine movingEngine(EngineFixtures fixtures, WorkflowDefinition unit) {
        var ports = WorkflowEngine.Ports.builder()
                .jobs(fixtures.jobStarter)
                .tasks(fixtures.taskCreator)
                .questions(fixtures.questionReader)
                .clock(() -> fixtures.clock.tick(Duration.ofMillis(100)))
                .ids(fixtures.ids)
                .waits(waits(SleepSpans.NONE))
                .build();
        return fixtures.engine(unit, ports);
    }

    private PlanTime.Inputs timeInputs(Instant asOf, String state, WaitReason reason) {
        return PlanTime.Inputs.builder()
                .status(statuses.read().orElseThrow())
                .history(history.read().records())
                .waitRows(store.snapshot().waitRows())
                .queueTasks(List.of())
                .sleepSpans(List.of())
                .holds(List.of())
                .stateWaits(line -> line.node().equals(state) ? StateWait.forReason(reason) : StateWait.NONE)
                .awaitedReviewers(List.of())
                .asOf(asOf)
                .build();
    }

    @Test
    @DisplayName("the records of a wait the engine left leave nothing unmeasured while its clock moves on")
    void recordedWaitLeavesNothingUnmeasured() {
        var fixtures = new EngineFixtures();
        var engine = movingEngine(fixtures, plan("execute.wait", OPERATOR_PLAN));
        startCommitted(engine);
        fixtures.clock.tick(Duration.ofSeconds(30));
        advanceCommitted(engine, new EngineEvent.OperatorAct("execute.wait", "proceed"));

        var time = PlanTime.of(timeInputs(fixtures.clock.now(), "execute.wait", WaitReason.OPERATOR_WAIT));
        var row = store.snapshot().waitRows().getFirst();

        assertAll("the time of the plan the engine drove",
                () -> assertEquals(Optional.empty(), time.split().unmeasuredPart(), "the wait has its record"),
                () -> assertEquals(Duration.ofMillis(row.durationMs()), time.split().time(TimeGroup.OPERATOR),
                        "the operator's time is that of the row"));
    }

    @Test
    @DisplayName("an open composite state names itself as the subject, because it is bound to no job of its own")
    void compositeStateNamesItself() {
        var fixtures = new EngineFixtures();
        startCommitted(movingEngine(fixtures, plan("execute.backoff", BACKOFF_PLAN)));

        var now = PlanTime.nowOf(timeInputs(fixtures.clock.now(), "execute.backoff", WaitReason.CI)).orElseThrow();

        assertEquals(new PlanTime.Subject(PlanTime.Subject.Kind.STATE, null, null),
                now.firstWait().orElseThrow().subject(), "the state is the subject of its wait");
    }

    private <T> T withoutCommit(Function<ScopeTransaction, T> work) {
        var lock = LockDoubles.holdingEverything();
        var transaction = ScopeTransaction.open(lock, scope, audit, Clock.fixed(T0, ZoneOffset.UTC));
        try {
            return work.apply(transaction);
        } finally {
            lock.close();
        }
    }
}
