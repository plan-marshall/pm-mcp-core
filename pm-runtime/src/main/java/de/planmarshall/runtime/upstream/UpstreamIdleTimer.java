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
 * the injected {@link InstantSource} and schedules the single action on the injected {@link WorkerTimers}; a call
 * ({@link #touch()}) cancels the pending action and schedules the next at the new deadline, and {@link #cancel()} ends
 * the timer with the instance. A timer that wakes before its deadline schedules the remaining time again, so a timer
 * that fires early never ends a live instance.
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

    /** Resets the deadline to the current instant plus the timeout; a call is the caller's stream activity. */
    public synchronized void touch() {
        if (active) {
            arm();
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
        boolean expire;
        synchronized (this) {
            if (!active || deadline == null) {
                return;
            }
            var now = clock.instant();
            if (now.isBefore(deadline)) {
                pending = timers.schedule(deadline, this::expired);
                return;
            }
            active = false;
            pending = null;
            expire = true;
        }
        if (expire) {
            onExpired.run();
        }
    }
}
