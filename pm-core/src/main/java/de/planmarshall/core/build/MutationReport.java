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

import java.util.List;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A parsed mutation report: the format it was read from, the mutants the report lists and the tool's killed figure.
 * <p>
 * Both compiled mutation report parsers ({@code pit-xml} and {@code mutation-report-json}) yield this one model, so the
 * conversion to the mutation step's {@code MutationRun} reads one shape. The killed figure includes every timed-out
 * mutant the tool counts as killed, because the mutation step subtracts its timed-out list from this figure and a
 * timed-out mutant is never counted as killed (Job Runtime § Native Mutation Report Parsers). A report without mutants
 * is a valid parsed report with an empty list, never a refusal: the step reports the changed units as
 * {@code no_mutant}.
 *
 * @param format        the format the report was parsed from, never null
 * @param mutants       the mutants in report order, never null
 * @param killedMutants the tool's killed figure including every timed-out mutant the tool counts as killed, at least 0
 * @since 0.1
 */
public record MutationReport(MutationFormat format, List<Mutant> mutants, int killedMutants) {

    /**
     * Validates the report and freezes its mutant list.
     *
     * @throws NullPointerException     if the format or the mutant list is null or holds a null mutant
     * @throws IllegalArgumentException if the killed figure is negative
     */
    public MutationReport {
        Objects.requireNonNull(format, "format");
        mutants = List.copyOf(Objects.requireNonNull(mutants, "mutants"));
        if (killedMutants < 0) {
            throw new IllegalArgumentException("killedMutants must not be negative");
        }
    }

    /**
     * One mutant of the report: its closed outcome, its location, its mutator, the class, method and signature where
     * the format names them, and the report's reason when it ignored the mutant.
     *
     * @param status          the closed outcome of the mutant, never null
     * @param filePath        the repository-relative path the report names for the mutant, non-blank
     * @param line            the line of the mutant, at least 1
     * @param endLine         the last line of the mutant's range where the format gives one, at least {@code line};
     *                        {@code null} otherwise
     * @param mutator         the name of the mutator, non-blank
     * @param className       the mutated class where the report names one; {@code null} otherwise
     * @param methodName      the mutated method where the report names one; {@code null} otherwise
     * @param signature       the method description or signature where the report names one; {@code null} otherwise
     * @param exclusionReason the report's reason for an ignored mutant, non-blank when present; {@code null} otherwise
     * @since 0.1
     */
    @Builder
    public record Mutant(MutationStatus status, String filePath, int line, @Nullable Integer endLine, String mutator,
    @Nullable String className, @Nullable String methodName, @Nullable String signature,
    @Nullable String exclusionReason) {

        /**
         * @throws NullPointerException     if the status, file path or mutator is {@code null}
         * @throws IllegalArgumentException if the file path or mutator is blank, the line is below 1, the end line is
         *                                  before the line, or a present optional text is blank
         */
        public Mutant {
            Objects.requireNonNull(status, "status");
            Objects.requireNonNull(filePath, "filePath");
            Objects.requireNonNull(mutator, "mutator");
            if (filePath.isBlank()) {
                throw new IllegalArgumentException("filePath must not be blank");
            }
            if (line < 1) {
                throw new IllegalArgumentException("line must be at least 1");
            }
            if (endLine != null && endLine < line) {
                throw new IllegalArgumentException("endLine must not be before line");
            }
            if (mutator.isBlank()) {
                throw new IllegalArgumentException("mutator must not be blank");
            }
            requireNonBlankIfPresent(className, "className");
            requireNonBlankIfPresent(methodName, "methodName");
            requireNonBlankIfPresent(signature, "signature");
            requireNonBlankIfPresent(exclusionReason, "exclusionReason");
        }

        private static void requireNonBlankIfPresent(@Nullable String value, String name) {
            if (value != null && value.isBlank()) {
                throw new IllegalArgumentException(name + " must not be blank");
            }
        }
    }
}
