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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.TestLoggerFactory;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.cuioss.tools.concurrent.Ticker;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.testing.generators.CoreGenerators;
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

    /** The awake clock, advanced by the test. */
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

    private void advance(Duration span) {
        awake.addAndGet(span.toNanos());
    }

    private static int warnings(String identifier) {
        return TestLoggerFactory.getTestHandler().resolveLogMessagesContaining(TestLogLevel.WARN, identifier).size();
    }

    private static int lateWarnings() {
        return warnings(WARN.SELF_WATCH_HEARTBEAT_LATE.resolveIdentifierString());
    }

    private static void holdUntil(CountDownLatch held, CountDownLatch stamped) {
        stamped.countDown();
        try {
            held.await();
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }

    private static String heldThreadName() {
        return "held-" + CoreGenerators.lowerCaseWords(3, 12).next();
    }

    @Test
    @DisplayName("a heartbeat past the threshold writes one WARN with the dump of the thread that stamped it")
    void dumpsOnceWithTheThreadThatStamped() throws Exception {
        var heartbeat = watch.heartbeat(HeartbeatName.DRIVE_LOOP);
        var threadName = heldThreadName();
        var held = new CountDownLatch(1);
        var stamped = new CountDownLatch(1);
        var thread = Thread.ofPlatform().name(threadName).start(() -> {
            heartbeat.stamp();
            holdUntil(held, stamped);
        });
        try {
            assertTrue(stamped.await(5, TimeUnit.SECONDS), "the held thread must have stamped");
            advance(RuntimeSelfWatch.THRESHOLD.plus(Duration.ofSeconds(1)));

            watch.check();

            assertAll(
                    () -> assertEquals(1, lateWarnings(), "one WARN must be written for the episode"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            WARN.SELF_WATCH_HEARTBEAT_LATE.resolveIdentifierString()),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            "The heartbeat 'DRIVE_LOOP' is late: its last stamp, a sweep touch or its registration"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            "ms ago, the last stamp by thread '" + threadName + "'"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, "holdUntil("));
        } finally {
            held.countDown();
            thread.join(TimeUnit.SECONDS.toMillis(5));
        }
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
    @DisplayName("an age exactly at the threshold is not late, one millisecond past it is")
    void pinsTheThresholdBoundary() {
        var heartbeat = watch.heartbeat(HeartbeatName.DRIVE_LOOP);
        heartbeat.stamp();
        advance(RuntimeSelfWatch.THRESHOLD);

        watch.check();
        var atTheThreshold = lateWarnings();
        var lateAtTheThreshold = watch.late();

        advance(Duration.ofMillis(1));
        watch.check();

        assertAll(
                () -> assertEquals(0, atTheThreshold, "an age exactly at the threshold must not be late"),
                () -> assertEquals(List.of(), lateAtTheThreshold, "late() must be empty at the threshold"),
                () -> assertEquals(1, lateWarnings(), "one millisecond past the threshold must dump"));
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
                        "The heartbeat 'DRIVE_LOOP' is late: its last stamp, a sweep touch or its registration"),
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
        // The injected clock is the awake clock: it does not advance, so the age stays under the threshold.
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
        var heartbeat = watch.heartbeat(HeartbeatName.DRIVE_LOOP);
        advance(RuntimeSelfWatch.THRESHOLD.plus(Duration.ofSeconds(1)));
        watch.check();
        var beforeTheStop = lateWarnings();

        watch.start();
        var aliveBeforeTheStop = watch.watchdogAlive();
        watch.stop();
        // A fresh, unreported episode after the stop: a new stamp and an age past the threshold. A check() without
        // its running guard would dump it, so "nothing is written" now fails on the mutation that deletes the guard.
        heartbeat.stamp();
        advance(RuntimeSelfWatch.THRESHOLD.plus(Duration.ofSeconds(1)));
        watch.check();

        assertAll(
                () -> assertEquals(1, beforeTheStop, "an unstamped heartbeat is judged from its registration"),
                () -> assertTrue(aliveBeforeTheStop, "the started watchdog must have its thread"),
                () -> assertEquals(1, lateWarnings(), "a stopped watchdog must write nothing"),
                () -> assertFalse(watch.watchdogAlive(), "the stopped watchdog must have ended its thread"));
    }

    @Test
    @DisplayName("the watchdog is a named daemon thread; a second start keeps it and a start after the stop replaces it")
    void startsANamedDaemonThreadAndRestarts() {
        watch.start();
        var started = watch.watchdogThread();
        watch.start();
        var sameAfterASecondStart = watch.watchdogThread();
        watch.stop();
        var aliveAfterStop = watch.watchdogAlive();
        watch.start();
        var restarted = watch.watchdogThread();

        try {
            assertAll(
                    () -> assertNotNull(started, "a started watchdog must have a thread"),
                    () -> assertEquals(RuntimeSelfWatch.WATCHDOG_THREAD, started.getName(),
                            "the thread must carry the watchdog name"),
                    () -> assertTrue(started.isDaemon(), "the watchdog must be a daemon thread"),
                    () -> assertSame(started, sameAfterASecondStart, "a second start must keep the live thread"),
                    () -> assertFalse(aliveAfterStop, "a stopped watchdog must have ended its thread"),
                    () -> assertFalse(started.isAlive(), "the stopped thread must not be alive"),
                    () -> assertNotSame(started, restarted, "a start after the stop must create a new thread"));
        } finally {
            watch.stop();
        }
    }

    @Test
    @DisplayName("late() reports a heartbeat past the threshold, dumped or not, with its age")
    void reportsTheLateHeartbeats() {
        var heartbeat = watch.heartbeat(HeartbeatName.DRIVE_LOOP);
        heartbeat.stamp();
        advance(RuntimeSelfWatch.THRESHOLD.minus(Duration.ofSeconds(1)));
        var withinTheThreshold = watch.late();

        advance(RuntimeSelfWatch.THRESHOLD.plus(Duration.ofSeconds(1)));
        watch.check();
        var afterTheDump = watch.late();

        assertAll(
                () -> assertEquals(List.of(), withinTheThreshold, "no heartbeat is late within the threshold"),
                () -> assertEquals(1, afterTheDump.size(), "the late heartbeat must be reported"),
                () -> assertEquals(HeartbeatName.DRIVE_LOOP, afterTheDump.getFirst().name(),
                        "the report must name the heartbeat"),
                () -> assertTrue(afterTheDump.getFirst().age().compareTo(RuntimeSelfWatch.THRESHOLD) > 0,
                        "the report must carry an age past the threshold"));
    }

    @Test
    @DisplayName("a late heartbeat that was never stamped names <never stamped> in its dump")
    void namesTheNeverStampedBranch() {
        watch.heartbeat(HeartbeatName.PERIODIC_SWEEP);
        advance(RuntimeSelfWatch.THRESHOLD.plus(Duration.ofSeconds(1)));

        watch.check();

        assertAll(
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.SELF_WATCH_HEARTBEAT_LATE.resolveIdentifierString()),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, "<never stamped>"));
    }

    @Test
    @DisplayName("a dump that throws is logged and the unacknowledged episode is dumped again at the next check")
    void survivesAFailedCheck() {
        var reason = Generators.letterStrings(3, 30).next();
        var first = new AtomicBoolean(true);
        var dumps = new AtomicInteger();
        var watched = new RuntimeSelfWatch(ticker(), _ -> {
            dumps.incrementAndGet();
            if (first.getAndSet(false)) {
                throw new IllegalStateException(reason);
            }
        });
        watched.arm();
        try {
            watched.heartbeat(HeartbeatName.DRIVE_LOOP);
            advance(RuntimeSelfWatch.THRESHOLD.plus(Duration.ofSeconds(1)));

            watched.check();
            var afterTheFailedDump = dumps.get();
            watched.check();

            assertAll(
                    () -> assertEquals(1, afterTheFailedDump, "the failed dump must not acknowledge the episode"),
                    () -> assertEquals(2, dumps.get(), "the next check must dump the same episode again"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            WARN.SELF_WATCH_CHECK_FAILED.resolveIdentifierString()),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, reason));
        } finally {
            watched.stop();
        }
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

    @Test
    @DisplayName("a touch refreshes the age without a stamp and without changing the next gap")
    void touchKeepsTheGapAnchor() {
        var heartbeat = watch.heartbeat(HeartbeatName.PERIODIC_SWEEP);
        heartbeat.stamp();
        advance(Duration.ofSeconds(20));
        heartbeat.touch();
        advance(Duration.ofSeconds(10));
        heartbeat.stamp();

        var snapshot = heartbeat.snapshot();

        assertAll(
                () -> assertEquals(2, heartbeat.stamps(), "the touch must not count as a stamp"),
                () -> assertEquals(1, snapshot.gaps().sampleCount(), "one gap must be recorded"),
                () -> assertEquals(Duration.ofSeconds(30), snapshot.gaps().p50(),
                        "the touch must not shorten the gap"));
    }

    @ParameterizedTest
    @MethodSource("namedRuntimeExceptions")
    @DisplayName("check() logs a named runtime exception and goes on with the next heartbeat")
    void containsTheThreeNamedRuntimeExceptions(RuntimeException failure) {
        var dumped = new AtomicInteger();
        var watched = new RuntimeSelfWatch(ticker(), _ -> {
            dumped.incrementAndGet();
            throw failure;
        });
        watched.arm();
        try {
            watched.heartbeat(HeartbeatName.DRIVE_LOOP);
            watched.heartbeat(HeartbeatName.PERIODIC_SWEEP);
            advance(RuntimeSelfWatch.THRESHOLD.plus(Duration.ofSeconds(1)));

            watched.check();

            assertAll(
                    () -> assertEquals(2, dumped.get(), "both heartbeats must be reported"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            WARN.SELF_WATCH_CHECK_FAILED.resolveIdentifierString()),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, failure.getMessage()));
        } finally {
            watched.stop();
        }
    }

    @Test
    @DisplayName("check() lets an unnamed runtime exception escape, so it ends the watchdog thread")
    void letsAnUnnamedRuntimeExceptionEscape() {
        var failure = new ClassCastException(Generators.letterStrings(3, 30).next());
        var watched = new RuntimeSelfWatch(ticker(), _ -> {
            throw failure;
        });
        watched.arm();
        try {
            watched.heartbeat(HeartbeatName.DRIVE_LOOP);
            advance(RuntimeSelfWatch.THRESHOLD.plus(Duration.ofSeconds(1)));

            var escaped = assertThrows(ClassCastException.class, watched::check,
                    "the unnamed exception must escape the check");

            assertAll(
                    () -> assertSame(failure, escaped, "the escaping exception is the one thrown"),
                    () -> assertEquals(1, watched.late().size(), "the unacknowledged heartbeat stays late"));
        } finally {
            watched.stop();
        }
    }

    @Test
    @DisplayName("the watchdog thread's loop checks the heartbeats after each of its waits")
    void checksFromTheWatchLoopAfterTheWait() throws InterruptedException {
        var dumped = new CountDownLatch(1);
        var watched = new RuntimeSelfWatch(ticker(), _ -> dumped.countDown(), Duration.ofMillis(1));
        try {
            watched.heartbeat(HeartbeatName.DRIVE_LOOP);
            advance(RuntimeSelfWatch.THRESHOLD.plus(Duration.ofSeconds(1)));
            watched.start();

            assertTrue(dumped.await(5, TimeUnit.SECONDS), "the watchdog loop must check its heartbeats");
        } finally {
            watched.stop();
        }
    }

    @Test
    @DisplayName("a hang after a touch is dumped again, a second hang without a touch is not")
    void dumpsAgainAfterATouch() {
        var heartbeat = watch.heartbeat(HeartbeatName.PERIODIC_SWEEP);
        heartbeat.stamp();
        advance(RuntimeSelfWatch.THRESHOLD.plus(Duration.ofSeconds(1)));
        watch.check();
        var afterTheFirstHang = lateWarnings();

        advance(RuntimeSelfWatch.THRESHOLD.plus(Duration.ofSeconds(1)));
        watch.check();
        var afterTheSecondHangWithoutATouch = lateWarnings();

        heartbeat.touch();
        advance(RuntimeSelfWatch.THRESHOLD.plus(Duration.ofSeconds(1)));
        watch.check();

        assertAll(
                () -> assertEquals(1, afterTheFirstHang, "the first hang must be dumped"),
                () -> assertEquals(1, afterTheSecondHangWithoutATouch,
                        "the control's second hang must not dump again"),
                () -> assertEquals(2, lateWarnings(), "the hang after the touch must be dumped"));
    }

    /** @return the three runtime exceptions a check contains, each typed as {@link RuntimeException} */
    private static Stream<RuntimeException> namedRuntimeExceptions() {
        var reason = Generators.letterStrings(3, 30).next();
        return Stream.of(new IllegalStateException(reason), new IllegalArgumentException(reason),
                new UncheckedIOException(reason, new IOException(reason)));
    }
}
