/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The plan-task record ({@code tasks/TASK-NNN.json}) of Store Schemas § Task Record.
 * <p>
 * The type is deliberately named {@code PlanTaskRecord} and is distinct from
 * {@link de.planmarshall.core.queue.QueueTaskRecord}: that record is the queue entry of the task protocol, while this
 * record is the plan's task with its deliverable, profile, status, dependencies, cost size and verification. The
 * schema file is {@code task-record.schema.json} beside this type, and {@link PlanTaskCodec} reads and writes it
 * strictly.
 * <p>
 * A task in {@link Status#INFEASIBLE} or {@link Status#REMOVED} carries a non-null {@link Disposition}; every other
 * status carries none. The status transitions are {@link Status#PENDING} to {@link Status#IN_PROGRESS} to
 * {@link Status#COMPLETED}; {@link Status#INFEASIBLE} and {@link Status#REMOVED} are terminal, and so is
 * {@link Status#COMPLETED}. The dependency-ordered selection of the next runnable task reads the graph as acyclic and
 * refuses a cycle or an unresolved dependency as a corrupt record ({@code task_dependency_cycle} and
 * {@code task_dependency_unresolved}); the full task-graph validator belongs to {@code PLAN-CL-87}.
 *
 * @since 0.1
 */
@Builder
public record PlanTaskRecord(String taskId, String deliverableId, String title, Profile profile, Status status,
List<String> dependsOn, List<String> derivationDependsOn, @Nullable Disposition disposition,
@Nullable CostSize costSize, @Nullable Long predictedCostTokens, @Nullable PredictedCostBasis predictedCostBasis,
@Nullable String envelopeId, List<String> skills, List<String> targetFiles, @Nullable Verification verification,
List<Step> steps) {

    /** The current format version of the record. */
    public static final int FORMAT_VERSION = 1;

    private static final Pattern TASK_ID = Pattern.compile("^TASK-\\d{3,}$");
    private static final Pattern DELIVERABLE_ID = Pattern.compile("^D\\d+$");
    private static final Pattern ENVELOPE_ID = Pattern.compile("^envelope-\\d+$");

    /** The closed profiles of a plan task. */
    public enum Profile {
        /** Production-code implementation. */
        IMPLEMENTATION("implementation"),
        /** Module-level tests. */
        MODULE_TESTING("module_testing"),
        /** Cross-module or integration tests. */
        INTEGRATION_TESTING("integration_testing"),
        /** Documentation work. */
        DOCUMENTATION("documentation"),
        /** Verification work. */
        VERIFICATION("verification");

        private final String wireName;

        Profile(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<Profile> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** The closed statuses of a plan task. */
    public enum Status {
        /** Not yet in an envelope. */
        PENDING("pending"),
        /** In the envelope of a queued or leased envelope task. */
        IN_PROGRESS("in_progress"),
        /** The server's independent verification of the submit passed. */
        COMPLETED("completed"),
        /** The worker submitted the task as infeasible with evidence. */
        INFEASIBLE("infeasible"),
        /** The task was removed by the outline gate or a re-planning. */
        REMOVED("removed");

        private final String wireName;

        Status(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a store */
        public String wireName() {
            return wireName;
        }

        /** @return whether the status admits no further transition */
        public boolean terminal() {
            return this == COMPLETED || this == INFEASIBLE || this == REMOVED;
        }

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<Status> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** Who disposed of an infeasible or removed task. */
    public enum DispositionBy {
        /** The worker reported the task infeasible. */
        WORKER("worker"),
        /** The outline gate removed the task. */
        OUTLINE_GATE("outline_gate"),
        /** A re-planning the server triggered removed the task. */
        MODEL("model"),
        /** A revision the operator accepted removed the task. */
        OPERATOR("operator");

        private final String wireName;

        DispositionBy(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<DispositionBy> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** The cost size of a plan task, the schema's closed list. */
    public enum CostSize {
        /** The smallest size. */
        XS,
        /** The second size. */
        S,
        /** The third size. */
        M,
        /** The fourth size. */
        L,
        /** The fifth size. */
        XL,
        /** The largest size. */
        XXL;

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<CostSize> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.name().equals(wireName)).findFirst();
        }
    }

    /** What the predicted cost rests on. */
    public enum PredictedCostBasis {
        /** The compiled defaults, not yet recalibrated. */
        UNCALIBRATED("uncalibrated"),
        /** Recalibrated from measured metrics. */
        CALIBRATED("calibrated");

        private final String wireName;

        PredictedCostBasis(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<PredictedCostBasis> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** The closed status of a task's step. */
    public enum StepStatus {
        /** Not started. */
        PENDING("pending"),
        /** Done. */
        COMPLETED("completed"),
        /** Skipped. */
        SKIPPED("skipped"),
        /** Failed. */
        FAILED("failed");

        private final String wireName;

        StepStatus(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<StepStatus> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The disposition an infeasible or removed task carries.
     *
     * @param by         who disposed of the task
     * @param reason     why the task ended
     * @param evidence   the worker's evidence, infeasible only, or {@code null}
     * @param recordedAt when the disposition was recorded
     * @since 0.1
     */
    @Builder
    public record Disposition(DispositionBy by, String reason, @Nullable String evidence, Instant recordedAt) {

        /**
         * @param by         who disposed of the task
         * @param reason     why the task ended
         * @param evidence   the evidence, or {@code null}
         * @param recordedAt when the disposition was recorded
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the reason is blank
         */
        public Disposition {
            Objects.requireNonNull(by, "by");
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(recordedAt, "recordedAt");
            if (reason.isEmpty()) {
                throw new IllegalArgumentException("The disposition reason must not be empty");
            }
        }
    }

    /**
     * The verification commands and criteria of a packed task.
     *
     * @param commands the verification commands
     * @param criteria the criteria, stored verbatim
     * @param manual   whether the verification is manual
     * @since 0.1
     */
    @Builder
    public record Verification(List<String> commands, List<String> criteria, boolean manual) {

        /**
         * @param commands the verification commands
         * @param criteria the criteria
         * @param manual   whether the verification is manual
         * @throws NullPointerException     if a list is {@code null}
         * @throws IllegalArgumentException if a list holds a blank entry
         */
        public Verification {
            commands = List.copyOf(Objects.requireNonNull(commands, "commands"));
            criteria = List.copyOf(Objects.requireNonNull(criteria, "criteria"));
            for (var command : commands) {
                if (command == null || command.isEmpty()) {
                    throw new IllegalArgumentException("A verification command must not be empty");
                }
            }
            for (var criterion : criteria) {
                if (criterion == null || criterion.isEmpty()) {
                    throw new IllegalArgumentException("A verification criterion must not be empty");
                }
            }
        }
    }

    /**
     * One step of a plan task.
     *
     * @param stepNumber  the step number, at least 1
     * @param description what the step does
     * @param status      the step's status
     * @since 0.1
     */
    @Builder
    public record Step(int stepNumber, String description, StepStatus status) {

        /**
         * @param stepNumber  the step number
         * @param description what the step does
         * @param status      the step's status
         * @throws NullPointerException     if the description or status is {@code null}
         * @throws IllegalArgumentException if the step number is below 1
         */
        public Step {
            Objects.requireNonNull(description, "description");
            Objects.requireNonNull(status, "status");
            if (stepNumber < 1) {
                throw new IllegalArgumentException("The step number must be at least 1: " + stepNumber);
            }
        }
    }

    /**
     * Validates the record and copies its collections.
     *
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if a value violates its schema rule or the disposition rule
     */
    public PlanTaskRecord {
        Objects.requireNonNull(taskId, "taskId");
        Objects.requireNonNull(deliverableId, "deliverableId");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(dependsOn, "dependsOn");
        Objects.requireNonNull(derivationDependsOn, "derivationDependsOn");
        Objects.requireNonNull(skills, "skills");
        Objects.requireNonNull(targetFiles, "targetFiles");
        Objects.requireNonNull(steps, "steps");
        if (!TASK_ID.matcher(taskId).matches()) {
            throw new IllegalArgumentException("The task id is no task id: " + taskId);
        }
        if (!DELIVERABLE_ID.matcher(deliverableId).matches()) {
            throw new IllegalArgumentException("The deliverable id is no deliverable id: " + deliverableId);
        }
        if (title.isEmpty()) {
            throw new IllegalArgumentException("The title must not be empty");
        }
        dependsOn = dependencies(dependsOn);
        derivationDependsOn = dependencies(derivationDependsOn);
        if (!dependsOn.containsAll(derivationDependsOn)) {
            throw new IllegalArgumentException(
                    "Every derivation dependency must be one of the task's dependencies");
        }
        boolean terminalWithDisposition = status == Status.INFEASIBLE || status == Status.REMOVED;
        if (terminalWithDisposition != (disposition != null)) {
            throw new IllegalArgumentException(
                    "A task in status " + status.wireName() + " must carry a disposition exactly when terminal");
        }
        if (envelopeId != null && !ENVELOPE_ID.matcher(envelopeId).matches()) {
            throw new IllegalArgumentException("The envelope id is no envelope id: " + envelopeId);
        }
        if (predictedCostTokens != null && predictedCostTokens < 0) {
            throw new IllegalArgumentException("The predicted cost must not be negative: " + predictedCostTokens);
        }
        skills = List.copyOf(skills);
        targetFiles = List.copyOf(targetFiles);
        steps = List.copyOf(steps);
        if (steps.isEmpty()) {
            throw new IllegalArgumentException("A plan task carries at least one step");
        }
    }

    private static List<String> dependencies(List<String> values) {
        var copy = List.copyOf(values);
        if (new HashSet<>(copy).size() != copy.size()) {
            throw new IllegalArgumentException("The dependencies name each task once");
        }
        for (var dependency : copy) {
            if (dependency == null || !TASK_ID.matcher(dependency).matches()) {
                throw new IllegalArgumentException("A dependency is no task id: " + dependency);
            }
        }
        return copy;
    }

    /**
     * Applies a status transition.
     *
     * @param target      the status to enter
     * @param disposition the disposition of an infeasible or removed task, else {@code null}
     * @return the record in the target status
     * @throws IllegalArgumentException if the transition is refused or the disposition does not fit the target
     */
    public PlanTaskRecord transitioned(Status target, @Nullable Disposition disposition) {
        Objects.requireNonNull(target, "target");
        boolean allowed = switch (status) {
            case PENDING -> target == Status.IN_PROGRESS || target == Status.INFEASIBLE
                    || target == Status.REMOVED;
            case IN_PROGRESS -> target == Status.COMPLETED || target == Status.INFEASIBLE
                    || target == Status.REMOVED;
            case COMPLETED, INFEASIBLE, REMOVED -> false;
        };
        if (!allowed) {
            throw new IllegalArgumentException(
                    "The status transition from " + status.wireName() + " to " + target.wireName() + " is refused");
        }
        boolean needsDisposition = target == Status.INFEASIBLE || target == Status.REMOVED;
        if (needsDisposition != (disposition != null)) {
            throw new IllegalArgumentException(
                    "A transition to " + target.wireName() + " carries a disposition exactly when terminal");
        }
        return PlanTaskRecord.builder()
                .taskId(taskId)
                .deliverableId(deliverableId)
                .title(title)
                .profile(profile)
                .status(target)
                .dependsOn(dependsOn)
                .derivationDependsOn(derivationDependsOn)
                .disposition(disposition)
                .costSize(costSize)
                .predictedCostTokens(predictedCostTokens)
                .predictedCostBasis(predictedCostBasis)
                .envelopeId(envelopeId)
                .skills(skills)
                .targetFiles(targetFiles)
                .verification(verification)
                .steps(steps)
                .build();
    }

    /**
     * Starts the task.
     *
     * @return the record in {@link Status#IN_PROGRESS}
     * @throws IllegalArgumentException if the task is not pending
     */
    public PlanTaskRecord start() {
        return transitioned(Status.IN_PROGRESS, null);
    }

    /**
     * Assigns the task to an envelope.
     *
     * @param newEnvelopeId the envelope id, or {@code null} to leave the task unassigned
     * @return the record with the envelope id
     * @throws IllegalArgumentException if the envelope id is no envelope id
     */
    public PlanTaskRecord withEnvelopeId(@Nullable String newEnvelopeId) {
        return PlanTaskRecord.builder()
                .taskId(taskId)
                .deliverableId(deliverableId)
                .title(title)
                .profile(profile)
                .status(status)
                .dependsOn(dependsOn)
                .derivationDependsOn(derivationDependsOn)
                .disposition(disposition)
                .costSize(costSize)
                .predictedCostTokens(predictedCostTokens)
                .predictedCostBasis(predictedCostBasis)
                .envelopeId(newEnvelopeId)
                .skills(skills)
                .targetFiles(targetFiles)
                .verification(verification)
                .steps(steps)
                .build();
    }

    /**
     * Completes the task.
     *
     * @return the record in {@link Status#COMPLETED}
     * @throws IllegalArgumentException if the task is not in progress
     */
    public PlanTaskRecord complete() {
        return transitioned(Status.COMPLETED, null);
    }

    /**
     * Marks the task infeasible.
     *
     * @param disposition the disposition with its evidence
     * @return the record in {@link Status#INFEASIBLE}
     * @throws IllegalArgumentException if the task is already terminal
     */
    public PlanTaskRecord infeasible(Disposition disposition) {
        return transitioned(Status.INFEASIBLE, disposition);
    }

    /**
     * Marks the task removed.
     *
     * @param disposition the disposition with its reason
     * @return the record in {@link Status#REMOVED}
     * @throws IllegalArgumentException if the task is already terminal
     */
    public PlanTaskRecord removed(Disposition disposition) {
        return transitioned(Status.REMOVED, disposition);
    }

    /**
     * Returns the tasks in dependency order (Kahn's algorithm, ties broken by task id).
     *
     * @param tasks the plan tasks
     * @return the tasks in dependency order
     * @throws NullPointerException     if the list or a task is {@code null}
     * @throws IllegalArgumentException if a task id repeats, a dependency is unresolved or the graph carries a cycle
     */
    public static List<PlanTaskRecord> topologicalOrder(List<PlanTaskRecord> tasks) {
        Objects.requireNonNull(tasks, "tasks");
        var byId = indexById(tasks);
        var indegree = new HashMap<String, Integer>();
        var dependents = new HashMap<String, List<String>>();
        for (var task : tasks) {
            indegree.put(task.taskId(), task.dependsOn().size());
            registerDependencies(byId, dependents, task);
        }
        return kahnOrder(byId, indegree, dependents);
    }

    private static Map<String, PlanTaskRecord> indexById(List<PlanTaskRecord> tasks) {
        var byId = new LinkedHashMap<String, PlanTaskRecord>();
        for (var task : tasks) {
            Objects.requireNonNull(task, "task");
            if (byId.put(task.taskId(), task) != null) {
                throw new IllegalArgumentException("The task id " + task.taskId() + " occurs twice");
            }
        }
        return byId;
    }

    private static void registerDependencies(Map<String, PlanTaskRecord> byId,
            Map<String, List<String>> dependents, PlanTaskRecord task) {
        for (var dependency : task.dependsOn()) {
            if (!byId.containsKey(dependency)) {
                throw new IllegalArgumentException("task_dependency_unresolved: " + task.taskId()
                        + " depends on the unknown task " + dependency);
            }
            dependents.computeIfAbsent(dependency, _ -> new ArrayList<>()).add(task.taskId());
        }
    }

    private static List<PlanTaskRecord> kahnOrder(Map<String, PlanTaskRecord> byId,
            Map<String, Integer> indegree, Map<String, List<String>> dependents) {
        var ready = new PriorityQueue<String>();
        indegree.forEach((id, degree) -> {
            if (degree == 0) {
                ready.add(id);
            }
        });
        var ordered = new ArrayList<PlanTaskRecord>(byId.size());
        while (!ready.isEmpty()) {
            var id = ready.poll();
            ordered.add(byId.get(id));
            for (var dependent : dependents.getOrDefault(id, List.of())) {
                var degree = indegree.merge(dependent, -1, Integer::sum);
                if (degree == 0) {
                    ready.add(dependent);
                }
            }
        }
        if (ordered.size() != byId.size()) {
            throw new IllegalArgumentException("task_dependency_cycle: the task graph carries a cycle");
        }
        return List.copyOf(ordered);
    }

    /**
     * Returns the runnable tasks in dependency order: tasks in status {@link Status#PENDING} whose every dependency
     * is {@link Status#COMPLETED}. A task whose dependency ended {@link Status#INFEASIBLE} or {@link Status#REMOVED}
     * never runs, so an infeasible task stops its transitive dependents alone.
     *
     * @param tasks the plan tasks
     * @return the runnable tasks in dependency order
     * @throws IllegalArgumentException if the graph is corrupt
     */
    public static List<PlanTaskRecord> runnableTasks(List<PlanTaskRecord> tasks) {
        var ordered = topologicalOrder(tasks);
        var byId = new HashMap<String, PlanTaskRecord>();
        ordered.forEach(task -> byId.put(task.taskId(), task));
        return ordered.stream()
                .filter(task -> task.status() == Status.PENDING)
                .filter(task -> task.dependsOn().stream()
                        .allMatch(dependency -> byId.get(dependency).status() == Status.COMPLETED))
                .toList();
    }

    /**
     * Selects the next runnable task in dependency order.
     *
     * @param tasks the plan tasks
     * @return the first runnable task, or empty when none is runnable
     * @throws IllegalArgumentException if the graph is corrupt
     */
    public static Optional<PlanTaskRecord> nextRunnable(List<PlanTaskRecord> tasks) {
        return runnableTasks(tasks).stream().findFirst();
    }
}
