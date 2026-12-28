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

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.runtime.worker.WorkerTimers;

/**
 * The idle timeout of one {@code shared} local upstream MCP server instance (Timeouts § Local MCP Server Idle Timeout):
 * the fixed compiled {@value #IDLE_TIMEOUT_SECONDS} seconds without a call to the instance. It measures the deadline on
 * the injected {@link InstantSource} and schedules the single action on the injected {@link WorkerTimers}; a read or
 * a write ({@link #touch()}) moves the deadline to its instant plus the timeout, and {@link #cancel()} ends the timer
 * with the instance. A scheduled action that wakes before the deadline schedules the remaining time again, so a timer
 * that fires early neither ends a live instance nor needs a new task on every call.
 * <p>
 * A call in flight holds the timer (ADR runtime-upstream/005): between {@link #callBegan()} and {@link #callEnded()}
 * the timer does not expire, however long the call takes, and the timeout runs again from the end of the last call.
 * The calls are counted, because calls to one instance may overlap. A wake-up that finds a call in flight schedules
 * nothing; the end of the last call schedules the new deadline.
 * <p>
 * The expiry action runs on the thread of the timers and must not block it: the instance hands its end to a thread of
 * its own.
 * <p>
 * The value is a compiled constant and no configuration key: the machine's key table does not gain one.
 *
 * @since 0.1
 */
public final class UpstreamIdleTimer {

    /** The fixed compiled idle timeout in seconds. */
    public static final long IDLE_TIMEOUT_SECONDS = 900;

    /** The fixed compiled idle timeout. */
    public static final Duration IDLE_TIMEOUT = Duration.ofSeconds(IDLE_TIMEOUT_SECONDS);

    private final InstantSource clock;
    private final WorkerTimers timers;
    private final Duration timeout;
    private final Runnable onExpired;

    private WorkerTimers.@Nullable Cancellable pending;
    private @Nullable Instant deadline;
    private boolean active;
    private int callsInFlight;

    /**
     * @param clock      the clock the deadline is measured on
     * @param timers     the timers the deadline is scheduled on
     * @param timeout    the idle timeout; positive
     * @param onExpired  the action that ends the instance when the deadline passed without a call
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the timeout is zero or negative
     */
    public UpstreamIdleTimer(InstantSource clock, WorkerTimers timers, Duration timeout, Runnable onExpired) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.timers = Objects.requireNonNull(timers, "timers");
        this.timeout = Objects.requireNonNull(timeout, "timeout");
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("The idle timeout must be positive: " + timeout);
        }
        this.onExpired = Objects.requireNonNull(onExpired, "onExpired");
    }

    /** Starts the timer at the call's own instant; a timer already running keeps its deadline. */
    public synchronized void start() {
        if (active) {
            return;
        }
        active = true;
        arm();
    }

    /** @return whether the timer runs: it was started and has neither expired nor been cancelled since */
    synchronized boolean running() {
        return active;
    }

    /** Moves the deadline to the current instant plus the timeout without scheduling a new task. */
    public synchronized void touch() {
        if (active) {
            deadline = clock.instant().plus(timeout);
        }
    }

    /**
     * Counts a call to the instance that is now in flight: the timer does not expire until every counted call ended.
     *
     * @return {@code true} when the call is counted; {@code false} when the timer is not running, because it expired
     *         or was cancelled, and the instance it belongs to is ending
     */
    public synchronized boolean callBegan() {
        if (!active) {
            return false;
        }
        callsInFlight++;
        return true;
    }

    /**
     * Ends one counted call and moves the deadline to the current instant plus the timeout. When it was the last call
     * in flight and the wake-up passed during the call, the deadline is scheduled again.
     */
    public synchronized void callEnded() {
        if (callsInFlight == 0) {
            return;
        }
        callsInFlight--;
        if (!active) {
            return;
        }
        var at = clock.instant().plus(timeout);
        deadline = at;
        if (callsInFlight == 0 && pending == null) {
            pending = timers.schedule(at, this::expired);
        }
    }

    /** Cancels the timer; a running instance ends no further instance through this timer. */
    public synchronized void cancel() {
        active = false;
        if (pending != null) {
            pending.cancel();
            pending = null;
        }
        deadline = null;
    }

    private void arm() {
        if (pending != null) {
            pending.cancel();
        }
        var at = clock.instant().plus(timeout);
        deadline = at;
        pending = timers.schedule(at, this::expired);
    }

    private void expired() {
        synchronized (this) {
            if (!active || deadline == null) {
                return;
            }
            if (callsInFlight > 0) {
                pending = null;
                return;
            }
            var now = clock.instant();
            if (now.isBefore(deadline)) {
                pending = timers.schedule(deadline, this::expired);
                return;
            }
            active = false;
            pending = null;
        }
        onExpired.run();
    }
}
