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
 * writers (PLAN-CL-17 D4; ADR runtime-start/030): the act surface ({@link HoldActs}) reports a hold it released
 * through {@code ReportSink} and marks the hold here; the detector's release announcement reaches
 * {@link HoldReleasedReport}, which consumes the mark and writes no second report. An entry the detector never
 * announces is pruned once the ledger grows past {@value #PRUNE_THRESHOLD}, so a runtime that only acts never
 * accumulates the whole history.
 *
 * @since 0.1
 */
@UtilityClass
final class HoldReleaseDedupe {

    private static final int PRUNE_THRESHOLD = 1_024;

    /** The act-released holds not yet seen by a detector announcement, by project and hold identity. */
    private static final Map<String, Long> ACT_RELEASED = new ConcurrentHashMap<>();

    /**
     * Marks a hold the act surface reported through {@code ReportSink}.
     *
     * @param projectId the project the hold belongs to
     * @param hold      the released hold
     */
    static void markActReleased(String projectId, Hold hold) {
        ACT_RELEASED.put(key(projectId, hold), System.nanoTime());
        if (ACT_RELEASED.size() > PRUNE_THRESHOLD) {
            var cutoff = System.nanoTime() - 3_600_000_000_000L;
            ACT_RELEASED.entrySet().removeIf(entry -> entry.getValue() < cutoff);
        }
    }

    /**
     * @param projectId the project the hold belongs to
     * @param hold      the hold a detector announcement reports
     * @return whether the act surface already reported this hold; consumes the mark
     */
    static boolean consumeActReleased(String projectId, Hold hold) {
        return ACT_RELEASED.remove(key(projectId, hold)) != null;
    }

    private static String key(String projectId, Hold hold) {
        return projectId + "|" + hold.scopeType().wireName() + "|" + hold.scopeId() + "|" + hold.holdId();
    }
}
