/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.report;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.QualityReportRecord;

/**
 * The built-in instruments of the quality report with what each declares about itself (PM-WF-30, Phase Workflows
 * § Instrument Contract). The blocks that describe the report itself are instruments too, the census of the instruments
 * among them, so nothing the report publishes stands outside its own count.
 *
 * @since 0.1
 */
public enum Instrument {
    /** The plans with and without a plan instance. */
    POPULATIONS("populations", "how many plans the presence of a step can be told for", List.of(), null),
    /** Whether each finding-filing step ran. */
    PRESENCE("presence", "which finding-filing steps ran", List.of(Constants.INSTANCE, Constants.STEPS),
            Constants.FILES_NOTHING),
    /** The steps that ran over all of them. */
    COVERAGE("coverage", "how many of the finding-filing steps ran",
            List.of(Constants.INSTANCE, Constants.STEPS), Constants.FILES_NOTHING),
    /** What the steps found. */
    YIELD("yield", "what the steps that ran found",
            List.of(Constants.LEDGER, Constants.INSTANCE, Constants.STEPS), Constants.FILES_NOTHING),
    /** What only the second code reading found. */
    SECOND_READING("second_reading", "what a second code reading adds to the first",
            List.of(Constants.LEDGER, "the plan ran two code readings"), Constants.FILES_NOTHING),
    /** The stage that caught each finding. */
    ESCAPE_DISTANCE("escape_distance", "how late each finding was caught",
            List.of(Constants.LEDGER, Constants.STEPS), Constants.FILES_NOTHING),
    /** The three-way reconciliation of the footprint. */
    FOOTPRINT("footprint", "whether the plan changed what it said",
            List.of("the footprint was captured", "the change ledger can be read"),
            "the report is written after the capture"),
    /** Whether a required reviewer reviewed. */
    REVIEW_DEFICIT("review_deficit", Constants.REVIEWER_QUALITY, List.of(Constants.PARTICIPATION),
            Constants.REVIEWS_NOTHING),
    /** The reviewers that reviewed over the roster. */
    REVIEWER_COVERAGE("reviewer_coverage", Constants.REVIEWER_QUALITY,
            List.of(Constants.PARTICIPATION, Constants.ROSTER), Constants.REVIEWS_NOTHING),
    /** What the reviewers found that a gate could see. */
    GATE_ESCAPES("gate_escapes", Constants.REVIEWER_QUALITY, List.of(Constants.PARTICIPATION, Constants.ROSTER,
            Constants.LEDGER, "the gates ran on the tree that was reviewed"), Constants.REVIEWS_NOTHING),
    /** The rejected findings of each reviewer. */
    FALSE_POSITIVES("false_positives", Constants.REVIEWER_QUALITY,
            List.of(Constants.PARTICIPATION, Constants.ROSTER, Constants.LEDGER), Constants.REVIEWS_NOTHING),
    /** Whether a review saw what was merged. */
    REVIEWED_TREE("reviewed_tree", Constants.REVIEWER_QUALITY, List.of(Constants.PARTICIPATION),
            Constants.REVIEWS_NOTHING),
    /** The merges without a required review. */
    BYPASS_AUDIT("bypass_audit", Constants.REVIEWER_QUALITY,
            List.of(Constants.PARTICIPATION, Constants.ROSTER, "the waivers can be read"), Constants.REVIEWS_NOTHING),
    /** The tokens until the report. */
    USAGE("usage", "what the plan used until the report",
            List.of("the usage rows can be read", Constants.STEPS),
            "the usage of the report's own step is written after it"),
    /** The count of all instruments. */
    CENSUS(QualityReportRecord.CENSUS, "how many instruments measured", List.of(), null);

    private final String wireName;
    private final Declaration declaration;

    Instrument(String wireName, String proves, List<String> preconditions, @Nullable String notIncluded) {
        this.wireName = wireName;
        this.declaration = new Declaration(proves, preconditions, notIncluded);
    }

    /** @return its name in the report */
    public String wireName() {
        return wireName;
    }

    /** @return what it declares about itself */
    public Declaration declaration() {
        return declaration;
    }

    /**
     * @param wireName a name in the report
     * @return the instrument of that name; empty for that of an aspect
     */
    public static Optional<Instrument> fromWireName(String wireName) {
        return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
    }

    /**
     * What an instrument declares about itself.
     *
     * @param proves                   what its result proves
     * @param falsifiablePreconditions the preconditions the condition it audits can falsify
     * @param notIncludedReason        why its own output is outside the population it measures; {@code null} when it is
     *                                 inside
     */
    public record Declaration(String proves, List<String> falsifiablePreconditions,
    @Nullable String notIncludedReason) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Declaration {
            Objects.requireNonNull(proves, "proves");
            falsifiablePreconditions = List.copyOf(falsifiablePreconditions);
        }
    }

    /** The texts several instruments share. */
    private static final class Constants {
        private static final String LEDGER = "the findings ledger can be read";
        private static final String INSTANCE = "the plan has a plan instance";
        private static final String STEPS = "the step records can be read";
        private static final String ROSTER = "the roster of the reviewers is known";
        private static final String PARTICIPATION = "the participation of the reviewers can be read";
        private static final String FILES_NOTHING = "the step of the report files no finding";
        private static final String REVIEWS_NOTHING = "the report reviews nothing";
        private static final String REVIEWER_QUALITY = "reviewer_quality_only";
    }
}
