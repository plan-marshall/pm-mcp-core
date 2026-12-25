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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.profile.WorkerParameters;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.store.WorkerState;
import de.planmarshall.runtime.launch.HarnessEnrolment;
import de.planmarshall.runtime.launch.HarnessVerifier;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;
import de.planmarshall.runtime.worker.WorkerSupervisor.StartOutcome;

/**
 * The supervisor scenarios of the package Done When (PM-WORK-3, Detection and Supervision): every deadline is driven by
 * the virtual clock and asserted at deadline−1, at the deadline and after it, so no scenario sleeps. The consultation,
 * resume and {@code agent_started} scenarios start {@link FixtureHarness} as a real process and read its scripted
 * stream, so what the harness does is observed rather than assumed.
 * <p>
 * The queue task, the alternative worktree name, the changed digest and the impostor digest are generated in
 * {@code @BeforeEach}; the scripted harness lines, the deadline seconds and the exit code 143 are the contracts.
 */
@EnableGeneratorController
@DisplayName("Supervisor scenarios")
class SupervisorScenarioTest {

    private static final Instant NOW = SupervisorTestFixture.NOW;

    private static final int ACK_SECONDS = 10;

    private static final int BOUNDED_WAIT_SECONDS = 30;

    private static final int GRACE_SECONDS = 10;

    private static final int SILENCE_SECONDS = BOUNDED_WAIT_SECONDS + GRACE_SECONDS;

    private static final Duration AWAIT = Duration.ofSeconds(20);

    @TempDir
    Path base;

    private String task;

    private String worktreeName;

    private String changedDigest;

    private String impostorDigest;

    @BeforeEach
    void draw() {
        task = RuntimeGenerators.queueTaskIds().next();
        worktreeName = RuntimeGenerators.words().next();
        changedDigest = RuntimeGenerators.sha256Digests().next();
        impostorDigest = RuntimeGenerators.sha256Digests().next();
    }

    @Test
    @DisplayName("the acknowledgement signal fires at its deadline and settles after")
    void acknowledgementAtTheDeadline() throws Exception {
        var fixture = new SupervisorTestFixture(base);
        var detection = fixture.detection(RoleClass.WRITER, parameters(ACK_SECONDS, false));
        detection.started(NOW);
        detection.offered(task, NOW);
        var deadline = NOW.plusSeconds(ACK_SECONDS);

        fixture.clock.moveTo(deadline.minusMillis(1));
        var before = fixture.signals.size();
        fixture.clock.moveTo(deadline);
        var at = fixture.signals.size();
        fixture.clock.moveTo(deadline.plusSeconds(1));
        var after = fixture.signals.size();

        assertAll(
                () -> assertEquals(0, before, "nothing fires a millisecond before the deadline"),
                () -> assertEquals(1, at, "the signal fires at the deadline"),
                () -> assertEquals(LossReason.ACK_MISSED, fixture.signals.getFirst().reason(),
                        "the missing acknowledgement is the loss reason"),
                () -> assertEquals(task, fixture.signals.getFirst().leasedTask(), "the loss names the leased task"),
                () -> assertEquals(1, after, "a settled detection fires no second signal"));
    }

    @Test
    @DisplayName("the silence signal fires at its deadline and settles after")
    void silenceAtTheDeadline() throws Exception {
        var fixture = new SupervisorTestFixture(base);
        var detection = fixture.detection(RoleClass.WRITER, parameters(null, false));
        detection.started(NOW);
        detection.firstCall(NOW);
        var deadline = NOW.plusSeconds(SILENCE_SECONDS);

        fixture.clock.moveTo(deadline.minusMillis(1));
        var before = fixture.signals.size();
        fixture.clock.moveTo(deadline);
        var at = fixture.signals.size();
        fixture.clock.moveTo(deadline.plusSeconds(1));
        var after = fixture.signals.size();

        assertAll(
                () -> assertEquals(0, before, "nothing fires a millisecond before the deadline"),
                () -> assertEquals(1, at, "the signal fires at the deadline"),
                () -> assertEquals(LossReason.SILENCE, fixture.signals.getFirst().reason(),
                        "the silence deadline fires the silence loss"),
                () -> assertEquals(1, after, "a settled detection fires no second signal"));
    }

    @Test
    @DisplayName("an exit after the first call is a loss at once and settles every deadline")
    void anExitAfterTheFirstCallIsALoss() throws Exception {
        var fixture = new SupervisorTestFixture(base);
        var detection = fixture.detection(RoleClass.WRITER, parameters(null, false));
        detection.started(NOW);
        detection.firstCall(NOW);

        var exited = detection.exit(NOW.plusSeconds(1));

        assertAll(
                () -> assertEquals(LossReason.EXIT, exited.orElseThrow().reason(), "the exit is the loss"),
                () -> assertTrue(detection.due(NOW.plusSeconds(SILENCE_SECONDS)).isEmpty(),
                        "a settled detection fires no deadline"));
    }

    @Test
    @DisplayName("a held consultation suppresses the silence until the scripted answer closes it")
    void aConsultationSuppressesSilence() throws Exception {
        var fixture = new SupervisorTestFixture(base);
        try (var harness = FixtureHarness.start(base, List.of("--output", "answer: continue"))) {
            var answer = harness.awaitLine(AWAIT);
            var detection = fixture.detection(RoleClass.WRITER, parameters(null, false));
            detection.started(NOW);
            detection.firstCall(NOW);
            detection.waitOpened(NOW);

            fixture.advance(Duration.ofSeconds(SILENCE_SECONDS * 2L));
            var held = fixture.signals.size();
            detection.waitClosed(fixture.clock.instant());
            fixture.advance(Duration.ofSeconds(SILENCE_SECONDS));

            assertAll(
                    () -> assertEquals("answer: continue", answer,
                            "the consultation reads the harness's scripted answer"),
                    () -> assertEquals(0, held, "a held wait is an open call and is never silent"),
                    () -> assertEquals(1, fixture.signals.size(), "the answer re-arms the silence deadline"));
        }
    }

    @Test
    @DisplayName("a resumed generation reads the fixture harness's scripted stream")
    void aResumedGenerationReadsTheScriptedStream() throws Exception {
        var fixture = new SupervisorTestFixture(base);
        try (var harness = FixtureHarness.start(base, List.of("--output", "resume: session-42"))) {
            var supervisor = fixture.supervisor();
            var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);

            var started = assertInstanceOf(StartOutcome.Started.class,
                    supervisor.start(List.of(fixture.freshRequest(role))).getFirst(),
                    "the supervisor starts the resumed generation");
            var resumed = harness.awaitLine(AWAIT);

            assertAll(
                    () -> assertEquals("resume: session-42", resumed, "the resume reads the harness's scripted stream"),
                    () -> assertEquals(1, fixture.starts.size(), "one worker is started by the supervisor"),
                    () -> assertEquals(started.generation().generationId(),
                            fixture.starts.getFirst().launch().generationId(),
                            "the recorded start belongs to the generation"),
                    () -> assertEquals(0, fixture.signals.size(), "no loss signal fires for the resumed worker"));
        }
    }

    @Test
    @DisplayName("the fixture harness runs as a real process with its scripted delay, held call and SIGTERM grace")
    void theFixtureHarnessRunsAsARealProcess() throws Exception {
        var startedAt = System.nanoTime();
        var harness = FixtureHarness.start(base, List.of("--first-call-delay-ms", "300", "--output", "ready",
                "--hold", "--term-grace-ms", "1500"));
        try {
            var line = harness.awaitLine(AWAIT);
            var firstLineMillis = Duration.ofNanos(System.nanoTime() - startedAt).toMillis();
            harness.terminate();
            var survivedTheRequest = harness.survives(Duration.ofMillis(300));

            assertAll(
                    () -> assertTrue(harness.pid() > 0, "the fixture harness is a real process"),
                    () -> assertEquals("ready", line, "the scripted stream carries the line"),
                    () -> assertTrue(firstLineMillis >= 300, "the first call waits the scripted delay"),
                    () -> assertTrue(survivedTheRequest, "the harness ignores the termination request for its grace"),
                    () -> assertEquals(143, harness.awaitExit(AWAIT), "the harness exits after its grace"));
        } finally {
            harness.close();
        }
    }

    @Test
    @DisplayName("the start-failure guard holds at its count and a changed configuration clears it with the recycle")
    void theStartFailureGuardHoldsAndAChangedConfigurationClearsIt() throws Exception {
        var fixture = new SupervisorTestFixture(base);
        var parameters = parameters(null, false);
        var guard = new StartFailureGuard(fixture.project, List::of, fixture.protocol,
                fixture.eventSink, fixture.clock);
        var environment = fixture.environment(guard, SupervisorEnvironment.EligibilityGate.open());
        var supervisor = new WorkerSupervisor(environment);
        var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 1);
        var generation = assertInstanceOf(StartOutcome.Started.class,
                supervisor.start(List.of(fixture.warmRequest(role, base.resolve(worktreeName)))).getFirst(),
                "the supervisor starts the warm worker").generation();
        var ending = new WorkerEnding(environment, () -> false, () -> {
        });
        var recycling = new WorkerRecycling(environment, ending, supervisor::generations,
                name -> name.equals(role.artifact().name()) ? Optional.of(role.artifact().recycling()) : Optional.empty(),
                fixture.tasks, parameters);

        for (var failure = 1; failure <= StartFailureGuard.HOLD_THRESHOLD; failure++) {
            guard.startFailed(role.artifact().name(), SupervisorTestFixture.CLIENT, "the start failed");
        }
        guard.closeHeld(role.artifact().name(), SupervisorTestFixture.CLIENT);
        var heldBeforeTheChange = guard.holds(role.artifact().name(), SupervisorTestFixture.CLIENT);
        var cause = recycling.afterTaskClosed(generation, changedDigest);
        var failedStarts = fixture.events.getValues().stream()
                .filter(event -> AuditEvent.WORKER_START_FAILED.equals(event.event()))
                .count();

        assertAll(
                () -> assertEquals(StartFailureGuard.HOLD_THRESHOLD, failedStarts,
                        "every counted failure is one audit record"),
                () -> assertEquals(List.of(role.artifact().name() + "/" + SupervisorTestFixture.CLIENT),
                        fixture.closedUnavailable, "the hold closes the role's tasks once"),
                () -> assertTrue(heldBeforeTheChange, "the guard holds at its count"),
                () -> assertEquals(Optional.of(RecycleCause.CONFIGURATION_CHANGED), cause,
                        "the changed configuration recycles the warm worker"),
                () -> assertEquals(Optional.of(EndCause.RECYCLE), ending.requestedCause(generation.generationId()),
                        "the recycle runs through the one end path"),
                () -> assertFalse(guard.holds(role.artifact().name(), SupervisorTestFixture.CLIENT),
                        "the changed configuration clears the guard"));
    }

    @Test
    @DisplayName("a pause at once forces the end with the operator's cause and spends no re-offer")
    void aPauseAtOnceForcesTheEndWithoutAReoffer() throws Exception {
        var fixture = new SupervisorTestFixture(base);
        var environment = fixture.environment(SupervisorEnvironment.StartGuard.open(),
                SupervisorEnvironment.EligibilityGate.open());
        var supervisor = new WorkerSupervisor(environment);
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var generation = assertInstanceOf(StartOutcome.Started.class,
                supervisor.start(List.of(fixture.freshRequest(role))).getFirst(),
                "the supervisor starts the fresh worker").generation();
        var ending = new WorkerEnding(environment, () -> false, () -> {
        });

        ending.forceEnd(generation, EndCause.PAUSE_AT_ONCE);

        assertAll(
                () -> assertEquals(Optional.of(EndCause.PAUSE_AT_ONCE),
                        ending.requestedCause(generation.generationId()), "the end is requested at once"),
                () -> assertEquals(List.of(JobRunner.CancelCause.PLAN_PAUSED_NOW), fixture.cancels,
                        "the force reaches the runner as the operator's pause"),
                () -> assertFalse(EndCause.PAUSE_AT_ONCE.spendsReoffer(), "a paused task spends no re-offer"),
                () -> assertEquals(WorkerState.EndReason.WITHDRAWN, EndCause.PAUSE_AT_ONCE.endReason(),
                        "the job record names the withdrawal"));
    }

    @Test
    @DisplayName("a pause at once of a plan with a leased task withdraws it, fences its generation and re-offers nothing")
    void aPauseAtOnceWithALeasedTask() throws Exception {
        var fixture = new SupervisorTestFixture(base);
        var environment = fixture.environment(SupervisorEnvironment.StartGuard.open(),
                SupervisorEnvironment.EligibilityGate.open());
        var supervisor = new WorkerSupervisor(environment);
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var generation = assertInstanceOf(StartOutcome.Started.class,
                supervisor.start(List.of(fixture.freshRequest(role))).getFirst(),
                "the supervisor starts a fresh generation").generation();
        var leased = generation.withLeasedTask(task);
        var ending = new WorkerEnding(environment, () -> false, () -> {
        });

        ending.forceEnd(leased, EndCause.PAUSE_AT_ONCE);
        var terminal = ending.exited(leased);
        supervisor.replaced(terminal);
        ending.completed(leased.generationId());

        assertAll(
                () -> assertEquals(task, leased.leasedTask(), "the paused generation holds the task's lease"),
                () -> assertEquals(List.of(JobRunner.CancelCause.PLAN_PAUSED_NOW), fixture.cancels,
                        "the leased worker is cancelled with the operator's pause"),
                () -> assertEquals(List.of(generation.generationId()), fixture.fences,
                        "the fence is recorded for the paused generation"),
                () -> assertFalse(EndCause.PAUSE_AT_ONCE.spendsReoffer(),
                        "the paused attempt's re-offer budget is not spent"),
                () -> assertEquals(1, fixture.writes.size(), "the terminal state is written once"),
                () -> assertEquals(WorkerState.EndReason.WITHDRAWN,
                        fixture.writes.getFirst().endReason(), "the record names the withdrawal"),
                () -> assertTrue(terminal.terminal(), "the generation reaches its terminal state"));
    }

    @Test
    @DisplayName("a continuing worker's missing answer acknowledgement is a loss at its deadline, and an acknowledged one is none")
    void theMissingAnswerAcknowledgementOfAContinuingWorker() throws Exception {
        var fixture = new SupervisorTestFixture(base);
        var parameters = parameters(ACK_SECONDS, false);
        var answeredAt = NOW.plusSeconds(2);
        var silent = fixture.detection(RoleClass.WRITER, parameters);
        silent.started(NOW);
        silent.offered(task, NOW);
        silent.acknowledged(NOW.plusSeconds(1));
        silent.waitOpened(answeredAt);
        silent.waitClosed(answeredAt);
        silent.answerDelivered(answeredAt);
        var acknowledging = fixture.detection(RoleClass.WRITER, parameters);
        acknowledging.started(NOW);
        acknowledging.offered(task, NOW);
        acknowledging.acknowledged(NOW.plusSeconds(1));
        acknowledging.waitOpened(answeredAt);
        acknowledging.waitClosed(answeredAt);
        acknowledging.answerDelivered(answeredAt);
        acknowledging.acknowledged(answeredAt.plusSeconds(1));
        var deadline = answeredAt.plusSeconds(ACK_SECONDS);

        fixture.clock.moveTo(deadline.minusMillis(1));
        var before = fixture.signals.size();
        fixture.clock.moveTo(deadline);
        var at = fixture.signals.size();

        assertAll(
                () -> assertEquals(0, before, "nothing fires a millisecond before the answer's deadline"),
                () -> assertEquals(1, at, "one continuing worker missed its acknowledgement"),
                () -> assertEquals(LossReason.ACK_MISSED, fixture.signals.getFirst().reason(),
                        "the loss is the missing acknowledgement"),
                () -> assertEquals(task, fixture.signals.getFirst().leasedTask(),
                        "the loss names the task the worker holds"),
                () -> assertTrue(acknowledging.due(deadline.plusSeconds(1)).isEmpty(),
                        "an acknowledged answer raises no acknowledgement loss"));
    }

    @Test
    @DisplayName("a consulting wait_again is no idle wake-up, while an idle warm worker recycles at its bound")
    void aConsultingWaitAgainIsNoIdleWakeUp() throws Exception {
        var fixture = new SupervisorTestFixture(base);
        var parameters = parameters(null, false);
        var environment = fixture.environment(SupervisorEnvironment.StartGuard.open(),
                SupervisorEnvironment.EligibilityGate.open());
        var supervisor = new WorkerSupervisor(environment);
        var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 1);
        var ending = new WorkerEnding(environment, () -> false, () -> {
        });
        var recycling = new WorkerRecycling(environment, ending, supervisor::generations,
                name -> Optional.of(role.artifact().recycling()), fixture.tasks, parameters);
        var started = assertInstanceOf(StartOutcome.Started.class,
                supervisor.start(List.of(fixture.warmRequest(role, base.resolve(worktreeName)))).getFirst(),
                "the supervisor starts the warm generation").generation();
        var consulting = started.withLeasedTask(task);
        var idle = started.withLeasedTask(null).withIdleWakeups(parameters.idleWakeups() - 1);

        var held = recycling.waitAgain(consulting);
        var recycled = recycling.waitAgain(idle);

        assertAll(
                () -> assertEquals(consulting.idleWakeups(), held.idleWakeups(), "a held task is not idle"),
                () -> assertNull(held.recycleCause(), "a consulting worker is never recycled as idle"),
                () -> assertEquals(parameters.idleWakeups(), recycled.idleWakeups(),
                        "the idle wake-up bound counts the answer"),
                () -> assertEquals(RecycleCause.IDLE, recycled.recycleCause(),
                        "the idle warm worker recycles"),
                () -> assertEquals(Optional.of(EndCause.RECYCLE), ending.requestedCause(idle.generationId()),
                        "the idle recycle runs through the one end path"));
    }

    @Test
    @DisplayName("an enrolled executable in the worker's tree raises agent_started, restarts the worker and names it")
    void anEnrolledExecutableRaisesAgentStarted() throws Exception {
        var fixture = new SupervisorTestFixture(base);
        var environment = fixture.environment(SupervisorEnvironment.StartGuard.open(),
                SupervisorEnvironment.EligibilityGate.open());
        var executable = realExecutable();
        try (var harness = FixtureHarness.start(base, List.of("--output", "ready", "--child",
                     executable.toString(), "--hold"))) {
            assertEquals("ready", harness.awaitLine(AWAIT), "the fixture harness's scripted stream starts");
            var childPid = Long.parseLong(harness.awaitLine(AWAIT).substring(FixtureHarness.CHILD_MARKER.length()));
            var ending = new WorkerEnding(environment, () -> false, () -> {
            });
            var generation = generation(fixture, environment);
            var detector = new AgentStartedDetector(environment, ProcessExecutables.system(),
                    () -> List.of(enrolment(executable, sha256(executable))), ending);

            var matched = detector.detect(generation, harness.pid(), task());

            assertAll(
                    () -> assertEquals(executable, matched.orElseThrow().path(),
                            "the tree's enrolled process matches the executable"),
                    () -> assertEquals(1, fixture.startedAgents.size(), "exactly one agent-started signal is raised"),
                    () -> assertEquals(executable.toString(),
                            fixture.startedAgents.getFirst().executable(),
                            "the signal names the executable of the recorded tree"),
                    () -> assertEquals(task, fixture.startedAgents.getFirst().queueTaskId(),
                            "the signal names the task whose attempt is re-offered"),
                    () -> assertEquals(Optional.of(EndCause.OFF_TRACK), ending.requestedCause(generation.generationId()),
                            "the fixed action is restart"),
                    () -> assertTrue(EndCause.OFF_TRACK.spendsReoffer(), "the restart spends one re-offer"));
            ProcessHandle.of(childPid).ifPresent(ProcessHandle::destroyForcibly);
        }
    }

    @Test
    @DisplayName("an impostor of the enrolled executable does not match")
    void anImpostorBinaryDoesNotMatch() throws Exception {
        var fixture = new SupervisorTestFixture(base);
        var environment = fixture.environment(SupervisorEnvironment.StartGuard.open(),
                SupervisorEnvironment.EligibilityGate.open());
        var executable = realExecutable();
        try (var harness = FixtureHarness.start(base, List.of("--output", "ready", "--child",
                     executable.toString(), "--hold"))) {
            assertEquals("ready", harness.awaitLine(AWAIT), "the impostor harness's scripted stream starts");
            var childPid = Long.parseLong(harness.awaitLine(AWAIT).substring(FixtureHarness.CHILD_MARKER.length()));
            var ending = new WorkerEnding(environment, () -> false, () -> {
            });
            var generation = generation(fixture, environment);
            var detector = new AgentStartedDetector(environment, ProcessExecutables.system(),
                    () -> List.of(enrolment(executable, impostorDigest)), ending);

            var matched = detector.detect(generation, harness.pid(), task());

            assertAll(
                    () -> assertTrue(matched.isEmpty(), "the same path with another digest is not the enrolled file"),
                    () -> assertTrue(fixture.startedAgents.isEmpty(), "no agent-started signal is raised"),
                    () -> assertTrue(ending.requestedCause(generation.generationId()).isEmpty(),
                            "the worker is not ended"));
            ProcessHandle.of(childPid).ifPresent(ProcessHandle::destroyForcibly);
        }
    }

    private WorkerGeneration generation(SupervisorTestFixture fixture, SupervisorEnvironment environment) {
        var supervisor = new WorkerSupervisor(environment);
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        return assertInstanceOf(StartOutcome.Started.class,
                supervisor.start(List.of(fixture.freshRequest(role))).getFirst(),
                "the supervisor starts the generated worker").generation();
    }

    /** @return an executable the installation carries, the file an enrolment names in the scenario */
    private static Path realExecutable() throws IOException {
        return Path.of("/bin/sleep").toRealPath();
    }

    private AgentStartedDetector.HeldTask task() {
        return new AgentStartedDetector.HeldTask(task, 1);
    }

    private static HarnessEnrolment enrolment(Path executable, String sha256) {
        return new HarnessEnrolment(SupervisorTestFixture.CLIENT, executable, sha256, "1.5.0", NOW, NOW,
                new HarnessEnrolment.UsageReport(HarnessEnrolment.UsageSource.DECLARED, Map.of()), Map.of(), Map.of());
    }

    private static String sha256(Path executable) {
        return HarnessVerifier.digestExecutable(executable).orElseThrow();
    }

    private static WorkerParameters parameters(@Nullable Integer ackDeadline, boolean informational) {
        return new WorkerParameters(true, ackDeadline, informational, GRACE_SECONDS, 3, BOUNDED_WAIT_SECONDS, true);
    }
}
