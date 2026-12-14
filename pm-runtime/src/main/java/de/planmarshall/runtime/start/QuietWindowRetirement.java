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

import java.time.Instant;

/**
 * The port onto the quiet-window retirement of the {@code arch-constraint} lessons (Timeouts &amp; Budgets § Retention
 * &amp; Rotation): a verdict on a lesson, not residue, so it never runs by itself — it is an act of
 * {@code pm-operator sweep --apply}, and the periodic pass never calls it. PLAN-CL-67 deliverable 4 exposes the
 * retirement as a function; the caller wires it here, so this plan declares the port and depends on no edge to that
 * plan.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface QuietWindowRetirement {

    /**
     * @param at the instant of the run the retirement belongs to
     * @return the number of lessons retired
     */
    int retire(Instant at);
}
