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

import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.profile.WorkerParameters;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleArtifact;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.WorkerState;
import de.planmarshall.core.store.WorkerStateCodec;
import de.planmarshall.runtime.job.SettlementStep;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The start failures the supervision pass alone sees (PM-WORK-3, Start-Failure Guard): a worker that dies between its
 * spawn and its first call is counted by the live guard, once, and a probe that dies so is over.
 * <p>
 * Hazard: only the pass reads such an exit. Where it does not hand it to the guard, the guard never reaches its count,
 * and a probe counts as under way until the daemon restarts, so the role stays shut.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Start failures the supervision pass observes")
class SupervisionPassStartFailureTest {

    @TempDir
    Path base;

    private final AtomicBoolean queued = new AtomicBoolean();

    private final List<WorkerSupervisor.StartOutcome> successors = new ArrayList<>();

    private SupervisorTestFixture fixture;

    private FileLockManager locks;

    private JobRecordStore jobs;

    private EffectiveRole role;

    private StartFailureGuard guard;

    private WorkerSupervisor supervisor;

    private WorkerEnding ending;

    private SupervisorCalls calls;

    private SupervisionPass pass;

    @BeforeEach
    void setUp() throws IOException {
        fixture = new SupervisorTestFixture(base);
        locks = new FileLockManager(_ -> {
        });
        jobs = JobRecordStore.ofProject(fixture.base, fixture.project);
        role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 1);
        guard = new StartFailureGuard(fixture.project, List::of, fixture.protocol, fixture.eventSink, fixture.clock);
        compose(guard, RoleClass.WRITER);
    }

    private void compose(SupervisorEnvironment.StartGuard over, RoleClass roleClass) {
        var environment = fixture.environment(over, SupervisorEnvironment.EligibilityGate.open());
        supervisor = new WorkerSupervisor(environment);
        ending = new WorkerEnding(environment, queued::get, () -> successors.addAll(start()));
        // Contract: the bounded wait and the silence grace of a harness profile, 270 s and 300 s
        var parameters = new WorkerParameters(true, 270, false, 600, 3, 300, false);
        var recycling = new WorkerRecycling(environment, ending, supervisor::generations,
                _ -> Optional.of(new RoleArtifact.Recycling(null, 20_000, null)), _ -> Optional.empty(), parameters);
        calls = new SupervisorCalls(supervisor, ending, recycling, parameters, _ -> roleClass);
        pass = new SupervisionPass(supervisor, calls, ending, recycling, _ -> Optional.empty(),
                new AgentStartedDetector(environment, _ -> new ProcessExecutables.Absent(), List::of, ending),
                _ -> {
                    throw new IllegalStateException("no worker of these scenarios holds a task");
                });
    }

    @Test
    @DisplayName("three workers that die before their first call hold the role and close its tasks once")
    void threeDeadWorkersHoldTheRole() {
        var error = Generators.letterStrings(8, 40).next();
        for (var worker = 1; worker < StartFailureGuard.HOLD_THRESHOLD; worker++) {
            dies(started(), error);
        }
        var closedBefore = List.copyOf(fixture.closedUnavailable);
        dies(started(), error);

        var next = start().getFirst();
        pass.run();

        assertAll(
                () -> assertEquals(List.of(), closedBefore, "two dead workers close no task yet"),
                () -> assertEquals(List.of(heldRole()), fixture.closedUnavailable,
                        "the third closes the role's tasks once"),
                () -> assertEquals(WorkerStartRefusal.ROLE_GUARD_HELD,
                        assertInstanceOf(WorkerSupervisor.StartOutcome.Declined.class, next,
                                "a held role starts no worker").reason(), "the guard declines the next start"),
                () -> assertEquals(List.of(error, error, error), reportedDetails(),
                        "each failure is reported with its output"));
    }

    @Test
    @DisplayName("the successor of a dead worker does not wait for the turn of another that died in the same pass")
    void aSuccessorWaitsForNoDeadWorker() {
        var reads = new AtomicInteger();
        // each read moves the clock by a third of the bound, so the second worker starts past it and owns the turn
        fixture.spacing = new HarnessStartSpacing(HarnessStartSpacing.SPACING_BOUND,
                () -> reads.getAndIncrement() * HarnessStartSpacing.SPACING_BOUND.toNanos() / 3);
        compose(guard, RoleClass.WRITER);
        role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 3);
        var request = fixture.freshRequest(role);
        supervisor.start(List.of(request, request)).stream()
                .map(WorkerSupervisor.StartOutcome.Started.class::cast)
                .map(WorkerSupervisor.StartOutcome.Started::generation).forEach(worker -> settle(worker, null));
        queued.set(true);
        fixture.startHook = _ -> queued.set(false);
        reads.set(0);

        pass.run();

        assertAll(
                () -> assertEquals(2, countedFailures(), "both workers died before a first call"),
                () -> assertEquals(1, successors.size(), "one successor starts for the queued task"),
                () -> assertEquals(1, reads.get(), "the successor takes the turn at once"));
    }

    @Test
    @DisplayName("three workers that die in one pass close the role's tasks once and start no successor")
    void deadWorkersOfOnePassAreCountedBeforeASuccessorStarts() {
        role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, StartFailureGuard.HOLD_THRESHOLD);
        var request = fixture.freshRequest(role);
        var workers = supervisor.start(List.of(request, request, request)).stream()
                .map(WorkerSupervisor.StartOutcome.Started.class::cast)
                .map(WorkerSupervisor.StartOutcome.Started::generation).toList();
        workers.forEach(worker -> settle(worker, null));
        queued.set(true);

        pass.run();

        assertAll(
                () -> assertEquals(StartFailureGuard.HOLD_THRESHOLD, workers.size(), "the role runs three workers"),
                () -> assertEquals(StartFailureGuard.HOLD_THRESHOLD, countedFailures(), "each worker is counted once"),
                () -> assertEquals(List.of(heldRole()), fixture.closedUnavailable, "the tasks are closed once"),
                () -> assertFalse(successors.isEmpty(), "each end asks for a successor"),
                () -> assertTrue(successors.stream().noneMatch(WorkerSupervisor.StartOutcome.Started.class::isInstance),
                        "the held role starts no successor"));
    }

    @Test
    @DisplayName("a probe that dies before its first call is over: another one starts after the backoff")
    void aDeadProbeIsFollowedByAnother() {
        hold();
        fixture.advance(StartFailureGuard.PROBE_BACKOFF);
        dies(started(), null);
        var directly = start().getFirst();
        fixture.advance(StartFailureGuard.PROBE_BACKOFF.minusSeconds(1));
        var tooEarly = start().getFirst();
        fixture.advance(StartFailureGuard.PROBE_BACKOFF);

        var second = start().getFirst();

        assertAll(
                () -> assertInstanceOf(WorkerSupervisor.StartOutcome.Declined.class, directly,
                        "the dead probe restarts the backoff"),
                () -> assertInstanceOf(WorkerSupervisor.StartOutcome.Declined.class, tooEarly,
                        "the guard holds until the backoff is over"),
                () -> assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class, second,
                        "the next probe starts after the backoff"));
    }

    @Test
    @DisplayName("a close the store refused is made good after the probe died")
    void anOwedCloseIsMadeGoodAfterADeadProbe() {
        fixture.closeUnavailableFailure.set(new UncheckedIOException(new IOException(RuntimeGenerators.words().next())));
        for (var worker = 0; worker < StartFailureGuard.HOLD_THRESHOLD; worker++) {
            dies(started(), null);
        }
        fixture.advance(StartFailureGuard.PROBE_BACKOFF);
        var probe = started();
        pass.run();
        var closedDuringTheProbe = List.copyOf(fixture.closedUnavailable);

        dies(probe, null);

        assertAll(
                () -> assertEquals(List.of(), closedDuringTheProbe, "a probe under way keeps the tasks open"),
                () -> assertEquals(List.of(heldRole()), fixture.closedUnavailable, "the dead probe makes the close good"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WARN.WORKER_TASKS_NOT_CLOSED.resolveIdentifierString());
    }

    @Test
    @DisplayName("a worker ended by its silence before its first call is counted")
    void aWorkerThatNeverCallsIsCounted() {
        for (var worker = 0; worker < StartFailureGuard.HOLD_THRESHOLD; worker++) {
            var silent = started();
            pass.run();
            // Contract: past the 600 s and the grace of 300 s of the parameters above
            fixture.advance(Duration.ofSeconds(901));
            dies(silent, null);
        }

        assertAll(
                () -> assertEquals(StartFailureGuard.HOLD_THRESHOLD, fixture.cancels.size(),
                        "every silent worker is terminated"),
                () -> assertTrue(guard.holds(name(), role.harness()), "three silent workers hold the role"),
                () -> assertTrue(rebuilt().holds(name(), role.harness()), "a rebuilt guard holds as well"));
    }

    @Test
    @DisplayName("an exit after the first call is a loss and counts nothing")
    void anExitAfterTheFirstCallCountsNothing() {
        for (var worker = 0; worker < StartFailureGuard.HOLD_THRESHOLD; worker++) {
            var connected = started();
            calls.callHeartbeat(connected.generationId(), fixture.clock.instant());
            dies(connected, null);
        }

        assertNothingCounted();
    }

    @Test
    @DisplayName("a zero_tool worker makes no call by design and counts nothing")
    void aZeroToolWorkerCountsNothing() {
        compose(guard, RoleClass.ZERO_TOOL);
        for (var worker = 0; worker < StartFailureGuard.HOLD_THRESHOLD; worker++) {
            dies(started(), null);
        }

        assertNothingCounted();
    }

    @ParameterizedTest
    @EnumSource(value = EndCause.class, names = {"PLAN_ENDED", "DRAIN", "CANCELLED", "RELEASED", "PAUSE_AT_ONCE"})
    @DisplayName("a worker the runtime ends before its first call counts nothing, and a probe ended so is over")
    void anInstructedEndCountsNothing(EndCause cause) {
        hold();
        var counted = countedFailures();
        fixture.advance(StartFailureGuard.PROBE_BACKOFF);
        var probe = started();
        ending.end(probe, cause);
        dies(probe, null);
        var directly = start().getFirst();
        fixture.advance(StartFailureGuard.PROBE_BACKOFF);

        var second = start().getFirst();

        assertAll(
                () -> assertEquals(counted, countedFailures(), "the instructed end is no start failure"),
                () -> assertInstanceOf(WorkerSupervisor.StartOutcome.Declined.class, directly,
                        "the ended probe restarts the backoff"),
                () -> assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class, second,
                        "the next probe starts after the backoff"));
    }

    @Test
    @DisplayName("a guard rebuilt from the registry counts no failure twice")
    void aRebuiltGuardCountsNoFailureTwice() {
        var built = new AtomicReference<StartFailureGuard>();
        compose(rebuiltAtTheFirstCount(built), RoleClass.WRITER);
        dies(started(), null);
        dies(started(), null);
        var heldAfterTwo = built.get().holds(name(), role.harness());
        var rebuiltAfterTwo = rebuilt().holds(name(), role.harness());

        dies(started(), null);

        assertAll(
                () -> assertFalse(heldAfterTwo, "the guard built at the first count holds two failures"),
                () -> assertFalse(rebuiltAfterTwo, "a guard built later holds two failures as well"),
                () -> assertTrue(built.get().holds(name(), role.harness()), "the third failure holds the role"),
                () -> assertTrue(rebuilt().holds(name(), role.harness()), "a rebuilt guard holds with it"));
    }

    @Test
    @DisplayName("the pass counts and closes with none of its monitors held")
    void theGuardIsToldOutsideTheMonitors() {
        var held = new ArrayList<Boolean>();
        SupervisorEnvironment.StartGuard watching = createNiceMock(SupervisorEnvironment.StartGuard.class);
        expect(watching.startFailed(anyString(), anyString(), anyString())).andAnswer(() -> {
            held.add(holdsAMonitor());
            return StartFailureReport.of((String) getCurrentArguments()[0], (String) getCurrentArguments()[1], null);
        }).once();
        watching.closeHeld(anyString(), anyString());
        expectLastCall().andAnswer(() -> {
            held.add(holdsAMonitor());
            return null;
        }).times(2);
        replay(watching);
        compose(watching, RoleClass.WRITER);

        dies(started(), null);

        assertEquals(List.of(false, false, false), held, "no monitor is held at the start, the count, the close");
    }

    @Test
    @DisplayName("a count that throws leaves the end of the worker complete and is not repeated")
    void aThrowingCountDoesNotKeepTheWorker() {
        var failure = RuntimeGenerators.words().next();
        SupervisorEnvironment.StartGuard failing = createMock(SupervisorEnvironment.StartGuard.class);
        expect(failing.holds(anyString(), anyString())).andReturn(false).anyTimes();
        expect(failing.heldMeanwhile(anyString(), anyString())).andReturn(false).anyTimes();
        failing.closeHeld(anyString(), anyString());
        expectLastCall().anyTimes();
        expect(failing.startFailed(anyString(), anyString(), anyString())).andThrow(new IllegalStateException(failure))
                .once();
        replay(failing);
        compose(failing, RoleClass.WRITER);
        var worker = started();

        dies(worker, null);
        pass.run();

        assertAll(
                () -> assertEquals(WorkerLifecycle.START_FAILED,
                        supervisor.generation(worker.generationId()).orElseThrow().lifecycle(), "the worker is recorded as ended"),
                () -> assertEquals(1, fixture.released.size(), "its model slot is released once"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WARN.WORKER_ADVANCE_FAILED.resolveIdentifierString());
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, failure);
    }

    @Test
    @DisplayName("a count that ends with a fault of the engine is reported, and the hold still closes the tasks")
    void aCountWithAnEngineFaultStillClosesTheTasks() {
        var failure = RuntimeGenerators.words().next();
        var closed = new ArrayList<String>();
        var fault = new InternalFaultException(InternalFaultException.Reason.STORE_LOCK_NOT_HELD, failure, Map.of());
        compose(failingGuard(fault, closed), RoleClass.WRITER);
        var worker = started();
        closed.clear();

        dies(worker, null);

        assertAll(
                () -> assertEquals(WorkerLifecycle.START_FAILED, lifecycleOf(worker),
                        "the worker is recorded as ended"),
                () -> assertEquals(List.of(name()), closed, "the same pass lets the guard close the tasks"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WARN.WORKER_ADVANCE_FAILED.resolveIdentifierString());
    }

    @Test
    @DisplayName("a count that throws anything else ends the pass with it, behind the end and the close")
    void aCountThatThrowsOtherwiseIsPassedOnLast() {
        var failure = new UnsupportedOperationException(RuntimeGenerators.words().next());
        var closed = new ArrayList<String>();
        compose(failingGuard(failure, closed), RoleClass.WRITER);
        var worker = started();
        closed.clear();
        settle(worker, null);

        var thrown = assertThrows(UnsupportedOperationException.class, pass::run, "the fault is passed on");

        assertAll(
                () -> assertSame(failure, thrown, "the fault of the count is the one passed on"),
                () -> assertEquals(WorkerLifecycle.START_FAILED, lifecycleOf(worker),
                        "the worker is recorded as ended"),
                () -> assertEquals(1, fixture.released.size(), "its model slot is released once"),
                () -> assertEquals(List.of(name()), closed, "the same pass lets the guard close the tasks"));
    }

    @Test
    @DisplayName("a dead worker is counted beside one whose end fails with a fault of the engine at every pass")
    void aFailingNeighbourKeepsNoWorkerUncounted() {
        var dead = deadBesideOneWhoseEndThrows(new InternalFaultException(
                InternalFaultException.Reason.STORE_LOCK_NOT_HELD, RuntimeGenerators.words().next(), Map.of()));

        pass.run();

        assertAll(
                () -> assertEquals(1, countedFailures(), "the dead worker is counted once"),
                () -> assertEquals(WorkerLifecycle.START_FAILED, lifecycleOf(dead), "the dead worker is ended"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WARN.WORKER_ADVANCE_FAILED.resolveIdentifierString());
    }

    @Test
    @DisplayName("a dead worker is counted also when the end of another one ends the pass with a fault")
    void aNeighbourThatEndsThePassKeepsNoWorkerUncounted() {
        var failure = new UnsupportedOperationException(RuntimeGenerators.words().next());
        var dead = deadBesideOneWhoseEndThrows(failure);

        var thrown = assertThrows(UnsupportedOperationException.class, pass::run, "the fault is passed on");

        assertAll(
                () -> assertSame(failure, thrown, "the fault of the end is the one passed on"),
                () -> assertEquals(1, countedFailures(), "the dead worker is counted once"),
                () -> assertEquals(WorkerLifecycle.START_FAILED, lifecycleOf(dead), "the dead worker is ended"));
    }

    /** A worker that died before its first call, and one started after it that connected and whose fence throws. */
    private WorkerGeneration deadBesideOneWhoseEndThrows(RuntimeException failure) {
        var neighbour = new AtomicReference<String>();
        WorkerProtocol failing = createNiceMock(WorkerProtocol.class);
        failing.fence(anyString());
        expectLastCall().andAnswer(() -> {
            if (getCurrentArguments()[0].equals(neighbour.get())) {
                throw failure;
            }
            return null;
        }).anyTimes();
        replay(failing);
        fixture.protocol = failing;
        compose(guard, RoleClass.WRITER);
        role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        var dead = started();
        var connected = started();
        neighbour.set(connected.generationId());
        calls.callHeartbeat(connected.generationId(), fixture.clock.instant());
        settle(dead, null);
        settle(connected, null);
        return dead;
    }

    /** A guard whose count throws, and that notes each role it is asked to close the tasks of. */
    private static SupervisorEnvironment.StartGuard failingGuard(RuntimeException failure, List<String> closed) {
        SupervisorEnvironment.StartGuard failing = createMock(SupervisorEnvironment.StartGuard.class);
        expect(failing.holds(anyString(), anyString())).andReturn(false).anyTimes();
        expect(failing.heldMeanwhile(anyString(), anyString())).andReturn(false).anyTimes();
        expect(failing.startFailed(anyString(), anyString(), anyString())).andThrow(failure).once();
        failing.closeHeld(anyString(), anyString());
        expectLastCall().andAnswer(() -> {
            closed.add((String) getCurrentArguments()[0]);
            return null;
        }).anyTimes();
        replay(failing);
        return failing;
    }

    private WorkerLifecycle lifecycleOf(WorkerGeneration worker) {
        return supervisor.generation(worker.generationId()).orElseThrow().lifecycle();
    }

    private boolean holdsAMonitor() {
        return Thread.holdsLock(pass) || Thread.holdsLock(calls) || Thread.holdsLock(supervisor)
                || Thread.holdsLock(ending);
    }

    private void hold() {
        for (var worker = 0; worker < StartFailureGuard.HOLD_THRESHOLD; worker++) {
            dies(started(), null);
        }
    }

    private List<WorkerSupervisor.StartOutcome> start() {
        return supervisor.start(List.of(role.form() == RoleForm.FRESH ? fixture.freshRequest(role)
                : fixture.warmRequest(role, fixture.workdir)));
    }

    private WorkerGeneration started() {
        return assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class, start().getFirst(),
                "the role starts a worker").generation();
    }

    /** Lets the worker exit without a call, with the given output in its log, and runs the pass that observes it. */
    private void dies(WorkerGeneration worker, @Nullable String output) {
        settle(worker, output);
        pass.run();
    }

    private void settle(WorkerGeneration worker, @Nullable String output) {
        try {
            if (output != null) {
                var log = jobs.logPath(worker.jobId());
                Files.createDirectories(log.getParent());
                Files.write(log, output.getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        var running = running(worker);
        try (var transaction = locks.openTransaction()) {
            jobs.writeAhead(transaction, running);
        }
        SettlementStep.fate(jobs, locks).run(settled(running));
    }

    private SettlementStep.Settled settled(JobRecord running) {
        return new SettlementStep.Settled(running.toBuilder().status(JobRecord.Status.ENDED)
                .fate(JobRecord.Fate.FAILED).outcomeRow(2).spawnedAt(SupervisorTestFixture.NOW)
                .endedAt(SupervisorTestFixture.NOW.plusSeconds(30)).childWallMs(30_000L).exitCode(1L).build(), null);
    }

    private JobRecord running(WorkerGeneration worker) {
        var state = WorkerState.builder().role(worker.role()).configurationDigest(worker.configurationDigest())
                .roleClass(WorkerState.RoleClass.WRITER).form(WorkerState.Form.WARM).harness(worker.harness())
                .harnessVersion("1.5.0").profileSource(WorkerState.ProfileSource.RELEASE)
                .profileDigest("sha256:" + fixture.sha).model(worker.model()).generationId(worker.jobId())
                .workdir(new WorkerState.Workdir(WorkerState.Workdir.Kind.PROJECT_CHECKOUT, null))
                .promptDigest(fixture.sha).jobTokenSha256(fixture.sha).connectedAt(null)
                .state(WorkerState.State.WAITING).stateAt(SupervisorTestFixture.NOW).servedTasks(List.of())
                .idleWakeups(0L).contextTokens(WorkerState.ContextTokens.NOT_MEASURED).deliveredSkills(List.of())
                .startFailure(false).build();
        return JobRecord.builder().jobId(worker.jobId()).execution(JobRecord.Execution.PROCESS)
                .scope(new JobRecord.Scope(JobRecord.Scope.Type.PROJECT, null)).worker(WorkerStateCodec.write(state))
                .egress(JobRecord.Egress.UNENFORCED).gitMetadata(JobRecord.GitMetadata.UNENFORCED)
                .budgetKey("worker:implementer").budgetSeconds(60)
                .budgetDerivation(new JobRecord.BudgetDerivation(JobRecord.BudgetDerivation.Kind.FLOOR_DEFAULT, null))
                .status(JobRecord.Status.RUNNING).confinement(JobRecord.Confinement.UNAVAILABLE)
                .createdAt(SupervisorTestFixture.NOW).clampedValues(List.of()).build();
    }

    private StartFailureGuard rebuilt() {
        return new StartFailureGuard(fixture.project, supervisor::generations, fixture.protocol, _ -> {
        }, fixture.clock);
    }

    /** @return a guard that is built over the registry only when the first failure is counted */
    private SupervisorEnvironment.StartGuard rebuiltAtTheFirstCount(AtomicReference<StartFailureGuard> built) {
        SupervisorEnvironment.StartGuard late = createNiceMock(SupervisorEnvironment.StartGuard.class);
        expect(late.startFailed(anyString(), anyString(), anyString())).andAnswer(() -> {
            if (built.get() == null) {
                built.set(rebuilt());
            }
            return built.get().startFailed((String) getCurrentArguments()[0], (String) getCurrentArguments()[1],
                    (String) getCurrentArguments()[2]);
        }).anyTimes();
        replay(late);
        return late;
    }

    private void assertNothingCounted() {
        assertAll(
                () -> assertEquals(0, countedFailures(), "no start failure is counted"),
                () -> assertFalse(guard.holds(name(), role.harness()), "the guard stays open"),
                () -> assertEquals(List.of(), fixture.closedUnavailable, "no task of the role is closed"));
    }

    private int countedFailures() {
        return reportedDetails().size();
    }

    private List<String> reportedDetails() {
        return fixture.events.getValues().stream()
                .filter(event -> AuditEvent.WORKER_START_FAILED.equals(event.event()))
                .map(event -> (String) event.details().get("harness_error")).toList();
    }

    private String name() {
        return role.artifact().name();
    }

    private String heldRole() {
        return name() + "/" + role.harness();
    }
}
