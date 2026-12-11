/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.diagram;

import java.util.Locale;

/**
 * The direction a laid-out graph grows in: {@link #DOWN} for a unit, whose layers are horizontal bands and whose
 * edges run from the bottom border of a box to the top border of the next, and {@link #RIGHT} for the change map,
 * whose layers are vertical bands and whose edges run from the right border of a box to the left border of the next
 * (Workflow DSL Specification, Positioned Layout).
 *
 * @since 0.1
 */
enum LayoutDirection {
    /** Layers are horizontal bands; edges run downwards. */
    DOWN,
    /** Layers are vertical bands; edges run to the right. */
    RIGHT;

    /**
     * @return the wire name of the direction, the lower-case name of the constant
     */
    String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
