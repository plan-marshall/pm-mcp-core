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
 * One violation of the finalize pipeline validator over a roster, as {@link InvariantId#INV_FIN_2} reports it
 * (PM-IMPL-5). The caller derives it from the violation of the validator; this package names no type of the finalize
 * pipeline, which stands above it.
 *
 * @param rule     the rule the step violates, as the invariant names it: its number in the specification and its
 *                 name, {@code rule 3 (ORDERING)}
 * @param stepName the name of the step
 * @param message  what is wrong
 * @since 0.1
 */
public record PipelineFinding(String rule, String stepName, String message) {

    /**
     * Refuses a missing component.
     *
     * @param rule     the rule the step violates, as the invariant names it
     * @param stepName the name of the step
     * @param message  what is wrong
     * @throws NullPointerException if a component is {@code null}
     */
    public PipelineFinding {
        Objects.requireNonNull(rule, "rule");
        Objects.requireNonNull(stepName, "stepName");
        Objects.requireNonNull(message, "message");
    }
}
