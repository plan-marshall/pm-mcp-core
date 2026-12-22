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

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.RetryCounters.RetryRule;
import de.planmarshall.core.store.WaiverConsumptionRecord;
import de.planmarshall.workflow.finalize.BarrierPredicates.LateAccept;
import de.planmarshall.workflow.finalize.BarrierPredicates.MissingBot;
import de.planmarshall.workflow.finalize.BarrierPredicates.ReviewState;
import de.planmarshall.workflow.finalize.BarrierPredicates.UnhandledFinding;

/**
 * The outcome of the Pre-Merge Review Barrier evaluation in the state {@code finalize.merge-barrier} (Phase Workflows
 * § Merge Path, item 5; State Catalogue § {@code finalize.merge-barrier}).
 * <p>
 * The closed outcomes are {@code pass}, {@code pass_hand_back}, {@code findings_untriaged}, {@code evidence_missing},
 * {@code ci_failed}, {@code baseline_cleared}, {@code baseline_red_required} and {@code indeterminate}. The outcomes
 * {@code indeterminate} and {@code baseline_cleared} are counted together against the retry rule
 * {@code merge_barrier_indeterminate}; {@code baseline_red_required} carries the hand-back gap cause
 * {@code baseline_red} and lists the checks and the base commit the read used.
 *
 * @param kind                  the closed outcome
 * @param reviewState           the review state of a passing outcome; {@code null} otherwise
 * @param unhandledFindings     the unhandled findings of {@code findings_untriaged}
 * @param missingBots           the required bots without qualifying participation
 * @param failedChecks          the failing checks of {@code ci_failed} or {@code baseline_red_required}
 * @param baseCommit            the base commit the baseline read used
 * @param handBackReason        why a passing barrier hands back; {@code null} unless {@code pass_hand_back}
 * @param operatorPathsMatched  the realized-footprint paths that matched an operator path, each with the operator path
 *                              that matched it
 * @param consumptions          the waiver consumptions the evaluation produced
 * @param reason                the indeterminate reason or the unestablished-roster detail; {@code null} otherwise
 * @param resolutionCounts      every {@link Resolution} member tallied over the findings store
 * @param lateAccepts           the late {@code ACCEPT} findings filed or answered after the last evaluation
 * @since 0.1
 */
@Builder(toBuilder = true)
public record BarrierOutcome(Kind kind, @Nullable ReviewState reviewState, List<UnhandledFinding> unhandledFindings,
List<MissingBot> missingBots, List<String> failedChecks, @Nullable String baseCommit,
@Nullable HandBackReason handBackReason, List<OperatorPathMatch> operatorPathsMatched,
List<WaiverConsumptionRecord> consumptions, @Nullable String reason, Map<Resolution, Integer> resolutionCounts,
List<LateAccept> lateAccepts) {

    /**
     * One realized-footprint path matched by an operator path (Phase Workflows § Operator Paths item 3: each matched
     * path is listed with the glob it matched).
     *
     * @param path         the realized-footprint path
     * @param operatorPath the operator path that matched it
     * @since 0.1
     */
    public record OperatorPathMatch(String path, String operatorPath) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if a component is blank
         */
        public OperatorPathMatch {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(operatorPath, "operatorPath");
            if (path.isEmpty() || operatorPath.isBlank()) {
                throw new IllegalArgumentException("a matched path and its operator path must not be empty or blank");
            }
        }
    }

    /** The closed barrier outcomes of the state {@code finalize.merge-barrier}. */
    public enum Kind {
        /** The barrier passed; the merge proceeds. */
        PASS("pass"),
        /** The barrier passed and the merge is left to the operator. */
        PASS_HAND_BACK("pass_hand_back"),
        /** Predicate 1 failed on findings without a terminal disposition. */
        FINDINGS_UNTRIAGED("findings_untriaged"),
        /** Predicate 2 failed on missing review evidence of a required bot. */
        EVIDENCE_MISSING("evidence_missing"),
        /** A red required CI check needs the CI remediation. */
        CI_FAILED("ci_failed"),
        /** Every red required check is green at the current base head; the next sync rebases onto it. */
        BASELINE_CLEARED("baseline_cleared"),
        /** The base still shows the same red; the plan hands back with gap cause {@code baseline_red}. */
        BASELINE_RED_REQUIRED("baseline_red_required"),
        /** The barrier could not be evaluated; never waivable and never a pass. */
        INDETERMINATE("indeterminate");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the outcome */
        public String wireName() {
            return wireName;
        }
    }

    /** Why a passing barrier hands back to the operator. */
    public enum HandBackReason {
        /** The plan's asking variant leaves the merge to the operator. */
        ASKING_VARIANT("merge_by_operator"),
        /** The realized footprint touches an operator path. */
        OPERATOR_PATH("operator_path"),
        /** The realized footprint is not measured and counts as a match. */
        FOOTPRINT_UNMEASURED("operator_path");

        private final String gapCause;

        HandBackReason(String gapCause) {
            this.gapCause = gapCause;
        }

        /** @return the gap cause the state {@code finalize.hand-back} records */
        public String gapCause() {
            return gapCause;
        }
    }

    /**
     * @throws NullPointerException     if the kind or a list is {@code null}
     * @throws IllegalArgumentException if a passing outcome lacks its review state or hand-back reason
     */
    public BarrierOutcome {
        Objects.requireNonNull(kind, "kind");
        unhandledFindings = List.copyOf(Objects.requireNonNull(unhandledFindings, "unhandledFindings"));
        missingBots = List.copyOf(Objects.requireNonNull(missingBots, "missingBots"));
        failedChecks = List.copyOf(Objects.requireNonNull(failedChecks, "failedChecks"));
        operatorPathsMatched = List.copyOf(Objects.requireNonNull(operatorPathsMatched, "operatorPathsMatched"));
        consumptions = List.copyOf(Objects.requireNonNull(consumptions, "consumptions"));
        var counts = new EnumMap<Resolution, Integer>(Resolution.class);
        counts.putAll(Objects.requireNonNull(resolutionCounts, "resolutionCounts"));
        for (var resolution : Resolution.values()) {
            counts.putIfAbsent(resolution, 0);
        }
        resolutionCounts = Collections.unmodifiableMap(counts);
        lateAccepts = List.copyOf(Objects.requireNonNull(lateAccepts, "lateAccepts"));
        if ((kind == Kind.PASS || kind == Kind.PASS_HAND_BACK) && reviewState == null) {
            throw new IllegalArgumentException("a passing barrier carries its review state");
        }
        if (kind == Kind.PASS_HAND_BACK && handBackReason == null) {
            throw new IllegalArgumentException("pass_hand_back names its hand-back reason");
        }
        if (kind == Kind.BASELINE_CLEARED && baseCommit == null) {
            throw new IllegalArgumentException("baseline_cleared names the base commit it read");
        }
        if (kind == Kind.BASELINE_RED_REQUIRED && baseCommit == null) {
            throw new IllegalArgumentException("baseline_red_required names the base commit it read");
        }
        if (kind == Kind.INDETERMINATE && (reason == null || reason.isBlank())) {
            throw new IllegalArgumentException("indeterminate names its reason");
        }
    }

    /** @return whether the barrier passed, to the dispatch or to the operator */
    public boolean satisfied() {
        return kind == Kind.PASS || kind == Kind.PASS_HAND_BACK;
    }

    /**
     * @return the gap cause a hand-back records for this outcome; empty for every outcome that does not hand back
     */
    public Optional<String> gapCause() {
        return switch (kind) {
            case PASS_HAND_BACK -> Optional.of(Objects.requireNonNull(handBackReason).gapCause());
            case BASELINE_RED_REQUIRED -> Optional.of("baseline_red");
            default -> Optional.empty();
        };
    }

    /**
     * @return the retry rule the outcome is counted against; {@code indeterminate} and {@code baseline_cleared} are
     *         counted together against {@code merge_barrier_indeterminate}
     */
    public Optional<RetryRule> retryCounter() {
        return kind == Kind.INDETERMINATE || kind == Kind.BASELINE_CLEARED
                ? Optional.of(RetryCounters.RetryRule.MERGE_BARRIER_INDETERMINATE)
                : Optional.empty();
    }

    /**
     * @param reviewState      the review state
     * @param consumptions     the waiver consumptions
     * @param resolutionCounts the resolution figures
     * @param lateAccepts      the late-accept figures
     * @return the passing outcome
     */
    public static BarrierOutcome pass(ReviewState reviewState, List<WaiverConsumptionRecord> consumptions,
            Map<Resolution, Integer> resolutionCounts, List<LateAccept> lateAccepts) {
        return builder().kind(Kind.PASS).reviewState(reviewState).unhandledFindings(List.of())
                .missingBots(List.of()).failedChecks(List.of()).operatorPathsMatched(List.of())
                .consumptions(consumptions).resolutionCounts(resolutionCounts).lateAccepts(lateAccepts).build();
    }

    /**
     * @param reviewState          the review state
     * @param handBackReason       why the merge is left to the operator
     * @param operatorPathsMatched the matched operator paths
     * @param consumptions         the waiver consumptions
     * @param resolutionCounts     the resolution figures
     * @param lateAccepts          the late-accept figures
     * @return the passing outcome that hands back to the operator
     */
    public static BarrierOutcome passHandBack(ReviewState reviewState, HandBackReason handBackReason,
            List<OperatorPathMatch> operatorPathsMatched, List<WaiverConsumptionRecord> consumptions,
            Map<Resolution, Integer> resolutionCounts, List<LateAccept> lateAccepts) {
        return builder().kind(Kind.PASS_HAND_BACK).reviewState(reviewState).unhandledFindings(List.of())
                .missingBots(List.of()).failedChecks(List.of()).handBackReason(handBackReason)
                .operatorPathsMatched(operatorPathsMatched).consumptions(consumptions)
                .resolutionCounts(resolutionCounts).lateAccepts(lateAccepts).build();
    }

    /**
     * @param unhandledFindings the unhandled findings
     * @param consumptions      the waiver consumptions
     * @param resolutionCounts  the resolution figures
     * @param lateAccepts       the late-accept figures
     * @return the {@code findings_untriaged} outcome
     */
    public static BarrierOutcome findingsUntriaged(List<UnhandledFinding> unhandledFindings,
            List<WaiverConsumptionRecord> consumptions, Map<Resolution, Integer> resolutionCounts,
            List<LateAccept> lateAccepts) {
        return builder().kind(Kind.FINDINGS_UNTRIAGED).unhandledFindings(unhandledFindings).missingBots(List.of())
                .failedChecks(List.of()).operatorPathsMatched(List.of()).consumptions(consumptions)
                .resolutionCounts(resolutionCounts).lateAccepts(lateAccepts).build();
    }

    /**
     * @param missingBots      the required bots without qualifying participation
     * @param consumptions     the waiver consumptions
     * @param reason           the unestablished-roster detail; {@code null} when bots are missing
     * @param resolutionCounts the resolution figures
     * @param lateAccepts      the late-accept figures
     * @return the {@code evidence_missing} outcome
     */
    public static BarrierOutcome evidenceMissing(List<MissingBot> missingBots,
            List<WaiverConsumptionRecord> consumptions, @Nullable String reason, Map<Resolution, Integer> resolutionCounts,
            List<LateAccept> lateAccepts) {
        return builder().kind(Kind.EVIDENCE_MISSING).unhandledFindings(List.of()).missingBots(missingBots)
                .failedChecks(List.of()).operatorPathsMatched(List.of()).consumptions(consumptions).reason(reason)
                .resolutionCounts(resolutionCounts).lateAccepts(lateAccepts).build();
    }

    /**
     * @param failedChecks     the failing checks that need CI remediation
     * @param consumptions     the waiver consumptions
     * @param resolutionCounts the resolution figures
     * @param lateAccepts      the late-accept figures
     * @return the {@code ci_failed} outcome
     */
    public static BarrierOutcome ciFailed(List<String> failedChecks, List<WaiverConsumptionRecord> consumptions,
            Map<Resolution, Integer> resolutionCounts, List<LateAccept> lateAccepts) {
        return builder().kind(Kind.CI_FAILED).unhandledFindings(List.of()).missingBots(List.of())
                .failedChecks(failedChecks).operatorPathsMatched(List.of()).consumptions(consumptions)
                .resolutionCounts(resolutionCounts).lateAccepts(lateAccepts).build();
    }

    /**
     * @param checks           the failing checks green at the current base head
     * @param baseCommit       the base commit the read used
     * @param consumptions     the waiver consumptions
     * @param resolutionCounts the resolution figures
     * @param lateAccepts      the late-accept figures
     * @return the {@code baseline_cleared} outcome
     */
    public static BarrierOutcome baselineCleared(List<String> checks, String baseCommit,
            List<WaiverConsumptionRecord> consumptions, Map<Resolution, Integer> resolutionCounts,
            List<LateAccept> lateAccepts) {
        return builder().kind(Kind.BASELINE_CLEARED).unhandledFindings(List.of()).missingBots(List.of())
                .failedChecks(checks).baseCommit(baseCommit).operatorPathsMatched(List.of())
                .consumptions(consumptions).resolutionCounts(resolutionCounts).lateAccepts(lateAccepts).build();
    }

    /**
     * @param failedChecks     the failing checks still red or unreadable at the base head
     * @param baseCommit       the base commit the read used
     * @param consumptions     the waiver consumptions
     * @param resolutionCounts the resolution figures
     * @param lateAccepts      the late-accept figures
     * @return the {@code baseline_red_required} outcome
     */
    public static BarrierOutcome baselineRedRequired(List<String> failedChecks, String baseCommit,
            List<WaiverConsumptionRecord> consumptions, Map<Resolution, Integer> resolutionCounts,
            List<LateAccept> lateAccepts) {
        return builder().kind(Kind.BASELINE_RED_REQUIRED).unhandledFindings(List.of()).missingBots(List.of())
                .failedChecks(failedChecks).baseCommit(baseCommit).operatorPathsMatched(List.of())
                .consumptions(consumptions).resolutionCounts(resolutionCounts).lateAccepts(lateAccepts).build();
    }

    /**
     * @param reason           the reason the barrier could not be evaluated
     * @param consumptions     the waiver consumptions
     * @param resolutionCounts the resolution figures
     * @param lateAccepts      the late-accept figures
     * @return the {@code indeterminate} outcome
     */
    public static BarrierOutcome indeterminate(String reason, List<WaiverConsumptionRecord> consumptions,
            Map<Resolution, Integer> resolutionCounts, List<LateAccept> lateAccepts) {
        return builder().kind(Kind.INDETERMINATE).unhandledFindings(List.of()).missingBots(List.of())
                .failedChecks(List.of()).operatorPathsMatched(List.of()).consumptions(consumptions).reason(reason)
                .resolutionCounts(resolutionCounts).lateAccepts(lateAccepts).build();
    }
}
