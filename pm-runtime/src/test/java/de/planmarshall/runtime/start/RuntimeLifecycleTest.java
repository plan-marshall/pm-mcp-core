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
import static org.easymock.EasyMock.makeThreadSafe;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.api.MachinePaths;
import de.planmarshall.api.system.PostStopAction;
import de.planmarshall.api.system.StopAction;
import de.planmarshall.runtime.test.TestBases;

/**
 * The lifecycle state of the runtime and the installed version
 * (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc, Drain, Stop &amp; Upgrade, Lifecycle state):
 * the three states yield their record, the drain's deadline equals the start instant plus the drain timeout, and the
 * version is that of {@code state/runtime.json}. The generated times, timeout and version are the test's draws; the
 * three state names and the JSON keys are the contract.
 */
@EnableGeneratorController
@DisplayName("Runtime lifecycle")
class RuntimeLifecycleTest {

    private Instant now;
    private Clock clock;
    private Duration timeout;
    private String version;

    private MachinePaths paths;
    private RuntimeLock lock;

    @BeforeEach
    void start() throws IOException {
        now = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        clock = Clock.fixed(now, ZoneOffset.UTC);
        timeout = Duration.ofSeconds(Generators.longs(1, 600).next());
        version = "1." + Generators.integers(0, 99).next() + "." + Generators.integers(0, 99).next();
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
    @DisplayName("a runtime in each of the three states yields its record")
    void yieldsTheRecordOfEachState() {
        var running = RuntimeLifecycle.running(version);
        var draining = RuntimeLifecycle.draining(version, RuntimeLifecycle.AskedBy.OPERATOR, true,
                PostStopAction.RESTART, now, timeout);
        var stopping = RuntimeLifecycle.stopping(version);

        assertAll(
                () -> assertEquals(RuntimeLifecycle.State.RUNNING, running.state(), "running is the running state"),
                () -> assertNull(running.draining(), "running carries no drain details"),
                () -> assertEquals(RuntimeLifecycle.State.DRAINING, draining.state(), "draining is its state"),
                () -> assertEquals(RuntimeLifecycle.AskedBy.OPERATOR, draining.draining().askedBy(),
                        "draining names who asked"),
                () -> assertTrue(draining.draining().withdrawable(), "the operator drain is withdrawable"),
                () -> assertEquals(PostStopAction.RESTART, draining.draining().then(),
                        "draining names what follows"),
                () -> assertEquals(RuntimeLifecycle.State.STOPPING, stopping.state(), "stopping is its state"),
                () -> assertNull(stopping.draining(), "stopping carries no drain details"),
                () -> assertEquals(version, draining.version(), "each record carries the version"));
    }

    @Test
    @DisplayName("the drain's deadline equals the start instant plus the drain timeout")
    void deadlineIsStartPlusTimeout() {
        var lifecycle = RuntimeLifecycle.draining(version, RuntimeLifecycle.AskedBy.SIGNAL, false,
                PostStopAction.EXIT, now, timeout);

        assertEquals(now.plus(timeout), lifecycle.draining().deadline(),
                "the deadline must be start plus timeout");
    }

    @Test
    @DisplayName("the draining list is sorted by kind, scope and id, cut at fifty, and keeps the full count")
    void drainingListIsSortedAndCutAtFifty() {
        var prefix = Generators.letterStrings(3, 8).next();
        var items = new ArrayList<DrainParticipant.Running>();
        for (var index = 0; index < 55; index++) {
            items.add(new DrainParticipant.Running(DrainParticipant.Kind.JOB, prefix + index,
                    "plan:" + prefix + (54 - index)));
        }
        items.add(new DrainParticipant.Running(DrainParticipant.Kind.SERVER, prefix + "s", null));
        items.add(new DrainParticipant.Running(DrainParticipant.Kind.TASK, prefix + "t", prefix));
        var expected = items.stream()
                .sorted(Comparator
                        .comparingInt((DrainParticipant.Running item) -> item.kind().ordinal())
                        .thenComparing(DrainParticipant.Running::scope,
                                Comparator.nullsFirst(Comparator.naturalOrder()))
                        .thenComparing(DrainParticipant.Running::id))
                .limit(RuntimeLifecycle.Draining.MAX_RUNNING)
                .toList();
        var draining = RuntimeLifecycle.Draining.builder().askedBy(RuntimeLifecycle.AskedBy.OPERATOR)
                .withdrawable(true).then(PostStopAction.EXIT).startedAt(now).deadline(now.plus(timeout))
                .running(items).runningTotal(items.size()).runningIncomplete(false).build();

        assertAll(
                () -> assertEquals(RuntimeLifecycle.Draining.MAX_RUNNING, draining.running().size(),
                        "the list is cut at fifty entries"),
                () -> assertEquals(50, RuntimeLifecycle.Draining.MAX_RUNNING, "the cut is the specified fifty"),
                () -> assertEquals(items.size(), draining.runningTotal(), "the full count rides beside the list"),
                () -> assertEquals(expected, draining.running(),
                        "the list is sorted by kind, scope with nulls first, then id"));
    }

    @Test
    @DisplayName("a draining record refuses a total below its list and a list with a null item")
    void drainingRecordRefusesInconsistentList() {
        var item = new DrainParticipant.Running(DrainParticipant.Kind.JOB, Generators.letterStrings(3, 8).next(),
                null);
        var belowTotal = RuntimeLifecycle.Draining.builder().askedBy(RuntimeLifecycle.AskedBy.OPERATOR)
                .withdrawable(true).then(PostStopAction.EXIT).startedAt(now).deadline(now.plus(timeout))
                .running(List.of(item)).runningTotal(0).runningIncomplete(false);
        var withNullItem = RuntimeLifecycle.Draining.builder().askedBy(RuntimeLifecycle.AskedBy.OPERATOR)
                .withdrawable(true).then(PostStopAction.EXIT).startedAt(now).deadline(now.plus(timeout))
                .running(Collections.singletonList(null)).runningTotal(1).runningIncomplete(false);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, belowTotal::build,
                        "a total below the list size is refused"),
                () -> assertThrows(IllegalArgumentException.class, withNullItem::build,
                        "a null running item is refused"));
    }

    @Test
    @DisplayName("the installed version is that of state/runtime.json")
    void versionComesFromRuntimeJson() throws Exception {
        writeRecord(version);

        assertEquals(Optional.of(version), RuntimeLifecycle.installedVersion(paths.runtimeRecord()),
                "the version must be read from runtime.json");
    }

    @Test
    @DisplayName("the drain reports running, draining and stopping through its lifecycle")
    void drainReportsItsLifecycle() throws Exception {
        var during = new AtomicReference<RuntimeLifecycle>();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        DrainParticipant participant = createMock(DrainParticipant.class);
        makeThreadSafe(participant, false);
        expect(participant.name()).andReturn("jobs").anyTimes();
        expect(participant.running()).andReturn(Optional.of(List.of())).anyTimes();
        participant.stopAdmitting();
        expectLastCall();
        participant.endIdle();
        expectLastCall();
        expect(participant.awaitQuiet(anyObject(Instant.class))).andAnswer(() -> {
            entered.countDown();
            release.await(10, TimeUnit.SECONDS);
            return true;
        });
        participant.close();
        expectLastCall();
        replay(participant);
        var waitingDrain = new RuntimeDrain(paths, lock, List.of(participant), timeout, clock,
                RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.EXIT));
        var before = waitingDrain.lifecycle(version);
        var thread = Thread.ofVirtual().start(waitingDrain::drain);
        assertTrue(entered.await(10, TimeUnit.SECONDS), "the drain must reach the wait for quiet");
        during.set(waitingDrain.lifecycle(version));
        release.countDown();
        thread.join(TimeUnit.SECONDS.toMillis(10));

        assertAll(
                () -> assertEquals(RuntimeLifecycle.State.RUNNING, before.state(), "before the drain it runs"),
                () -> assertEquals(RuntimeLifecycle.State.DRAINING, during.get().state(),
                        "during the drain it reports draining"),
                () -> assertEquals(PostStopAction.EXIT, during.get().draining().then(),
                        "the drain names what follows"),
                () -> assertEquals(now.plus(timeout), during.get().draining().deadline(),
                        "the lifecycle deadline is start plus timeout"),
                () -> assertEquals(RuntimeLifecycle.State.STOPPING, waitingDrain.lifecycle(version).state(),
                        "after the drain it is stopping"));
        verify(participant);
    }

    @Test
    @DisplayName("a draining lifecycle becomes stopping once the wait ends")
    void drainingBecomesStoppingWhenTheWaitEnds() throws Exception {
        var inTermination = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        DrainParticipant participant = createMock(DrainParticipant.class);
        expect(participant.name()).andReturn("jobs").anyTimes();
        expect(participant.running()).andReturn(Optional.of(List.of())).anyTimes();
        participant.stopAdmitting();
        expectLastCall();
        participant.endIdle();
        expectLastCall();
        expect(participant.terminateRemaining()).andAnswer(() -> {
            inTermination.countDown();
            release.await(10, TimeUnit.SECONDS);
            return List.of();
        });
        participant.close();
        expectLastCall();
        replay(participant);
        var drain = new RuntimeDrain(paths, lock, List.of(participant), Duration.ZERO, clock,
                RuntimeDrain.Ask.operator(StopAction.DRAIN, PostStopAction.EXIT));
        var thread = Thread.ofVirtual().start(drain::drain);
        assertTrue(inTermination.await(10, TimeUnit.SECONDS), "the drain must reach the termination");
        var stopping = drain.lifecycle(version);
        release.countDown();
        thread.join(TimeUnit.SECONDS.toMillis(10));

        assertAll(
                () -> assertEquals(RuntimeLifecycle.State.STOPPING, stopping.state(),
                        "the lifecycle must report stopping"),
                () -> assertFalse(drain.withdraw().withdrawn(), "a stopping drain cannot be withdrawn"));
        verify(participant);
    }

    private void writeRecord(String recordedVersion) throws IOException {
        var pid = Generators.longs(1_000L, 99_999L).next();
        var startInstant = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        Files.writeString(paths.runtimeRecord(),
                "{\"pid\":" + pid + ",\"start_instant\":\"" + startInstant + "\",\"version\":\"" + recordedVersion
                        + "\"}");
    }
}
