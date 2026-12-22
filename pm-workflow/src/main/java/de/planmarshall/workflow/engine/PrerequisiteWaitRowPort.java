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

import java.time.Instant;

import de.planmarshall.core.store.ReplanRecord.Prerequisite.WaitOutcome;
import de.planmarshall.core.store.ScopeTransaction;

/**
 * The port through which a re-planning's wait for a prerequisite is measured as a wait row of the plan's metrics
 * (PM-WF-17): the row of reason {@code prerequisite} is begun in the transaction that starts the wait and ended in the
 * transaction that ends it. The caller wires the port onto the wait-row seam of the metrics; the engine writes no
 * metrics row itself.
 *
 * @since 0.1
 */
public interface PrerequisiteWaitRowPort {

    /**
     * Begins the wait row of a prerequisite wait.
     *
     * @param transaction the open transaction that starts the wait
     * @param replanId    the re-planning whose prerequisite is waited for
     * @param startedAt   the persisted start of the wait
     */
    void begin(ScopeTransaction transaction, String replanId, Instant startedAt);

    /**
     * Ends the wait row of a prerequisite wait.
     *
     * @param transaction the open transaction that ends the wait
     * @param replanId    the re-planning whose prerequisite was waited for
     * @param startedAt   the persisted start of the wait, which a restart never moves
     * @param endedAt     when the wait ended
     * @param outcome     how it ended
     */
    void end(ScopeTransaction transaction, String replanId, Instant startedAt, Instant endedAt, WaitOutcome outcome);
}
