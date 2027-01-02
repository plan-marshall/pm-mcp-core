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
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.Socket;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.runtime.log.RuntimeLogMessages.INFO;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;
import de.planmarshall.runtime.worker.WorkerSupervisor.StartOutcome;

/**
 * The supervisor's start decision (PM-WORK-3, PM-WF-14): the fresh and warm forms, the role's count, the three refusals
 * it decides itself, the probe a throwing start settles, and the one log line a successful start writes.
 * <p>
 * The other worktree's name and the failure detail are generated; the reason codes, the worker-block field name and the
 * harness id are the contracts the production code names.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Worker supervisor start decision")
class WorkerSupervisorStartTest {

    private static final SupervisorEnvironment.StartGuard OPEN_GUARD = SupervisorEnvironment.StartGuard.open();

    private static final SupervisorEnvironment.EligibilityGate OPEN_GATE =
            SupervisorEnvironment.EligibilityGate.open();

    @TempDir
    Path base;

    private SupervisorTestFixture fixture;

    private String otherWorktree;

    private String startFailure;

    @BeforeEach
    void setUp() throws IOException {
        fixture = new SupervisorTestFixture(base);
        otherWorktree = RuntimeGenerators.words().next();
        startFailure = Generators.letterStrings(3, 30).next();
    }

    @Test
    @DisplayName("a fresh role starts one worker per queued task, up to its count")
    void freshStartsOnePerTaskUpToTheCount() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        var supervisor = supervisor(OPEN_GUARD, OPEN_GATE);

        var outcomes = supervisor.start(List.of(fixture.freshRequest(role), fixture.freshRequest(role),
                fixture.freshRequest(role)));

        assertAll(
                () -> assertEquals(2, outcomes.size(), "the third task waits for the next free worker"),
                () -> assertEquals(2, started(outcomes), "two of the three tasks start a worker"),
                () -> assertEquals(2, fixture.starts.size(), "the third task waits for a free worker"),
                () -> assertTrue(fixture.refusals.isEmpty(), "no request is refused"));
    }

    @Test
    @DisplayName("a warm role starts one worker per working directory and none without queued work")
    void warmStartsOnePerDirectory() throws Exception {
        var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 3);
        var other = Files.createDirectories(base.resolve(otherWorktree));
        var supervisor = supervisor(OPEN_GUARD, OPEN_GATE);

        var outcomes = supervisor.start(List.of(fixture.warmRequest(role, fixture.workdir),
                fixture.warmRequest(role, fixture.workdir), fixture.warmRequest(role, other)));

        assertAll(
                () -> assertEquals(2, outcomes.size(), "one worker serves each directory"),
                () -> assertEquals(2, started(outcomes), "two directories each get one worker"),
                () -> assertEquals(List.of(), supervisor.start(List.of()), "no queued work starts nothing"));
    }

    @Test
    @DisplayName("the count comes from the role artifact")
    void countComesFromTheArtifact() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var supervisor = supervisor(OPEN_GUARD, OPEN_GATE);

        var outcomes = supervisor.start(List.of(fixture.freshRequest(role), fixture.freshRequest(role)));

        assertAll(
                () -> assertEquals(1, outcomes.size(), "the artifact's count admits one worker"),
                () -> assertEquals(1, started(outcomes), "one worker of the count starts"),
                () -> assertEquals(1, fixture.starts.size(), "exactly one start is issued"));
    }

    @Test
    @DisplayName("a held start-failure guard starts no worker")
    void guardHeldStartsNothing() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        var supervisor = supervisor((guardRole, harness) -> true, OPEN_GATE);

        var outcomes = supervisor.start(List.of(fixture.freshRequest(role)));

        assertAll(
                () -> assertEquals(WorkerStartRefusal.ROLE_GUARD_HELD, declined(outcomes),
                        "a held guard declines the start"),
                () -> assertTrue(fixture.starts.isEmpty(), "a held guard starts no worker"),
                () -> assertTrue(fixture.claimed.isEmpty(), "the guard is consulted before the slot"));
    }

    @Test
    @DisplayName("a start that throws after consuming the probe restarts the backoff instead of stranding the guard")
    void aThrowingStartRestartsTheProbeBackoff() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var guard = new StartFailureGuard(fixture.project, List::of, fixture.protocol,
                fixture.eventSink, fixture.clock);
        hold(guard, role);
        fixture.advance(StartFailureGuard.PROBE_BACKOFF);
        fixture.startFailure = new IllegalStateException(startFailure);
        var supervisor = supervisor(guard, OPEN_GATE);
        var requests = List.of(fixture.freshRequest(role));

        var thrown = assertThrows(IllegalStateException.class, () -> supervisor.start(requests),
                "a throwing start propagates its failure");
        var heldWhileTheRestartedBackoffRuns = guard.holds(role.artifact().name(), role.harness());
        fixture.advance(StartFailureGuard.PROBE_BACKOFF);
        var nextProbeAdmitted = !guard.holds(role.artifact().name(), role.harness());

        assertAll(
                () -> assertEquals(startFailure, thrown.getMessage(),
                        "the start's own failure propagates"),
                () -> assertTrue(heldWhileTheRestartedBackoffRuns,
                        "the throw restarts the probe backoff"),
                () -> assertTrue(nextProbeAdmitted, "the restarted backoff admits the next probe"),
                () -> assertTrue(supervisor.generations().isEmpty(), "the throwing start registers no generation"),
                () -> assertEquals(1, fixture.released.size(), "the throwing start returns its model slot"));
    }

    @Test
    @DisplayName("a gate decline settles the probe the guard admitted")
    void aGateDeclineSettlesTheProbe() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        var guard = guard();
        hold(guard, role);
        fixture.advance(StartFailureGuard.PROBE_BACKOFF);
        var admits = new AtomicBoolean(false);
        var supervisor = supervisor(guard, (gateRole, harness) -> admits.get());

        var outcomes = supervisor.start(List.of(fixture.freshRequest(role)));
        var heldWhileTheRestartedBackoffRuns = guard.holds(role.artifact().name(), role.harness());
        fixture.advance(StartFailureGuard.PROBE_BACKOFF);
        admits.set(true);
        var nextProbe = supervisor.start(List.of(fixture.freshRequest(role)));

        assertAll(
                () -> assertEquals(WorkerStartRefusal.HARNESS_INELIGIBLE, declined(outcomes),
                        "an ineligible harness declines the start"),
                () -> assertTrue(heldWhileTheRestartedBackoffRuns,
                        "the decline restarts the probe backoff"),
                () -> assertEquals(1, started(nextProbe), "the restarted backoff admits the next probe"),
                () -> assertEquals(1, fixture.claimed.size(), "the next probe claims a model slot"));
    }

    @Test
    @DisplayName("a second start while the guard's probe is in flight is held and leaves the probe in flight")
    void aSecondStartLeavesTheProbeInFlight() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        var guard = guard();
        hold(guard, role);
        fixture.advance(StartFailureGuard.PROBE_BACKOFF);
        var supervisor = supervisor(guard, OPEN_GATE);

        var first = supervisor.start(List.of(fixture.freshRequest(role)));
        var second = supervisor.start(List.of(fixture.freshRequest(role)));
        fixture.advance(StartFailureGuard.PROBE_BACKOFF);
        var stillHeld = guard.holds(role.artifact().name(), role.harness());

        assertAll(
                () -> assertEquals(1, started(first), "the probe start starts its worker"),
                () -> assertEquals(WorkerStartRefusal.ROLE_GUARD_HELD, declined(second),
                        "the second start is held by the probe in flight"),
                () -> assertTrue(stillHeld, "the probe stays in flight past the backoff"),
                () -> assertEquals(1, fixture.starts.size(), "only the probe start spawns a worker"));
    }

    @Test
    @DisplayName("a start after the drain leaves the in-flight probe in flight")
    void aDrainedStartLeavesTheProbeInFlight() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        var guard = guard();
        hold(guard, role);
        fixture.advance(StartFailureGuard.PROBE_BACKOFF);
        var supervisor = supervisor(guard, OPEN_GATE);

        var first = supervisor.start(List.of(fixture.freshRequest(role)));
        supervisor.stopAdmitting();
        var second = supervisor.start(List.of(fixture.freshRequest(role)));
        fixture.advance(StartFailureGuard.PROBE_BACKOFF);
        var stillHeld = guard.holds(role.artifact().name(), role.harness());

        assertAll(
                () -> assertEquals(1, started(first), "the probe start starts its worker"),
                () -> assertTrue(second.isEmpty(), "the drained call returns no outcome"),
                () -> assertTrue(stillHeld, "the drained start leaves the probe in flight"),
                () -> assertEquals(1, fixture.starts.size(), "the drained start spawns no worker"));
    }

    @Test
    @DisplayName("a throwing later request keeps the probe an earlier request of the call started")
    void aThrowingLaterRequestKeepsTheProbeOfTheStartedWorker() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 3);
        SupervisorEnvironment.StartGuard guard = createMock(SupervisorEnvironment.StartGuard.class);
        expect(guard.holds(anyString(), anyString())).andReturn(false).anyTimes();
        expect(guard.heldMeanwhile(anyString(), anyString())).andReturn(false).anyTimes();
        guard.closeHeld(anyString(), anyString());
        expectLastCall().once();
        replay(guard);
        var startedRequests = new AtomicInteger();
        fixture.startHook = start -> {
            if (startedRequests.incrementAndGet() == 1) {
                fixture.startFailure = new IllegalStateException(startFailure);
            }
        };
        var supervisor = supervisor(guard, OPEN_GATE);
        var requests = List.of(fixture.freshRequest(role), fixture.freshRequest(role));

        var thrown = assertThrows(IllegalStateException.class, () -> supervisor.start(requests),
                "the later request's failure propagates");

        assertAll(
                () -> assertEquals(startFailure, thrown.getMessage(), "the start's own failure propagates"),
                () -> assertEquals(2, fixture.starts.size(), "the later request was attempted before it threw"),
                () -> assertEquals(1, supervisor.generations().size(), "the started worker is registered"));
        verify(guard);
    }

    @Test
    @DisplayName("a throwing registration leaves the worker unregistered with its slot and declines the probe")
    void aThrowingRegistrationLeavesTheDocumentedState() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var guard = guard();
        hold(guard, role);
        fixture.advance(StartFailureGuard.PROBE_BACKOFF);
        fixture.startHook = start -> fixture.clockFailure = new IllegalStateException(startFailure);
        var supervisor = supervisor(guard, OPEN_GATE);
        var requests = List.of(fixture.freshRequest(role));

        var thrown = assertThrows(IllegalStateException.class,
                () -> supervisor.start(requests),
                "the registration's failure propagates");
        fixture.clockFailure = null;
        var heldAfterTheDeclinedProbe = guard.holds(role.artifact().name(), role.harness());
        fixture.advance(StartFailureGuard.PROBE_BACKOFF);
        var probeAdmittedAgain = !guard.holds(role.artifact().name(), role.harness());

        assertAll(
                () -> assertEquals(startFailure, thrown.getMessage(),
                        "the registration's own failure propagates"),
                () -> assertEquals(1, fixture.starts.size(), "the worker was spawned before the registration"),
                () -> assertTrue(supervisor.generations().isEmpty(), "the worker is left unregistered"),
                () -> assertTrue(fixture.released.isEmpty(), "the unregistered worker keeps its model slot"),
                () -> assertTrue(heldAfterTheDeclinedProbe, "the guard holds after the settling decline"),
                () -> assertTrue(probeAdmittedAgain,
                        "the settling finally declines the probe the worker owns"));
    }

    @Test
    @DisplayName("a throwing gate settles the probe and propagates its failure")
    void aThrowingGateSettlesTheProbe() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        var guard = guard();
        hold(guard, role);
        fixture.advance(StartFailureGuard.PROBE_BACKOFF);
        var supervisor = supervisor(guard, (gateRole, harness) -> {
            throw new IllegalStateException(startFailure);
        });
        var requests = List.of(fixture.freshRequest(role));

        var thrown = assertThrows(IllegalStateException.class, () -> supervisor.start(requests),
                "a throwing gate propagates its failure");
        var heldWhileTheRestartedBackoffRuns = guard.holds(role.artifact().name(), role.harness());
        fixture.advance(StartFailureGuard.PROBE_BACKOFF);
        var nextProbeAdmitted = !guard.holds(role.artifact().name(), role.harness());

        assertAll(
                () -> assertEquals(startFailure, thrown.getMessage(), "the gate's own failure propagates"),
                () -> assertTrue(heldWhileTheRestartedBackoffRuns, "the throw restarts the probe backoff"),
                () -> assertTrue(nextProbeAdmitted, "the restarted backoff admits the next probe"),
                () -> assertTrue(fixture.claimed.isEmpty(), "the throwing gate claims no model slot"));
    }

    @Test
    @DisplayName("a throwing verification releases the model slot it claimed")
    void aThrowingVerificationReleasesTheSlot() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        fixture.verifyFailure = new IllegalStateException(startFailure);
        var supervisor = supervisor(OPEN_GUARD, OPEN_GATE);
        var requests = List.of(fixture.freshRequest(role));

        assertThrows(IllegalStateException.class, () -> supervisor.start(requests),
                "a throwing verification propagates its failure");

        assertAll(
                () -> assertEquals(1, fixture.claimed.size(), "the start claimed one model slot"),
                () -> assertEquals(1, fixture.released.size(), "the throwing verification releases the slot"),
                () -> assertTrue(fixture.starts.isEmpty(), "the throwing verification starts no worker"));
    }

    @Test
    @DisplayName("a throwing composition releases the model slot it claimed")
    void aThrowingCompositionReleasesTheSlot() throws Exception {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        Files.writeString(base.resolve("run").resolve("jobs"), otherWorktree);
        var supervisor = supervisor(OPEN_GUARD, OPEN_GATE);
        var requests = List.of(fixture.freshRequest(role));

        assertThrows(UncheckedIOException.class, () -> supervisor.start(requests),
                "a throwing composition propagates its failure");

        assertAll(
                () -> assertEquals(1, fixture.claimed.size(), "the start claimed one model slot"),
                () -> assertEquals(1, fixture.released.size(), "the throwing composition releases the slot"),
                () -> assertTrue(fixture.starts.isEmpty(), "the throwing composition starts no worker"));
    }

    @Test
    @DisplayName("a throwing refusal write releases the model slot it claimed")
    void aThrowingRefusalWriteReleasesTheSlot() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        fixture.enrol = false;
        fixture.refusalFailure = new IllegalStateException(startFailure);
        var supervisor = supervisor(OPEN_GUARD, OPEN_GATE);
        var requests = List.of(fixture.freshRequest(role));

        assertThrows(IllegalStateException.class, () -> supervisor.start(requests),
                "a throwing refusal write propagates its failure");

        assertAll(
                () -> assertEquals(1, fixture.claimed.size(), "the start claimed one model slot"),
                () -> assertEquals(1, fixture.released.size(), "the throwing refusal write releases the slot"),
                () -> assertTrue(fixture.starts.isEmpty(), "the throwing refusal write starts no worker"),
                () -> assertEquals(0, countedFailures(),
                        "the refusal's count is lost with the write that failed"));
    }

    @Test
    @DisplayName("a drain that begins mid-batch declines the rest before a claim")
    void aDrainMidBatchDeclinesTheRemainingRequests() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 3);
        var supervisor = supervisor(OPEN_GUARD, OPEN_GATE);
        fixture.startHook = started -> supervisor.stopAdmitting();
        var requests = List.of(fixture.freshRequest(role), fixture.freshRequest(role),
                fixture.freshRequest(role));

        var outcomes = supervisor.start(requests);

        assertAll(
                () -> assertEquals(3, outcomes.size(), "every request of the batch has an outcome"),
                () -> assertEquals(1, started(outcomes), "the request in flight starts its worker"),
                () -> assertEquals(2, stopped(outcomes), "the remaining requests are declined"),
                () -> assertEquals(1, fixture.claimed.size(), "no later request claims a model slot"),
                () -> assertEquals(1, fixture.starts.size(), "no later request starts a worker"),
                () -> assertTrue(fixture.refusals.isEmpty(), "the declined requests record no refusal"),
                () -> assertEquals(0, countedFailures(), "the declined requests count nothing"));
    }

    @Test
    @DisplayName("a gate that stops admitting mid-batch declines the requests after the start in flight")
    void aGateClosedMidBatchDeclinesTheRemainingRequests() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 3);
        var admitted = new AtomicBoolean(true);
        var supervisor = supervisor(OPEN_GUARD, (gateRole, harness) -> admitted.get());
        fixture.startHook = started -> admitted.set(false);
        var requests = List.of(fixture.freshRequest(role), fixture.freshRequest(role),
                fixture.freshRequest(role));

        var outcomes = supervisor.start(requests);

        assertAll(
                () -> assertEquals(3, outcomes.size(), "every request of the batch has an outcome"),
                () -> assertEquals(1, started(outcomes), "the request in flight starts its worker"),
                () -> assertEquals(2, outcomes.stream()
                                .filter(outcome -> outcome instanceof StartOutcome.Declined declined
                                        && declined.reason() == WorkerStartRefusal.HARNESS_INELIGIBLE).count(),
                        "the later requests are declined as ineligible"),
                () -> assertEquals(1, fixture.claimed.size(), "no later request claims a model slot"),
                () -> assertEquals(1, fixture.starts.size(), "no later request starts a worker"));
    }

    @Test
    @DisplayName("a drain that begins mid-batch keeps its refusal when the gate closes with it")
    void aDrainMidBatchWinsOverAClosedGate() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 3);
        var admitted = new AtomicBoolean(true);
        var supervisor = supervisor(OPEN_GUARD, (gateRole, harness) -> admitted.get());
        fixture.startHook = started -> {
            admitted.set(false);
            supervisor.stopAdmitting();
        };
        var requests = List.of(fixture.freshRequest(role), fixture.freshRequest(role),
                fixture.freshRequest(role));

        var outcomes = supervisor.start(requests);

        assertAll(
                () -> assertEquals(1, started(outcomes), "the request in flight starts its worker"),
                () -> assertEquals(2, stopped(outcomes), "the later requests are declined for the drain"),
                () -> assertEquals(1, fixture.claimed.size(), "no later request claims a model slot"));
    }

    @Test
    @DisplayName("a refusing verification-record gate starts no worker")
    void gateRefusedStartsNothing() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        var supervisor = supervisor(OPEN_GUARD, (gateRole, harness) -> false);

        var outcomes = supervisor.start(List.of(fixture.freshRequest(role)));

        assertAll(
                () -> assertEquals(WorkerStartRefusal.HARNESS_INELIGIBLE, declined(outcomes),
                        "an ineligible harness declines the start"),
                () -> assertTrue(fixture.starts.isEmpty(), "an ineligible harness starts no worker"),
                () -> assertTrue(fixture.claimed.isEmpty(), "no model slot is claimed"));
    }

    @Test
    @DisplayName("no claimable model slot starts no worker")
    void noModelSlotStartsNothing() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        fixture.grant = false;
        var supervisor = supervisor(OPEN_GUARD, OPEN_GATE);

        var outcomes = supervisor.start(List.of(fixture.freshRequest(role)));

        assertAll(
                () -> assertEquals(WorkerStartRefusal.NO_MODEL_SLOT, declined(outcomes),
                        "a refused slot declines the start"),
                () -> assertTrue(fixture.starts.isEmpty(), "a refused slot starts no worker"),
                () -> assertTrue(fixture.refusals.isEmpty(), "nothing is refused to the job runner"),
                () -> assertEquals(1, fixture.withdrawn.size(),
                        "the queued entry of the declined start leaves the FIFO"));
    }

    @Test
    @DisplayName("a launch the runtime refuses is recorded as the refused job and declines the start")
    void refusedLaunchIsRecorded() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        fixture.enrol = false;
        var supervisor = supervisor(OPEN_GUARD, OPEN_GATE);

        var outcomes = supervisor.start(List.of(fixture.freshRequest(role)));

        assertAll(
                () -> assertEquals(WorkerStartRefusal.LAUNCH_REFUSED, declined(outcomes),
                        "a refused launch declines the start"),
                () -> assertEquals(1, fixture.refusals.size(), "the refused job is recorded once"),
                () -> assertEquals("harness_not_enrolled", fixture.refusals.getFirst().reason().code(),
                        "the refusal names the unenrolled harness"),
                () -> assertTrue(fixture.refusals.getFirst().workerBlock().contains("generation_id"),
                        "the refused record carries the worker block"),
                () -> assertEquals(1, fixture.released.size(), "the refused start returns its slot"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = WorkerStartRefusal.class, names = {"TREE_OCCUPIED", "TREE_PREPARING", "DISK_SHORT"})
    @DisplayName("an occupied tree, one that is prepared or a short disk puts a start off each time, and the guard counts none of them")
    void startIsPutOff(WorkerStartRefusal refusal) throws Exception {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var supervisor = supervisor(guard(), OPEN_GATE);
        fixture.refuseStart = true;
        fixture.refusalReason = refusal.code();

        var reasons = Stream.generate(() -> supervisor.start(List.of(fixture.freshRequest(role)))).limit(5)
                .map(outcomes -> (StartOutcome.Declined) outcomes.getFirst()).toList();
        var left = launchFiles();
        fixture.refuseStart = false;
        var afterwards = supervisor.start(List.of(fixture.freshRequest(role)));

        assertAll(
                () -> assertTrue(reasons.stream().allMatch(declined ->
                                declined.reason() == refusal && declined.report() == null),
                        "every start is put off without a report"),
                () -> assertEquals(5, fixture.released.size(), "every start that is put off returns its slot"),
                () -> assertEquals(0, countedFailures(), "no start that is put off counts as a failure"),
                () -> assertEquals(List.of(), left, "no launch that was put off leaves its files"),
                () -> assertInstanceOf(StartOutcome.Started.class, afterwards.getFirst(),
                        "the role still starts once nothing holds it"));
    }

    @Test
    @DisplayName("a successful start writes exactly one generation-started record")
    void successfulStartLogsOnce() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var supervisor = supervisor(OPEN_GUARD, OPEN_GATE);

        var outcome = supervisor.start(List.of(fixture.freshRequest(role))).getFirst();

        assertAll(
                () -> assertInstanceOf(StartOutcome.Started.class, outcome,
                        "a successful start obtains a started outcome"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                        INFO.WORKER_GENERATION_STARTED.resolveIdentifierString()),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                        "started on harness '" + SupervisorTestFixture.CLIENT + "'"));
    }

    @Test
    @DisplayName("a generation with endpoints starts an egress proxy and stops it with the terminal generation")
    void generationWithEndpointsStartsAndStopsProxy() throws Exception {
        fixture = new SupervisorTestFixture(base, true);
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var supervisor = supervisor(OPEN_GUARD, OPEN_GATE);

        var outcomes = supervisor.start(List.of(fixture.freshRequest(role)));
        var generation = ((StartOutcome.Started) outcomes.getFirst()).generation();
        var proxyUrl = fixture.starts.getFirst().egressProxy();
        assertNotNull(proxyUrl, "the start carries the proxy's loopback URL");
        var port = URI.create(proxyUrl).getPort();
        try (var connected = new Socket("127.0.0.1", port)) {
            assertTrue(connected.isConnected(), "the generation has a listening proxy");
        }

        supervisor.replaced(generation.withLifecycle(WorkerLifecycle.LOST));

        assertThrows(IOException.class, () -> connect(port), "the terminal generation stops its proxy");
    }

    @Test
    @DisplayName("a refused start closes the egress proxy it had started and releases its slot")
    void refusedStartClosesProxyAndReleasesSlot() throws Exception {
        fixture = new SupervisorTestFixture(base, true);
        fixture.refuseStart = true;
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var supervisor = supervisor(OPEN_GUARD, OPEN_GATE);

        var outcome = supervisor.start(List.of(fixture.freshRequest(role))).getFirst();
        var proxyUrl = fixture.starts.getFirst().egressProxy();
        var port = URI.create(proxyUrl).getPort();

        assertAll("a refused start closes its proxy and releases the slot",
                () -> assertInstanceOf(StartOutcome.Declined.class, outcome, "the start is declined"),
                () -> assertEquals(WorkerStartRefusal.LAUNCH_REFUSED,
                        ((StartOutcome.Declined) outcome).reason(), "the refusal is launch_refused"),
                () -> assertThrows(IOException.class, () -> connect(port), "the proxy is closed on refusal"),
                () -> assertEquals(1, fixture.released.size(), "the model slot is released"));
    }

    private List<String> launchFiles() throws IOException {
        try (var directories = Files.list(base.resolve("run/jobs"))) {
            return directories.map(directory -> directory.getFileName().toString()).toList();
        }
    }

    private static void connect(int port) throws IOException {
        try (var socket = new Socket("127.0.0.1", port)) {
            assertTrue(socket.isConnected(), "the closed proxy refuses the connection");
        }
    }

    private WorkerSupervisor supervisor(SupervisorEnvironment.StartGuard guard,
            SupervisorEnvironment.EligibilityGate gate) {
        return new WorkerSupervisor(fixture.environment(guard, gate));
    }

    private static long started(List<StartOutcome> outcomes) {
        return outcomes.stream().filter(StartOutcome.Started.class::isInstance).count();
    }

    private static long stopped(List<StartOutcome> outcomes) {
        return outcomes.stream()
                .filter(outcome -> outcome instanceof StartOutcome.Declined declined
                        && declined.reason() == WorkerStartRefusal.STOPPED_ADMITTING)
                .count();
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

    private static void hold(StartFailureGuard guard, EffectiveRole role) {
        for (var failure = 1; failure <= StartFailureGuard.HOLD_THRESHOLD; failure++) {
            guard.startFailed(role.artifact().name(), role.harness(), "the start failed");
        }
    }

    private static WorkerStartRefusal declined(List<StartOutcome> outcomes) {
        var outcome = assertInstanceOf(StartOutcome.Declined.class, outcomes.getFirst(),
                "the start is declined by the supervisor");
        return outcome.reason();
    }
}
