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
 * One surviving mutant of the opt-in mutation step (Phase Workflows § Mutation Step): its file, its line, the mutator
 * that produced it, the class where the report names one and its reason.
 *
 * @param filePath  the repository-relative path of the file, non-blank
 * @param line      the line of the mutant, at least 1
 * @param mutator   the name of the mutator, non-blank
 * @param className the class the mutant was produced for where the report names one, non-blank when present; {@code
 *                  null} otherwise
 * @param reason    why the mutant survived
 * @since 0.1
 */
@Builder
public record SurvivingMutant(String filePath, int line, String mutator, @Nullable String className, Reason reason) {

    /**
     * Why a mutant survived the run.
     *
     * @since 0.1
     */
    public enum Reason {
        /** The tests that reach the mutant ran and passed. */
        SURVIVED("survived"),
        /** No test reaches the mutant. */
        NO_COVERAGE("no_coverage");

        private final String wireName;

        Reason(String wireName) {
            this.wireName = wireName;
        }

        /**
         * @return the recorded name of the reason
         */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * @throws NullPointerException     if the file path, mutator or reason is {@code null}
     * @throws IllegalArgumentException if the file path, mutator or present class name is blank, or the line is below
     *                                  1
     */
    public SurvivingMutant {
        Objects.requireNonNull(filePath, "filePath");
        Objects.requireNonNull(mutator, "mutator");
        Objects.requireNonNull(reason, "reason");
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
