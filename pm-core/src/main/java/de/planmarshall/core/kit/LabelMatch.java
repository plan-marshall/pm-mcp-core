/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import java.util.List;
import java.util.Objects;

/**
 * One label an item and a task share, with where the task has it from (PM-SKILL-6).
 *
 * @param axis  the axis of the label
 * @param label the label
 * @param trace the sources of the label, followed by those of every technology a source names, so that a label of a
 *              parent or an implied concern leads to the coordinate or file that caused it
 * @since 0.1
 */
public record LabelMatch(KitAxis axis, String label, List<SourcedLabel> trace) {

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public LabelMatch {
        Objects.requireNonNull(axis, "axis");
        Objects.requireNonNull(label, "label");
        trace = List.copyOf(Objects.requireNonNull(trace, "trace"));
    }
}
