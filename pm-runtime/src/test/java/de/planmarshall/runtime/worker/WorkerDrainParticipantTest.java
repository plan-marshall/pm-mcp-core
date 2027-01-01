/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.net.Socket;
import java.net.URI;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.service.JobRunner;
import de.planmarshall.runtime.start.DrainParticipant;
import de.planmarshall.runtime.worker.WorkerSupervisor.StartOutcome;

/**
 * The supervisor as a drain participant (PM-WORK-3; Runtime &amp; Interaction Model, Drain): idle warm workers end on
 * {@code endIdle}, a running task continues up to the drain timeout, a worker that outlives it is force-ended with the
 * cause {@code drain} and its state left unwritten until its exit, and {@code awaitQuiet} answers at the deadline.
 * <p>
 * The contract data of this test are: the one second before the deadline, the lifecycle order, the {@code drain}
 * cause and the supervisor's cancel cause. The project, plan, sha and generation ids are the fixture's draws, not
 * contracts.
 */
@EnableGeneratorController
@DisplayName("Worker drain participant")
class WorkerDrainParticipantTest {

    private static final SupervisorEnvironment.StartGuard OPEN_GUARD = SupervisorEnvironment.StartGuard.open();

    private static final SupervisorEnvironment.EligibilityGate OPEN_GATE =
            SupervisorEnvironment.EligibilityGate.open();

    @TempDir
    Path base;

    private SupervisorTestFixture fixture;

    private SupervisorEnvironment environment;

    private WorkerSupervisor supervisor;

    private WorkerEnding ending;

    @BeforeEach
    void setUp() throws IOException {
        fixture = new SupervisorTestFixture(base);
        environment = fixture.environment(OPEN_GUARD, OPEN_GATE);
        supervisor = new WorkerSupervisor(environment);
        ending = new WorkerEnding(environment, () -> false, () -> {
        });
    }

    @Test
    @DisplayName("an idle warm worker ends on endIdle with the drain cause")
    void idleWarmWorkerEndsOnEndIdle() {
        var generation = started(RoleForm.WARM);
        supervisor.replaced(generation.advanceTo(WorkerLifecycle.WAITING));
        var participant = new WorkerDrainParticipant(supervisor, ending);

        participant.endIdle();

        assertTrue(ending.endRequested(generation.generationId()), "the idle worker is asked to end");
        assertEquals(Optional.of(EndCause.DRAIN), ending.requestedCause(generation.generationId()),
                "the idle end carries the drain cause");
    }

    @Test
    @DisplayName("a running task continues up to the drain timeout")
    void runningTaskContinues() {
        var generation = started(RoleForm.FRESH);
        supervisor.replaced(generation.advanceTo(WorkerLifecycle.WAITING)
                .advanceTo(WorkerLifecycle.OFFERED)
                .advanceTo(WorkerLifecycle.ACKNOWLEDGED)
                .advanceTo(WorkerLifecycle.EXECUTING));
        var participant = new WorkerDrainParticipant(supervisor, ending);

        var quiet = assertDoesNotThrowQuietly(participant, SupervisorTestFixture.NOW.minusSeconds(1));

        assertFalse(quiet, "a running task is not yet quiet");
        assertFalse(ending.endRequested(generation.generationId()), "a running task is not ended early");
        assertTrue(fixture.cancels.isEmpty(), "a running task is not cancelled");
    }

    @Test
    @DisplayName("a worker that outlives the timeout is force-ended with the drain cause and left queued")
    void outlivingWorkerIsForceEnded() {
        var generation = started(RoleForm.FRESH);
        supervisor.replaced(generation.advanceTo(WorkerLifecycle.WAITING));
        var participant = new WorkerDrainParticipant(supervisor, ending);

        var terminated = participant.terminateRemaining();

        assertAllTerminated(generation, terminated);
        assertTrue(fixture.writes.isEmpty(), "the state is written only after the exit");
        assertTrue(fixture.fences.isEmpty(), "the generation is fenced only after the exit");
    }

    @Test
    @DisplayName("awaitQuiet answers true when nothing runs and false at the deadline")
    void awaitQuietAnswersAtTheDeadline() throws Exception {
        var participant = new WorkerDrainParticipant(supervisor, ending);
        var quiet = participant.awaitQuiet(SupervisorTestFixture.NOW);

        var generation = started(RoleForm.FRESH);
        supervisor.replaced(generation.advanceTo(WorkerLifecycle.WAITING));
        var running = participant.awaitQuiet(SupervisorTestFixture.NOW.minusSeconds(1));

        assertTrue(quiet, "the idle participant reports quiet");
        assertFalse(running, "a running task is not quiet at deadline");
    }

    @Test
    @DisplayName("stopAdmitting stops the supervisor's starts")
    void stopAdmittingStopsStarts() {
        var participant = new WorkerDrainParticipant(supervisor, ending);
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        participant.stopAdmitting();

        var outcomes = supervisor.start(List.of(fixture.freshRequest(role)));

        assertFalse(supervisor.admitting(), "the supervisor stops admitting starts");
        assertTrue(outcomes.isEmpty(), "no worker starts while draining");
    }

    @Test
    @DisplayName("readmit admits starts again after stopAdmitting")
    void readmitAdmitsAgain() {
        var participant = new WorkerDrainParticipant(supervisor, ending);
        participant.stopAdmitting();
        var stopped = supervisor.admitting();
        participant.readmit();
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);

        var outcomes = supervisor.start(List.of(fixture.freshRequest(role)));

        assertAll(
                () -> assertFalse(stopped, "the supervisor must stop admitting"),
                () -> assertTrue(supervisor.admitting(), "readmit must admit starts again"),
                () -> assertEquals(1, outcomes.size(), "a start must succeed after readmit"),
                () -> assertInstanceOf(StartOutcome.Started.class, outcomes.getFirst(),
                        "the start must yield a worker"));
    }

    @Test
    @DisplayName("closing the participant closes every egress proxy the supervisor holds")
    void closeClosesEgressProxies() throws Exception {
        fixture = new SupervisorTestFixture(base, true);
        environment = fixture.environment(OPEN_GUARD, OPEN_GATE);
        supervisor = new WorkerSupervisor(environment);
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var outcome = supervisor.start(List.of(fixture.freshRequest(role))).getFirst();
        assertInstanceOf(StartOutcome.Started.class, outcome, "the worker with an endpoint starts");
        var port = URI.create(fixture.starts.getFirst().egressProxy()).getPort();
        try (var connected = new Socket("127.0.0.1", port)) {
            assertTrue(connected.isConnected(), "the egress proxy listens before the close");
        }
        var participant = new WorkerDrainParticipant(supervisor,
                new WorkerEnding(environment, () -> false, () -> {
                }));

        participant.close();

        assertThrows(IOException.class, () -> {
            try (var socket = new Socket("127.0.0.1", port)) {
                assertTrue(socket.isConnected(), "the closed proxy refuses the connection");
            }
        }, "the drain close stops the generation's egress proxy");
    }

    @Test
    @DisplayName("close releases the supervisor's timers")
    void closeReleasesTheTimers() {
        var closed = new AtomicBoolean();
        var timers = timers(closed);
        fixture.timers = timers;
        environment = fixture.environment(OPEN_GUARD, OPEN_GATE);
        supervisor = new WorkerSupervisor(environment);
        var participant = new WorkerDrainParticipant(supervisor, new WorkerEnding(environment, () -> false, () -> {
        }));

        participant.close();

        assertTrue(closed.get(), "the drain closes the supervisor's timers");
    }

    @Test
    @DisplayName("the running list names each leased task by its id and plan scope, not the idle workers")
    void runningListNamesLeasedTasks() {
        var task = fixture.plan + "-task";
        var leased = started(RoleForm.FRESH).advanceTo(WorkerLifecycle.WAITING).withLeasedTask(task);
        supervisor.replaced(leased);
        started(RoleForm.WARM);
        var participant = new WorkerDrainParticipant(supervisor, ending);

        var running = participant.running();

        assertAll(
                () -> assertTrue(running.isPresent(), "the worker participant is readable"),
                () -> assertEquals(List.of(new DrainParticipant.Running(DrainParticipant.Kind.TASK, task,
                                fixture.plan)), running.orElseThrow(),
                        "only the leased task is listed, scoped by its plan"));
    }

    private WorkerGeneration started(RoleForm form) {
        var role = fixture.role(RoleClass.WRITER, form, 1);
        var request = form == RoleForm.FRESH ? fixture.freshRequest(role) : fixture.warmRequest(role, fixture.workdir);
        return assertInstanceOf(StartOutcome.Started.class, supervisor.start(List.of(request)).getFirst(),
                "the drain test starts a worker on demand")
                .generation();
    }

    private static boolean assertDoesNotThrowQuietly(WorkerDrainParticipant participant, Instant deadline) {
        try {
            return participant.awaitQuiet(deadline);
        } catch (InterruptedException | IOException failure) {
            throw new AssertionError(failure);
        }
    }

    private void assertAllTerminated(WorkerGeneration generation, List<String> terminated) {
        assertEquals(List.of(generation.generationId()), terminated, "one worker reports its generation");
        assertEquals(Optional.of(EndCause.DRAIN), ending.requestedCause(generation.generationId()),
                "the end is requested with the drain cause");
        assertEquals(List.of(JobRunner.CancelCause.SUPERVISOR_END), fixture.cancels,
                "the end cancels the worker with supervisor end");
    }

    /**
     * @param closed set when the timers are closed
     * @return EasyMock timers that schedule nothing and record the close
     */
    private static WorkerTimers timers(AtomicBoolean closed) {
        WorkerTimers mock = createMock(WorkerTimers.class);
        expect(mock.schedule(anyObject(Instant.class), anyObject(Runnable.class))).andReturn(() -> {
        }).anyTimes();
        mock.close();
        expectLastCall().andAnswer(() -> {
            closed.set(true);
            return null;
        }).anyTimes();
        replay(mock);
        return mock;
    }
}
