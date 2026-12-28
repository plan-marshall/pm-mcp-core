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
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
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

/**
 * The spawn of an upstream server outside the registry monitor (Job Runtime § Local Upstream MCP Servers; ADR
 * runtime-upstream/006): a slow spawn does not hold the registry for another owner, and a stop or an owner's end that
 * arrives between the spawn and its binding still ends the spawned process.
 * <p>
 * Contract literals that stay: the fixture MCP script with its {@code /bin/sh} shell and argument, and the bounds of
 * the waits. The template ids, versions, digests and worker ids are generated.
 */
@EnableGeneratorController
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
            } catch (IOException e) {
                throw new IllegalStateException("the stop failed", e);
            }
            pool.registry.terminateRemaining();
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
        interfering.get().join();

        assertAll("The start that a stop reached during its spawn",
                () -> assertTrue(spawned, "the process was spawned before the stop"),
                () -> assertNull(stopFailure.get(), "the stop closes the admission"),
                () -> assertInstanceOf(IllegalStateException.class, start.refusal.get(),
                        "the caller is told that the start ended"),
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
}
