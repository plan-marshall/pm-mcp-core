/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.Firing.Cause;
import de.planmarshall.core.store.MetricsRow.Outcome;
import de.planmarshall.core.store.MetricsRow.Phase;
import de.planmarshall.core.store.MetricsRow.Population;
import de.planmarshall.core.store.MetricsRow.SpendClass;

/**
 * The tokens of a quality report (PM-WF-30, Phase Workflows § Usage &amp; Measurement Window), from the usage rows
 * that were written until the report was computed. The steps after it are named, because their usage is not in here.
 * Figures of two populations stand in rows of their own and are never added.
 *
 * @param measuredUntil when the step of the report fired, or its records were read when it did not; the latest instant in
 *                      a corpus
 * @param excludedSteps the step of the report and those ordered after it
 * @param perPhase      the tokens per phase
 * @param perSpendClass the tokens per spend class and outcome
 * @param perStep       the tokens per finding-filing step and cause of its firings
 * @since 0.1
 */
@Builder
public record ReportSpend(Instant measuredUntil, List<String> excludedSteps, List<PhaseRow> perPhase,
List<SpendClassRow> perSpendClass, List<StepRow> perStep) {

    private static final String OF_POPULATION = "population";
    private static final String OF_TOTAL = "totalTokens";

    /** @throws NullPointerException if a component is {@code null} */
    public ReportSpend {
        Objects.requireNonNull(measuredUntil, "measuredUntil");
        excludedSteps = List.copyOf(excludedSteps);
        perPhase = List.copyOf(perPhase);
        perSpendClass = List.copyOf(perSpendClass);
        perStep = List.copyOf(perStep);
    }

    /** Whether the figures of a phase are complete, the weakest last. */
    public enum Boundary implements WireNamed {
        /** The phase ended and was not entered again. */
        CLOSED("closed"),
        /** The phase was entered more than once. */
        RE_ENTERED("re_entered"),
        /** The phase was still running. */
        PROVISIONAL("provisional"),
        /** Whether the phase was entered again could not be read. */
        NOT_KNOWN("not_known");

        private final String wireName;

        Boundary(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The tokens of one phase.
     *
     * @param population  whose usage the rows count
     * @param phase       the phase
     * @param totalTokens all tokens
     * @param tokensIn    the tokens that were read
     * @param tokensOut   the tokens that were written
     * @param boundary    whether the figures are complete
     */
    @Builder
    public record PhaseRow(Population population, Phase phase, ReportCount totalTokens, ReportCount tokensIn,
    ReportCount tokensOut, Boundary boundary) {

        /** @throws NullPointerException if a component is {@code null} */
        public PhaseRow {
            Objects.requireNonNull(population, OF_POPULATION);
            Objects.requireNonNull(phase, "phase");
            Objects.requireNonNull(totalTokens, OF_TOTAL);
            Objects.requireNonNull(tokensIn, "tokensIn");
            Objects.requireNonNull(tokensOut, "tokensOut");
            Objects.requireNonNull(boundary, "boundary");
        }
    }

    /**
     * The tokens of one spend class with one outcome.
     *
     * @param population  whose usage the rows count
     * @param spendClass  what the tokens were spent on
     * @param outcome     how the tasks ended
     * @param totalTokens all tokens
     */
    @Builder
    public record SpendClassRow(Population population, SpendClass spendClass, Outcome outcome,
    ReportCount totalTokens) {

        /** @throws NullPointerException if a component is {@code null} */
        public SpendClassRow {
            Objects.requireNonNull(population, OF_POPULATION);
            Objects.requireNonNull(spendClass, "spendClass");
            Objects.requireNonNull(outcome, "outcome");
            Objects.requireNonNull(totalTokens, OF_TOTAL);
        }
    }

    /**
     * The tokens of one finding-filing step, with what it found beside them; neither is divided by the other.
     *
     * @param stepId    the step
     * @param committed its committed findings; {@code null} when it did not run
     * @param causes    its tokens per cause of a firing
     */
    public record StepRow(String stepId, @Nullable ReportCount committed, List<CauseRow> causes) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if this is the id of no step
         */
        public StepRow {
            ReportQualityChain.requireStepId(stepId);
            causes = List.copyOf(causes);
        }
    }

    /**
     * The tokens of the firings of one cause.
     *
     * @param population  whose usage the rows count
     * @param cause       why the step fired
     * @param totalTokens all tokens
     */
    public record CauseRow(Population population, Cause cause, ReportCount totalTokens) {

        /** @throws NullPointerException if a component is {@code null} */
        public CauseRow {
            Objects.requireNonNull(population, OF_POPULATION);
            Objects.requireNonNull(cause, "cause");
            Objects.requireNonNull(totalTokens, OF_TOTAL);
        }
    }
}
