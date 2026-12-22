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
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import lombok.Builder;

/**
 * The attribution state of a plan's per-task changes (PM-IMPL-7), derived from the {@code task_diff} rows of the
 * change ledger and never stored: {@code change_attribution} of Store Schemas § Change Ledger Record, Attribution
 * State.
 * <p>
 * The state is {@link State#MEASURED} when every completed task has a {@code task_diff} row, otherwise
 * {@link State#UNAVAILABLE}, which is what a task whose snapshot could not be taken leaves behind: its accepting
 * transaction appends no row. The same rule is applied per deliverable over the deliverable's completed tasks. The
 * per-task and per-deliverable path counts are keyed values that exist only where the deliverable is measured: under
 * an unavailable deliverable the keys of its tasks and its own key are absent, never zero, so a consumer cannot mistake
 * "not measured" for "changed nothing". A measured task that changed nothing has the count zero.
 * <p>
 * The derivation reads the rows it is given and the plan's task records for the set of completed tasks; it reads no
 * store and keeps no second record of the attribution.
 *
 * @param state                 the state over every completed task of the plan
 * @param deliverableStates     the state of each deliverable that has a completed task, by deliverable id
 * @param taskPathCounts        the number of changed paths of each task of a measured deliverable, by task id
 * @param deliverablePathCounts the number of distinct changed paths of each measured deliverable, by deliverable id
 * @since 0.1
 */
@Builder
public record ChangeAttribution(State state, SortedMap<String, State> deliverableStates,
SortedMap<String, Integer> taskPathCounts, SortedMap<String, Integer> deliverablePathCounts) {

    /** The attribution state. */
    public enum State {
        /** Every completed task has a {@code task_diff} row. */
        MEASURED("measured"),
        /** A completed task has no {@code task_diff} row. */
        UNAVAILABLE("unavailable");

        private final String wireName;

        State(String wireName) {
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
        public static Optional<State> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * Copies the maps.
     *
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if a count is keyed for a deliverable that is not measured
     */
    public ChangeAttribution {
        Objects.requireNonNull(state, "state");
        deliverableStates = copy(deliverableStates, "deliverableStates");
        taskPathCounts = copy(taskPathCounts, "taskPathCounts");
        deliverablePathCounts = copy(deliverablePathCounts, "deliverablePathCounts");
        for (var deliverable : deliverablePathCounts.keySet()) {
            if (deliverableStates.get(deliverable) != State.MEASURED) {
                throw new IllegalArgumentException(
                        "Only a measured deliverable carries a path count: " + deliverable);
            }
        }
    }

    private static <V> SortedMap<String, V> copy(Map<String, V> values, String name) {
        return Collections.unmodifiableSortedMap(new TreeMap<>(Objects.requireNonNull(values, name)));
    }

    /**
     * Derives the attribution from the ledger rows and the plan's tasks.
     *
     * @param rows  the rows of the plan's change ledger, in ledger order; rows of another kind are ignored
     * @param tasks the plan's tasks; only the completed ones are counted
     * @return the derived attribution
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static ChangeAttribution derive(List<ChangeLedgerRecord> rows, List<PlanTaskRecord> tasks) {
        Objects.requireNonNull(rows, "rows");
        Objects.requireNonNull(tasks, "tasks");
        var pathsByTask = new LinkedHashMap<String, List<String>>();
        for (var row : rows) {
            if (row.kind() == ChangeLedgerRecord.Kind.TASK_DIFF && row.taskId() != null) {
                pathsByTask.put(row.taskId(), row.changedPaths());
            }
        }
        var completedByDeliverable = new TreeMap<String, List<String>>();
        for (var task : tasks) {
            if (task.status() == PlanTaskRecord.Status.COMPLETED) {
                completedByDeliverable.computeIfAbsent(task.deliverableId(), _ -> new ArrayList<>())
                        .add(task.taskId());
            }
        }
        var deliverableStates = new TreeMap<String, State>();
        var taskCounts = new TreeMap<String, Integer>();
        var deliverableCounts = new TreeMap<String, Integer>();
        var overall = State.MEASURED;
        for (var deliverable : completedByDeliverable.entrySet()) {
            var taskIds = deliverable.getValue();
            if (!pathsByTask.keySet().containsAll(taskIds)) {
                deliverableStates.put(deliverable.getKey(), State.UNAVAILABLE);
                overall = State.UNAVAILABLE;
                continue;
            }
            deliverableStates.put(deliverable.getKey(), State.MEASURED);
            var distinct = new TreeSet<String>();
            for (var taskId : taskIds) {
                var paths = pathsByTask.get(taskId);
                taskCounts.put(taskId, paths.size());
                distinct.addAll(paths);
            }
            deliverableCounts.put(deliverable.getKey(), distinct.size());
        }
        return new ChangeAttribution(overall, deliverableStates, taskCounts, deliverableCounts);
    }

    /**
     * @param taskId a task id
     * @return the number of paths the task changed; empty when the task's deliverable is not measured or the task is
     *         not completed
     */
    public OptionalInt taskPathCount(String taskId) {
        var count = taskPathCounts.get(Objects.requireNonNull(taskId, "taskId"));
        return count == null ? OptionalInt.empty() : OptionalInt.of(count);
    }

    /**
     * @param deliverableId a deliverable id
     * @return the number of distinct paths the deliverable's tasks changed; empty when the deliverable is not measured
     */
    public OptionalInt deliverablePathCount(String deliverableId) {
        var count = deliverablePathCounts.get(Objects.requireNonNull(deliverableId, "deliverableId"));
        return count == null ? OptionalInt.empty() : OptionalInt.of(count);
    }
}
