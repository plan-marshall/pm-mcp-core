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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.EpicQueueRow;

/**
 * The one rule of the edge that lets a re-planned plan wait for its {@code prerequisite} follow-up: the live row of the
 * continued plan names the follow-up in its {@code prerequisites}. The staging check and {@link EpicAdmission} read that
 * edge and admit the follow-up beside its own running source.
 * <p>
 * The follow-up's row is written before the edge, and its {@code follow_up} member says what the edge has to be. So an
 * edge a stop between the two writes left out is found from the rows alone: by the repeated
 * {@link EpicEndedPlanReaction#stageFollowUp} and by every pass of {@link EpicReconciliation}.
 *
 * @since 0.1
 */
@UtilityClass
class FollowUpEdges {

    /**
     * @param source   a row
     * @param followUp another row
     * @return whether the follow-up is one the source waits for, and the live source does not name it yet
     */
    static boolean isMissing(EpicQueueRow source, EpicQueueRow followUp) {
        var origin = followUp.followUp();
        return origin != null && origin.kind() == EpicQueueRow.FollowUp.Kind.PREREQUISITE
                && origin.sourcePlanId().equals(source.planId())
                && source.status().partition() == EpicQueueRow.Partition.LIVE
                && !source.prerequisites().contains(followUp.planId());
    }

    /**
     * @param source   the row the edge would start from
     * @param followUp the row the edge would name
     * @param rows     the epic's rows
     * @return whether the follow-up relies on the source over {@code prerequisites}, so that the edge closes a cycle
     */
    static boolean closesCycle(EpicQueueRow source, EpicQueueRow followUp, List<EpicQueueRow> rows) {
        var prerequisites = new HashMap<String, List<String>>();
        for (var row : rows) {
            prerequisites.put(row.planId(), row.prerequisites());
        }
        var visited = new HashSet<String>();
        var pending = new ArrayDeque<>(followUp.prerequisites());
        while (!pending.isEmpty()) {
            var planId = pending.poll();
            if (planId.equals(source.planId())) {
                return true;
            }
            if (visited.add(planId)) {
                pending.addAll(prerequisites.getOrDefault(planId, List.of()));
            }
        }
        return false;
    }

    /**
     * @param row      a row of the epic
     * @param followUp the follow-up
     * @param at       the instant of the write
     * @return the row with the follow-up as its last prerequisite where that edge {@linkplain #isMissing is missing},
     *         else the row as it is
     */
    static EpicQueueRow withEdge(EpicQueueRow row, EpicQueueRow followUp, Instant at) {
        if (!isMissing(row, followUp)) {
            return row;
        }
        var prerequisites = new ArrayList<>(row.prerequisites());
        prerequisites.add(followUp.planId());
        return row.withStaging(prerequisites, row.declaredSurface(), at);
    }
}
