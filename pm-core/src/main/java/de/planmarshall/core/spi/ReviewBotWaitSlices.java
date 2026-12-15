/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import de.planmarshall.core.store.PauseSlices.WaitSlice;

/**
 * The port onto {@code PLAN-CL-23} deliverable 5's wait-slice writer seam for the review-bot rate-window waits: the
 * store hands one closed wait slice of reason {@code review_bot_window} when an allowed trigger closes a waited-out
 * window, and nothing while the wait is open (Store Schemas § Machine Lease Stores; Timeouts &amp; Budgets §
 * Review-Bot Rate Windows; ADR {@code core-store/108}).
 * <p>
 * The slice carries the wait reason, the deliberate flag, the duration and the start instant; the adapter adds the
 * plan's phase and writes the metrics {@code wait} row through the seam. The adapter and its wiring belong to
 * {@code plan-marshall-mcp}; this contract names only the hand-over.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface ReviewBotWaitSlices {

    /**
     * Hands one closed review-bot wait slice to the wait-slice writer.
     *
     * @param slice the closed wait slice
     */
    void hand(WaitSlice slice);
}
