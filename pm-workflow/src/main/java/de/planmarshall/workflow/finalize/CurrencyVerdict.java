/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

/**
 * The verdict of the deterministic verdict-currency algorithm (Phase Workflows § Deterministic Verdict Currency
 * Algorithm). A preserving verdict skips the step and keeps its recorded {@code head_at_completion}; a stale verdict
 * re-fires it.
 *
 * @since 0.1
 */
public enum CurrencyVerdict {

    /** The recorded anchor equals the current head and no replaying rebase intervened. */
    CURRENT_SAME_HEAD(true),

    /** The head moved, but no path the step's resolved inputs name changed. */
    PRESERVED_INPUTS_UNAFFECTED(true),

    /** The recorded step carries no anchor, so the prior verdict cannot be checked and is stale. */
    STALE_MISSING_ANCHOR(false),

    /** A replaying rebase moved the head of a {@code remote_state} or {@code open_ended} step. */
    STALE_REBASE_ADVANCED(false),

    /** The head changed for a scope whose inputs cannot be narrowed to an unaffected set. */
    STALE_UNSCOPED_HEAD_CHANGE(false),

    /** A path the step's declared or footprint-resolved inputs name changed. */
    STALE_INPUTS_MODIFIED(false);

    private final boolean preserved;

    CurrencyVerdict(boolean preserved) {
        this.preserved = preserved;
    }

    /** @return whether the verdict preserves the prior record and skips the step */
    public boolean preserved() {
        return preserved;
    }

    /** @return whether the verdict is stale and re-fires the step */
    public boolean stale() {
        return !preserved;
    }
}
