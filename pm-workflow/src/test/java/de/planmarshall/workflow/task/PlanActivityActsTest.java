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

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.isNull;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.Serial;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;


import org.easymock.Capture;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord.AttemptEnd;
import de.planmarshall.core.queue.QueueTaskRecord.Status;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.spi.EpicToldPort;
import de.planmarshall.core.spi.SleepSpans;
import de.planmarshall.core.spi.WorkerEndPort;
import de.planmarshall.core.store.EpicLinkage;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.MessageEvent;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.engine.WaitSlices;
import de.planmarshall.workflow.epic.EpicPlanFollow;
import de.planmarshall.workflow.epic.PlanFollow;

/**
 * The operator's pause and start of a plan (PM-WF-23; Runtime Lifecycle § Pausing and Starting a Plan): the act per
 * activity, the refusal naming the current activity, the audit record with the channel and device, the withdrawal of
 * the running tasks and the worker-end request at the point {@code now}, and the crash between the write and the
 * rename.
 * <p>
 * The plan and project ids, the device id and the instants are the fixture's contract; the queue ids and role names
 * come from {@link TaskFixtures}.
 */
@EnableGeneratorController
@DisplayName("Plan activity acts")
class PlanActivityActsTest {

    private static final String PROJECT = "project-a";
    private static final String PLAN = TaskFixtures.PLAN;
    private static final String EPIC = "epic-a";
    private static final String QUEUE_TASK = "qt-0000000000000001";
    private static final String DEVICE = "dev-0123456789ab";
    private static final String RUNNING_PHASE = "phase-5-execute";
    private static final String ENDED_PHASE = "completed";
    private static final String STATE = "execute.first";
    private static final Instant AT = Instant.parse("2026-10-23T10:00:00Z");

    @TempDir
    Path base;

    private TestLocks locks;
    private QueueStore queue;
    private TaskProtocol protocol;
    private List<AuditEvent> events;

    @BeforeEach
    void setUp() {
        TaskFixtures.reseed();
        locks = new TestLocks();
        queue = QueueStore.ofProject(base, PROJECT, locks);
        protocol = TaskProtocol.builder(queue, locks).build();
        events = new ArrayList<>();
    }

    private PlanActivityActs acts(WorkerEndPort workers) {
        return new PlanActivityActs(base, PROJECT, locks, events::add, Clock.fixed(AT, ZoneOffset.UTC), protocol,
                workers);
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

    private WorkflowStatus readStatus() {
        return new WorkflowStatusStore(scope()).read().orElseThrow();
    }

    private JournalScope scope() {
        return JournalScope.plan(base, PROJECT, PLAN);
    }

    private WorkflowStatus status(String phase, @Nullable PlanPauseRecord pause) {
        return statusBuilder(phase, STATE, pause).build();
    }

    private WorkflowStatus statusAt(String phase, String stateId) {
        return statusBuilder(phase, stateId, null).build();
    }

    private WorkflowStatus.WorkflowStatusBuilder statusBuilder(String phase, String stateId,
            @Nullable PlanPauseRecord pause) {
        return WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(PLAN)
                .phase(phase)
                .state(stateId)
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .pause(pause)
                .createdAt(AT)
                .phaseEnteredAt(AT)
                .updatedAt(AT)
                .retained(Map.of());
    }

    private PlanPauseRecord pause(@Nullable Instant reachedAt) {
        return new PlanPauseRecord(PlanPauseRecord.AFTER_TASK, AT, reachedAt, PlanPauseRecord.CLI, null);
    }

    /** @return the pause record of an act at the point {@code now}, reached at the act's instant */
    private PlanPauseRecord nowPause(Instant at) {
        return new PlanPauseRecord(PlanPauseRecord.NOW, AT, at, PlanPauseRecord.CLI, null);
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
        replay(workers);
        return workers;
    }

    @Test
    @DisplayName("a pause and a start call the epic follow with the new activity")
    void pauseAndStartCallFollow() {
        writeStatus(status(RUNNING_PHASE, null));
        PlanFollow follow = createMock(PlanFollow.class);
        follow.onActivity(PLAN, WorkflowStatus.Activity.PAUSING, PlanPauseRecord.CLI, null, AT);
        follow.onActivity(PLAN, WorkflowStatus.Activity.RUNNING, PlanPauseRecord.CLI, null, AT);
        replay(follow);
        var workers = idlePort();
        var acts = new PlanActivityActs(base, PROJECT, locks, events::add, Clock.fixed(AT, ZoneOffset.UTC), protocol,
                workers, follow);

        acts.pause(PLAN, PlanPauseRecord.AFTER_TASK, PlanPauseRecord.CLI, null, AT, false);
        acts.start(PLAN, PlanPauseRecord.CLI, null, AT, false);

        verify(follow, workers);
    }

    @Test
    @DisplayName("a pause moves the queue row and appends the inbox record after the act's commit")
    void pauseTellsTheEpicAfterItsCommit() {
        writeStatus(status(RUNNING_PHASE, null));
        var rows = epicRows();
        rows.create(PlanActivityActsTest::runningRow);
        var durableWhenTold = new ArrayList<Boolean>();
        EpicToldPort port = createMock(EpicToldPort.class);
        expect(port.linkage(PLAN)).andReturn(EpicLinkage.State.ORCHESTRATED);
        expect(port.appendMessage(eq(AT), eq(new MessageEvent.Sender(MessageEvent.Scope.PLAN, PLAN)),
                eq(MessageEvent.Kind.PAUSED), anyString(), anyString(), isNull())).andAnswer(() -> {
            durableWhenTold.add(readStatus().pause() != null);
            return null;
        });
        replay(port);
        var acts = new PlanActivityActs(base, PROJECT, locks, events::add, Clock.fixed(AT, ZoneOffset.UTC), protocol,
                idlePort(), new EpicPlanFollow(rows, port));

        acts.pause(PLAN, PlanPauseRecord.AFTER_TASK, PlanPauseRecord.CLI, null, AT, false);

        assertAll("the pause told to the epic",
                () -> assertEquals(EpicQueueRow.Status.PAUSING, rows.read(PLAN).orElseThrow().status(),
                        "the queue row moves to pausing"),
                () -> assertEquals(List.of(true), durableWhenTold,
                        "the epic is told after the act's commit"));
        verify(port);
    }

    @Test
    @DisplayName("a start moves the queue row and appends the inbox record after the act's commit")
    void startTellsTheEpicAfterItsCommit() {
        writeStatus(status(RUNNING_PHASE, pause(AT)));
        var rows = epicRows();
        rows.create(position -> runningRow(position).withStatus(EpicQueueRow.Status.PAUSED, AT));
        var durableWhenTold = new ArrayList<Boolean>();
        EpicToldPort port = createMock(EpicToldPort.class);
        expect(port.linkage(PLAN)).andReturn(EpicLinkage.State.ORCHESTRATED);
        expect(port.appendMessage(eq(AT), eq(new MessageEvent.Sender(MessageEvent.Scope.PLAN, PLAN)),
                eq(MessageEvent.Kind.STARTED), anyString(), anyString(), isNull())).andAnswer(() -> {
            durableWhenTold.add(readStatus().pause() == null);
            return null;
        });
        replay(port);
        var acts = new PlanActivityActs(base, PROJECT, locks, events::add, Clock.fixed(AT, ZoneOffset.UTC), protocol,
                idlePort(), new EpicPlanFollow(rows, port));

        acts.start(PLAN, PlanPauseRecord.CLI, null, AT, false);

        assertAll("the start told to the epic",
                () -> assertEquals(EpicQueueRow.Status.RUNNING, rows.read(PLAN).orElseThrow().status(),
                        "the queue row returns to running"),
                () -> assertEquals(List.of(true), durableWhenTold,
                        "the epic is told after the act's commit"));
        verify(port);
    }

    @Test
    @DisplayName("a follow that fails leaves the pause and the start carried out")
    void failingFollowLeavesTheActCarriedOut() {
        writeStatus(status(RUNNING_PHASE, null));
        PlanFollow follow = createMock(PlanFollow.class);
        follow.onActivity(PLAN, WorkflowStatus.Activity.PAUSING, PlanPauseRecord.CLI, null, AT);
        expectLastCall().andThrow(new IllegalStateException("the epic could not be told"));
        follow.onActivity(PLAN, WorkflowStatus.Activity.RUNNING, PlanPauseRecord.CLI, null, AT);
        expectLastCall().andThrow(new IllegalStateException("the epic could not be told"));
        replay(follow);
        var acts = new PlanActivityActs(base, PROJECT, locks, events::add, Clock.fixed(AT, ZoneOffset.UTC), protocol,
                idlePort(), follow);

        assertThrows(IllegalStateException.class,
                () -> acts.pause(PLAN, PlanPauseRecord.AFTER_TASK, PlanPauseRecord.CLI, null, AT, false),
                "the failure of the follow reaches the caller");
        var pausedDurably = readStatus().pause() != null;
        assertThrows(IllegalStateException.class, () -> acts.start(PLAN, PlanPauseRecord.CLI, null, AT, false),
                "the failure of the follow reaches the caller");

        assertAll("the acts behind a failing follow",
                () -> assertTrue(pausedDurably, "the pause record is durable"),
                () -> assertNull(readStatus().pause(), "the start cleared the pause record"));
        verify(follow);
    }

    @Test
    @DisplayName("pause on a running plan writes the pausing record and audits the act")
    void pauseOnRunning() {
        writeStatus(status(RUNNING_PHASE, null));
        var workers = idlePort();

        var result = acts(workers).pause(PLAN, PlanPauseRecord.AFTER_TASK, PlanPauseRecord.CLI, null, AT, false);

        var stored = readStatus();
        var recorded = stored.pauseRecord().orElseThrow();
        var audit = events.getFirst();
        assertAll(
                () -> assertEquals(new PlanActivityActs.Result.Done(), result, "the pause is carried out"),
                () -> assertEquals(WorkflowStatus.Activity.PAUSING, stored.activity().orElseThrow(),
                        "the plan's activity is pausing"),
                () -> assertEquals(PlanPauseRecord.AFTER_TASK, recorded.point(),
                        "the pause record keeps the point"),
                () -> assertEquals(AT, recorded.requestedAt(), "the request instant is the act's"),
                () -> assertNull(recorded.reachedAt(), "an after_task pause is not reached yet"),
                () -> assertEquals(PlanPauseRecord.CLI, recorded.channel(), "the pause record keeps the channel"),
                () -> assertEquals(AuditEvent.PLAN_PAUSED, audit.event(), "the pause is audited"),
                () -> assertEquals(PLAN, audit.details().get(AuditEvent.DETAIL_PLAN_ID),
                        "the audit names the plan"),
                () -> assertEquals(PlanPauseRecord.AFTER_TASK, audit.details().get(AuditEvent.DETAIL_POINT),
                        "the audit names the point"),
                () -> assertEquals(PlanPauseRecord.CLI, audit.details().get(AuditEvent.DETAIL_CHANNEL),
                        "the audit names the channel"),
                () -> assertFalse(audit.details().containsKey(AuditEvent.DETAIL_DEVICE_ID),
                        "a cli act carries no device"));
        verify(workers);
    }

    @Test
    @DisplayName("pause now reaches the point, withdraws the task and ends the plan's workers")
    void pauseNow() {
        writeStatus(status(RUNNING_PHASE, null));
        queue.create(TaskFixtures.queued(QUEUE_TASK, TaskFixtures.ROLE).build());
        protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), AT);
        WorkerEndPort workers = createMock(WorkerEndPort.class);
        Capture<WorkerEndPort.EndRequest> request = newCapture();
        expect(workers.end(capture(request))).andReturn(new WorkerEndPort.EndResult.Ended(0));
        replay(workers);

        var result = acts(workers).pause(PLAN, PlanPauseRecord.NOW, PlanPauseRecord.CLI, null, AT.plusSeconds(1), false);

        var stored = readStatus();
        var task = queue.read(QUEUE_TASK).orElseThrow();
        assertAll(
                () -> assertEquals(new PlanActivityActs.Result.Done(), result, "the pause is carried out"),
                () -> assertEquals(AT.plusSeconds(1), stored.pauseRecord().orElseThrow().reachedAt(),
                        "the now point is reached at once"),
                () -> assertEquals(WorkflowStatus.Activity.PAUSED, stored.activity().orElseThrow(),
                        "the plan's activity is paused"),
                () -> assertEquals(Status.QUEUED, task.status(), "the running task is withdrawn"),
                () -> assertEquals(AttemptEnd.PAUSED, task.currentAttempt().orElseThrow().end(),
                        "the attempt ends paused"));
        var sent = request.getValue();
        assertAll(
                () -> assertEquals(PLAN, sent.planId(), "the request names the plan"),
                () -> assertEquals(WorkerEndPort.PAUSE_AT_ONCE, sent.kind(), "the request is a pause at once"),
                () -> assertEquals(AT.plusSeconds(1), sent.at(), "the request carries the act's instant"));
        verify(workers);
    }

    @Test
    @DisplayName("pause now surfaces a refused worker end and does not answer Done")
    void pauseNowSurfacesRefusedWorkerEnd() {
        writeStatus(status(RUNNING_PHASE, null));
        WorkerEndPort workers = createMock(WorkerEndPort.class);
        expect(workers.end(anyObject())).andReturn(new WorkerEndPort.EndResult.Refused("kind_unmapped"));
        replay(workers);

        var result = acts(workers).pause(PLAN, PlanPauseRecord.NOW, PlanPauseRecord.CLI, null, AT.plusSeconds(1), false);

        var notEnded = assertInstanceOf(PlanActivityActs.Result.WorkersNotEnded.class, result,
                "a refused worker end is surfaced, never answered Done");
        assertEquals("kind_unmapped", notEnded.reason(), "the port's reason reaches the caller");
        verify(workers);
    }

    @Test
    @DisplayName("pause now in the merge section leaves the plan pausing and cancels nothing")
    void pauseNowInMergeSectionKeepsPausing() {
        writeStatus(statusAt("phase-6-finalize", "finalize.merge-barrier"));
        queue.create(TaskFixtures.queued(QUEUE_TASK, TaskFixtures.ROLE).build());
        WorkerEndPort workers = createMock(WorkerEndPort.class);
        replay(workers);

        var result = acts(workers).pause(PLAN, PlanPauseRecord.NOW, PlanPauseRecord.CLI, null, AT.plusSeconds(1), false);

        var stored = readStatus();
        var task = queue.read(QUEUE_TASK).orElseThrow();
        assertAll(
                () -> assertEquals(new PlanActivityActs.Result.Done(), result, "the pause is carried out"),
                () -> assertEquals(WorkflowStatus.Activity.PAUSING, stored.activity().orElseThrow(),
                        "the merge section keeps the plan pausing"),
                () -> assertEquals(AT.plusSeconds(1), stored.pauseRecord().orElseThrow().requestedAt(),
                        "the request instant is the act's"),
                () -> assertEquals(Status.QUEUED, task.status(), "no task is withdrawn in the section"),
                () -> assertTrue(task.currentAttempt().isEmpty(), "no attempt ends in the section"));
        verify(workers);
    }

    @Test
    @DisplayName("pause now at the merge path's evidence wait holds at once")
    void pauseNowAtMergeWaitHolds() {
        writeStatus(statusAt("phase-6-finalize", "finalize.merge-evidence-wait"));
        WorkerEndPort workers = createMock(WorkerEndPort.class);
        expect(workers.end(anyObject())).andReturn(new WorkerEndPort.EndResult.Ended(0));
        replay(workers);

        var result = acts(workers).pause(PLAN, PlanPauseRecord.NOW, PlanPauseRecord.CLI, null, AT.plusSeconds(1), false);

        var stored = readStatus();
        assertAll(
                () -> assertEquals(new PlanActivityActs.Result.Done(), result, "the pause is carried out"),
                () -> assertEquals(WorkflowStatus.Activity.PAUSED, stored.activity().orElseThrow(),
                        "a wait outside the mutex holds at once"));
        verify(workers);
    }

    @Test
    @DisplayName("pause now at the merge path's queue wait holds at once")
    void pauseNowAtMergeQueueWaitHolds() {
        writeStatus(statusAt("phase-6-finalize", "finalize.merge-queue-wait"));
        WorkerEndPort workers = createMock(WorkerEndPort.class);
        expect(workers.end(anyObject())).andReturn(new WorkerEndPort.EndResult.Ended(0));
        replay(workers);

        var result = acts(workers).pause(PLAN, PlanPauseRecord.NOW, PlanPauseRecord.CLI, null, AT.plusSeconds(1), false);

        var stored = readStatus();
        assertAll(
                () -> assertEquals(new PlanActivityActs.Result.Done(), result, "the pause is carried out"),
                () -> assertEquals(WorkflowStatus.Activity.PAUSED, stored.activity().orElseThrow(),
                        "the queue wait holds at once"));
        verify(workers);
    }

    @Test
    @DisplayName("pause on a pausing plan is refused act_not_available naming pausing")
    void pauseOnPausingRefused() {
        assertPauseRefused(WorkflowStatus.Activity.PAUSING, pause(null));
    }

    @Test
    @DisplayName("pause on a paused plan is refused act_not_available naming paused")
    void pauseOnPausedRefused() {
        assertPauseRefused(WorkflowStatus.Activity.PAUSED, pause(AT));
    }

    private void assertPauseRefused(WorkflowStatus.Activity activity, PlanPauseRecord pause) {
        writeStatus(status(RUNNING_PHASE, pause));
        var workers = idlePort();

        var result = acts(workers).pause(PLAN, PlanPauseRecord.AFTER_TASK, PlanPauseRecord.CLI, null, AT, false);

        var refused = assertInstanceOf(PlanActivityActs.Result.Refused.class, result, "the pause is refused");
        assertAll(
                () -> assertEquals(PlanActRefusal.ACT_NOT_AVAILABLE, refused.refusal(),
                        "the refusal is act_not_available"),
                () -> assertEquals(activity, refused.currentActivity(), "the refusal names the activity"),
                () -> assertEquals(activity.wireName(), refused.activityName(),
                        "the refusal carries the activity's name"),
                () -> assertEquals(pause, readStatus().pauseRecord().orElseThrow(),
                        "a refused pause changes nothing"),
                () -> assertTrue(events.isEmpty(), "a refused act is not audited"));
        verify(workers);
    }

    @ParameterizedTest
    @EnumSource(value = WorkflowStatus.Activity.class, names = {"PAUSING", "PAUSED"})
    @DisplayName("start clears the pause of a pausing or paused plan")
    void startClears(WorkflowStatus.Activity activity) {
        var pause = pause(activity == WorkflowStatus.Activity.PAUSED ? AT : null);
        writeStatus(status(RUNNING_PHASE, pause));
        var workers = idlePort();

        var result = acts(workers).start(PLAN, PlanPauseRecord.WEB, DEVICE, AT.plusSeconds(1), false);

        var stored = readStatus();
        var audit = events.getFirst();
        assertAll(
                () -> assertEquals(new PlanActivityActs.Result.Done(), result, "the start is carried out"),
                () -> assertEquals(WorkflowStatus.Activity.RUNNING, stored.activity().orElseThrow(),
                        "the plan's activity runs again"),
                () -> assertTrue(stored.pauseRecord().isEmpty(), "the pause record is cleared"),
                () -> assertEquals(AuditEvent.PLAN_STARTED, audit.event(), "the start is audited"),
                () -> assertEquals(PLAN, audit.details().get(AuditEvent.DETAIL_PLAN_ID),
                        "the audit names the plan"),
                () -> assertEquals(PlanPauseRecord.WEB, audit.details().get(AuditEvent.DETAIL_CHANNEL),
                        "the audit names the channel"),
                () -> assertEquals(DEVICE, audit.details().get(AuditEvent.DETAIL_DEVICE_ID),
                        "the audit names the device"),
                () -> assertFalse(audit.details().containsKey(AuditEvent.DETAIL_POINT),
                        "a start carries no pause point"));
        verify(workers);
    }

    @Test
    @DisplayName("start on a running plan is refused act_not_available naming running")
    void startOnRunningRefused() {
        writeStatus(status(RUNNING_PHASE, null));
        var workers = idlePort();

        var result = acts(workers).start(PLAN, PlanPauseRecord.CLI, null, AT, false);

        var refused = assertInstanceOf(PlanActivityActs.Result.Refused.class, result, "the start is refused");
        assertAll(
                () -> assertEquals(PlanActRefusal.ACT_NOT_AVAILABLE, refused.refusal(),
                        "the refusal is act_not_available"),
                () -> assertEquals(WorkflowStatus.Activity.RUNNING, refused.currentActivity(),
                        "the refusal names running"),
                () -> assertEquals("running", refused.activityName(), "the refusal carries running's name"),
                () -> assertTrue(events.isEmpty(), "a refused act is not audited"));
        verify(workers);
    }

    @Test
    @DisplayName("pause on an ended plan is refused plan_ended naming ended")
    void pauseOnEndedPlanRefused() {
        assertEndedRefused(true);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("malformedPauses")
    @DisplayName("a malformed act is answered by its schema, whatever the plan's activity")
    void schemaIsCheckedBeforeTheActivity(String caseName, String point, String channel,
            @Nullable String deviceId) {
        writeStatus(status(RUNNING_PHASE, pause(null)));
        var acts = acts(idlePort());

        assertThrows(IllegalArgumentException.class,
                () -> acts.pause(PLAN, point, channel, deviceId, AT, false),
                "the malformed pause is refused by its schema");

        assertAll(
                () -> assertEquals(WorkflowStatus.Activity.PAUSING, readStatus().activity().orElseThrow(),
                        "the refused pause left the pausing status in place"),
                () -> assertTrue(events.isEmpty(), "the refused pause is not audited"));
    }

    static Stream<Arguments> malformedPauses() {
        return Stream.of(
                Arguments.of("an unknown point", "later", PlanPauseRecord.CLI, null),
                Arguments.of("an undeclared channel", PlanPauseRecord.AFTER_TASK, "serial", null),
                Arguments.of("a device on the cli channel", PlanPauseRecord.AFTER_TASK, PlanPauseRecord.CLI,
                        DEVICE));
    }

    @Test
    @DisplayName("a start with a malformed channel is refused by its schema on a paused plan")
    void startChecksTheSchemaBeforeTheActivity() {
        writeStatus(status(RUNNING_PHASE, pause(AT)));
        var acts = acts(idlePort());
        var at = AT.plusSeconds(1);

        assertThrows(IllegalArgumentException.class,
                () -> acts.start(PLAN, "serial", null, at, false),
                "the malformed start is refused by its schema");

        assertAll(
                () -> assertEquals(WorkflowStatus.Activity.PAUSED, readStatus().activity().orElseThrow(),
                        "the refused start left the pause in place"),
                () -> assertTrue(events.isEmpty(), "the refused start is not audited"));
    }

    @Test
    @DisplayName("start on an ended plan is refused plan_ended naming ended")
    void startOnEndedPlanRefused() {
        assertEndedRefused(false);
    }

    private void assertEndedRefused(boolean pause) {
        writeStatus(status(ENDED_PHASE, null));
        var workers = idlePort();

        var result = pause
                ? acts(workers).pause(PLAN, PlanPauseRecord.AFTER_TASK, PlanPauseRecord.CLI, null, AT, false)
                : acts(workers).start(PLAN, PlanPauseRecord.CLI, null, AT, false);

        var refused = assertInstanceOf(PlanActivityActs.Result.Refused.class, result,
                "the ended-plan act is refused");
        assertAll(
                () -> assertEquals(PlanActRefusal.PLAN_ENDED, refused.refusal(), "the refusal is plan_ended"),
                () -> assertNull(refused.currentActivity(), "an ended plan names no activity"),
                () -> assertEquals("ended", refused.activityName(), "the refusal names the plan as ended"),
                () -> assertTrue(events.isEmpty(), "a refused act is not audited"));
        verify(workers);
    }

    @Test
    @DisplayName("with the released project handed in pause and start refuse project_released before the others")
    void projectReleasedGoesFirst() {
        writeStatus(status(RUNNING_PHASE, null));
        var workers = idlePort();
        var pause = acts(workers).pause(PLAN, PlanPauseRecord.AFTER_TASK, PlanPauseRecord.CLI, null, AT, true);
        var start = acts(workers).start(PLAN, PlanPauseRecord.CLI, null, AT, true);
        writeStatus(status(ENDED_PHASE, null));
        var ended = acts(workers).pause(PLAN, PlanPauseRecord.AFTER_TASK, PlanPauseRecord.CLI, null, AT, true);

        var refusedPause = assertInstanceOf(PlanActivityActs.Result.Refused.class, pause,
                "a running plan of a released project refuses the pause");
        var refusedStart = assertInstanceOf(PlanActivityActs.Result.Refused.class, start,
                "a running plan of a released project refuses the start");
        var refusedEnded = assertInstanceOf(PlanActivityActs.Result.Refused.class, ended,
                "an ended plan of a released project refuses the pause");
        assertAll("the released project refusal",
                () -> assertEquals(PlanActRefusal.PROJECT_RELEASED, refusedPause.refusal(),
                        "the pause is refused project_released"),
                () -> assertEquals(PlanActRefusal.PROJECT_RELEASED, refusedStart.refusal(),
                        "the start is refused project_released"),
                () -> assertEquals(PlanActRefusal.PROJECT_RELEASED, refusedEnded.refusal(),
                        "the ended plan is refused project_released before plan_ended"),
                () -> assertEquals(WorkflowStatus.Activity.RUNNING, refusedPause.currentActivity(),
                        "the pause names the current activity"),
                () -> assertNull(refusedEnded.currentActivity(),
                        "the ended plan has no activity"),
                () -> assertTrue(events.isEmpty(), "a refused act is not audited"));
        verify(workers);
    }

    @Test
    @DisplayName("a crash between the write and the rename leaves the previous status readable")
    void crashBetweenWriteAndRename() {
        writeStatus(status(RUNNING_PHASE, null));
        var workers = idlePort();
        var acts = acts(workers);
        var stop = new StopWrite();
        ScopeTransaction.StepHook hook = createMock(ScopeTransaction.StepHook.class);
        hook.after(ScopeTransaction.Step.STAGE, 0);
        expectLastCall();
        hook.after(ScopeTransaction.Step.JOURNAL, 0);
        expectLastCall().andThrow(stop);
        replay(hook);
        var at = AT.plusSeconds(1);

        var thrown = assertThrows(StopWrite.class,
                () -> acts.pause(PLAN, PlanPauseRecord.AFTER_TASK, PlanPauseRecord.CLI, null, at, false, hook),
                "the stop halts the commit");

        var stored = readStatus();
        assertAll(
                () -> assertSame(stop, thrown, "the stop exception propagates"),
                () -> assertEquals(WorkflowStatus.Activity.RUNNING, stored.activity().orElseThrow(),
                        "the previous status stays readable"),
                () -> assertTrue(stored.pauseRecord().isEmpty(), "the pause record was not applied"));
        verify(workers);
        verify(hook);
    }

    @Test
    @DisplayName("an act after a stopped write recovers the journal instead of refusing")
    void theNextActRecoversTheJournal() {
        writeStatus(status(RUNNING_PHASE, null));
        var workers = idlePort();
        var acts = acts(workers);
        var stop = new StopWrite();
        ScopeTransaction.StepHook hook = createMock(ScopeTransaction.StepHook.class);
        hook.after(ScopeTransaction.Step.STAGE, 0);
        expectLastCall();
        hook.after(ScopeTransaction.Step.JOURNAL, 0);
        expectLastCall().andThrow(stop);
        replay(hook);
        assertThrows(StopWrite.class,
                () -> acts.pause(PLAN, PlanPauseRecord.AFTER_TASK, PlanPauseRecord.CLI, null, AT, false, hook),
                "the stop halts the commit and leaves its journal");

        var again = acts.pause(PLAN, PlanPauseRecord.AFTER_TASK, PlanPauseRecord.CLI, null, AT.plusSeconds(1), false);

        assertAll(
                () -> assertEquals(WorkflowStatus.Activity.PAUSING, readStatus().activity().orElseThrow(),
                        "the recovery rolled the stopped pause forward"),
                () -> assertInstanceOf(PlanActivityActs.Result.Refused.class, again,
                        "the repeated pause sees the recovered pausing plan"),
                () -> assertTrue(events.stream().anyMatch(event -> AuditEvent.PLAN_PAUSED.equals(event.event())),
                        "the journal's owed pause audit was delivered by the recovery"));
    }

    @Test
    @DisplayName("start clears the bindings of the job an immediate pause cancelled")
    void startClearsTheBindingsOfACancelledJob() {
        writeStatus(status(RUNNING_PHASE, nowPause(AT)).toBuilder()
                .activeJob(new WorkflowStatus.ActiveJob(STATE, "b-0000000000000001")).build());
        var workers = idlePort();

        var result = acts(workers).start(PLAN, PlanPauseRecord.CLI, null, AT.plusSeconds(1), false);

        var stored = readStatus();
        assertAll(
                () -> assertEquals(new PlanActivityActs.Result.Done(), result, "the start is carried out"),
                () -> assertNull(stored.pause(), "the pause record is cleared"),
                () -> assertTrue(stored.activeJobBinding().isEmpty(), "the cancelled job's binding is cleared"));
        verify(workers);
    }

    @Test
    @DisplayName("start keeps the bindings a pause after the task did not cancel")
    void startKeepsTheBindingsOfAnAfterTaskPause() {
        writeStatus(status(RUNNING_PHASE, pause(null)).toBuilder()
                .activeJob(new WorkflowStatus.ActiveJob(STATE, "b-0000000000000001")).build());
        var workers = idlePort();

        var result = acts(workers).start(PLAN, PlanPauseRecord.CLI, null, AT.plusSeconds(1), false);

        var stored = readStatus();
        assertAll(
                () -> assertEquals(new PlanActivityActs.Result.Done(), result, "the start is carried out"),
                () -> assertNull(stored.pause(), "the pause record is cleared"),
                () -> assertTrue(stored.activeJobBinding().isPresent(), "the untouched job keeps its binding"));
        verify(workers);
    }

    @Test
    @DisplayName("an operator pause reached and started appends one paused wait row")
    void pauseAppendsOnePausedRow() {
        writeStatus(status(RUNNING_PHASE, pause(AT)));
        var workers = idlePort();
        var metrics = new MetricsStore(scope());
        var waits = new WaitSlices(metrics, SleepSpans.NONE);
        var acts = new PlanActivityActs(base, PROJECT, locks, events::add, Clock.fixed(AT, ZoneOffset.UTC),
                protocol, workers, null, waits);

        acts.start(PLAN, PlanPauseRecord.CLI, null, AT.plusSeconds(30), false);

        var rows = metrics.snapshot().waitRows();
        assertAll(
                () -> assertEquals(1, rows.size(), "the pause appends one wait row"),
                () -> assertEquals(WaitReason.PAUSED, rows.getFirst().waitReason(),
                        "the row carries the paused reason"),
                () -> assertEquals(MetricsRow.Phase.PHASE_5_EXECUTE, rows.getFirst().phase(),
                        "the row carries the plan's phase"),
                () -> assertEquals(AT, rows.getFirst().startedAt(), "the row starts when the pause was reached"),
                () -> assertEquals(30_000L, rows.getFirst().durationMs(), "the row ends when the start was carried out"),
                () -> assertTrue(rows.getFirst().deliberate(), "the operator pause is deliberate"));
        verify(workers);
    }

    /** What the crash test throws to stop the commit at a step boundary, as a killed process stops it. */
    private static final class StopWrite extends RuntimeException {

        @Serial
        private static final long serialVersionUID = 1L;
    }
}
