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

import java.util.List;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The reviews of a quality report (PM-WF-30, Phase Workflows § Post-Run Quality Report, Review Retrospective): a row
 * per reviewer of the enabled roster, a silent one too, and a row per pull request of a plan, a superseded one too. It
 * says how good the reviews were and gates nothing.
 *
 * @param plans        the verdict per plan
 * @param pullRequests the rows of the pull requests
 * @param reviewers    the rows of the reviewers
 * @param coverage     the reviewers of the roster that reviewed, over the roster
 * @param gateEscapes  the findings of roster reviewers that were not released, over all their findings: an upper bound
 *                     of what an earlier gate could see; withheld when no gate saw the reviewed tree
 * @param notEscapes   their findings that were rejected or suppressed, over the same population
 * @since 0.1
 */
@Builder
public record ReportReviews(List<PlanRow> plans, List<PullRequestRow> pullRequests, List<ReviewerRow> reviewers,
ReportCount coverage, ReportCount gateEscapes, ReportCount notEscapes) {

    private static final String PLAN = "planId";
    private static final String REVIEWER = "botKind";

    /** @throws NullPointerException if a component is {@code null} */
    public ReportReviews {
        plans = List.copyOf(plans);
        pullRequests = List.copyOf(pullRequests);
        reviewers = List.copyOf(reviewers);
        Objects.requireNonNull(coverage, "coverage");
        Objects.requireNonNull(gateEscapes, "gateEscapes");
        Objects.requireNonNull(notEscapes, "notEscapes");
    }

    /** What is missing from the reviews of a plan, the strongest first. */
    public enum Deficit implements WireNamed {
        /** The participation of the reviewers cannot be read. */
        UNASSESSABLE("unassessable"),
        /** The team requires no reviewer. */
        VACUOUS("vacuous"),
        /** The team was never asked which reviewers it requires. */
        UNESTABLISHED("unestablished"),
        /** No required reviewer reviewed. */
        REQUIRED_ABSENT("required_absent"),
        /** A required reviewer reviewed. */
        CLEAN("clean");

        private final String wireName;

        Deficit(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }
    }

    /** Whether the gates saw what the reviewers saw. */
    public enum GateVerdict implements WireNamed {
        /** The gates ran on one commit, after the last loop-back. */
        SUBSTANTIATED("substantiated"),
        /** The gates ran on different commits, or nobody can say on which. */
        TREE_UNSUBSTANTIATED("gate_tree_unsubstantiated"),
        /** Every gate ran before the last loop-back. */
        REVIEWED_TREE_NOT_COVERED("gates_did_not_cover_reviewed_tree"),
        /** No gate left the commit it ran on. */
        NO_GATE("no_gate_ran");

        private final String wireName;

        GateVerdict(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }
    }

    /** Whether a review saw what was merged. */
    public enum ReviewedTree implements WireNamed {
        /** A review covers the merged head. */
        CURRENT("current"),
        /** Every review that names a commit covers another one, and no other was seen at the merged head. */
        STALE("reviewed_tree_stale"),
        /**
         * No review is known to cover the merged head, but one that names no commit was seen there, or no review names
         * the commit it saw.
         */
        UNESTABLISHED("unestablished"),
        /** The pull request was not merged. */
        NOT_MERGED("not_merged");

        private final String wireName;

        ReviewedTree(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }
    }

    /** How a pull request was merged without a required review. */
    public enum BypassKind implements WireNamed {
        /** The barrier was passed without the review. */
        BARRIER_SKIPPED("barrier_skipped"),
        /** The reviewer had refused, and its notice was taken for a review. */
        REFUSAL_MISREAD("refusal_misread"),
        /** The merge was not made by the finalize phase. */
        MERGED_OUTSIDE_FINALIZE("merged_outside_finalize"),
        /** The operator waived the review; this is no bypass. */
        UNREVIEWED_BY_WAIVER("unreviewed_by_waiver");

        private final String wireName;

        BypassKind(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }
    }

    /** What a reviewer of the roster did. */
    public enum Participation implements WireNamed {
        /** It reviewed and left findings. */
        MEASURED("measured"),
        /** It reviewed and left none. */
        REVIEWED_SILENT("reviewed_silent"),
        /** No review of it is on record, or its findings cannot be read. */
        UNMEASURABLE("unmeasurable");

        private final String wireName;

        Participation(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }
    }

    private static void requireNumber(int number) {
        if (number < 0) {
            throw new IllegalArgumentException("a pull request and a round have no negative number");
        }
    }

    /**
     * The reviews of one plan.
     *
     * @param planId      the plan
     * @param deficit     what is missing
     * @param actionable  the findings of the roster's reviewers, over the reviewers that reviewed
     * @param coverage    the reviewers of the roster that reviewed, over the roster
     * @param gateVerdict whether the gates saw the reviewed tree
     */
    @Builder
    public record PlanRow(String planId, Deficit deficit, ReportCount actionable, ReportCount coverage,
    GateVerdict gateVerdict) {

        /** @throws NullPointerException if a component is {@code null} */
        public PlanRow {
            Objects.requireNonNull(planId, PLAN);
            Objects.requireNonNull(deficit, "deficit");
            Objects.requireNonNull(actionable, "actionable");
            Objects.requireNonNull(coverage, "coverage");
            Objects.requireNonNull(gateVerdict, "gateVerdict");
        }
    }

    /**
     * One pull request of a plan.
     *
     * @param planId         the plan
     * @param prNumber       the pull request
     * @param reviewedTree   whether a review saw what was merged
     * @param reviews        what each review of each round saw
     * @param mergedHead     the head that was merged; {@code null} when it was not merged
     * @param bypasses       the required reviewers without a review of the merged head
     */
    @Builder
    public record PullRequestRow(String planId, int prNumber, ReviewedTree reviewedTree, List<Reviewed> reviews,
    @Nullable String mergedHead, List<Bypass> bypasses) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the number is negative, or a pull request that was not merged has a
         *                                  merged head or a bypass
         */
        public PullRequestRow {
            requireNumber(prNumber);
            Objects.requireNonNull(planId, PLAN);
            Objects.requireNonNull(reviewedTree, "reviewedTree");
            reviews = List.copyOf(reviews);
            bypasses = List.copyOf(bypasses);
            if ((mergedHead == null) != (reviewedTree == ReviewedTree.NOT_MERGED)
                    || mergedHead == null && !bypasses.isEmpty()) {
                throw new IllegalArgumentException("a merged pull request, and only that, has a merged head");
            }
        }
    }

    /**
     * What one review saw. The rounds of a pull request that came back stand apart, and no commit is made up for them
     * as a whole.
     *
     * @param round   the round
     * @param botKind the reviewer
     * @param commit  the commit it reviewed; {@code null} when no evidence names one
     */
    public record Reviewed(int round, String botKind, @Nullable String commit) {

        /**
         * @throws NullPointerException     if the reviewer is {@code null}
         * @throws IllegalArgumentException if the round is negative
         */
        public Reviewed {
            requireNumber(round);
            Objects.requireNonNull(botKind, REVIEWER);
        }
    }

    /**
     * A required reviewer without a review of the merged head.
     *
     * @param botKind  the reviewer
     * @param kind     how the pull request was merged all the same
     * @param waiverId the waiver that covers the reviewer; {@code null} for a bypass
     */
    public record Bypass(String botKind, BypassKind kind, @Nullable String waiverId) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if a waiver is named for a bypass, or missing
         */
        public Bypass {
            Objects.requireNonNull(botKind, REVIEWER);
            Objects.requireNonNull(kind, "kind");
            if ((kind == BypassKind.UNREVIEWED_BY_WAIVER) != (waiverId != null)) {
                throw new IllegalArgumentException("a waived review, and only that, names its waiver");
            }
        }
    }

    /**
     * One reviewer of the enabled roster of a plan.
     *
     * @param planId         the plan
     * @param botKind        the reviewer
     * @param required       whether the team requires it
     * @param participation  what it did
     * @param pullRequests   the pull requests it reviewed
     * @param findings       its findings, over its reviews
     * @param falsePositives its rejected findings, over its findings
     * @param contradictions the records that contradict each other
     */
    @Builder
    public record ReviewerRow(String planId, String botKind, boolean required, Participation participation,
    List<Integer> pullRequests, ReportCount findings, ReportCount falsePositives, List<String> contradictions) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the number of a pull request is negative
         */
        public ReviewerRow {
            Objects.requireNonNull(planId, PLAN);
            Objects.requireNonNull(botKind, REVIEWER);
            Objects.requireNonNull(participation, "participation");
            pullRequests = List.copyOf(pullRequests);
            pullRequests.forEach(ReportReviews::requireNumber);
            Objects.requireNonNull(findings, "findings");
            Objects.requireNonNull(falsePositives, "falsePositives");
            contradictions = List.copyOf(contradictions);
        }
    }
}
