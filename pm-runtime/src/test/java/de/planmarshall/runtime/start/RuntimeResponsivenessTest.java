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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.tools.concurrent.Ticker;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.api.runtime.RuntimeRecord;
import de.planmarshall.runtime.start.RuntimeResponsiveness.Answered;
import de.planmarshall.runtime.start.RuntimeResponsiveness.NoAnswer;
import de.planmarshall.runtime.start.RuntimeResponsiveness.State;
import de.planmarshall.runtime.start.RuntimeResponsiveness.StatusAnswer;
import de.planmarshall.runtime.start.RuntimeSelfWatch.LateHeartbeat;

/**
 * The status report "not responding" (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc, Runtime
 * Self-Watch; {@code pm-operator status}): the runtime's own status answer carries the late heartbeat with its age and
 * {@code running} with fresh heartbeats, and the pure classifier yields each of the four answers from the record of
 * {@code runtime.json}, the liveness of the process and the outcome of the status call. The generated pid, instant,
 * version and age are the test's draws; the answer states are the contract.
 */
@EnableGeneratorController
@DisplayName("Runtime responsiveness")
class RuntimeResponsivenessTest {

    private final AtomicLong awake = new AtomicLong();
    private final RuntimeSelfWatch watch = new RuntimeSelfWatch(ticker());

    @BeforeEach
    void armWatchdog() {
        watch.arm();
    }

    @AfterEach
    void stopWatchdog() {
        watch.stop();
    }

    private Ticker ticker() {
        Ticker ticker = createMock(Ticker.class);
        expect(ticker.read()).andAnswer(awake::get).anyTimes();
        replay(ticker);
        return ticker;
    }

    @Test
    @DisplayName("the runtime's status answer carries a late drive loop heartbeat with its age")
    void statusAnswerCarriesLateHeartbeat() {
        watch.heartbeat(HeartbeatName.DRIVE_LOOP).stamp();
        var extra = Duration.ofSeconds(Generators.longs(1, 60).next());
        awake.addAndGet(RuntimeSelfWatch.THRESHOLD.plus(extra).toNanos());

        var answer = RuntimeResponsiveness.statusOf(watch);

        assertAll(
                () -> assertEquals(State.NOT_RESPONDING, answer.state(), "a late heartbeat is not responding"),
                () -> assertEquals(1, answer.lateHeartbeats().size(), "one late heartbeat is reported"),
                () -> assertEquals(HeartbeatName.DRIVE_LOOP, answer.lateHeartbeats().getFirst().name(),
                        "the late heartbeat is the drive loop"),
                () -> assertEquals(RuntimeSelfWatch.THRESHOLD.plus(extra),
                        answer.lateHeartbeats().getFirst().age(),
                        "the answer carries the age of the last stamp"));
    }

    @Test
    @DisplayName("the runtime's status answer reports running with fresh heartbeats")
    void statusAnswerReportsRunningWhenFresh() {
        watch.heartbeat(HeartbeatName.DRIVE_LOOP).stamp();

        var answer = RuntimeResponsiveness.statusOf(watch);

        assertAll(
                () -> assertEquals(State.RUNNING, answer.state(), "a fresh heartbeat is running"),
                () -> assertEquals(List.of(), answer.lateHeartbeats(), "no late heartbeat is reported"));
    }

    @Test
    @DisplayName("the classifier yields not running when no live runtime is recorded")
    void classifierYieldsNotRunning() {
        var absent = RuntimeResponsiveness.classify(Optional.empty(), false, new NoAnswer());
        var runtime = runtimeRecord();
        var dead = RuntimeResponsiveness.classify(Optional.of(runtime), false, new Answered(runningAnswer()));

        assertAll(
                () -> assertEquals(State.NOT_RUNNING, absent.state(), "no record yields not running"),
                () -> assertNull(absent.pid(), "not running carries no pid"),
                () -> assertNull(absent.lateHeartbeat(), "not running carries no heartbeat"),
                () -> assertEquals(State.NOT_RUNNING, dead.state(), "a dead process is not running"));
    }

    @Test
    @DisplayName("the classifier yields not responding with the recorded pid when no answer arrives")
    void classifierYieldsNotRespondingWithPid() {
        var runtime = runtimeRecord();

        var answer = RuntimeResponsiveness.classify(Optional.of(runtime), true, new NoAnswer());

        assertAll(
                () -> assertEquals(State.NOT_RESPONDING, answer.state(), "no answer is not responding"),
                () -> assertEquals(runtime.pid(), answer.pid(), "the answer carries the recorded pid"),
                () -> assertNull(answer.lateHeartbeat(), "no answer carries no heartbeat"));
    }

    @Test
    @DisplayName("the classifier yields not responding with the heartbeat age when the answer carries it")
    void classifierYieldsNotRespondingWithHeartbeat() {
        var runtime = runtimeRecord();
        var age = Duration.ofSeconds(Generators.longs(1, 600).next());
        var heartbeat = new LateHeartbeat(HeartbeatName.DRIVE_LOOP, age);
        var status = new StatusAnswer(State.NOT_RESPONDING, List.of(heartbeat));

        var answer = RuntimeResponsiveness.classify(Optional.of(runtime), true, new Answered(status));

        assertAll(
                () -> assertEquals(State.NOT_RESPONDING, answer.state(), "a late heartbeat is not responding"),
                () -> assertNull(answer.pid(), "an answered call names no pid"),
                () -> assertEquals(heartbeat, answer.lateHeartbeat(),
                        "the answer carries the late heartbeat and its age"));
    }

    @Test
    @DisplayName("the classifier yields running when the answered status has fresh heartbeats")
    void classifierYieldsRunning() {
        var runtime = runtimeRecord();

        var answer = RuntimeResponsiveness.classify(Optional.of(runtime), true, new Answered(runningAnswer()));

        assertAll(
                () -> assertEquals(State.RUNNING, answer.state(), "fresh heartbeats yield running"),
                () -> assertNull(answer.pid(), "running carries no pid"),
                () -> assertNull(answer.lateHeartbeat(), "running carries no late heartbeat"));
    }

    private static RuntimeRecord runtimeRecord() {
        var pid = Generators.longs(1_000L, 99_999L).next();
        var startInstant = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        var version = "1." + Generators.integers(0, 99).next() + "." + Generators.integers(0, 99).next();
        return new RuntimeRecord(pid, startInstant, version);
    }

    private static StatusAnswer runningAnswer() {
        return new StatusAnswer(State.RUNNING, List.of());
    }
}
