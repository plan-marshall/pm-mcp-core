/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import java.util.List;
import java.util.Set;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.spi.WorkflowClock;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;

/**
 * The operator's pause of a plan (Runtime Lifecycle § Pausing and Starting a Plan): whether it holds the plan at a
 * state, and the instant the hold is reached at.
 *
 * @since 0.1
 */
@UtilityClass
class PlanPause {

    /**
     * The merge path's rebase-to-merge critical section (Phase Workflows § Merge Path; Runtime Lifecycle § Pausing and
     * Starting a Plan), which a pause at {@code now} drains before it holds. It is the explicit non-waiting set of
     * {@link MergeSection}, not a naming prefix: the section's waits release the merge mutex and so hold at once.
     */
    private static final Set<String> MERGE_SECTION = MergeSection.STATES;

    /** Where an advance stands when it asks whether a pause holds. */
    enum Stage {
        /** Before the current state's work starts, at an advance that carries no event. */
        BEFORE_WORK,
        /** Before the outcome of the event the current rest accepts is routed. */
        BEFORE_EVENT,
        /** At the state the transition just entered. */
        AT_NODE
    }

    /**
     * Whether the pause of the plan holds at the state the engine is about to move from (Runtime Lifecycle § Pausing
     * and Starting a Plan). A plan paused at {@code now} holds at once, unless it is inside the merge section, which it
     * runs to its end first. A plan paused at {@code after_task} holds at the state the settlement of the work that runs
     * reaches, and at once when nothing of it runs. A plan paused at {@code after_phase} holds at once when no phase
     * sub-workflow is on its stack, else where that phase returns to the plan unit. No pause holds a plan before its own
     * terminal: the plan's end is not work.
     *
     * @param status       the status of the scope
     * @param node         the state the advance stands at
     * @param stage        where the advance stands: before the state's work, before it routes an event, or at the state
     *                     a transition just entered
     * @param taskBoundary whether the entered state is the state a task settlement reached
     * @return whether the pause holds the plan at the state
     */
    boolean holds(WorkflowStatus status, StateNode node, Stage stage, boolean taskBoundary) {
        var activity = status.activity().orElse(null);
        if (activity == null || activity == WorkflowStatus.Activity.RUNNING || endsPlan(node, status)) {
            return false;
        }
        if (activity == WorkflowStatus.Activity.PAUSED) {
            // The merge section's states run only for a pause at once: that point drains the section and holds as the plan
            // leaves it. A pause that reached its point in a merge state holds there like at any other state.
            return !PlanPauseRecord.NOW.equals(status.pause().point()) || !inMergeSection(node.id());
        }
        var point = status.pause().point();
        if (PlanPauseRecord.AFTER_TASK.equals(point)) {
            return stage == Stage.AT_NODE ? taskBoundary : !runsWork(status, node);
        }
        if (PlanPauseRecord.AFTER_PHASE.equals(point)) {
            return !hasPhaseFrame(status.callStack());
        }
        return !inMergeSection(node.id());
    }

    /**
     * @param status the status of the scope
     * @return whether the pause of the plan at the point {@code after_task} awaits the settlement of the state just
     *         resumed
     */
    boolean awaitsTask(WorkflowStatus status) {
        return status.activity().orElse(null) == WorkflowStatus.Activity.PAUSING
                && PlanPauseRecord.AFTER_TASK.equals(status.pause().point());
    }

    /**
     * Stamps the instant the hold is reached at: the clock's, but never before the instant the operator asked. A wall
     * clock adjusted backwards is no reason to refuse the hold, so the request's instant stands where the clock is
     * behind it and the record keeps its {@code reached_at >= requested_at} invariant.
     *
     * @param status the status of the scope
     * @param clock  the clock of the engine, read only where the hold is stamped
     * @return the status with {@code pause.reached_at} stamped; the same status when it carries no pause or the pause
     *         reached its point already
     */
    WorkflowStatus reached(WorkflowStatus status, WorkflowClock clock) {
        var pause = status.pause();
        if (pause == null || pause.reachedAt() != null) {
            return status;
        }
        var requestedAt = pause.requestedAt();
        var now = clock.now();
        return status.toBuilder().pause(PlanPauseRecord.builder()
                .point(pause.point())
                .requestedAt(requestedAt)
                .reachedAt(now.isBefore(requestedAt) ? requestedAt : now)
                .channel(pause.channel())
                .deviceId(pause.deviceId())
                .build()).build();
    }

    /**
     * @param status the status of the scope
     * @return whether the store binds a job to the current state, so the state only waits
     */
    boolean parked(WorkflowStatus status) {
        return status.activeJobBinding().filter(binding -> binding.stateId().equals(status.state())).isPresent();
    }

    /** Whether a state is a terminal of the top-level plan unit, which ends the plan rather than holding it. */
    private boolean endsPlan(StateNode node, WorkflowStatus status) {
        return node.behavior() instanceof StateBehavior.TerminalState && status.callStack().isEmpty();
    }

    /** Whether one of the frames of the stack is a phase sub-workflow, whose return a pause at after_phase awaits. */
    private boolean hasPhaseFrame(List<WorkflowStatus.CallFrame> callStack) {
        return callStack.stream().anyMatch(frame -> Phase.ofUnit(frame.subworkflowId()).isPresent());
    }

    /**
     * Whether the bound state runs work the point {@code after_task} lets finish: a job of its own or a queue task.
     * A parked composite job waits for time and runs nothing, so a pause holds it at once.
     */
    private boolean runsWork(WorkflowStatus status, StateNode node) {
        if (!parked(status)) {
            return false;
        }
        return switch (node.behavior()) {
            case StateBehavior.JobStep job -> !job.composite();
            case StateBehavior.ModelJob _ -> true;
            default -> false;
        };
    }

    /** Whether a state belongs to the rebase-to-merge section of the merge path. */
    private boolean inMergeSection(String stateId) {
        return MERGE_SECTION.contains(stateId);
    }
}
