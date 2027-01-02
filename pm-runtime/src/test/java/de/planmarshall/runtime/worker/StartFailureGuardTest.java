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
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkerState.ContextTokens;
import de.planmarshall.runtime.launch.LaunchRequest;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The start-failure guard (PM-WORK-3, Start-Failure Guard): the count of consecutive start failures, the hold, the
 * reset on a first call, the two clears, the probe and its backoff including a declined probe, the rebuild from the
 * generation registry, and the bounded redacted report.
 * <p>
 * The project, the role, the two harness names, the failure text, the generation ids, the model name and the digest are
 * generated in the {@code @BeforeEach}; the threshold, the backoff and the redaction shapes ({@code pmj_...}, an e-mail
 * address and a URI with user information) are the contracts the test proves.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Start-failure guard")
class StartFailureGuardTest {

    private static final Instant NOW = Instant.parse("2026-10-25T10:00:00Z");

    private final List<AuditEvent> audits = new CopyOnWriteArrayList<>();

    private final List<String> closed = new CopyOnWriteArrayList<>();

    private final AtomicReference<Instant> now = new AtomicReference<>(NOW);

    private final WorkerProtocol protocol = protocol();

    private String project;

    private String role;

    private String harness;

    private String otherHarness;

    private String otherRole;

    private String failure;

    private String model;

    private String digest;

    @BeforeEach
    void draw() {
        project = RuntimeGenerators.words().next();
        role = RuntimeGenerators.words().next();
        harness = RuntimeGenerators.words().next();
        otherHarness = harness + "-other";
        otherRole = role + "-other";
        failure = Generators.letterStrings(3, 40).next();
        model = RuntimeGenerators.words().next();
        digest = RuntimeGenerators.sha256Digests().next();
    }

    @Test
    @DisplayName("three consecutive failures hold the guard and close the role's tasks")
    void threeFailuresHold() {
        var guard = guard();

        guard.startFailed(role, harness, failure);
        guard.startFailed(role, harness, failure);
        guard.closeHeld(role, harness);
        var heldBefore = guard.holds(role, harness);
        guard.startFailed(role, harness, failure);
        var closedByTheCount = List.copyOf(closed);
        guard.closeHeld(role, harness);
        guard.closeHeld(role, harness);

        assertAll(
                () -> assertFalse(heldBefore, "two failures do not hold yet"),
                () -> assertTrue(guard.holds(role, harness), "the third failure holds"),
                () -> assertEquals(List.of(), closedByTheCount, "counting a failure closes no task itself"),
                () -> assertEquals(List.of(role + "/" + harness), closed,
                        "the hold closes the role's tasks exactly once"),
                () -> assertEquals(List.of("worker_start_failed", "worker_start_failed", "worker_start_failed",
                        "worker_starts_stopped"), auditedEvents(), "one record per failure and one for the hold"),
                () -> assertEquals(new AuditEvent("worker_starts_stopped", "job", "warning", Map.of("role", role,
                                "harness", harness, "start_failures", 3, "harness_error", failure)), audits.getLast(),
                        "the record of the stop names its facts"),
                () -> assertEquals(AuditEvent.WORKER_START_FAILED, audits.getFirst().event(),
                        "the first audit record reports the start failure"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.WORKER_START_FAILED.resolveIdentifierString()),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        "(consecutive failure 3)"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.WORKER_START_GUARD_HELD.resolveIdentifierString()),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        "holds after 3 consecutive failures"));
    }

    @Test
    @DisplayName("a failing probe adds no second record of the stop, a hold after a clear adds its own")
    void aFailingProbeStopsNothingAnew() {
        var guard = guard();
        hold(guard);
        now.set(NOW.plus(StartFailureGuard.PROBE_BACKOFF));
        guard.holds(role, harness);
        guard.startFailed(role, harness, failure);
        var afterTheProbe = Collections.frequency(auditedEvents(), "worker_starts_stopped");
        guard.clear(role, harness);

        hold(guard);

        assertAll(
                () -> assertEquals(1, afterTheProbe, "the failing probe begins no hold"),
                () -> assertEquals(2, Collections.frequency(auditedEvents(), "worker_starts_stopped"),
                        "the next hold is recorded again"));
    }

    @Test
    @DisplayName("the stop is recorded although the record of the third failure was refused")
    void theStopIsRecordedWithoutTheFailure() {
        var guard = new StartFailureGuard(project, List::of, protocol, event -> {
            if ("worker_start_failed".equals(event.event())) {
                throw new UncheckedIOException(new IOException(failure));
            }
            audits.add(event);
        }, clock());

        for (var count = 0; count < StartFailureGuard.HOLD_THRESHOLD; count++) {
            assertThrows(UncheckedIOException.class, () -> guard.startFailed(role, harness, failure),
                    "the audit sink's failure passes on");
        }

        assertEquals(List.of("worker_starts_stopped"), auditedEvents(), "the hold leaves its one record");
    }

    private List<String> auditedEvents() {
        return audits.stream().map(AuditEvent::event).toList();
    }

    @Test
    @DisplayName("a second caller returns only once the close another caller began is done")
    void aSecondCallerWaitsForTheClose() throws Exception {
        var closing = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        WorkerProtocol slow = createNiceMock(WorkerProtocol.class);
        slow.closeUnavailable(eq(role), eq(harness), anyObject());
        expectLastCall().andAnswer(() -> {
            closing.countDown();
            assertTrue(release.await(10, TimeUnit.SECONDS), "the test releases the close");
            return null;
        }).once();
        replay(slow);
        var guard = new StartFailureGuard(project, List::of, slow, audits::add, clock());
        for (var count = 0; count < StartFailureGuard.HOLD_THRESHOLD; count++) {
            guard.startFailed(role, harness, failure);
        }

        var first = CompletableFuture.runAsync(() -> guard.closeHeld(role, harness), Thread::startVirtualThread);
        assertTrue(closing.await(10, TimeUnit.SECONDS), "the first caller is closing the tasks");
        var second = Thread.startVirtualThread(() -> guard.closeHeld(role, harness));
        var bound = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        // a caller that did not wait would end, and one in another state ends the loop at the bound
        while (second.getState() != Thread.State.BLOCKED && second.isAlive() && System.nanoTime() < bound) {
            Thread.onSpinWait();
        }
        var reached = second.getState();
        release.countDown();

        assertEquals(Thread.State.BLOCKED, reached, "the second caller waits for the close");
        first.get(10, TimeUnit.SECONDS);
        assertTrue(second.join(Duration.ofSeconds(10)), "the second caller ends after the close");
    }

    @Test
    @DisplayName("a failed probe is over although its audit record cannot be written")
    void aFailedProbeIsOverWithoutItsAuditRecord() {
        var refuses = new AtomicBoolean();
        var guard = new StartFailureGuard(project, List::of, protocol, event -> {
            if (refuses.get()) {
                throw new UncheckedIOException(new IOException(failure));
            }
        }, clock());
        reachTheHold(guard);
        now.set(now.get().plus(StartFailureGuard.PROBE_BACKOFF));
        var firstProbeHeld = guard.holds(role, harness);
        refuses.set(true);

        assertThrows(UncheckedIOException.class, () -> guard.startFailed(role, harness, failure),
                "the audit sink's failure passes on");
        now.set(now.get().plus(StartFailureGuard.PROBE_BACKOFF));

        assertAll(
                () -> assertFalse(firstProbeHeld, "the first probe is admitted"),
                () -> assertFalse(guard.holds(role, harness), "another probe follows after the backoff"));
    }

    @Test
    @DisplayName("a hold that is cleared before its tasks are closed closes none")
    void aClearedHoldClosesNothing() {
        var guard = guard();

        guard.startFailed(role, harness, failure);
        guard.startFailed(role, harness, failure);
        guard.startFailed(role, harness, failure);
        guard.clear(role, harness);
        guard.closeHeld(role, harness);

        assertEquals(List.of(), closed, "the role is open again and keeps its tasks");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("closeFailures")
    @DisplayName("a close that fails is logged and made good by the next caller")
    void aFailedCloseIsMadeGood(RuntimeException cause) {
        WorkerProtocol failing = createStrictMock(WorkerProtocol.class);
        failing.closeUnavailable(eq(role), eq(harness), anyObject());
        expectLastCall().andThrow(cause);
        failing.closeUnavailable(eq(role), eq(harness), anyObject());
        expectLastCall().once();
        replay(failing);
        var guard = new StartFailureGuard(project, List::of, failing, audits::add, clock());
        reachTheHold(guard);

        assertDoesNotThrow(() -> guard.closeHeld(role, harness), "a failed close replaces no result of a start");
        guard.closeHeld(role, harness);
        guard.closeHeld(role, harness);

        verify(failing);
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WARN.WORKER_TASKS_NOT_CLOSED.resolveIdentifierString());
    }

    static Stream<RuntimeException> closeFailures() {
        var message = Generators.letterStrings(3, 20).next();
        return Stream.of(new UncheckedIOException(new IOException(message)), new IllegalStateException(message),
                StoreRefusal.absent(Path.of(message), 1),
                new InternalFaultException(InternalFaultException.Reason.LOCK_ORDER_VIOLATION, message, Map.of()));
    }

    @Test
    @DisplayName("a close that fails with another fault passes it on and keeps the tasks to close")
    void anUnexpectedFaultKeepsTheMark() {
        WorkerProtocol failing = createStrictMock(WorkerProtocol.class);
        failing.closeUnavailable(eq(role), eq(harness), anyObject());
        expectLastCall().andThrow(new UnsupportedOperationException(failure));
        failing.closeUnavailable(eq(role), eq(harness), anyObject());
        expectLastCall().once();
        replay(failing);
        var guard = new StartFailureGuard(project, List::of, failing, audits::add, clock());
        reachTheHold(guard);

        assertThrows(UnsupportedOperationException.class, () -> guard.closeHeld(role, harness),
                "a fault outside the contract is passed on");
        guard.closeHeld(role, harness);

        verify(failing);
    }

    @ParameterizedTest(name = "cleared by a first call: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("a hold that is cleared while its close waits for the queue closes no task")
    void aHoldClearedDuringTheWaitClosesNothing(boolean firstCall) throws Exception {
        var waiting = new CountDownLatch(1);
        var cleared = new CountDownLatch(1);
        var answers = new CopyOnWriteArrayList<Boolean>();
        WorkerProtocol slow = createMock(WorkerProtocol.class);
        slow.closeUnavailable(eq(role), eq(harness), anyObject());
        expectLastCall().andAnswer(() -> {
            var stillHeld = (BooleanSupplier) getCurrentArguments()[2];
            answers.add(stillHeld.getAsBoolean());
            waiting.countDown();
            assertTrue(cleared.await(10, TimeUnit.SECONDS), "the clear does not wait for the close");
            answers.add(stillHeld.getAsBoolean());
            return null;
        }).once();
        replay(slow);
        var guard = new StartFailureGuard(project, List::of, slow, audits::add, clock());
        reachTheHold(guard);

        var close = CompletableFuture.runAsync(() -> guard.closeHeld(role, harness), Thread::startVirtualThread);
        assertTrue(waiting.await(10, TimeUnit.SECONDS), "the close waits in its transaction");
        if (firstCall) {
            guard.firstCall(role, harness);
        } else {
            guard.clear(role, harness);
        }
        cleared.countDown();
        close.get(10, TimeUnit.SECONDS);
        guard.closeHeld(role, harness);

        assertEquals(List.of(true, false), answers, "the close learns that the role is open again");
        verify(slow);
    }

    @ParameterizedTest(name = "the probe fails: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("a close that failed is not made good while a probe runs: a failing probe makes it good")
    void anOwedCloseWaitsForTheProbe(boolean probeFails) {
        var stillHeld = new AtomicReference<BooleanSupplier>();
        WorkerProtocol failing = createStrictMock(WorkerProtocol.class);
        failing.closeUnavailable(eq(role), eq(harness), anyObject());
        expectLastCall().andAnswer(() -> {
            stillHeld.set((BooleanSupplier) getCurrentArguments()[2]);
            throw new UncheckedIOException(new IOException(failure));
        });
        if (probeFails) {
            failing.closeUnavailable(eq(role), eq(harness), anyObject());
            expectLastCall().once();
        }
        replay(failing);
        var guard = new StartFailureGuard(project, List::of, failing, audits::add, clock());
        reachTheHold(guard);
        guard.closeHeld(role, harness);
        now.set(NOW.plus(StartFailureGuard.PROBE_BACKOFF));
        var held = guard.holds(role, harness);

        guard.closeHeld(role, harness);
        var askedDuringTheProbe = stillHeld.get().getAsBoolean();
        if (probeFails) {
            guard.startFailed(role, harness, failure);
        } else {
            guard.firstCall(role, harness);
        }
        guard.closeHeld(role, harness);

        assertAll(
                () -> assertFalse(held, "the start after the backoff is the probe"),
                () -> assertFalse(askedDuringTheProbe, "a close under way closes nothing during a probe"),
                () -> assertDoesNotThrow(() -> verify(failing), "only a failed probe has the tasks closed"));
    }

    @Test
    @DisplayName("a close put off by a probe admitted during its wait keeps its tasks to close")
    void aProbeAdmittedDuringTheCloseKeepsTheMark() {
        var self = new AtomicReference<StartFailureGuard>();
        var answers = new CopyOnWriteArrayList<Boolean>();
        WorkerProtocol waiting = createStrictMock(WorkerProtocol.class);
        waiting.closeUnavailable(eq(role), eq(harness), anyObject());
        expectLastCall().andAnswer(() -> {
            // the probe is admitted while the close waits for the queue lock
            now.set(NOW.plus(StartFailureGuard.PROBE_BACKOFF));
            self.get().holds(role, harness);
            answers.add(((BooleanSupplier) getCurrentArguments()[2]).getAsBoolean());
            return null;
        });
        waiting.closeUnavailable(eq(role), eq(harness), anyObject());
        expectLastCall().once();
        replay(waiting);
        var guard = new StartFailureGuard(project, List::of, waiting, audits::add, clock());
        self.set(guard);
        reachTheHold(guard);

        guard.closeHeld(role, harness);
        guard.probeDeclined(role, harness);
        guard.closeHeld(role, harness);

        assertAll(
                () -> assertEquals(List.of(false), answers, "the close is put off during the probe"),
                () -> assertDoesNotThrow(() -> verify(waiting), "the declined probe leaves the tasks to close"));
    }

    @Test
    @DisplayName("a declined probe leaves an owed close to the next caller")
    void aDeclinedProbeLeavesTheOwedClose() {
        WorkerProtocol failing = createStrictMock(WorkerProtocol.class);
        failing.closeUnavailable(eq(role), eq(harness), anyObject());
        expectLastCall().andThrow(new UncheckedIOException(new IOException(failure)));
        failing.closeUnavailable(eq(role), eq(harness), anyObject());
        expectLastCall().once();
        replay(failing);
        var guard = new StartFailureGuard(project, List::of, failing, audits::add, clock());
        reachTheHold(guard);
        guard.closeHeld(role, harness);
        now.set(NOW.plus(StartFailureGuard.PROBE_BACKOFF));
        guard.holds(role, harness);

        guard.closeHeld(role, harness);
        guard.probeDeclined(role, harness);
        guard.closeHeld(role, harness);

        assertDoesNotThrow(() -> verify(failing), "the close is made good after the declined probe");
    }

    @Test
    @DisplayName("the question whether the hold is in force waits for no monitor of the guard")
    void theQuestionTakesNoMonitor() throws Exception {
        var asked = new CompletableFuture<BooleanSupplier>();
        WorkerProtocol capturing = createMock(WorkerProtocol.class);
        capturing.closeUnavailable(eq(role), eq(harness), anyObject());
        expectLastCall().andAnswer(() -> {
            asked.complete((BooleanSupplier) getCurrentArguments()[2]);
            throw new UncheckedIOException(new IOException(failure));
        });
        replay(capturing);
        var guard = new StartFailureGuard(project, List::of, capturing, audits::add, clock());
        reachTheHold(guard);
        guard.closeHeld(role, harness);

        boolean held;
        synchronized (guard) {
            // an offer asks under the queue lock while a count holds the guard
            held = CompletableFuture.supplyAsync(() -> asked.join().getAsBoolean(), Thread::startVirtualThread)
                    .get(10, TimeUnit.SECONDS);
        }

        assertTrue(held, "a failed close leaves the hold's tasks to close");
    }

    @Test
    @DisplayName("a probe that fails while a close runs has its own tasks closed after it")
    void aFailureDuringTheCloseIsClosedToo() {
        var self = new AtomicReference<StartFailureGuard>();
        WorkerProtocol counting = createStrictMock(WorkerProtocol.class);
        counting.closeUnavailable(eq(role), eq(harness), anyObject());
        expectLastCall().andAnswer(() -> {
            self.get().startFailed(role, harness, failure);
            return null;
        });
        counting.closeUnavailable(eq(role), eq(harness), anyObject());
        expectLastCall().once();
        replay(counting);
        var guard = new StartFailureGuard(project, List::of, counting, audits::add, clock());
        self.set(guard);
        reachTheHold(guard);

        guard.closeHeld(role, harness);
        guard.closeHeld(role, harness);
        guard.closeHeld(role, harness);

        verify(counting);
    }

    @Test
    @DisplayName("a retirement that fails leaves the hold in force and the clear is repeated")
    void aFailedRetirementKeepsTheHold() {
        var fails = new AtomicReference<>(true);
        var guard = new StartFailureGuard(project, List::of, protocol, audits::add, clock(), (_, _) -> {
            if (fails.get()) {
                throw new IllegalStateException(failure);
            }
        });
        hold(guard);

        assertThrows(IllegalStateException.class, () -> guard.clear(role, harness), "the failure is passed on");
        var heldAfterTheFailure = guard.holds(role, harness);
        fails.set(false);
        guard.clear(role, harness);

        assertAll(
                () -> assertTrue(heldAfterTheFailure, "a half-done clear leaves the hold in force"),
                () -> assertFalse(guard.holds(role, harness), "the repeated clear opens the guard"));
    }

    @Test
    @DisplayName("a first call resets the count")
    void aFirstCallResetsTheCount() {
        var guard = guard();

        guard.startFailed(role, harness, failure);
        guard.startFailed(role, harness, failure);
        guard.firstCall(role, harness);
        guard.startFailed(role, harness, failure);

        assertAll(
                () -> assertFalse(guard.holds(role, harness), "the reset count starts over"),
                () -> assertEquals(3, audits.size(), "the reset does not drop the audit trail"));
    }

    @Test
    @DisplayName("a changed role configuration and a new enrolment each clear the hold")
    void aChangedConfigurationAndANewEnrolmentClear() {
        var changedConfiguration = guard();
        hold(changedConfiguration);
        changedConfiguration.clear(role, harness);

        var newEnrolment = guard();
        hold(newEnrolment);
        newEnrolment.clear(role, harness);

        assertAll(
                () -> assertFalse(changedConfiguration.holds(role, harness), "a changed configuration clears the hold"),
                () -> assertFalse(newEnrolment.holds(role, harness), "a new enrolment clears the hold"));
    }

    @Test
    @DisplayName("a declined probe restarts the backoff instead of holding forever")
    void aDeclinedProbeRestartsTheBackoff() {
        var guard = guard();
        hold(guard);
        now.set(NOW.plus(StartFailureGuard.PROBE_BACKOFF));
        var probeAdmitted = !guard.holds(role, harness);

        guard.probeDeclined(role, harness);
        var heldWhileTheBackoffRuns = guard.holds(role, harness);
        now.set(NOW.plus(StartFailureGuard.PROBE_BACKOFF.multipliedBy(2)).minusSeconds(1));
        var stillHeld = guard.holds(role, harness);
        now.set(NOW.plus(StartFailureGuard.PROBE_BACKOFF.multipliedBy(2)));
        var nextProbeAdmitted = !guard.holds(role, harness);

        assertAll(
                () -> assertTrue(probeAdmitted, "the backoff admits the probe"),
                () -> assertTrue(heldWhileTheBackoffRuns, "a declined probe holds again"),
                () -> assertTrue(stillHeld, "the restarted backoff is not due yet"),
                () -> assertTrue(nextProbeAdmitted, "the restarted backoff admits the next probe"),
                () -> assertEquals(1, closed.size(), "a decline is not a start failure and closes nothing"),
                () -> assertEquals(4, audits.size(), "a decline adds to the failures and the stop nothing"));
    }

    @Test
    @DisplayName("the probe backoff admits one start, and the probe's first call clears the guard")
    void theProbeClearsTheGuard() {
        var guard = guard();
        hold(guard);
        now.set(NOW.plus(StartFailureGuard.PROBE_BACKOFF));

        var probeAdmitted = !guard.holds(role, harness);
        var secondStartHeld = guard.holds(role, harness);
        guard.firstCall(role, harness);

        assertAll(
                () -> assertTrue(probeAdmitted, "the backoff admits the probe"),
                () -> assertTrue(secondStartHeld, "only one start is the probe"),
                () -> assertFalse(guard.holds(role, harness), "the probe's first call clears the guard"));
    }

    @Test
    @DisplayName("a failed probe restarts the backoff")
    void aFailedProbeRestartsTheBackoff() {
        var guard = guard();
        hold(guard);
        now.set(NOW.plus(StartFailureGuard.PROBE_BACKOFF));
        guard.holds(role, harness);

        guard.startFailed(role, harness, failure);
        guard.closeHeld(role, harness);
        var heldBeforeTheRestart = guard.holds(role, harness);
        now.set(NOW.plus(StartFailureGuard.PROBE_BACKOFF.multipliedBy(2)).minusSeconds(1));
        var stillHeld = guard.holds(role, harness);
        now.set(NOW.plus(StartFailureGuard.PROBE_BACKOFF.multipliedBy(2)));
        var nextProbeAdmitted = !guard.holds(role, harness);

        assertAll(
                () -> assertTrue(heldBeforeTheRestart, "the failed probe holds again"),
                () -> assertTrue(stillHeld, "the restarted backoff is not due yet"),
                () -> assertTrue(nextProbeAdmitted, "the restarted backoff admits the next probe"),
                () -> assertEquals(2, closed.size(), "the hold and the failed probe each close the tasks"),
                () -> assertEquals(5, audits.size(), "the failed probe adds its failure and no stop"));
    }

    @Test
    @DisplayName("a guard rebuilt from the registry resumes the count of failed start generations")
    void aRebuildResumesTheCount() {
        var twoFailures = List.of(generation(RuntimeGenerators.jobIds(JobId.Kind.LLM).next(),
                WorkerLifecycle.START_FAILED),
                generation(RuntimeGenerators.jobIds(JobId.Kind.LLM).next(), WorkerLifecycle.START_FAILED));
        var rebuilt = new StartFailureGuard(project, () -> twoFailures, protocol, audits::add, clock());
        var heldBeforeTheThird = rebuilt.holds(role, harness);
        rebuilt.startFailed(role, harness, failure);
        rebuilt.closeHeld(role, harness);
        var heldOnTheThird = rebuilt.holds(role, harness);

        var atThreshold = new StartFailureGuard(project,
                () -> List.of(generation(RuntimeGenerators.jobIds(JobId.Kind.LLM).next(), WorkerLifecycle.START_FAILED),
                        generation(RuntimeGenerators.jobIds(JobId.Kind.LLM).next(), WorkerLifecycle.START_FAILED),
                        generation(RuntimeGenerators.jobIds(JobId.Kind.LLM).next(), WorkerLifecycle.START_FAILED)),
                protocol, audits::add, clock());

        var closedBefore = closed.size();
        atThreshold.closeHeld(role, harness);

        assertAll(
                () -> assertFalse(heldBeforeTheThird, "two resumed failures do not hold yet"),
                () -> assertTrue(heldOnTheThird, "the third consecutive failure holds"),
                () -> assertTrue(atThreshold.holds(role, harness), "three recorded failures hold on the rebuild"),
                () -> assertEquals(1, closedBefore, "only the hold closes the role's tasks"),
                () -> assertEquals(2, closed.size(), "a rebuilt hold closes the role's tasks too"),
                () -> assertEquals(2, audits.size(), "only the third failure and the stop are reported"));
    }

    @Test
    @DisplayName("a clear retires the failed generations, so a rebuilt guard does not recreate the hold")
    void aClearSurvivesTheRebuild() {
        var failed = new ArrayList<>(List.of(
                generation(RuntimeGenerators.jobIds(JobId.Kind.LLM).next(), WorkerLifecycle.START_FAILED),
                generation(RuntimeGenerators.jobIds(JobId.Kind.LLM).next(), WorkerLifecycle.START_FAILED),
                generation(RuntimeGenerators.jobIds(JobId.Kind.LLM).next(), WorkerLifecycle.START_FAILED)));
        var built = new StartFailureGuard(project, () -> List.copyOf(failed), protocol, audits::add, clock(),
                (clearedRole, clearedHarness) -> failed.removeIf(
                        generation -> generation.lifecycle() == WorkerLifecycle.START_FAILED
                                && generation.role().equals(clearedRole)
                                && generation.harness().equals(clearedHarness)));
        var heldBefore = built.holds(role, harness);

        built.clear(role, harness);
        var rebuilt = new StartFailureGuard(project, () -> List.copyOf(failed), protocol, audits::add, clock());

        assertAll(
                () -> assertTrue(heldBefore, "three recorded failures hold"),
                () -> assertTrue(failed.isEmpty(), "the clear retires the failed generations"),
                () -> assertFalse(rebuilt.holds(role, harness), "the rebuilt guard does not recreate the hold"));
    }

    @Test
    @DisplayName("the report is the tail of the failed worker's output, bounded")
    void theReportIsBoundedToItsTail() {
        var guard = guard();
        var output = Generators.letterStrings(5_000, 5_000).next();

        guard.startFailed(role, harness, output);
        var detail = (String) audits.getFirst().details().get(AuditEvent.DETAIL_HARNESS_ERROR);

        assertAll(
                () -> assertEquals(StartFailureReport.MAX_DETAIL, detail.length(), "the report is bounded"),
                () -> assertTrue(output.endsWith(detail), "the report keeps the tail of the output"));
    }

    @Test
    @DisplayName("the report redacts a minted token, an e-mail address and the URI user information")
    void theReportIsRedacted() {
        var guard = guard();
        var token = "pmj_" + "b".repeat(43);
        var email = "operator@example.com";
        var uri = "https://alice:s3cr3t@harness.example/v1";

        guard.startFailed(role, harness, "login for " + email + " at " + uri + " with " + token);
        var detail = (String) audits.getFirst().details().get(AuditEvent.DETAIL_HARNESS_ERROR);

        assertAll(
                () -> assertFalse(detail.contains(token), "a minted job token is redacted"),
                () -> assertFalse(detail.contains(email), "an e-mail address is redacted"),
                () -> assertFalse(detail.contains("alice:s3cr3t"), "the URI user information is redacted"),
                () -> assertTrue(detail.contains("https://harness.example/v1"), "the URI itself stays readable"));
    }

    @Test
    @DisplayName("a start without output still reports")
    void aStartWithoutOutputStillReports() {
        var guard = guard();

        guard.startFailed(role, harness, " \n\t ");

        assertEquals(StartFailureReport.NO_OUTPUT,
                audits.getFirst().details().get(AuditEvent.DETAIL_HARNESS_ERROR),
                "a blank start still yields the no-output report");
    }

    @Test
    @DisplayName("a role on another harness counts on its own")
    void anotherHarnessCountsOnItsOwn() {
        var guard = guard();

        guard.startFailed(role, harness, failure);
        guard.startFailed(role, harness, failure);
        guard.startFailed(role, harness, failure);

        assertAll(
                () -> assertTrue(guard.holds(role, harness), "three consecutive failures hold the guard"),
                () -> assertFalse(guard.holds(role, otherHarness), "another harness is untouched"),
                () -> assertFalse(guard.holds(otherRole, harness), "another role is untouched"));
    }

    private StartFailureGuard guard() {
        return new StartFailureGuard(project, List::of, protocol, audits::add, clock());
    }

    private WorkerGeneration generation(String generationId, WorkerLifecycle lifecycle) {
        return new WorkerGeneration(generationId, role, harness, model, RoleForm.FRESH,
                LaunchRequest.WorkdirKind.JOB_PRIVATE, null, Path.of("work"), "sha256:" + digest, NOW,
                JobId.random(JobId.Kind.LLM), new ModelSlots.Lease(generationId, role), lifecycle, null,
                List.of(), 0L, ContextTokens.NOT_MEASURED, null, null);
    }

    private InstantSource clock() {
        return now::get;
    }

    private void hold(StartFailureGuard guard) {
        reachTheHold(guard);
        guard.closeHeld(role, harness);
    }

    /** Counts failures until the guard holds and leaves the tasks of the hold to be closed. */
    private void reachTheHold(StartFailureGuard guard) {
        for (var count = 0; count < StartFailureGuard.HOLD_THRESHOLD; count++) {
            guard.startFailed(role, harness, failure);
        }
    }

    /**
     * A nice stub: the guard's other protocol calls are no-ops, while every close is recorded for the assertions on
     * {@code closed}.
     *
     * @return the protocol of the tests
     */
    private WorkerProtocol protocol() {
        WorkerProtocol mock = createNiceMock(WorkerProtocol.class);
        mock.closeUnavailable(anyObject(String.class), anyObject(String.class), anyObject());
        expectLastCall().andAnswer(() -> {
            closed.add(getCurrentArguments()[0] + "/" + getCurrentArguments()[1]);
            return null;
        }).anyTimes();
        replay(mock);
        return mock;
    }
}
