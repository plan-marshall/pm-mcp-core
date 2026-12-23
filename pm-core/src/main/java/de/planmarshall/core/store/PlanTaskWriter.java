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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;

/**
 * The writer of the plan-task records {@code tasks/TASK-NNN.json} through the plan's transaction, guarded by
 * {@link TaskGraphValidator} before any task file is written.
 * <p>
 * A batch creates the derived tasks and an amendment replaces one existing task; both check the complete graph of
 * the plan's existing tasks and the written ones first, and a refused graph stages nothing. The codec
 * {@link PlanTaskCodec} remains the one strict reader and writer of the record; this type stages its bytes as
 * create targets of a batch or a replace target of an amendment in the caller's {@link ScopeTransaction}.
 *
 * @since 0.1
 */
@UtilityClass
public class PlanTaskWriter {

    private static final String TRANSACTION = "transaction";

    /** The relative path of one task record below the plan's path base. */
    public static final String TASKS_DIRECTORY = "tasks";

    /**
     * @param taskId the task id, {@code TASK-NNN}
     * @return the store path of its record, relative to the plan's path base
     */
    public static String storePath(String taskId) {
        return TASKS_DIRECTORY + "/" + Objects.requireNonNull(taskId, "taskId") + ".json";
    }

    /**
     * Checks the complete graph and stages the created tasks when it is accepted.
     *
     * @param transaction the open transaction of the plan scope
     * @param existing    the plan's existing tasks
     * @param created     the tasks to create
     * @return the graph check's result; on a refusal nothing is staged
     * @throws NullPointerException     if an argument or a task is {@code null}
     * @throws IllegalArgumentException if a task id occurs twice
     */
    public static TaskGraphValidator.Result writeBatch(ScopeTransaction transaction,
            List<PlanTaskRecord> existing, List<PlanTaskRecord> created) {
        Objects.requireNonNull(transaction, TRANSACTION);
        Objects.requireNonNull(existing, "existing");
        Objects.requireNonNull(created, "created");
        var combined = new ArrayList<>(existing);
        combined.addAll(created);
        var result = TaskGraphValidator.validate(combined);
        if (result instanceof TaskGraphValidator.Accepted) {
            for (var task : created) {
                transaction.create(storePath(task.taskId()), PlanTaskCodec.write(task));
            }
        }
        return result;
    }

    /**
     * Checks the complete graph with one existing task replaced and stages the amendment when it is accepted. An
     * amended implementing or testing task that carries no criterion is refused first, with the detail
     * {@value PlanTaskRecord#VERIFICATION_CRITERION_MISSING}, and nothing is staged.
     *
     * @param transaction the open transaction of the plan scope
     * @param existing    the plan's existing tasks
     * @param amended     the amended record of one existing task
     * @return the graph check's result or the criterion refusal; on a refusal nothing is staged
     * @throws NullPointerException     if an argument or a task is {@code null}
     * @throws IllegalArgumentException if the amended task is no task of the plan or a task id occurs twice
     */
    public static TaskGraphValidator.Result amend(ScopeTransaction transaction,
            List<PlanTaskRecord> existing, PlanTaskRecord amended) {
        Objects.requireNonNull(transaction, TRANSACTION);
        Objects.requireNonNull(existing, "existing");
        Objects.requireNonNull(amended, "amended");
        var combined = new LinkedHashMap<String, PlanTaskRecord>();
        for (var task : existing) {
            Objects.requireNonNull(task, "task");
            if (combined.putIfAbsent(task.taskId(), task) != null) {
                throw new IllegalArgumentException("The task id occurs twice: " + task.taskId());
            }
        }
        if (!combined.containsKey(amended.taskId())) {
            throw new IllegalArgumentException("The amended task is no task of the plan: " + amended.taskId());
        }
        if (amended.lacksRequiredCriterion()) {
            return new TaskGraphValidator.Refused(PlanTaskRecord.VERIFICATION_CRITERION_MISSING,
                    List.of(amended.taskId()),
                    "the amended task '%s' of profile %s carries no criterion"
                            .formatted(amended.taskId(), amended.profile().wireName()));
        }
        combined.put(amended.taskId(), amended);
        var result = TaskGraphValidator.validate(new ArrayList<>(combined.values()));
        if (result instanceof TaskGraphValidator.Accepted) {
            transaction.replace(storePath(amended.taskId()), PlanTaskCodec.write(amended));
        }
        return result;
    }

    /**
     * Stages the end of a task in the transaction that ends it (PM-IMPL-7): the accepting transaction of its submit,
     * with the record in status {@code completed}, or the transaction of its {@code infeasible:TASK-NNN}, with the
     * record in status {@code infeasible}. The ended record carries the snapshot taken when the task ended, and the
     * writer places that end among the plan's ended tasks ({@link PlanTaskRecord#withEndOrderAfter(List)}).
     * <p>
     * The caller's record is checked against the durable record first, under the scope lock the transaction holds: only
     * a task whose stored record equals the given one and has not ended is ended. A task another writer already
     * completed, moved or disposed of is left as it is and nothing is staged, so an end accepted twice writes once.
     * The graph is not checked again, because a status change adds no dependency.
     *
     * @param transaction the open transaction of the plan scope
     * @param task        the task as the caller read it, not ended
     * @param ended       the same task in its terminal status, with its end snapshot
     * @param planTasks   the plan's tasks as the caller read them under the scope lock
     * @return the ended record that was staged, with its end order; empty when the durable record is absent, differs
     *         from the given one or has ended, and nothing was staged
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the ended record is another task's, is not terminal or carries no end
     *                                  snapshot
     * @throws StoreRefusal             if the stored record is unreadable
     */
    public static Optional<PlanTaskRecord> end(ScopeTransaction transaction, PlanTaskRecord task,
            PlanTaskRecord ended, List<PlanTaskRecord> planTasks) {
        Objects.requireNonNull(ended, "ended");
        Objects.requireNonNull(planTasks, "planTasks");
        if (!sameDurable(transaction, task)) {
            return Optional.empty();
        }
        if (!ended.taskId().equals(task.taskId()) || !ended.status().terminal()) {
            throw new IllegalArgumentException("The ended record is the terminal record of the same task");
        }
        var placed = ended.withEndOrderAfter(planTasks);
        transaction.replace(storePath(task.taskId()), PlanTaskCodec.write(placed));
        return Optional.of(placed);
    }

    /**
     * Stages a change of a task that stays in progress: the hold of its submit, the job the hold is bound to, or the
     * release of the hold. The caller's record is checked against the durable record as {@link #end} checks it, so a
     * hold another writer changed meanwhile is not overwritten.
     *
     * @param transaction the open transaction of the plan scope
     * @param task        the task as the caller read it, in progress
     * @param changed     the same task, still in progress
     * @return the record that was staged; empty when the durable record is absent, differs from the given one or is
     *         not in progress, and nothing was staged
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the changed record is another task's or is not in progress
     * @throws StoreRefusal             if the stored record is unreadable
     */
    public static Optional<PlanTaskRecord> hold(ScopeTransaction transaction, PlanTaskRecord task,
            PlanTaskRecord changed) {
        Objects.requireNonNull(changed, "changed");
        if (!sameDurable(transaction, task) || task.status() != PlanTaskRecord.Status.IN_PROGRESS) {
            return Optional.empty();
        }
        if (!changed.taskId().equals(task.taskId()) || changed.status() != PlanTaskRecord.Status.IN_PROGRESS) {
            throw new IllegalArgumentException("The changed record is the in-progress record of the same task");
        }
        transaction.replace(storePath(task.taskId()), PlanTaskCodec.write(changed));
        return Optional.of(changed);
    }

    /**
     * Reads the durable record of a task under the scope lock of the transaction.
     *
     * @param transaction the open transaction of the plan scope
     * @param taskId      the task id
     * @return the stored record; empty when the plan holds no such task
     * @throws NullPointerException if an argument is {@code null}
     * @throws StoreRefusal         if the stored record is unreadable
     */
    public static Optional<PlanTaskRecord> durable(ScopeTransaction transaction, String taskId) {
        Objects.requireNonNull(transaction, TRANSACTION);
        var file = transaction.scope().resolve(storePath(taskId));
        return StoreSnapshot.read(file).content().map(document -> PlanTaskCodec.read(file, document));
    }

    private static boolean sameDurable(ScopeTransaction transaction, PlanTaskRecord task) {
        Objects.requireNonNull(task, "task");
        var stored = durable(transaction, task.taskId());
        return stored.isPresent() && stored.get().equals(task) && !task.status().terminal();
    }
}
