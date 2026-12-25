/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.envelope;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.regex.Pattern;


import lombok.Builder;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.workflow.envelope.EnvelopePacker.PackedEnvelope;
import de.planmarshall.workflow.envelope.EnvelopePacker.PlannedTaskSummary;

/**
 * The allocation of the next envelope at {@code execute.envelope-ready}: the packer over the runnable plan tasks in
 * dependency order, one envelope per chain segment, a remediation task allocated into a new envelope after the chain
 * tail.
 * <p>
 * The allocator reads the plan task records (the dependency order and the runnable selection are
 * {@link PlanTaskRecord#runnableTasks}), packs each segment with {@link EnvelopePacker} under the budget and numbers
 * the resulting envelopes after the highest envelope id already assigned to a plan task. Every plan task is placed in
 * exactly one envelope: a task that already carries an envelope id is never allocated again, and a task appears in one
 * packed envelope only. A plan task record carries no tool names yet, so every summary the allocator hands the packer
 * carries the empty tools set. An empty runnable set ends the phase's loop. The allocator declares no submit-link
 * port; {@code PLAN-CL-47} and {@code PLAN-CL-48} extend the submit path directly in this module.
 *
 * @since 0.1
 */
@UtilityClass
public class EnvelopeAllocator {

    private static final Pattern ENVELOPE_ID = Pattern.compile("^envelope-(\\d+)$");
    private static final String DEFAULT_MODULE = "plan";
    private static final String DEFAULT_ROLE = "implement";
    private static final String TASKS = "tasks";

    /**
     * Where a plan task lands: the module the task targets and the role that serves it.
     *
     * @param moduleId the module the task targets
     * @param role     the role that serves the task
     * @since 0.1
     */
    public record TaskPlacement(String moduleId, String role) {

        /**
         * @param moduleId the module the task targets
         * @param role     the role that serves the task
         * @throws NullPointerException if a component is {@code null}
         */
        public TaskPlacement {
            Objects.requireNonNull(moduleId, "moduleId");
            Objects.requireNonNull(role, "role");
        }
    }

    /**
     * The allocation result.
     *
     * @param envelopes    the packed envelopes in order
     * @param endsPhaseLoop whether the runnable set is empty, which ends the phase's envelope loop
     * @since 0.1
     */
    @Builder
    public record Allocation(List<PackedEnvelope> envelopes, boolean endsPhaseLoop) {

        /**
         * @param envelopes     the packed envelopes
         * @param endsPhaseLoop whether the loop ends
         */
        public Allocation {
            envelopes = List.copyOf(Objects.requireNonNull(envelopes, "envelopes"));
        }
    }

    /**
     * Allocates the next envelopes from the runnable plan tasks not yet in an envelope.
     *
     * @param tasks              the plan task records
     * @param budgetTokens       the per-envelope budget in tokens
     * @param placements         the module and role of each task by task id; the defaults {@code plan} and
     *                           {@code implement} apply to a task without a placement
     * @param remediationTaskIds the ids of the remediation tasks
     * @return the allocation; an empty runnable set ends the phase's loop
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the graph is corrupt or the budget is not positive
     */
    public static Allocation allocate(List<PlanTaskRecord> tasks, long budgetTokens,
            Map<String, TaskPlacement> placements, Set<String> remediationTaskIds) {
        Objects.requireNonNull(tasks, TASKS);
        Objects.requireNonNull(placements, "placements");
        Objects.requireNonNull(remediationTaskIds, "remediationTaskIds");
        if (budgetTokens <= 0) {
            throw new IllegalArgumentException("The envelope budget must be positive: " + budgetTokens);
        }
        var ordered = PlanTaskRecord.topologicalOrder(tasks);
        var chainTails = EnvelopeReturn.chainTails(ordered);
        var runnable = ordered.stream()
                .filter(task -> task.status() == PlanTaskRecord.Status.PENDING)
                .filter(task -> !blocked(ordered, task))
                .toList();
        var resumable = ordered.stream()
                .filter(task -> task.status() == PlanTaskRecord.Status.IN_PROGRESS)
                .toList();
        if (runnable.isEmpty() && resumable.isEmpty()) {
            return Allocation.builder().envelopes(List.of()).endsPhaseLoop(true).build();
        }
        var unassigned = runnable.stream().filter(task -> task.envelopeId() == null).toList();
        if (unassigned.isEmpty()) {
            return Allocation.builder().envelopes(List.of()).endsPhaseLoop(false).build();
        }
        var orderedRunnable = allocationOrder(unassigned, remediationTaskIds);
        var segments = new ArrayList<List<PlanTaskRecord>>();
        var current = new ArrayList<PlanTaskRecord>();
        PlanTaskRecord previous = null;
        for (var task : orderedRunnable) {
            var startsNew = previous == null
                    || chainTails.contains(previous.taskId())
                    || remediationTaskIds.contains(task.taskId()) != remediationTaskIds.contains(previous.taskId());
            if (startsNew && !current.isEmpty()) {
                segments.add(current);
                current = new ArrayList<>();
            }
            current.add(task);
            previous = task;
        }
        if (!current.isEmpty()) {
            segments.add(current);
        }
        var next = nextEnvelopeNumber(ordered);
        var envelopes = new ArrayList<PackedEnvelope>();
        for (var segment : segments) {
            var summaries = segment.stream().map(task -> summary(task, placements)).toList();
            for (var packed : EnvelopePacker.packEnvelopes(summaries, budgetTokens)) {
                envelopes.add(relabel(packed, next));
                next = next.add(BigInteger.ONE);
            }
        }
        return Allocation.builder().envelopes(envelopes).endsPhaseLoop(false).build();
    }

    /**
     * @param tasks the plan task records
     * @param envelopeId the envelope id to read
     * @return the tasks of the envelope, or empty when none carries the id
     */
    public static List<PlanTaskRecord> tasksOfEnvelope(List<PlanTaskRecord> tasks, String envelopeId) {
        Objects.requireNonNull(tasks, TASKS);
        Objects.requireNonNull(envelopeId, "envelopeId");
        return tasks.stream().filter(task -> envelopeId.equals(task.envelopeId())).toList();
    }

    /**
     * @param tasks the plan task records
     * @return the id of the next fresh envelope, one after the highest a task of the plan is in
     * @throws NullPointerException if the tasks are {@code null}
     */
    public static String nextEnvelopeId(List<PlanTaskRecord> tasks) {
        return "envelope-" + nextEnvelopeNumber(Objects.requireNonNull(tasks, TASKS));
    }

    private static List<PlanTaskRecord> allocationOrder(List<PlanTaskRecord> unassigned,
            Set<String> remediationTaskIds) {
        var byId = new HashMap<String, PlanTaskRecord>();
        unassigned.forEach(task -> byId.put(task.taskId(), task));
        var indegree = new HashMap<String, Integer>();
        var dependents = new HashMap<String, List<String>>();
        for (var task : unassigned) {
            var degree = 0;
            for (var dependency : task.dependsOn()) {
                if (byId.containsKey(dependency)) {
                    degree++;
                    dependents.computeIfAbsent(dependency, _ -> new ArrayList<>()).add(task.taskId());
                }
            }
            indegree.put(task.taskId(), degree);
        }
        var ready = new PriorityQueue<PlanTaskRecord>(Comparator
                .comparingInt((PlanTaskRecord task) -> remediationTaskIds.contains(task.taskId()) ? 1 : 0)
                .thenComparing(PlanTaskRecord::taskId));
        unassigned.stream().filter(task -> indegree.get(task.taskId()) == 0).forEach(ready::add);
        var allocationOrder = new ArrayList<PlanTaskRecord>(unassigned.size());
        while (!ready.isEmpty()) {
            var task = ready.poll();
            allocationOrder.add(task);
            for (var dependentId : dependents.getOrDefault(task.taskId(), List.of())) {
                if (indegree.merge(dependentId, -1, Integer::sum) == 0) {
                    ready.add(byId.get(dependentId));
                }
            }
        }
        if (allocationOrder.size() != unassigned.size()) {
            throw new IllegalArgumentException("task_dependency_cycle: the task graph carries a cycle");
        }
        return allocationOrder;
    }

    private static boolean blocked(List<PlanTaskRecord> ordered, PlanTaskRecord task) {
        if (task.dependsOn().isEmpty()) {
            return false;
        }
        var byId = new LinkedHashMap<String, PlanTaskRecord>();
        ordered.forEach(entry -> byId.put(entry.taskId(), entry));
        var seen = new HashSet<String>();
        var stack = new ArrayList<>(task.dependsOn());
        while (!stack.isEmpty()) {
            var dependency = stack.removeLast();
            if (!seen.add(dependency)) {
                continue;
            }
            var dependencyTask = byId.get(dependency);
            if (dependencyTask == null) {
                return true;
            }
            if (dependencyTask.status() == PlanTaskRecord.Status.INFEASIBLE
                    || dependencyTask.status() == PlanTaskRecord.Status.REMOVED) {
                return true;
            }
            stack.addAll(dependencyTask.dependsOn());
        }
        return false;
    }

    private static BigInteger nextEnvelopeNumber(List<PlanTaskRecord> tasks) {
        var highest = BigInteger.ZERO;
        for (var task : tasks) {
            var envelopeId = task.envelopeId();
            if (envelopeId == null) {
                continue;
            }
            var matcher = ENVELOPE_ID.matcher(envelopeId);
            if (matcher.matches()) {
                highest = highest.max(new BigInteger(matcher.group(1)));
            }
        }
        return highest.add(BigInteger.ONE);
    }

    private static PlannedTaskSummary summary(PlanTaskRecord task, Map<String, TaskPlacement> placements) {
        var placement = placements.getOrDefault(task.taskId(), new TaskPlacement(DEFAULT_MODULE, DEFAULT_ROLE));
        if (task.costSize() == null || task.predictedCostTokens() == null) {
            throw new IllegalArgumentException(
                    "The plan task " + task.taskId() + " carries no stamped cost size and predicted tokens");
        }
        var costSize = CostSize.valueOf(task.costSize().name());
        var predicted = task.predictedCostTokens();
        return PlannedTaskSummary.builder()
                .taskId(task.taskId())
                .moduleId(placement.moduleId())
                .role(placement.role())
                .skillUris(Set.copyOf(task.skills()))
                .tools(Set.of())
                .costSize(costSize)
                .predictedCostTokens(predicted)
                .dependsOnTaskIds(task.dependsOn())
                .build();
    }

    private static PackedEnvelope relabel(PackedEnvelope envelope, BigInteger number) {
        return PackedEnvelope.builder()
                .envelopeId("envelope-" + number)
                .moduleId(envelope.moduleId())
                .role(envelope.role())
                .taskIds(envelope.taskIds())
                .unionSkillUris(envelope.unionSkillUris())
                .tools(envelope.tools())
                .totalPredictedCostTokens(envelope.totalPredictedCostTokens())
                .build();
    }

    /**
     * @param allocation an allocation
     * @return the assigned envelope id of each task, in unmodifiable envelope order
     */
    public static Map<String, String> envelopeByTask(Allocation allocation) {
        Objects.requireNonNull(allocation, "allocation");
        var byTask = new LinkedHashMap<String, String>();
        for (var envelope : allocation.envelopes()) {
            for (var taskId : envelope.taskIds()) {
                byTask.put(taskId, envelope.envelopeId());
            }
        }
        return Collections.unmodifiableMap(byTask);
    }

    /**
     * @param envelopes packed envelopes
     * @param taskId    a task id
     * @return the number of envelopes that name the task
     */
    public static long occurrences(List<PackedEnvelope> envelopes, String taskId) {
        Objects.requireNonNull(envelopes, "envelopes");
        Objects.requireNonNull(taskId, "taskId");
        return envelopes.stream().filter(envelope -> envelope.taskIds().contains(taskId)).count();
    }
}
