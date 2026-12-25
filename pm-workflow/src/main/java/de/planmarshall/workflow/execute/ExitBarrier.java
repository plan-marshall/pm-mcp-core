/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.execute;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.WorktreeGitRead;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.RemediationCause;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.workflow.execute.FreshnessVerdictSource.Freshness;
import de.planmarshall.workflow.execute.FreshnessVerdictSource.State;

/**
 * The exit barrier of {@code execute.exit-barrier}: the execute phase ends only when two gates agree, the
 * pending-tasks gate with a clean tree and the freshness gate of the working-tree hash.
 * <p>
 * Both gates are read before either is acted on, so one result carries every reason. The route is then the first
 * of these that applies:
 * <ol>
 * <li>{@link Route#GUARD_INDETERMINATE} when the status of the tree cannot be read
 * ({@value #TREE_STATUS_UNREADABLE}).</li>
 * <li>{@link Route#DIRTY} when the tree has an uncommitted path, which the result names; the route writes the
 * remediation cause {@code exit_barrier}.</li>
 * <li>{@link Route#GUARD_INDETERMINATE} when the freshness gate cannot be read: the working-tree hash is not
 * measured, the verdict is {@code undecidable} without a reason, or it carries a reason no sweep clears
 * ({@code unrecognized_build_notation}, {@code ledger_unreadable}, {@code worktree_sha_unavailable}).</li>
 * <li>{@link Route#RUNNABLE_OPEN} when a task is open and a task is runnable or in progress.</li>
 * <li>{@link Route#GUARD_INDETERMINATE} with {@value #SUCCESSORS_WAITING} when tasks are open, none is runnable, an
 * infeasible task exists and every infeasible task is settled: the tasks that still wait behind a settled task
 * raise no trigger, so the barrier refuses and names them.</li>
 * <li>{@link Route#NONE_RUNNABLE} when a task is open and none is runnable, and when no task is open but an
 * infeasible task is not settled (no re-planning has answered it and its deliverable is active): such a task is
 * never a pass. The route leads to {@code execute.replan}, where the trigger {@code infeasible} is raised once
 * more.</li>
 * <li>{@link Route#STALE} when the evidence does not cover the tree: the verdict is {@code stale} or
 * {@code undecidable} for a reason a rebuild clears, or the working-tree hash moved after the sweep
 * ({@value #TREE_MODIFIED}).</li>
 * <li>{@link Route#PASS} otherwise.</li>
 * </ol>
 * A gate that cannot be read is never a pass, whichever gate it is.
 *
 * @since 0.1
 */
@UtilityClass
public class ExitBarrier {

    /** The reason of a tree whose status git could not read. */
    public static final String TREE_STATUS_UNREADABLE = "tree_status_unreadable";

    /** The stale reason of a working-tree hash that cannot be measured. */
    public static final String SHA_UNAVAILABLE = "worktree_sha_unavailable";

    /** The stale reason of a tree that changed since the sweep built it. */
    public static final String TREE_MODIFIED = "tree_modified_since_build";

    /** The reason of a freshness verdict {@code undecidable} that names no reason. */
    public static final String FRESHNESS_UNDECIDABLE = "freshness_undecidable";

    /** The reason of open tasks that wait behind a settled infeasible task. */
    public static final String SUCCESSORS_WAITING = "answered_infeasible_successors_waiting";

    /** The stale reasons no sweep clears. */
    public static final Set<String> UNCLEARABLE = Set.of("unrecognized_build_notation", "ledger_unreadable",
            SHA_UNAVAILABLE);

    /** The route of {@code execute.exit-barrier}. */
    public enum Route {
        /** To the phase's exit {@code exit}. */
        PASS("pass"),
        /** To {@code execute.remediation-commit}. */
        DIRTY("dirty"),
        /** To {@code execute.verify-sweep}. */
        STALE("stale"),
        /** To {@code execute.envelope-ready}. */
        RUNNABLE_OPEN("runnable_open"),
        /** To {@code execute.replan}. */
        NONE_RUNNABLE("none_runnable"),
        /** The condition {@code guard_indeterminate} on the state. */
        GUARD_INDETERMINATE("guard_indeterminate");

        private final String wireName;

        Route(String wireName) {
            this.wireName = wireName;
        }

        /** @return the route as the state catalogue spells it */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * What the barrier reads besides its two ports.
     *
     * @param tasks              the plan's tasks
     * @param settledInfeasible  the settled infeasible tasks
     *                           ({@link de.planmarshall.core.store.InfeasibleAnswers#settled})
     * @param sweepWorktreeSha   the working-tree hash the verify sweep ran against; {@code null} when none is known
     * @param worktreeSha        the working-tree hash of the tree now; {@code null} when it cannot be measured
     * @since 0.1
     */
    @Builder
    public record Input(List<PlanTaskRecord> tasks, Set<String> settledInfeasible,
    @Nullable String sweepWorktreeSha, @Nullable String worktreeSha) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Input {
            tasks = List.copyOf(Objects.requireNonNull(tasks, "tasks"));
            settledInfeasible = Set.copyOf(Objects.requireNonNull(settledInfeasible, "settledInfeasible"));
        }
    }

    /**
     * A task that is not completed, as the diagnostics of the barrier list it.
     *
     * @param taskId      the task
     * @param status      its status
     * @param disposition its disposition; {@code null} for a task that has none
     * @since 0.1
     */
    public record Unfinished(String taskId, Status status, PlanTaskRecord.@Nullable Disposition disposition) {
    }

    /**
     * The result of the barrier: its route and what both gates found.
     *
     * @param route        the route
     * @param reason       why the route is {@link Route#GUARD_INDETERMINATE}; {@code null} for every other route
     * @param dirtyPaths   the uncommitted paths of the tree
     * @param staleReasons the stale reasons of the freshness gate
     * @param tasks        the ids of the tasks the route is about: the open tasks, or the unsettled infeasible ones
     *                     when none is open
     * @param counts       the number of tasks of every status
     * @param unfinished   every task that is not {@code completed}, with its status and its disposition, whatever
     *                     the route
     * @since 0.1
     */
    @Builder
    public record Result(Route route, @Nullable String reason, List<String> dirtyPaths, List<String> staleReasons,
    List<String> tasks, Map<Status, Integer> counts, List<Unfinished> unfinished) {

        /** @return the remediation cause the route writes: {@code exit_barrier} for dirty, else none */
        public Optional<RemediationCause> remediationCause() {
            return route == Route.DIRTY ? Optional.of(RemediationCause.EXIT_BARRIER) : Optional.empty();
        }
    }

    /**
     * Reads both gates and routes.
     *
     * @param input     the tasks and the working-tree hashes
     * @param git       the status read of the plan's worktree
     * @param freshness the source of the freshness verdict
     * @return the result of the barrier
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the task graph is corrupt
     */
    public static Result evaluate(Input input, WorktreeGitRead git, FreshnessVerdictSource freshness) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(git, "git");
        Objects.requireNonNull(freshness, "freshness");
        var porcelain = git.statusPorcelain();
        var dirty = porcelain.failed() ? List.<String>of() : dirtyPaths(porcelain.value());
        var fresh = freshness(input, freshness);
        var open = ids(input.tasks(), task -> task.status() == Status.PENDING || task.status() == Status.IN_PROGRESS);
        var unsettled = ids(input.tasks(), task -> task.status() == Status.INFEASIBLE
                && !input.settledInfeasible().contains(task.taskId()));
        var result = Result.builder().dirtyPaths(dirty).staleReasons(fresh.staleReasons())
                .tasks(open.isEmpty() ? unsettled : open).counts(counts(input.tasks()))
                .unfinished(input.tasks().stream().filter(task -> task.status() != Status.COMPLETED)
                        .map(task -> new Unfinished(task.taskId(), task.status(), task.disposition())).toList());
        if (porcelain.failed()) {
            return result.route(Route.GUARD_INDETERMINATE).reason(TREE_STATUS_UNREADABLE).build();
        }
        if (!dirty.isEmpty()) {
            return result.route(Route.DIRTY).build();
        }
        var unreadable = unreadable(fresh);
        if (unreadable.isPresent()) {
            return result.route(Route.GUARD_INDETERMINATE).reason(unreadable.get()).build();
        }
        if (!open.isEmpty()) {
            var route = tasksRoute(input, unsettled);
            return result.route(route).reason(route == Route.GUARD_INDETERMINATE ? SUCCESSORS_WAITING : null).build();
        }
        if (!unsettled.isEmpty()) {
            return result.route(Route.NONE_RUNNABLE).build();
        }
        return result.route(covers(fresh) ? Route.PASS : Route.STALE).build();
    }

    /**
     * Writes what the route owes the status: the remediation cause {@code exit_barrier} of the route dirty.
     *
     * @param scope       the plan scope
     * @param transaction the scope transaction of the transition
     * @param result      the result of the barrier
     * @throws NullPointerException if an argument is {@code null}
     */
    public static void settle(JournalScope scope, ScopeTransaction transaction, Result result) {
        Objects.requireNonNull(result, "result");
        result.remediationCause().ifPresent(cause -> RemediationEntry.write(scope, transaction, cause));
    }

    /** The route of a plan with open tasks: runnable, waiting behind a settled infeasible task, or none runnable. */
    private static Route tasksRoute(Input input, List<String> unsettled) {
        var held = input.tasks().stream().anyMatch(task -> task.status() == Status.IN_PROGRESS);
        if (held || !PlanTaskRecord.runnableTasks(input.tasks()).isEmpty()) {
            return Route.RUNNABLE_OPEN;
        }
        var settledHolds = unsettled.isEmpty() && input.tasks().stream()
                .anyMatch(task -> task.status() == Status.INFEASIBLE);
        return settledHolds ? Route.GUARD_INDETERMINATE : Route.NONE_RUNNABLE;
    }

    /**
     * The verdict of the source. A hash that moved after the sweep turns only covering evidence into a modified tree:
     * a source that is stale or undecidable keeps its own reason, so a failed build is never reported as a change.
     */
    private static Freshness freshness(Input input, FreshnessVerdictSource source) {
        var now = input.worktreeSha();
        if (now == null) {
            return new Freshness(State.UNDECIDABLE, List.of(SHA_UNAVAILABLE));
        }
        var current = source.verdict(now);
        var moved = input.sweepWorktreeSha() != null && !now.equals(input.sweepWorktreeSha());
        return moved && covers(current) ? new Freshness(State.STALE, List.of(TREE_MODIFIED)) : current;
    }

    private static boolean covers(Freshness fresh) {
        return fresh.state() == State.FRESH || fresh.state() == State.EXEMPT;
    }

    private static Optional<String> unreadable(Freshness fresh) {
        if (fresh.state() != State.STALE && fresh.state() != State.UNDECIDABLE) {
            return Optional.empty();
        }
        if (fresh.state() == State.UNDECIDABLE && fresh.staleReasons().isEmpty()) {
            return Optional.of(FRESHNESS_UNDECIDABLE);
        }
        return fresh.staleReasons().stream().filter(UNCLEARABLE::contains).findFirst();
    }

    /** The status letters of a rename and a copy, in either column; such an entry is followed by its origin. */
    private static final String RENAMED = "RC";

    /** The paths of {@code git status --porcelain=v1 -z}: one entry per NUL, a rename followed by its origin. */
    private static List<String> dirtyPaths(String porcelain) {
        var paths = new ArrayList<String>();
        var entries = porcelain.split("\0");
        var index = 0;
        while (index < entries.length) {
            var entry = entries[index];
            index++;
            if (entry.length() >= 4) {
                paths.add(entry.substring(3));
                if (RENAMED.indexOf(entry.charAt(0)) >= 0 || RENAMED.indexOf(entry.charAt(1)) >= 0) {
                    index++;
                }
            }
        }
        return List.copyOf(paths);
    }

    private static List<String> ids(List<PlanTaskRecord> tasks, Predicate<PlanTaskRecord> held) {
        return tasks.stream().filter(held).map(PlanTaskRecord::taskId).toList();
    }

    private static Map<Status, Integer> counts(List<PlanTaskRecord> tasks) {
        var counts = new EnumMap<Status, Integer>(Status.class);
        for (var status : Status.values()) {
            counts.put(status, 0);
        }
        tasks.forEach(task -> counts.merge(task.status(), 1, Integer::sum));
        return Map.copyOf(counts);
    }
}
