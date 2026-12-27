/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import java.time.Instant;
import java.util.List;
import java.util.Map;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.WorkflowStatus;

/**
 * What the ends of an epic share: the terminal status every one of them writes into the epic-scope status, and the
 * report {@code epic.ended} each hands over once that write committed.
 *
 * @since 0.1
 */
@UtilityClass
class EpicTerminal {

    /** The phase of an epic that did not reach its archive landing as completed. */
    static final String ABORTED_PHASE = "aborted";

    /** The terminal state of an epic that was cancelled, aborted or released. */
    static final String ABORTED_STATE = "epic.aborted";

    /**
     * @param current        the status before the end
     * @param phase          the phase of the terminal state
     * @param state          the terminal state
     * @param terminalReason why the epic ended
     * @param at             when it ended
     * @return the status with nothing running and nothing pending
     */
    static WorkflowStatus status(WorkflowStatus current, String phase, String state, String terminalReason,
            Instant at) {
        return current.toBuilder()
                .phase(phase)
                .state(state)
                .callStack(List.of())
                .activeJob(null)
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .pendingCondition(null)
                .pause(null)
                .terminalReason(terminalReason)
                .phaseEnteredAt(at)
                .updatedAt(at)
                .build();
    }

    /**
     * Whether the report of the end is in the journal: a stop or a failure behind the commit can have cut it off.
     *
     * @param journal the report journal of the runtime
     * @param locks   the lock manager of the runtime
     * @param audit   where the record of a repair of the journal is handed over
     * @param epic    the ended epic as the origin of its report
     * @return whether the end was reported
     */
    static boolean reported(ReportJournal journal, LockManager locks, AuditSink audit, ReportFrom epic) {
        try (var lock = locks.openTransaction()) {
            lock.acquire(journal.lockKey());
            return !journal.recorded(lock, audit, ReportKind.EPIC_ENDED, epic).isEmpty();
        }
    }

    /**
     * Reports the end; called after the transaction that wrote the terminal status committed.
     *
     * @param reports        where the report is handed over
     * @param projectId      the project
     * @param epicId         the ended epic
     * @param terminalReason why it ended
     */
    static void report(ReportSink reports, String projectId, String epicId, String terminalReason) {
        reports.report(ReportKind.EPIC_ENDED, ReportFrom.epic(projectId, epicId), Map.of("epic_id", epicId),
                Map.of("terminal_reason", terminalReason),
                ReportKind.EPIC_ENDED.detailPath("/api/v1/epics/" + epicId));
    }
}
