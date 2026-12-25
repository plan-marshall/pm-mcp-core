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
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueStore;

/**
 * The one rule of the hold {@value EpicEndedPlanReaction#PREREQUISITE_ENDED}: which row relies on a plan that ended
 * without landing, and when the hold ends (Model Work § An Epic Runs by Itself, <i>An ended plan</i>).
 * <p>
 * A row relies on the plans its {@code prerequisites} name, and through a row that has not started also on that row's
 * own. The chain stops at a shipped row, whose code is there, and at a started one, which meets the end of its own
 * prerequisite in its own wait; when such a row ends without landing itself, that end is the reason. Only a row that
 * has not started is held, for the same reason.
 * <p>
 * The hold stands exactly as long as its reason: {@link #lift} is called under the epic lock behind every write that can
 * take the reason away, and by every reconciliation pass, which makes good a process that ended in between.
 *
 * @since 0.1
 */
@UtilityClass
class PrerequisiteHolds {

    private static final Set<EpicQueueRow.Status> ENDED_WITHOUT_LANDING = Set.of(EpicQueueRow.Status.CANCELLED,
            EpicQueueRow.Status.ABANDONED, EpicQueueRow.Status.HANDED_BACK);
    private static final Set<EpicQueueRow.Status> NOT_STARTED = Set.of(EpicQueueRow.Status.STAGED,
            EpicQueueRow.Status.PARKED);

    /**
     * @param row a row
     * @return whether its plan ended without landing
     */
    static boolean endedWithoutLanding(EpicQueueRow row) {
        return ENDED_WITHOUT_LANDING.contains(row.status());
    }

    /**
     * @param row a row
     * @return whether its plan has not started
     */
    static boolean hasNotStarted(EpicQueueRow row) {
        return NOT_STARTED.contains(row.status());
    }

    /**
     * @param rows  the epic's rows
     * @param ended the plans that ended without landing
     * @return the rows without a hold that rely on one of these plans and have not started, in the order of the rows
     */
    static List<EpicQueueRow> owed(List<EpicQueueRow> rows, Collection<String> ended) {
        return rows.stream().filter(row -> row.held() == null && hasNotStarted(row)
                && reliesOn(row, rows, ended)).toList();
    }

    /**
     * Lifts the hold of every live row that relies on no plan that ended without landing any more. Every other hold
     * stays. While a row of the queue is unreadable, a path under a row's name that is no file included, nothing is
     * lifted, because that row may be the reason.
     *
     * @param queue the epic's queue
     * @param at    the instant of the write
     * @return the plans of the rows whose hold was lifted, in row order
     */
    static List<String> lift(EpicQueueStore queue, Instant at) {
        var lifted = new ArrayList<String>();
        for (var row : queue.list().rows()) {
            if (isHeldForAnEnd(row)) {
                queue.update(row.planId(), stored -> reasonStands(stored, queue.list()) ? stored
                        : stored.withHeld(null, at)).filter(written -> written.held() == null)
                        .ifPresent(written -> lifted.add(written.planId()));
            }
        }
        return List.copyOf(lifted);
    }

    private static boolean isHeldForAnEnd(EpicQueueRow row) {
        var held = row.held();
        return held != null && EpicEndedPlanReaction.PREREQUISITE_ENDED.equals(held.reason())
                && row.status().partition() == EpicQueueRow.Partition.LIVE;
    }

    private static boolean reasonStands(EpicQueueRow row, EpicQueueStore.Listing listing) {
        if (!isHeldForAnEnd(row) || !listing.unreadable().isEmpty()) {
            return true;
        }
        var ended = listing.rows().stream().filter(PrerequisiteHolds::endedWithoutLanding)
                .map(EpicQueueRow::planId).collect(Collectors.toSet());
        return hasNotStarted(row) && reliesOn(row, listing.rows(), ended);
    }

    private static boolean reliesOn(EpicQueueRow row, List<EpicQueueRow> rows, Collection<String> ended) {
        var byId = new HashMap<String, EpicQueueRow>();
        for (var other : rows) {
            byId.put(other.planId(), other);
        }
        var visited = new HashSet<String>();
        var pending = new ArrayDeque<>(row.prerequisites());
        while (!pending.isEmpty()) {
            var planId = pending.poll();
            if (ended.contains(planId)) {
                return true;
            }
            var prerequisite = byId.get(planId);
            if (visited.add(planId) && prerequisite != null && hasNotStarted(prerequisite)) {
                pending.addAll(prerequisite.prerequisites());
            }
        }
        return false;
    }
}
