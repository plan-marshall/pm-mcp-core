/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.upstream;

import static org.easymock.EasyMock.anyLong;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.catalogue.ServerTemplate.State;
import de.planmarshall.core.catalogue.TemplateRef;
import de.planmarshall.runtime.job.FakePmExec;
import de.planmarshall.runtime.job.ProcessGroupSignals;
import de.planmarshall.runtime.job.ProcessGroupSignals.Signal;
import de.planmarshall.runtime.job.TerminationProtocol;
import de.planmarshall.runtime.start.DrainParticipant;
import de.planmarshall.runtime.start.IncompleteTerminationException;

/**
 * The registry of live upstream-server instances (Job Runtime § Local Upstream MCP Servers): an instance ends with
 * its owner (a worker for {@code per_worker}, a worktree for {@code shared}) by {@code SIGTERM} then {@code SIGKILL}
 * after the grace period, an owner end during a start ends the instance once started, a second end is a no-op, the
 * drain and stop end every instance, and a drain that cannot get quiet reports the instance it terminates.
 * <p>
 * Contract literals that stay: the signal names, the fixture MCP script and the {@code /bin/sh} shell, the sleep
 * tool of the fixture and the template arguments, and the {@code 5} second drain deadline arithmetic. The template ids,
 * versions, digests, worker ids and worktree names are generated.
 */
@EnableGeneratorController
@Timeout(value = 60, unit = TimeUnit.SECONDS)
@EnabledOnOs({OS.LINUX, OS.MAC})
@DisplayName("Upstream server registry")
class UpstreamServerRegistryTest {

    @TempDir
    Path temp;

    private UpstreamFixture.Pool pool;

    @BeforeEach
    void setUp() throws IOException {
        pool = new UpstreamFixture.Pool(temp);
    }

    @AfterEach
    void tearDown() {
        if (pool != null) {
            pool.close();
        }
    }

    private List<Signal> recordingSignals() {
        ProcessGroupSignals signals = createMock(ProcessGroupSignals.class);
        var seen = new CopyOnWriteArrayList<Signal>();
        expect(signals.signalGroup(anyLong(), anyObject(Signal.class))).andAnswer(() -> {
            var arguments = getCurrentArguments();
            seen.add((Signal) arguments[1]);
            return new ProcessGroupSignals.Delivered();
        }).anyTimes();
        replay(signals);
        pool.termination = new TerminationProtocol(signals, pool.clock, pool.clock::advance);
        return seen;
    }

    private UpstreamFixture.TemplateSpec fixtureSpec(State state, String... arguments) {
        return UpstreamFixture.template(UpstreamFixture.templateId(), UpstreamFixture.version(),
                UpstreamFixture.fixtureArgv(UpstreamFixture.fixtureServer(), arguments), List.of(), List.of(), state);
    }

    @Test
    @DisplayName("a worker end ends its per_worker instance with SIGTERM then SIGKILL and a second end is a no-op")
    void workerEndEndsPerWorkerInstanceOnce() throws Exception {
        var spec = fixtureSpec(State.PER_WORKER, "--stdio");
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var signals = recordingSignals();

        var instance = pool.start(catalogue, spec, owner);
        var before = instance.state();
        pool.registry.workerEnded(owner.id());
        var after = instance.state();
        var countAfterEnd = signals.size();
        pool.registry.workerEnded(owner.id());
        var countAfterSecond = signals.size();

        assertAll("The worker owner end",
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, before, "the instance runs before its owner"),
                () -> assertEquals(UpstreamServerInstance.State.ENDED, after, "the instance ends with its worker"),
                () -> assertEquals(Signal.SIGTERM, signals.getFirst(), "the group is sent SIGTERM first"),
                () -> assertEquals(Signal.SIGKILL, signals.getLast(), "the group is sent SIGKILL after the grace"),
                () -> assertEquals(1, signals.stream().filter(Signal.SIGTERM::equals).count(),
                        "SIGTERM is sent once to the group"),
                () -> assertEquals(1, signals.stream().filter(Signal.SIGKILL::equals).count(),
                        "SIGKILL is sent once to the group"),
                () -> assertEquals(countAfterEnd, countAfterSecond, "a second end of the instance is a no-op"));
        UpstreamFixture.awaitProcessExit(instance);
    }

    @Test
    @DisplayName("a worktree removal ends its shared instance with SIGTERM then SIGKILL and is idempotent")
    void worktreeRemovalEndsSharedInstanceOnce() throws Exception {
        var worktree = Files.createDirectories(pool.projectRoot.resolve("worktree"));
        var spec = fixtureSpec(State.SHARED, "--stdio");
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var owner = UpstreamServerOwner.worktree(worktree);
        var signals = recordingSignals();

        var instance = pool.start(catalogue, spec, owner);
        pool.registry.worktreeRemoved(worktree);
        var after = instance.state();
        var countAfterEnd = signals.size();
        pool.registry.worktreeRemoved(worktree);
        var countAfterSecond = signals.size();

        assertAll("The worktree owner end",
                () -> assertEquals(UpstreamServerInstance.State.ENDED, after,
                        "the shared instance ends with its worktree"),
                () -> assertEquals(Signal.SIGTERM, signals.getFirst(), "the group is sent SIGTERM first"),
                () -> assertEquals(Signal.SIGKILL, signals.getLast(), "the group is sent SIGKILL after the grace"),
                () -> assertEquals(countAfterEnd, countAfterSecond, "a second removal is a no-op"));
        UpstreamFixture.awaitProcessExit(instance);
    }

    @Test
    @DisplayName("an owner end while its instance is starting ends the instance once it has started")
    void ownerEndedWhileStartingEndsOnceStarted() throws Exception {
        var spec = fixtureSpec(State.PER_WORKER, "--stdio");
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var pin = UpstreamFixture.digest();
        recordingSignals();
        var mark = pool.registry.beginStart(owner);
        var claim = pool.registry.claim(owner, spec.reference(), pin, mark);
        pool.registry.endStart(mark);
        var reservation = ((UpstreamServerRegistry.Claim.Leader) claim).reservation();
        pool.registry.workerEnded(owner.id());
        var process = new ProcessBuilder("/bin/sh", UpstreamFixture.fixtureServer().toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        var id = UpstreamServerInstance.newId();
        var instance = new UpstreamServerInstance(id, spec.reference(), owner,
                new UpstreamServerInstance.ProcessBinding(process, pool.termination, null),
                new UpstreamServerInstance.IdleSettings(pool.clock, null, pool.clock),
                () -> pool.registry.activeEnded(id), () -> pool.registry.processExited(id));
        pool.started.add(instance);

        pool.registry.register(instance, reservation);

        assertAll("The end during start",
                () -> assertEquals(UpstreamServerInstance.State.ENDED, instance.state(),
                        "the instance ends once it has started"),
                () -> assertTrue(pool.registry.findActive(owner, spec.reference(), pin).isEmpty(),
                        "no active instance is registered for the owner"));
        UpstreamFixture.awaitProcessExit(instance);
    }

    @Test
    @DisplayName("a second claim of one shared reference joins the pending start")
    void secondClaimJoinsPendingStart() throws Exception {
        var worktree = Files.createDirectories(pool.projectRoot.resolve("worktree"));
        var spec = fixtureSpec(State.SHARED, "--stdio");
        var owner = UpstreamServerOwner.worktree(worktree);
        var pin = UpstreamFixture.digest();
        recordingSignals();
        var firstMark = pool.registry.beginStart(owner);
        var first = pool.registry.claim(owner, spec.reference(), pin, firstMark);
        var secondMark = pool.registry.beginStart(owner);
        var second = pool.registry.claim(owner, spec.reference(), pin, secondMark);
        pool.registry.endStart(firstMark);
        pool.registry.endStart(secondMark);

        assertAll("The pending start claim",
                () -> assertInstanceOf(UpstreamServerRegistry.Claim.Leader.class, first, "the first claim reserves the start"),
                () -> assertInstanceOf(UpstreamServerRegistry.Claim.Follower.class, second, "the second claim joins the start"));
        var reservation = ((UpstreamServerRegistry.Claim.Leader) first).reservation();
        var future = ((UpstreamServerRegistry.Claim.Follower) second).started();
        var process = new ProcessBuilder("/bin/sh", UpstreamFixture.fixtureServer().toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        var id = UpstreamServerInstance.newId();
        var instance = new UpstreamServerInstance(id, spec.reference(), owner,
                new UpstreamServerInstance.ProcessBinding(process, pool.termination, null),
                new UpstreamServerInstance.IdleSettings(pool.clock, null, pool.clock),
                () -> pool.registry.activeEnded(id), () -> pool.registry.processExited(id));
        pool.started.add(instance);

        pool.registry.register(instance, reservation);

        assertAll("The shared pending start",
                () -> assertSame(instance, future.get(10, TimeUnit.SECONDS),
                        "the follower gets the leader's instance"),
                () -> assertSame(instance, pool.registry.findActive(owner, spec.reference(), pin).orElseThrow(),
                        "the registered instance is active"));
        pool.registry.worktreeRemoved(worktree);
        UpstreamFixture.awaitProcessExit(instance);
    }

    @Test
    @DisplayName("an owner end during the catalogue load refuses the claim before any reservation")
    void ownerEndDuringLoadRefusesClaim() throws Exception {
        var spec = fixtureSpec(State.SHARED, "--stdio");
        var reference = spec.reference();
        var owner = UpstreamServerOwner.worktree(Files.createDirectories(pool.projectRoot.resolve("worktree")));
        var pin = UpstreamFixture.digest();
        var mark = pool.registry.beginStart(owner);
        pool.registry.ownerEnded(owner);

        assertThrows(IllegalStateException.class,
                () -> pool.registry.claim(owner, reference, pin, mark),
                "the claim of the ended owner is refused");
        pool.registry.endStart(mark);
        assertTrue(pool.registry.awaitQuiet(pool.clock.instant()), "no reservation or process remains");
    }

    @Test
    @DisplayName("a pending start keeps the pool unquiet until it is cancelled")
    void pendingStartKeepsThePoolUnquiet() throws Exception {
        var spec = fixtureSpec(State.PER_WORKER, "--stdio");
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var pin = UpstreamFixture.digest();
        var mark = pool.registry.beginStart(owner);
        var claim = (UpstreamServerRegistry.Claim.Leader) pool.registry.claim(owner, spec.reference(), pin, mark);
        pool.registry.endStart(mark);
        var reservation = claim.reservation();
        pool.registry.stopAdmitting();

        var quietWhilePending = pool.registry.awaitQuiet(pool.clock.instant());
        pool.registry.cancel(reservation, null);
        var quietAfterCancel = pool.registry.awaitQuiet(pool.clock.instant());

        assertAll("The pending start quiet check",
                () -> assertFalse(quietWhilePending, "a pending start keeps the pool unquiet"),
                () -> assertTrue(quietAfterCancel, "cancelling the pending start makes it quiet"));
    }

    @Test
    @DisplayName("an instance ended during its start stays tracked until its process exits")
    void endedDuringStartStaysTracked() throws Exception {
        var sleep = FakePmExec.tool("sleep").toString();
        var spec = UpstreamFixture.template(UpstreamFixture.templateId(), UpstreamFixture.version(),
                List.of("/bin/sh", "-c", "exec " + sleep + " 60"), List.of(), List.of(), State.PER_WORKER);
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var pin = UpstreamFixture.digest();
        recordingSignals();
        var mark = pool.registry.beginStart(owner);
        var claim = (UpstreamServerRegistry.Claim.Leader) pool.registry.claim(owner, spec.reference(), pin, mark);
        pool.registry.endStart(mark);
        var reservation = claim.reservation();
        pool.registry.workerEnded(owner.id());
        var process = new ProcessBuilder("/bin/sh", "-c", "exec " + sleep + " 60")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        var id = UpstreamServerInstance.newId();
        var instance = new UpstreamServerInstance(id, spec.reference(), owner,
                new UpstreamServerInstance.ProcessBinding(process, pool.termination, null),
                new UpstreamServerInstance.IdleSettings(pool.clock, null, pool.clock),
                () -> pool.registry.activeEnded(id), () -> pool.registry.processExited(id));
        pool.started.add(instance);

        pool.registry.register(instance, reservation);
        var quiet = pool.registry.awaitQuiet(pool.clock.instant());
        var remaining = pool.registry.terminateRemaining();

        assertAll("The ended-during-start tracking",
                () -> assertEquals(UpstreamServerInstance.State.ENDED, instance.state(),
                        "the ended instance is marked ended"),
                () -> assertFalse(quiet, "the live process keeps the pool unquiet"),
                () -> assertTrue(remaining.contains(id), "terminateRemaining names the live process"));
        UpstreamFixture.awaitProcessExit(instance);
    }

    @Test
    @DisplayName("a claim waits for a running termination and a refused signal keeps the one instance")
    void claimWaitsForTerminationAndRefusalKeepsOneInstance() throws Exception {
        // A worktree owner: a start for a worker generation whose end began is refused, not made to wait
        var worktree = Files.createDirectories(pool.projectRoot.resolve("worktree"));
        var spec = fixtureSpec(State.SHARED, "--stdio");
        var owner = UpstreamServerOwner.worktree(worktree);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        ProcessGroupSignals signals = createMock(ProcessGroupSignals.class);
        expect(signals.signalGroup(anyLong(), anyObject(Signal.class))).andAnswer(() -> {
            entered.countDown();
            if (!release.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("the termination signal wait timed out");
            }
            return new ProcessGroupSignals.Refused(1);
        }).anyTimes();
        replay(signals);
        pool.termination = new TerminationProtocol(signals, pool.clock, pool.clock::advance);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var pin = UpstreamFixture.pin(catalogue);
        var instance = pool.start(catalogue, spec, owner);
        UpstreamFixture.request(instance, "fixture/ping");
        var ended = new AtomicInteger(-1);
        var ownerEnd = Thread.ofVirtual().start(() -> ended.set(pool.registry.ownerEnded(owner)));
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the termination reached the signal primitive");
        var claim = new AtomicReference<UpstreamServerRegistry.Claim>();
        var claimThread = Thread.ofVirtual().start(() -> {
            var mark = pool.registry.beginStart(owner);
            try {
                claim.set(pool.registry.claim(owner, spec.reference(), pin, mark));
            } finally {
                pool.registry.endStart(mark);
            }
        });
        try {
            var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (claimThread.getState() != Thread.State.WAITING
                    && claimThread.getState() != Thread.State.TIMED_WAITING && System.nanoTime() < deadline) {
                Thread.onSpinWait();
            }
            assertEquals(Thread.State.TIMED_WAITING, claimThread.getState(),
                    "the claim waits at the registry wait checkpoint");
        } finally {
            release.countDown();
        }
        claimThread.join();
        ownerEnd.join();

        assertAll("The synchronized termination",
                () -> assertEquals(0, ended.get(), "the refused owner end ended no instance"),
                () -> assertInstanceOf(UpstreamServerRegistry.Claim.Active.class, claim.get(),
                        "the waiting claim gets the live instance"),
                () -> assertSame(instance, ((UpstreamServerRegistry.Claim.Active) claim.get()).instance(),
                        "the waiting claim returns the same instance"),
                () -> assertEquals(1, UpstreamFixture.launches(pool.argsLog).size(),
                        "no replacement process was launched"),
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, instance.state(),
                        "the refused end leaves the instance running"));
        assertThrows(IncompleteTerminationException.class, pool.registry::terminateRemaining,
                "a group that refuses the signal is not named ended");
        UpstreamFixture.awaitProcessExit(instance);
    }

    @Test
    @DisplayName("a refused termination signal leaves the shared instance active and rearms its idle timer")
    void refusedSignalLeavesInstanceActive() throws Exception {
        var worktree = Files.createDirectories(pool.projectRoot.resolve("worktree"));
        var spec = fixtureSpec(State.SHARED, "--stdio");
        var owner = UpstreamServerOwner.worktree(worktree);
        var calls = new AtomicInteger();
        ProcessGroupSignals signals = createMock(ProcessGroupSignals.class);
        expect(signals.signalGroup(anyLong(), anyObject(Signal.class))).andAnswer(() -> {
            if (calls.getAndIncrement() == 0) {
                return new ProcessGroupSignals.Refused(1);
            }
            return new ProcessGroupSignals.Delivered();
        }).anyTimes();
        replay(signals);
        pool.termination = new TerminationProtocol(signals, pool.clock, pool.clock::advance);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var pin = UpstreamFixture.pin(catalogue);
        var instance = pool.start(catalogue, spec, owner);

        var ended = pool.registry.ownerEnded(owner);

        assertAll("The refused termination signal",
                () -> assertEquals(0, ended, "the refused owner end ended no instance"),
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, instance.state(), "the instance still runs"),
                () -> assertTrue(pool.registry.findActive(owner, spec.reference(), pin).isPresent(),
                        "the instance remains active"));
        pool.clock.advance(UpstreamIdleTimer.IDLE_TIMEOUT);
        UpstreamFixture.awaitProcessExit(instance);
        assertEquals(UpstreamServerInstance.State.ENDED, instance.state(), "the rearmed idle timeout ends it");
    }

    @Test
    @DisplayName("the drain ends every instance and awaits quiet")
    void drainEndsEveryInstanceAndAwaitsQuiet() throws Exception {
        var worktree = Files.createDirectories(pool.projectRoot.resolve("worktree"));
        var perWorker = fixtureSpec(State.PER_WORKER, "--stdio");
        var shared = fixtureSpec(State.SHARED, "--stdio");
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var worktreeOwner = UpstreamServerOwner.worktree(worktree);
        recordingSignals();

        var first = pool.start(UpstreamFixture.catalogue(pool.base, perWorker), perWorker, owner);
        var second = pool.start(UpstreamFixture.catalogue(pool.base, shared), shared, worktreeOwner);
        pool.registry.stopAdmitting();
        pool.registry.endIdle();
        var quiet = pool.registry.awaitQuiet(pool.clock.instant().plus(Duration.ofSeconds(30)));

        assertAll("The drain of the pool",
                () -> assertEquals(UpstreamServerInstance.State.ENDED, first.state(),
                        "the per_worker instance ends on drain"),
                () -> assertEquals(UpstreamServerInstance.State.ENDED, second.state(),
                        "the shared instance ends on drain"),
                () -> assertTrue(quiet, "the drain waits until both processes ended"));
        UpstreamFixture.awaitProcessExit(first);
        UpstreamFixture.awaitProcessExit(second);
    }

    @Test
    @DisplayName("the running list names each server by kind, id and worker scope, never by the worktree path")
    void runningListNamesServersWithoutPaths() throws Exception {
        var worktree = Files.createDirectories(pool.projectRoot.resolve("worktree"));
        var perWorker = fixtureSpec(State.PER_WORKER, "--stdio");
        var shared = fixtureSpec(State.SHARED, "--stdio");
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var worktreeOwner = UpstreamServerOwner.worktree(worktree);
        recordingSignals();
        var first = pool.start(UpstreamFixture.catalogue(pool.base, perWorker), perWorker, owner);
        var second = pool.start(UpstreamFixture.catalogue(pool.base, shared), shared, worktreeOwner);

        var running = pool.registry.running();

        assertAll(
                () -> assertTrue(running.isPresent(), "the registry is readable"),
                () -> assertTrue(running.orElseThrow().contains(
                                new DrainParticipant.Running(DrainParticipant.Kind.SERVER, first.id(), owner.id())),
                        "the per_worker server is scoped by its worker id"),
                () -> assertTrue(running.orElseThrow().contains(
                                new DrainParticipant.Running(DrainParticipant.Kind.SERVER, second.id(), null)),
                        "the shared server carries no scope, so no worktree path"),
                () -> assertFalse(running.orElseThrow().stream()
                                .anyMatch(item -> item.scope() != null && item.scope().contains(worktree.toString())),
                        "no running item names the worktree path"));
    }

    @Test
    @DisplayName("a pending reservation is listed as a server with its owner's safe scope")
    void pendingReservationIsListed() {
        var spec = fixtureSpec(State.PER_WORKER, "--stdio");
        var pin = UpstreamFixture.digest();
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var mark = pool.registry.beginStart(owner);
        var claim = (UpstreamServerRegistry.Claim.Leader) pool.registry.claim(owner, spec.reference(), pin, mark);
        pool.registry.endStart(mark);
        var reservation = claim.reservation();

        var running = pool.registry.running();
        pool.registry.cancel(reservation, null);

        assertAll("the pending reservation",
                () -> assertTrue(running.isPresent(), "the registry is readable"),
                () -> assertEquals(
                        List.of(new DrainParticipant.Running(DrainParticipant.Kind.SERVER, reservation.instanceId(),
                                owner.id())),
                        running.orElseThrow(), "the pending reservation is listed with its owner's scope"));
    }

    @Test
    @DisplayName("two pending reservations of one template carry distinct ids")
    void twoPendingReservationsOfOneTemplateAreListedDistinctly() {
        var spec = fixtureSpec(State.PER_WORKER, "--stdio");
        var pin = UpstreamFixture.digest();
        var firstOwner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var secondOwner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var firstMark = pool.registry.beginStart(firstOwner);
        var firstClaim = (UpstreamServerRegistry.Claim.Leader) pool.registry.claim(firstOwner, spec.reference(), pin,
                firstMark);
        pool.registry.endStart(firstMark);
        var secondMark = pool.registry.beginStart(secondOwner);
        var secondClaim = (UpstreamServerRegistry.Claim.Leader) pool.registry.claim(secondOwner, spec.reference(),
                pin, secondMark);
        pool.registry.endStart(secondMark);
        var first = firstClaim.reservation();
        var second = secondClaim.reservation();

        var running = pool.registry.running();
        pool.registry.cancel(first, null);
        pool.registry.cancel(second, null);

        assertAll("two pending reservations of one template",
                () -> assertTrue(running.isPresent(), "the registry is readable"),
                () -> assertEquals(2, running.orElseThrow().size(), "both reservations are listed"),
                () -> assertTrue(running.orElseThrow().contains(new DrainParticipant.Running(
                                DrainParticipant.Kind.SERVER, first.instanceId(), firstOwner.id())),
                        "the first reservation carries its own id"),
                () -> assertTrue(running.orElseThrow().contains(new DrainParticipant.Running(
                                DrainParticipant.Kind.SERVER, second.instanceId(), secondOwner.id())),
                        "the second reservation carries its own id"),
                () -> assertNotEquals(first.instanceId(), second.instanceId(),
                        "the two reservations have distinct ids"));
    }

    @Test
    @DisplayName("a spawning reservation is listed by its instance id before registration")
    void spawningReservationIsListedByIdBeforeRegistration() throws Exception {
        var spec = fixtureSpec(State.PER_WORKER, "--stdio");
        var pin = UpstreamFixture.digest();
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var mark = pool.registry.beginStart(owner);
        var claim = (UpstreamServerRegistry.Claim.Leader) pool.registry.claim(owner, spec.reference(), pin, mark);
        pool.registry.endStart(mark);
        var reservation = claim.reservation();
        var id = reservation.instanceId();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var spawned = new AtomicReference<Process>();
        var launchFailure = new AtomicReference<Throwable>();
        var thread = Thread.ofVirtual().start(() -> {
            try {
                spawned.set(pool.registry.launch(reservation, id, pool.termination, () -> {
                    entered.countDown();
                    try {
                        if (!release.await(10, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("the spawn was not released in time");
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("the spawn was interrupted", e);
                    }
                    return new ProcessBuilder("/bin/sh", UpstreamFixture.fixtureServer().toString())
                            .redirectError(ProcessBuilder.Redirect.DISCARD).start();
                }));
            } catch (IOException | IllegalStateException failure) {
                launchFailure.set(failure);
            }
        });
        try {
            assertTrue(entered.await(10, TimeUnit.SECONDS), "the spawn of the reservation is in progress");
            var duringSpawn = pool.registry.running();
            release.countDown();
            thread.join(TimeUnit.SECONDS.toMillis(10));
            var afterSpawn = pool.registry.running();

            assertAll("the spawning reservation",
                    () -> assertFalse(thread.isAlive(), "the launch thread has completed"),
                    () -> assertNull(launchFailure.get(), "the launch completed without a failure"),
                    () -> assertNotNull(spawned.get(), "the launch returned the spawned process"),
                    () -> assertTrue(duringSpawn.isPresent(), "the registry is readable during the spawn"),
                    () -> assertTrue(duringSpawn.orElseThrow().contains(new DrainParticipant.Running(
                                    DrainParticipant.Kind.SERVER, id, owner.id())),
                            "the spawning reservation carries its instance id and scope"),
                    () -> assertTrue(afterSpawn.isPresent(), "the registry is readable after the spawn"),
                    () -> assertTrue(afterSpawn.orElseThrow().contains(new DrainParticipant.Running(
                                    DrainParticipant.Kind.SERVER, id, owner.id())),
                            "the spawned reservation carries its instance id and scope"));
        } finally {
            release.countDown();
            pool.registry.cancel(reservation, null);
            var process = spawned.get();
            if (process != null) {
                process.destroyForcibly();
            }
        }
    }

    @Test
    @DisplayName("a drain reports an instance that did not end instead of finishing silently")
    void drainReportsUnquietInstance() throws Exception {
        var sleep = FakePmExec.tool("sleep").toString();
        var spec = UpstreamFixture.template(UpstreamFixture.templateId(), UpstreamFixture.version(),
                List.of("/bin/sh", "-c", "exec " + sleep + " 60"), List.of(), List.of(), State.PER_WORKER);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        recordingSignals();

        var instance = pool.start(catalogue, spec, owner);
        pool.registry.stopAdmitting();
        pool.registry.endIdle();
        var quiet = pool.registry.awaitQuiet(pool.clock.instant());
        var remaining = pool.registry.terminateRemaining();
        UpstreamFixture.awaitProcessExit(instance);

        assertAll("The unquiet drain",
                () -> assertEquals(UpstreamServerInstance.State.ENDED, instance.state(),
                        "the instance was requested to end"),
                () -> assertFalse(quiet, "the drain reports that the process did not end"),
                () -> assertTrue(remaining.contains(instance.id()),
                        "terminateRemaining names the instance it terminated"));
    }

    private Process mockedProcess(boolean aliveAfterSigkill) throws InterruptedException {
        Process process = createMock(Process.class);
        var pid = Generators.longs(10_000L, 99_999L).next();
        expect(process.getInputStream()).andReturn(new ByteArrayInputStream(new byte[0])).anyTimes();
        expect(process.getOutputStream()).andReturn(new ByteArrayOutputStream()).anyTimes();
        expect(process.pid()).andReturn(pid).anyTimes();
        expect(process.isAlive()).andReturn(aliveAfterSigkill).anyTimes();
        expect(process.destroyForcibly()).andReturn(process).anyTimes();
        expect(process.waitFor(anyObject(Duration.class))).andReturn(!aliveAfterSigkill).anyTimes();
        expect(process.onExit()).andReturn(new CompletableFuture<Process>()).anyTimes();
        replay(process);
        return process;
    }

    private UpstreamServerInstance registeredMockInstance(Process process) {
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var reference = TemplateRef.parse(UpstreamFixture.templateId() + "@" + UpstreamFixture.version());
        var pin = UpstreamFixture.digest();
        var start = pool.registry.beginStart(owner);
        var claim = (UpstreamServerRegistry.Claim.Leader) pool.registry.claim(owner, reference, pin, start);
        pool.registry.endStart(start);
        var id = UpstreamServerInstance.newId();
        var instance = new UpstreamServerInstance(id, reference, owner,
                new UpstreamServerInstance.ProcessBinding(process, pool.termination, null),
                new UpstreamServerInstance.IdleSettings(pool.clock, null, pool.clock),
                () -> pool.registry.activeEnded(id), () -> pool.registry.processExited(id));
        pool.registry.register(instance, claim.reservation());
        return instance;
    }

    @Test
    @DisplayName("a leader that outlives SIGKILL is named failed and not terminated")
    void leaderOutlivingSigkillIsFailed() throws Exception {
        recordingSignals();
        var instance = registeredMockInstance(mockedProcess(true));

        var refusal = assertThrows(IncompleteTerminationException.class, pool.registry::terminateRemaining,
                "a leader that outlives SIGKILL is not terminated");

        assertAll("The outliving leader",
                () -> assertTrue(refusal.getMessage().contains(instance.id()),
                        "the failed leader is named in the refusal"),
                () -> assertFalse(refusal.terminated().contains(instance.id()),
                        "the outliving leader is not named terminated"));
    }

    @Test
    @DisplayName("a leader that exits is named terminated")
    void exitingLeaderIsTerminated() throws Exception {
        recordingSignals();
        var instance = registeredMockInstance(mockedProcess(false));

        var terminated = pool.registry.terminateRemaining();

        assertTrue(terminated.contains(instance.id()), "the exited leader is named terminated");
    }

    /** @return the id of a start whose process is bound and that has not become an instance */
    private String pendingStart(Process process) throws IOException {
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var reference = TemplateRef.parse(UpstreamFixture.templateId() + "@" + UpstreamFixture.version());
        var start = pool.registry.beginStart(owner);
        var claim = (UpstreamServerRegistry.Claim.Leader) pool.registry.claim(owner, reference,
                UpstreamFixture.digest(), start);
        pool.registry.endStart(start);
        var id = UpstreamServerInstance.newId();
        pool.registry.launch(claim.reservation(), id, pool.termination, () -> process);
        return id;
    }

    private void assertNamedFailed(String id) {
        var refusal = assertThrows(IncompleteTerminationException.class, pool.registry::terminateRemaining,
                "a process that outlives SIGKILL is not terminated");

        assertAll("The outliving process that is no instance",
                () -> assertTrue(refusal.getMessage().contains(id), "the process is named in the refusal"),
                () -> assertFalse(refusal.terminated().contains(id), "the process is not named terminated"));
    }

    @Test
    @DisplayName("a pending start that outlives SIGKILL is named failed and not terminated")
    void pendingStartOutlivingSigkillIsFailed() throws Exception {
        recordingSignals();

        assertNamedFailed(pendingStart(mockedProcess(true)));
    }

    @Test
    @DisplayName("the leader of a failed end that outlives SIGKILL again is named failed and not terminated")
    void failedEndOutlivingSigkillIsFailed() throws Exception {
        recordingSignals();
        var id = UpstreamServerInstance.newId();
        pool.registry.endSpawned(new UpstreamServerRegistry.Spawned(id, mockedProcess(true), pool.termination));

        assertNamedFailed(id);
    }

    @Test
    @DisplayName("stopping the runtime closes every instance")
    void closeEndsEveryInstance() throws Exception {
        var worktree = Files.createDirectories(pool.projectRoot.resolve("worktree"));
        var perWorker = fixtureSpec(State.PER_WORKER, "--stdio");
        var shared = fixtureSpec(State.SHARED, "--stdio");
        recordingSignals();

        var first = pool.start(UpstreamFixture.catalogue(pool.base, perWorker), perWorker,
                UpstreamServerOwner.worker(UpstreamFixture.workerId()));
        var second = pool.start(UpstreamFixture.catalogue(pool.base, shared), shared,
                UpstreamServerOwner.worktree(worktree));
        pool.registry.close();

        assertAll("The stop of the pool",
                () -> assertEquals(UpstreamServerInstance.State.ENDED, first.state(),
                        "the per_worker instance ends on stop"),
                () -> assertEquals(UpstreamServerInstance.State.ENDED, second.state(),
                        "the shared instance ends on stop"));
        UpstreamFixture.awaitProcessExit(first);
        UpstreamFixture.awaitProcessExit(second);
    }
}
