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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.catalogue.ServerTemplate.State;
import de.planmarshall.runtime.job.ProcessGroupSignals;
import de.planmarshall.runtime.job.ProcessGroupSignals.NoSuchProcess;
import de.planmarshall.runtime.job.ProcessGroupSignals.Signal;
import de.planmarshall.runtime.job.TerminationProtocol;
import de.planmarshall.runtime.log.RuntimeLogMessages;

/**
 * The spawn of an upstream server outside the registry monitor (Job Runtime § Local Upstream MCP Servers; ADR
 * runtime-upstream/006): a slow spawn does not hold the registry for another owner, and a stop or an owner's end that
 * arrives between the spawn and its binding still ends the spawned process.
 * <p>
 * Contract literals that stay: the fixture MCP script with its {@code /bin/sh} shell and argument, and the bounds of
 * the waits. The template ids, versions, digests and worker ids are generated.
 */
@EnableGeneratorController
@EnableTestLogger
@Timeout(value = 60, unit = TimeUnit.SECONDS)
@EnabledOnOs({OS.LINUX, OS.MAC})
@DisplayName("Upstream server spawn outside the registry monitor")
class UpstreamSpawnTest {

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

    private static UpstreamFixture.TemplateSpec fixtureSpec() {
        return UpstreamFixture.template(UpstreamFixture.templateId(), UpstreamFixture.version(),
                UpstreamFixture.fixtureArgv(UpstreamFixture.fixtureServer(), "--stdio"), List.of(), List.of(),
                State.PER_WORKER);
    }

    private UpstreamServerRegistry.Reservation reserve(UpstreamServerOwner owner, UpstreamFixture.TemplateSpec spec,
            String pin) {
        var mark = pool.registry.beginStart(owner);
        try {
            return ((UpstreamServerRegistry.Claim.Leader) pool.registry.claim(owner, spec.reference(), pin, mark))
                    .reservation();
        } finally {
            pool.registry.endStart(mark);
        }
    }

    private static Process fixtureProcess() throws IOException {
        return new ProcessBuilder("/bin/sh", UpstreamFixture.fixtureServer().toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
    }

    /** What one start did: the process it spawned and how its launch ended. */
    private static final class Start {

        private final AtomicReference<Process> spawned = new AtomicReference<>();
        private final AtomicReference<Throwable> refusal = new AtomicReference<>();
    }

    /**
     * Runs a start as the launcher does: the spawn, and on its return the instance and its registration. The spawn
     * goes on only once the interfering thread has run to its end or waits for the registry monitor.
     */
    private Thread startDuring(Start start, UpstreamServerRegistry.Reservation reservation, UpstreamServerOwner owner,
            UpstreamFixture.TemplateSpec spec, boolean register, CountDownLatch spawnedLatch,
            AtomicReference<Thread> interfering) {
        return Thread.ofPlatform().start(() -> {
            var id = UpstreamServerInstance.newId();
            try {
                var process = pool.registry.launch(reservation, id, pool.termination, () -> {
                    var spawned = fixtureProcess();
                    start.spawned.set(spawned);
                    spawnedLatch.countDown();
                    UpstreamFixture.await("the interfering call ran or waits for the monitor", () -> {
                        var thread = interfering.get();
                        return thread != null && (thread.getState() == Thread.State.BLOCKED
                                || thread.getState() == Thread.State.TERMINATED);
                    });
                    return spawned;
                });
                if (register) {
                    var instance = new UpstreamServerInstance(id, spec.reference(), owner,
                            new UpstreamServerInstance.ProcessBinding(process, pool.termination, null),
                            new UpstreamServerInstance.IdleSettings(pool.clock, null, pool.clock),
                            () -> pool.registry.activeEnded(id), () -> pool.registry.processExited(id));
                    pool.registry.register(instance, reservation);
                }
            } catch (IOException | IllegalStateException e) {
                start.refusal.set(e);
                pool.registry.cancel(reservation, e);
            }
        });
    }

    @Test
    @DisplayName("a slow spawn does not block findActive of another owner")
    void aSlowSpawnDoesNotBlockAnotherOwner() throws Exception {
        var spec = fixtureSpec();
        var pin = UpstreamFixture.digest();
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var other = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var reservation = reserve(owner, spec, pin);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var spawned = new AtomicReference<Process>();
        var spawn = Thread.ofPlatform().start(() -> {
            try {
                spawned.set(pool.registry.launch(reservation, UpstreamServerInstance.newId(), pool.termination, () -> {
                    entered.countDown();
                    UpstreamFixture.await("the slow spawn is released", () -> release.getCount() == 0);
                    return fixtureProcess();
                }));
            } catch (IOException | IllegalStateException _) {
                // the assertions below read what the spawn left
            }
        });
        try {
            var spawning = entered.await(10, TimeUnit.SECONDS);
            var found = CompletableFuture.supplyAsync(() -> pool.registry.findActive(other, spec.reference(), pin));

            assertAll("The registry during a slow spawn",
                    () -> assertTrue(spawning, "the spawn of the first owner is in progress"),
                    () -> assertDoesNotThrow(() -> found.get(5, TimeUnit.SECONDS),
                            "findActive of another owner answers during the spawn"),
                    () -> assertTrue(found.join().isEmpty(), "the other owner has no active instance"));
        } finally {
            release.countDown();
            spawn.join();
            pool.registry.cancel(reservation, null);
            var process = spawned.get();
            if (process != null) {
                process.destroyForcibly();
            }
        }
    }

    @Test
    @DisplayName("regression guard: a stop between the spawn and its binding still ends the process")
    void aStopBetweenSpawnAndBindingEndsTheProcess() throws Exception {
        var spec = fixtureSpec();
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var reservation = reserve(owner, spec, UpstreamFixture.digest());
        var start = new Start();
        var spawnedLatch = new CountDownLatch(1);
        var interfering = new AtomicReference<Thread>();

        var starting = startDuring(start, reservation, owner, spec, false, spawnedLatch, interfering);
        var spawned = spawnedLatch.await(10, TimeUnit.SECONDS);
        interfering.set(Thread.ofPlatform().start(() -> {
            try {
                pool.registry.stopAdmitting();
                pool.registry.terminateRemaining();
            } catch (IOException e) {
                throw new IllegalStateException("the stop failed", e);
            }
        }));
        starting.join();
        interfering.get().join();

        assertAll("The stop during a spawn",
                () -> assertTrue(spawned, "the process was spawned before the stop"),
                () -> assertDoesNotThrow(() -> start.spawned.get().onExit().get(10, TimeUnit.SECONDS),
                        "the process spawned during the stop is ended"),
                () -> assertFalse(start.spawned.get().isAlive(), "no process outlives the stop"));
    }

    @Test
    @DisplayName("regression guard: an owner's end between the spawn and its binding still ends the process")
    void anOwnerEndBetweenSpawnAndBindingEndsTheProcess() throws Exception {
        var spec = fixtureSpec();
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var reservation = reserve(owner, spec, UpstreamFixture.digest());
        var start = new Start();
        var spawnedLatch = new CountDownLatch(1);
        var interfering = new AtomicReference<Thread>();

        var starting = startDuring(start, reservation, owner, spec, true, spawnedLatch, interfering);
        var spawned = spawnedLatch.await(10, TimeUnit.SECONDS);
        interfering.set(Thread.ofPlatform().start(() -> pool.registry.workerEnded(owner.id())));
        starting.join();
        interfering.get().join();

        assertAll("The owner's end during a spawn",
                () -> assertTrue(spawned, "the process was spawned before the owner ended"),
                () -> assertDoesNotThrow(() -> start.spawned.get().onExit().get(10, TimeUnit.SECONDS),
                        "the process spawned during the owner's end is ended"),
                () -> assertFalse(start.spawned.get().isAlive(), "no process outlives its owner"),
                () -> assertInstanceOf(IllegalStateException.class, start.refusal.get(),
                        "the binding refuses the ended start"));
    }

    @Test
    @DisplayName("a start that a stop reaches during its spawn is refused, and nothing of it stays pending")
    void aStartStoppedDuringItsSpawnIsRefused() throws Exception {
        var spec = fixtureSpec();
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var reservation = reserve(owner, spec, UpstreamFixture.digest());
        var start = new Start();
        var spawnedLatch = new CountDownLatch(1);
        var interfering = new AtomicReference<Thread>();

        var starting = startDuring(start, reservation, owner, spec, true, spawnedLatch, interfering);
        var spawned = spawnedLatch.await(10, TimeUnit.SECONDS);
        var stopFailure = new AtomicReference<Exception>();
        interfering.set(Thread.ofPlatform().start(() -> {
            try {
                pool.registry.stopAdmitting();
            } catch (IOException | IllegalStateException e) {
                stopFailure.set(e);
            }
        }));
        starting.join();
        var livesAfterTheStart = start.spawned.get().isAlive();
        interfering.get().join();

        assertAll("The start that a stop reached during its spawn",
                () -> assertTrue(spawned, "the process was spawned before the stop"),
                () -> assertNull(stopFailure.get(), "the stop closes the admission"),
                () -> assertInstanceOf(IllegalStateException.class, start.refusal.get(),
                        "the caller is told that the start ended"),
                () -> assertFalse(livesAfterTheStart, "the process has exited when the start ends"),
                () -> assertTrue(pool.registry.awaitQuiet(pool.clock.instant()),
                        "no reservation and no process stay tracked"));
    }

    @Test
    @DisplayName("the forced end kills and names the bound process of a start that is still pending, once")
    void theForcedEndKillsAPendingStart() throws Exception {
        var reservation = reserve(UpstreamServerOwner.worker(UpstreamFixture.workerId()), fixtureSpec(),
                UpstreamFixture.digest());
        var id = UpstreamServerInstance.newId();
        var process = pool.registry.launch(reservation, id, pool.termination, UpstreamSpawnTest::fixtureProcess);
        try {
            var named = pool.registry.terminateRemaining();
            var exited = process.waitFor(Duration.ofSeconds(10));
            var namedAgain = pool.registry.terminateRemaining();

            assertAll("The forced end of a pending start",
                    () -> assertEquals(List.of(id), named, "the pending start is named by its id"),
                    () -> assertTrue(exited, "the bound process of the start is killed"),
                    () -> assertTrue(namedAgain.isEmpty(), "a process that is gone is not named again"));
        } finally {
            process.destroyForcibly();
            pool.registry.cancel(reservation, null);
        }
    }

    /** Spawns a server with a helper in its group whose owner ends during the spawn. */
    private IllegalStateException spawnEndedByItsOwner(String id, Path pidFile) {
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var reservation = reserve(owner, fixtureSpec(), UpstreamFixture.digest());
        try {
            return assertThrows(IllegalStateException.class,
                    () -> pool.registry.launch(reservation, id, pool.termination, () -> {
                        var process = UpstreamFixture.groupWithHelper(pidFile);
                        UpstreamFixture.await("the helper started", () -> UpstreamFixture.helperStarted(pidFile));
                        pool.registry.workerEnded(owner.id());
                        return process;
                    }), "a start whose owner ended during the spawn is refused");
        } finally {
            pool.registry.cancel(reservation, null);
        }
    }

    @Test
    @DisplayName("a process whose start ended during its spawn is ended with its whole group")
    void anEndedSpawnTakesItsGroupWithIt() throws Exception {
        var pidFile = temp.resolve("helper.pid");

        spawnEndedByItsOwner(UpstreamServerInstance.newId(), pidFile);

        UpstreamFixture.await("the helper ends with its group", () -> !lives(pidFile));
        assertTrue(pool.registry.awaitQuiet(pool.clock.instant()), "nothing of the ended start stays tracked");
    }

    /** The passes that end what an earlier end left over. */
    enum Retry {
        END_IDLE, CLOSE, TERMINATE_REMAINING
    }

    @ParameterizedTest
    @EnumSource(Retry.class)
    @DisplayName("a group whose end failed after its start ended stays tracked, and the next pass ends it")
    void aFailedEndOfASpawnIsTriedAgain(Retry retry) throws Exception {
        var failing = new AtomicBoolean(true);
        var system = ProcessGroupSignals.system();
        pool.termination = new TerminationProtocol(UpstreamFixture.signals((pid, signal) -> {
            if (failing.get() && signal == Signal.SIGKILL) {
                throw new IllegalStateException("the signalling primitive failed");
            }
            return system.signalGroup(pid, signal);
        }));
        var pidFile = temp.resolve("helper.pid");
        var id = UpstreamServerInstance.newId();

        var refusal = spawnEndedByItsOwner(id, pidFile);
        var helperLeft = lives(pidFile);
        var quietWithTheHelper = pool.registry.awaitQuiet(pool.clock.instant());
        failing.set(false);
        switch (retry) {
            case END_IDLE -> pool.registry.endIdle();
            case CLOSE -> pool.registry.close();
            case TERMINATE_REMAINING -> assertEquals(List.of(id), pool.registry.terminateRemaining(),
                    "the forced end names the group it ended");
        }
        UpstreamFixture.await("the helper ends with the next pass", () -> !lives(pidFile));
        UpstreamFixture.await("the group leaves tracking", this::quiet);

        assertAll("The group whose first end failed",
                () -> assertTrue(refusal.getMessage().contains("ended while its process spawned"),
                        "the caller is told that the start ended"),
                () -> assertTrue(helperLeft, "the failed end left the helper alive"),
                () -> assertFalse(quietWithTheHelper, "the pool is not quiet while the group lives"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.UPSTREAM_SERVER_END_FAILED.resolveIdentifierString());
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, "failed start");
    }

    private boolean quiet() {
        try {
            return pool.registry.awaitQuiet(pool.clock.instant());
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static boolean lives(Path pidFile) {
        try {
            return UpstreamFixture.helperLives(pidFile);
        } catch (IOException e) {
            throw new UncheckedIOException("the helper's process id cannot be read", e);
        }
    }

    @Test
    @DisplayName("a process whose end failed leaves tracking by itself when its exit leaves no group behind")
    void aFailedEndWithoutAGroupLeavesTracking() {
        pool.termination = new TerminationProtocol(UpstreamFixture.signals((_, signal) -> {
            if (signal == Signal.SIGKILL) {
                throw new IllegalStateException("the signalling primitive failed");
            }
            return new NoSuchProcess();
        }));
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var reservation = reserve(owner, fixtureSpec(), UpstreamFixture.digest());
        var id = UpstreamServerInstance.newId();

        assertThrows(IllegalStateException.class,
                () -> pool.registry.launch(reservation, id, pool.termination, () -> {
                    pool.registry.workerEnded(owner.id());
                    return fixtureProcess();
                }), "a start whose owner ended during the spawn is refused");
        pool.registry.cancel(reservation, null);

        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, "failed start");
        UpstreamFixture.await("the process leaves tracking with its exit", this::quiet);
    }

    /** A termination protocol whose first {@code SIGKILL}s fail, as many as given; the rest goes to the system. */
    private static TerminationProtocol failingKills(int failures) {
        var left = new AtomicInteger(failures);
        var system = ProcessGroupSignals.system();
        return new TerminationProtocol(UpstreamFixture.signals((pid, signal) -> {
            if (signal == Signal.SIGKILL && left.getAndDecrement() > 0) {
                throw new IllegalStateException("the signalling primitive failed");
            }
            return system.signalGroup(pid, signal);
        }));
    }

    @Test
    @DisplayName("a group whose end failed leaves tracking without a further pass when its last member exits")
    void aLeftOverGroupThatExitsLeavesTracking() throws Exception {
        pool.termination = failingKills(1);
        var pidFile = temp.resolve("helper.pid");

        spawnEndedByItsOwner(UpstreamServerInstance.newId(), pidFile);
        var quietWithTheHelper = quiet();
        UpstreamFixture.helper(pidFile).ifPresent(ProcessHandle::destroyForcibly);

        UpstreamFixture.await("the group leaves tracking with its last member", this::quiet);
        assertFalse(quietWithTheHelper, "the pool is not quiet while the helper lives");
    }

    @Test
    @DisplayName("a spawn that returns after the stop has passed gets the second try of the stop")
    void aSpawnAfterTheStopIsTriedAgain() {
        pool.termination = failingKills(1);
        var pidFile = temp.resolve("helper.pid");
        var reservation = reserve(UpstreamServerOwner.worker(UpstreamFixture.workerId()), fixtureSpec(),
                UpstreamFixture.digest());
        var id = UpstreamServerInstance.newId();

        assertThrows(IllegalStateException.class,
                () -> pool.registry.launch(reservation, id, pool.termination, () -> {
                    var process = UpstreamFixture.groupWithHelper(pidFile);
                    UpstreamFixture.await("the helper started", () -> UpstreamFixture.helperStarted(pidFile));
                    pool.registry.close();
                    return process;
                }), "a start that the stop reached is refused");
        pool.registry.cancel(reservation, null);

        UpstreamFixture.await("the helper ends without a further pass", () -> !lives(pidFile));
        assertTrue(quiet(), "nothing of the start stays tracked");
    }
}
