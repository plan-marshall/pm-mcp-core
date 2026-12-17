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
import java.util.concurrent.ConcurrentHashMap;
import lombok.experimental.UtilityClass;

/**
 * The in-memory ledger that keeps the report {@code plan.hold_released} to ONE per released hold across its two
 * writers (PLAN-CL-17 D4; ADR runtime-start/030): the act surface ({@link HoldActs}) reserves the episode, reports the
 * hold through {@code ReportSink} and marks it complete only after the sink accepted the report; the detector's
 * release announcement reaches {@link HoldReleasedReport}, which consumes a complete mark and writes no second report.
 * A failed hand-off abandons the reservation, so the detector can still report and a retry of the act may report again.
 * An entry the detector never announces is pruned once the ledger grows past {@value #PRUNE_THRESHOLD}, so a runtime
 * that only acts never accumulates the whole history.
 *
 * @since 0.1
 */
@UtilityClass
final class HoldReleaseDedupe {

    private static final int PRUNE_THRESHOLD = 1_024;

    private record Mark(boolean complete, long at) {
    }

    /** The act-released holds and their delivery state, by project and hold identity. */
    private static final Map<String, Mark> ACT_RELEASED = new ConcurrentHashMap<>();

    /**
     * Reserves the report of a hold the act surface is about to hand to {@code ReportSink}.
     *
     * @param projectId the project the hold belongs to
     * @param hold      the released hold
     */
    static void reserveActReleased(String projectId, Hold hold) {
        ACT_RELEASED.put(key(projectId, hold), new Mark(false, System.nanoTime()));
        if (ACT_RELEASED.size() > PRUNE_THRESHOLD) {
            var cutoff = System.nanoTime() - 3_600_000_000_000L;
            ACT_RELEASED.entrySet().removeIf(entry -> entry.getValue().at() < cutoff);
        }
    }

    /**
     * Marks a hold the act surface reported through {@code ReportSink} as delivered.
     *
     * @param projectId the project the hold belongs to
     * @param hold      the released hold
     */
    static void markActReleased(String projectId, Hold hold) {
        ACT_RELEASED.put(key(projectId, hold), new Mark(true, System.nanoTime()));
    }

    /**
     * Abandons a reservation whose report hand-off failed, so the detector report and a retried act stay available.
     *
     * @param projectId the project the hold belongs to
     * @param hold      the released hold
     */
    static void abandonActReleased(String projectId, Hold hold) {
        ACT_RELEASED.remove(key(projectId, hold));
    }

    /**
     * @param projectId the project the hold belongs to
     * @param hold      the hold a detector announcement reports
     * @return whether the act surface already delivered this hold's report; consumes a complete mark
     * @throws IllegalStateException if the act surface has reserved the report and its hand-off has not finished
     */
    static boolean consumeActReleased(String projectId, Hold hold) {
        var key = key(projectId, hold);
        var mark = ACT_RELEASED.get(key);
        if (mark == null) {
            return false;
        }
        if (!mark.complete()) {
            throw new IllegalStateException("The hold release report of " + hold.scopeId() + " is in flight");
        }
        ACT_RELEASED.remove(key, mark);
        return true;
    }

    private static String key(String projectId, Hold hold) {
        return projectId + "|" + hold.scopeType().wireName() + "|" + hold.scopeId() + "|" + hold.holdId();
    }
}
