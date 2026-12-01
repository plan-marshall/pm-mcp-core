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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import de.planmarshall.core.config.LimitProperties;

/**
 * The registry of the runtime's heartbeats and their watchdog
 * (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc, Runtime Self-Watch).
 * <p>
 * The heartbeats are taken by a closed name, the drive loop's and the periodic sweep's; the assembly stamps the drive
 * loop through {@link #heartbeat(HeartbeatName)} and the sweep stamps its own on every tick. A watchdog thread of its
 * own — one daemon thread, never the sweep's executor, so a hung sweep cannot silence it — checks every tick, half the
 * heartbeat threshold: a heartbeat older than the threshold whose episode has no dump yet is dumped once, naming the
 * heartbeat, the age of its last stamp, the thread that stamped last, the gap percentiles and the stacks of every
 * thread. Nothing is stopped or restarted, and nothing is written into the model-facing representation.
 * <p>
 * {@link #late()} is the read of the late heartbeats and the age of each last stamp, which the status report consumes
 * for "not responding". The age is read through the {@link Ticker} the registry is constructed with; the production one
 * is the awake clock, so the time the machine slept does not count. Both the threshold and the multiple the periodic
 * sweep derives its period from are values of the module's {@code self-watch.properties}; a tick is half the threshold.
 * <p>
 * {@link #start()} and {@link #stop()} are what the assembly calls at the start and in the drain; a stopped watchdog
 * writes nothing and ends its thread.
 *
 * @since 0.1
 */
public final class RuntimeSelfWatch {

    /** The classpath location of the self-watch values. */
    static final String LIMITS = "/de/planmarshall/runtime/start/self-watch.properties";

    /** The key of the heartbeat threshold in seconds. */
    static final String THRESHOLD_KEY = "pm.runtime.heartbeat-threshold-seconds";

    /** The key of the multiple the periodic sweep period is derived with. */
    static final String MULTIPLE_KEY = "pm.runtime.sweep-multiple";

    /**
     * The heartbeat threshold, read from {@link #LIMITS} when the class loads
     * (doc/specification/timeouts/02-runtime-leases-operator-web.adoc, Heartbeat Threshold).
     */
    public static final Duration THRESHOLD = Duration.ofSeconds(LimitProperties.read(LIMITS, THRESHOLD_KEY));

    /** The multiple of the threshold that the periodic sweep period is. */
    public static final int SWEEP_MULTIPLE = LimitProperties.readInt(LIMITS, MULTIPLE_KEY);

    /**
     * The period of the periodic sweep, the heartbeat threshold times the sweep multiple
     * (doc/specification/timeouts/02-runtime-leases-operator-web.adoc, Periodic Runtime Sweep Interval).
     */
    public static final Duration SWEEP_PERIOD = THRESHOLD.multipliedBy(SWEEP_MULTIPLE);

    /** The tick of the watchdog and of the sweep's schedule: half the heartbeat threshold. */
    public static final Duration TICK = THRESHOLD.dividedBy(2);

    private final Ticker ticker;
    private final Map<HeartbeatName, Heartbeat> heartbeats = new ConcurrentHashMap<>();

    /**
     * Builds the registry on the awake clock.
     */
    public RuntimeSelfWatch() {
        this(new Ticker());
    }

    /**
     * @param ticker the awake clock the age of every heartbeat is read through
     */
    RuntimeSelfWatch(Ticker ticker) {
        this.ticker = Objects.requireNonNull(ticker, "ticker");
    }

    /**
     * Takes the heartbeat of a closed name, registering it on first use.
     *
     * @param name the heartbeat
     * @return the handle to stamp
     */
    public Heartbeat heartbeat(HeartbeatName name) {
        Objects.requireNonNull(name, "name");
        return heartbeats.computeIfAbsent(name, n -> new Heartbeat(n));
    }

    /**
     * Starts the watchdog: one daemon thread of its own, checking every tick. Starting a started registry does nothing.
     */
    public void start() {
    }

    /**
     * Stops the watchdog and ends its thread. Stopping a stopped registry does nothing.
     */
    public void stop() {
    }

    /**
     * Runs one watchdog check by hand, for a test that drives the awake clock itself.
     */
    void check() {
    }

    /**
     * @return the late heartbeats with the age of each last stamp, in the order of {@link HeartbeatName}
     */
    public List<LateHeartbeat> late() {
        return List.of();
    }

    /**
     * Removes a heartbeat from the watchdog, so the drain reports nothing late for a schedule that ended.
     *
     * @param name the heartbeat to unregister
     */
    void unregister(HeartbeatName name) {
        heartbeats.remove(name);
    }

    /**
     * @return the awake clock the age of every heartbeat is read through
     */
    Ticker ticker() {
        return ticker;
    }

    /**
     * @return whether the watchdog thread of this registry is alive
     */
    boolean watchdogAlive() {
        return false;
    }

    /**
     * One late heartbeat: what it is called and the age of its last stamp.
     *
     * @param name the heartbeat
     * @param age  the awake time since its last stamp, or since its registration while it was never stamped
     */
    public record LateHeartbeat(HeartbeatName name, Duration age) {
    }
}
