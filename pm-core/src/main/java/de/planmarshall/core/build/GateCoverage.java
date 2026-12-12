/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

/**
 * The coverage verdict of a gate result (Job Runtime § Gate Honesty Verification, item 2).
 * <p>
 * The three values are the three honest verdicts of the ported {@code _gate_coverage.py}: {@link #COMPLETE} needs an
 * affirmative signal — at least one dimension checked over its full scope and nothing degraded — {@link #PARTIAL} names
 * the degraded dimensions with their reasons, and {@link #UNKNOWN} is the empty boundary, which certifies nothing. An
 * empty boundary is an absence of evidence, never evidence of coverage: reading "nothing was degraded" as a pass over a
 * run that checked nothing is the absence-of-change laundered into success this verdict refuses.
 *
 * @since 0.1
 */
public enum GateCoverage {

    /** At least one dimension checked over its full scope and nothing degraded. */
    COMPLETE,

    /** At least one dimension was not fully checked; the degraded dimensions name why. */
    PARTIAL,

    /** Nothing checked and nothing degraded recorded: the run certifies nothing. */
    UNKNOWN;

    /**
     * Derives the verdict of a coverage boundary.
     *
     * @param anyChecked   whether at least one dimension was checked over its full scope
     * @param anyDegraded  whether at least one dimension was not fully checked
     * @return {@link #PARTIAL} when something was degraded, {@link #COMPLETE} when something was checked and nothing
     *         was, and {@link #UNKNOWN} otherwise
     */
    public static GateCoverage derive(boolean anyChecked, boolean anyDegraded) {
        if (anyDegraded) {
            return PARTIAL;
        }
        return anyChecked ? COMPLETE : UNKNOWN;
    }
}
