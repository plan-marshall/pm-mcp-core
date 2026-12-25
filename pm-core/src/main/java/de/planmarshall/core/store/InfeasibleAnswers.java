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

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import de.planmarshall.core.store.PlanTaskRecord.Status;

/**
 * What the re-plannings of a plan did about its infeasible plan tasks (PM-WF-17), and the one rule that says which of
 * them are settled. The status {@code infeasible} is terminal, so no task record says it.
 * <p>
 * An infeasible task is settled when one of these holds:
 * <ul>
 * <li>the outline no longer holds its deliverable as active: a revision removed or deferred it, whatever its trigger,
 * and the plan no longer promises that work;</li>
 * <li>a re-planning that named the task took a revision and the plan went on ({@link #revised()});</li>
 * <li>a re-planning that named the task went back to the outline ({@link #reauthored()}) and a plan task
 * {@linkplain PlanTaskRecord#replaces() replaces} it.</li>
 * </ul>
 * A settled task raises no trigger and holds the plan no longer. Every other infeasible task does both.
 *
 * @param revised    the tasks a re-planning answered by the revision it applied
 * @param reauthored the tasks a re-entry at the outline named, without those another re-planning answered
 * @since 0.1
 */
public record InfeasibleAnswers(Set<String> revised, Set<String> reauthored) {

    /**
     * Copies the sets.
     *
     * @throws NullPointerException if a set or an id is {@code null}
     */
    public InfeasibleAnswers {
        revised = Set.copyOf(revised);
        var open = new HashSet<>(reauthored);
        open.removeAll(revised);
        reauthored = Set.copyOf(open);
    }

    /** @return the answers of a plan without a re-planning */
    public static InfeasibleAnswers none() {
        return new InfeasibleAnswers(Set.of(), Set.of());
    }

    /**
     * @param tasks   the plan's tasks
     * @param outline the plan's outline store
     * @return the ids of the infeasible plan tasks that are settled
     * @throws NullPointerException if an argument is {@code null}
     */
    public Set<String> settled(List<PlanTaskRecord> tasks, OutlineStore outline) {
        Objects.requireNonNull(outline, "outline");
        var answered = answered(tasks);
        return tasks.stream().filter(task -> task.status() == Status.INFEASIBLE)
                .filter(task -> answered.contains(task.taskId()) || !outline.active(task.deliverableNumber()))
                .map(PlanTaskRecord::taskId).collect(Collectors.toUnmodifiableSet());
    }

    /**
     * @param tasks the plan's tasks
     * @return the ids of the tasks a re-planning answered: by its revision, or by the successor the derivation after
     *         its re-entry at the outline wrote
     * @throws NullPointerException if the argument is {@code null}
     */
    public Set<String> answered(List<PlanTaskRecord> tasks) {
        var answered = new HashSet<>(revised);
        tasks.stream().map(PlanTaskRecord::replaces).filter(Objects::nonNull).filter(reauthored::contains)
                .forEach(answered::add);
        return Set.copyOf(answered);
    }

    /**
     * @param tasks the plan's tasks
     * @return the ids of the tasks a re-entry at the outline named and no task replaces yet, which the task
     *         derivation owes a successor
     * @throws NullPointerException if the argument is {@code null}
     */
    public Set<String> owedSuccessor(List<PlanTaskRecord> tasks) {
        var owed = new HashSet<>(reauthored);
        owed.removeAll(answered(tasks));
        return Set.copyOf(owed);
    }
}
