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
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.runtime.job.TreeNotSetUpException;
import de.planmarshall.runtime.job.WithheldFilesUnlistedException;
import de.planmarshall.runtime.launch.LaunchRefusal;
import de.planmarshall.runtime.launch.LaunchRequest;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The start-failure wiring of a refused launch (PM-WORK-3, Start-Failure Guard): a launch the runtime refuses before its
 * spawn counts one failure of the role on the harness, and the two paths that refuse without a verifier — a launch the
 * composer cannot compose and a start the runner refuses — count the same way. A refusal of the update evidence and the
 * supervisor's own declines count nothing (Store Schemas § Harness Enrolment Store; Model Work § Start-Failure Guard).
 * <p>
 * The store document name {@code harnesses.json}, the refusal codes and the version range are the specification's
 * contracts; the digests are generated.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Worker supervisor start failure")
class WorkerSupervisorStartFailureTest {

    private static final SupervisorEnvironment.StartGuard OPEN_GUARD = SupervisorEnvironment.StartGuard.open();

    private static final SupervisorEnvironment.EligibilityGate OPEN_GATE =
            SupervisorEnvironment.EligibilityGate.open();

    private static final String STORE_FILE = "harnesses.json";

    /** The version outside the fixture profile's range {@code >=1.0.0 <2.0.0}. */
    private static final String UNSUPPORTED_VERSION = "2.0.0";

    @TempDir
    Path base;

    private SupervisorTestFixture fixture;

    private String failure;

    @BeforeEach
    void setUp() throws IOException {
        fixture = new SupervisorTestFixture(base);
        failure = RuntimeGenerators.words().next();
    }

    @ParameterizedTest
    @EnumSource(value = LaunchRefusal.class,
            names = {"HARNESS_NOT_ENROLLED", "HARNESS_VERSION_UNSUPPORTED", "HARNESS_TAMPERED",
                    "HARNESS_STORE_UNREADABLE"})
    @DisplayName("a launch refused on the enrolment store counts one start failure")
    void anEnrolmentStoreRefusalCountsOneStartFailure(LaunchRefusal reason) throws Exception {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var guard = guard();
        var supervisor = supervisorRefusing(reason, guard);

        supervisor.start(List.of(fixture.freshRequest(role)));

        assertAll(
                () -> assertEquals(1, fixture.refusals.size(), "the refused launch is recorded once"),
                () -> assertEquals(reason.code(), fixture.refusals.getFirst().reason().code(),
                        "the refusal names the refused reason"),
                () -> assertEquals(1, countedFailures(), "the refusal counts one start failure"),
                () -> assertFalse(guard.holds(role.artifact().name(), role.harness()),
                        "one refused launch does not hold the guard"));
    }

    @Test
    @DisplayName("a listing of secret files that always fails holds the role, closes its tasks and names the cause")
    void aFailedListingIsCounted() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var guard = guard();
        var cause = RuntimeGenerators.words().next();
        fixture.startFailure = new WithheldFilesUnlistedException(JobId.random(JobId.Kind.LLM), new IOException(cause));
        var supervisor = new WorkerSupervisor(fixture.environment(guard, OPEN_GATE));

        var outcomes = new ArrayList<WorkerSupervisor.StartOutcome>();
        for (var start = 0; start < StartFailureGuard.HOLD_THRESHOLD; start++) {
            outcomes.addAll(supervisor.start(List.of(fixture.freshRequest(role))));
        }
        var refused = supervisor.start(List.of(fixture.freshRequest(role)));

        assertAll(
                () -> assertEquals(StartFailureGuard.HOLD_THRESHOLD, outcomes.size(), "every start is answered"),
                () -> assertTrue(outcomes.stream().map(WorkerSupervisor.StartOutcome.Declined.class::cast)
                                .allMatch(declined -> declined.reason() == WorkerStartRefusal.LAUNCH_REFUSED
                                        && declined.report() != null && declined.report().detail().contains(cause)),
                        "every failure is reported with its cause"),
                () -> assertEquals(List.of(new WorkerSupervisor.StartOutcome.Declined(
                        WorkerStartRefusal.ROLE_GUARD_HELD, null)), refused, "the third failure holds the role"),
                () -> assertEquals(List.of(role.artifact().name() + "/" + role.harness()), fixture.closedUnavailable,
                        "the role's tasks are closed once"),
                () -> assertEquals(fixture.claimed, fixture.released, "no failed start keeps its model slot"));
    }

    @Test
    @DisplayName("a tree that cannot be set up counts one start failure and names what the script said")
    void failedTreeSetupIsCounted() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var cause = RuntimeGenerators.words().next();
        fixture.startFailure = new TreeNotSetUpException(base, JobId.random(JobId.Kind.PROJECT_SCRIPT), Fate.FAILED,
                cause);
        var supervisor = new WorkerSupervisor(fixture.environment(guard(), OPEN_GATE));

        var declined = (WorkerSupervisor.StartOutcome.Declined) supervisor.start(List.of(fixture.freshRequest(role)))
                .getFirst();

        assertAll(
                () -> assertEquals(WorkerStartRefusal.LAUNCH_REFUSED, declined.reason(), "the start is refused"),
                () -> assertTrue(declined.report() != null && declined.report().detail().contains(cause),
                        "the report has the output of the script"),
                () -> assertEquals(1, countedFailures(), "the refusal counts one start failure"),
                () -> assertEquals(0, launchFiles(), "the refused launch leaves no files"),
                () -> assertEquals(fixture.claimed, fixture.released, "the failed start keeps no model slot"));
    }

    @Test
    @DisplayName("a worker the runner refuses without a record of it leaves no launch files")
    void refusedLaunchLeavesNoFiles() throws Exception {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        fixture.refuseStart = true;
        fixture.refusalReason = RuntimeGenerators.words().next();
        var supervisor = new WorkerSupervisor(fixture.environment(guard(), OPEN_GATE));

        supervisor.start(List.of(fixture.freshRequest(role)));

        assertEquals(0, launchFiles(), "the refused launch leaves no files");
    }

    @ParameterizedTest(name = "the listing fails: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("a refused start of a zero_tool role is reported with its cause and never counted")
    void aZeroToolRefusalIsNeverCounted(boolean listing) {
        var role = fixture.role(RoleClass.ZERO_TOOL, RoleForm.FRESH, 1);
        var guard = guard();
        var cause = RuntimeGenerators.words().next();
        if (listing) {
            fixture.startFailure = new WithheldFilesUnlistedException(JobId.random(JobId.Kind.LLM),
                    new IOException(cause));
        } else {
            fixture.refuseStart = true;
            fixture.refusalReason = cause;
        }
        var supervisor = new WorkerSupervisor(fixture.environment(guard, OPEN_GATE));
        var request = new WorkerStartRequest(role, LaunchRequest.WorkdirKind.JOB_PRIVATE, null, null, null, false,
                List.of(), List.of(), cause, null, null, null);

        var outcomes = new ArrayList<WorkerSupervisor.StartOutcome>();
        for (var start = 0; start <= StartFailureGuard.HOLD_THRESHOLD; start++) {
            outcomes.addAll(supervisor.start(List.of(request)));
        }

        assertAll(
                () -> assertEquals(StartFailureGuard.HOLD_THRESHOLD + 1, outcomes.size(), "every start has an outcome"),
                () -> assertTrue(outcomes.stream().map(WorkerSupervisor.StartOutcome.Declined.class::cast)
                                .allMatch(declined -> declined.reason() == WorkerStartRefusal.LAUNCH_REFUSED
                                        && declined.report() != null && declined.report().detail().contains(cause)),
                        "every start is tried and names its cause"),
                () -> assertEquals(0, countedFailures(), "a zero_tool refusal counts nothing"),
                () -> assertFalse(guard.holds(role.artifact().name(), role.harness()), "the role is never held"),
                () -> assertTrue(fixture.closedUnavailable.isEmpty(), "no task of the role is closed"),
                () -> assertEquals(fixture.claimed, fixture.released, "no refused start keeps its model slot"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"harness_not_enrolled", "harness_tampered", "prompt_composition_failed"})
    @DisplayName("a zero_tool start refused with a report closes its one task and counts nothing (refusal codes)")
    void aRefusedZeroToolStartClosesItsTask(String code) throws Exception {
        var role = fixture.role(RoleClass.ZERO_TOOL, RoleForm.FRESH, 1);
        var guard = guard();
        var task = RuntimeGenerators.queueTaskIds().next();
        var reason = LaunchRefusal.valueOf(code.toUpperCase(Locale.ROOT));
        var supervisor = supervisorRefusing(reason, guard);
        // an empty server-fixed prompt is what the composer refuses for a zero_tool role
        var prompt = reason == LaunchRefusal.PROMPT_COMPOSITION_FAILED ? "" : RuntimeGenerators.words().next();

        var outcome = supervisor.start(List.of(zeroToolRequest(role, task, prompt))).getFirst();

        assertAll(
                () -> assertEquals(code, fixture.refusals.getFirst().reason().code(), "the start is refused as named"),
                () -> assertNotNull(((WorkerSupervisor.StartOutcome.Declined) outcome).report(),
                        "the refusal is reported with its cause"),
                () -> assertEquals(List.of(task + "/" + role.artifact().name() + "/" + role.harness()),
                        fixture.closedRefused, "the one task of the start is closed"),
                () -> assertEquals(0, countedFailures(), "a zero_tool refusal counts nothing"),
                () -> assertTrue(fixture.closedUnavailable.isEmpty(), "no other task of the role is closed"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = WorkerStartRefusal.class, names = {"NO_MODEL_SLOT", "HARNESS_INELIGIBLE", "LAUNCH_REFUSED"})
    @DisplayName("a zero_tool start that is only put off closes no task (LAUNCH_REFUSED: the update evidence)")
    void aZeroToolStartPutOffClosesNothing(WorkerStartRefusal cause) {
        var role = fixture.role(RoleClass.ZERO_TOOL, RoleForm.FRESH, 1);
        var gate = cause == WorkerStartRefusal.HARNESS_INELIGIBLE ? closedGate() : OPEN_GATE;
        fixture.grant = cause != WorkerStartRefusal.NO_MODEL_SLOT;
        if (cause == WorkerStartRefusal.LAUNCH_REFUSED) {
            fixture.executableDigest = Optional.of(otherDigest());
            fixture.evidencePasses = false;
        }
        var supervisor = new WorkerSupervisor(fixture.environment(guard(), gate));
        var request = zeroToolRequest(role, RuntimeGenerators.queueTaskIds().next(), failure);

        var outcomes = supervisor.start(List.of(request));

        assertAll(
                () -> assertEquals(List.of(cause), outcomes.stream()
                        .map(WorkerSupervisor.StartOutcome.Declined.class::cast)
                        .map(WorkerSupervisor.StartOutcome.Declined::reason).toList(), "the start is put off as named"),
                () -> assertEquals(cause == WorkerStartRefusal.LAUNCH_REFUSED
                                ? List.of(LaunchRefusal.HARNESS_UPDATE_UNVERIFIED.code()) : List.of(),
                        fixture.refusals.stream().map(refusal -> refusal.reason().code()).toList(),
                        "only the update evidence refuses a launch"),
                () -> assertTrue(fixture.starts.isEmpty(), "no worker is started"),
                () -> assertTrue(fixture.closedRefused.isEmpty(), "a start put off closes no task"),
                () -> assertEquals(0, countedFailures(), "a start put off counts nothing"));
    }

    @Test
    @DisplayName("a refused zero_tool start that names no task closes none")
    void aRefusedZeroToolStartWithoutATaskClosesNothing() throws Exception {
        var role = fixture.role(RoleClass.ZERO_TOOL, RoleForm.FRESH, 1);
        var supervisor = supervisorRefusing(LaunchRefusal.HARNESS_TAMPERED, guard());

        supervisor.start(List.of(zeroToolRequest(role, null, failure)));

        assertAll(
                () -> assertEquals(1, fixture.refusals.size(), "the refused launch is recorded once"),
                () -> assertTrue(fixture.closedRefused.isEmpty(), "no task is named, so none is closed"));
    }

    @Test
    @DisplayName("a refused start of a role with a connection is counted and closes no single task")
    void aRefusedStartOfAConnectedRoleIsCountedAsBefore() throws Exception {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var supervisor = supervisorRefusing(LaunchRefusal.HARNESS_TAMPERED, guard());
        var request = new WorkerStartRequest(role, LaunchRequest.WorkdirKind.PLAN_WORKTREE, fixture.plan,
                fixture.workdir, fixture.envelope(), false, List.of(), List.of(), "", null, null,
                RuntimeGenerators.queueTaskIds().next());

        supervisor.start(List.of(request));

        assertAll(
                () -> assertEquals(1, countedFailures(), "the refusal counts one start failure"),
                () -> assertTrue(fixture.closedRefused.isEmpty(), "the guard, not the start, closes its tasks"));
    }

    @Test
    @DisplayName("a close of a refused start's task that fails is logged and made good by the next start")
    void aFailedCloseOfARefusedStartIsMadeGood() throws Exception {
        var role = fixture.role(RoleClass.ZERO_TOOL, RoleForm.FRESH, 1);
        var task = RuntimeGenerators.queueTaskIds().next();
        var supervisor = supervisorRefusing(LaunchRefusal.HARNESS_TAMPERED, guard());
        fixture.closeRefusedFailure.set(new UncheckedIOException(new IOException(failure)));

        var first = supervisor.start(List.of(zeroToolRequest(role, task, failure)));
        var owed = List.copyOf(fixture.closedRefused);
        supervisor.start(List.of(zeroToolRequest(role, null, failure)));

        assertAll(
                () -> assertEquals(WorkerStartRefusal.LAUNCH_REFUSED,
                        ((WorkerSupervisor.StartOutcome.Declined) first.getFirst()).reason(),
                        "the start keeps its result"),
                () -> assertNotNull(((WorkerSupervisor.StartOutcome.Declined) first.getFirst()).report(),
                        "the start keeps its report"),
                () -> assertTrue(owed.isEmpty(), "the failed close closed nothing"),
                () -> assertEquals(List.of(task + "/" + role.artifact().name() + "/" + role.harness()),
                        fixture.closedRefused, "the next start closes the owed task once"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WARN.WORKER_REFUSED_TASK_NOT_CLOSED.resolveIdentifierString());
    }

    @Test
    @DisplayName("a close that ends with a fault outside its contract passes it on and keeps the task owed")
    void anUnexpectedFaultOfTheCloseKeepsTheTaskOwed() throws Exception {
        var role = fixture.role(RoleClass.ZERO_TOOL, RoleForm.FRESH, 1);
        var task = RuntimeGenerators.queueTaskIds().next();
        var supervisor = supervisorRefusing(LaunchRefusal.HARNESS_TAMPERED, guard());
        fixture.closeRefusedFailure.set(new IllegalArgumentException(failure));
        var requests = List.of(zeroToolRequest(role, task, failure));

        var thrown = assertThrows(IllegalArgumentException.class, () -> supervisor.start(requests),
                "a fault outside the contract is passed on");
        supervisor.start(List.of(zeroToolRequest(role, null, failure)));

        assertAll(
                () -> assertEquals(failure, thrown.getMessage(), "the fault is the close's own"),
                () -> assertEquals(List.of(task + "/" + role.artifact().name() + "/" + role.harness()),
                        fixture.closedRefused, "the next start closes the owed task"));
    }

    @Test
    @DisplayName("a start the runner refuses closes the zero_tool task with no monitor of the supervisor held")
    void aRunnerRefusalClosesTheTaskOutsideTheMonitor() {
        var role = fixture.role(RoleClass.ZERO_TOOL, RoleForm.FRESH, 1);
        var task = RuntimeGenerators.queueTaskIds().next();
        fixture.refuseStart = true;
        var supervisor = new WorkerSupervisor(fixture.environment(guard(), OPEN_GATE));
        fixture.watchedMonitor.set(supervisor);

        supervisor.start(List.of(zeroToolRequest(role, task, failure)));

        assertAll(
                () -> assertEquals(List.of(task + "/" + role.artifact().name() + "/" + role.harness()),
                        fixture.closedRefused, "the runner's refusal closes the task"),
                () -> assertEquals(List.of(false), fixture.closedUnderMonitor,
                        "the close holds no monitor of the supervisor"),
                () -> assertEquals(0, countedFailures(), "a zero_tool refusal counts nothing"));
    }

    @Test
    @DisplayName("an owed close is forgotten when a later start for the same task succeeds")
    void aLaterStartOfTheTaskForgetsTheOwedClose() {
        var role = fixture.role(RoleClass.ZERO_TOOL, RoleForm.FRESH, 1);
        var task = RuntimeGenerators.queueTaskIds().next();
        fixture.refuseStart = true;
        var supervisor = new WorkerSupervisor(fixture.environment(guard(), OPEN_GATE));
        fixture.closeRefusedFailure.set(new UncheckedIOException(new IOException(failure)));
        supervisor.start(List.of(zeroToolRequest(role, task, failure)));
        fixture.refuseStart = false;

        var outcome = supervisor.start(List.of(zeroToolRequest(role, task, failure))).getFirst();

        assertAll(
                () -> assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class, outcome,
                        "the second start of the task succeeds"),
                () -> assertTrue(fixture.closedRefused.isEmpty(), "the task of a running worker stays open"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WARN.WORKER_REFUSED_TASK_NOT_CLOSED.resolveIdentifierString());
    }

    @Test
    @DisplayName("a close that fails after a start for its task succeeded is not owed again")
    void aCloseOvertakenByASuccessfulStartIsNotRestored() throws Exception {
        var role = fixture.role(RoleClass.ZERO_TOOL, RoleForm.FRESH, 2);
        var task = RuntimeGenerators.queueTaskIds().next();
        fixture.refuseStart = true;
        var supervisor = new WorkerSupervisor(fixture.environment(guard(), OPEN_GATE));
        var entered = new CountDownLatch(1);
        var proceeds = new CountDownLatch(1);
        fixture.closeRefusedEntered.set(entered);
        fixture.closeRefusedProceeds.set(proceeds);
        fixture.closeRefusedFailure.set(new UncheckedIOException(new IOException(failure)));
        var refused = CompletableFuture.supplyAsync(
                () -> supervisor.start(List.of(zeroToolRequest(role, task, failure))), Thread::startVirtualThread);
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the close of the refused start is under way");
        fixture.refuseStart = false;

        var outcome = supervisor.start(List.of(zeroToolRequest(role, task, failure))).getFirst();
        proceeds.countDown();
        refused.get(10, TimeUnit.SECONDS);
        supervisor.start(List.of(zeroToolRequest(role, null, failure)));

        assertAll(
                () -> assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class, outcome,
                        "the start during the close succeeds"),
                () -> assertTrue(fixture.closedRefused.isEmpty(), "the overtaken close is not tried again"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WARN.WORKER_REFUSED_TASK_NOT_CLOSED.resolveIdentifierString());
    }

    @Test
    @DisplayName("a close that waits for the queue closes no task a worker was started for meanwhile")
    void aCloseOvertakenByASuccessfulStartClosesNothing() throws Exception {
        var role = fixture.role(RoleClass.ZERO_TOOL, RoleForm.FRESH, 2);
        var task = RuntimeGenerators.queueTaskIds().next();
        fixture.refuseStart = true;
        var supervisor = new WorkerSupervisor(fixture.environment(guard(), OPEN_GATE));
        var proceeds = new CountDownLatch(1);
        var refused = refusedWhileItsCloseWaits(supervisor, zeroToolRequest(role, task, failure), proceeds);
        fixture.refuseStart = false;
        var owedAtTheSpawn = new AtomicReference<Boolean>();
        fixture.startHook = _ -> owedAtTheSpawn.set(fixture.closeRefusedStillOwed.get().getAsBoolean());

        var outcome = supervisor.start(List.of(zeroToolRequest(role, task, failure))).getFirst();
        proceeds.countDown();
        refused.get(10, TimeUnit.SECONDS);

        assertAll(
                () -> assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class, outcome,
                        "the start during the close succeeds"),
                () -> assertEquals(Boolean.FALSE, owedAtTheSpawn.get(), "the close is off before the worker spawns"),
                () -> assertTrue(fixture.closedRefused.isEmpty(), "the task of the running worker stays open"));
    }

    @Test
    @DisplayName("a start for a task that is being closed at that moment is declined task_closing")
    void aStartForATaskBeingClosedIsDeclined() {
        var role = fixture.role(RoleClass.ZERO_TOOL, RoleForm.FRESH, 2);
        var task = RuntimeGenerators.queueTaskIds().next();
        fixture.refuseStart = true;
        var supervisor = new WorkerSupervisor(fixture.environment(guard(), OPEN_GATE));
        var meanwhile = new AtomicReference<WorkerSupervisor.StartOutcome>();
        var launches = new ArrayList<Integer>();
        fixture.closeRefusedAnswered.set(() -> {
            fixture.refuseStart = false;
            launches.add(launchFiles());
            meanwhile.set(supervisor.start(List.of(zeroToolRequest(role, task, failure))).getFirst());
            launches.add(launchFiles());
        });

        supervisor.start(List.of(zeroToolRequest(role, task, failure)));

        var declined = assertInstanceOf(WorkerSupervisor.StartOutcome.Declined.class, meanwhile.get(),
                "no worker starts for a task that ends");
        assertAll(
                () -> assertEquals(WorkerStartRefusal.TASK_CLOSING, declined.reason(), "the reason is task_closing"),
                () -> assertEquals(launches.getFirst(), launches.getLast(), "the declined launch leaves no files"),
                () -> assertTrue(supervisor.generations().isEmpty(), "no generation is registered"),
                () -> assertEquals(List.of(task + "/" + role.artifact().name() + "/" + role.harness()),
                        fixture.closedRefused, "the task is closed once in the end"));
    }

    private int launchFiles() {
        try (var directories = Files.list(base.resolve("run/jobs"))) {
            return directories.toList().size();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    @DisplayName("a close that fails behind its question stays owed for the next start")
    void aCloseThatFailsBehindItsQuestionStaysOwed() {
        var role = fixture.role(RoleClass.ZERO_TOOL, RoleForm.FRESH, 2);
        var task = RuntimeGenerators.queueTaskIds().next();
        fixture.refuseStart = true;
        var supervisor = new WorkerSupervisor(fixture.environment(guard(), OPEN_GATE));
        fixture.closeRefusedAnswered.set(() -> {
            throw new UncheckedIOException(new IOException(failure));
        });
        supervisor.start(List.of(zeroToolRequest(role, task, failure)));
        var closedAtFirst = List.copyOf(fixture.closedRefused);

        supervisor.start(List.of(zeroToolRequest(role, null, failure)));

        assertAll(
                () -> assertTrue(closedAtFirst.isEmpty(), "the failed close ends no task"),
                () -> assertEquals(List.of(task + "/" + role.artifact().name() + "/" + role.harness()),
                        fixture.closedRefused, "the owed close is made good later"));
    }

    @Test
    @DisplayName("a start that throws leaves the owed close of its task to the next start")
    void aThrowingStartKeepsTheOwedClose() {
        var role = fixture.role(RoleClass.ZERO_TOOL, RoleForm.FRESH, 1);
        var task = RuntimeGenerators.queueTaskIds().next();
        fixture.refuseStart = true;
        var supervisor = new WorkerSupervisor(fixture.environment(guard(), OPEN_GATE));
        fixture.closeRefusedFailure.set(new UncheckedIOException(new IOException(failure)));
        var requests = List.of(zeroToolRequest(role, task, failure));
        supervisor.start(requests);
        fixture.startFailure = new IllegalStateException(failure);

        assertThrows(IllegalStateException.class, () -> supervisor.start(requests), "the runner's failure passes on");

        assertEquals(List.of(task + "/" + role.artifact().name() + "/" + role.harness()), fixture.closedRefused,
                "no worker runs, so the owed close is made good");
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WARN.WORKER_REFUSED_TASK_NOT_CLOSED.resolveIdentifierString());
    }

    @Test
    @DisplayName("a close put off by a start that is then refused stays owed for the next start")
    void aCloseThatWasPutOffStaysOwed() throws Exception {
        var role = fixture.role(RoleClass.ZERO_TOOL, RoleForm.FRESH, 1);
        var task = RuntimeGenerators.queueTaskIds().next();
        fixture.refuseStart = true;
        var supervisor = new WorkerSupervisor(fixture.environment(guard(), OPEN_GATE));
        var proceeds = new CountDownLatch(1);
        var asked = new CountDownLatch(1);
        fixture.closeRefusedAsked.set(asked);
        var refused = refusedWhileItsCloseWaits(supervisor, zeroToolRequest(role, task, failure), proceeds);
        fixture.refuseHook = _ -> {
            proceeds.countDown();
            awaitUninterrupted(asked);
        };

        supervisor.start(List.of(zeroToolRequest(role, task, failure)));
        refused.get(10, TimeUnit.SECONDS);
        fixture.refuseHook = null;
        supervisor.start(List.of(zeroToolRequest(role, null, failure)));

        assertEquals(List.of(task + "/" + role.artifact().name() + "/" + role.harness()), fixture.closedRefused,
                "the refused task is closed once in the end");
    }

    /** Refuses a start on a thread of its own and returns while the close of its task waits for the latch. */
    private CompletableFuture<List<WorkerSupervisor.StartOutcome>> refusedWhileItsCloseWaits(
            WorkerSupervisor supervisor, WorkerStartRequest request, CountDownLatch proceeds)
            throws InterruptedException {
        var entered = new CountDownLatch(1);
        fixture.closeRefusedEntered.set(entered);
        fixture.closeRefusedProceeds.set(proceeds);
        var refused = CompletableFuture.supplyAsync(() -> supervisor.start(List.of(request)),
                Thread::startVirtualThread);
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the close of the refused start is under way");
        return refused;
    }

    private static void awaitUninterrupted(CountDownLatch latch) {
        try {
            assertTrue(latch.await(10, TimeUnit.SECONDS), "the waiting close asks its question");
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {" ", "", "task", "qt-0123", "qt-0123456789ABCDEF", "../qt-0123456789abcdef"})
    @DisplayName("a start request refuses a queue task id outside the id's form (^qt-[0-9a-f]{16}$)")
    void aMalformedQueueTaskIdIsRefused(String queueTaskId) {
        var role = fixture.role(RoleClass.ZERO_TOOL, RoleForm.FRESH, 1);

        var thrown = assertThrows(IllegalArgumentException.class, () -> zeroToolRequest(role, queueTaskId, failure),
                "what is no task id names no task");

        assertTrue(thrown.getMessage().contains("queueTaskId"), "the refusal names the component");
    }

    @Test
    @DisplayName("a launch refused on its update evidence counts no start failure")
    void anUpdateEvidenceRefusalCountsNothing() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var guard = guard();
        fixture.executableDigest = Optional.of(otherDigest());
        fixture.evidencePasses = false;
        var supervisor = new WorkerSupervisor(fixture.environment(guard, OPEN_GATE));

        supervisor.start(List.of(fixture.freshRequest(role)));

        assertAll(
                () -> assertEquals(LaunchRefusal.HARNESS_UPDATE_UNVERIFIED.code(),
                        fixture.refusals.getFirst().reason().code(), "the refusal names the unverified update"),
                () -> assertEquals(0, countedFailures(), "an unverified update counts no start failure"));
    }

    @Test
    @DisplayName("a launch the composer cannot compose counts one start failure")
    void aCompositionRefusalCountsOneStartFailure() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var guard = guard();
        var supervisor = new WorkerSupervisor(fixture.environment(guard, OPEN_GATE));
        var request = new WorkerStartRequest(role, LaunchRequest.WorkdirKind.PLAN_WORKTREE, fixture.plan,
                fixture.workdir, fixture.envelope(), false, List.of("skill://pm/state/unknown/SKILL.md"), List.of(),
                "", null, null, null);

        supervisor.start(List.of(request));

        assertAll(
                () -> assertEquals(1, fixture.refusals.size(), "the refused composition is recorded once"),
                () -> assertEquals(LaunchRefusal.PROMPT_COMPOSITION_FAILED.code(),
                        fixture.refusals.getFirst().reason().code(), "the refusal names the composition"),
                () -> assertEquals(1, countedFailures(), "the composition refusal counts one failure"));
    }

    @Test
    @DisplayName("a start the runner refuses counts one start failure")
    void aRunnerRefusalCountsOneStartFailure() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var guard = guard();
        fixture.refuseStart = true;
        var supervisor = new WorkerSupervisor(fixture.environment(guard, OPEN_GATE));

        var outcome = supervisor.start(List.of(fixture.freshRequest(role))).getFirst();

        assertAll(
                () -> assertEquals(WorkerStartRefusal.LAUNCH_REFUSED,
                        ((WorkerSupervisor.StartOutcome.Declined) outcome).reason(),
                        "the runner's refusal declines the start"),
                () -> assertEquals(1, countedFailures(), "the runner's refusal counts one failure"),
                () -> assertTrue(fixture.refusals.isEmpty(), "the runner records its own refusal"));
    }

    @Test
    @DisplayName("a start failure the guard throws on still records the refusal and releases the slot")
    void aThrowingCountStillRecordsTheRefusal() throws Exception {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var supervisor = new WorkerSupervisor(fixture.environment(throwingGuard(failure), OPEN_GATE));
        tamperStore();
        var requests = List.of(fixture.freshRequest(role));

        var thrown = assertThrows(IllegalStateException.class, () -> supervisor.start(requests),
                "the guard's own failure propagates");

        assertAll(
                () -> assertEquals(failure, thrown.getMessage(), "the guard's own failure propagates"),
                () -> assertEquals(1, fixture.refusals.size(), "the refusal is recorded before the count"),
                () -> assertEquals(1, fixture.released.size(), "the model slot is released before the count"));
    }

    @Test
    @DisplayName("a batch stops at the request after which the guard holds")
    void aBatchStopsWhenTheGuardHolds() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 3);
        var guard = guard();
        for (var attempt = 1; attempt <= StartFailureGuard.HOLD_THRESHOLD; attempt++) {
            guard.startFailed(role.artifact().name(), role.harness(), RuntimeGenerators.words().next());
        }
        fixture.advance(StartFailureGuard.PROBE_BACKOFF);
        fixture.spacing = new HarnessStartSpacing(Duration.ofMillis(200));
        var supervisor = new WorkerSupervisor(fixture.environment(guard, OPEN_GATE));

        var outcomes = supervisor.start(List.of(fixture.freshRequest(role), fixture.freshRequest(role),
                fixture.freshRequest(role)));

        assertAll(
                () -> assertEquals(1, outcomes.size(), "the hold stops the batch after one start"),
                () -> assertEquals(1, fixture.starts.size(), "only the probe of the batch starts"),
                () -> assertEquals(WorkerLifecycle.STARTING,
                        ((WorkerSupervisor.StartOutcome.Started) outcomes.getFirst()).generation().lifecycle(),
                        "the probe that started is the batch's only worker"));
    }

    @Test
    @DisplayName("counted refusals reaching the hold threshold stop the batch")
    void countedRefusalsStopTheBatchAtTheHold() throws Exception {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 4);
        var guard = guard();
        var supervisor = new WorkerSupervisor(fixture.environment(guard, OPEN_GATE));
        tamperStore();
        var requests = List.of(fixture.freshRequest(role), fixture.freshRequest(role),
                fixture.freshRequest(role), fixture.freshRequest(role));

        var outcomes = supervisor.start(requests);

        assertAll(
                () -> assertEquals(StartFailureGuard.HOLD_THRESHOLD, outcomes.size(),
                        "the batch stops at the hold threshold"),
                () -> assertEquals(StartFailureGuard.HOLD_THRESHOLD, fixture.refusals.size(),
                        "only the attempted launches are recorded"),
                () -> assertEquals(StartFailureGuard.HOLD_THRESHOLD, countedFailures(),
                        "one failure is counted per attempted launch"),
                () -> assertTrue(guard.holds(role.artifact().name(), role.harness()),
                        "the counted refusals hold the guard"));
    }

    @Test
    @DisplayName("three launches refused on the harness store hold the role's starts")
    void threeStoreRefusalsHoldTheRole() throws Exception {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var guard = guard();
        var supervisor = new WorkerSupervisor(fixture.environment(guard, OPEN_GATE));
        tamperStore();

        supervisor.start(List.of(fixture.freshRequest(role)));
        supervisor.start(List.of(fixture.freshRequest(role)));
        supervisor.start(List.of(fixture.freshRequest(role)));
        var held = guard.holds(role.artifact().name(), role.harness());

        assertAll(
                () -> assertEquals(3, fixture.refusals.size(), "every refused launch is recorded"),
                () -> assertTrue(held, "the third refused launch holds the guard"));
    }

    @Test
    @DisplayName("a start waits for the harness's pending start, at most the spacing bound")
    void aStartWaitsForThePendingStartOfItsHarness() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        fixture.spacing = new HarnessStartSpacing(Duration.ofMillis(200));
        var supervisor = new WorkerSupervisor(fixture.environment(OPEN_GUARD, OPEN_GATE));
        supervisor.start(List.of(fixture.freshRequest(role)));

        var started = System.nanoTime();
        supervisor.start(List.of(fixture.freshRequest(role)));
        var waited = Duration.ofNanos(System.nanoTime() - started);

        assertAll(
                () -> assertEquals(2, fixture.starts.size(), "both starts spawn a worker"),
                () -> assertTrue(waited.compareTo(Duration.ofMillis(150)) >= 0,
                        "the second start waits the spacing bound"),
                () -> assertTrue(waited.compareTo(Duration.ofSeconds(5)) < 0,
                        "the wait is the fixture's bound, not the compiled one"));
    }

    @Test
    @DisplayName("the open guard reports a refusal but never holds")
    void openGuardCountsNothing() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var guard = SupervisorEnvironment.StartGuard.open();

        guard.startFailed(role.artifact().name(), role.harness(), "the harness store is unreadable");
        var held = guard.holds(role.artifact().name(), role.harness());

        assertFalse(held, "the open guard never holds the role");
    }

    private static WorkerStartRequest zeroToolRequest(EffectiveRole role, @Nullable String queueTaskId,
            String prompt) {
        return WorkerStartRequest.builder()
                .role(role)
                .workdirKind(LaunchRequest.WorkdirKind.JOB_PRIVATE)
                .stateSkills(List.of())
                .domainSkills(List.of())
                .zeroToolPrompt(prompt)
                .queueTaskId(queueTaskId)
                .build();
    }

    private WorkerSupervisor supervisorRefusing(LaunchRefusal reason, StartFailureGuard guard) throws IOException {
        prepareBeforeTheEnrolment(reason);
        var supervisor = new WorkerSupervisor(fixture.environment(guard, OPEN_GATE));
        breakTheStore(reason);
        return supervisor;
    }

    private void prepareBeforeTheEnrolment(LaunchRefusal reason) {
        switch (reason) {
            case HARNESS_NOT_ENROLLED -> fixture.enrol = false;
            case HARNESS_VERSION_UNSUPPORTED -> {
                fixture.executableDigest = Optional.of(otherDigest());
                fixture.probedVersion = UNSUPPORTED_VERSION;
            }
            default -> {
                // the store refusals need the store the enrolment writes first
            }
        }
    }

    private void breakTheStore(LaunchRefusal reason) throws IOException {
        switch (reason) {
            case HARNESS_TAMPERED -> tamperStore();
            case HARNESS_STORE_UNREADABLE -> fixture.writeUnreadableStore();
            default -> {
                // a verifier refusal of another reason needs the store as it is
            }
        }
    }

    /** @return the start failures the guard counted, read from its audit records */
    private long countedFailures() {
        return fixture.events.getValues().stream()
                .filter(event -> event.event() == AuditEvent.WORKER_START_FAILED)
                .count();
    }

    private StartFailureGuard guard() {
        return new StartFailureGuard(fixture.project, List::of, fixture.protocol, fixture.eventSink, fixture.clock);
    }

    private static SupervisorEnvironment.EligibilityGate closedGate() {
        SupervisorEnvironment.EligibilityGate mock = createMock(SupervisorEnvironment.EligibilityGate.class);
        expect(mock.admits(anyString(), anyString())).andReturn(false).anyTimes();
        replay(mock);
        return mock;
    }

    private static SupervisorEnvironment.StartGuard throwingGuard(String message) {
        SupervisorEnvironment.StartGuard mock = createMock(SupervisorEnvironment.StartGuard.class);
        expect(mock.holds(anyString(), anyString())).andReturn(false).anyTimes();
        expect(mock.startFailed(anyString(), anyString(), anyString())).andThrow(new IllegalStateException(message))
                .anyTimes();
        mock.probeDeclined(anyString(), anyString());
        expectLastCall().anyTimes();
        mock.closeHeld(anyString(), anyString());
        expectLastCall().anyTimes();
        replay(mock);
        return mock;
    }

    private String otherDigest() {
        var digest = RuntimeGenerators.sha256Digests().next();
        return digest.equals(fixture.sha) ? RuntimeGenerators.sha256Digests().next() : digest;
    }

    /** Makes the enrolment store fail its sidecar check, which the verifier refuses as {@code harness_tampered}. */
    private void tamperStore() throws IOException {
        Files.writeString(base.resolve("harness").resolve(STORE_FILE), "{}", StandardCharsets.UTF_8);
    }
}
