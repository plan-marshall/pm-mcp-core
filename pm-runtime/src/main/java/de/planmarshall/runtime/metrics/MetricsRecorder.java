/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.metrics;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import de.planmarshall.core.config.MetricKind;
import de.planmarshall.core.config.MetricTag;
import de.planmarshall.core.config.MetricValue;
import de.planmarshall.core.config.MetricsRegistry;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.PauseSlices;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SleepSpan;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WaitRow;

/**
 * The recording of the runtime's figures where they happen (Runtime Lifecycle Specification § The Runtime's Metrics):
 * the waits, the work in flight, the queue's depth, the drain, the locks and leases, and the machine's store size.
 * <p>
 * A wait is opened when it begins and ended when it ends: the end appends the {@code wait} rows of the interval — its
 * own row, and the {@code paused} slice of every sleep span the interval crossed ({@link PauseSlices}) — through the
 * plan's {@link MetricsStore} inside the caller's scope transaction, and counts each of them into the registry's
 * {@code work.waits}. A wait still open appends nothing, and the intervals this recorder owns are {@link WaitReason#BUILD},
 * {@link WaitReason#MODEL_JOB} and {@link WaitReason#GIT}; the rows of the other reasons belong to their owners
 * (ADR {@code core-store/108}).
 * <p>
 * The count and the rows are not atomic with the caller's commit: the rows reach the store when the caller commits, while
 * the counter is advanced in the {@code end} call. An abandoned transaction therefore leaves a count the store does not
 * hold, and the handle is closed; {@link #restore()} rebuilds the count from the rows at the next start, which removes it.
 * A commit-outcome seam on the scope transaction would close the window earlier; no such seam exists today.
 * <p>
 * The gauges are set from the state the caller recovered: {@link #restore()} counts the waits the plan's store already
 * holds, so a start rebuilds the figure from the store instead of resetting it. A figure whose owner has not landed —
 * the held state of {@code work.scopes} and the paused state of the work figures — is never set, and reads
 * {@code unavailable}.
 *
 * @since 0.1
 */
public final class MetricsRecorder {

    private static final String HELD = "held";
    private static final String PAUSED = "paused";

    private final MetricsRegistry registry;
    private final MetricsStore store;
    private final Supplier<List<SleepSpan>> sleepSpans;
    private final Clock clock;

    /**
     * @param registry   the registry the figures are recorded into
     * @param store      the metrics store of the plan whose waits are recorded
     * @param sleepSpans the kept sleep spans of the runtime, as the observer answers them
     */
    public MetricsRecorder(MetricsRegistry registry, MetricsStore store, Supplier<List<SleepSpan>> sleepSpans) {
        this(registry, store, sleepSpans, Clock.systemUTC());
    }

    /**
     * @param registry   the registry the figures are recorded into
     * @param store      the metrics store of the plan whose waits are recorded
     * @param sleepSpans the kept sleep spans of the runtime
     * @param clock      the clock the waits' start and end are taken from
     */
    MetricsRecorder(MetricsRegistry registry, MetricsStore store, Supplier<List<SleepSpan>> sleepSpans, Clock clock) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.store = Objects.requireNonNull(store, "store");
        this.sleepSpans = Objects.requireNonNull(sleepSpans, "sleepSpans");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Opens a wait of one of the reasons this plan owns.
     *
     * @param reason the wait's reason
     * @param phase  the phase of the creating state
     * @return the open wait
     */
    public WaitHandle beginWait(WaitReason reason, MetricsRow.Phase phase) {
        Objects.requireNonNull(reason, "reason");
        if (reason != WaitReason.BUILD && reason != WaitReason.MODEL_JOB && reason != WaitReason.GIT) {
            throw new IllegalArgumentException(
                    "The reason '%s' is another owner's: this plan records build, model_job and git"
                            .formatted(reason.wireName()));
        }
        return new WaitHandle(reason, Objects.requireNonNull(phase, "phase"), clock.instant());
    }

    /**
     * Counts the waits the plan's store already holds, one increment per row and reason: the figure of a start, set
     * from the recovered state, never reset to zero.
     */
    public void restore() {
        var counted = new EnumMap<WaitReason, Long>(WaitReason.class);
        for (var row : store.snapshot().waitRows()) {
            counted.merge(row.waitReason(), 1L, Long::sum);
        }
        counted.forEach((reason, count) -> registry.increment(MetricCatalogue.WORK_WAITS,
                MetricCatalogue.waitKind(reason), count));
    }

    /**
     * Sets every gauge the recovered state carries into a fresh registry at start, so a restart shows the figures the
     * state holds instead of resetting them. A figure the state carries as {@code unavailable} stays unavailable.
     *
     * @param recovered the figures of the state the runtime recovered
     */
    public void restoreGauges(MetricsSnapshot recovered) {
        Objects.requireNonNull(recovered, "recovered");
        for (var value : recovered.figures()) {
            if (value.kind() != MetricKind.GAUGE || !restorable(value)) {
                continue;
            }
            if (value.isMeasured()) {
                registry.setGauge(value.name(), value.tags(), value.value(), value.measuredAt());
            } else {
                registry.setGaugeUnavailable(value.name(), value.tags());
            }
        }
    }

    /** @return whether the figure's labels satisfy its definition, so it is an instance and no catalogue placeholder */
    private boolean restorable(MetricValue value) {
        var carried = value.tags().stream().map(MetricTag::name).collect(Collectors.toSet());
        var satisfied = registry.definition(value.name())
                .map(definition -> carried.containsAll(definition.requiredTagNames()))
                .orElse(false);
        return satisfied && !(MetricCatalogue.WORK_SCOPES.equals(value.name()) && reservedScope(value));
    }

    /** @return whether the value is a held or paused scope, the figures PLAN-CL-17 and PLAN-CL-14 own and this plan never sets */
    private static boolean reservedScope(MetricValue value) {
        return value.tags().stream().anyMatch(tag -> MetricCatalogue.STATE.equals(tag.name())
                && (HELD.equals(tag.value()) || PAUSED.equals(tag.value())));
    }

    /**
     * Sets the jobs in flight, once per event of the job runner.
     *
     * @param kind  the job's kind
     * @param state the job's state
     * @param count the jobs of that kind and state
     */
    public void recordJobs(String kind, String state, long count) {
        registry.setGauge(MetricCatalogue.WORK_JOBS,
                List.of(new MetricTag(MetricCatalogue.KIND, kind), new MetricTag(MetricCatalogue.STATE, state)),
                (double) count);
    }

    /**
     * Sets the workers of one role, harness and model in one state, once per event of the supervisor.
     *
     * @param role    the worker's role
     * @param harness the worker's harness
     * @param model   the model the worker was assigned
     * @param state   the worker's state
     * @param count   the workers of that state
     */
    public void recordWorkers(String role, String harness, String model, String state, long count) {
        registry.setGauge(MetricCatalogue.WORK_WORKERS, List.of(new MetricTag("role", role),
                new MetricTag("harness", harness), new MetricTag("model", model),
                new MetricTag(MetricCatalogue.STATE, state)), (double) count);
    }

    /**
     * Sets the tasks of one role in one state, once per event of the queue; the queue's depth is the {@code queued}
     * state.
     *
     * @param state the task's state
     * @param role  the task's role
     * @param count the tasks of that state and role
     */
    public void recordTasks(String state, String role, long count) {
        registry.setGauge(MetricCatalogue.WORK_TASKS,
                List.of(new MetricTag(MetricCatalogue.STATE, state), new MetricTag("role", role)), (double) count);
    }

    /**
     * Sets the scopes of one kind and state of a project, once per transition.
     *
     * @param project the project
     * @param kind    the scope's kind
     * @param state   the scope's state
     * @param count   the scopes of that state
     */
    public void recordScopes(String project, String kind, String state, long count) {
        if (HELD.equals(state) || PAUSED.equals(state)) {
            throw new IllegalArgumentException(
                    "The held and paused states of a scope are PLAN-CL-17's and PLAN-CL-14's to record");
        }
        registry.setGauge(MetricCatalogue.WORK_SCOPES, List.of(new MetricTag("project", project),
                        new MetricTag(MetricCatalogue.KIND, kind), new MetricTag(MetricCatalogue.STATE, state)),
                (double) count);
    }

    /**
     * Sets the slots of one kind and measured state, once per admission or release.
     *
     * @param kind  the slot's kind, {@code build} or {@code model}
     * @param state the measured state, {@code in_use} or {@code cap}
     * @param count the slots of that state
     */
    public void recordSlots(String kind, String state, long count) {
        registry.setGauge(MetricCatalogue.WORK_SLOTS,
                List.of(new MetricTag(MetricCatalogue.KIND, kind), new MetricTag(MetricCatalogue.STATE, state)),
                (double) count);
    }

    /**
     * Sets the held locks and leases, once per event of the lock manager and the lease stores.
     *
     * @param locks  the locks held
     * @param leases the leases held
     */
    public void recordLocksAndLeases(long locks, long leases) {
        registry.setGauge(MetricCatalogue.WORK_LOCKS, List.of(), (double) locks);
        registry.setGauge(MetricCatalogue.WORK_LEASES, List.of(), (double) leases);
    }

    /**
     * Sets the machine store's figure from the sweep's measurement, and marks it {@code unavailable} when the port
     * answers none.
     *
     * @param source the port that measured the store
     */
    public void recordMachineStoreSize(MachineStoreSize source) {
        Objects.requireNonNull(source, "source");
        var size = source.measure();
        if (size.isEmpty()) {
            registry.setGaugeUnavailable(MetricCatalogue.RUNTIME_DISK_MACHINE_STORE, List.of());
            return;
        }
        var measured = size.get();
        registry.setGauge(MetricCatalogue.RUNTIME_DISK_MACHINE_STORE, List.of(), (double) measured.bytes(),
                measured.measuredAt());
    }

    /**
     * One open wait of the plan. It appends nothing until it ends, and it ends at most once.
     *
     * @since 0.1
     */
    public final class WaitHandle {

        private final WaitReason reason;
        private final MetricsRow.Phase phase;
        private final Instant startedAt;
        private boolean open = true;

        private WaitHandle(WaitReason reason, MetricsRow.Phase phase, Instant startedAt) {
            this.reason = reason;
            this.phase = phase;
            this.startedAt = startedAt;
        }

        /** @return the reason of the wait */
        public WaitReason reason() {
            return reason;
        }

        /** @return the instant the wait started at */
        public Instant startedAt() {
            return startedAt;
        }

        /** @return whether the wait is still open, so it has appended no row yet */
        public boolean isOpen() {
            return open;
        }

        /**
         * Ends the wait: appends one {@code wait} row per slice of the interval — the wait's own, and the
         * {@code paused} slice of every sleep span it crossed — and counts each into {@code work.waits}.
         *
         * @param transaction an open transaction of the plan's scope
         * @return the rows the interval produced, in time order
         * @throws IllegalStateException if the wait ended already
         */
        public List<WaitRow> end(ScopeTransaction transaction) {
            Objects.requireNonNull(transaction, "transaction");
            if (!open) {
                throw new IllegalStateException("The wait of the reason '" + reason.wireName() + "' ended already");
            }
            var endedAt = clock.instant();
            if (!endedAt.isAfter(startedAt)) {
                throw new IllegalStateException("The wait of the reason '%s' ends before it starts: no interval"
                        .formatted(reason.wireName()));
            }
            var slices = PauseSlices.derive(startedAt, endedAt, reason, reason.deliberate(), sleepSpans.get());
            var rows = new ArrayList<WaitRow>();
            for (var slice : slices) {
                rows.add(WaitRow.builder().phase(phase).waitReason(slice.waitReason())
                        .deliberate(slice.deliberate()).durationMs(slice.durationMs()).startedAt(slice.startedAt())
                        .build());
            }
            store.append(transaction, rows);
            for (var row : rows) {
                registry.increment(MetricCatalogue.WORK_WAITS, MetricCatalogue.waitKind(row.waitReason()));
            }
            open = false;
            return List.copyOf(rows);
        }
    }
}
