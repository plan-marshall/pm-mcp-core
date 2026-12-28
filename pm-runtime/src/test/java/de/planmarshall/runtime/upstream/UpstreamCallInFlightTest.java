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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.catalogue.ServerTemplate.State;
import de.planmarshall.runtime.job.ProcessGroupSignals.Delivered;
import de.planmarshall.runtime.job.ProcessGroupSignals.NoSuchProcess;
import de.planmarshall.runtime.job.ProcessGroupSignals.Refused;
import de.planmarshall.runtime.job.ProcessGroupSignals.Signal;
import de.planmarshall.runtime.job.TerminationProtocol;
import de.planmarshall.runtime.log.RuntimeLogMessages;
import de.planmarshall.runtime.worker.WorkerTimers;

/**
 * The idle clock of a {@code shared} upstream-server instance and its calls in flight (Timeouts § Local MCP Server
 * Idle Timeout; ADR runtime-upstream/005): a call that is open across the idle timeout is not ended, the timeout runs
 * again from the end of the last call, the expiry ends the instance off the timer thread, and an owner that ends
 * during the grace period of an idle end joins that end.
 * <p>
 * Contract literals that stay: the fixed {@code 900} seconds and the instants around it, the signal names, the fixture
 * MCP script with its {@code /bin/sh} shell and argument, and the {@code 50} millisecond timeout of the one test that
 * runs on the production timers. The template ids, versions and worker ids are generated; the directory name {@code worktree} is a fixture literal.
 */
@EnableGeneratorController
@EnableTestLogger
@Timeout(value = 60, unit = TimeUnit.SECONDS)
@EnabledOnOs({OS.LINUX, OS.MAC})
@DisplayName("Upstream calls in flight and the idle end")
class UpstreamCallInFlightTest {

    @TempDir
    Path temp;

    private UpstreamFixture.Pool pool;

    @BeforeEach
    void setUp() throws IOException {
        pool = new UpstreamFixture.Pool(temp);
        pool.termination = new TerminationProtocol(UpstreamFixture.signals((_, _) -> new NoSuchProcess()), pool.clock,
                pool.clock::advance);
    }

    @AfterEach
    void tearDown() {
        if (pool != null) {
            pool.close();
        }
    }

    private static UpstreamFixture.TemplateSpec fixtureSpec(State state) {
        return UpstreamFixture.template(UpstreamFixture.templateId(), UpstreamFixture.version(),
                UpstreamFixture.fixtureArgv(UpstreamFixture.fixtureServer(), "--stdio"), List.of(), List.of(), state);
    }

    private UpstreamServerInstance shared(UpstreamServerOwner owner) throws IOException {
        var spec = fixtureSpec(State.SHARED);
        return pool.start(UpstreamFixture.catalogue(pool.base, spec), spec, owner);
    }

    private UpstreamServerOwner worktreeOwner() throws IOException {
        return UpstreamServerOwner.worktree(Files.createDirectories(pool.projectRoot.resolve("worktree")));
    }

    @Test
    @DisplayName("a call in flight across the 900 seconds is not ended, and the timeout runs from the call's end")
    void aLongCallAcrossTheTimeoutSurvives() throws Exception {
        var instance = shared(worktreeOwner());
        UpstreamServerInstance.State during;
        boolean timerRunsDuring;

        try (var _ = instance.beginCall()) {
            pool.clock.advance(UpstreamIdleTimer.IDLE_TIMEOUT.plusSeconds(1));
            during = instance.state();
            // the expiry stops the timer on the clock's thread, before the end has a thread of its own
            timerRunsDuring = instance.idleTimerRuns();
        }
        pool.clock.advance(Duration.ofSeconds(899));
        var afterTheCall = instance.state();
        var timerRunsAfterTheCall = instance.idleTimerRuns();
        pool.clock.advance(Duration.ofSeconds(1));
        UpstreamFixture.awaitProcessExit(instance);

        assertAll("The call across the idle timeout",
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, during, "the call in flight is not ended"),
                () -> assertTrue(timerRunsDuring, "no timeout expires while the call is in flight"),
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, afterTheCall,
                        "the instance lives 899 s after the call ended"),
                () -> assertTrue(timerRunsAfterTheCall, "no timeout expires 899 s after the call ended"),
                () -> assertEquals(UpstreamServerInstance.State.ENDED, instance.state(),
                        "the instance ends 900 s after the call ended"));
    }

    @Test
    @DisplayName("matched control: a call that ended before the 900 seconds holds nothing, the instance ends")
    void anEndedCallHoldsNothing() throws Exception {
        var instance = shared(worktreeOwner());

        var call = instance.beginCall();
        call.close();
        call.close();
        pool.clock.advance(UpstreamIdleTimer.IDLE_TIMEOUT);
        UpstreamFixture.awaitProcessExit(instance);

        assertEquals(UpstreamServerInstance.State.ENDED, instance.state(), "the silent instance ends at 900 s");
    }

    @Test
    @DisplayName("two calls overlap: the instance lives until the last one ended, a call closed twice counts once")
    void overlappingCallsHoldUntilTheLastEnds() throws Exception {
        var instance = shared(worktreeOwner());

        var first = instance.beginCall();
        var second = instance.beginCall();
        first.close();
        first.close();
        pool.clock.advance(UpstreamIdleTimer.IDLE_TIMEOUT.plusSeconds(1));
        var timerRunsWithOneCallLeft = instance.idleTimerRuns();
        second.close();
        pool.clock.advance(UpstreamIdleTimer.IDLE_TIMEOUT);
        UpstreamFixture.awaitProcessExit(instance);

        assertAll("The overlapping calls",
                () -> assertTrue(timerRunsWithOneCallLeft, "the call still in flight holds the instance"),
                () -> assertEquals(UpstreamServerInstance.State.ENDED, instance.state(),
                        "the instance ends 900 s after the last call"));
    }

    @Test
    @DisplayName("a call is refused on an ended instance, and a per_worker instance takes a call without a timer")
    void aCallNeedsARunningInstance() throws Exception {
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var spec = fixtureSpec(State.PER_WORKER);
        var instance = pool.start(UpstreamFixture.catalogue(pool.base, spec), spec, owner);

        assertDoesNotThrow(() -> instance.beginCall().close(), "a per_worker instance takes a call");
        pool.registry.workerEnded(owner.id());

        assertThrows(IllegalStateException.class, instance::beginCall, "an ended instance takes no call");
    }

    @Test
    @DisplayName("the expiry ends the instance off the timer thread: a second timer action runs during the end")
    void theExpiryDoesNotBlockASecondTimerAction() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var termination = new TerminationProtocol(UpstreamFixture.signals((_, _) -> {
            entered.countDown();
            UpstreamFixture.await("the idle end is released", () -> release.getCount() == 0);
            return new NoSuchProcess();
        }));
        var spec = fixtureSpec(State.SHARED);
        var process = new ProcessBuilder("/bin/sh", UpstreamFixture.fixtureServer().toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        var timers = WorkerTimers.system(InstantSource.system());
        // Contract: 50 ms is the idle timeout of this test alone, on the production timers and the system clock
        var instance = new UpstreamServerInstance(UpstreamServerInstance.newId(), spec.reference(), worktreeOwner(),
                new UpstreamServerInstance.ProcessBinding(process, termination, null),
                new UpstreamServerInstance.IdleSettings(InstantSource.system(), Duration.ofMillis(50), timers), () -> {
                }, () -> {
                });
        var second = new CountDownLatch(1);
        try {
            instance.markRunning();
            var endBegan = entered.await(10, TimeUnit.SECONDS);
            timers.schedule(Instant.now(), second::countDown);
            var secondRan = second.await(5, TimeUnit.SECONDS);

            assertAll("The timer thread during an idle end",
                    () -> assertTrue(endBegan, "the idle end reached the signal primitive"),
                    () -> assertTrue(secondRan, "a second timer action runs during the end"));
        } finally {
            release.countDown();
            timers.close();
            process.destroyForcibly();
        }
    }

    @Test
    @DisplayName("an owner that ends during the grace period of an idle end joins that end: one SIGTERM, no refusal")
    void anOwnerEndDuringTheIdleGraceJoinsTheEnd() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var sigterms = new AtomicInteger();
        pool.termination = new TerminationProtocol(UpstreamFixture.signals((_, signal) -> {
            if (signal == Signal.SIGTERM) {
                sigterms.incrementAndGet();
                return new Delivered();
            }
            entered.countDown();
            UpstreamFixture.await("the grace period is released", () -> release.getCount() == 0);
            return new NoSuchProcess();
        }), pool.clock, pool.clock::advance);
        var owner = worktreeOwner();
        var instance = shared(owner);

        int endedByOwner;
        boolean inGrace;
        boolean inProgress;
        try {
            pool.clock.advance(UpstreamIdleTimer.IDLE_TIMEOUT);
            inGrace = entered.await(10, TimeUnit.SECONDS);
            endedByOwner = pool.registry.ownerEnded(owner);
            inProgress = instance.endInProgress();
        } finally {
            release.countDown();
        }
        UpstreamFixture.awaitProcessExit(instance);

        assertAll("The owner end during the idle end",
                () -> assertTrue(inGrace, "the idle end reached its grace period"),
                () -> assertEquals(0, endedByOwner, "the owner end ends no instance a second time"),
                () -> assertTrue(inProgress, "the idle end is still in progress at the owner end"),
                () -> assertEquals(UpstreamServerInstance.State.ENDED, instance.state(),
                        "the instance ends with the idle end"),
                () -> assertEquals(1, sigterms.get(), "the group is sent SIGTERM once"));
        LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.UPSTREAM_SERVER_OUTLIVES_OWNER.resolveIdentifierString());
    }

    @Test
    @DisplayName("an idle end that arrives after the timer was started anew ends nothing, one of an expired timer does")
    void aStaleIdleEndEndsNothing() throws Exception {
        var refusing = new AtomicBoolean(true);
        var signalled = new AtomicInteger();
        pool.termination = new TerminationProtocol(UpstreamFixture.signals((_, _) -> {
            signalled.incrementAndGet();
            // Contract: 1 is the errno EPERM of a refused signal
            return refusing.get() ? new Refused(1) : new NoSuchProcess();
        }), pool.clock, pool.clock::advance);
        var owner = worktreeOwner();
        var instance = shared(owner);
        // the end another caller began is refused: it starts the timer anew, and the next call is admitted
        pool.registry.ownerEnded(owner);
        refusing.set(false);
        signalled.set(0);
        int sentByTheStaleEnd;
        UpstreamServerInstance.State afterTheStaleEnd;

        try (var _ = instance.beginCall()) {
            instance.endAfterIdleTimeout();
            sentByTheStaleEnd = signalled.get();
            afterTheStaleEnd = instance.state();
        }
        pool.clock.advance(UpstreamIdleTimer.IDLE_TIMEOUT);
        UpstreamFixture.awaitProcessExit(instance);

        assertAll("The idle end that arrives late",
                () -> assertEquals(0, sentByTheStaleEnd, "the stale idle end sends no signal"),
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, afterTheStaleEnd,
                        "the call admitted since is not cut off"),
                () -> assertEquals(UpstreamServerInstance.State.ENDED, instance.state(),
                        "the next idle timeout ends the instance"));
    }
}
