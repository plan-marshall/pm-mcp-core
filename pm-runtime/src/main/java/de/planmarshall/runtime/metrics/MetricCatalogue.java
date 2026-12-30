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

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.config.InMemoryMetricsRegistry;
import de.planmarshall.core.config.MetricDefinition;
import de.planmarshall.core.config.MetricKind;
import de.planmarshall.core.config.MetricTag;
import de.planmarshall.core.config.MetricsRegistry;
import de.planmarshall.core.store.WaitReason;

/**
 * The closed catalogue of the runtime's figures (Runtime Lifecycle Specification § The Runtime's Metrics): every figure
 * with its name, kind, unit, the closed set of its label names and the owner that records it.
 * <p>
 * The registry of {@code pm-core} enforces this catalogue: a figure outside it, a label outside a figure's set and a
 * recording without a required label are refused (ADR {@code runtime-metrics/001}). The figures without a number —
 * {@code runtime.version} with its build and {@code runtime.started_at} — are text, not figures of a registry of
 * counters, gauges and timers; the system view reads them from the runtime's own stamp.
 * <p>
 * The label {@code kind} carries the figure's closed partition: the {@link WaitReason reasons} of
 * {@code work.waits} and the {@code hour}, {@code today} and {@code 7d} windows of the models' figures. The label
 * {@code state} carries the state of a figure whose specification row names one.
 *
 * @since 0.1
 */
@UtilityClass
public class MetricCatalogue {

    /** The counted waits; its label {@code kind} is one {@link WaitReason}. */
    public static final String WORK_WAITS = "work.waits";

    /** The scopes by kind, state and project. */
    public static final String WORK_SCOPES = "work.scopes";

    /** The tasks by state and role; the queue's depth is the figure's {@code queued} state. */
    public static final String WORK_TASKS = "work.tasks";

    /** The workers by role, harness, model and state. */
    public static final String WORK_WORKERS = "work.workers";

    /** The jobs by kind and state. */
    public static final String WORK_JOBS = "work.jobs";

    /** The slots by kind and the measured state, {@code in_use} or {@code cap}. */
    public static final String WORK_SLOTS = "work.slots";

    /** The locks held. */
    public static final String WORK_LOCKS = "work.locks";

    /** The leases held. */
    public static final String WORK_LEASES = "work.leases";

    /** The machine's store size, measured by the periodic sweep. */
    public static final String RUNTIME_DISK_MACHINE_STORE = "runtime.disk.machine_store";

    /** The free space of the machine store's disk and, by project, of each project's disk. */
    public static final String RUNTIME_DISK_FREE = "runtime.disk.free";

    /** The model calls per window. */
    public static final String MODELS_CALLS = "models.calls";

    /** The input tokens per window. */
    public static final String MODELS_TOKENS_IN = "models.tokens_in";

    /** The output tokens per window. */
    public static final String MODELS_TOKENS_OUT = "models.tokens_out";

    /** The total tokens per window. */
    public static final String MODELS_TOTAL_TOKENS = "models.total_tokens";

    /** The label that carries a figure's closed partition. */
    public static final String KIND = "kind";

    /** The label that carries the state of a figure whose specification row names one. */
    public static final String STATE = "state";

    private static final String WAIT_REGISTRATIONS = "the wait registrations";
    private static final String START_SEQUENCE = "the start sequence";
    private static final String PERIODIC_SWEEP = "the periodic sweep";
    private static final String TRANSPORT = "the transport";
    private static final String TRANSITIONS = "the transitions";
    private static final String TASK_QUEUE = "the task queue";
    private static final String SUPERVISOR = "the supervisor";
    private static final String JOB_RUNNER = "the job runner";
    private static final String SLOT_SCHEDULER = "the slot scheduler";
    private static final String LOCKS_AND_LEASES = "the lock manager and the lease stores";
    private static final String TASK_ROW = "the transaction that writes a task row";
    private static final String ATTEMPT_END = "the transaction that ends an attempt";

    /** The label names and units the catalogue repeats. */
    private static final String MODEL = "model";
    private static final String ROLE = "role";
    private static final String HARNESS = "harness";
    static final String PROJECT = "project";
    private static final String COUNT = "count";
    private static final String TOKENS = "tokens";
    private static final String BYTES = "bytes";
    private static final String PERCENT = "percent";
    private static final String SECONDS = "seconds";
    private static final String PLAN = "plan";
    private static final String EPIC = "epic";
    private static final String RUNNING = "running";
    private static final String QUEUED = "queued";
    private static final String BUSY = "busy";
    private static final String IDLE = "idle";
    private static final String BUILD = "build";
    private static final String MODEL_SLOT = "model";
    private static final String IN_USE = "in_use";
    private static final String CAP = "cap";

    /** The closed value set of the {@code kind} label of `work.waits`: the wait reasons. */
    private static final Set<String> WAIT_REASONS = Arrays.stream(WaitReason.values())
            .map(WaitReason::wireName).collect(Collectors.toCollection(TreeSet::new));

    /** The closed value set of the {@code kind} label of the models' figures: the three windows. */
    private static final Set<String> WINDOWS = Arrays.stream(ModelWindows.Window.values())
            .map(ModelWindows.Window::wireName).collect(Collectors.toCollection(TreeSet::new));

    /** The label set of the models' figures: `model`, `role` and the window in `kind`. */
    private static final Set<String> MODEL_LABELS = Set.of(MODEL, ROLE, KIND);

    /**
     * @return the catalogue, one definition per figure, in name order
     */
    public static List<MetricDefinition> definitions() {
        return List.of(
                gauge(MODELS_CALLS, COUNT, MODEL_LABELS, MODEL_LABELS, Map.of(KIND, WINDOWS), TASK_ROW),
                gauge("models.errors", COUNT, Set.of(MODEL, ROLE, KIND, STATE), MODEL_LABELS,
                        Map.of(KIND, WINDOWS), ATTEMPT_END),
                gauge("models.retries", COUNT, Set.of(MODEL, ROLE, KIND, STATE), MODEL_LABELS,
                        Map.of(KIND, WINDOWS), ATTEMPT_END),
                gauge(MODELS_TOKENS_IN, TOKENS, MODEL_LABELS, MODEL_LABELS, Map.of(KIND, WINDOWS), TASK_ROW),
                gauge(MODELS_TOKENS_OUT, TOKENS, MODEL_LABELS, MODEL_LABELS, Map.of(KIND, WINDOWS), TASK_ROW),
                gauge(MODELS_TOTAL_TOKENS, TOKENS, MODEL_LABELS, MODEL_LABELS, Map.of(KIND, WINDOWS), TASK_ROW),
                gauge("runtime.cpu", PERCENT, Set.of(), Set.of(), Map.of(), START_SEQUENCE),
                gauge(RUNTIME_DISK_FREE, BYTES, Set.of(PROJECT), Set.of(), Map.of(), PERIODIC_SWEEP),
                gauge(RUNTIME_DISK_MACHINE_STORE, BYTES, Set.of(), Set.of(), Map.of(), PERIODIC_SWEEP),
                gauge("runtime.listeners", COUNT, Set.of(STATE), Set.of(STATE), Map.of(), TRANSPORT),
                gauge("runtime.memory.heap", BYTES, Set.of(), Set.of(), Map.of(), START_SEQUENCE),
                gauge("runtime.memory.resident", BYTES, Set.of(), Set.of(), Map.of(), START_SEQUENCE),
                gauge("runtime.uptime", SECONDS, Set.of(), Set.of(), Map.of(), START_SEQUENCE),
                gauge(WORK_JOBS, COUNT, Set.of(KIND, STATE), Set.of(KIND, STATE),
                        Map.of(STATE, Set.of(RUNNING, QUEUED)), JOB_RUNNER),
                gauge(WORK_LEASES, COUNT, Set.of(), Set.of(), Map.of(), LOCKS_AND_LEASES),
                gauge(WORK_LOCKS, COUNT, Set.of(), Set.of(), Map.of(), LOCKS_AND_LEASES),
                gauge(WORK_SCOPES, COUNT, Set.of(KIND, STATE, PROJECT), Set.of(KIND, STATE, PROJECT),
                        Map.of(KIND, Set.of(PLAN, EPIC)), TRANSITIONS),
                gauge(WORK_SLOTS, COUNT, Set.of(KIND, STATE), Set.of(KIND, STATE),
                        Map.of(KIND, Set.of(BUILD, MODEL_SLOT), STATE, Set.of(IN_USE, CAP)), SLOT_SCHEDULER),
                gauge(WORK_TASKS, COUNT, Set.of(STATE, ROLE), Set.of(STATE, ROLE),
                        Map.of(STATE, Set.of(QUEUED, RUNNING)), TASK_QUEUE),
                counter(WORK_WAITS, Set.of(KIND), Set.of(KIND), Map.of(KIND, WAIT_REASONS), WAIT_REGISTRATIONS),
                gauge(WORK_WORKERS, COUNT, Set.of(ROLE, HARNESS, MODEL, STATE), Set.of(ROLE, HARNESS, MODEL, STATE),
                        Map.of(STATE, Set.of(BUSY, IDLE)), SUPERVISOR));
    }

    /**
     * @return a registry that enforces this catalogue, for the runtime until the assembly's adapter lands and for the
     *         tests of every module
     */
    public static MetricsRegistry inMemoryRegistry() {
        return InMemoryMetricsRegistry.of(definitions());
    }

    /**
     * @param reason the reason of the wait that was recorded
     * @return the one label of a {@code work.waits} recording, its {@code kind}
     * @throws NullPointerException if the reason is {@code null}: a wait without a reason is not recorded
     */
    public static List<MetricTag> waitKind(WaitReason reason) {
        Objects.requireNonNull(reason, "reason");
        return List.of(new MetricTag(KIND, reason.wireName()));
    }

    private static MetricDefinition gauge(String name, String unit, Set<String> labels, Set<String> required,
            Map<String, Set<String>> closedValues, String owner) {
        return MetricDefinition.builder().name(name).kind(MetricKind.GAUGE).unit(unit).tagNames(labels)
                .requiredTagNames(required).closedValues(closedValues).owner(owner).build();
    }

    private static MetricDefinition counter(String name, Set<String> labels, Set<String> required,
            Map<String, Set<String>> closedValues, String owner) {
        return MetricDefinition.builder().name(name).kind(MetricKind.COUNTER).unit(COUNT).tagNames(labels)
                .requiredTagNames(required).closedValues(closedValues).owner(owner).build();
    }
}
