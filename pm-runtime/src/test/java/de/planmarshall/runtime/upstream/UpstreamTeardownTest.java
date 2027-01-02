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

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiFunction;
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
import de.planmarshall.runtime.job.FakePmExec;
import de.planmarshall.runtime.job.ProcessGroupSignals;
import de.planmarshall.runtime.job.ProcessGroupSignals.Delivered;
import de.planmarshall.runtime.job.ProcessGroupSignals.NoSuchProcess;
import de.planmarshall.runtime.job.ProcessGroupSignals.Refused;
import de.planmarshall.runtime.job.ProcessGroupSignals.Signal;
import de.planmarshall.runtime.job.TerminationProtocol;
import de.planmarshall.runtime.job.WorkerEgressProxy;
import de.planmarshall.runtime.log.RuntimeLogMessages;
import de.planmarshall.runtime.start.IncompleteTerminationException;
import de.planmarshall.runtime.worker.WorkerTimers;

/**
 * The teardown paths of the upstream pool (Job Runtime § Local Upstream MCP Servers; ADR runtime-upstream/008): a
 * refused signal after the leader exited closes the streams and the egress proxy and is said in a record, the forced
 * end signals no group that is gone, every pass over the instances goes on after an end that failed, and a launch that
 * fails after its spawn ends the whole process group. Each path has its matched control.
 * <p>
 * Contract literals that stay: the signal names, the errno {@code 1} ({@code EPERM}) of a refused signal, the fixture
 * MCP script with its argument and methods, the sleep tool and its {@code 60} seconds, the
 * variable name {@code HTTPS_PROXY} and the file name of the helper's process id. The template ids, versions, worker
 * ids are generated; the directory name {@code worktree} below the generated project root is a fixture literal.
 */
@EnableGeneratorController
@EnableTestLogger
@Timeout(value = 60, unit = TimeUnit.SECONDS)
@EnabledOnOs({OS.LINUX, OS.MAC})
@DisplayName("Upstream server teardown")
class UpstreamTeardownTest {

    private static final String GROUP_OUTLIVES_LEADER =
            RuntimeLogMessages.WARN.UPSTREAM_SERVER_GROUP_OUTLIVES_LEADER.resolveIdentifierString();

    private static final String END_FAILED = RuntimeLogMessages.WARN.UPSTREAM_SERVER_END_FAILED.resolveIdentifierString();

    /** The passes of the registry over its instances. */
    enum Pass {
        OWNER_ENDED, END_IDLE, CLOSE, TERMINATE_REMAINING
    }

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

    private static UpstreamFixture.TemplateSpec fixtureSpec(State state, List<String> env) {
        return UpstreamFixture.template(UpstreamFixture.templateId(), UpstreamFixture.version(),
                UpstreamFixture.fixtureArgv(UpstreamFixture.fixtureServer(), "--stdio"), env, List.of(), state);
    }

    private void scripted(BiFunction<Long, Signal, ProcessGroupSignals.Answer> script) {
        pool.termination = new TerminationProtocol(UpstreamFixture.signals(script), pool.clock, pool.clock::advance);
    }

    private static Process fixtureProcess() throws IOException {
        return new ProcessBuilder("/bin/sh", UpstreamFixture.fixtureServer().toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
    }

    private WorkerEgressProxy proxy(String instanceId) throws IOException {
        return WorkerEgressProxy.startForBuild(instanceId, List.of(), _ -> {
        }, pool.audit, false, _ -> {
        });
    }

    /** An instance over a process nobody watches, so only the call under test handles its exit. */
    private UpstreamServerInstance unwatched(String id, Process process, WorkerEgressProxy proxy) {
        var spec = fixtureSpec(State.PER_WORKER, List.of());
        var instance = new UpstreamServerInstance(id, spec.reference(),
                UpstreamServerOwner.worker(UpstreamFixture.workerId()),
                new UpstreamServerInstance.ProcessBinding(process, pool.termination, proxy),
                new UpstreamServerInstance.IdleSettings(pool.clock, null, pool.clock), () -> {
                }, () -> {
                });
        instance.markRunning();
        return instance;
    }

    private static void exit(Process process) throws Exception {
        process.destroyForcibly();
        process.onExit().get(10, TimeUnit.SECONDS);
    }

    /** Lets the fixture server exit by itself at the end of its input, so the runtime's ends of its pipes stay open. */
    private static void exitByItself(Process process) throws Exception {
        process.getOutputStream().close();
        process.onExit().get(10, TimeUnit.SECONDS);
    }

    @Test
    @DisplayName("a refused signal after the leader exited closes the streams and the egress proxy and is named")
    void refusedSignalAfterLeaderExitClosesStreamsAndProxy() throws Exception {
        var groupLives = new AtomicBoolean(true);
        scripted((_, signal) -> {
            if (!groupLives.get()) {
                return new NoSuchProcess();
            }
            return signal == Signal.PROBE ? new Delivered() : new Refused(1);
        });
        var id = UpstreamServerInstance.newId();
        var process = fixtureProcess();
        try (var proxy = proxy(id)) {
            var instance = unwatched(id, process, proxy);
            exitByItself(process);

            var ended = instance.end();

            assertAll("The refused end of an exited leader",
                    () -> assertFalse(ended, "the refused end does not settle the instance"),
                    () -> assertFalse(instance.settled(), "the instance stays for the drain to end"),
                    () -> assertEquals(UpstreamServerInstance.State.ENDED, instance.state(),
                            "the instance of the exited leader is ended"),
                    () -> assertThrows(IOException.class, () -> instance.stdout().read(),
                            "the stream from the server is closed"),
                    () -> assertFalse(UpstreamFixture.accepts(proxy.port()), "the egress proxy is closed"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, GROUP_OUTLIVES_LEADER);
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, id);
        } finally {
            groupLives.set(false);
        }
    }

    @Test
    @DisplayName("matched control: a refused signal with a live leader keeps the streams and the proxy open")
    void refusedSignalWithLiveLeaderKeepsStreamsAndProxy() throws Exception {
        scripted((_, signal) -> signal == Signal.PROBE ? new Delivered() : new Refused(1));
        var id = UpstreamServerInstance.newId();
        var process = fixtureProcess();
        try (var proxy = proxy(id)) {
            var instance = unwatched(id, process, proxy);

            var ended = instance.end();
            var pong = UpstreamFixture.request(instance, "fixture/ping");

            assertAll("The refused end of a live leader",
                    () -> assertFalse(ended, "the refused end does not end the instance"),
                    () -> assertEquals(UpstreamServerInstance.State.RUNNING, instance.state(),
                            "the instance of the live leader runs on"),
                    () -> assertTrue(pong.member("result").isPresent(), "a call still travels over the streams"),
                    () -> assertTrue(UpstreamFixture.accepts(proxy.port()), "the egress proxy stays open"));
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, GROUP_OUTLIVES_LEADER);
        } finally {
            exit(process);
        }
    }

    @Test
    @DisplayName("the forced end sends no SIGKILL to a group that is gone after its leader exited")
    void forceKillSignalsNoGroupThatIsGone() throws Exception {
        var seen = new CopyOnWriteArrayList<Signal>();
        scripted((_, signal) -> {
            seen.add(signal);
            return new NoSuchProcess();
        });
        var id = UpstreamServerInstance.newId();
        var process = fixtureProcess();
        var instance = unwatched(id, process, null);
        exit(process);

        instance.forceKill();

        assertAll("The forced end of a group that is gone",
                () -> assertFalse(seen.contains(Signal.SIGKILL), "no SIGKILL goes to a group that is gone"),
                () -> assertTrue(seen.contains(Signal.PROBE), "the group is probed before it is signalled"),
                () -> assertTrue(instance.settled(), "the forced end settles the instance"));
    }

    @Test
    @DisplayName("matched control: the forced end sends SIGKILL to a group that still lives after its leader exited")
    void forceKillSignalsAGroupThatLives() throws Exception {
        var seen = new CopyOnWriteArrayList<Signal>();
        scripted((_, signal) -> {
            seen.add(signal);
            return signal == Signal.SIGTERM ? new NoSuchProcess() : new Delivered();
        });
        var id = UpstreamServerInstance.newId();
        var process = fixtureProcess();
        var instance = unwatched(id, process, null);
        exit(process);

        instance.forceKill();

        assertAll("The forced end of a group that lives",
                () -> assertEquals(1L, seen.stream().filter(Signal.SIGKILL::equals).count(),
                        "the living group is sent SIGKILL once"),
                () -> assertTrue(instance.settled(), "the forced end settles the instance"));
    }

    @Test
    @DisplayName("an idle end that fails is reported, and the instance stays for the next idle timeout")
    void aFailedIdleEndIsReportedAndTriedAgain() throws Exception {
        var failing = new AtomicLong(-1);
        scripted((pid, _) -> {
            if (pid == failing.get()) {
                throw new IllegalStateException("the signalling primitive failed");
            }
            return new NoSuchProcess();
        });
        var worktree = Files.createDirectories(pool.projectRoot.resolve("worktree"));
        var spec = fixtureSpec(State.SHARED, List.of());
        var instance = pool.start(UpstreamFixture.catalogue(pool.base, spec), spec,
                UpstreamServerOwner.worktree(worktree));
        failing.set(instance.pid());

        pool.clock.advance(UpstreamIdleTimer.IDLE_TIMEOUT);
        UpstreamFixture.await("the failed idle end is reported",
                () -> !TestLoggerFactory.getTestHandler().resolveLogMessagesContaining(TestLogLevel.WARN, END_FAILED)
                        .isEmpty());
        var afterTheFailure = instance.state();
        failing.set(-1);
        pool.clock.advance(UpstreamIdleTimer.IDLE_TIMEOUT);
        UpstreamFixture.awaitProcessExit(instance);

        assertAll("The idle end that failed once",
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, afterTheFailure,
                        "the failed idle end leaves the instance running"),
                () -> assertEquals(UpstreamServerInstance.State.ENDED, instance.state(),
                        "the next idle timeout ends the instance"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, END_FAILED);
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, "idle timeout");
    }

    private void run(Pass pass, UpstreamServerOwner owner) throws IOException {
        switch (pass) {
            case OWNER_ENDED -> pool.registry.ownerEnded(owner);
            case END_IDLE -> pool.registry.endIdle();
            case CLOSE -> pool.registry.close();
            case TERMINATE_REMAINING -> pool.registry.terminateRemaining();
        }
    }

    private UpstreamServerInstance startFor(UpstreamServerOwner owner) throws IOException {
        var spec = fixtureSpec(State.PER_WORKER, List.of());
        return pool.start(UpstreamFixture.catalogue(pool.base, spec), spec, owner);
    }

    @ParameterizedTest
    @EnumSource(value = Pass.class, mode = EnumSource.Mode.EXCLUDE, names = "TERMINATE_REMAINING")
    @DisplayName("a pass goes on after an instance whose end failed and reports the failure")
    void aPassGoesOnAfterAFailedEnd(Pass pass) throws Exception {
        var failing = new AtomicLong(-1);
        scripted((pid, signal) -> {
            if (pid == failing.get() && signal != Signal.PROBE) {
                throw new IllegalStateException("the signalling primitive failed");
            }
            return new NoSuchProcess();
        });
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var first = startFor(owner);
        var second = startFor(owner);
        failing.set(first.pid());
        try {
            run(pass, owner);
            UpstreamFixture.awaitProcessExit(second);

            assertAll("The pass after a failed end",
                    () -> assertEquals(UpstreamServerInstance.State.ENDED, second.state(),
                            "the instance after the failed one is ended"),
                    () -> assertFalse(first.endInProgress(), "the failed end is no end in progress"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, END_FAILED);
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, first.id());
        } finally {
            failing.set(-1);
            first.stdin().close();
        }
    }

    @ParameterizedTest
    @EnumSource(Pass.class)
    @DisplayName("matched control: a pass without a failing end ends every instance and reports no failure")
    void aPassWithoutAFailureEndsEveryInstance(Pass pass) throws Exception {
        scripted((_, _) -> new NoSuchProcess());
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var first = startFor(owner);
        var second = startFor(owner);

        run(pass, owner);
        UpstreamFixture.awaitProcessExit(first);
        UpstreamFixture.awaitProcessExit(second);

        assertAll("The pass without a failure",
                () -> assertEquals(UpstreamServerInstance.State.ENDED, first.state(), "the first instance is ended"),
                () -> assertEquals(UpstreamServerInstance.State.ENDED, second.state(),
                        "the second instance is ended"));
        LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, END_FAILED);
    }

    @Test
    @DisplayName("a server that exited while its group lives on and refuses the signal is named once, its proxy closed")
    void anExitedLeaderWhoseGroupRefusesTheSignalIsNamed() throws Exception {
        scripted((_, signal) -> signal == Signal.PROBE ? new Delivered() : new Refused(1));
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var spec = fixtureSpec(State.PER_WORKER, List.of("HTTPS_PROXY"));
        var instance = pool.start(UpstreamFixture.catalogue(pool.base, spec), spec, owner);
        var port = URI.create(UpstreamFixture.environment(UpstreamFixture.request(instance, "fixture/env"))
                .get("HTTPS_PROXY")).getPort();

        instance.stdin().close();
        UpstreamFixture.await("the egress proxy of the exited server closes", () -> !UpstreamFixture.accepts(port));
        pool.registry.workerEnded(owner.id());

        assertAll("The exited leader of a living group",
                () -> assertEquals(UpstreamServerInstance.State.ENDED, instance.state(),
                        "the instance of the exited leader is ended"),
                () -> assertFalse(instance.settled(), "the instance stays tracked for the drain"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, GROUP_OUTLIVES_LEADER);
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                "'" + instance.id() + "' of template '" + spec.reference().text() + "' exited");
        LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.UPSTREAM_SERVER_OUTLIVES_OWNER.resolveIdentifierString());
    }

    @Test
    @DisplayName("a fault while the group of an exited server is ended is reported, and its proxy is closed")
    void aFaultAtTheEndOfAnExitedLeadersGroupIsReported() throws Exception {
        scripted((_, _) -> {
            throw new IllegalStateException("the signalling primitive failed");
        });
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var spec = fixtureSpec(State.PER_WORKER, List.of("HTTPS_PROXY"));
        var instance = pool.start(UpstreamFixture.catalogue(pool.base, spec), spec, owner);
        var port = URI.create(UpstreamFixture.environment(UpstreamFixture.request(instance, "fixture/env"))
                .get("HTTPS_PROXY")).getPort();

        instance.stdin().close();
        UpstreamFixture.await("the egress proxy of the exited server closes", () -> !UpstreamFixture.accepts(port));

        assertAll("The exited leader whose group could not be probed",
                () -> assertFalse(instance.endInProgress(), "the failed end is no end in progress"),
                () -> assertFalse(instance.settled(), "the instance stays tracked for the drain"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, END_FAILED);
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, "process exit");
    }

    @Test
    @DisplayName("matched control: a server that exited with its whole group ends without that record")
    void anExitedLeaderWithoutAGroupEndsQuietly() throws Exception {
        scripted((_, _) -> new NoSuchProcess());
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var spec = fixtureSpec(State.PER_WORKER, List.of());
        var instance = pool.start(UpstreamFixture.catalogue(pool.base, spec), spec, owner);

        instance.stdin().close();
        UpstreamFixture.awaitProcessExit(instance);

        assertTrue(instance.settled(), "the exited server is settled without a signal");
        LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, GROUP_OUTLIVES_LEADER);
    }

    private UpstreamFixture.TemplateSpec helperSpec(Path pidFile) {
        var sleep = FakePmExec.tool("sleep").toString();
        return UpstreamFixture.template(UpstreamFixture.templateId(), UpstreamFixture.version(),
                List.of("/bin/sh", "-c", sleep + " 60 & echo $! > '" + pidFile + "'; wait"), List.of(), List.of(),
                State.SHARED);
    }

    private static long helper(Path pidFile) throws IOException {
        return Long.parseLong(Files.readString(pidFile, StandardCharsets.UTF_8).strip());
    }

    @Test
    @DisplayName("a launch that fails after its spawn ends the whole process group, not only the leader")
    void aFailedLaunchEndsTheWholeGroup() throws Exception {
        var worktree = Files.createDirectories(pool.projectRoot.resolve("worktree"));
        var pidFile = temp.resolve("helper.pid");
        var spec = helperSpec(pidFile);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var pin = UpstreamFixture.pin(catalogue);
        var reference = spec.reference();
        var owner = UpstreamServerOwner.worktree(worktree);
        WorkerTimers closedTimers = createMock(WorkerTimers.class);
        expect(closedTimers.schedule(anyObject(Instant.class), anyObject(Runnable.class))).andAnswer(() -> {
            UpstreamFixture.await("the helper of the server started", () -> UpstreamFixture.helperStarted(pidFile));
            throw new RejectedExecutionException("the timers are closed");
        }).anyTimes();
        replay(closedTimers);
        var launcher = new UpstreamServerLauncher(pool.launcher, pool.confinement, pool.environment, pool.registry,
                pool.termination, pool.clock, closedTimers, pool.audit, _ -> catalogue,
                UpstreamFixture.Pool.untold());

        assertThrows(RejectedExecutionException.class, () -> launcher.start(reference, pin, pool.enrolment, owner),
                "the launch fails after its spawn");
        var exit = ProcessHandle.of(helper(pidFile)).map(ProcessHandle::onExit);

        assertDoesNotThrow(() -> {
            if (exit.isPresent()) {
                exit.get().get(10, TimeUnit.SECONDS);
            }
        }, "the helper ends with the group of the failed launch");
    }

    @Test
    @DisplayName("matched control: a launch that succeeds leaves the helper of its group alive until the owner ends")
    void aSuccessfulLaunchKeepsItsGroup() throws Exception {
        var worktree = Files.createDirectories(pool.projectRoot.resolve("worktree"));
        var pidFile = temp.resolve("helper.pid");
        var spec = helperSpec(pidFile);
        var owner = UpstreamServerOwner.worktree(worktree);

        var instance = pool.start(UpstreamFixture.catalogue(pool.base, spec), spec, owner);
        UpstreamFixture.await("the helper of the server started", () -> UpstreamFixture.helperStarted(pidFile));
        var helper = ProcessHandle.of(helper(pidFile)).orElseThrow();
        var aliveWithItsServer = helper.isAlive();
        pool.registry.worktreeRemoved(worktree);
        helper.onExit().get(10, TimeUnit.SECONDS);

        assertAll("The group of a successful launch",
                () -> assertTrue(aliveWithItsServer, "the helper lives while its server runs"),
                () -> assertEquals(UpstreamServerInstance.State.ENDED, instance.state(),
                        "the server ends with its worktree"));
    }

    @Test
    @DisplayName("the forced end goes on after an instance whose end failed and names it apart from what it ended")
    void theForcedEndSeparatesWhatItCouldNotEnd() throws Exception {
        var failing = new AtomicLong(-1);
        failingFor(failing);
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var first = startFor(owner);
        var second = startFor(owner);
        failing.set(first.pid());

        var incomplete = assertThrows(IncompleteTerminationException.class, pool.registry::terminateRemaining,
                "a forced end that failed is a failure of the drain");
        failing.set(-1);
        UpstreamFixture.awaitProcessExit(second);

        assertAll("The forced end with a failure",
                () -> assertEquals(List.of(second.id()), incomplete.terminated(), "the ended instance alone is named ended"),
                () -> assertTrue(incomplete.getMessage().contains(first.id()), "the message names the failed one"),
                () -> assertEquals(UpstreamServerInstance.State.ENDED, second.state(),
                        "the instance after the failed one is ended"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, END_FAILED);
    }

    /** Lets every signal to the process of that id fail with a fault; the others find no process. */
    private void failingFor(AtomicLong failing) {
        scripted((pid, signal) -> {
            if (pid == failing.get() && signal != Signal.PROBE) {
                throw new IllegalStateException("the signalling primitive failed");
            }
            return new NoSuchProcess();
        });
    }

    private UpstreamServerOwner worktreeOwner() throws IOException {
        return UpstreamServerOwner.worktree(Files.createDirectories(pool.projectRoot.resolve("worktree")));
    }

    @Test
    @DisplayName("a server whose end failed at its worktree's removal runs on and is given to no later start")
    void aFailedOwnerEndRetiresTheServer() throws Exception {
        var failing = new AtomicLong(-1);
        failingFor(failing);
        var owner = worktreeOwner();
        var spec = fixtureSpec(State.SHARED, List.of());
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var first = pool.start(catalogue, spec, owner);
        failing.set(first.pid());

        pool.registry.ownerEnded(owner);
        var state = first.state();
        var active = pool.registry.findActive(owner, spec.reference(), UpstreamFixture.pin(catalogue));
        failing.set(-1);
        var second = pool.start(catalogue, spec, owner);
        var third = pool.start(catalogue, spec, owner);

        assertAll("The start after a failed owner end",
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, state, "the failed end leaves the server running"),
                () -> assertTrue(active.isEmpty(), "the server of the removed worktree is not active"),
                () -> assertNotSame(first, second, "the next worktree gets a server of its own"),
                () -> assertSame(second, third, "the new server is reused as before"));
    }

    @Test
    @DisplayName("an owner that ends while an idle end is in progress retires the server when that end fails")
    void anOwnerEndDuringAFailingEndRetiresTheServer() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        scripted((_, _) -> {
            if (release.getCount() == 0) {
                return new NoSuchProcess();
            }
            entered.countDown();
            UpstreamFixture.await("the idle end is released", () -> release.getCount() == 0);
            throw new IllegalStateException("the signalling primitive failed");
        });
        var owner = worktreeOwner();
        var spec = fixtureSpec(State.SHARED, List.of());
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var instance = pool.start(catalogue, spec, owner);

        pool.clock.advance(UpstreamIdleTimer.IDLE_TIMEOUT);
        var idleEndBegan = entered.await(10, TimeUnit.SECONDS);
        pool.registry.ownerEnded(owner);
        release.countDown();
        UpstreamFixture.await("the failed idle end is taken back", () -> !instance.endInProgress());

        assertAll("The owner's end during an end that fails",
                () -> assertTrue(idleEndBegan, "the idle end was in progress"),
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, instance.state(), "the failed end ended nothing"),
                () -> assertTrue(pool.registry.findActive(owner, spec.reference(), UpstreamFixture.pin(catalogue))
                        .isEmpty(), "the server of the ended owner is not active"));
    }

    @Test
    @DisplayName("a launch whose cleanup fails too is told by its own failure, and the cleanup by a record")
    void aFailedCleanupDoesNotHideTheLaunchFailure() throws Exception {
        scripted((_, _) -> {
            throw new IllegalStateException("the signalling primitive failed");
        });
        var spec = fixtureSpec(State.SHARED, List.of());
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var pin = UpstreamFixture.pin(catalogue);
        var reference = spec.reference();
        var owner = worktreeOwner();
        WorkerTimers closedTimers = createMock(WorkerTimers.class);
        expect(closedTimers.schedule(anyObject(Instant.class), anyObject(Runnable.class)))
                .andThrow(new RejectedExecutionException("the timers are closed")).anyTimes();
        replay(closedTimers);
        var launcher = new UpstreamServerLauncher(pool.launcher, pool.confinement, pool.environment, pool.registry,
                pool.termination, pool.clock, closedTimers, pool.audit, _ -> catalogue,
                UpstreamFixture.Pool.untold());

        assertThrows(RejectedExecutionException.class, () -> launcher.start(reference, pin, pool.enrolment, owner),
                "the caller is told why the launch failed");
        var incomplete = assertThrows(IncompleteTerminationException.class, pool.registry::terminateRemaining,
                "the forced end fails like the cleanup");

        assertFalse(incomplete.getMessage().contains(","), "the one process is named once");
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "failed start");
    }

    @Test
    @DisplayName("a refused forced end is a failure on an interrupted thread too")
    void aRefusedForcedEndIsSeenOnAnInterruptedThread() throws Exception {
        scripted((_, _) -> new Refused(1));
        var process = fixtureProcess();
        var instance = unwatched(UpstreamServerInstance.newId(), process, null);
        boolean interrupted;

        Thread.currentThread().interrupt();
        try {
            assertThrows(IllegalStateException.class, instance::forceKill, "the refused group is not named ended");
        } finally {
            interrupted = Thread.interrupted();
        }

        assertAll("The forced end on an interrupted thread",
                () -> assertTrue(interrupted, "the interrupt of the thread is kept"),
                () -> assertTrue(instance.settled(), "the forced end settles the instance"));
        exit(process);
    }

    @Test
    @DisplayName("while a removed worktree's first server ends, no start is given its second one")
    void aServerThatWaitsForItsOwnerEndIsNotActive() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        scripted((_, _) -> {
            entered.countDown();
            UpstreamFixture.await("the first end is released", () -> release.getCount() == 0);
            return new NoSuchProcess();
        });
        var owner = worktreeOwner();
        startShared(owner);
        var spec = fixtureSpec(State.SHARED, List.of());
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var second = pool.start(catalogue, spec, owner);
        var activeBefore = pool.registry.findActive(owner, spec.reference(), UpstreamFixture.pin(catalogue)).isPresent();

        var removal = Thread.ofVirtual().start(() -> pool.registry.ownerEnded(owner));
        var firstEnds = entered.await(10, TimeUnit.SECONDS);
        var during = pool.registry.findActive(owner, spec.reference(), UpstreamFixture.pin(catalogue));
        var secondDuring = second.state();
        release.countDown();
        removal.join();

        assertAll("The second server of a removed worktree",
                () -> assertTrue(activeBefore, "it is active before the removal"),
                () -> assertTrue(firstEnds, "the first server's end is in progress"),
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, secondDuring, "its own end has not begun"),
                () -> assertTrue(during.isEmpty(), "it is active for no start any more"),
                () -> assertEquals(UpstreamServerInstance.State.ENDED, second.state(), "the removal ends it as well"));
    }

    private void startShared(UpstreamServerOwner owner) throws IOException {
        var spec = fixtureSpec(State.SHARED, List.of());
        pool.start(UpstreamFixture.catalogue(pool.base, spec), spec, owner);
    }

    @Test
    @DisplayName("a retired server stays retired after a refused and a further failed end")
    void aRetiredServerStaysRetired() throws Exception {
        // Contract: 1 is the errno EPERM of a refused signal
        var refusing = new AtomicBoolean();
        var running = new AtomicBoolean(true);
        scripted((_, _) -> {
            if (!running.get()) {
                return new NoSuchProcess();
            }
            if (refusing.get()) {
                return new Refused(1);
            }
            throw new IllegalStateException("the signalling primitive failed");
        });
        var owner = worktreeOwner();
        var spec = fixtureSpec(State.SHARED, List.of());
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var instance = pool.start(catalogue, spec, owner);

        pool.registry.ownerEnded(owner);
        refusing.set(true);
        pool.clock.advance(UpstreamIdleTimer.IDLE_TIMEOUT);
        UpstreamFixture.await("the refused idle end started the timer anew", instance::idleTimerRuns);
        var afterTheRefusal = instance.retired();
        refusing.set(false);
        pool.clock.advance(UpstreamIdleTimer.IDLE_TIMEOUT);
        UpstreamFixture.await("the failed idle end started the timer anew", instance::idleTimerRuns);
        var active = pool.registry.findActive(owner, spec.reference(), UpstreamFixture.pin(catalogue));
        running.set(false);

        assertAll("The retired server",
                () -> assertTrue(afterTheRefusal, "a refused end does not take the retirement back"),
                () -> assertTrue(active.isEmpty(), "no start is given it after another failed end"),
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, instance.state(), "it runs on until it is ended"));
    }

    @Test
    @DisplayName("an instance whose group outlived its leader settles by itself when the group is gone, a failed probe in between")
    void anInstanceSettlesWhenItsGroupIsGone() throws Exception {
        var groupLives = new AtomicBoolean(true);
        var failing = new AtomicBoolean();
        var failed = new CountDownLatch(1);
        scripted((_, _) -> {
            if (failing.get()) {
                failed.countDown();
                throw new IllegalStateException("the signalling primitive failed");
            }
            return groupLives.get() ? new Refused(1) : new NoSuchProcess();
        });
        var instance = startFor(UpstreamServerOwner.worker(UpstreamFixture.workerId()));

        instance.stdin().close();
        UpstreamFixture.await("the outliving group is reported",
                () -> !TestLoggerFactory.getTestHandler()
                        .resolveLogMessagesContaining(TestLogLevel.WARN, GROUP_OUTLIVES_LEADER).isEmpty());
        var quietWithTheGroup = pool.registry.awaitQuiet(pool.clock.instant());
        failing.set(true);
        var probeFailed = failed.await(10, TimeUnit.SECONDS);
        groupLives.set(false);
        failing.set(false);
        UpstreamFixture.awaitProcessExit(instance);

        assertAll("The instance whose group is gone",
                () -> assertFalse(quietWithTheGroup, "the pool is not quiet while the group lives"),
                () -> assertTrue(probeFailed, "a probe of the watch failed in between"),
                () -> assertTrue(instance.settled(), "the instance is settled without a further pass"),
                () -> assertTrue(pool.registry.awaitQuiet(pool.clock.instant()), "the instance left tracking"));
    }
}
