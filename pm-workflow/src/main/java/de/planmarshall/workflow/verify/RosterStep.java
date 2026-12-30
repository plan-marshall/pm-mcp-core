/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify;

import java.util.Objects;

/**
 * One step of the default finalize roster, as the compiled invariants read it (PM-IMPL-5): its name, its order in the
 * pipeline and whether a finalize unit must complete it ({@link InvariantId#INV_FIN_1}). The caller derives it from
 * its descriptor of the step; this package names no type of the finalize pipeline, which stands above it.
 *
 * @param name      the name of the step
 * @param order     the order of the step in the pipeline
 * @param mandatory whether every finalize unit completes the step
 * @since 0.1
 */
public record RosterStep(String name, int order, boolean mandatory) {

    /**
     * Refuses a missing name.
     *
     * @param name      the name of the step
     * @param order     the order of the step in the pipeline
     * @param mandatory whether every finalize unit completes the step
     * @throws NullPointerException if the name is {@code null}
     */
    public RosterStep {
        Objects.requireNonNull(name, "name");
    }
}
