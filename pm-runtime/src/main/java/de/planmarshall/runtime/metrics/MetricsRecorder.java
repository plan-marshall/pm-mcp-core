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
import java.util.EnumMap;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.MetricTag;
import de.planmarshall.core.config.MetricsRegistry;
import de.planmarshall.core.spi.UsageRows;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.WaitReason;

/**
 * The recording of the runtime's figures where they happen (Runtime Lifecycle Specification § The Runtime's Metrics):
 * the work in flight, the queue's depth, the drain, the locks and leases, and the machine's store size. The wait rows
 * of {@code pm-workflow} are written by the workflow engine's {@code WaitSlices} seam (PLAN-CL-23; ADR
 * {@code core-store/108}); the {@code integrity_hold} row of PLAN-CL-17 is written directly by its owner
 * {@code HoldActs}.
 * <p>
 * The gauges are restored from the plan's metrics store: {@link #restore()} counts the waits the store holds, one
 * measured figure per reason, and is idempotent — a second call increments only what the store gained since; an empty
 * store reads every reason as a measured zero, never {@code unavailable}. {@link #restoreGauges()} fills the model
 * windows from the store's task rows through {@link ModelWindows}; a figure the store cannot give stays
 * {@code unavailable}.
 *
 * @since 0.1
 */
public final class MetricsRecorder {

    private final MetricsRegistry registry;
    private final List<MetricsStore> stores;
    private final UsageRows usageRows;
    private final Clock clock;

    /**
     * @param registry  the registry the figures are recorded into
     * @param store     the metrics store of the plan whose waits and task rows are read
     * @param usageRows the port onto the machine's usage aggregate
     */
    public MetricsRecorder(MetricsRegistry registry, MetricsStore store, UsageRows usageRows) {
        this(registry, List.of(store), usageRows, Clock.systemUTC());
    }

    /**
     * @param registry  the registry the figures are recorded into
     * @param stores    the metrics stores of the plans whose waits and task rows are read
     * @param usageRows the port onto the machine's usage aggregate
     */
    public MetricsRecorder(MetricsRegistry registry, List<MetricsStore> stores, UsageRows usageRows) {
        this(registry, stores, usageRows, Clock.systemUTC());
    }

    /**
     * @param registry  the registry the figures are recorded into
     * @param stores    the metrics stores of the plans whose waits and task rows are read
     * @param usageRows the port onto the machine's usage aggregate
     * @param clock     the clock the gauge instants and model windows are taken from
     */
    MetricsRecorder(MetricsRegistry registry, List<MetricsStore> stores, UsageRows usageRows, Clock clock) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.stores = List.copyOf(Objects.requireNonNull(stores, "stores"));
        this.usageRows = Objects.requireNonNull(usageRows, "usageRows");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Counts the waits the plan's stores hold, one measured figure per reason: a reason with no row reads zero, never
     * {@code unavailable}. The call is idempotent: a second call adds only the rows the stores gained since the first.
     */
    public void restore() {
        var counted = new EnumMap<WaitReason, Long>(WaitReason.class);
        for (var store : stores) {
            for (var row : store.snapshot().waitRows()) {
                counted.merge(row.waitReason(), 1L, Long::sum);
            }
        }
        for (var reason : WaitReason.values()) {
            var target = counted.getOrDefault(reason, 0L);
            var current = registry.figure(MetricCatalogue.WORK_WAITS, MetricCatalogue.waitKind(reason))
                    .measuredValue();
            var present = current.isPresent() ? (long) current.getAsDouble() : 0L;
            if (!current.isPresent() || present < target) {
                registry.increment(MetricCatalogue.WORK_WAITS, MetricCatalogue.waitKind(reason), target - present);
            }
        }
    }

    /**
     * Restores the gauges the plans' metrics stores and the machine's usage aggregate can give into a fresh registry
     * at start: the models' windows from the stored task rows and the aggregate. A figure the sources cannot give
     * stays {@code unavailable}; never a fabricated zero.
     */
    public void restoreGauges() {
        new ModelWindows(stores, usageRows, clock).fill(registry);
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
     * Sets the scopes of one kind and state of a project, once per transition. A held and a paused scope are recorded
     * like every other state, from the transitions that hold, release, pause and start it.
     *
     * @param project the project
     * @param kind    the scope's kind
     * @param state   the scope's state
     * @param count   the scopes of that state
     */
    public void recordScopes(String project, String kind, String state, long count) {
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
        var size = source.last();
        if (size.isEmpty()) {
            registry.setGaugeUnavailable(MetricCatalogue.RUNTIME_DISK_MACHINE_STORE, List.of());
            return;
        }
        var measured = size.get();
        registry.setGauge(MetricCatalogue.RUNTIME_DISK_MACHINE_STORE, List.of(), (double) measured.bytes(),
                measured.measuredAt());
    }

    /**
     * Sets the free space of a disk from one reading, and marks it {@code unavailable} when the disk could not be read;
     * the recorder's side of {@link FreeDiskSpaceSink}. The size of the disk is no figure of its own: the reader of the
     * figures takes it with the instant from {@code DiskSpace.last()}.
     *
     * @param projectId the project whose disk was read; {@code null} for the disk of the machine store
     * @param freeBytes the free space in bytes; {@code null} when it could not be read
     * @param readAt    the instant of the reading
     */
    public void recordFreeDiskSpace(@Nullable String projectId, @Nullable Long freeBytes, Instant readAt) {
        List<MetricTag> tags = projectId == null ? List.of()
                : List.of(new MetricTag(MetricCatalogue.PROJECT, projectId));
        if (freeBytes == null) {
            registry.setGaugeUnavailable(MetricCatalogue.RUNTIME_DISK_FREE, tags);
        } else {
            registry.setGauge(MetricCatalogue.RUNTIME_DISK_FREE, tags, freeBytes.doubleValue(), readAt);
        }
    }
}
