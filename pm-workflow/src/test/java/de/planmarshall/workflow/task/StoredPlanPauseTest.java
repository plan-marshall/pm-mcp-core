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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord.Scope;
import de.planmarshall.core.queue.QueueTaskRecord.ScopeType;
import de.planmarshall.core.queue.QueueTaskRecord.Status;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import org.jspecify.annotations.Nullable;

/**
 * The lock-free pause reader of the task protocol (PM-WF-23; Runtime Lifecycle § Pausing and Starting a Plan): a stored
 * {@code pause} that reached its point answers paused, a running, pausing or missing status answers not paused, an
 * unreadable status answers paused (the operator's fail-closed decision, PLAN-CL-17 D6), the paused plan's task is
 * offered to no worker, and the pause survives a restart because the record is the state.
 * <p>
 * The plan ids, the project and the queue task id are the fixture's contract or generated; the role and the state come
 * from {@link TaskFixtures}.
 */
@EnableGeneratorController
@DisplayName("Stored plan pause")
class StoredPlanPauseTest {

    // The queue task id and the instants are the fixture's contract.
    private static final String QUEUE_TASK = "qt-0000000000000001";
    private static final String RUNNING_PHASE = "phase-5-execute";
    private static final String STATE = "execute.first";
    private static final Instant AT = Instant.parse("2026-10-23T10:00:00Z");

    @TempDir
    Path base;

    private String project;
    private String planId;
    private String otherPlanId;
    private TestLocks locks;
    private QueueStore queue;

    @BeforeEach
    void draw() {
        TaskFixtures.reseed();
        project = "project-" + CoreGenerators.lowerCaseWords(3, 12).next();
        planId = "plan-" + CoreGenerators.lowerCaseWords(3, 12).next();
        otherPlanId = "plan-" + CoreGenerators.lowerCaseWords(3, 12).next();
        locks = new TestLocks();
        queue = QueueStore.ofProject(base, project, locks);
    }

    private StoredPlanPause pause() {
        return new StoredPlanPause(base, project);
    }

    private WorkflowStatus status(String plan, @Nullable PlanPauseRecord pause) {
        return WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(plan)
                .phase(RUNNING_PHASE)
                .state(STATE)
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
                .retained(Map.of())
                .build();
    }

    private PlanPauseRecord paused(Instant reachedAt) {
        return new PlanPauseRecord(PlanPauseRecord.NOW, AT, reachedAt, PlanPauseRecord.CLI, null);
    }

    private PlanPauseRecord pausing() {
        return new PlanPauseRecord(PlanPauseRecord.AFTER_TASK, AT, null, PlanPauseRecord.CLI, null);
    }

    private void writeStatus(WorkflowStatus status) {
        var store = new WorkflowStatusStore(scope(status.scopeId()));
        try {
            Files.createDirectories(store.store().getParent());
            Files.write(store.store(), WorkflowStatusCodec.write(status));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private JournalScope scope(@Nullable String plan) {
        return JournalScope.plan(base, project, plan);
    }

    private static TaskProtocol protocol(QueueStore queue, TestLocks locks, PlanPause pause) {
        return TaskProtocol.builder(queue, locks).pause(pause).build();
    }

    @Test
    @DisplayName("a stored pause that reached its point answers paused")
    void storedPauseIsPaused() {
        writeStatus(status(planId, paused(AT)));

        assertTrue(pause().isPaused(planId), "the stored pause is the paused activity");
    }

    @Test
    @DisplayName("Matched control: a plan without a pause record answers not paused")
    void runningPlanIsNotPaused() {
        writeStatus(status(planId, null));

        assertFalse(pause().isPaused(planId), "a plan without a record runs");
    }

    @Test
    @DisplayName("a pausing plan still runs to its point and answers not paused")
    void pausingPlanIsNotPaused() {
        writeStatus(status(planId, pausing()));

        assertFalse(pause().isPaused(planId), "a pausing plan still runs to its point");
    }

    @Test
    @DisplayName("a plan without a status document answers not paused")
    void missingStatusIsNotPaused() {
        assertFalse(pause().isPaused(planId), "a missing status leaves the plan runnable");
    }

    @Test
    @DisplayName("an unreadable status document answers paused: the gate fails closed (PLAN-CL-17 D6)")
    void unreadableStatusIsPaused() {
        var store = new WorkflowStatusStore(scope(planId));
        try {
            Files.createDirectories(store.store().getParent());
            Files.write(store.store(), "not a status".getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        assertTrue(pause().isPaused(planId), "an unreadable status pauses the plan closed");
    }

    @Test
    @DisplayName("a paused plan's task is offered to no worker until the plan is started")
    void pausedPlanOffersNoTask() {
        writeStatus(status(planId, paused(AT)));
        queue.create(TaskFixtures.queued(QUEUE_TASK, TaskFixtures.ROLE)
                .scope(new Scope(ScopeType.PLAN, planId))
                .build());
        var protocol = protocol(queue, locks, pause());

        var whilePaused = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), AT);
        var queuedWhilePaused = queue.read(QUEUE_TASK).orElseThrow().status();
        writeStatus(status(planId, null));
        var afterStart = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), AT.plusSeconds(1));

        assertAll(
                () -> assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK), whilePaused,
                        "the paused plan's task is answered no task"),
                () -> assertEquals(Status.QUEUED, queuedWhilePaused,
                        "the paused plan leaves the task queued"),
                () -> assertInstanceOf(WaitAnswer.Offered.class, afterStart,
                        "the started plan offers its queued task"));
    }

    @Test
    @DisplayName("the pause of one plan does not read as the pause of another")
    void pauseIsPerPlan() {
        writeStatus(status(planId, paused(AT)));
        writeStatus(status(otherPlanId, null));

        assertAll(
                () -> assertTrue(pause().isPaused(planId), "the paused plan is the one that answers paused"),
                () -> assertFalse(pause().isPaused(otherPlanId), "the other plan keeps running"));
    }

    @Nested
    @DisplayName("After a restart")
    class AfterRestart {

        @Test
        @DisplayName("a fresh reader keeps the stored pause and its derived activity")
        void keepsThePause() {
            writeStatus(status(planId, paused(AT)));

            var restarted = pause();
            var stored = new WorkflowStatusStore(scope(planId)).read().orElseThrow();

            assertAll(
                    () -> assertTrue(restarted.isPaused(planId), "a restarted reader keeps the plan paused"),
                    () -> assertEquals(WorkflowStatus.Activity.PAUSED, stored.activity().orElseThrow(),
                            "the stored record keeps the paused activity"),
                    () -> assertEquals(paused(AT), stored.pauseRecord().orElseThrow(),
                            "the persisted pause record is the act's"));
        }
    }
}
