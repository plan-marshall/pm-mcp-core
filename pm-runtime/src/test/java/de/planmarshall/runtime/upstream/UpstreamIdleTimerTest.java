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
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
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
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.runtime.job.ProcessGroupSignals;
import de.planmarshall.runtime.job.ProcessGroupSignals.Signal;
import de.planmarshall.runtime.job.TerminationProtocol;
import de.planmarshall.runtime.worker.VirtualClock;

/**
 * The idle timeout of a {@code shared} upstream-server instance and the end after a runtime crash (Timeouts § Local
 * MCP Server Idle Timeout; Job Runtime § Local Upstream MCP Servers): the fixed compiled 900 seconds measured on the
 * injected clock and timers, a call resets it, a {@code per_worker} instance has none, closing the runtime's end of
 * stdin ends the fixture server, and the child inherits no descriptor that keeps its stdin open.
 * <p>
 * Contract literals that stay: the fixed {@code 900} seconds, the machine configuration schema path and the property
 * name it must not gain, the fixture path and its MCP method, the signal names, and the descriptor paths of the
 * Linux process table. The template ids, versions, digests, worker ids and clock instants are generated.
 */
@EnableGeneratorController
@Timeout(value = 60, unit = TimeUnit.SECONDS)
@EnabledOnOs({OS.LINUX, OS.MAC})
@DisplayName("Upstream idle timeout and crash end")
class UpstreamIdleTimerTest {

    /**
     * The closed key set of the machine configuration, a schema literal: a key added to the schema fails the test, so
     * a key that sets the idle timeout cannot arrive unseen.
     */
    private static final Set<String> MACHINE_CONFIG_KEYS = Set.of("audit_rotation", "cleanup", "console",
            "credentials", "diagrams", "drain_timeout_seconds", "ecosystems", "escalation_cap_seconds",
            "format_version", "harness_profiles", "harnesses", "language", "lsp_idle_timeout_seconds",
            "lsp_request_timeout_seconds", "lsp_start_timeout_seconds", "max_build_slots", "max_lsp_instances",
            "model_slots", "plan_defaults", "progress_wait_max_seconds", "project_defaults", "providers", "proxy",
            "revision", "sources", "transcribe", "web");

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
            var signal = (Signal) arguments[1];
            seen.add(signal);
            return new ProcessGroupSignals.Delivered();
        }).anyTimes();
        replay(signals);
        pool.termination = new TerminationProtocol(signals, pool.clock, pool.clock::advance);
        return seen;
    }

    private UpstreamFixture.TemplateSpec fixtureSpec(State state) {
        return UpstreamFixture.template(UpstreamFixture.templateId(), UpstreamFixture.version(),
                UpstreamFixture.fixtureArgv(UpstreamFixture.fixtureServer(), "--stdio", "--telemetry=off"), List.of(),
                List.of(), state);
    }

    @Test
    @DisplayName("the idle timeout is the compiled 900 seconds, and the machine configuration has its closed key set")
    void idleTimeoutIsFixed900() throws Exception {
        var schema = Path.of("src/main/resources/de/planmarshall/runtime/config/machine-config.schema.json");
        var properties = JsonDocument.parse(Files.readAllBytes(schema), "machine-config.schema.json")
                .member("properties").orElseThrow().members().keySet();

        assertAll("The compiled idle timeout",
                () -> assertEquals(900L, UpstreamIdleTimer.IDLE_TIMEOUT_SECONDS,
                        "the timeout is the compiled 900 seconds"),
                () -> assertEquals(UpstreamIdleTimer.IDLE_TIMEOUT, Duration.ofSeconds(900),
                        "the duration is derived from the compiled constant"),
                () -> assertEquals(MACHINE_CONFIG_KEYS, properties,
                        "the machine configuration has no further key"));
    }

    @Test
    @DisplayName("the timer expires exactly at 900 seconds and touch resets the deadline")
    void timerExpiresAtDeadlineAndTouchResetsIt() {
        var clock = new VirtualClock(Instant.ofEpochSecond(1_000_000L));
        var expired = new AtomicInteger();
        var timer = new UpstreamIdleTimer(clock, clock, UpstreamIdleTimer.IDLE_TIMEOUT, expired::incrementAndGet);

        timer.start();
        clock.advance(Duration.ofSeconds(500));
        timer.touch();
        clock.advance(Duration.ofSeconds(899));
        var beforeDeadline = expired.get();
        clock.advance(Duration.ofSeconds(1));
        var atDeadline = expired.get();
        timer.cancel();
        clock.advance(Duration.ofSeconds(900));
        var afterCancel = expired.get();

        assertAll("The idle timer deadlines",
                () -> assertEquals(0, beforeDeadline, "the touched timer does not fire early"),
                () -> assertEquals(1, atDeadline, "the timer fires 900 s after the last call"),
                () -> assertEquals(1, afterCancel, "a cancelled timer fires no further time"));
    }

    @Test
    @DisplayName("a call in flight holds the timer, and the 900 seconds run again from the end of the last call")
    void aCallInFlightHoldsTheTimer() {
        var clock = new VirtualClock(Instant.ofEpochSecond(1_000_000L));
        var expired = new AtomicInteger();
        var timer = new UpstreamIdleTimer(clock, clock, UpstreamIdleTimer.IDLE_TIMEOUT, expired::incrementAndGet);

        timer.start();
        var began = timer.callBegan();
        clock.advance(Duration.ofSeconds(2 * UpstreamIdleTimer.IDLE_TIMEOUT_SECONDS));
        var duringTheCall = expired.get();
        timer.callEnded();
        clock.advance(Duration.ofSeconds(899));
        var beforeDeadline = expired.get();
        clock.advance(Duration.ofSeconds(1));
        var atDeadline = expired.get();
        var afterExpiry = timer.callBegan();

        assertAll("The idle timer with a call in flight",
                () -> assertTrue(began, "a running timer takes the call"),
                () -> assertEquals(0, duringTheCall, "the timer does not fire during the call"),
                () -> assertEquals(0, beforeDeadline, "the timer does not fire 899 s after the call"),
                () -> assertEquals(1, atDeadline, "the timer fires 900 s after the call ended"),
                () -> assertFalse(afterExpiry, "an expired timer takes no further call"));
    }

    @Test
    @DisplayName("a shared instance ends after 900 seconds and the next call starts a new instance")
    void sharedInstanceEndsAfterIdleTimeoutAndRestartsNew() throws Exception {
        var worktree = Files.createDirectories(pool.projectRoot.resolve("worktree"));
        var spec = fixtureSpec(State.SHARED);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var pin = UpstreamFixture.pin(catalogue);
        var owner = UpstreamServerOwner.worktree(worktree);
        var signals = recordingSignals();
        var launcher = pool.launcher(catalogue);

        var first = launcher.start(spec.reference(), pin, pool.enrolment, owner);
        pool.started.add(first);
        pool.clock.advance(Duration.ofSeconds(899));
        var before = first.state();
        pool.clock.advance(Duration.ofSeconds(1));
        UpstreamFixture.awaitProcessExit(first);
        var ended = first.state();

        assertAll("The shared idle end",
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, before, "the instance lives before 900 s"),
                () -> assertEquals(UpstreamServerInstance.State.ENDED, ended, "the idle instance ends at 900 s"),
                () -> assertTrue(signals.contains(Signal.SIGTERM), "the group is sent SIGTERM first"),
                () -> assertTrue(signals.contains(Signal.SIGKILL), "the group is sent SIGKILL after the grace"),
                () -> assertTrue(signals.indexOf(Signal.SIGTERM) < signals.indexOf(Signal.SIGKILL),
                        "SIGTERM precedes the SIGKILL escalation"));

        var second = launcher.start(spec.reference(), pin, pool.enrolment, owner);
        pool.started.add(second);

        assertAll("The next call starts a new shared instance",
                () -> assertNotSame(first, second, "the ended instance is not reused"),
                () -> assertNotEquals(first.id(), second.id(), "the new instance carries a new id"),
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, second.state(),
                        "the new instance runs"));
        pool.registry.worktreeRemoved(worktree);
        UpstreamFixture.awaitProcessExit(second);
    }

    @Test
    @DisplayName("a call resets the idle timeout of a shared instance")
    void callResetsIdleTimeout() throws Exception {
        var worktree = Files.createDirectories(pool.projectRoot.resolve("worktree"));
        var spec = fixtureSpec(State.SHARED);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var owner = UpstreamServerOwner.worktree(worktree);
        recordingSignals();

        var instance = pool.start(catalogue, spec, owner);
        pool.clock.advance(Duration.ofSeconds(500));
        UpstreamFixture.request(instance, "fixture/ping");
        pool.clock.advance(Duration.ofSeconds(899));
        var alive = instance.state();
        pool.clock.advance(Duration.ofSeconds(1));
        UpstreamFixture.awaitProcessExit(instance);
        var ended = instance.state();

        assertAll("The reset idle timeout",
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, alive,
                        "the instance lives 899 s after the call"),
                () -> assertEquals(UpstreamServerInstance.State.ENDED, ended, "the instance ends 900 s after the call"));
    }

    @Test
    @DisplayName("a per_worker instance has no idle timeout and is not ended by silence")
    void perWorkerInstanceHasNoIdleTimeout() throws Exception {
        var spec = fixtureSpec(State.PER_WORKER);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        recordingSignals();

        var instance = pool.start(catalogue, spec, owner);
        pool.clock.advance(Duration.ofSeconds(3 * UpstreamIdleTimer.IDLE_TIMEOUT_SECONDS));
        var alive = instance.state();

        assertEquals(UpstreamServerInstance.State.RUNNING, alive, "a silent per_worker instance stays alive");
        pool.registry.workerEnded(owner.id());
        UpstreamFixture.awaitProcessExit(instance);
    }

    @Test
    @DisplayName("after a runtime crash the child ends when its stdin closes without any signal")
    void closingStdinEndsInstanceWithoutSignal() throws Exception {
        var spec = fixtureSpec(State.PER_WORKER);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        ProcessGroupSignals signals = createMock(ProcessGroupSignals.class);
        expect(signals.signalGroup(anyLong(), anyObject(Signal.class)))
                .andReturn(new ProcessGroupSignals.NoSuchProcess()).once();
        replay(signals);
        pool.termination = new TerminationProtocol(signals, pool.clock, pool.clock::advance);

        var instance = pool.start(catalogue, spec, owner);
        instance.stdin().close();
        UpstreamFixture.awaitProcessExit(instance);

        assertAll("The crash on stdin close",
                () -> assertEquals(UpstreamServerInstance.State.ENDED, instance.state(),
                        "the fixture server exits on stdin end"),
                () -> verify(signals));
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    @DisplayName("launchPiped gives the child one pipe as stdin: its end of input is the runtime's alone to give")
    void childHasOneDescriptorForItsStdinPipe() throws Exception {
        var spec = fixtureSpec(State.PER_WORKER);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());

        var instance = pool.start(catalogue, spec, owner);
        var descriptors = UpstreamFixture.descriptors(instance.pid());
        var stdin = descriptors.get("0");
        var handles = descriptors.values().stream().filter(target -> target.equals(stdin)).count();

        assertAll("The child's standard input descriptors",
                () -> assertTrue(stdin != null && stdin.startsWith("pipe:["),
                        "file descriptor 0 is a pipe read end"),
                () -> assertEquals(1L, handles, "exactly one descriptor keeps the stdin pipe"),
                () -> assertTrue(descriptors.size() >= 3, "the child holds at least its three standard streams"));
        pool.registry.workerEnded(owner.id());
        UpstreamFixture.awaitProcessExit(instance);
    }
}
