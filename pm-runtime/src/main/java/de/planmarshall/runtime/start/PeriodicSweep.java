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
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

import de.planmarshall.runtime.log.RuntimeLogMessages.ERROR;
import de.planmarshall.runtime.log.RuntimeLogMessages.INFO;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.metrics.MachineStoreSize;

/**
 * The periodic sweep of the runtime over the enrolled projects
 * (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc, Per-Project Recovery and Periodic Sweep): it
 * ticks at half the heartbeat threshold, stamps its heartbeat on the scheduled thread at every tick (a sweep built
 * without a registry stamps nothing), and, once the period has passed since the last run, runs each {@link SweepStep}
 * for each project of {@link EnrolledProjects}, with
 * the instant of the run as the first argument of the step ({@link PendingEntryRecordsSweep}), and measures the machine
 * store once through {@link MachineStoreSize} on every pass. The period is the
 * heartbeat threshold times the sweep multiple, both values of the module's {@code self-watch.properties}
 * ({@link RuntimeSelfWatch#SWEEP_PERIOD}), so one number controls the heartbeat and the sweep; the first run is one
 * period after the start. Nothing is removed by time: a step's evidence decides, never an age.
 * <p>
 * A project whose recovery has not finished is skipped in a run and taken up by the next; a project whose recovery
 * failed is skipped as well, because its stores wait for the integrity breach to be resolved. A failing step, one
 * that reports a failure or throws anything at all — the step runs inside {@code CompletableFuture.exceptionally}, which
 * receives every {@code Throwable} — is logged and stops neither the other steps nor the other projects. Each run logs
 * its counts. The scheduled run around those steps is contained for the three runtime exceptions its catch names
 * ({@code IllegalStateException}, {@code IllegalArgumentException}, {@code UncheckedIOException}); any other runtime
 * exception from a caller seam escapes and suppresses the task, and an {@code Error} ends it (the answer to question 1).
 * {@link #stop()} ends
 * the schedule for the drain and unregisters the heartbeat, so the drain
 * reports nothing late; a run in progress finishes. A scheduled run refreshes the heartbeat before each
 * project and each step without recording a stamp, so a run that outlasts the threshold is not judged late while the
 * gap statistics stay the tick cadence.
 *
 * @since 0.1
 */
public final class PeriodicSweep {

    private static final CuiLogger LOGGER = new CuiLogger(PeriodicSweep.class);

    private final EnrolledProjects enrolled;
    private final Predicate<String> recovered;
    private final List<SweepStep> steps;
    private final Clock clock;
    private final Ticker awake;
    private final @Nullable RuntimeSelfWatch selfWatch;
    private final MachineStoreSize diskUse;
    private @Nullable ScheduledFuture<?> schedule;
    private final AtomicReference<@Nullable Heartbeat> heartbeat = new AtomicReference<>();
    private long lastRunNanos;

    /**
     * The counts of one run.
     *
     * @param swept   the projects every step ran for without a failure
     * @param skipped the projects skipped because their recovery has not finished or failed
     * @param failed  the projects for which a step failed
     */
    public record Summary(int swept, int skipped, int failed) {
    }

    /**
     * @param enrolled  the enrolled projects
     * @param recovered whether the recovery of a project has finished without a failure, such as
     *                  {@link ProjectRecovery#isRecovered(String)}
     * @param steps     the sweep steps, run in this order
     * @param clock     the clock of a scheduled run
     * @param diskUse   the port that measures the machine store on every pass
     */
    public PeriodicSweep(EnrolledProjects enrolled, Predicate<String> recovered, List<SweepStep> steps, Clock clock,
            MachineStoreSize diskUse) {
        this(enrolled, recovered, steps, clock, new Ticker(), null, diskUse);
    }

    /**
     * @param enrolled  the enrolled projects
     * @param recovered whether the recovery of a project has finished without a failure, such as
     *                  {@link ProjectRecovery#isRecovered(String)}
     * @param steps     the sweep steps, run in this order
     * @param clock     the clock of a scheduled run
     * @param selfWatch the registry whose heartbeat the sweep stamps and whose awake clock it reads
     * @param diskUse   the port that measures the machine store on every pass
     */
    public PeriodicSweep(EnrolledProjects enrolled, Predicate<String> recovered, List<SweepStep> steps, Clock clock,
            RuntimeSelfWatch selfWatch, MachineStoreSize diskUse) {
        this(enrolled, recovered, steps, clock, Objects.requireNonNull(selfWatch, "selfWatch").ticker(), selfWatch,
                diskUse);
    }

    private PeriodicSweep(EnrolledProjects enrolled, Predicate<String> recovered, List<SweepStep> steps, Clock clock,
            Ticker awake, @Nullable RuntimeSelfWatch selfWatch, MachineStoreSize diskUse) {
        this.enrolled = Objects.requireNonNull(enrolled, "enrolled");
        this.recovered = Objects.requireNonNull(recovered, "recovered");
        this.steps = List.copyOf(steps);
        this.clock = Objects.requireNonNull(clock, "clock");
        this.awake = Objects.requireNonNull(awake, "awake");
        this.selfWatch = selfWatch;
        this.diskUse = Objects.requireNonNull(diskUse, "diskUse");
    }

    /**
     * Schedules a tick every {@link RuntimeSelfWatch#TICK} — half the heartbeat threshold — the first one a tick from
     * now. Every tick stamps the sweep's heartbeat; the steps run at the first tick at which the awake time since the
     * last run has reached {@link RuntimeSelfWatch#SWEEP_PERIOD}, so the first run is one period after the start. The
     * stamp of a tick needs no containment: it reads the awake clock and records a gap measurement, neither of which
     * opens a resource.
     *
     * @param executor the executor of the runs
     * @throws IllegalStateException if the sweep was started already
     */
    public synchronized void start(ScheduledExecutorService executor) {
        Objects.requireNonNull(executor, "executor");
        if (schedule != null) {
            throw new IllegalStateException("The periodic sweep was started already");
        }
        var watch = selfWatch;
        if (watch != null) {
            heartbeat.set(watch.heartbeat(HeartbeatName.PERIODIC_SWEEP));
        }
        lastRunNanos = awake.read();
        var tick = RuntimeSelfWatch.TICK.toMillis();
        schedule = executor.scheduleAtFixedRate(this::tick, tick, tick, TimeUnit.MILLISECONDS);
    }

    /**
     * One tick of the schedule, on the scheduled thread: stamps the sweep's heartbeat and runs the steps when the
     * awake time since the last run has reached the period. The run's start is recorded before it begins, so a run
     * that outlasts a tick is not followed by another on the next tick.
     */
    void tick() {
        var now = awake.read();
        var current = heartbeat.get();
        if (current != null) {
            current.stamp();
        }
        if (now - lastRunNanos < RuntimeSelfWatch.SWEEP_PERIOD.toNanos()) {
            return;
        }
        lastRunNanos = now;
        scheduledRun();
    }

    /**
     * One scheduled run. A scheduled task that throws suppresses every later execution, so the three runtime exceptions
     * the catch names — from the enrolled projects, the recovered predicate or the clock — are logged here and the
     * schedule stays alive; any other runtime exception escapes and suppresses the task, and an {@code Error} ends it
     * (the answer to question 1).
     */
    void scheduledRun() {
        try {
            runOnce(clock.instant(), true);
        } catch (IllegalStateException | IllegalArgumentException | UncheckedIOException failed) {
            LOGGER.error(failed, ERROR.PERIODIC_SWEEP_RUN_FAILED, failed);
        }
    }

    /**
     * Ends the schedule, for the drain, and unregisters the sweep's heartbeat, so the drain reports nothing late; a run
     * in progress finishes, and no other starts. Stopping a sweep that was not started or was stopped does nothing.
     */
    public synchronized void stop() {
        if (schedule != null) {
            schedule.cancel(false);
        }
        var current = heartbeat.getAndSet(null);
        var watch = selfWatch;
        if (current != null && watch != null) {
            watch.unregister(current.name());
        }
    }

    /**
     * Runs every step for every enrolled project whose recovery has finished. An operator-driven run refreshes
     * nothing: if it stamped, it would keep a hung scheduled run's heartbeat alive. The scheduled run refreshes the
     * heartbeat between its projects and steps (ADR 020).
     *
     * @param now the instant of the run, which a step's records carry
     * @return the counts of the run
     */
    public Summary runOnce(Instant now) {
        return runOnce(now, false);
    }

    /**
     * @param now               the instant of the run, which a step's records carry
     * @param refreshHeartbeat  whether the run refreshes the sweep heartbeat before each project and each step, so a
     *                          run longer than the threshold is not judged late while the gap statistics stay the tick
     *                          cadence (the answer to question 2, reading A)
     * @return the counts of the run
     */
    private Summary runOnce(Instant now, boolean refreshHeartbeat) {
        Objects.requireNonNull(now, "now");
        var swept = 0;
        var skipped = 0;
        var failed = 0;
        for (var projectId : enrolled.projectIds()) {
            if (refreshHeartbeat) {
                touchHeartbeat();
            }
            if (!recovered.test(projectId)) {
                LOGGER.debug("Periodic sweep skips project '%s': its recovery has not finished", projectId);
                skipped++;
            } else if (sweep(projectId, now, refreshHeartbeat)) {
                swept++;
            } else {
                failed++;
            }
        }
        if (!sweepMachineSteps(now, refreshHeartbeat)) {
            failed++;
        }
        if (refreshHeartbeat) {
            touchHeartbeat();
        }
        diskUse.measure();
        LOGGER.info(INFO.PERIODIC_SWEEP_FINISHED, swept, skipped, failed);
        return new Summary(swept, skipped, failed);
    }

    private boolean sweepMachineSteps(Instant at, boolean refreshHeartbeat) {
        var clean = true;
        for (var step : steps) {
            if (step.name() != SweepStep.Name.CLEANUP_CHECK) {
                continue;
            }
            if (refreshHeartbeat) {
                touchHeartbeat();
            }
            var outcome = execute(step, "machine", at);
            if (outcome instanceof RecoveryStep.Outcome.Failed(var reason)) {
                LOGGER.warn(WARN.PERIODIC_SWEEP_STEP_FAILED, "machine", step.name(), reason);
                clean = false;
            }
        }
        return clean;
    }

    private static RecoveryStep.Outcome execute(SweepStep step, String projectId, Instant at) {
        // The step runs on the calling thread; whatever it throws, a store refusal, an I/O failure or a broken
        // contract, reaches the future's handler and becomes a failed outcome of this step alone
        return CompletableFuture.supplyAsync(() -> step.run(projectId, at), Runnable::run)
                .exceptionally(thrown -> new RecoveryStep.Outcome.Failed("the step threw " + cause(thrown)))
                .join();
    }

    /**
     * Refreshes the sweep heartbeat between the projects and the steps of a scheduled run, so a run longer than the
     * threshold is not judged late by the watchdog (the answer to question 2, reading A).
     */
    private void touchHeartbeat() {
        var current = heartbeat.get();
        if (current != null) {
            current.touch();
        }
    }

    /** @return whether every step ran for the project without a failure */
    private boolean sweep(String projectId, Instant at, boolean refreshHeartbeat) {
        var clean = true;
        for (var step : steps) {
            if (step.name() == SweepStep.Name.CLEANUP_CHECK) {
                continue;
            }
            if (refreshHeartbeat) {
                touchHeartbeat();
            }
            var outcome = execute(step, projectId, at);
            if (outcome instanceof RecoveryStep.Outcome.Failed(var reason)) {
                LOGGER.warn(WARN.PERIODIC_SWEEP_STEP_FAILED, projectId, step.name(), reason);
                clean = false;
            }
        }
        return clean;
    }

    private static Throwable cause(Throwable thrown) {
        return thrown instanceof CompletionException && thrown.getCause() != null ? thrown.getCause() : thrown;
    }
}
