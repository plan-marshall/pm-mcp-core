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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.profile.WorkerParameters;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The interleavings of the start spacing (PM-WORK-3, Starts of One Harness, Start-Failure Guard): a start must not wait
 * on the spacing while it holds the supervisor's monitor, a release must belong to the start that owns the turn, and
 * each of the three release sites must release the turn it owns.
 * <p>
 * No test sleeps and no test compares an elapsed time with the bound. The spacing reads an injected nanosecond clock,
 * which a scenario advances to hand the turn over, and latches order the two threads of a scenario; a start that must
 * proceed after a release is run in a thread and awaited by a latch, so a missing release shows up as the await that
 * does not return.
 * <p>
 * The failure detail is generated; the harness id, the role and the profile are the fixture's contracts.
 */
@EnableGeneratorController
@DisplayName("Start spacing interleavings")
class StartSpacingInterleavingTest {

    private static final SupervisorEnvironment.StartGuard OPEN_GUARD = SupervisorEnvironment.StartGuard.open();

    private static final SupervisorEnvironment.EligibilityGate OPEN_GATE =
            SupervisorEnvironment.EligibilityGate.open();

    /** The bound of every scenario; a scenario advances the injected clock past it instead of waiting for it. */
    private static final Duration LONG_BOUND = Duration.ofSeconds(5);

    /** How long a latch waits for a start that a release must have let through. */
    private static final long RELEASE_WAIT_MILLIS = 500;

    /** How long a latch waits to show that a start is still held. */
    private static final long HELD_WAIT_MILLIS = 200;

    @TempDir
    Path base;

    /** The nanoseconds the spacing reads; a scenario advances this clock instead of waiting a real bound. */
    private final AtomicLong nanos = new AtomicLong();

    /** Signals that a start reached the spacing and captured its deadline, before a scenario advances the clock. */
    private volatile CountDownLatch awaitingEntry = new CountDownLatch(0);

    /** The starts this scenario still has in flight, stopped after the test. */
    private final List<Thread> startedThreads = new CopyOnWriteArrayList<>();

    private SupervisorTestFixture fixture;

    private String failure;

    @BeforeEach
    void setUp() throws IOException {
        fixture = new SupervisorTestFixture(base);
        failure = Generators.letterStrings(3, 40).next();
    }

    @AfterEach
    void stopStartedThreads() throws InterruptedException {
        for (var thread : startedThreads) {
            thread.interrupt();
            thread.join(RELEASE_WAIT_MILLIS);
        }
    }

    @Test
    @DisplayName("a start waits outside the supervisor monitor, so the pending worker's first call releases it")
    void aStartWaitsOutsideTheSupervisorMonitor() throws Exception {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        var supervisor = supervisor();
        var calls = calls(supervisor);
        var first = started(supervisor.start(List.of(fixture.freshRequest(role))).getFirst());

        fixture.claims = new CountDownLatch(1);
        var secondStarted = new CountDownLatch(1);
        var waitingStart = new Thread(() -> {
            supervisor.start(List.of(fixture.freshRequest(role)));
            secondStarted.countDown();
        }, "second-start");
        waitingStart.start();
        var reachedTheClaim = fixture.claims.await(RELEASE_WAIT_MILLIS, TimeUnit.MILLISECONDS);
        var finishedBeforeTheCall = secondStarted.await(HELD_WAIT_MILLIS, TimeUnit.MILLISECONDS);
        var firstCallReturned = new CountDownLatch(1);
        var firstCall = new Thread(() -> {
            calls.callHeartbeat(first.generationId(), fixture.clock.instant());
            firstCallReturned.countDown();
        }, "first-call");
        firstCall.start();

        try {
            assertAll(
                    () -> assertTrue(reachedTheClaim, "the waiting start claims its slot first"),
                    () -> assertFalse(finishedBeforeTheCall, "the turn still holds the waiting start"),
                    () -> assertTrue(firstCallReturned.await(RELEASE_WAIT_MILLIS, TimeUnit.MILLISECONDS),
                            "the first call completes while a start waits"),
                    () -> assertTrue(secondStarted.await(RELEASE_WAIT_MILLIS, TimeUnit.MILLISECONDS),
                            "the first call releases the waiting start"),
                    () -> assertEquals(2, fixture.starts.size(), "both starts spawn a worker"));
        } finally {
            waitingStart.join(RELEASE_WAIT_MILLIS);
            firstCall.join(RELEASE_WAIT_MILLIS);
        }
    }

    @Test
    @DisplayName("the end of a generation that is not the pending owner releases nothing")
    void anEndOfANonOwnerReleasesNothing() throws Exception {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 4);
        var supervisor = supervisor();
        var calls = calls(supervisor);
        var ending = ending(supervisor.environment());
        var first = started(supervisor.start(List.of(fixture.freshRequest(role))).getFirst());
        calls.callHeartbeat(first.generationId(), fixture.clock.instant());
        started(supervisor.start(List.of(fixture.freshRequest(role))).getFirst());
        ending.end(first, EndCause.RECYCLE);

        awaitingEntry = new CountDownLatch(1);
        var third = startInThread(supervisor, role);
        assertTrue(awaitingEntry.await(RELEASE_WAIT_MILLIS, TimeUnit.MILLISECONDS),
                "the third start reached the spacing");
        var held = !third.finishedWithin(HELD_WAIT_MILLIS);
        advance(LONG_BOUND.plusSeconds(1));
        var finishedAfterTheBound = third.finishedWithin(RELEASE_WAIT_MILLIS);
        ending.end(third.generation(), EndCause.RECYCLE);
        awaitingEntry = new CountDownLatch(1);
        var fourth = startInThread(supervisor, role);
        assertTrue(awaitingEntry.await(RELEASE_WAIT_MILLIS, TimeUnit.MILLISECONDS),
                "the fourth start reached the spacing");
        var ownerEndReleased = fourth.finishedWithin(RELEASE_WAIT_MILLIS);

        assertAll(
                () -> assertTrue(held, "a non-owner's end releases nothing"),
                () -> assertTrue(finishedAfterTheBound, "past the bound the next start takes the turn"),
                () -> assertTrue(ownerEndReleased, "the owner's own end releases at once"),
                () -> assertEquals(4, fixture.starts.size(), "each start of the scenario spawns a worker"));
    }

    @Test
    @DisplayName("past the bound the next start takes the turn and the former owner's late end releases nothing")
    void theBoundHandsTheTurnToTheNextStart() throws Exception {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 3);
        var supervisor = supervisor();
        var ending = ending(supervisor.environment());
        var first = started(supervisor.start(List.of(fixture.freshRequest(role))).getFirst());
        awaitingEntry = new CountDownLatch(1);
        var second = startInThread(supervisor, role);
        assertTrue(awaitingEntry.await(RELEASE_WAIT_MILLIS, TimeUnit.MILLISECONDS),
                "the second start reached the spacing");
        var held = !second.finishedWithin(HELD_WAIT_MILLIS);
        advance(LONG_BOUND.plusSeconds(1));
        var finishedAtTheBound = second.finishedWithin(RELEASE_WAIT_MILLIS);
        ending.end(first, EndCause.RECYCLE);
        awaitingEntry = new CountDownLatch(1);
        var third = startInThread(supervisor, role);
        assertTrue(awaitingEntry.await(RELEASE_WAIT_MILLIS, TimeUnit.MILLISECONDS),
                "the third start reached the spacing");
        var lateEndReleasedNothing = !third.finishedWithin(HELD_WAIT_MILLIS);
        advance(LONG_BOUND.plusSeconds(1));
        var thirdFinished = third.finishedWithin(RELEASE_WAIT_MILLIS);

        assertAll(
                () -> assertTrue(held, "the next start waits its bound for the turn"),
                () -> assertTrue(finishedAtTheBound, "past the bound the next start takes the turn"),
                () -> assertTrue(lateEndReleasedNothing, "the former owner's late end releases nothing"),
                () -> assertTrue(thirdFinished, "past the second bound the third start takes the turn"),
                () -> assertEquals(3, fixture.starts.size(), "each start of the scenario spawns a worker"));
    }

    @Test
    @DisplayName("a start prepared while the drain begins registers nothing")
    void aStartPreparedWhileTheDrainBeginsRegistersNothing() throws Exception {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        var supervisor = supervisor();
        var ending = ending(supervisor.environment());
        var first = started(supervisor.start(List.of(fixture.freshRequest(role))).getFirst());
        fixture.claims = new CountDownLatch(1);
        var waiting = new AtomicReference<List<WorkerSupervisor.StartOutcome>>();
        var second = new Thread(() -> waiting.set(supervisor.start(List.of(fixture.freshRequest(role)))),
                "second-start");
        second.start();
        var reachedTheClaim = fixture.claims.await(RELEASE_WAIT_MILLIS, TimeUnit.MILLISECONDS);
        supervisor.stopAdmitting();
        ending.end(first, EndCause.RECYCLE);
        second.join(RELEASE_WAIT_MILLIS);
        List<String> launches;
        try (var directories = Files.list(base.resolve("run/jobs"))) {
            launches = directories.map(directory -> directory.getFileName().toString())
                    .filter(name -> !name.equals(first.generationId())).toList();
        }

        assertAll(
                () -> assertTrue(reachedTheClaim, "the waiting start claims its slot first"),
                () -> assertEquals(List.of(), launches, "the prepared launch leaves no files"),
                () -> assertEquals(WorkerStartRefusal.STOPPED_ADMITTING,
                        assertInstanceOf(WorkerSupervisor.StartOutcome.Declined.class, waiting.get().getFirst(),
                                "the waiting start is declined").reason(),
                        "the drain declines the waiting start"),
                () -> assertEquals(1, fixture.starts.size(), "the prepared worker never spawns"),
                () -> assertEquals(1, supervisor.generations().size(), "the prepared worker is never registered"));
    }

    @Test
    @DisplayName("a start that waited while its role reached the usage limit starts nothing")
    void aStartThatWaitedForAWorkerAtTheLimit() throws Exception {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        var hold = new UsageLimitHold(fixture.eventSink, fixture.clock::instant);
        fixture.usageLimitHold = hold;
        var supervisor = supervisor();

        var declined = declinedAfterTheWait(supervisor, role, first -> hold.ended(first,
                fixture.clock.instant().plus(Duration.ofHours(2)), failure, () -> false));

        assertEquals(WorkerStartRefusal.USAGE_LIMIT_HELD, declined, "the hold begun meanwhile keeps the start back");
    }

    @Test
    @DisplayName("a start that waited while the start-failure guard began to hold starts nothing")
    void aStartThatWaitedWhileTheGuardBeganToHold() throws Exception {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        var guard = new StartFailureGuard(RuntimeGenerators.words().next(), List::of, fixture.protocol,
                fixture.eventSink, fixture.clock::instant);
        var supervisor = supervisor(guard);

        var declined = declinedAfterTheWait(supervisor, role, first -> {
            for (var count = 0; count < StartFailureGuard.HOLD_THRESHOLD; count++) {
                guard.startFailed(first.role(), first.harness(), failure);
            }
        });

        assertEquals(WorkerStartRefusal.ROLE_GUARD_HELD, declined, "the guard keeps the waiting start back");
    }

    /**
     * Starts a worker and a second one that waits for its turn, lets the first end and checks that the second leaves
     * nothing behind.
     *
     * @param meanwhile what the end of the first worker does to the role
     * @return why the waiting start was declined
     */
    private WorkerStartRefusal declinedAfterTheWait(WorkerSupervisor supervisor, EffectiveRole role,
            Consumer<WorkerGeneration> meanwhile) throws Exception {
        var ending = ending(supervisor.environment());
        var first = started(supervisor.start(List.of(fixture.freshRequest(role))).getFirst());
        awaitingEntry = new CountDownLatch(1);
        var second = startInThread(supervisor, role);
        assertTrue(awaitingEntry.await(RELEASE_WAIT_MILLIS, TimeUnit.MILLISECONDS),
                "the second start reached the spacing");

        meanwhile.accept(first);
        ending.exited(first);

        assertTrue(second.finishedWithin(RELEASE_WAIT_MILLIS), "the worker's exit releases the turn");
        List<String> launches;
        try (var directories = Files.list(base.resolve("run/jobs"))) {
            launches = directories.map(directory -> directory.getFileName().toString())
                    .filter(name -> !name.equals(first.generationId())).toList();
        }
        assertAll(
                () -> assertEquals(List.of(), launches, "the prepared launch leaves no files"),
                () -> assertEquals(1, fixture.starts.size(), "the prepared worker never spawns"),
                () -> assertEquals(2, fixture.released.size(), "the slots of both workers are released"));
        return assertInstanceOf(WorkerSupervisor.StartOutcome.Declined.class, second.outcome,
                "the waiting start is declined").reason();
    }

    @Test
    @DisplayName("the worker's first call releases the harness's turn")
    void theFirstCallReleasesTheTurn() throws Exception {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        var supervisor = supervisor();
        var calls = calls(supervisor);
        var first = started(supervisor.start(List.of(fixture.freshRequest(role))).getFirst());

        calls.callHeartbeat(first.generationId(), fixture.clock.instant());
        var second = startInThread(supervisor, role);

        assertTrue(second.finishedWithin(RELEASE_WAIT_MILLIS), "the first call releases the turn at once");
    }

    @Test
    @DisplayName("the end of the pending worker releases the harness's turn")
    void theEndOfThePendingWorkerReleasesTheTurn() throws Exception {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        var supervisor = supervisor();
        var ending = ending(supervisor.environment());
        var first = started(supervisor.start(List.of(fixture.freshRequest(role))).getFirst());

        ending.end(first, EndCause.RECYCLE);
        var second = startInThread(supervisor, role);

        assertTrue(second.finishedWithin(RELEASE_WAIT_MILLIS), "the pending worker's end releases the turn");
    }

    @Test
    @DisplayName("a start the runner refuses releases the harness's turn")
    void aRefusedStartReleasesTheTurn() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        fixture.refuseStart = true;
        var supervisor = supervisor();
        var refused = supervisor.start(List.of(fixture.freshRequest(role))).getFirst();
        fixture.refuseStart = false;

        var next = startInThread(supervisor, role);

        assertAll(
                () -> assertEquals(WorkerStartRefusal.LAUNCH_REFUSED,
                        assertInstanceOf(WorkerSupervisor.StartOutcome.Declined.class, refused,
                                "the runner's refusal declines the start").reason(),
                        "a refused runner declines the start"),
                () -> assertTrue(next.finishedWithin(RELEASE_WAIT_MILLIS),
                        "the refused start releases the turn at once"));
    }

    @Test
    @DisplayName("a runner that throws releases the harness's turn")
    void aThrowingRunnerReleasesTheTurn() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 2);
        fixture.startFailure = new IllegalStateException(failure);
        var supervisor = supervisor();
        var requests = List.of(fixture.freshRequest(role));

        var thrown = assertThrows(IllegalStateException.class, () -> supervisor.start(requests),
                "a throwing runner propagates its failure");
        fixture.startFailure = null;
        var next = startInThread(supervisor, role);

        assertAll(
                () -> assertEquals(failure, thrown.getMessage(), "the runner's own failure propagates"),
                () -> assertTrue(next.finishedWithin(RELEASE_WAIT_MILLIS),
                        "the throwing runner releases the turn"));
    }

    @Test
    @DisplayName("a throwing registration keeps the live worker's turn, so the next start is spaced")
    void aThrowingRegistrationKeepsTheTurnOfTheLiveWorker() throws Exception {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 3);
        fixture.startHook = _ -> fixture.clockFailure = new IllegalStateException(failure);
        var supervisor = supervisor();
        var requests = List.of(fixture.freshRequest(role));

        var thrown = assertThrows(IllegalStateException.class, () -> supervisor.start(requests),
                "the registration's failure propagates");
        fixture.clockFailure = null;
        fixture.startHook = null;
        awaitingEntry = new CountDownLatch(1);
        var next = startInThread(supervisor, role);
        assertTrue(awaitingEntry.await(RELEASE_WAIT_MILLIS, TimeUnit.MILLISECONDS),
                "the next start reached the spacing");
        var held = !next.finishedWithin(HELD_WAIT_MILLIS);
        advance(LONG_BOUND.plusSeconds(1));
        var finishedAtTheBound = next.finishedWithin(RELEASE_WAIT_MILLIS);

        assertAll(
                () -> assertEquals(failure, thrown.getMessage(), "the registration's own failure propagates"),
                () -> assertTrue(held, "the live worker's turn holds the next start"),
                () -> assertTrue(finishedAtTheBound, "past the bound the next start takes the turn"),
                () -> assertEquals(2, fixture.starts.size(), "the second start spawns its worker"));
    }

    /** @return a supervisor over the fixture environment with the test's injected clock and the spacing bound */
    private WorkerSupervisor supervisor() {
        return supervisor(OPEN_GUARD);
    }

    private WorkerSupervisor supervisor(SupervisorEnvironment.StartGuard guard) {
        fixture.spacing = new HarnessStartSpacing(LONG_BOUND, this::nanoTime);
        return new WorkerSupervisor(fixture.environment(guard, OPEN_GATE));
    }

    /** @return the calls of a supervisor, over the environment the supervisor holds */
    private SupervisorCalls calls(WorkerSupervisor supervisor) {
        var parameters = new WorkerParameters(true, 270, false, 600, 3, 300, false);
        var ending = ending(supervisor.environment());
        var recycling = new WorkerRecycling(supervisor.environment(), ending, supervisor::generations,
                _ -> Optional.empty(), fixture.tasks, parameters);
        return new SupervisorCalls(supervisor, ending, recycling, parameters, _ -> RoleClass.WRITER);
    }

    private static WorkerEnding ending(SupervisorEnvironment environment) {
        return new WorkerEnding(environment, () -> false, () -> {
        });
    }

    /** @param duration the time the injected spacing clock moves forward */
    private void advance(Duration duration) {
        nanos.addAndGet(duration.toNanos());
    }

    /**
     * @return the spacing's nanosecond clock; the first read of a start counts down the entry latch the scenario set,
     *         so the scenario advances the clock only after the start captured its deadline
     */
    private long nanoTime() {
        var now = nanos.get();
        awaitingEntry.countDown();
        return now;
    }

    /**
     * Starts one worker of the role in a thread, so a scenario can show that the spacing held it in place.
     *
     * @param supervisor the supervisor
     * @param role       the role to start
     * @return the handle a scenario awaits
     */
    private ThreadStart startInThread(WorkerSupervisor supervisor, EffectiveRole role) {
        var handle = new ThreadStart();
        handle.thread = new Thread(() -> {
            handle.outcome = supervisor.start(List.of(fixture.freshRequest(role))).getFirst();
            handle.finished.countDown();
        }, "spaced-start");
        startedThreads.add(handle.thread);
        handle.thread.start();
        return handle;
    }

    /**
     * @param outcome the outcome a start answered
     * @return the started generation
     */
    private static WorkerGeneration started(WorkerSupervisor.StartOutcome outcome) {
        return assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class, outcome,
                "the start is answered with its generation").generation();
    }

    /** One start running in its own thread. */
    private static final class ThreadStart {

        private final CountDownLatch finished = new CountDownLatch(1);

        private Thread thread;

        private WorkerSupervisor.StartOutcome outcome;

        /**
         * @param millis how long to wait for the start to finish
         * @return whether it finished within that time
         * @throws InterruptedException if the wait is interrupted
         */
        private boolean finishedWithin(long millis) throws InterruptedException {
            var done = finished.await(millis, TimeUnit.MILLISECONDS);
            if (done) {
                thread.join(RELEASE_WAIT_MILLIS);
            }
            return done;
        }

        /** @return the started generation the thread answered */
        private WorkerGeneration generation() {
            return started(outcome);
        }
    }
}
