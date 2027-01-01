/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.api.MachinePaths;
import de.planmarshall.api.runtime.RuntimeStarter;
import de.planmarshall.api.system.PostStopAction;
import de.planmarshall.api.system.StopAction;
import de.planmarshall.runtime.test.TestBases;

/**
 * The restart after a drain (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc, Drain, Stop &amp;
 * Upgrade, Restart): under the service manager the runtime exits with code 75 and starts no successor; outside one it
 * starts exactly one detached successor through the on-demand start procedure of {@code pm-api}, a repeated ask starts
 * no second successor, and the singleton lock is released by the drain before the successor starts. The generated
 * timeout and paths are the test's draws; exit code 75 and the unit directives are the contract.
 */
@EnableGeneratorController
@DisplayName("Runtime restart")
class RuntimeRestartTest {

    @TempDir
    Path base;

    private Instant now;
    private Clock clock;
    private Duration timeout;
    private MachinePaths paths;
    private RuntimeLock lock;

    @BeforeEach
    void start() throws IOException {
        now = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        clock = Clock.fixed(now, ZoneOffset.UTC);
        timeout = Duration.ofSeconds(Generators.longs(1, 600).next());
        // Fixture path: the prefix of the test base
        paths = new MachinePaths(TestBases.create("pmd"), MachinePaths.Os.current());
        var ready = (StartupSequence.Outcome.Ready) new StartupSequence(paths, System.getProperty("user.name"),
                AuditChainVerification.NONE, _ -> {
                }).run(new SecureRandom());
        lock = ready.lock();
    }

    @AfterEach
    void deleteBase() throws IOException {
        lock.close();
        TestBases.delete(paths.base());
    }

    @Test
    @DisplayName("a restart under the service manager exits 75 and starts no successor")
    void serviceManagerRestartExits75() throws Exception {
        var ask = RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.RESTART);
        RuntimeStarter starter = createMock(RuntimeStarter.class);
        replay(starter);
        var restart = new RuntimeRestart(ask, true, starter);

        var decision = restart.finish();
        var repeated = restart.finish();

        assertAll(
                () -> assertEquals(RuntimeRestart.EXIT_TEMPFAIL, decision.exitCode(),
                        "the service restart exits with 75"),
                () -> assertEquals(75, decision.exitCode(), "EX_TEMPFAIL is the contract exit code 75"),
                () -> assertFalse(decision.successorStarted(), "the unit starts the successor, not the runtime"),
                () -> assertEquals(decision, repeated, "a repeated ask returns the same decision"));
        verify(starter);
    }

    @Test
    @DisplayName("a restart outside the service manager starts exactly one detached successor")
    void outsideServiceManagerStartsOneSuccessor() throws Exception {
        var ask = RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.RESTART);
        RuntimeStarter starter = createMock(RuntimeStarter.class);
        starter.ensureRunning();
        expectLastCall().once();
        replay(starter);
        var restart = new RuntimeRestart(ask, false, starter);

        var decision = restart.finish();
        var repeated = restart.finish();

        assertAll(
                () -> assertEquals(RuntimeDrain.EXIT_DRAINED, decision.exitCode(),
                        "the detached restart exits cleanly"),
                () -> assertTrue(decision.successorStarted(), "one successor must be started"),
                () -> assertEquals(decision, repeated, "a repeated ask starts no second successor"));
        verify(starter);
    }

    @Test
    @DisplayName("the drain releases the singleton lock before the successor starts")
    void drainReleasesTheLockBeforeTheSuccessorStarts() throws Exception {
        DrainParticipant participant = createMock(DrainParticipant.class);
        expect(participant.name()).andReturn("jobs").anyTimes();
        expect(participant.running()).andReturn(Optional.of(List.of())).anyTimes();
        participant.stopAdmitting();
        expectLastCall();
        participant.endIdle();
        expectLastCall();
        expect(participant.awaitQuiet(anyObject(Instant.class))).andReturn(true);
        participant.close();
        expectLastCall();
        replay(participant);
        var ask = RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.RESTART);
        var drain = new RuntimeDrain(paths, lock, List.of(participant), timeout, clock, ask);

        var outcome = drain.drain();
        var lockReleased = !lock.isHeld();
        RuntimeStarter starter = createMock(RuntimeStarter.class);
        starter.ensureRunning();
        expectLastCall().once();
        replay(starter);
        var decision = new RuntimeRestart(ask, false, starter).finish();

        assertAll(
                () -> assertEquals(RuntimeDrain.EXIT_DRAINED, outcome.exitCode(), "the drain ends cleanly"),
                () -> assertTrue(lockReleased, "the drain must release the singleton lock"),
                () -> assertTrue(decision.successorStarted(), "the successor must start after the release"));
        verify(participant, starter);
    }

    @Test
    @DisplayName("a drain with then exit starts no successor under the service manager either")
    void exitStartsNoSuccessor() throws Exception {
        var ask = RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.EXIT);
        RuntimeStarter starter = createMock(RuntimeStarter.class);
        replay(starter);

        var decision = new RuntimeRestart(ask, false, starter).finish();

        assertAll(
                () -> assertEquals(RuntimeDrain.EXIT_DRAINED, decision.exitCode(), "a clean exit exits with zero"),
                () -> assertFalse(decision.successorStarted(), "a clean exit starts no successor"));
        verify(starter);
    }

    @Test
    @DisplayName("the service unit restart policy is the one ServiceUnitFile and ServiceUnitInstaller write")
    void unitRestartPolicyIsPresent() {
        var daemon = base.resolve("bin").resolve("pm-mcpd");
        var systemd = ServiceUnitFile.builder().platform(ServiceUnitFile.Platform.SYSTEMD).home(base)
                .xdgConfigHome(null).daemon(daemon).build();
        var launchd = ServiceUnitFile.builder().platform(ServiceUnitFile.Platform.LAUNCHD).home(base)
                .xdgConfigHome(null).daemon(daemon).build();

        assertAll(
                () -> assertTrue(systemd.render().contains("Restart=on-failure"),
                        "systemd restarts on the exit code 75"),
                () -> assertTrue(launchd.render().contains("<key>SuccessfulExit</key>"),
                        "launchd keeps the service alive on failure"));
    }
}
