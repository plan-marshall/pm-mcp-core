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

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

/**
 * The change set of one plan task (PM-IMPL-7; Phase Workflows § Task Envelope Execution, item 2 (c)): the paths the
 * task itself changed, and the paths that changed between the end of the task before it and its own start, which are
 * no task's.
 * <p>
 * A task answers for its own changes only. Where the task's record holds a start snapshot, its changed paths are the
 * paths whose entry differs between that start and its end snapshot; what changed between the predecessor's end and
 * the start (the commit of a chain tail, a sweep, a rewrite by a verification) is {@link #unattributed()} and is never
 * charged to the task. A task whose record holds no start snapshot keeps the earlier measure: its changed paths are
 * measured against the predecessor's end, or against the base, the empty set, when no task ended before it, and nothing
 * is unattributed.
 * <p>
 * Each of the two sets is unknown when a snapshot it is measured from is unavailable; unknown is never the empty set.
 *
 * @param changedPaths      the paths the task changed, sorted; {@code null} when they cannot be measured
 * @param unattributedPaths the paths changed between the predecessor's end and the task's start, sorted; {@code null}
 *                          when they cannot be measured
 * @since 0.1
 */
public record TaskChangeSet(@Nullable List<String> changedPaths, @Nullable List<String> unattributedPaths) {

    /** Copies the lists. */
    public TaskChangeSet {
        changedPaths = changedPaths == null ? null : List.copyOf(changedPaths);
        unattributedPaths = unattributedPaths == null ? null : List.copyOf(unattributedPaths);
    }

    /**
     * Measures the change set of a task from the persisted snapshots.
     *
     * @param planTasks the plan's tasks, from which the predecessor's end snapshot is read
     * @param task      the task, with its start snapshot where it has one
     * @param end       the task's end snapshot
     * @return the change set
     * @throws NullPointerException if an argument or a task is {@code null}
     */
    public static TaskChangeSet of(List<PlanTaskRecord> planTasks, PlanTaskRecord task, TaskSnapshot end) {
        Objects.requireNonNull(planTasks, "planTasks");
        Objects.requireNonNull(task, "task");
        Objects.requireNonNull(end, "end");
        var previousEnd = PlanTaskRecord.previousEndSnapshot(planTasks, task.taskId()).orElse(null);
        var start = task.snapshot() == null ? null : task.snapshot().start();
        if (start == null) {
            return new TaskChangeSet(end.changedPathsSince(previousEnd).orElse(null), List.of());
        }
        return new TaskChangeSet(end.changedPathsSince(start).orElse(null),
                start.changedPathsSince(previousEnd).orElse(null));
    }

    /** @return the paths the task changed, possibly none; empty as an answer when they cannot be measured */
    public Optional<List<String>> changed() {
        return Optional.ofNullable(changedPaths);
    }

    /**
     * @return the paths that changed between the predecessor's end and the task's start, possibly none; empty as an
     *         answer when they cannot be measured
     */
    public Optional<List<String>> unattributed() {
        return Optional.ofNullable(unattributedPaths);
    }
}
