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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.TreeSet;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.PlanTaskRecord.Status;

/**
 * The plan-task graph check of Phase 4 ({@code TaskGraphValidator}, Phase Workflows § Deterministic Task Derivation,
 * item 2; Store Schemas § Task Record, Dependencies).
 * <p>
 * The check is pure over the complete task graph and answers a value: either the task order of Kahn's topological
 * sort, ties broken by {@code task_id}, or the refusal. A refusal is {@code invalid_link_args} with the {@code detail}
 * {@value #TASK_DEPENDENCY_CYCLE} or {@value #TASK_DEPENDENCY_UNRESOLVED} and names the tasks: a dependency naming a
 * task the plan does not hold (for every task), an active task's dependency on a task in status {@code removed} or
 * {@code infeasible}, and every cycle including a self-dependency. Historical dependencies of terminal tasks
 * ({@code completed}, {@code infeasible}, {@code removed}) on {@code removed} or {@code infeasible} tasks are ignored,
 * so dropping a deliverable with several tasks does not refuse on their internal chain. A cycle is named by the
 * depth-first path {@code TASK-A -> ... -> TASK-A}.
 * <p>
 * The refusals the records already hold are not rebuilt here: {@link OutlineRecord} refuses a duplicate, an unknown
 * and a self {@code depends} of a deliverable, and {@code task-record.schema.json} keeps {@code depends_on} unique.
 *
 * @since 0.1
 */
@UtilityClass
public class TaskGraphValidator {

    /** The refusal detail of a cycle, including a self-dependency. */
    public static final String TASK_DEPENDENCY_CYCLE = "task_dependency_cycle";

    /**
     * The refusal detail of a dependency the plan cannot resolve: a task the plan does not hold, or one in status
     * {@code removed} or {@code infeasible}.
     */
    public static final String TASK_DEPENDENCY_UNRESOLVED = "task_dependency_unresolved";

    /** The result of the graph check: an order or a refusal, never an exception to catch. */
    public sealed interface Result permits Accepted, Refused {
    }

    /**
     * The accepted graph in Kahn order, ties broken by {@code task_id}.
     *
     * @param order the tasks in dependency order
     * @since 0.1
     */
    public record Accepted(List<PlanTaskRecord> order) implements Result {

        /**
         * @throws NullPointerException if the order is {@code null}
         */
        public Accepted {
            order = List.copyOf(Objects.requireNonNull(order, "order"));
        }
    }

    /**
     * A refused graph, a value carrying the refusal detail and the tasks it names.
     *
     * @param detail  {@value #TASK_DEPENDENCY_CYCLE} or {@value #TASK_DEPENDENCY_UNRESOLVED}; the guarded amendment
     *                of {@link PlanTaskWriter} also answers {@value PlanTaskRecord#VERIFICATION_CRITERION_MISSING}
     * @param tasks   the tasks the refusal names, in the order of the path or the dependency
     * @param message the refusal sentence
     * @since 0.1
     */
    public record Refused(String detail, List<String> tasks, String message) implements Result {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Refused {
            Objects.requireNonNull(detail, "detail");
            tasks = List.copyOf(Objects.requireNonNull(tasks, "tasks"));
            Objects.requireNonNull(message, "message");
        }
    }

    /**
     * Checks the complete task graph.
     *
     * @param tasks the plan tasks of the graph
     * @return the order of the accepted graph or the refusal
     * @throws NullPointerException     if the list or a task is {@code null}
     * @throws IllegalArgumentException if a task id occurs twice in the list
     */
    public static Result validate(List<PlanTaskRecord> tasks) {
        Objects.requireNonNull(tasks, "tasks");
        var byId = new LinkedHashMap<String, PlanTaskRecord>();
        for (var task : tasks) {
            Objects.requireNonNull(task, "task");
            if (byId.putIfAbsent(task.taskId(), task) != null) {
                throw new IllegalArgumentException("The task id occurs twice: " + task.taskId());
            }
        }
        var ids = new TreeSet<>(byId.keySet());
        var unresolved = firstUnresolvedDependency(ids, byId);
        if (unresolved.isPresent()) {
            return unresolved.get();
        }
        var marks = new HashMap<String, Integer>();
        var stack = new ArrayList<String>();
        for (var id : ids) {
            var cycle = detectCycle(id, byId, marks, stack);
            if (cycle.isPresent()) {
                return new Refused(TASK_DEPENDENCY_CYCLE, cycle.get(),
                        TASK_DEPENDENCY_CYCLE + ": " + String.join(" -> ", cycle.get()));
            }
        }
        return new Accepted(kahnOrder(byId));
    }

    /**
     * @param result a result of the check
     * @return whether the graph was refused
     */
    public static boolean refused(Result result) {
        return Objects.requireNonNull(result, "result") instanceof Refused;
    }

    private static Optional<Refused> firstUnresolvedDependency(TreeSet<String> ids,
            Map<String, PlanTaskRecord> byId) {
        for (var id : ids) {
            var task = byId.get(id);
            for (var dependencyId : task.dependsOn()) {
                var dependency = byId.get(dependencyId);
                if (dependency == null) {
                    return Optional.of(new Refused(TASK_DEPENDENCY_UNRESOLVED, List.of(task.taskId(), dependencyId),
                            "%s: %s depends on %s, which the plan does not hold".formatted(
                                    TASK_DEPENDENCY_UNRESOLVED, task.taskId(), dependencyId)));
                }
            }
        }
        for (var id : ids) {
            var task = byId.get(id);
            if (task.status().terminal()) {
                continue;
            }
            for (var dependencyId : task.dependsOn()) {
                var dependency = byId.get(dependencyId);
                if (dependency.status() == Status.REMOVED || dependency.status() == Status.INFEASIBLE) {
                    return Optional.of(new Refused(TASK_DEPENDENCY_UNRESOLVED, List.of(task.taskId(), dependencyId),
                            "%s: %s depends on %s in status %s".formatted(TASK_DEPENDENCY_UNRESOLVED,
                                    task.taskId(), dependencyId, dependency.status().wireName())));
                }
            }
        }
        return Optional.empty();
    }

    private static Optional<List<String>> detectCycle(String id, Map<String, PlanTaskRecord> byId,
            Map<String, Integer> marks, List<String> stack) {
        var mark = marks.getOrDefault(id, 0);
        if (mark == 2) {
            return Optional.empty();
        }
        if (mark == 1) {
            var cycle = new ArrayList<>(stack.subList(stack.indexOf(id), stack.size()));
            cycle.add(id);
            return Optional.of(List.copyOf(cycle));
        }
        marks.put(id, 1);
        stack.add(id);
        for (var dependency : byId.get(id).dependsOn()) {
            var found = detectCycle(dependency, byId, marks, stack);
            if (found.isPresent()) {
                return found;
            }
        }
        stack.remove(stack.size() - 1);
        marks.put(id, 2);
        return Optional.empty();
    }

    private static List<PlanTaskRecord> kahnOrder(Map<String, PlanTaskRecord> byId) {
        var indegree = new HashMap<String, Integer>();
        var dependents = new HashMap<String, List<String>>();
        for (var task : byId.values()) {
            indegree.put(task.taskId(), task.dependsOn().size());
            for (var dependency : task.dependsOn()) {
                dependents.computeIfAbsent(dependency, _ -> new ArrayList<>()).add(task.taskId());
            }
        }
        var ready = readyTasks(indegree);
        return drainQueue(byId, indegree, dependents, ready);
    }

    private static PriorityQueue<String> readyTasks(Map<String, Integer> indegree) {
        var ready = new PriorityQueue<String>();
        indegree.forEach((id, degree) -> {
            if (degree == 0) {
                ready.add(id);
            }
        });
        return ready;
    }

    private static List<PlanTaskRecord> drainQueue(Map<String, PlanTaskRecord> byId,
            Map<String, Integer> indegree, Map<String, List<String>> dependents, PriorityQueue<String> ready) {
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
        return List.copyOf(ordered);
    }
}
