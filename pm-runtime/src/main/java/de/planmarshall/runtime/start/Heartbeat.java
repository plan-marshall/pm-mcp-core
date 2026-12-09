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

import de.cuioss.tools.concurrent.RingBuffer;
import de.cuioss.tools.concurrent.RingBufferStatistics;
import de.cuioss.tools.concurrent.Ticker;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;

/**
 * One heartbeat of the runtime's self-watch: the handle a caller stamps on every pass, and the state the watchdog judges
 * (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc, Runtime Self-Watch).
 * <p>
 * A stamp records the instant of the awake clock the registry was built with, counts an episode, remembers the name of
 * the stamping thread and records the awake gap to the previous stamp in milliseconds. The age of the heartbeat is the
 * awake time since its last stamp or the last touch, or since its registration while it was never stamped, so the time
 * the machine slept does not count. Each stamp ends the episode, and so does a touch of the periodic sweep's run: a
 * heartbeat that is late again after its next stamp or touch is a new episode and is dumped again.
 * <p>
 * The state has several writers — the drive loop, the sweep's scheduled thread and the watchdog — so every read and
 * write of it is serialized on the handle. The handle is obtained from {@link RuntimeSelfWatch#heartbeat(HeartbeatName)}
 * and never constructed by a caller.
 *
 * @since 0.1
 * @see RuntimeSelfWatch
 */
public final class Heartbeat {

    /** The number of gaps the statistics of a heartbeat are computed over. */
    static final int GAP_CAPACITY = 64;

    private final HeartbeatName name;
    private final Ticker ticker;
    private final Duration threshold;
    private final long registeredNanos;
    private final RingBuffer gaps = new RingBuffer(GAP_CAPACITY, TimeUnit.MILLISECONDS);
    private long lastStampNanos;
    private long freshnessNanos;
    private boolean stamped;
    private boolean fresh;
    private long stamps;
    private long episodes;
    private long dumpedEpisodes = -1L;
    private @Nullable String lastThread;

    Heartbeat(HeartbeatName name, Ticker ticker, Duration threshold) {
        this.name = Objects.requireNonNull(name, "name");
        this.ticker = Objects.requireNonNull(ticker, "ticker");
        this.threshold = Objects.requireNonNull(threshold, "threshold");
        registeredNanos = ticker.read();
    }

    /**
     * @return the heartbeat this handle stamps
     */
    public HeartbeatName name() {
        return name;
    }

    /**
     * Stamps the heartbeat at the instant of the awake clock: the pass of the drive loop or the tick of the periodic
     * sweep.
     */
    public void stamp() {
        synchronized (this) {
            var now = ticker.read();
            if (stamped) {
                gaps.recordMeasurement(TimeUnit.NANOSECONDS.toMillis(now - lastStampNanos));
            }
            lastStampNanos = now;
            freshnessNanos = now;
            stamped = true;
            fresh = true;
            stamps++;
            episodes++;
            lastThread = Thread.currentThread().getName();
        }
    }

    /**
     * @return the snapshot of the heartbeat: its name, the age since its last stamp or touch and the gap statistics of
     *         its stamps
     */
    public Snapshot snapshot() {
        synchronized (this) {
            return new Snapshot(name, age(), gaps.getStatistics());
        }
    }

    /**
     * The read of one heartbeat: what it is called, how old its last stamp or touch is, and the gaps between its stamps.
     *
     * @param name the heartbeat
     * @param age  the awake time since the last stamp or the last touch of a running sweep, or since the registration
     *             while it was never stamped
     * @param gaps the gap statistics of the stamps, in milliseconds
     */
    public record Snapshot(HeartbeatName name, Duration age, RingBufferStatistics gaps) {
    }

    /**
     * A heartbeat that is late and whose episode has not been dumped yet, with the thread that stamped it last and the
     * episode the report belongs to.
     *
     * @param snapshot   the read of the heartbeat
     * @param lastThread the name of the thread that stamped last, or {@code null} while it was never stamped
     * @param episode    the episode counter the report was raised for
     */
    record Late(Snapshot snapshot, @Nullable String lastThread, long episode) {
    }

    /**
     * @return the number of stamps this heartbeat has taken; a touch is not a stamp
     */
    long stamps() {
        synchronized (this) {
            return stamps;
        }
    }

    /**
     * @return the late heartbeat to dump, once per episode, or empty while the age is within the threshold (an age
     *         exactly at the threshold is not late) or the episode has been dumped. The episode is not marked here:
     *         {@link #reported(Late)} acknowledges it once the record was written, so a report that fails is retried
     *         at the next check. A stamp or a touch of the sweep's run ends the episode, so a late heartbeat after
     *         either is a new episode and is dumped again.
     */
    Optional<Late> check() {
        synchronized (this) {
            var age = age();
            if (age.compareTo(threshold) <= 0 || dumpedEpisodes == episodes) {
                return Optional.empty();
            }
            return Optional.of(new Late(new Snapshot(name, age, gaps.getStatistics()), lastThread, episodes));
        }
    }

    /**
     * Acknowledges the episode of a report that was written. A stamp taken between the report and this call ends a new
     * episode, so only the captured episode is marked.
     *
     * @param late the report that was written
     */
    void reported(Late late) {
        synchronized (this) {
            dumpedEpisodes = late.episode();
        }
    }

    /**
     * Refreshes the age of the heartbeat and ends the episode as {@link #stamp()} does, without recording a stamp and
     * without touching the gap anchor: the sweep's run touches it before each project and each step, so a run that
     * outlasts the threshold is not judged late, while the gap statistics stay the cadence of the scheduled stamps. A
     * touch ends the episode, so a hang after it is dumped again: a run that hangs repeatedly writes one dump per hang
     * (ADR 020, the amendment of 2026-12-08).
     */
    void touch() {
        synchronized (this) {
            freshnessNanos = ticker.read();
            fresh = true;
            episodes++;
        }
    }

    /**
     * @return the heartbeat while its age passes the threshold, whatever its episode was already dumped. A stamp or a
     *         touch of the sweep's run ends the episode; this read is not damped by the episode, so a heartbeat whose
     *         age passes the threshold is reported however often it is read.
     */
    synchronized Optional<RuntimeSelfWatch.LateHeartbeat> late() {
        var age = age();
        return age.compareTo(threshold) > 0
                ? Optional.of(new RuntimeSelfWatch.LateHeartbeat(name, age))
                : Optional.empty();
    }

    private Duration age() {
        var anchor = fresh ? freshnessNanos : registeredNanos;
        return Duration.ofNanos(Math.max(0L, ticker.read() - anchor));
    }
}
