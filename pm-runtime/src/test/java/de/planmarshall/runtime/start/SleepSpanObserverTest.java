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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.tools.concurrent.Ticker;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.config.LimitProperties;

/**
 * The observer of the sleep spans (Runtime Lifecycle Specification, Clock Gap; Timeouts Specification, Clock Gap
 * Threshold): the divergence of the sleep-counting clock over the awake clock of one observation interval is the sleep
 * span when it passes the 30-second threshold, and the wall clock never decides that the machine slept.
 * <p>
 * The two clocks are EasyMock doubles over controllable readings, so every divergence is exact; the 30-second threshold
 * and the reason {@code paused} are the specified contract, and the display names say so.
 */
@EnableGeneratorController
@DisplayName("Sleep span observer")
class SleepSpanObserverTest {

    private static final long SECOND = 1_000_000_000L;

    /** The specified clock gap threshold in seconds. */
    private static final long THRESHOLD_SECONDS = 30L;

    private final AtomicLong awake = new AtomicLong(7 * SECOND);
    private final AtomicLong sleep = new AtomicLong();
    private final AtomicReference<Instant> wall = new AtomicReference<>(Instant.EPOCH);

    private Ticker awakeTicker() {
        Ticker ticker = createMock(Ticker.class);
        expect(ticker.read()).andAnswer(awake::get).anyTimes();
        replay(ticker);
        return ticker;
    }

    private Ticker sleepTicker() {
        Ticker ticker = createMock(Ticker.class);
        expect(ticker.read()).andAnswer(sleep::get).anyTimes();
        replay(ticker);
        return ticker;
    }

    private SleepSpanObserver observer(@Nullable Ticker sleepClock) {
        return new SleepSpanObserver(awakeTicker(), sleepClock, Duration.ofSeconds(THRESHOLD_SECONDS),
                wall::get);
    }

    @Test
    @DisplayName("a divergence of more than the 30-second threshold keeps one span of exactly the divergence")
    void keepsASpanAboveTheThreshold() {
        var observer = observer(sleepTicker());
        observer.observe();
        sleep.addAndGet(31 * SECOND);

        var spans = observer.observe();

        assertAll(
                () -> assertEquals(1, spans.size(), "one span must be kept above the threshold"),
                () -> assertEquals(Duration.ofSeconds(31), spans.getFirst().duration(),
                        "the span must be the divergence"),
                () -> assertEquals(Instant.EPOCH, spans.getFirst().start(),
                        "the span must start at the previous observation"),
                () -> assertEquals(Instant.EPOCH.plusSeconds(31), spans.getFirst().end(),
                        "the span must end the divergence after it"));
    }

    @Test
    @DisplayName("a divergence of less than the threshold keeps no span")
    void keepsNoSpanBelowTheThreshold() {
        var observer = observer(sleepTicker());
        observer.observe();
        sleep.addAndGet(29 * SECOND);

        assertEquals(List.of(), observer.observe(), "no span must be kept below the threshold");
    }

    @Test
    @DisplayName("a divergence of exactly the threshold keeps no span (the specification says more than)")
    void keepsNoSpanAtTheThreshold() {
        var observer = observer(sleepTicker());
        observer.observe();
        sleep.addAndGet(THRESHOLD_SECONDS * SECOND);

        assertEquals(List.of(), observer.observe(), "the boundary is not a kept span");
    }

    @Test
    @DisplayName("two clocks advancing equally keep no span, however long the interval")
    void keepsNoSpanWhenBothClocksAdvanceEqually() {
        var observer = observer(sleepTicker());
        observer.observe();
        awake.addAndGet(3_600 * SECOND);
        sleep.addAndGet(3_600 * SECOND);

        assertEquals(List.of(), observer.observe(), "equal advances are no divergence");
    }

    @Test
    @DisplayName("a wall-clock step alone keeps no span, forward or backward")
    void keepsNoSpanOnAWallClockJump() {
        var observer = observer(sleepTicker());
        observer.observe();
        wall.set(wall.get().plusSeconds(3_600));

        var forward = observer.observe();
        wall.set(wall.get().minusSeconds(7_200));

        var backward = observer.observe();
        assertAll(
                () -> assertEquals(List.of(), forward, "a forward wall step keeps no span"),
                () -> assertEquals(List.of(), backward, "a backward wall step keeps no span"));
    }

    @Test
    @DisplayName("an observer without a sleep-counting clock keeps no span and throws nothing")
    void keepsNoSpanWithoutASleepClock() {
        var observer = observer(null);
        observer.observe();
        awake.addAndGet(3_600 * SECOND);

        assertAll(
                () -> assertEquals(List.of(), observer.observe(), "no clock keeps no span"),
                () -> assertEquals(awake.get(), observer.awakeNanos(), "the awake clock is still read"));
    }

    @Test
    @DisplayName("a clock read that fails after the probe keeps no span and throws nothing")
    void treatsAFailedClockReadAsNoSpan() {
        Ticker awakeTicker = createMock(Ticker.class);
        expect(awakeTicker.read()).andAnswer(awake::get).anyTimes();
        replay(awakeTicker);
        Ticker sleepTicker = createMock(Ticker.class);
        expect(sleepTicker.read()).andReturn(0L);
        expect(sleepTicker.read()).andThrow(new IllegalStateException("clock_gettime refused"));
        replay(sleepTicker);
        var observer = new SleepSpanObserver(awakeTicker, sleepTicker, Duration.ofSeconds(THRESHOLD_SECONDS),
                wall::get);

        var spans = observer.observe();

        assertAll(
                () -> assertEquals(List.of(), spans, "a failed clock read must keep no span"),
                () -> assertTrue(observer.lastObservationFailed(), "the failed read must be reported"));
    }

    @Test
    @DisplayName("a clock that fails at construction leaves no baseline and throws nothing")
    void treatsAFailedConstructTimeReadAsNoBaseline() {
        Ticker sleepTicker = createMock(Ticker.class);
        expect(sleepTicker.read()).andThrow(new IllegalStateException("clock_gettime refused")).once();
        expect(sleepTicker.read()).andAnswer(sleep::get).anyTimes();
        replay(sleepTicker);
        var observer = new SleepSpanObserver(awakeTicker(), sleepTicker, Duration.ofSeconds(THRESHOLD_SECONDS),
                wall::get);
        sleep.addAndGet(3_600 * SECOND);

        var first = observer.observe();
        var firstFailed = observer.lastObservationFailed();
        var second = observer.observe();
        var secondFailed = observer.lastObservationFailed();

        assertAll(
                () -> assertEquals(List.of(), first, "the sleep before the first good read is not kept"),
                () -> assertTrue(firstFailed, "the first good read is still no baseline"),
                () -> assertFalse(secondFailed, "the second good read has a baseline"));
    }

    @Test
    @DisplayName("the awake lifetime is the awake time the observer witnessed since construction")
    void reportsTheAwakeLifetime() {
        var observer = observer(sleepTicker());
        awake.addAndGet(5 * SECOND);

        assertEquals(5 * SECOND, observer.awakeLifetimeNanos(), "the lifetime must be the witnessed awake time");
    }

    @Test
    @DisplayName("the ledger keeps the newest 64 spans, oldest first")
    void keepsABoundedLedger() {
        var observer = observer(sleepTicker());
        observer.observe();
        for (int index = 0; index < SleepSpanObserver.MAX_SPANS + 6; index++) {
            sleep.addAndGet(31 * SECOND);
            wall.set(Instant.EPOCH.plusSeconds((index + 1) * 31L));
            observer.observe();
        }

        var spans = observer.observe();
        assertAll(
                () -> assertEquals(SleepSpanObserver.MAX_SPANS, spans.size(), "the ledger must be bounded"),
                () -> assertTrue(spans.getFirst().end().isBefore(spans.getLast().end()),
                        "the spans must be time-ordered"));
    }

    @Test
    @DisplayName("the bounded ledger drops the oldest span")
    void dropsTheOldestSpan() {
        var observer = observer(sleepTicker());
        observer.observe();
        for (int index = 0; index < SleepSpanObserver.MAX_SPANS + 1; index++) {
            sleep.addAndGet(31 * SECOND);
            wall.set(Instant.EPOCH.plusSeconds((index + 1) * 31L));
            observer.observe();
        }

        var spans = observer.observe();
        assertAll(
                () -> assertEquals(SleepSpanObserver.MAX_SPANS, spans.size(), "the ledger must be bounded"),
                () -> assertEquals(Instant.EPOCH.plusSeconds(31), spans.getFirst().start(),
                        "the oldest span must be dropped"));
    }

    @Test
    @DisplayName("the 30-second threshold is read from the module's clock-gap properties resource")
    void thresholdIsReadFromTheResource() {
        assertAll(
                () -> assertEquals(THRESHOLD_SECONDS, SleepSpanObserver.THRESHOLD.toSeconds(),
                        "the threshold must be 30 seconds"),
                () -> assertEquals(THRESHOLD_SECONDS,
                        LimitProperties.read(SleepSpanObserver.LIMITS, SleepSpanObserver.THRESHOLD_KEY),
                        "the threshold must come from the resource"));
    }

    @Test
    @DisplayName("a zero sleep span is refused")
    void refusesAZeroSpan() {
        assertThrows(IllegalArgumentException.class, () -> new SleepSpan(Instant.EPOCH, Duration.ZERO, Instant.EPOCH),
                "a zero span must be refused");
    }

    @Test
    @DisplayName("a negative sleep span is refused")
    void refusesANegativeSpan() {
        var negative = Duration.ofSeconds(-1);

        assertThrows(IllegalArgumentException.class,
                () -> new SleepSpan(Instant.EPOCH, negative, Instant.EPOCH),
                "a negative span must be refused");
    }

    @Test
    @DisplayName("a sleep span without a start is refused")
    void refusesASpanWithoutAStart() {
        var duration = Duration.ofSeconds(1);

        assertThrows(NullPointerException.class, () -> new SleepSpan(null, duration, Instant.EPOCH),
                "a span without a start must be refused");
    }

    @Test
    @DisplayName("a sleep span without an observation instant is refused")
    void refusesASpanWithoutAnObservation() {
        var duration = Duration.ofSeconds(1);

        assertThrows(NullPointerException.class, () -> new SleepSpan(Instant.EPOCH, duration, null),
                "a span without an observation must be refused");
    }

    @Test
    @DisplayName("a sleep span observed before it starts is refused")
    void refusesASpanObservedBeforeItsStart() {
        var duration = Duration.ofSeconds(1);
        var observedAt = Instant.EPOCH.minusSeconds(1);

        assertThrows(IllegalArgumentException.class, () -> new SleepSpan(Instant.EPOCH, duration, observedAt),
                "a span observed before its start must be refused");
    }

    @Test
    @DisplayName("a kept span across a backward wall step clamps its observation to the start")
    void clampsTheObservationOfABackwardWallStep() {
        var observer = observer(sleepTicker());
        observer.observe();
        sleep.addAndGet(31 * SECOND);
        wall.set(Instant.EPOCH.minusSeconds(3_600));

        var spans = observer.observe();

        assertAll(
                () -> assertEquals(1, spans.size(), "the divergence must still keep one span"),
                () -> assertEquals(spans.getFirst().start(), spans.getFirst().observedAt(),
                        "a backward step must clamp the observation to the start"));
    }
}
