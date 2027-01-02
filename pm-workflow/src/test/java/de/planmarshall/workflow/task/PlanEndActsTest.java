/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.task;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.Serial;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import org.easymock.EasyMock;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.planmarshall.core.log.CoreLogMessages;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord.Status;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.EpicToldPort;
import de.planmarshall.core.spi.HoldIntervals;
import de.planmarshall.core.spi.ScopeEnd;
import de.planmarshall.core.spi.SleepSpans;
import de.planmarshall.core.spi.WorkerEndPort;
import de.planmarshall.core.store.EpicLinkage;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.LessonFrontMatter.Category;
import de.planmarshall.core.store.LessonFrontMatter.Provenance;
import de.planmarshall.core.store.LessonFrontMatter.Remedy;
import de.planmarshall.core.store.LessonId;
import de.planmarshall.core.store.LessonResolution;
import de.planmarshall.core.store.LessonStore;
import de.planmarshall.core.store.LessonSubmission;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.MessageEvent;
import de.planmarshall.core.store.MetricsCodec;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.PlanArchiveRecovery;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.QueuedRevision;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SleepSpan;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WaitRow;
import de.planmarshall.core.store.WaiverRequest;
import de.planmarshall.core.store.WaiverRequestOutcome;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.epic.EpicPlanFollow;
import de.planmarshall.workflow.epic.PlanFollow;
import de.planmarshall.workflow.log.WorkflowLogMessages;
import de.planmarshall.workflow.plan.PlanTime;
import de.planmarshall.workflow.plan.StateWaits;
import de.planmarshall.workflow.plan.TimeGroup;
import de.planmarshall.workflow.task.PlanEndActs.Decision;
import de.planmarshall.workflow.task.PlanEndActs.Ended;
import de.planmarshall.workflow.task.PlanEndActs.Prepared;
import de.planmarshall.workflow.task.PlanEndActs.PullRequestDisposition;
import de.planmarshall.workflow.task.PlanEndActs.Refused;
import de.planmarshall.workflow.testing.ScopeQuestions;

/**
 * The operator's end of a plan and the end transaction behind it (PM-WF-23; State Catalogue § Cancelling and Abandoning
 * Archive): the classification by the plan's activity and pending condition, the required reason, the refusal of an
 * ended plan, the confirmation facts, the typed outcome archived with its reason, the crash between the status write and
 * the move that the archive recovery finishes, the released lesson claim and the matched control of a plan that claimed
 * none, and the release of a paused plan as {@code released}.
 * <p>
 * The plan and project ids, the channel, the device id, the lesson id and the instants are the fixture's contract.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Plan end acts")
class PlanEndActsTest {

    private static final String PROJECT = "project-a";
    private static final String PLAN = TaskFixtures.PLAN;
    private static final String EPIC = "epic-a";
    private static final String OTHER_PLAN = "plan-other";
    private static final String DEVICE = "dev-0123456789ab";
    private static final String RUNNING_PHASE = "phase-5-execute";
    private static final String ENDED_PHASE = "aborted";
    private static final String STATE = "execute.first";
    private static final String REASON = "the operator moved on";
    private static final String QUEUE_TASK = "qt-0000000000000001";
    private static final Instant AT = Instant.parse("2026-12-14T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);

    @TempDir
    Path base;

    private TestLocks locks;
    private List<AuditEvent> events;
    private ReportSink reports;
    private TaskProtocol protocol;
    private QueueStore queue;
    private PlanEndActs acts;

    @BeforeEach
    void setUp() {
        TaskFixtures.reseed();
        locks = new TestLocks();
        events = new ArrayList<>();
        reports = createMock(ReportSink.class);
        queue = QueueStore.ofProject(base, PROJECT, locks);
        protocol = TaskProtocol.builder(queue, locks).build();
        acts = new PlanEndActs(base, PROJECT, locks, events::add, CLOCK, protocol, idlePort(), reports);
    }

    private EpicQueueStore epicRows() {
        var directory = base.resolve("epics").resolve(EPIC);
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new EpicQueueStore(directory, LockKey.epic(base, PROJECT, EPIC), locks);
    }

    private static EpicQueueRow runningRow(int position) {
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION).planId(PLAN).ordinal("PLAN-" + PLAN).position(position)
                .status(EpicQueueRow.Status.RUNNING).prerequisites(List.of())
                .declaredSurface(new EpicQueueRow.DeclaredSurface(List.of(PLAN + ".java"), List.of()))
                .specSection("surface-check").doneWhen("the row follows the plan to its end")
                .stagedAt(AT).updatedAt(AT).build();
    }

    private static WorkerEndPort idlePort() {
        WorkerEndPort workers = createMock(WorkerEndPort.class);
        var ended = new WorkerEndPort.EndResult.Ended(0);
        // EasyMock's default for a non-void method is not used: the port answers an ended plan with no jobs.
        expectEnded(workers, ended);
        replay(workers);
        return workers;
    }

    private static void expectEnded(WorkerEndPort workers, WorkerEndPort.EndResult.Ended ended) {
        EasyMock.expect(workers.end(EasyMock.anyObject())).andReturn(ended).anyTimes();
    }

    /**
     * Expects the one {@code plan.ended} report with its exact origin, argument maps and detail (PLAN-CL-17 D8): a
     * report with a wrong outcome or reason no longer passes.
     */
    private void expectReportOnce(String outcome, String reason) {
        EasyMock.expect(reports.report(EasyMock.eq(ReportKind.PLAN_ENDED),
                EasyMock.eq(ReportFrom.plan(PROJECT, PLAN)),
                EasyMock.eq(Map.of("plan_id", PLAN)),
                EasyMock.eq(Map.of("outcome", outcome, "reason", reason)),
                EasyMock.eq(ReportKind.PLAN_ENDED.detailPath(PLAN)))).andReturn(null);
    }

    private void writeStatus(WorkflowStatus status) {
        var store = new WorkflowStatusStore(scope());
        try {
            Files.createDirectories(store.store().getParent());
            Files.write(store.store(), WorkflowStatusCodec.write(status));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private JournalScope scope() {
        return JournalScope.plan(base, PROJECT, PLAN);
    }

    private WorkflowStatus readStatus() {
        return new WorkflowStatusStore(scope()).read().orElseThrow();
    }

    private WorkflowStatus status(String phase, @Nullable PlanPauseRecord pause,
            WorkflowStatus.@Nullable PendingCondition condition, @Nullable PlanOutcome outcome) {
        return WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(PLAN)
                .phase(phase)
                .state(STATE)
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .outcome(outcome)
                .pause(pause)
                .pendingCondition(condition)
                .createdAt(AT)
                .phaseEnteredAt(AT)
                .updatedAt(AT)
                .retained(Map.of())
                .build();
    }

    private static PlanPauseRecord pause(@Nullable Instant reachedAt) {
        return new PlanPauseRecord(PlanPauseRecord.AFTER_TASK, AT, reachedAt, PlanPauseRecord.CLI, null);
    }

    private static WorkflowStatus.PendingCondition integrityHold() {
        return integrityHold(AT);
    }

    private static WorkflowStatus.PendingCondition integrityHold(Instant raisedAt) {
        return WorkflowStatus.PendingCondition.builder()
                .kind("integrity_breach")
                .remedyAttempts(0)
                .integrities(List.of(WorkflowStatus.Integrity.builder()
                        .kind("store_tampered")
                        .store("mcp/status.json")
                        .recordedDigest("0".repeat(64))
                        .currentDigest("1".repeat(64))
                        .parts(List.of())
                        .build()))
                .facts("{}")
                .raisedAt(raisedAt)
                .build();
    }

    private Decision prepare(String reason) {
        return acts.prepare(PLAN, reason, ScopeEnd.Channel.CLI, null, PullRequestDisposition.LEAVE_OPEN, AT, false);
    }

    private Ended end() {
        return acts.end(PLAN, REASON, ScopeEnd.Channel.CLI, null, PullRequestDisposition.CLOSE_WITH_COMMENT, AT);
    }

    private static List<WaitRow> waitRows(Ended.Done ended) {
        var metrics = ended.archiveDirectory().resolve(MetricsStore.FILE_NAME);
        return Files.exists(metrics) ? MetricsCodec.read(metrics, readBytes(metrics)).waitRows() : List.of();
    }

    /** The time of an ended plan as its archive tells it: the archived status and the wait rows, with no history. */
    private static PlanTime timeOf(Ended.Done ended) {
        var mcp = ended.archiveDirectory().resolve("mcp");
        var status = WorkflowStatusCodec.read(mcp.resolve("status.json"), readBytes(mcp.resolve("status.json")));
        var rows = waitRows(ended);
        return PlanTime.of(PlanTime.Inputs.builder().status(status).history(List.of()).waitRows(rows)
                .queueTasks(List.of()).sleepSpans(List.of()).holds(List.of())
                .stateWaits(_ -> StateWaits.StateWait.NONE).awaitedReviewers(List.of()).asOf(AT).build());
    }

    private static Duration sum(PlanTime.Split split) {
        return split.groups().values().stream().reduce(Duration.ZERO, Duration::plus)
                .plus(split.unmeasuredPart().map(PlanTime.Unmeasured::time).orElse(Duration.ZERO));
    }

    @Test
    @DisplayName("a plan cancelled in a pause of three days reports three days paused")
    void endClosesTheRowOfAPause() {
        var reached = AT.minus(Duration.ofDays(3));
        var created = reached.minusSeconds(Generators.integers(60, 3600).next());
        writeStatus(status(RUNNING_PHASE, new PlanPauseRecord(PlanPauseRecord.AFTER_TASK, reached, reached,
                PlanPauseRecord.CLI, null), null, null).toBuilder().createdAt(created).phaseEnteredAt(created)
                .build());
        expectReportOnce("abandoned", REASON);
        replay(reports);

        var time = timeOf(assertInstanceOf(Ended.Done.class, end(), "the paused plan ends"));

        assertAll("the pause the end closed",
                () -> assertEquals(Duration.ofDays(3), time.split().time(TimeGroup.PAUSED),
                        "the pause counts as paused"),
                () -> assertEquals(Duration.between(created, AT), sum(time.split()),
                        "the groups add up to the span"));
    }

    @Test
    @DisplayName("a plan cancelled in an integrity hold reports the hold as the operator's time")
    void endClosesTheRowOfAnIntegrityHold() {
        var held = Duration.ofSeconds(Generators.integers(60, 86_400).next());
        var created = AT.minus(held).minusSeconds(Generators.integers(60, 3600).next());
        writeStatus(status(RUNNING_PHASE, null, integrityHold(AT.minus(held)), null)
                .toBuilder().createdAt(created).phaseEnteredAt(created).build());
        expectReportOnce("aborted", REASON);
        replay(reports);

        var time = timeOf(assertInstanceOf(Ended.Done.class, end(), "the held plan is ended"));

        assertAll("the hold the end closed",
                () -> assertEquals(held, time.split().time(TimeGroup.OPERATOR), "the hold is the operator's time"),
                () -> assertEquals(List.of(WaitReason.INTEGRITY_HOLD),
                        time.reasons().stream().map(PlanTime.ReasonTime::reason).toList(),
                        "the hold is the one recorded reason"),
                () -> assertEquals(Duration.between(created, AT), sum(time.split()),
                        "the groups add up to the span"));
    }

    @Test
    @DisplayName("a plan that is paused and held ends, and both waits are recorded")
    void endClosesAPauseAndAHoldTogether() {
        var paused = Duration.ofSeconds(Generators.integers(7200, 86_400).next());
        var held = Duration.ofSeconds(Generators.integers(60, 3600).next());
        var reached = AT.minus(paused);
        writeStatus(status(RUNNING_PHASE, new PlanPauseRecord(PlanPauseRecord.AFTER_TASK, reached, reached,
                PlanPauseRecord.CLI, null), integrityHold(AT.minus(held)), null).toBuilder().createdAt(reached)
                .phaseEnteredAt(reached).build());
        expectReportOnce("aborted", REASON);
        replay(reports);

        var done = assertInstanceOf(Ended.Done.class, end(), "the paused and held plan ends");

        assertEquals(Map.of(WaitReason.PAUSED, paused.toMillis(), WaitReason.INTEGRITY_HOLD, held.toMillis()),
                waitRows(done).stream().collect(Collectors.toMap(WaitRow::waitReason, WaitRow::durationMs)),
                "each wait has its row");
    }

    private static WorkflowStatus.PendingCondition condition(String kind, Instant raisedAt) {
        return WorkflowStatus.PendingCondition.builder().kind(kind).remedyAttempts(0).integrities(List.of())
                .facts("{}").raisedAt(raisedAt).build();
    }

    /** Ends the plan with acts that read the given stall, which a real runtime answers from its detector. */
    private Ended endStalled(Instant openedAt) {
        var stall = HoldIntervals.HoldInterval.builder().id("hold-1").kind("hold").openedAt(openedAt)
                .reason("stalled").build();
        return new PlanEndActs(base, PROJECT, locks, events::add, CLOCK, protocol, idlePort(), reports, null,
                SleepSpans.NONE, request -> PLAN.equals(request.planId()) ? List.of(stall) : List.of())
                .end(PLAN, REASON, ScopeEnd.Channel.CLI, null, PullRequestDisposition.LEAVE_OPEN, AT);
    }

    private static Map<WaitReason, Long> durations(Ended.Done done) {
        return waitRows(done).stream().collect(Collectors.toMap(WaitRow::waitReason, WaitRow::durationMs));
    }

    @Test
    @DisplayName("a plan cancelled under a condition hold reports the hold as the operator's time")
    void endClosesTheRowOfAConditionHold() {
        var held = Duration.ofSeconds(Generators.integers(60, 86_400).next());
        var created = AT.minus(held).minusSeconds(Generators.integers(60, 3600).next());
        writeStatus(status(RUNNING_PHASE, null, condition("precondition_unmet", AT.minus(held)), null)
                .toBuilder().createdAt(created).phaseEnteredAt(created).build());
        reports = createNiceMock(ReportSink.class);
        replay(reports);
        acts = new PlanEndActs(base, PROJECT, locks, events::add, CLOCK, protocol, idlePort(), reports);

        var done = assertInstanceOf(Ended.Done.class, end(), "the held plan is ended");

        assertAll("the hold the end closed",
                () -> assertEquals(Map.of(WaitReason.CONDITION_HOLD, held.toMillis()), durations(done),
                        "the hold has its one row"),
                () -> assertEquals(held, timeOf(done).split().time(TimeGroup.OPERATOR),
                        "the hold is the operator's time"));
    }

    @Test
    @DisplayName("a plan that ends under a condition the server remedies gets no row for it")
    void endWritesNoRowForARemediedCondition() {
        writeStatus(status(RUNNING_PHASE, null, condition("job_incomplete", AT.minusSeconds(60)), null));
        reports = createNiceMock(ReportSink.class);
        replay(reports);
        acts = new PlanEndActs(base, PROJECT, locks, events::add, CLOCK, protocol, idlePort(), reports);

        var done = assertInstanceOf(Ended.Done.class, end(), "the plan has to be ended");

        assertEquals(List.of(), waitRows(done), "the condition waits for no operator");
    }

    @Test
    @DisplayName("a plan that ends while it is stalled reports the stall from its last progress")
    void endClosesTheRowOfAStall() {
        var idle = Duration.ofSeconds(Generators.integers(600, 86_400).next());
        var progress = AT.minus(idle);
        writeStatus(status(RUNNING_PHASE, null, null, null).toBuilder().createdAt(progress).phaseEnteredAt(progress)
                .updatedAt(progress).build());
        reports = createNiceMock(ReportSink.class);
        replay(reports);

        var done = assertInstanceOf(Ended.Done.class, endStalled(progress), "the stalled plan is ended");

        assertEquals(Map.of(WaitReason.STALLED, idle.toMillis()), durations(done), "the stall has its one row");
    }

    @Test
    @DisplayName("a stall the plan has moved on from since gets no row at the end")
    void endIgnoresAnOutlivedStall() {
        var progress = AT.minusSeconds(600);
        writeStatus(status(RUNNING_PHASE, null, null, null).toBuilder().createdAt(progress).phaseEnteredAt(progress)
                .updatedAt(AT.minusSeconds(60)).build());
        reports = createNiceMock(ReportSink.class);
        replay(reports);

        var done = assertInstanceOf(Ended.Done.class, endStalled(progress), "the plan has to be ended");

        assertEquals(List.of(), waitRows(done), "a stall that is over is not the end's to record");
    }

    private void endsStalledSince(Instant progress) {
        writeStatus(status(RUNNING_PHASE, null, null, null).toBuilder().createdAt(progress).phaseEnteredAt(progress)
                .updatedAt(progress).build());
        reports = createNiceMock(ReportSink.class);
        replay(reports);
    }

    /** Writes a recorded stall into the metrics of the plan, as its release without progress leaves it. */
    private MetricsStore recordStall(Instant startedAt, Duration lasted) {
        var metrics = new MetricsStore(scope());
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope().lockKey());
            var write = ScopeTransaction.open(lock, scope(), events::add, CLOCK);
            metrics.append(write, WaitRow.builder().phase(MetricsRow.Phase.fromWireName(RUNNING_PHASE).orElseThrow())
                    .waitReason(WaitReason.STALLED).deliberate(false).durationMs(lasted.toMillis())
                    .startedAt(startedAt).build());
            write.commit();
        }
        return metrics;
    }

    @Test
    @DisplayName("a stall whose first part is recorded gets a row for the rest of it")
    void endContinuesARecordedStall() {
        var progress = AT.minusSeconds(3_600);
        endsStalledSince(progress);
        recordStall(progress, Duration.ofSeconds(1_200));

        var done = assertInstanceOf(Ended.Done.class, endStalled(progress), "the stalled plan is ended");

        assertEquals(List.of(1_200_000L, 2_400_000L), waitRows(done).stream().map(WaitRow::durationMs).toList(),
                "no part of the stall is counted twice");
    }

    @Test
    @DisplayName("a stalled plan with edited metrics ends, keeps the edit and logs the lost rows")
    void endBesideEditedMetrics() throws Exception {
        var progress = AT.minusSeconds(3_600);
        endsStalledSince(progress);
        var metrics = recordStall(progress, Duration.ofSeconds(1_200));
        var edited = Files.readString(metrics.store()).replace("1200000", "1100000");
        Files.writeString(metrics.store(), edited);

        var done = assertInstanceOf(Ended.Done.class, endStalled(progress), "the plan ends beside the edit");

        assertEquals(edited, Files.readString(done.archiveDirectory().resolve(MetricsStore.FILE_NAME)),
                "the edit is left for the digest check");
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WorkflowLogMessages.WARN.END_WAITS_UNRECORDED.resolveIdentifierString());
    }

    private static Stream<RuntimeException> unreadableHolds() {
        return Stream.of(new UncheckedIOException(new IOException("the holds are not readable")),
                new IllegalStateException("a release of the hold is in flight"));
    }

    @ParameterizedTest
    @MethodSource("unreadableHolds")
    @DisplayName("holds that cannot be read cost the row of the stall and not the end")
    void endWithoutReadableHolds(RuntimeException fault) {
        endsStalledSince(AT.minusSeconds(3_600));
        var failing = new PlanEndActs(base, PROJECT, locks, events::add, CLOCK, protocol, idlePort(), reports, null,
                SleepSpans.NONE, request -> {
                    throw fault;
                });

        var done = assertInstanceOf(Ended.Done.class, failing.end(PLAN, REASON, ScopeEnd.Channel.CLI, null,
                PullRequestDisposition.LEAVE_OPEN, AT), "the plan ends without the holds");

        assertEquals(List.of(), waitRows(done), "the stall is not known, so it has no row");
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                CoreLogMessages.WARN.HOLD_WAIT_UNRECORDED.resolveIdentifierString());
    }

    @Test
    @DisplayName("a held plan whose metrics are a directory ends and logs the lost rows")
    void endBesideMetricsThatAreNoFile() throws Exception {
        // a directory in the place of the file cannot be read at all
        Files.createDirectories(new MetricsStore(JournalScope.plan(base, PROJECT, PLAN)).store());
        writeStatus(status(RUNNING_PHASE, null, integrityHold(AT.minus(Duration.ofHours(1))), null));
        expectReportOnce("aborted", REASON);
        replay(reports);

        var done = assertInstanceOf(Ended.Done.class, end(), "the plan ends beside the directory");

        assertTrue(Files.isDirectory(done.archiveDirectory().resolve(MetricsStore.FILE_NAME)),
                "the directory stays as it is");
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WorkflowLogMessages.WARN.END_WAITS_UNRECORDED.resolveIdentifierString());
    }

    @Test
    @DisplayName("a held plan whose metrics cannot be read ends, keeps the file and logs the lost rows")
    void endBesideUnreadableMetrics() throws Exception {
        var metrics = new MetricsStore(JournalScope.plan(base, PROJECT, PLAN)).store();
        Files.createDirectories(metrics.getParent());
        // malformed JSON is the damage the hold is about
        Files.writeString(metrics, "{");
        writeStatus(status(RUNNING_PHASE, null, integrityHold(AT.minus(Duration.ofHours(1))), null));
        expectReportOnce("aborted", REASON);
        replay(reports);

        var done = assertInstanceOf(Ended.Done.class, end(), "the plan ends beside the damaged metrics");

        assertEquals("{", Files.readString(done.archiveDirectory().resolve(MetricsStore.FILE_NAME)),
                "the damaged file stays as it is");
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WorkflowLogMessages.WARN.END_WAITS_UNRECORDED.resolveIdentifierString());
    }

    @Test
    @DisplayName("the sleep of the machine is cut out of the row of a pause the end closes")
    void endCutsTheSleepOutOfThePause() {
        var reached = AT.minus(Duration.ofHours(10));
        var slept = new SleepSpan(AT.minus(Duration.ofHours(8)), Duration.ofHours(6), AT.minus(Duration.ofHours(2)));
        writeStatus(status(RUNNING_PHASE, new PlanPauseRecord(PlanPauseRecord.AFTER_TASK, reached, reached,
                PlanPauseRecord.CLI, null), null, null).toBuilder().createdAt(reached).phaseEnteredAt(reached)
                .build());
        expectReportOnce("abandoned", REASON);
        replay(reports);

        var measuring = new PlanEndActs(base, PROJECT, locks, events::add, CLOCK, protocol, idlePort(), reports, null,
                () -> List.of(slept));
        var ended = measuring.end(PLAN, REASON, ScopeEnd.Channel.CLI, null,
                PullRequestDisposition.CLOSE_WITH_COMMENT, AT);
        var time = timeOf(assertInstanceOf(Ended.Done.class, ended, "the paused plan ends"));

        assertAll("the pause around a sleep",
                () -> assertEquals(Duration.ofHours(4), time.split().time(TimeGroup.PAUSED),
                        "the time awake counts as paused"),
                () -> assertEquals(Duration.ofHours(6), time.split().time(TimeGroup.ASLEEP),
                        "the sleep counts as asleep"));
    }

    @Test
    @DisplayName("an end calls the epic follow with the plan outcome")
    void endCallsFollow() {
        writeStatus(status(RUNNING_PHASE, null, null, null));
        PlanFollow follow = createMock(PlanFollow.class);
        follow.onOutcome(EasyMock.eq(PLAN), EasyMock.eq(PlanOutcome.CANCELLED), EasyMock.eq(REASON),
                EasyMock.eq("cli"), EasyMock.isNull(), EasyMock.eq(AT));
        expectReportOnce("cancelled", REASON);
        replay(follow, reports);
        var withFollow = new PlanEndActs(base, PROJECT, locks, events::add, CLOCK, protocol, idlePort(), reports,
                follow);

        var ended = withFollow.end(PLAN, REASON, ScopeEnd.Channel.CLI, null, PullRequestDisposition.LEAVE_OPEN, AT);

        assertInstanceOf(Ended.Done.class, ended, "the end is carried out and told to the epic");
        verify(follow, reports);
    }

    @ParameterizedTest
    @EnumSource(value = PlanOutcome.class, names = {"CANCELLED", "ABANDONED"})
    @DisplayName("a cancel and an abandon move the queue row and append the inbox record after the act's commit")
    void endTellsTheEpicAfterItsCommit(PlanOutcome outcome) {
        writeStatus(status(RUNNING_PHASE, outcome == PlanOutcome.ABANDONED ? pause(AT) : null, null, null));
        var rows = epicRows();
        rows.create(PlanEndActsTest::runningRow);
        var endedWhenTold = new ArrayList<Boolean>();
        EpicToldPort port = createMock(EpicToldPort.class);
        EasyMock.expect(port.linkage(PLAN)).andReturn(EpicLinkage.State.ORCHESTRATED);
        EasyMock.expect(port.appendMessage(EasyMock.eq(AT),
                EasyMock.eq(new MessageEvent.Sender(MessageEvent.Scope.PLAN, PLAN)),
                EasyMock.eq(EpicPlanFollow.inboxKindFor(outcome).orElseThrow()), EasyMock.eq(REASON),
                EasyMock.anyString(), EasyMock.isNull())).andAnswer(() -> {
            endedWhenTold.add(!Files.exists(new WorkflowStatusStore(scope()).store()));
            return null;
        });
        expectReportOnce(outcome.wireName(), REASON);
        replay(port, reports);
        var withFollow = new PlanEndActs(base, PROJECT, locks, events::add, CLOCK, protocol, idlePort(), reports,
                new EpicPlanFollow(rows, port));

        var ended = withFollow.end(PLAN, REASON, ScopeEnd.Channel.CLI, null, PullRequestDisposition.LEAVE_OPEN, AT);

        assertAll("the end told to the epic",
                () -> assertInstanceOf(Ended.Done.class, ended, "the end is carried out"),
                () -> assertEquals(EpicPlanFollow.statusFor(outcome).orElseThrow(),
                        rows.read(PLAN).orElseThrow().status(), "the queue row takes the outcome's status"),
                () -> assertEquals(List.of(true), endedWhenTold,
                        "the epic is told after the commit and the archive"));
        verify(port, reports);
    }

    @Test
    @DisplayName("a follow that fails leaves the end carried out: tasks withdrawn, workers ended, report handed over")
    void failingFollowLeavesTheEndCarriedOut() {
        writeStatus(status(RUNNING_PHASE, null, null, null));
        PlanFollow follow = createMock(PlanFollow.class);
        follow.onOutcome(EasyMock.eq(PLAN), EasyMock.eq(PlanOutcome.CANCELLED), EasyMock.eq(REASON),
                EasyMock.eq("cli"), EasyMock.isNull(), EasyMock.eq(AT));
        expectLastCall().andThrow(new IllegalStateException("the epic could not be told"));
        expectReportOnce("cancelled", REASON);
        WorkerEndPort workers = createMock(WorkerEndPort.class);
        EasyMock.expect(workers.end(EasyMock.anyObject())).andReturn(new WorkerEndPort.EndResult.Ended(0)).once();
        replay(follow, reports, workers);
        var withFollow = new PlanEndActs(base, PROJECT, locks, events::add, CLOCK, protocol, workers, reports,
                follow);

        assertThrows(IllegalStateException.class, () -> withFollow.end(PLAN, REASON, ScopeEnd.Channel.CLI, null,
                PullRequestDisposition.LEAVE_OPEN, AT), "the failure of the follow reaches the caller");

        assertFalse(Files.exists(new WorkflowStatusStore(scope()).store()),
                "the ended plan is archived behind the failure");
        verify(follow, reports, workers);
    }

    @Test
    @DisplayName("a report that cannot be handed over does not keep the end from telling the epic")
    void failingReportStillTellsTheEpic() {
        writeStatus(status(RUNNING_PHASE, null, null, null));
        PlanFollow follow = createMock(PlanFollow.class);
        follow.onOutcome(EasyMock.eq(PLAN), EasyMock.eq(PlanOutcome.CANCELLED), EasyMock.eq(REASON),
                EasyMock.eq("cli"), EasyMock.isNull(), EasyMock.eq(AT));
        expectLastCall().once();
        EasyMock.expect(reports.report(EasyMock.eq(ReportKind.PLAN_ENDED), EasyMock.anyObject(),
                EasyMock.anyObject(), EasyMock.anyObject(), EasyMock.anyObject()))
                .andThrow(new UncheckedIOException(new IOException("the report journal cannot be written")));
        WorkerEndPort workers = createMock(WorkerEndPort.class);
        EasyMock.expect(workers.end(EasyMock.anyObject())).andReturn(new WorkerEndPort.EndResult.Ended(0)).once();
        replay(follow, reports, workers);
        var withFollow = new PlanEndActs(base, PROJECT, locks, events::add, CLOCK, protocol, workers, reports,
                follow);

        assertThrows(UncheckedIOException.class, () -> withFollow.end(PLAN, REASON, ScopeEnd.Channel.CLI, null,
                PullRequestDisposition.LEAVE_OPEN, AT), "the failure of the report reaches the caller");

        verify(follow, reports, workers);
    }

    @Test
    @DisplayName("when the report and the follow both fail, the caller sees the report's failure")
    void failingReportAndFollowKeepTheReportsFailure() {
        writeStatus(status(RUNNING_PHASE, null, null, null));
        var followFailure = new IllegalStateException("the epic could not be told");
        PlanFollow follow = createMock(PlanFollow.class);
        follow.onOutcome(EasyMock.eq(PLAN), EasyMock.eq(PlanOutcome.CANCELLED), EasyMock.eq(REASON),
                EasyMock.eq("cli"), EasyMock.isNull(), EasyMock.eq(AT));
        expectLastCall().andThrow(followFailure);
        EasyMock.expect(reports.report(EasyMock.eq(ReportKind.PLAN_ENDED), EasyMock.anyObject(),
                EasyMock.anyObject(), EasyMock.anyObject(), EasyMock.anyObject()))
                .andThrow(new UncheckedIOException(new IOException("the report journal cannot be written")));
        WorkerEndPort workers = createMock(WorkerEndPort.class);
        EasyMock.expect(workers.end(EasyMock.anyObject())).andReturn(new WorkerEndPort.EndResult.Ended(0)).once();
        replay(follow, reports, workers);
        var withFollow = new PlanEndActs(base, PROJECT, locks, events::add, CLOCK, protocol, workers, reports,
                follow);

        var thrown = assertThrows(UncheckedIOException.class, () -> withFollow.end(PLAN, REASON,
                        ScopeEnd.Channel.CLI, null, PullRequestDisposition.LEAVE_OPEN, AT),
                "the failure of the report reaches the caller");

        assertArrayEquals(new Throwable[]{followFailure}, thrown.getSuppressed(),
                "the follow's failure is suppressed in it");
        verify(follow, reports, workers);
    }

    @Test
    @DisplayName("a blank reason is refused before any status is read")
    void blankReasonIsRefused() {
        var thrown = assertThrows(IllegalArgumentException.class, () -> prepare(" "),
                "a blank reason is refused before the read");

        assertFalse(thrown.getMessage().isBlank(), "the refusal states the missing reason");
    }

    @Test
    @DisplayName("an ended plan is refused plan_ended")
    void endedPlanIsRefused() {
        writeStatus(status(ENDED_PHASE, null, null, PlanOutcome.CANCELLED));

        var decision = prepare(REASON);

        var refused = assertInstanceOf(Refused.class, decision, "an ended plan offers no end");
        assertEquals(PlanActRefusal.PLAN_ENDED, refused.refusal(), "the refusal is plan_ended");
    }

    @Test
    @DisplayName("with the released project handed in, a plan end is refused project_released first")
    void projectReleasedGoesFirst() {
        writeStatus(status(ENDED_PHASE, null, null, PlanOutcome.CANCELLED));

        var decision = acts.prepare(PLAN, REASON, ScopeEnd.Channel.CLI, null, PullRequestDisposition.LEAVE_OPEN, AT,
                true);

        var refused = assertInstanceOf(Refused.class, decision, "a released project offers no end");
        assertEquals(PlanActRefusal.PROJECT_RELEASED, refused.refusal(), "the refusal is project_released");
    }

    @Test
    @DisplayName("a running plan is cancelled and the confirmation names what it stops")
    void runningPlanIsCancelled() {
        writeStatus(status(RUNNING_PHASE, null, null, null));

        var decision = prepare(REASON);

        var prepared = assertInstanceOf(Prepared.class, decision, "a running plan offers its end");
        var confirmation = prepared.confirmation();
        assertAll("the confirmation",
                () -> assertEquals(PlanOutcome.CANCELLED, confirmation.outcome(),
                        "a running plan's end is cancelled"),
                () -> assertEquals(WorkflowStatus.Activity.RUNNING, confirmation.activity(),
                        "the confirmation names the running activity"),
                () -> assertEquals(STATE, confirmation.state(), "the confirmation names the state it stops"),
                () -> assertEquals(REASON, confirmation.reason(),
                        "the confirmation carries the operator's reason"),
                () -> assertEquals(PLAN, confirmation.planId(), "the confirmation names the plan"),
                () -> assertEquals(PullRequestDisposition.LEAVE_OPEN, confirmation.pullRequest(),
                        "the confirmation carries the pull request's fate"));
    }

    @Test
    @DisplayName("a paused plan is abandoned and the confirmation names the paused activity")
    void pausedPlanIsAbandoned() {
        writeStatus(status(RUNNING_PHASE, pause(AT), null, null));

        var decision = prepare("the paused plan is given up");

        var prepared = assertInstanceOf(Prepared.class, decision, "a paused plan offers its end");
        assertAll("the paused end",
                () -> assertEquals(PlanOutcome.ABANDONED, prepared.confirmation().outcome(),
                        "a paused plan's end is abandoned"),
                () -> assertEquals(WorkflowStatus.Activity.PAUSED, prepared.confirmation().activity(),
                        "the confirmation names the paused activity"));
    }

    @Test
    @DisplayName("a plan held by an integrity hold is aborted")
    void integrityHoldIsAborted() {
        writeStatus(status(RUNNING_PHASE, null, integrityHold(), null));

        var decision = prepare("the store was tampered with");

        var prepared = assertInstanceOf(Prepared.class, decision, "a held plan offers its end");
        assertEquals(PlanOutcome.ABORTED, prepared.confirmation().outcome(), "an integrity hold's end aborts");
    }

    @Test
    @DisplayName("a device on the cli channel is refused")
    void cliChannelRejectsDevice() {
        writeStatus(status(RUNNING_PHASE, null, null, null));

        var thrown = assertThrows(IllegalArgumentException.class,
                () -> acts.prepare(PLAN, REASON, ScopeEnd.Channel.CLI, DEVICE,
                        PullRequestDisposition.CLOSE_WITH_COMMENT, AT, false),
                "a device on the cli channel is refused");

        assertFalse(thrown.getMessage().isBlank(), "a cli act carrying a device is refused");
    }

    @Test
    @DisplayName("the end lets a queued revision lapse: the ended plan's status carries none")
    void endClearsTheQueuedRevision() {
        var queued = QueuedRevision.builder().chatId(CoreGenerators.chatIds().next().value()).turnId("t-0001")
                .subject(new QueuedRevision.Subject(QueuedRevision.SubjectKind.PLAN, PLAN))
                .applies(QueuedRevision.Applies.onStart()).build();
        writeStatus(status(RUNNING_PHASE, null, null, null).withQueuedRevision(queued));
        expectReportOnce("cancelled", REASON);
        replay(reports);

        var ended = assertInstanceOf(Ended.Done.class, end(), "the running plan ends");

        var file = ended.archiveDirectory().resolve("mcp/status.json");
        assertTrue(WorkflowStatusCodec.read(file, readBytes(file)).queued().isEmpty(),
                "the ended plan queues no revision");
    }

    @Test
    @DisplayName("the end writes the outcome, archives the plan and reports it once")
    void endArchivesWithItsOutcome() {
        writeStatus(status(RUNNING_PHASE, null, null, null));
        queue.create(TaskFixtures.queued(QUEUE_TASK, TaskFixtures.ROLE).build());
        expectReportOnce("cancelled", REASON);
        replay(reports);

        var ended = assertInstanceOf(Ended.Done.class, end(), "the running plan ends");

        var task = queue.read(QUEUE_TASK).orElseThrow();
        var archive = ended.archiveDirectory();
        var archived = WorkflowStatusCodec.read(archive.resolve("mcp/status.json"),
                readBytes(archive.resolve("mcp/status.json")));
        assertAll("the end",
                () -> assertEquals(PlanOutcome.CANCELLED, ended.confirmation().outcome(), "the end is cancelled"),
                () -> assertEquals("aborted", archived.phase(), "the plan's phase is aborted"),
                () -> assertEquals("plan.aborted", archived.state(), "the plan rests in plan.aborted"),
                () -> assertEquals(PlanOutcome.CANCELLED, archived.outcome(), "the outcome is written typed"),
                () -> assertNull(archived.terminalReason(), "terminal_reason stays the epic's"),
                () -> assertFalse(Files.exists(scope().pathBase()), "the live directory is gone"),
                () -> assertTrue(Files.isDirectory(archive), "the archive holds the plan"),
                () -> assertEquals(Status.CLOSED, task.status(),
                        "the plan's open task is closed, never re-queued"),
                () -> assertTrue(events.stream().anyMatch(event -> AuditEvent.PLAN_ENDED.equals(event.event())
                        && event.details().containsValue(REASON)), "the audit carries the reason"));
        verify(reports);
    }

    @Test
    @DisplayName("the end of an ended plan is refused already_ended")
    void endOfEndedPlanIsRefused() {
        writeStatus(status(ENDED_PHASE, null, null, PlanOutcome.CANCELLED));

        var ended = end();

        assertEquals(new Ended.Refused(ScopeEnd.Cause.ALREADY_ENDED), ended, "a second end is refused");
    }

    @Test
    @DisplayName("a crash between the status write and the move is finished by the archive recovery")
    void crashBeforeTheMoveIsRecovered() {
        writeStatus(status(RUNNING_PHASE, null, null, null));
        var stop = new StopWrite();
        PlanEndActs.AfterCommit afterCommit = createMock(PlanEndActs.AfterCommit.class);
        afterCommit.afterCommit();
        expectLastCall().andThrow(stop);
        replay(afterCommit);

        var thrown = assertThrows(StopWrite.class,
                () -> acts.end(PLAN, REASON, ScopeEnd.Channel.CLI, null, PullRequestDisposition.LEAVE_OPEN, AT,
                        ScopeTransaction.StepHook.NONE, afterCommit),
                "the stop halts the move");

        assertAll("the stopped end",
                () -> assertEquals(stop, thrown, "the stop exception propagates"),
                () -> assertEquals("aborted", readStatus().phase(), "the ended status was written"),
                () -> assertTrue(Files.exists(scope().pathBase()), "the plan stays under plans/"));
        verify(afterCommit);
        var recovered = PlanArchiveRecovery.recover(locks, new ProjectStore(base, PROJECT));
        assertAll("the recovery",
                () -> assertEquals(new PlanArchiveRecovery.Done(List.of(PLAN)), recovered,
                        "the recovery archives the ended plan"),
                () -> assertFalse(Files.exists(scope().pathBase()), "the live directory is gone"));
    }

    @Test
    @DisplayName("the plan's claimed lesson is released and another plan's claim is untouched")
    void claimedLessonIsReleased() {
        writeStatus(status(RUNNING_PHASE, null, null, null));
        createLesson(PLAN);
        var theirs = createLesson(OTHER_PLAN);
        expectReportOnce("cancelled", REASON);
        replay(reports);

        var ended = assertInstanceOf(Ended.Done.class, end(), "the plan ends with its own outcome");

        assertAll("the lesson claims",
                () -> assertEquals(1, ended.lessonsReleased(), "the plan's own claim is released"),
                () -> assertTrue(lessons().claimedBy(PLAN).isEmpty(), "the plan claims no lesson any more"),
                () -> assertEquals(List.of(theirs), lessons().claimedBy(OTHER_PLAN).stream()
                        .map(LessonResolution.Found::lessonId).toList(), "another plan's claim is untouched"));
        verify(reports);
    }

    @Test
    @DisplayName("a plan whose only claimed lesson differs from its digest is cancelled and the epic is told")
    void tamperedLessonDoesNotStopTheEnd() throws Exception {
        writeStatus(status(RUNNING_PHASE, null, null, null));
        var damaged = createLesson(PLAN);
        Files.writeString(lessons().store(damaged), "\nedited by hand\n", StandardOpenOption.APPEND);
        var before = readBytes(lessons().store(damaged));
        PlanFollow follow = createMock(PlanFollow.class);
        follow.onOutcome(EasyMock.eq(PLAN), EasyMock.eq(PlanOutcome.CANCELLED), EasyMock.eq(REASON),
                EasyMock.eq("cli"), EasyMock.isNull(), EasyMock.eq(AT));
        expectReportOnce("cancelled", REASON);
        replay(follow, reports);
        var withFollow = new PlanEndActs(base, PROJECT, locks, events::add, CLOCK, protocol, idlePort(), reports,
                follow);

        var ended = assertInstanceOf(Ended.Done.class, withFollow.end(PLAN, REASON, ScopeEnd.Channel.CLI, null,
                PullRequestDisposition.LEAVE_OPEN, AT), "the plan ends beside its damaged lesson");

        assertAll("the end beside a damaged lesson",
                () -> assertEquals(0, ended.lessonsReleased(), "no claim is released"),
                () -> assertEquals(List.of(new LessonResolution.Unavailable(damaged,
                                LessonResolution.Refusal.STORE_TAMPERED, null)), ended.lessonsLeft(),
                        "the damaged lesson is named with its state"),
                () -> assertArrayEquals(before, readBytes(lessons().store(damaged)), "the lesson stays as it is"));
        verify(follow, reports);
    }

    @Test
    @DisplayName("a lesson file replaced by a link does not keep the end from its report")
    void linkedLessonDoesNotStopTheEnd() throws Exception {
        writeStatus(status(RUNNING_PHASE, null, null, null));
        var linked = createLesson(PLAN);
        createLesson(PLAN);
        var moved = base.resolve("moved.md");
        Files.move(lessons().store(linked), moved);
        Files.createSymbolicLink(lessons().store(linked), moved);
        expectReportOnce("cancelled", REASON);
        replay(reports);

        var ended = assertInstanceOf(Ended.Done.class, end(), "the plan ends beside its linked lesson");

        assertAll("the end beside a linked lesson",
                () -> assertEquals(1, ended.lessonsReleased(), "the sound claim is released"),
                () -> assertTrue(lessons().claimedBy(PLAN).isEmpty(), "no readable claim is left"),
                () -> assertEquals(Set.of(linked), lessons().claims().unreadable(), "the linked lesson is named"));
        verify(reports);
    }

    @Test
    @DisplayName("a worker end that fails does not keep the end from telling the epic")
    void failingWorkerEndStillTellsTheEpic() {
        writeStatus(status(RUNNING_PHASE, null, null, null));
        PlanFollow follow = createMock(PlanFollow.class);
        follow.onOutcome(EasyMock.eq(PLAN), EasyMock.eq(PlanOutcome.CANCELLED), EasyMock.eq(REASON),
                EasyMock.eq("cli"), EasyMock.isNull(), EasyMock.eq(AT));
        WorkerEndPort workers = createMock(WorkerEndPort.class);
        var failure = new IllegalStateException("the workers could not be ended");
        EasyMock.expect(workers.end(EasyMock.anyObject())).andThrow(failure);
        replay(follow, workers, reports);
        var withFollow = new PlanEndActs(base, PROJECT, locks, events::add, CLOCK, protocol, workers, reports,
                follow);

        var thrown = assertThrows(IllegalStateException.class, () -> withFollow.end(PLAN, REASON,
                        ScopeEnd.Channel.CLI, null, PullRequestDisposition.LEAVE_OPEN, AT),
                "the failure of the worker end is the caller's");

        assertEquals(failure, thrown, "the caller sees the failed step itself");
        verify(follow, workers);
    }

    @Test
    @DisplayName("a plan that claimed no lesson releases none")
    void unclaimedPlanReleasesNothing() {
        writeStatus(status(RUNNING_PHASE, null, null, null));
        expectReportOnce("cancelled", REASON);
        replay(reports);

        var ended = assertInstanceOf(Ended.Done.class, end(), "the unclaimed plan ends");

        assertAll("the matched control",
                () -> assertEquals(0, ended.lessonsReleased(), "no lesson call is made"),
                () -> assertEquals(PlanOutcome.CANCELLED, ended.confirmation().outcome(), "the end is cancelled"));
        verify(reports);
    }

    /** A plan in each state it can wait or work in; the names are those of the specification. */
    private static Stream<Arguments> liveStates() {
        return Stream.of(
                Arguments.of("running", null, null),
                Arguments.of("pausing", pause(null), null),
                Arguments.of("paused", pause(AT), null),
                Arguments.of("waiting", null, WorkflowStatus.PendingCondition.builder()
                        .kind("precondition_unmet").remedyAttempts(0).integrities(List.of()).facts("{}").raisedAt(AT)
                        .build()),
                Arguments.of("held", null, integrityHold()));
    }

    @ParameterizedTest(name = "a plan that is {0}")
    @MethodSource("liveStates")
    @DisplayName("the release of a project ends a plan released from every state, never cancelled or abandoned")
    void releaseEndsEveryPlanReleased(String state, @Nullable PlanPauseRecord pause,
            WorkflowStatus.@Nullable PendingCondition condition) throws Exception {
        var request = WaiverRequest.builder().requestId("WR-1").gate("build-gate").rationale(REASON).requestedAt(AT)
                .build();
        writeStatus(status(RUNNING_PHASE, pause, condition, null).toBuilder().waiverRequests(List.of(request))
                .build());
        ScopeQuestions.write(scope(), AT);
        createLesson(PLAN);
        expectReportOnce("released", "project released");
        replay(reports);

        var result = acts.endPlan(new ScopeEnd.PlanEnd(PLAN, ScopeEnd.Outcome.RELEASED, "project released",
                ScopeEnd.Channel.CLI, null));

        var archivedFile = new ProjectStore(base, PROJECT).directory(ProjectStore.Directory.ARCHIVE)
                .resolve(PLAN).resolve("mcp/status.json");
        var archived = WorkflowStatusCodec.read(archivedFile, readBytes(archivedFile));
        assertAll("the release of a plan that is " + state,
                () -> assertEquals(ScopeEnd.Result.ended(), result, "the port answers ended"),
                () -> assertEquals(PlanOutcome.RELEASED, archived.outcome(), "the outcome is released"),
                () -> assertNull(archived.terminalReason(), "a plan carries no terminal reason"),
                () -> assertEquals(List.of(WaiverRequestOutcome.CANCELLED), archived.waiverRequests().stream()
                        .map(WaiverRequest::outcome).toList(), "the waiver request is cancelled"),
                () -> assertEquals(ScopeQuestions.CLOSED_BY_THE_END,
                        ScopeQuestions.closings(archivedFile.getParent().getParent()),
                        "each open decision is cancelled with the plan"),
                () -> assertTrue(lessons().claimedBy(PLAN).isEmpty(), "the plan claims no lesson any more"));
        verify(reports);
    }

    private ScopeEnd.Result releasePlan(PlanEndActs plans) {
        return plans.endPlan(new ScopeEnd.PlanEnd(PLAN, ScopeEnd.Outcome.RELEASED, REASON, ScopeEnd.Channel.CLI,
                null));
    }

    private void appendReport() {
        var journal = new ReportJournal(base, CLOCK);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            journal.append(transaction, events::add, ReportKind.PLAN_ENDED, ReportFrom.plan(PROJECT, PLAN),
                    Map.of("plan_id", PLAN), Map.of("outcome", "released", "reason", REASON),
                    ReportKind.PLAN_ENDED.detailPath(PLAN));
        }
    }

    @Test
    @DisplayName("a release stopped behind the commit is made up when it is asked again, and reported once")
    void releaseIsMadeUpBehindItsCommit() {
        writeStatus(status(RUNNING_PHASE, null, null, null).toBuilder().phase(ENDED_PHASE).state("plan.aborted")
                .outcome(PlanOutcome.RELEASED).build());
        queue.create(TaskFixtures.queued(QUEUE_TASK, TaskFixtures.ROLE).build());
        createLesson(PLAN);
        WorkerEndPort workers = createMock(WorkerEndPort.class);
        EasyMock.expect(workers.end(EasyMock.eq(new WorkerEndPort.EndRequest(PLAN, WorkerEndPort.RELEASED, AT))))
                .andReturn(new WorkerEndPort.EndResult.Ended(0)).times(2);
        expectReportOnce("released", REASON);
        replay(workers, reports);
        var plans = new PlanEndActs(base, PROJECT, locks, events::add, CLOCK, protocol, workers, reports);

        var resumed = releasePlan(plans);
        appendReport();
        var again = releasePlan(plans);

        assertAll("the release made up",
                () -> assertEquals(ScopeEnd.Result.ended(), resumed, "the plan counts as ended"),
                () -> assertEquals(ScopeEnd.Result.ended(), again, "a further call answers the same"),
                () -> assertFalse(Files.exists(scope().pathBase()), "the plan went into the archive"),
                () -> assertEquals(Status.CLOSED, queue.read(QUEUE_TASK).orElseThrow().status(),
                        "the open task is withdrawn"),
                () -> assertTrue(lessons().claimedBy(PLAN).isEmpty(), "the plan claims no lesson any more"),
                () -> assertTrue(events.stream().noneMatch(event -> AuditEvent.PLAN_ENDED.equals(event.event())),
                        "the end is not audited a second time"));
        verify(workers, reports);
    }

    @Test
    @DisplayName("a queue with an unreadable task keeps no worker of the plan; once it is repaired the end is reported")
    void endsTheWorkersBesideAnUnreadableTask() throws Exception {
        writeStatus(status(RUNNING_PHASE, null, null, null));
        queue.create(TaskFixtures.queued(QUEUE_TASK, TaskFixtures.ROLE).build());
        var damaged = Files.writeString(queue.directory().resolve("qt-00000000000000ff.json"), "{");
        WorkerEndPort workers = createMock(WorkerEndPort.class);
        EasyMock.expect(workers.end(new WorkerEndPort.EndRequest(PLAN, WorkerEndPort.RELEASED, AT)))
                .andReturn(new WorkerEndPort.EndResult.Ended(1)).times(2);
        expectReportOnce("released", REASON);
        replay(workers, reports);
        var plans = new PlanEndActs(base, PROJECT, locks, events::add, CLOCK, protocol, workers, reports);
        assertThrows(StoreRefusal.class, () -> releasePlan(plans), "the withdrawal of the tasks fails");
        Files.delete(damaged);

        var again = releasePlan(plans);

        assertAll("the release behind the repair",
                () -> assertEquals(ScopeEnd.Result.ended(), again, "the plan counts as ended"),
                () -> assertEquals(Status.CLOSED, queue.read(QUEUE_TASK).orElseThrow().status(),
                        "the open task is withdrawn"));
        verify(workers, reports);
    }

    @Test
    @DisplayName("a release whose archive target exists fails, and is made up once the target is gone")
    void releaseIsMadeUpBehindARefusedArchive() throws Exception {
        writeStatus(status(RUNNING_PHASE, null, null, null));
        queue.create(TaskFixtures.queued(QUEUE_TASK, TaskFixtures.ROLE).build());
        var target = Files.createDirectories(new ProjectStore(base, PROJECT)
                .directory(ProjectStore.Directory.ARCHIVE).resolve(PLAN));
        expectJournalledReportOnce("released");
        replay(reports);
        assertThrows(IllegalStateException.class, () -> releasePlan(acts), "the plan cannot be archived");
        var withdrawn = queue.read(QUEUE_TASK).orElseThrow().status();
        assertThrows(IllegalStateException.class, () -> releasePlan(acts), "the plan still cannot be archived");
        Files.delete(target);

        var resumed = releasePlan(acts);

        assertAll("the release made up",
                () -> assertEquals(ScopeEnd.Result.ended(), resumed, "the plan counts as ended"),
                () -> assertTrue(Files.isDirectory(target), "the plan is in the archive"),
                () -> assertEquals(Status.CLOSED, withdrawn, "the first call withdraws the task already"));
        verify(reports);
    }

    /** The one report of the end, handed to a sink that writes the journal as the runtime's does. */
    private void expectJournalledReportOnce(String outcome) {
        EasyMock.expect(reports.report(ReportKind.PLAN_ENDED, ReportFrom.plan(PROJECT, PLAN),
                Map.of("plan_id", PLAN), Map.of("outcome", outcome, "reason", REASON),
                ReportKind.PLAN_ENDED.detailPath(PLAN))).andAnswer(() -> {
            var journal = new ReportJournal(base, CLOCK);
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                journal.append(transaction, events::add, ReportKind.PLAN_ENDED,
                        ReportFrom.plan(PROJECT, PLAN), Map.of("plan_id", PLAN),
                        Map.of("outcome", outcome, "reason", REASON),
                        ReportKind.PLAN_ENDED.detailPath(PLAN));
            }
            return null;
        }).once();
    }

    @Test
    @DisplayName("the operator's end repeated behind a repaired queue record reports plan.ended once and ends the claim")
    void theOperatorsEndIsMadeGoodBehindARepair() throws Exception {
        writeStatus(status(RUNNING_PHASE, null, null, null));
        queue.create(TaskFixtures.queued(QUEUE_TASK, TaskFixtures.ROLE).build());
        createLesson(PLAN);
        var damaged = Files.writeString(queue.directory().resolve("qt-00000000000000ff.json"), "{");
        WorkerEndPort workers = createMock(WorkerEndPort.class);
        EasyMock.expect(workers.end(new WorkerEndPort.EndRequest(PLAN, WorkerEndPort.PLAN_ENDED, AT)))
                .andReturn(new WorkerEndPort.EndResult.Ended(1)).times(3);
        expectJournalledReportOnce("cancelled");
        replay(workers, reports);
        acts = new PlanEndActs(base, PROJECT, locks, events::add, CLOCK, protocol, workers, reports);
        assertThrows(StoreRefusal.class, this::end, "the withdrawal of the tasks fails");
        var claimedBehindTheFailure = lessons().claimedBy(PLAN).size();
        Files.delete(damaged);

        var repeated = end();
        var third = end();

        assertAll("the end made good",
                () -> assertEquals(1, claimedBehindTheFailure, "the failed call left the lesson claimed"),
                () -> assertInstanceOf(Ended.Refused.class, repeated, "the plan had ended already"),
                () -> assertEquals(repeated, third, "a third call answers the same"),
                () -> assertEquals(Status.CLOSED, queue.read(QUEUE_TASK).orElseThrow().status(),
                        "the open task is withdrawn"),
                () -> assertTrue(lessons().claimedBy(PLAN).isEmpty(), "the plan claims no lesson any more"),
                () -> assertEquals(1, new ReportJournal(base, CLOCK).fold().reports().size(),
                        "the end is reported once"),
                () -> assertEquals(1, events.stream()
                                .filter(event -> AuditEvent.PLAN_ENDED.equals(event.event())).count(),
                        "the end is audited once"));
        verify(workers, reports);
    }

    @Test
    @DisplayName("a plan whose archive is refused has no open task and no worker after the first call")
    void aRefusedArchiveKeepsNoTaskAndNoWorker() throws Exception {
        writeStatus(status(RUNNING_PHASE, null, null, null));
        queue.create(TaskFixtures.queued(QUEUE_TASK, TaskFixtures.ROLE).build());
        Files.createDirectories(new ProjectStore(base, PROJECT).directory(ProjectStore.Directory.ARCHIVE)
                .resolve(PLAN));
        WorkerEndPort workers = createMock(WorkerEndPort.class);
        EasyMock.expect(workers.end(new WorkerEndPort.EndRequest(PLAN, WorkerEndPort.PLAN_ENDED, AT)))
                .andReturn(new WorkerEndPort.EndResult.Ended(1)).once();
        expectJournalledReportOnce("cancelled");
        replay(workers, reports);
        acts = new PlanEndActs(base, PROJECT, locks, events::add, CLOCK, protocol, workers, reports);

        assertThrows(IllegalStateException.class, this::end, "the plan cannot be archived");

        assertAll("the end behind the refused archive",
                () -> assertEquals(Status.CLOSED, queue.read(QUEUE_TASK).orElseThrow().status(),
                        "the open task is withdrawn in the same call"),
                () -> assertEquals(PlanOutcome.CANCELLED, readStatus().outcome(), "the plan has ended as cancelled"));
        verify(workers, reports);
    }

    @Test
    @DisplayName("a repeated end behind an archive that stays refused still makes the lost report good")
    void aRepeatedEndBehindARefusedArchiveReports() throws Exception {
        writeStatus(status(RUNNING_PHASE, null, null, null).toBuilder().phase(ENDED_PHASE).state("plan.aborted")
                .outcome(PlanOutcome.CANCELLED).build());
        Files.createDirectories(new ProjectStore(base, PROJECT).directory(ProjectStore.Directory.ARCHIVE)
                .resolve(PLAN));
        expectJournalledReportOnce("cancelled");
        replay(reports);

        assertThrows(IllegalStateException.class, this::end, "the plan cannot be archived");

        assertEquals(1, new ReportJournal(base, CLOCK).fold().reports().size(), "the report is made all the same");
        verify(reports);
    }

    @Test
    @DisplayName("a report of the end that a stopped writer left owed is written, and not a second time")
    void owedReportIsNotRepeated() throws Exception {
        writeStatus(status(RUNNING_PHASE, null, null, null).toBuilder().phase(ENDED_PHASE).state("plan.aborted")
                .outcome(PlanOutcome.RELEASED).build());
        appendReport();
        // where a write stopped behind its intent leaves the report; the name is the contract
        var journal = new ReportJournal(base, CLOCK);
        Files.move(journal.file(), journal.file().resolveSibling("reports.jsonl.report-intent"));
        replay(reports);

        var result = releasePlan(acts);

        assertAll("the owed report",
                () -> assertEquals(ScopeEnd.Result.ended(), result, "the plan counts as ended"),
                () -> assertEquals(1, journal.fold().reports().size(), "the journal has the owed report"));
        verify(reports);
    }

    @Test
    @DisplayName("a plan whose question log is a symbolic link ends all the same")
    void endsBesideALinkedQuestionLog() throws Exception {
        writeStatus(status(RUNNING_PHASE, null, null, null));
        ScopeQuestions.write(scope(), AT);
        var log = scope().pathBase().resolve("questions.jsonl");
        var elsewhere = Files.move(log, base.resolve("elsewhere.jsonl"));
        Files.createSymbolicLink(log, elsewhere);
        expectReportOnce("released", REASON);
        replay(reports);

        var result = releasePlan(acts);

        assertAll("the end beside the linked log",
                () -> assertEquals(ScopeEnd.Result.ended(), result, "the plan ends beside the link"),
                () -> assertFalse(Files.exists(scope().pathBase()), "the plan went into the archive"));
        verify(reports);
    }

    @Test
    @DisplayName("a release asked for a plan that ended otherwise touches nothing of it")
    void releaseLeavesAnotherEnd() {
        writeStatus(status(RUNNING_PHASE, null, null, null).toBuilder().phase(ENDED_PHASE).state("plan.aborted")
                .outcome(PlanOutcome.CANCELLED).build());
        queue.create(TaskFixtures.queued(QUEUE_TASK, TaskFixtures.ROLE).build());
        replay(reports);

        var result = releasePlan(acts);

        assertAll("the plan with another end",
                () -> assertEquals(ScopeEnd.Result.refused(ScopeEnd.Cause.ALREADY_ENDED), result,
                        "the release of it is refused"),
                () -> assertEquals(PlanOutcome.CANCELLED, readStatus().outcome(), "its outcome stays cancelled"),
                () -> assertEquals(Status.QUEUED, queue.read(QUEUE_TASK).orElseThrow().status(),
                        "its open task is left alone"));
        verify(reports);
    }

    @Test
    @DisplayName("the pull-request choice is recorded in the planEnded audit record and the worker end runs once")
    void pullRequestChoiceRecordedAndWorkerEndVerified() {
        writeStatus(status(RUNNING_PHASE, null, null, null));
        queue.create(TaskFixtures.queued(QUEUE_TASK, TaskFixtures.ROLE).build());
        WorkerEndPort workers = createMock(WorkerEndPort.class);
        EasyMock.expect(workers.end(EasyMock.eq(new WorkerEndPort.EndRequest(PLAN,
                WorkerEndPort.PLAN_ENDED, AT)))).andReturn(new WorkerEndPort.EndResult.Ended(0)).once();
        expectReportOnce("cancelled", REASON);
        replay(workers, reports);
        var strictActs = new PlanEndActs(base, PROJECT, locks, events::add, CLOCK, protocol, workers, reports);

        var ended = assertInstanceOf(Ended.Done.class,
                strictActs.end(PLAN, REASON, ScopeEnd.Channel.CLI, null,
                        PullRequestDisposition.CLOSE_WITH_COMMENT, AT),
                "the end is carried out under the strict ports");

        var task = queue.read(QUEUE_TASK).orElseThrow();
        assertAll("the recorded end",
                () -> assertEquals(PullRequestDisposition.CLOSE_WITH_COMMENT, ended.confirmation().pullRequest(),
                        "the confirmation carries the choice"),
                () -> assertTrue(events.stream().anyMatch(event -> AuditEvent.PLAN_ENDED.equals(event.event())
                                && "close_with_comment".equals(event.details().get("pull_request"))),
                        "the audit record carries the pull-request choice"),
                () -> assertEquals(Status.CLOSED, task.status(),
                        "the protocol withdrew the plan's open task at the end"));
        verify(workers, reports);
    }

    @Test
    @DisplayName("on the release path the worker end has the kind of the release and the plan's tasks are withdrawn")
    void releasePathEndsWorkersAndWithdrawsTasks() {
        writeStatus(status(RUNNING_PHASE, pause(AT), null, null));
        queue.create(TaskFixtures.queued(QUEUE_TASK, TaskFixtures.ROLE).build());
        WorkerEndPort workers = createMock(WorkerEndPort.class);
        EasyMock.expect(workers.end(EasyMock.eq(new WorkerEndPort.EndRequest(PLAN,
                WorkerEndPort.RELEASED, AT)))).andReturn(new WorkerEndPort.EndResult.Ended(0)).once();
        expectReportOnce("released", "project released");
        replay(workers, reports);
        var strictActs = new PlanEndActs(base, PROJECT, locks, events::add, CLOCK, protocol, workers, reports);

        var result = strictActs.endPlan(new ScopeEnd.PlanEnd(PLAN, ScopeEnd.Outcome.RELEASED, "project released",
                ScopeEnd.Channel.CLI, null));

        var task = queue.read(QUEUE_TASK).orElseThrow();
        assertAll("the release path",
                () -> assertEquals(ScopeEnd.Result.ended(), result, "the port answers ended"),
                () -> assertEquals(Status.CLOSED, task.status(),
                        "protocol.endPlan withdrew the task on release"),
                () -> assertTrue(events.stream().anyMatch(event -> AuditEvent.PLAN_ENDED.equals(event.event())
                                && "leave_open".equals(event.details().get("pull_request"))),
                        "the release records its pull-request choice too"));
        verify(workers, reports);
    }

    private static ScopeEnd.PlanCancel cancelRequest(String holdId, String holdKind) {
        return ScopeEnd.PlanCancel.builder()
                .planId(PLAN)
                .holdId(holdId)
                .holdKind(holdKind)
                .since(AT)
                .state(STATE)
                .callPath(List.of())
                .reason(REASON)
                .channel(ScopeEnd.Channel.CLI)
                .build();
    }

    @Test
    @DisplayName("a hold-conditioned cancel classifies an integrity breach raised under the end lock as aborted")
    void holdCancelClassifiesIntegrityBreachUnderLock() {
        writeStatus(status(RUNNING_PHASE, null, integrityHold(), null));
        expectReportOnce("aborted", REASON);
        replay(reports);
        var holdId = "integrity_hold:plan:" + PLAN + ":" + AT.toEpochMilli();

        var result = acts.cancelPlan(cancelRequest(holdId, "integrity_hold"));

        assertAll(
                () -> assertEquals(ScopeEnd.Result.ended(), result, "the held plan ends aborted"),
                () -> assertTrue(events.stream().anyMatch(event -> AuditEvent.PLAN_ENDED.equals(event.event())
                                && event.details().containsValue("aborted")),
                        "the end audit records the abort"));
        verify(reports);
    }

    @Test
    @DisplayName("a stalled cancel whose plan caught an integrity breach under the end lock ends aborted")
    void stalledHoldCancelAfterIntegrityRaiseAborts() {
        writeStatus(status(RUNNING_PHASE, null, integrityHold(), null));
        expectReportOnce("aborted", REASON);
        replay(reports);

        var result = acts.cancelPlan(cancelRequest("stalled:plan:" + PLAN + ":" + AT.toEpochMilli(), "stalled"));

        assertEquals(ScopeEnd.Result.ended(), result, "the newly held plan ends aborted");
        verify(reports);
    }

    @Test
    @DisplayName("a hold-conditioned cancel of a running plan classifies it cancelled")
    void holdCancelOfRunningPlanIsCancelled() {
        writeStatus(status(RUNNING_PHASE, null, null, null));
        expectReportOnce("cancelled", REASON);
        replay(reports);

        var result = acts.cancelPlan(cancelRequest("stalled:plan:" + PLAN + ":" + AT.toEpochMilli(), "stalled"));

        assertEquals(ScopeEnd.Result.ended(), result, "the running plan ends cancelled");
        verify(reports);
    }

    @Test
    @DisplayName("a cancel from the stall itself records the stall without a port that names it")
    void cancelFromTheStallRecordsIt() throws Exception {
        endsStalledSince(AT);
        acts = new PlanEndActs(base, PROJECT, locks, events::add,
                Clock.fixed(AT.plusSeconds(900), ZoneOffset.UTC), protocol, idlePort(), reports);

        acts.cancelPlan(cancelRequest("stalled:plan:" + PLAN + ":" + AT.toEpochMilli(), "stalled"));

        try (var files = Files.walk(base)) {
            var metrics = files.filter(file -> file.endsWith(MetricsStore.FILE_NAME)).findFirst().orElseThrow();
            assertEquals(List.of(900_000L), MetricsCodec.read(metrics, readBytes(metrics)).waitRows().stream()
                    .map(WaitRow::durationMs).toList(), "the cancelled stall has its one row");
        }
    }

    @Test
    @DisplayName("a hold-conditioned cancel whose hold no longer stands is refused hold_changed")
    void holdCancelOfReleasedHoldIsRefused() {
        writeStatus(status(RUNNING_PHASE, null, null, null));

        var result = acts.cancelPlan(cancelRequest(
                "integrity_hold:plan:" + PLAN + ":" + AT.toEpochMilli(), "integrity_hold"));

        assertEquals(ScopeEnd.Result.refused(ScopeEnd.Cause.HOLD_CHANGED), result,
                "a released hold's cancel is refused");
        assertTrue(Files.exists(scope().pathBase()), "the refused cancel leaves the plan live");
    }

    private LessonStore lessons() {
        return new LessonStore(JournalScope.lessons(base, PROJECT));
    }

    private LessonId createLesson(String claimPlan) {
        var scope = JournalScope.lessons(base, PROJECT);
        try {
            Files.createDirectories(scope.pathBase());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var store = new LessonStore(scope);
        var statement = "check " + CoreGenerators.lowerCaseWords(20, 50).next();
        var submitted = LessonSubmission.Submission.builder()
                .title(CoreGenerators.lowerCaseWords(5, 20).next())
                .component(CoreGenerators.lowerCaseWords(3, 12).next())
                .category(Category.BUG)
                .rule(null)
                .remedy(new Remedy(Remedy.Kind.CHECK, statement, null))
                .provenance(Provenance.RUN_ARTIFACT)
                .body("# Lesson\n\n" + CoreGenerators.lowerCaseWords(5, 20).next() + "\n")
                .build();
        var facts = LessonSubmission.CreatingTransition.builder()
                .planId(claimPlan)
                .references(List.of())
                .writingTaskGivenUntrustedText(false)
                .planReadThirdPartyContent(false)
                .build();
        LessonId id;
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            var transaction = ScopeTransaction.open(lock, scope, events::add, CLOCK);
            var outcome = new LessonSubmission(store, Set.of(), "0.1.0").submit(transaction, submitted, facts,
                    CLOCK);
            transaction.commit();
            id = assertInstanceOf(LessonSubmission.Created.class, outcome, "the lesson is created through submit")
                    .lessonId();
        }
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            var transaction = ScopeTransaction.open(lock, scope, events::add, CLOCK);
            store.claim(transaction, id, claimPlan, AT);
            transaction.commit();
        }
        return id;
    }

    private static byte[] readBytes(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The stop a hook throws to leave the transaction at a boundary. */
    private static final class StopWrite extends RuntimeException {

        @Serial
        private static final long serialVersionUID = 1L;
    }
}
