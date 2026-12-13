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

import de.cuioss.tools.concurrent.Ticker;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.LimitProperties;
import de.planmarshall.core.store.SleepSpan;

/**
 * The observer of the sleep spans of the machine, over the two monotonic clocks the specification names
 * (doc/specification/runtime-lifecycle/02-plan-pause-and-stalled-plans.adoc, Clock Gap).
 * <p>
 * One {@link #observe()} reads both clocks and the wall instant. The divergence of one observation interval — the
 * sleep-counting clock's advance less the awake clock's advance — is the sleep span of that interval when it passes
 * {@link #THRESHOLD}; the span is kept as exactly that divergence, placed at the start of the interval (the previous
 * observation was an awake instant), and the ledger is bounded to the newest {@value #MAX_SPANS} spans and held in
 * memory only. The wall clock places a span, it never decides that the machine slept: an adjustment of the wall clock
 * changes no divergence and keeps no span.
 * <p>
 * The awake clock is a {@link Ticker} ({@code System.nanoTime()} by default). The sleep-counting clock is a
 * {@link Ticker} too — {@link BootTimeTicker} — so a test replaces either with a double; a caller that has no
 * sleep-counting clock (another platform, a C library without the symbol) passes {@code null}, and the observer then
 * keeps no span, never an error.
 * <p>
 * The observer runs when it is called: it owns no thread and no scheduled executor.
 *
 * @since 0.1
 */
public final class SleepSpanObserver {

    /** The classpath location of the clock gap threshold. */
    static final String LIMITS = "/de/planmarshall/runtime/start/clock-gap.properties";

    /** The key of the clock gap threshold in seconds. */
    static final String THRESHOLD_KEY = "pm.runtime.clock-gap-threshold-seconds";

    /**
     * The clock gap threshold, read from {@link #LIMITS} when the class loads
     * (doc/specification/timeouts/02-runtime-leases-operator-web.adoc, Clock Gap Threshold).
     */
    public static final Duration THRESHOLD = Duration.ofSeconds(LimitProperties.read(LIMITS, THRESHOLD_KEY));

    /** The bound of the in-memory ledger of kept spans. */
    static final int MAX_SPANS = 64;

    /**
     * The outcome of one {@link #observation()}: the ledger and whether that very read could not see the
     * sleep-counting clock. A caller reads it as one value, so another consumer's read cannot overwrite it.
     *
     * @param spans  the kept spans, oldest first
     * @param failed whether this read omitted its interval: it could not read the sleep-counting clock, or it had no
     *               baseline yet (a failed constructor read, whose first good read is no baseline either)
     * @since 0.1
     */
    public record Observation(List<SleepSpan> spans, boolean failed) {

        /** @throws NullPointerException if {@code spans} is {@code null} */
        public Observation {
            spans = List.copyOf(spans);
        }
    }

    private final Ticker awake;
    private final @Nullable Ticker sleepClock;
    private final Duration gap;
    private final Supplier<Instant> wall;
    private final long originNanos;
    private final Deque<SleepSpan> spans = new ArrayDeque<>();
    private @Nullable Reading previous;
    private boolean lastObservationFailed;

    /**
     * @param awake      the awake clock, the one that does not count while the machine sleeps
     * @param sleepClock the sleep-counting clock, or {@code null} when the platform offers none
     */
    public SleepSpanObserver(Ticker awake, @Nullable Ticker sleepClock) {
        this(awake, sleepClock, THRESHOLD, Instant::now);
    }

    SleepSpanObserver(Ticker awake, @Nullable Ticker sleepClock, Duration gap, Supplier<Instant> wall) {
        this.awake = Objects.requireNonNull(awake, "awake");
        this.sleepClock = sleepClock;
        this.gap = Objects.requireNonNull(gap, "gap");
        this.wall = Objects.requireNonNull(wall, "wall");
        this.originNanos = awake.read();
        if (sleepClock != null) {
            try {
                previous = new Reading(awake.read(), sleepClock.read(), wall.get());
            } catch (IllegalStateException _) {
                // no baseline yet; the first successful observe() establishes it
            }
        }
    }

    /**
     * Reads both clocks and the wall instant, keeps the span of a divergence that passes the threshold and returns the
     * ledger of kept spans.
     *
     * @return the kept spans, oldest first, immutable
     */
    public synchronized List<SleepSpan> observe() {
        return observation().spans();
    }

    /**
     * Reads both clocks and the wall instant and answers the ledger together with the outcome of this very read, so a
     * caller that must not anchor on an incomplete ledger reads its own outcome and never another caller's.
     *
     * @return this read's ledger and whether it could not read the sleep-counting clock
     */
    public synchronized Observation observation() {
        var nowWall = wall.get();
        var awakeNow = awake.read();
        var sleep = sleepClock;
        if (sleep == null) {
            lastObservationFailed = false;
            return new Observation(List.copyOf(spans), false);
        }
        long sleepNow;
        try {
            sleepNow = sleep.read();
        } catch (IllegalStateException _) {
            // a clock_gettime that fails after the probe is no span of this interval, never a thrown error
            lastObservationFailed = true;
            return new Observation(List.copyOf(spans), true);
        }
        var last = previous;
        if (last == null) {
            // no baseline yet: this read omits the interval since construction, so a caller must not anchor on it
            previous = new Reading(awakeNow, sleepNow, nowWall);
            lastObservationFailed = true;
            return new Observation(List.copyOf(spans), true);
        }
        lastObservationFailed = false;
        var divergence = Duration.ofNanos((sleepNow - last.sleepNanos()) - (awakeNow - last.awakeNanos()));
        if (divergence.compareTo(gap) > 0) {
            var observedAt = nowWall.isBefore(last.wall()) ? last.wall() : nowWall;
            keep(new SleepSpan(last.wall(), divergence, observedAt));
        }
        previous = new Reading(awakeNow, sleepNow, nowWall);
        return new Observation(List.copyOf(spans), false);
    }

    /**
     * @return whether the last {@link #observe()} omitted its interval — it could not read the sleep-counting clock, or
     *         it had no baseline yet; a caller that must not anchor on an incomplete ledger reads
     *         {@link #observation()} and never this field, which another consumer's read overwrites
     */
    boolean lastObservationFailed() {
        return lastObservationFailed;
    }

    /**
     * @return the awake clock in nanoseconds, monotonic; the anchor of the stalled hold's idle span
     */
    public long awakeNanos() {
        return awake.read();
    }

    /**
     * @return the awake time this observer has itself witnessed since its construction, in nanoseconds; the bound of a
     *         progress stamp that is still comparable to its clock
     */
    public long awakeLifetimeNanos() {
        return Math.max(0L, awake.read() - originNanos);
    }

    private void keep(SleepSpan span) {
        spans.addLast(span);
        while (spans.size() > MAX_SPANS) {
            spans.removeFirst();
        }
    }

    private record Reading(long awakeNanos, long sleepNanos, Instant wall) {
    }
}
