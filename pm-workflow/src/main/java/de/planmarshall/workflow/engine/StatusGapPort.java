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

import java.util.Objects;

import de.planmarshall.core.store.GapAppender;
import de.planmarshall.core.store.GapRecord;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.workflow.engine.ReplanPorts.Gap;
import de.planmarshall.workflow.engine.ReplanPorts.GapPort;

/**
 * The writer of the gaps of a re-planning: each one becomes a {@link GapRecord} of the plan's status, appended by
 * {@link GapAppender} in the transaction of the change it explains.
 *
 * @since 0.1
 */
public final class StatusGapPort implements GapPort {

    /**
     * {@inheritDoc}
     *
     * @throws IllegalArgumentException if the cause or the task reason lies outside its closed set, or a member stands
     *                                  beside a cause it does not belong to
     * @throws IllegalStateException    if the scope has no status document
     */
    @Override
    public void write(ScopeTransaction transaction, Gap gap) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(gap, "gap");
        var reason = gap.taskReason();
        GapAppender.append(transaction, GapRecord.builder().cause(causeOf(gap.cause())).policy(gap.policy())
                .budget(gap.budget()).replanId(gap.replanId()).followUpId(gap.followUpId())
                .queueTaskId(gap.queueTaskId())
                .taskReason(reason == null ? null : taskReasonOf(reason))
                .deliverableId(gap.deliverableId()).phase(gap.phase()).stateId(gap.stateId())
                .recordedAt(gap.recordedAt()).build());
    }

    private static GapRecord.Cause causeOf(String cause) {
        return GapRecord.Cause.ofWireName(cause)
                .orElseThrow(() -> new IllegalArgumentException("No gap has the cause '%s'".formatted(cause)));
    }

    private static GapRecord.TaskReason taskReasonOf(String reason) {
        return GapRecord.TaskReason.ofWireName(reason)
                .orElseThrow(() -> new IllegalArgumentException("No gap has the task reason '%s'".formatted(reason)));
    }
}
