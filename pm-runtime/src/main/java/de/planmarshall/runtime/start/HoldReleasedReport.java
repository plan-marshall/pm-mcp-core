/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import java.util.Map;
import java.util.Objects;

import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.store.AuditRecord;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.runtime.start.StalledScopeDetector.EndedStall;
import de.planmarshall.runtime.start.StalledScopeDetector.OperatorPort;

/**
 * The source of the {@code plan.hold_released} reports for holds that ended by themselves (PM-WF-21): an adapter
 * over {@link StalledScopeDetector.OperatorPort} that writes one report for every hold the detector releases. A
 * hold the act surface already reported through {@code ReportSink} is recorded in {@link HoldReleaseDedupe}; the
 * adapter consumes that record and writes no second report (PLAN-CL-17 D4).
 * <p>
 * The release of a hold by an act is PLAN-CL-17's report; this adapter covers the release the detector announces, which
 * is the stall that clears because the scope transitioned or made task progress. The opening announcement is passed to
 * the port the assembly wires, so the adapter adds the report without taking the event stream away.
 * <p>
 * The release is also the one moment the end of a stall is known, so the adapter hands every ended stall to
 * {@link StallWaitRows}, whoever wrote its report.
 * <p>
 * One adapter belongs to one project: the port names the hold and its report, never the project, and the detector that
 * announces the hold knows the project it read. The assembly constructs the detector of a project with that project's
 * adapter. The report's {@code created_at} is the sink-call instant of the report journal's clock.
 *
 * @since 0.1
 */
public final class HoldReleasedReport implements OperatorPort {

    private final String projectId;
    private final ReportSink reports;
    private final OperatorPort opening;
    private final StallWaitRows rows;

    /**
     * @param projectId the project the holds belong to
     * @param reports   where the report of a released hold is handed over
     * @param opening   the port that announces the opening of a hold
     * @param rows      the writer of the wait row of an ended stall
     */
    public HoldReleasedReport(String projectId, ReportSink reports, OperatorPort opening, StallWaitRows rows) {
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.reports = Objects.requireNonNull(reports, "reports");
        this.opening = Objects.requireNonNull(opening, "opening");
        this.rows = Objects.requireNonNull(rows, "rows");
    }

    @Override
    public void holdOpened(Hold hold) {
        opening.holdOpened(hold);
    }

    @Override
    public void holdReleased(EndedStall ended, String report) {
        Objects.requireNonNull(ended, "ended");
        if (!StalledScopeDetector.HOLD_RELEASED.equals(report)) {
            return;
        }
        // before the report, and also for a hold an act released: the act wrote its report and no row
        rows.record(ended);
        var hold = ended.hold();
        if (HoldReleaseDedupe.consumeActReleased(projectId, hold)) {
            // the act surface already wrote the one plan.hold_released for this hold (PLAN-CL-17 D4)
            return;
        }
        reports.report(ReportKind.PLAN_HOLD_RELEASED, from(hold),
                Map.of("scope_id", hold.scopeId(), "state", hold.state()),
                Map.of("idle_seconds", hold.facts().getOrDefault("idle_seconds", "0")), null);
    }

    /** @return the origin of the report: the plan, or the epic, of the project the hold belongs to */
    private ReportFrom from(Hold hold) {
        return hold.scopeType() == AuditRecord.Scope.EPIC
                ? ReportFrom.epic(projectId, hold.scopeId())
                : ReportFrom.plan(projectId, hold.scopeId());
    }
}
