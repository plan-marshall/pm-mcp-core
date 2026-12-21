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

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.BaseResultSource;
import de.planmarshall.core.findings.ReviewParticipationRecord;
import de.planmarshall.core.store.WaiverConsumptionRecord;
import de.planmarshall.core.store.WaiverRecord;
import de.planmarshall.workflow.finalize.BarrierPredicates.CoveredFinding;
import de.planmarshall.workflow.finalize.BarrierPredicates.FindingsRead;
import de.planmarshall.workflow.finalize.BarrierPredicates.ParticipationMissing;
import de.planmarshall.workflow.finalize.BarrierPredicates.ParticipationSatisfied;
import de.planmarshall.workflow.finalize.BarrierPredicates.ParticipationUnestablished;
import de.planmarshall.workflow.finalize.BarrierPredicates.RequiredRoster;
import de.planmarshall.workflow.finalize.BarrierPredicates.ReviewCurrency;
import de.planmarshall.workflow.finalize.BarrierPredicates.ReviewState;
import de.planmarshall.workflow.finalize.BarrierPredicates.Verdict;
import de.planmarshall.workflow.finalize.VerdictCurrencyEvaluator.RealizedFootprint;

/**
 * The Pre-Merge Review Barrier evaluator joining Predicates 1 and 2, the waiver lookup and the CI baseline outcomes
 * (Phase Workflows § Merge Path, item 5; § Two Fail-Closed Barrier Predicates; § Waivable Merge Gates; § Waiver Lookup
 * &amp; Consumption).
 * <p>
 * The evaluation is pure: the findings read, the participation records, the waiver lines, the check read, the
 * baseline rows, the base result source, the realized footprint and the operator paths enter as values. The base
 * result of a covered red is read through {@code PLAN-AR-11}'s {@link BaseResultSource}; a check read without
 * completeness is never green. The outcomes {@code indeterminate} and {@code baseline_cleared} are counted together
 * against {@code merge_barrier_indeterminate}.
 *
 * @since 0.1
 */
@UtilityClass
public class BarrierEvaluator {

    /** The state whose evaluations read the waivers and record the consumptions. */
    public static final String STATE_ID = "finalize.merge-barrier";

    private static final Pattern COMMIT_SHA = Pattern.compile("^[0-9a-f]{40}$");

    /** The completeness of a check read; a read without completeness never counts as green. */
    public enum CiCompleteness {
        /** Every page was read. */
        COMPLETE,
        /** Not every check was read. */
        INCOMPLETE
    }

    /**
     * One required check of the head's CI read.
     *
     * @param name                 the check name
     * @param required             whether the check is required for the base branch
     * @param green                whether the check passed
     * @param failureFingerprints  the fingerprints of the check's failures; empty when green
     */
    @Builder
    public record CheckRun(String name, boolean required, boolean green, Set<String> failureFingerprints) {

        /**
         * @throws NullPointerException     if the name or fingerprints are {@code null}
         * @throws IllegalArgumentException if the name is blank
         */
        public CheckRun {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(failureFingerprints, "failureFingerprints");
            if (name.isBlank()) {
                throw new IllegalArgumentException("a check names its name");
            }
            failureFingerprints = Set.copyOf(failureFingerprints);
        }
    }

    /**
     * The CI checks read of one head.
     *
     * @param completeness the completeness of the read; {@code null} when the read carried none
     * @param checks       the checks the read saw
     */
    public record CiRead(@Nullable CiCompleteness completeness, List<CheckRun> checks) {

        /**
         * @throws NullPointerException if the checks list or an element is {@code null}
         */
        public CiRead {
            checks = List.copyOf(Objects.requireNonNull(checks, "checks"));
            checks.forEach(check -> Objects.requireNonNull(check, "check"));
        }
    }

    /**
     * One {@code baseline_red} row of the change ledger covering the failures of a check at the head.
     *
     * @param checkName    the check the row belongs to
     * @param worktreeSha  the gate's {@code worktree_sha}
     * @param fingerprints the accepted failure fingerprints of the row
     */
    public record BaselineRow(String checkName, String worktreeSha, Set<String> fingerprints) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the check name or worktree SHA is blank
         */
        public BaselineRow {
            Objects.requireNonNull(checkName, "checkName");
            Objects.requireNonNull(worktreeSha, "worktreeSha");
            Objects.requireNonNull(fingerprints, "fingerprints");
            if (checkName.isBlank() || worktreeSha.isBlank()) {
                throw new IllegalArgumentException("a baseline row names its check and worktree SHA");
            }
            fingerprints = Set.copyOf(fingerprints);
        }
    }

    /**
     * The values one barrier evaluation reads.
     *
     * @param findingsRead                     the findings store read
     * @param waiverLines                      the waiver log lines of the plan
     * @param required                         the required-bot roster with its provenance
     * @param participationRecords             the participation records
     * @param headSha                          the current {@code HEAD}
     * @param currency                         the team's review-currency setting
     * @param branchPushedAt                   the instant of the branch's last push; {@code null} when none
     * @param ciRead                           the head's check read
     * @param baselineRows                     the baseline rows of the change ledger
     * @param baseResultSource                 the provider's base result source
     * @param baseHead                         the current head of the base branch
     * @param headContainsBaseHead             whether {@code HEAD} already contains {@code baseHead}
     * @param operatorPaths                    the operator-path globs; empty matches nothing
     * @param realizedFootprint                the realized footprint or {@code unresolvable}
     * @param askingVariantLeavesMergeToOperator whether the asking variant leaves the merge to the operator
     * @param evaluatedAt                      the instant of the evaluation
     * @param lastEvaluatedAt                  the instant of the last evaluation; {@code null} when none
     */
    @Builder
    public record Input(FindingsRead findingsRead, List<WaiverRecord> waiverLines, RequiredRoster required,
    List<ReviewParticipationRecord> participationRecords, String headSha, ReviewCurrency currency,
    @Nullable Instant branchPushedAt, CiRead ciRead, List<BaselineRow> baselineRows, BaseResultSource baseResultSource,
    String baseHead, boolean headContainsBaseHead, List<String> operatorPaths, RealizedFootprint realizedFootprint,
    boolean askingVariantLeavesMergeToOperator, Instant evaluatedAt, @Nullable Instant lastEvaluatedAt) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if a commit is not a 40-digit SHA or an operator-path glob is blank
         */
        public Input {
            Objects.requireNonNull(findingsRead, "findingsRead");
            waiverLines = List.copyOf(Objects.requireNonNull(waiverLines, "waiverLines"));
            Objects.requireNonNull(required, "required");
            participationRecords = List.copyOf(Objects.requireNonNull(participationRecords, "participationRecords"));
            Objects.requireNonNull(headSha, "headSha");
            Objects.requireNonNull(currency, "currency");
            Objects.requireNonNull(ciRead, "ciRead");
            baselineRows = List.copyOf(Objects.requireNonNull(baselineRows, "baselineRows"));
            Objects.requireNonNull(baseResultSource, "baseResultSource");
            Objects.requireNonNull(baseHead, "baseHead");
            operatorPaths = List.copyOf(Objects.requireNonNull(operatorPaths, "operatorPaths"));
            Objects.requireNonNull(realizedFootprint, "realizedFootprint");
            Objects.requireNonNull(evaluatedAt, "evaluatedAt");
            requireSha(headSha, "headSha");
            requireSha(baseHead, "baseHead");
            for (var glob : operatorPaths) {
                if (glob == null || glob.isBlank()) {
                    throw new IllegalArgumentException("an operator-path glob must not be blank");
                }
            }
        }
    }

    /**
     * Evaluates the Pre-Merge Review Barrier for one head.
     *
     * @param input the values of the evaluation
     * @return the barrier outcome
     * @throws NullPointerException if the input is {@code null}
     */
    public static BarrierOutcome evaluate(Input input) {
        Objects.requireNonNull(input, "input");
        var lookup = new WaiverLookup(input.waiverLines(), STATE_ID, input.evaluatedAt());
        var consumptions = new ArrayList<WaiverConsumptionRecord>();
        var findings = BarrierPredicates.unhandledFindings(input.findingsRead(), input.waiverLines(),
                input.evaluatedAt(), input.lastEvaluatedAt());
        var resolutionCounts = findings.resolutionCounts();
        var lateAccepts = findings.lateAccepts();
        if (findings.verdict() == Verdict.INDETERMINATE) {
            return BarrierOutcome.indeterminate("findings_store_indeterminate: " + findings.indeterminateReason(),
                    List.of(), resolutionCounts, lateAccepts);
        }
        collectFindingConsumptions(findings.coveredByWaiver(), input, lookup, consumptions);
        if (findings.verdict() == Verdict.UNSATISFIED) {
            return BarrierOutcome.findingsUntriaged(findings.unhandled(), consumptions, resolutionCounts,
                    lateAccepts);
        }
        var participation = BarrierPredicates.botParticipation(input.required(), input.participationRecords(),
                input.headSha(), input.currency(), input.branchPushedAt());
        ReviewState reviewState = null;
        if (participation instanceof ParticipationSatisfied satisfied) {
            reviewState = satisfied.reviewState();
        } else if (participation instanceof ParticipationUnestablished) {
            var waiver = lookup.lookup("review_evidence", List.of("required_bots"), input.headSha());
            if (!waiver.admitted()) {
                return BarrierOutcome.evidenceMissing(List.of(), consumptions, "unestablished", resolutionCounts,
                        lateAccepts);
            }
            addConsumption(consumptions, waiver.consumption());
            reviewState = waiver.reviewState();
        } else if (participation instanceof ParticipationMissing missing) {
            var missingBots = missing.missing();
            var general = lookup.lookup("review_evidence",
                    missingBots.stream().map(BarrierPredicates.MissingBot::botKind).toList(), input.headSha());
            if (general.admitted()) {
                addConsumption(consumptions, general.consumption());
                reviewState = general.reviewState();
            } else {
                var stillMissing = new ArrayList<BarrierPredicates.MissingBot>();
                String firstWaiverId = null;
                for (var bot : missingBots) {
                    var waiver = lookup.lookup("review_evidence:" + bot.botKind(), List.of(bot.botKind()),
                            input.headSha());
                    if (waiver.admitted()) {
                        addConsumption(consumptions, waiver.consumption());
                        if (firstWaiverId == null) {
                            firstWaiverId = waiver.waiverId();
                        }
                    } else {
                        stillMissing.add(bot);
                    }
                }
                if (!stillMissing.isEmpty()) {
                    return BarrierOutcome.evidenceMissing(stillMissing, consumptions, null, resolutionCounts,
                            lateAccepts);
                }
                reviewState = ReviewState.unreviewedByWaiver(Objects.requireNonNull(firstWaiverId), input.headSha());
            }
        }
        if (input.ciRead().completeness() != CiCompleteness.COMPLETE) {
            return BarrierOutcome.indeterminate("ci_checks_incomplete", consumptions, resolutionCounts, lateAccepts);
        }
        var red = new ArrayList<CheckRun>();
        for (var check : input.ciRead().checks()) {
            if (!check.required() || check.green()) {
                continue;
            }
            var waiver = lookup.lookup("ci_check:" + check.name(), List.of(check.name()), input.headSha());
            if (waiver.admitted()) {
                addConsumption(consumptions, waiver.consumption());
            } else {
                red.add(check);
            }
        }
        if (!red.isEmpty()) {
            var uncovered = red.stream().filter(check -> !coveredByBaseline(check, input)).toList();
            if (!uncovered.isEmpty()) {
                return BarrierOutcome.ciFailed(uncovered.stream().map(CheckRun::name).toList(), consumptions,
                        resolutionCounts, lateAccepts);
            }
            var baseGreen = true;
            for (var check : red) {
                var result = input.baseResultSource().read(check.name(), input.baseHead());
                if (result.isEmpty() || !result.get().green()) {
                    baseGreen = false;
                }
            }
            var redNames = red.stream().map(CheckRun::name).toList();
            if (!baseGreen) {
                return BarrierOutcome.baselineRedRequired(redNames, input.baseHead(), consumptions, resolutionCounts,
                        lateAccepts);
            }
            if (input.headContainsBaseHead()) {
                return BarrierOutcome.ciFailed(redNames, consumptions, resolutionCounts, lateAccepts);
            }
            return BarrierOutcome.baselineCleared(redNames, input.baseHead(), consumptions, resolutionCounts,
                    lateAccepts);
        }
        if (input.realizedFootprint() instanceof RealizedFootprint.Unresolvable
                && !input.operatorPaths().isEmpty()) {
            return BarrierOutcome.passHandBack(reviewState, BarrierOutcome.HandBackReason.FOOTPRINT_UNMEASURED,
                    List.of(), consumptions, resolutionCounts, lateAccepts);
        }
        var matched = operatorPathsMatched(input);
        if (!matched.isEmpty()) {
            return BarrierOutcome.passHandBack(reviewState, BarrierOutcome.HandBackReason.OPERATOR_PATH, matched,
                    consumptions, resolutionCounts, lateAccepts);
        }
        if (input.askingVariantLeavesMergeToOperator()) {
            return BarrierOutcome.passHandBack(reviewState, BarrierOutcome.HandBackReason.ASKING_VARIANT, List.of(),
                    consumptions, resolutionCounts, lateAccepts);
        }
        return BarrierOutcome.pass(reviewState, consumptions, resolutionCounts, lateAccepts);
    }

    private static void collectFindingConsumptions(List<CoveredFinding> covered, Input input, WaiverLookup lookup,
            List<WaiverConsumptionRecord> consumptions) {
        var byGate = new LinkedHashMap<String, List<String>>();
        for (var finding : covered) {
            byGate.computeIfAbsent(finding.gate(), key -> new ArrayList<>()).add(finding.findingId());
        }
        for (var entry : byGate.entrySet()) {
            var result = lookup.lookup(entry.getKey(), entry.getValue(), input.headSha());
            if (result.admitted()) {
                addConsumption(consumptions, result.consumption());
            }
        }
    }

    private static void addConsumption(List<WaiverConsumptionRecord> consumptions,
            @Nullable WaiverConsumptionRecord consumption) {
        if (consumption != null) {
            consumptions.add(consumption);
        }
    }

    private static boolean coveredByBaseline(CheckRun check, Input input) {
        if (check.failureFingerprints().isEmpty()) {
            return false;
        }
        var covered = new HashSet<String>();
        for (var row : input.baselineRows()) {
            if (row.checkName().equals(check.name()) && row.worktreeSha().equals(input.headSha())) {
                covered.addAll(row.fingerprints());
            }
        }
        return covered.containsAll(check.failureFingerprints());
    }

    private static List<String> operatorPathsMatched(Input input) {
        if (!(input.realizedFootprint() instanceof RealizedFootprint.Resolved resolved)
                || input.operatorPaths().isEmpty()) {
            return List.of();
        }
        var matched = new ArrayList<String>();
        for (var path : resolved.paths()) {
            for (var glob : input.operatorPaths()) {
                if (VerdictCurrencyEvaluator.fnmatch(path, glob)) {
                    if (!matched.contains(path)) {
                        matched.add(path);
                    }
                    break;
                }
            }
        }
        return List.copyOf(matched);
    }

    private static void requireSha(String value, String name) {
        if (!COMMIT_SHA.matcher(value).matches()) {
            throw new IllegalArgumentException(name + " must be a 40-digit commit SHA: " + value);
        }
    }
}
