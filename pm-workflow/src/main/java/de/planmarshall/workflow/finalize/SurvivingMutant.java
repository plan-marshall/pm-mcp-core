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

import java.util.Objects;

/**
 * One surviving mutant of the opt-in mutation step (Phase Workflows § Mutation Step): its class, its line and the
 * mutator that produced it.
 *
 * @param className the class the mutant was produced for, non-blank
 * @param line      the line of the mutant, at least 1
 * @param mutator   the name of the mutator, non-blank
 * @since 0.1
 */
public record SurvivingMutant(String className, int line, String mutator) {

    /**
     * @throws NullPointerException     if the class or mutator is {@code null}
     * @throws IllegalArgumentException if the class or mutator is blank or the line is below 1
     */
    public SurvivingMutant {
        Objects.requireNonNull(className, "className");
        Objects.requireNonNull(mutator, "mutator");
        if (className.isBlank()) {
            throw new IllegalArgumentException("className must not be blank");
        }
        if (mutator.isBlank()) {
            throw new IllegalArgumentException("mutator must not be blank");
        }
        if (line < 1) {
            throw new IllegalArgumentException("line must be at least 1");
        }
    }
}
