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


import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One mutant that timed out in the opt-in mutation step (Phase Workflows § Mutation Step): its file, its line, the
 * mutator that produced it and the class where the report names one. A timed-out mutant is never counted as killed.
 *
 * @param filePath  the repository-relative path of the file, non-blank
 * @param line      the line of the mutant, at least 1
 * @param mutator   the name of the mutator, non-blank
 * @param className the class the mutant was produced for where the report names one, non-blank when present; {@code
 *                  null} otherwise
 * @since 0.1
 */
@Builder
public record TimedOutMutant(String filePath, int line, String mutator, @Nullable String className) {

    /**
     * @throws NullPointerException     if the file path or mutator is {@code null}
     * @throws IllegalArgumentException if the file path, mutator or present class name is blank, or the line is below
     *                                  1
     */
    public TimedOutMutant {
        Objects.requireNonNull(filePath, "filePath");
        Objects.requireNonNull(mutator, "mutator");
        if (filePath.isBlank()) {
            throw new IllegalArgumentException("filePath must not be blank");
        }
        if (mutator.isBlank()) {
            throw new IllegalArgumentException("mutator must not be blank");
        }
        if (className != null && className.isBlank()) {
            throw new IllegalArgumentException("className must not be blank");
        }
        if (line < 1) {
            throw new IllegalArgumentException("line must be at least 1");
        }
    }
}
