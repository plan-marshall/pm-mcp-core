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
import de.cuioss.tools.logging.CuiLogger;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.LimitProperties;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;

/**
 * The registry of the runtime's heartbeats and their watchdog
 * (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc, Runtime Self-Watch).
 * <p>
 * The heartbeats are taken by a closed name, the drive loop's and the periodic sweep's; the assembly stamps the drive
 * loop through {@link #heartbeat(HeartbeatName)} and the sweep stamps its own on every tick. A watchdog thread of its
 * own — one daemon thread, never the sweep's executor, so a hung sweep cannot silence it — checks every tick, half the
 * heartbeat threshold: a heartbeat older than the threshold whose episode has no dump yet is dumped once, naming the
 * heartbeat, the age since its last stamp, its last sweep touch or its registration, the thread of the last stamp, the
 * gap percentiles and the stacks of every platform thread (a virtual thread is not in
 * {@code Thread.getAllStackTraces()}; ADR <code>runtime-start/022</code>).
 * Nothing is stopped or restarted, and nothing is written into the model-facing representation.
 * <p>
 * {@link #late()} is the read of the late heartbeats and the age since each one's last stamp or touch, which the status
 * report consumes
 * for "not responding". The age is read through the {@link Ticker} the registry is constructed with; the production one
 * is the awake clock, so the time the machine slept does not count. Both the threshold and the multiple the periodic
 * sweep derives its period from are values of the module's {@code self-watch.properties}; a tick is half the threshold.
 * <p>
 * {@link #start()} and {@link #stop()} are what the assembly calls at the start and in the drain; a stopped watchdog
 * writes nothing and ends its thread, and a {@code start()} after the thread ended replaces it. A check that throws one
 * of the runtime exceptions the containment names — {@code IllegalStateException}, {@code IllegalArgumentException},
 * {@code UncheckedIOException} — while rendering the dump or handing the record to the log is logged and the next tick
 * checks again; an {@code Error} is not contained and ends the watchdog, which a later {@code start()} replaces (the
 * answer to question 1).
 *
 * @since 0.1
 */
public final class RuntimeSelfWatch {

    private static final CuiLogger LOGGER = new CuiLogger(RuntimeSelfWatch.class);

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
    public static final Duration THRESHOLD = threshold(LimitProperties.read(LIMITS, THRESHOLD_KEY));

    /** The multiple of the threshold that the periodic sweep period is. */
    public static final int SWEEP_MULTIPLE = sweepMultiple(LimitProperties.readInt(LIMITS, MULTIPLE_KEY));

    /**
     * The period of the periodic sweep, the heartbeat threshold times the sweep multiple
     * (doc/specification/timeouts/02-runtime-leases-operator-web.adoc, Periodic Runtime Sweep Interval).
     */
    public static final Duration SWEEP_PERIOD = THRESHOLD.multipliedBy(SWEEP_MULTIPLE);

    /** The tick of the watchdog and of the sweep's schedule: half the heartbeat threshold. */
    public static final Duration TICK = THRESHOLD.dividedBy(2);

    /** The name of the watchdog thread, which a thread dump shows. */
    static final String WATCHDOG_THREAD = "pm-runtime-self-watch";

    /** The bound of the join of the watchdog thread in {@link #stop()}. */
    private static final long STOP_JOIN_MILLIS = 5_000L;

    /**
     * @param seconds the threshold in seconds
     * @return the threshold
     * @throws IllegalStateException if the value is below one second, which would make the tick a busy loop
     */
    private static Duration threshold(long seconds) {
        if (seconds < 1L) {
            throw new IllegalStateException(
                    "the limit '" + THRESHOLD_KEY + "' of '" + LIMITS + "' must be at least 1: " + seconds);
        }
        return Duration.ofSeconds(seconds);
    }

    /**
     * @param multiple the multiple of the threshold
     * @return the multiple
     * @throws IllegalStateException if the value is below one, which would leave the sweep no period at all
     */
    private static int sweepMultiple(int multiple) {
        if (multiple < 1) {
            throw new IllegalStateException(
                    "the limit '" + MULTIPLE_KEY + "' of '" + LIMITS + "' must be at least 1: " + multiple);
        }
        return multiple;
    }

    private final Ticker awakeClock;
    private final Consumer<Heartbeat.Late> dumper;
    private final Duration watchTick;
    private final Map<HeartbeatName, Heartbeat> heartbeats = new ConcurrentHashMap<>();
    private final AtomicBoolean running = new AtomicBoolean();
    private final AtomicReference<@Nullable Thread> watchdog = new AtomicReference<>();
    private final AtomicReference<@Nullable Thread> lastStarted = new AtomicReference<>();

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
        this(ticker, null);
    }

    /**
     * @param ticker the awake clock the age of every heartbeat is read through
     * @param dumper the writer of a late episode's dump, or {@code null} for the logging dump; a test passes a writer
     *               that throws to pin the retry of an unacknowledged episode
     */
    RuntimeSelfWatch(Ticker ticker, @Nullable Consumer<Heartbeat.Late> dumper) {
        this(ticker, dumper, TICK);
    }

    /**
     * @param ticker the awake clock the age of every heartbeat is read through
     * @param dumper the writer of a late episode's dump, or {@code null} for the logging dump
     * @param tick   the wait of one watchdog pass, {@link #TICK} in production; a test shortens it to pin the loop
     *               without waiting for the production tick
     */
    RuntimeSelfWatch(Ticker ticker, @Nullable Consumer<Heartbeat.Late> dumper, Duration tick) {
        this.awakeClock = Objects.requireNonNull(ticker, "ticker");
        this.dumper = dumper == null ? this::dump : dumper;
        this.watchTick = Objects.requireNonNull(tick, "tick");
    }

    /**
     * Takes the heartbeat of a closed name, registering it on first use. The registration instant is the age of a
     * heartbeat that was never stamped.
     *
     * @param name the heartbeat
     * @return the handle to stamp
     */
    public Heartbeat heartbeat(HeartbeatName name) {
        Objects.requireNonNull(name, "name");
        return heartbeats.computeIfAbsent(name, other -> new Heartbeat(other, awakeClock, THRESHOLD));
    }

    /**
     * Starts the watchdog: one daemon thread of its own, checking every tick. A registry that runs keeps its thread; a
     * registry that was stopped, or whose thread ended, starts a new one.
     */
    public synchronized void start() {
        running.set(true);
        var current = watchdog.get();
        if (current != null && current.isAlive()) {
            return;
        }
        var thread = Thread.ofPlatform().daemon(true).name(WATCHDOG_THREAD).unstarted(this::watch);
        watchdog.set(thread);
        lastStarted.set(thread);
        thread.start();
    }

    /**
     * Arms the registry without its watchdog thread, for a test that drives the awake clock and calls {@link #check()}
     * itself. A stopped registry checks nothing, armed or not.
     */
    void arm() {
        running.set(true);
    }

    /**
     * Stops the watchdog and ends its thread: the thread is interrupted out of its wait of one tick and joined. A
     * stopped watchdog writes nothing. Stopping a stopped registry does nothing.
     */
    public synchronized void stop() {
        running.set(false);
        var thread = watchdog.getAndSet(null);
        if (thread == null) {
            return;
        }
        thread.interrupt();
        try {
            thread.join(STOP_JOIN_MILLIS);
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Runs one watchdog check by hand, for a test that drives the awake clock itself. A stopped watchdog checks nothing.
     * A heartbeat whose report throws one of the three runtime exceptions the catch names ({@code IllegalStateException},
     * {@code IllegalArgumentException}, {@code UncheckedIOException}) is logged, and the other heartbeats are still
     * checked; its episode stays unacknowledged, so the next tick reports it again. Any other unchecked exception and any
     * {@link Error} is not caught: it ends the watchdog thread, and the next {@link #start()} replaces the dead thread
     * (the answer to question 1, reading A).
     */
    void check() {
        if (!running.get()) {
            return;
        }
        for (var heartbeat : active()) {
            try {
                report(heartbeat);
            } catch (IllegalStateException | IllegalArgumentException | UncheckedIOException failed) {
                LOGGER.warn(failed, WARN.SELF_WATCH_CHECK_FAILED, failed);
            }
        }
    }

    private void report(Heartbeat heartbeat) {
        heartbeat.check().ifPresent(late -> {
            dumper.accept(late);
            heartbeat.reported(late);
        });
    }

    /**
     * @return the late heartbeats with the age since each one's last stamp or touch, in the order of
     *         {@link HeartbeatName}
     */
    public List<LateHeartbeat> late() {
        var late = new ArrayList<LateHeartbeat>();
        for (var heartbeat : active()) {
            heartbeat.late().ifPresent(late::add);
        }
        return List.copyOf(late);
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
        return awakeClock;
    }

    /**
     * @return whether the thread the last {@link #start()} created is alive. The reference is kept across {@link #stop()},
     *         so the answer says whether the join really ended the thread and not merely that `stop()` unregistered it.
     */
    boolean watchdogAlive() {
        var thread = lastStarted.get();
        return thread != null && thread.isAlive();
    }

    /**
     * @return the thread the last {@link #start()} created, for a test that pins its name and its daemon flag
     */
    @Nullable
    Thread watchdogThread() {
        return lastStarted.get();
    }

    private List<Heartbeat> active() {
        var active = new ArrayList<Heartbeat>(heartbeats.size());
        for (var name : HeartbeatName.values()) {
            var heartbeat = heartbeats.get(name);
            if (heartbeat != null) {
                active.add(heartbeat);
            }
        }
        return active;
    }

    private void watch() {
        while (running.get()) {
            try {
                Thread.sleep(watchTick.toMillis());
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
                break;
            }
            check();
        }
        // Only the thread that is still registered as the watchdog may end the watch: a stop whose join bound expired
        // leaves its thread to finish here, and a replacement started meanwhile must not be silenced by it.
        if (watchdog.compareAndSet(Thread.currentThread(), null)) {
            running.set(false);
        }
    }

    private void dump(Heartbeat.Late late) {
        var snapshot = late.snapshot();
        var gaps = snapshot.gaps();
        var lastThread = late.lastThread();
        LOGGER.warn(WARN.SELF_WATCH_HEARTBEAT_LATE, snapshot.name(), snapshot.age().toMillis(),
                lastThread == null ? "<never stamped>" : lastThread,
                gaps.p50().toMillis(), gaps.p95().toMillis(), gaps.p99().toMillis(), gaps.sampleCount(),
                threadDump());
    }

    /** @return the dump of every thread's stack, each entry on its own line, opened by a line separator */
    private static String threadDump() {
        var dump = new StringBuilder(System.lineSeparator());
        Thread.getAllStackTraces().entrySet().stream()
                .sorted(Comparator.comparing(entry -> entry.getKey().getName()))
                .forEach(entry -> {
                    var thread = entry.getKey();
                    dump.append('"').append(thread.getName()).append("\" [").append(thread.getState())
                            .append(thread.isDaemon() ? ", daemon]" : "]").append(System.lineSeparator());
                    for (var frame : entry.getValue()) {
                        dump.append("    at ").append(frame).append(System.lineSeparator());
                    }
                });
        return dump.toString();
    }

    /**
     * One late heartbeat: what it is called and the age since its last stamp or touch.
     *
     * @param name the heartbeat
     * @param age  the awake time since its last stamp or the last touch of a running sweep, or since its registration
     *             while it was never stamped
     */
    public record LateHeartbeat(HeartbeatName name, Duration age) {
    }
}
