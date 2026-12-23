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

import java.util.Map;
import java.util.Objects;


import lombok.Builder;

import de.planmarshall.core.queue.QueueTaskRecord.SignalAction;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.store.ReportEvent;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;

/**
 * The {@code task.off_track} report an accepted off-track end of the envelope entity owes the operator (Phase
 * Workflows § Task Envelope Execution, item 3, <em>A worker off track</em>).
 * <p>
 * The entity hands it back as a value of its transition result and calls no sink: a report is made after the
 * transaction of its cause committed and outside it ({@link ReportSink}), so the caller stages and commits the
 * transition first and hands the value to the sink only then, once ({@link #handTo(ReportSink)}). A transition the
 * commit refused owes nothing, and the caller drops the value.
 *
 * @param projectId  the project of the plan
 * @param planId     the plan
 * @param taskId     the plan task that was active when the signal was taken
 * @param activity   the task's activity, the report's detail in its body
 * @param detailPath the local-API path of the activity journal
 * @param action     the action the role artifact chose, {@code yield} or {@code restart}
 * @since 0.1
 */
@Builder
public record OffTrackReport(String projectId, String planId, String taskId, String activity, String detailPath,
SignalAction action) {

    private static final String PLAN_ID = "plan_id";
    private static final String TASK_ID = "task_id";

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the action is neither {@code yield} nor {@code restart}
     */
    public OffTrackReport {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(planId, "planId");
        Objects.requireNonNull(taskId, "taskId");
        Objects.requireNonNull(activity, "activity");
        Objects.requireNonNull(detailPath, "detailPath");
        Objects.requireNonNull(action, "action");
        if (!owedFor(action)) {
            throw new IllegalArgumentException("Only the actions yield and restart are reported: " + action);
        }
    }

    /**
     * @param action the action the role artifact chose
     * @return whether an accepted off-track end with the action owes the report: {@code yield} and {@code restart} do
     */
    public static boolean owedFor(SignalAction action) {
        return action == SignalAction.YIELD || action == SignalAction.RESTART;
    }

    /** @return the kind of the report, {@code task.off_track} */
    public ReportKind kind() {
        return ReportKind.TASK_OFF_TRACK;
    }

    /**
     * Hands the report to the sink. The caller calls it once, after the transaction of the transition committed.
     *
     * @param sink the report sink port
     * @return the report event the sink wrote
     * @throws NullPointerException if the sink is {@code null}
     */
    public ReportEvent handTo(ReportSink sink) {
        Objects.requireNonNull(sink, "sink");
        return sink.report(kind(), ReportFrom.plan(projectId, planId),
                Map.of(PLAN_ID, planId, TASK_ID, taskId),
                Map.of(PLAN_ID, planId, TASK_ID, taskId, "activity", activity),
                detailPath);
    }
}
