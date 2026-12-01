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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.cuioss.tools.concurrent.Ticker;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;

/**
 * The runtime's self-watch on an injected awake clock: the watchdog dumps once per late episode, each heartbeat is
 * judged by its own stamps, a machine sleep the ticker does not count writes nothing, and the gap statistics of a
 * heartbeat are its own reads. The threshold, the tick and the named threads are the specified contract; the ordering
 * of the steps is latches and a check called by hand, never a sleep against a real bound.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Runtime self-watch")
class RuntimeSelfWatchTest {

    private static final long SECOND = 1_000_000_000L;

    /** The awake clock, advanced by the test. */
    private final AtomicLong awake = new AtomicLong();

    private final RuntimeSelfWatch watch = new RuntimeSelfWatch(ticker());

    @BeforeEach
    void startWatchdog() {
        watch.start();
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

    private void advance(Duration span) {
        awake.addAndGet(span.toNanos());
    }

    private static int lateWarnings() {
        return TestLoggerFactory.getTestHandler()
                .resolveLogMessagesContaining(TestLogLevel.WARN,
                        WARN.SELF_WATCH_HEARTBEAT_LATE.resolveIdentifierString())
                .size();
    }

    private static void holdUntil(CountDownLatch held) {
        try {
            held.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    @DisplayName("a heartbeat past the threshold writes one WARN with the dump of the thread that stamped it")
    void dumpsOnceWithTheThreadThatStamped() throws InterruptedException {
        var heartbeat = watch.heartbeat(HeartbeatName.DRIVE_LOOP);
        var held = new CountDownLatch(1);
        var stamped = new CountDownLatch(1);
        var thread = Thread.ofPlatform().name("held-drive-loop").start(() -> {
            heartbeat.stamp();
            stamped.countDown();
            holdUntil(held);
        });
        assertTrue(stamped.await(5, TimeUnit.SECONDS), "the held thread must have stamped");
        advance(RuntimeSelfWatch.THRESHOLD.plus(Duration.ofSeconds(1)));

        watch.check();

        assertAll(
                () -> assertEquals(1, lateWarnings(), "one WARN must be written for the episode"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        "The heartbeat 'DRIVE_LOOP' is late by"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        "last stamped by thread 'held-drive-loop'"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, "holdUntil("));
        held.countDown();
        thread.join(TimeUnit.SECONDS.toMillis(5));
    }

    @Test
    @DisplayName("a second check in the episode writes nothing, and a second late interval writes again")
    void writesOncePerEpisode() {
        watch.heartbeat(HeartbeatName.PERIODIC_SWEEP);
        advance(RuntimeSelfWatch.THRESHOLD.plus(Duration.ofSeconds(1)));
        watch.check();
        watch.check();
        var afterTheFirstEpisode = lateWarnings();

        watch.heartbeat(HeartbeatName.PERIODIC_SWEEP).stamp();
        advance(RuntimeSelfWatch.THRESHOLD.plus(Duration.ofSeconds(1)));
        watch.check();

        assertAll(
                () -> assertEquals(1, afterTheFirstEpisode, "the second check must write nothing"),
                () -> assertEquals(2, lateWarnings(), "the second episode must write a second dump"));
    }

    @Test
    @DisplayName("a heartbeat stamped within the threshold writes no dump")
    void writesNoneWithinTheThreshold() {
        var heartbeat = watch.heartbeat(HeartbeatName.DRIVE_LOOP);
        heartbeat.stamp();
        advance(RuntimeSelfWatch.THRESHOLD.minus(Duration.ofSeconds(1)));
        watch.check();

        heartbeat.stamp();
        advance(RuntimeSelfWatch.THRESHOLD.minus(Duration.ofSeconds(1)));
        watch.check();

        assertEquals(0, lateWarnings(), "no dump must be written within the threshold");
    }

    @Test
    @DisplayName("each heartbeat is judged by its own stamps: a late drive loop dumps while the sweep stamps")
    void judgesEachHeartbeatByItsOwnStamps() {
        watch.heartbeat(HeartbeatName.DRIVE_LOOP).stamp();
        watch.heartbeat(HeartbeatName.PERIODIC_SWEEP).stamp();
        advance(RuntimeSelfWatch.THRESHOLD.plus(Duration.ofSeconds(1)));
        watch.heartbeat(HeartbeatName.PERIODIC_SWEEP).stamp();

        watch.check();

        assertAll(
                () -> assertEquals(1, lateWarnings(), "only the late drive loop must be dumped"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        "The heartbeat 'DRIVE_LOOP' is late by"),
                () -> assertEquals(List.of(), TestLoggerFactory.getTestHandler()
                                .resolveLogMessagesContaining(TestLogLevel.WARN, "'PERIODIC_SWEEP'"),
                        "the sweep that stamps must not be dumped"));
    }

    @Test
    @DisplayName("the age is awake time: a span the ticker does not advance writes none, the same span awake dumps")
    void judgesOnAwakeTimeOnly() {
        var heartbeat = watch.heartbeat(HeartbeatName.PERIODIC_SWEEP);
        heartbeat.stamp();
        var span = Duration.ofHours(1);
        // The machine slept: the wall clock advances, the awake ticker the registry reads does not.
        watch.check();
        var afterTheSleep = lateWarnings();

        advance(span);
        watch.check();

        assertAll(
                () -> assertEquals(0, afterTheSleep, "a sleep the ticker does not count writes none"),
                () -> assertEquals(1, lateWarnings(), "the same span awake writes one dump"));
    }

    @Test
    @DisplayName("a never-stamped heartbeat is judged from its registration, and a stopped watchdog is silent")
    void judgesFromRegistrationAndStops() {
        watch.heartbeat(HeartbeatName.DRIVE_LOOP);
        advance(RuntimeSelfWatch.THRESHOLD.plus(Duration.ofSeconds(1)));
        watch.check();
        var beforeTheStop = lateWarnings();

        watch.stop();
        advance(RuntimeSelfWatch.THRESHOLD.multipliedBy(2));
        watch.check();

        assertAll(
                () -> assertEquals(1, beforeTheStop, "an unstamped heartbeat is judged from its registration"),
                () -> assertEquals(1, lateWarnings(), "a stopped watchdog must write nothing"),
                () -> assertFalse(watch.watchdogAlive(), "the stopped watchdog must have ended its thread"));
    }

    @Test
    @DisplayName("the gap statistics of a heartbeat are the count and percentiles of its stamps")
    void exposesTheGapStatistics() {
        var heartbeat = watch.heartbeat(HeartbeatName.PERIODIC_SWEEP);
        heartbeat.stamp();
        advance(Duration.ofSeconds(10));
        heartbeat.stamp();
        advance(Duration.ofSeconds(20));
        heartbeat.stamp();
        advance(Duration.ofSeconds(30));
        heartbeat.stamp();

        var snapshot = heartbeat.snapshot();

        assertAll(
                () -> assertEquals(4, heartbeat.stamps(), "four stamps must be counted"),
                () -> assertEquals(3, snapshot.gaps().sampleCount(), "three gaps must be recorded"),
                () -> assertEquals(Duration.ofSeconds(20), snapshot.gaps().p50(),
                        "the median gap must be 20 seconds"),
                () -> assertEquals(Duration.ofSeconds(30), snapshot.gaps().p95(),
                        "the 95th percentile must be 30 seconds"),
                () -> assertEquals(Duration.ofSeconds(30), snapshot.gaps().p99(),
                        "the 99th percentile must be 30 seconds"));
    }
}
