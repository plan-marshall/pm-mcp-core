/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.isNull;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.easymock.CaptureType;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.log.CoreLogMessages;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.store.AuditRecord;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.PlanHistory;
import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SleepSpan;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WaitRow;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.start.StalledScopeDetector.Cause;
import de.planmarshall.runtime.start.StalledScopeDetector.EndedStall;
import de.planmarshall.runtime.start.StalledScopeDetector.OperatorPort;
import de.planmarshall.runtime.start.StalledScopeDetector.StalledHold;
import de.planmarshall.runtime.test.AuditSinkDoubles;

/**
 * The wait row of a stall that ended. The phase, the state and the ids are the fixture's contract.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Stall wait rows")
class StallWaitRowsTest {

    private static final String PROJECT = "project-a";
    private static final String PLAN = "plan-a";
    private static final String PHASE = "phase-5-execute";

    @TempDir
    Path base;

    private Instant since;
    private Instant foundAt;
    private Instant endedAt;
    private LockManager locks;
    private AuditSink audit;
    private MetricsStore metrics;

    @BeforeEach
    void createStores() {
        since = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        foundAt = since.plusSeconds(700);
        endedAt = since.plusSeconds(Generators.longs(3_600, 86_400).next());
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
        locks = new FileLockManager(audit);
        metrics = new MetricsStore(scope());
    }

    private JournalScope scope() {
        return JournalScope.plan(base, PROJECT, PLAN);
    }

    private void storePlan(String phase, @Nullable PlanOutcome outcome) throws IOException {
        storePlan(phase, outcome, null);
    }

    private void storePlan(String phase, @Nullable PlanOutcome outcome, @Nullable PlanPauseRecord pause)
            throws IOException {
        var scope = scope();
        Files.createDirectories(scope.journalFile().getParent());
        var status = WorkflowStatus.builder().scopeType(JournalScopeType.PLAN).scopeId(PLAN).phase(phase)
                .state("execute.review").callStack(List.of()).policyCounters(Map.of()).waiverRequests(List.of())
                .retryCounters(RetryCounters.empty()).activeJobs(Map.of()).activeTasks(Map.of()).outcome(outcome)
                .pause(pause)
                .createdAt(since).phaseEnteredAt(since).updatedAt(endedAt).retained(Map.of()).build();
        commit(write -> new WorkflowStatusStore(scope).write(write, status));
    }

    private void commit(Consumer<ScopeTransaction> change) {
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope().lockKey());
            var write = ScopeTransaction.open(lock, scope(), audit, Clock.fixed(since, ZoneOffset.UTC));
            change.accept(write);
            write.commit();
        }
    }

    /** Appends the entry of the plan into a state of the phase. */
    private void entered(long seq, String phase, Instant at) {
        commit(write -> new PlanHistory(scope()).append(write, PlanHistoryLine.builder()
                .formatVersion(PlanHistoryLine.FORMAT_VERSION).seq(seq).event(PlanHistoryLine.Event.ENTERED)
                .node("execute.review").callPath(List.of()).phase(phase).instanceVersion(1).at(at).build()));
    }

    private StallWaitRows rows(List<SleepSpan> spans) {
        return new StallWaitRows(base, PROJECT, locks, audit, Clock.fixed(endedAt, ZoneOffset.UTC), () -> spans);
    }

    private EndedStall ended(AuditRecord.Scope type, String scopeId) {
        var hold = StalledHold.builder().scopeType(type).scopeId(scopeId).state("execute.review")
                .cause(Cause.NO_PROGRESS).idleSince(since).idleSeconds(Duration.between(since, endedAt).toSeconds())
                .callPath(List.of()).build().toHold();
        return new EndedStall(hold, foundAt, endedAt);
    }

    private EndedStall ended() {
        return ended(AuditRecord.Scope.PLAN, PLAN);
    }

    private static WaitRow row(WaitReason reason, Instant from, Instant to) {
        return WaitRow.builder().phase(MetricsRow.Phase.PHASE_5_EXECUTE).waitReason(reason)
                .deliberate(reason.deliberate()).durationMs(Duration.between(from, to).toMillis()).startedAt(from)
                .build();
    }

    @Test
    @DisplayName("an ended stall writes one row, and announcing it again writes no second one")
    void writesOneRow() throws Exception {
        // the plan has moved on: the row belongs to the phase it was stalled in
        storePlan("phase-6-finalize", null);
        entered(1, PHASE, since);
        entered(2, "phase-6-finalize", endedAt);

        rows(List.of()).write(ended());
        rows(List.of()).write(ended());

        assertEquals(List.of(row(WaitReason.STALLED, since, endedAt)), metrics.snapshot().waitRows(),
                "the stall has exactly one row");
    }

    @Test
    @DisplayName("the row ends with the first step after the stall, not with the last one before the read")
    void endsWithTheFirstStep() throws Exception {
        var resumed = foundAt.plusSeconds(60);
        storePlan(PHASE, null);
        entered(1, PHASE, since);
        entered(2, PHASE, resumed);
        entered(3, PHASE, resumed.plusSeconds(600));

        rows(List.of()).write(ended());

        assertEquals(List.of(row(WaitReason.STALLED, since, resumed)), metrics.snapshot().waitRows(),
                "the work after the stall is not the operator's");
    }

    @Test
    @DisplayName("a pause asked for under the stall ends its row")
    void endsWithThePause() throws Exception {
        var requested = foundAt.plusSeconds(60);
        storePlan(PHASE, null, new PlanPauseRecord(PlanPauseRecord.AFTER_TASK, requested, requested,
                PlanPauseRecord.CLI, null));

        rows(List.of()).write(ended());

        assertEquals(List.of(row(WaitReason.STALLED, since, requested)), metrics.snapshot().waitRows(),
                "the pause is no part of the stall");
    }

    @Test
    @DisplayName("a wait that opened under the stall ends its row, and a sleep does not")
    void endsWithTheNextWait() throws Exception {
        var slept = row(WaitReason.ASLEEP, foundAt.plusSeconds(30), foundAt.plusSeconds(40));
        var opened = row(WaitReason.CI, foundAt.plusSeconds(60), foundAt.plusSeconds(90));
        storePlan(PHASE, null);
        commit(write -> metrics.append(write, List.of(slept, opened)));

        rows(List.of()).write(ended());

        assertEquals(row(WaitReason.STALLED, since, opened.startedAt()), metrics.snapshot().waitRows().getLast(),
                "the stall ends where the next wait begins");
    }

    @Test
    @DisplayName("a finer instant than the metrics keep is recognised when the release is announced again")
    void recognisesAFinerInstant() throws Exception {
        since = since.plusNanos(1_000L * Generators.integers(1, 999).next());
        storePlan(PHASE, null);

        rows(List.of()).write(ended());
        rows(List.of()).write(ended());

        assertEquals(1, metrics.snapshot().waitRows().size(), "the second announcement adds no row");
    }

    @Test
    @DisplayName("a stall released without progress and found again gets a row for the rest of it")
    void continuesARecordedStall() throws Exception {
        storePlan(PHASE, null);
        var last = endedAt;

        endedAt = foundAt.plusSeconds(60);
        rows(List.of()).write(ended());
        var released = endedAt;
        endedAt = last;
        rows(List.of()).write(ended());

        assertEquals(List.of(row(WaitReason.STALLED, since, released), row(WaitReason.STALLED, released, last)),
                metrics.snapshot().waitRows(), "no part of the stall is lost or counted twice");
    }

    @Test
    @DisplayName("a stall an act released and reported leaves its row, and no second report")
    void actReleasedStallLeavesItsRow() throws Exception {
        storePlan(PHASE, null);
        var ended = ended();
        HoldReleaseDedupe.markActReleased(PROJECT, ended.hold());

        new HoldReleasedReport(PROJECT, (kind, from, subject, body, detail) -> {
            throw new IllegalStateException("the act wrote the report");
        }, createNiceMock(OperatorPort.class), rows(List.of())).holdReleased(ended, StalledScopeDetector.HOLD_RELEASED);

        assertEquals(1, metrics.snapshot().waitRows().size(), "the act's release leaves the row too");
    }

    @Test
    @DisplayName("a sleep inside the stall is a row of its own, and announcing it again adds nothing")
    void cutsTheSleepOut() throws Exception {
        storePlan(PHASE, null);
        var slept = new SleepSpan(since.plusSeconds(600), Duration.ofSeconds(300), since.plusSeconds(900));

        rows(List.of(slept)).write(ended());
        rows(List.of()).write(ended());

        assertEquals(List.of(row(WaitReason.STALLED, since, since.plusSeconds(600)),
                        row(WaitReason.ASLEEP, since.plusSeconds(600), since.plusSeconds(900)),
                        row(WaitReason.STALLED, since.plusSeconds(900), endedAt)),
                metrics.snapshot().waitRows(), "the sleep is cut out of the stall once");
    }

    @Test
    @DisplayName("a sleep at the end of the stall is recorded once, also when the release is announced again")
    void recordsATrailingSleepOnce() throws Exception {
        storePlan(PHASE, null);
        var asleepAt = endedAt.minusSeconds(300);
        var slept = new SleepSpan(asleepAt, Duration.ofSeconds(300), endedAt);

        rows(List.of(slept)).write(ended());
        rows(List.of(slept)).write(ended());

        assertEquals(List.of(row(WaitReason.STALLED, since, asleepAt), row(WaitReason.ASLEEP, asleepAt, endedAt)),
                metrics.snapshot().waitRows(), "neither slice is added a second time");
    }

    @Test
    @DisplayName("a lock that cannot be taken costs the row and not the report of the release")
    void lockFaultCostsTheRowOnly() throws Exception {
        storePlan(PHASE, null);
        locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andThrow(new IllegalStateException("the lock file is held"));
        ReportSink reports = createMock(ReportSink.class);
        expect(reports.report(eq(ReportKind.PLAN_HOLD_RELEASED), anyObject(), anyObject(), anyObject(), isNull()))
                .andReturn(null);
        replay(locks, reports);

        new HoldReleasedReport(PROJECT, reports, createNiceMock(OperatorPort.class), rows(List.of()))
                .holdReleased(ended(), StalledScopeDetector.HOLD_RELEASED);

        verify(locks, reports);
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                CoreLogMessages.WARN.HOLD_WAIT_UNRECORDED.resolveIdentifierString());
    }

    @Test
    @DisplayName("an ended plan, an epic and a plan that is gone get no row")
    void writesNoRow() throws Exception {
        storePlan("aborted", PlanOutcome.ABANDONED);

        rows(List.of()).write(ended());
        rows(List.of()).write(ended(AuditRecord.Scope.EPIC, "epic-a"));
        rows(List.of()).write(ended(AuditRecord.Scope.PLAN, "plan-gone"));

        assertAll("the stalls without a row",
                () -> assertEquals(List.of(), metrics.snapshot().waitRows(), "the end closed the row of its plan"),
                () -> assertFalse(Files.exists(JournalScope.plan(base, PROJECT, "plan-gone").journalFile().getParent()),
                        "a plan that is gone is not created again"));
    }

    @Test
    @DisplayName("metrics that cannot be read stay as they are, and the loss is logged")
    void unreadableMetrics() throws Exception {
        storePlan(PHASE, null);
        Files.writeString(metrics.store(), "{");

        rows(List.of()).write(ended());

        assertEquals("{", Files.readString(metrics.store()), "the broken file stays as it is");
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                CoreLogMessages.WARN.HOLD_WAIT_UNRECORDED.resolveIdentifierString());
    }

    @Test
    @DisplayName("a journal that cannot be read costs the row and not the report of the release")
    void unreadableJournal() throws Exception {
        storePlan(PHASE, null);
        Files.writeString(scope().journalFile(), "{");

        assertDoesNotThrow(() -> rows(List.of()).write(ended()), "the release goes on without the row");

        assertEquals(List.of(), metrics.snapshot().waitRows(), "no row is written beside an open journal");
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                CoreLogMessages.WARN.HOLD_WAIT_UNRECORDED.resolveIdentifierString());
    }
}
