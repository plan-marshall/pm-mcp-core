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
    private static final Pattern WORKTREE_SHA = Pattern.compile("^[0-9a-f]{64}$");
    private static final String WORKTREE_SHA_FIELD = "worktreeSha";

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
            Objects.requireNonNull(worktreeSha, WORKTREE_SHA_FIELD);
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
     * @param participationRecords             the participation records of the plan; the evaluator reads those of
     *                                         {@code prNumber}
     * @param prNumber                         the pull request being evaluated
     * @param headSha                          the current {@code HEAD}
     * @param worktreeSha                      the working-tree digest of the tree at {@code headSha}, 64 lower-case
     *                                         hex digits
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
    List<ReviewParticipationRecord> participationRecords, int prNumber, String headSha, String worktreeSha,
    ReviewCurrency currency, @Nullable Instant branchPushedAt, CiRead ciRead, List<BaselineRow> baselineRows,
    BaseResultSource baseResultSource, String baseHead, boolean headContainsBaseHead, List<String> operatorPaths,
    RealizedFootprint realizedFootprint, boolean askingVariantLeavesMergeToOperator, Instant evaluatedAt,
    @Nullable Instant lastEvaluatedAt) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if a commit is not a 40-digit SHA, the pull request number is below 1, the
         *                                  working-tree digest is not a 64-digit SHA or an operator-path glob is blank
         *                                  or malformed
         */
        public Input {
            Objects.requireNonNull(findingsRead, "findingsRead");
            waiverLines = List.copyOf(Objects.requireNonNull(waiverLines, "waiverLines"));
            Objects.requireNonNull(required, "required");
            participationRecords = List.copyOf(Objects.requireNonNull(participationRecords, "participationRecords"));
            if (prNumber < 1) {
                throw new IllegalArgumentException("prNumber must be at least 1: " + prNumber);
            }
            Objects.requireNonNull(headSha, "headSha");
            Objects.requireNonNull(worktreeSha, WORKTREE_SHA_FIELD);
            Objects.requireNonNull(currency, "currency");
            Objects.requireNonNull(ciRead, "ciRead");
            baselineRows = List.copyOf(Objects.requireNonNull(baselineRows, "baselineRows"));
            Objects.requireNonNull(baseResultSource, "baseResultSource");
            Objects.requireNonNull(baseHead, "baseHead");
            operatorPaths = List.copyOf(Objects.requireNonNull(operatorPaths, "operatorPaths"));
            Objects.requireNonNull(realizedFootprint, "realizedFootprint");
            Objects.requireNonNull(evaluatedAt, "evaluatedAt");
            requireSha(headSha, "headSha");
            requireWorktreeSha(worktreeSha, WORKTREE_SHA_FIELD);
            requireSha(baseHead, "baseHead");
            for (var glob : operatorPaths) {
                if (glob == null || glob.isBlank()) {
                    throw new IllegalArgumentException("an operator-path glob must not be blank");
                }
                compileOperatorGlob(glob);
            }
        }

        private static void requireSha(String value, String name) {
            if (!COMMIT_SHA.matcher(value).matches()) {
                throw new IllegalArgumentException(name + " must be a 40-digit commit SHA: " + value);
            }
        }

        private static void requireWorktreeSha(String value, String name) {
            if (!WORKTREE_SHA.matcher(value).matches()) {
                throw new IllegalArgumentException(name + " must be a 64-digit working-tree SHA: " + value);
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
        return new Evaluation(input).run();
    }

    private static final class Evaluation {

        private final Input input;
        private final WaiverLookup lookup;
        private final BarrierPredicates.Result findings;
        private final List<WaiverConsumptionRecord> consumptions = new ArrayList<>();

        private Evaluation(Input input) {
            this.input = input;
            this.lookup = new WaiverLookup(input.waiverLines(), STATE_ID, input.evaluatedAt());
            this.findings = BarrierPredicates.unhandledFindings(input.findingsRead(), input.waiverLines(),
                    input.evaluatedAt(), input.lastEvaluatedAt());
        }

        private BarrierOutcome run() {
            if (findings.verdict() == Verdict.INDETERMINATE) {
                return BarrierOutcome.indeterminate("findings_store_indeterminate: " + findings.indeterminateReason(),
                        List.of(), findings.resolutionCounts(), findings.lateAccepts());
            }
            collectFindingConsumptions(findings.coveredByWaiver());
            if (findings.verdict() == Verdict.UNSATISFIED) {
                return BarrierOutcome.findingsUntriaged(findings.unhandled(), consumptions,
                        findings.resolutionCounts(), findings.lateAccepts());
            }
            var review = reviewState();
            if (review.earlyOutcome() != null) {
                return Objects.requireNonNull(review.earlyOutcome());
            }
            var ci = ciOutcome();
            if (ci != null) {
                return ci;
            }
            return passOutcome(Objects.requireNonNull(review.state()));
        }

        private void collectFindingConsumptions(List<CoveredFinding> covered) {
            var byGate = new LinkedHashMap<String, List<String>>();
            for (var finding : covered) {
                byGate.computeIfAbsent(finding.gate(), key -> new ArrayList<>()).add(finding.findingId());
            }
            for (var entry : byGate.entrySet()) {
                var result = lookup.lookup(entry.getKey(), entry.getValue(), input.headSha());
                if (result.admitted()) {
                    addConsumption(result.consumption());
                }
            }
        }

        private ReviewEvaluation reviewState() {
            var currentPrRecords = input.participationRecords().stream()
                    .filter(participation -> participation.prNumber() == input.prNumber()).toList();
            var participation = BarrierPredicates.botParticipation(input.required(), currentPrRecords,
                    input.headSha(), input.currency(), input.branchPushedAt());
            return switch (participation) {
                case ParticipationSatisfied(var state) -> new ReviewEvaluation(null, state);
                case ParticipationUnestablished() -> unestablishedReview();
                case ParticipationMissing(var missingBots) -> missingReview(missingBots);
            };
        }

        private ReviewEvaluation unestablishedReview() {
            var waiver = lookup.lookup("review_evidence", List.of("required_bots"), input.headSha());
            if (!waiver.admitted()) {
                return new ReviewEvaluation(BarrierOutcome.evidenceMissing(List.of(), consumptions, "unestablished",
                        findings.resolutionCounts(), findings.lateAccepts()), null);
            }
            addConsumption(waiver.consumption());
            return new ReviewEvaluation(null, waiver.reviewState());
        }

        private ReviewEvaluation missingReview(List<BarrierPredicates.MissingBot> missingBots) {
            var general = lookup.lookup("review_evidence",
                    missingBots.stream().map(BarrierPredicates.MissingBot::botKind).toList(), input.headSha());
            if (general.admitted()) {
                addConsumption(general.consumption());
                return new ReviewEvaluation(null, general.reviewState());
            }
            return individualReviewWaivers(missingBots);
        }

        private ReviewEvaluation individualReviewWaivers(List<BarrierPredicates.MissingBot> missingBots) {
            var stillMissing = new ArrayList<BarrierPredicates.MissingBot>();
            String firstWaiverId = null;
            for (var bot : missingBots) {
                var waiver = lookup.lookup("review_evidence:" + bot.botKind(), List.of(bot.botKind()),
                        input.headSha());
                if (waiver.admitted()) {
                    addConsumption(waiver.consumption());
                    if (firstWaiverId == null) {
                        firstWaiverId = waiver.waiverId();
                    }
                } else {
                    stillMissing.add(bot);
                }
            }
            if (!stillMissing.isEmpty()) {
                return new ReviewEvaluation(BarrierOutcome.evidenceMissing(stillMissing, consumptions, null,
                        findings.resolutionCounts(), findings.lateAccepts()), null);
            }
            return new ReviewEvaluation(null, ReviewState.unreviewedByWaiver(
                    Objects.requireNonNull(firstWaiverId), input.headSha()));
        }

        private @Nullable BarrierOutcome ciOutcome() {
            if (input.ciRead().completeness() != CiCompleteness.COMPLETE) {
                return BarrierOutcome.indeterminate("ci_checks_incomplete", consumptions,
                        findings.resolutionCounts(), findings.lateAccepts());
            }
            var red = redChecks();
            if (red.isEmpty()) {
                return null;
            }
            var uncovered = red.stream().filter(check -> !coveredByBaseline(check)).toList();
            if (!uncovered.isEmpty()) {
                return BarrierOutcome.ciFailed(uncovered.stream().map(CheckRun::name).toList(), consumptions,
                        findings.resolutionCounts(), findings.lateAccepts());
            }
            return baseOutcome(red);
        }

        private List<CheckRun> redChecks() {
            var red = new ArrayList<CheckRun>();
            for (var check : input.ciRead().checks()) {
                if (!check.required() || check.green()) {
                    continue;
                }
                var waiver = lookup.lookup("ci_check:" + check.name(), List.of(check.name()), input.headSha());
                if (waiver.admitted()) {
                    addConsumption(waiver.consumption());
                } else {
                    red.add(check);
                }
            }
            return red;
        }

        private BarrierOutcome baseOutcome(List<CheckRun> red) {
            var redNames = red.stream().map(CheckRun::name).toList();
            if (!red.stream().allMatch(this::greenOnBase)) {
                return BarrierOutcome.baselineRedRequired(redNames, input.baseHead(), consumptions,
                        findings.resolutionCounts(), findings.lateAccepts());
            }
            if (input.headContainsBaseHead()) {
                return BarrierOutcome.ciFailed(redNames, consumptions, findings.resolutionCounts(),
                        findings.lateAccepts());
            }
            return BarrierOutcome.baselineCleared(redNames, input.baseHead(), consumptions,
                    findings.resolutionCounts(), findings.lateAccepts());
        }

        private boolean greenOnBase(CheckRun check) {
            var result = input.baseResultSource().read(check.name(), input.baseHead());
            return result.isPresent() && result.get().green();
        }

        private boolean coveredByBaseline(CheckRun check) {
            if (check.failureFingerprints().isEmpty()) {
                return false;
            }
            var covered = new HashSet<String>();
            for (var row : input.baselineRows()) {
                if (row.checkName().equals(check.name()) && row.worktreeSha().equals(input.worktreeSha())) {
                    covered.addAll(row.fingerprints());
                }
            }
            return covered.containsAll(check.failureFingerprints());
        }

        private BarrierOutcome passOutcome(ReviewState reviewState) {
            if (input.realizedFootprint() instanceof RealizedFootprint.Unresolvable
                    && !input.operatorPaths().isEmpty()) {
                return BarrierOutcome.passHandBack(reviewState, BarrierOutcome.HandBackReason.FOOTPRINT_UNMEASURED,
                        List.of(), consumptions, findings.resolutionCounts(), findings.lateAccepts());
            }
            var matched = operatorPathsMatched();
            if (!matched.isEmpty()) {
                return BarrierOutcome.passHandBack(reviewState, BarrierOutcome.HandBackReason.OPERATOR_PATH, matched,
                        consumptions, findings.resolutionCounts(), findings.lateAccepts());
            }
            if (input.askingVariantLeavesMergeToOperator()) {
                return BarrierOutcome.passHandBack(reviewState, BarrierOutcome.HandBackReason.ASKING_VARIANT,
                        List.of(), consumptions, findings.resolutionCounts(), findings.lateAccepts());
            }
            return BarrierOutcome.pass(reviewState, consumptions, findings.resolutionCounts(), findings.lateAccepts());
        }

        private List<BarrierOutcome.OperatorPathMatch> operatorPathsMatched() {
            if (!(input.realizedFootprint() instanceof RealizedFootprint.Resolved(var paths))
                    || input.operatorPaths().isEmpty()) {
                return List.of();
            }
            var matched = new ArrayList<BarrierOutcome.OperatorPathMatch>();
            for (var path : paths) {
                for (var glob : input.operatorPaths()) {
                    if (matchesGitPathspecGlob(path, glob)) {
                        matched.add(new BarrierOutcome.OperatorPathMatch(path, glob));
                        break;
                    }
                }
            }
            return List.copyOf(matched);
        }

        private void addConsumption(@Nullable WaiverConsumptionRecord consumption) {
            if (consumption != null) {
                consumptions.add(consumption);
            }
        }
    }

    private record ReviewEvaluation(@Nullable BarrierOutcome earlyOutcome, @Nullable ReviewState state) {
    }

    /**
     * Matches one realized-footprint path against an operator path with git pathspec glob semantics, case-sensitive:
     * a path without a glob character names a file or a directory (a path equal to it or below it matches, with or
     * without a trailing slash, and a slash-less name matches at any depth by segment); a pattern with a glob character
     * keeps the glob translation, and a slash-less glob matches the basename.
     *
     * @param path the realized-footprint path
     * @param glob the operator path
     * @return whether the path matches
     */
    static boolean matchesGitPathspecGlob(String path, String glob) {
        if (!hasGlobCharacter(glob)) {
            return matchesLiteralPathspec(path, glob);
        }
        var text = glob.indexOf('/') < 0 ? path.substring(path.lastIndexOf('/') + 1) : path;
        return compileOperatorGlob(glob).matcher(text).matches();
    }

    private static boolean hasGlobCharacter(String glob) {
        for (var index = 0; index < glob.length(); index++) {
            var character = glob.charAt(index);
            if (character == '*' || character == '?' || character == '[' || character == '\\') {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesLiteralPathspec(String path, String glob) {
        var literal = glob;
        while (literal.endsWith("/")) {
            literal = literal.substring(0, literal.length() - 1);
        }
        if (literal.isEmpty()) {
            return true;
        }
        if (literal.indexOf('/') < 0) {
            return path.equals(literal) || path.startsWith(literal + "/")
                    || path.contains("/" + literal + "/") || path.endsWith("/" + literal);
        }
        return path.equals(literal) || path.startsWith(literal + "/");
    }

    private static Pattern compileOperatorGlob(String glob) {
        var regex = new StringBuilder();
        var index = 0;
        while (index < glob.length()) {
            index = appendGlobToken(glob, index, regex);
        }
        return Pattern.compile(regex.toString());
    }

    private static int appendGlobToken(String glob, int index, StringBuilder regex) {
        var character = glob.charAt(index);
        return switch (character) {
            case '*' -> appendStar(glob, index, regex);
            case '?' -> {
                regex.append("[^/]");
                yield index + 1;
            }
            case '\\' -> appendEscape(glob, index, regex);
            case '[' -> appendBracket(glob, index, regex);
            default -> {
                regex.append(Pattern.quote(String.valueOf(character)));
                yield index + 1;
            }
        };
    }

    private static int appendStar(String glob, int index, StringBuilder regex) {
        var runStart = index;
        while (index < glob.length() && glob.charAt(index) == '*') {
            index++;
        }
        var runLength = index - runStart;
        var segmentStart = runStart == 0 || glob.charAt(runStart - 1) == '/';
        if (runLength >= 2 && segmentStart) {
            if (index == glob.length()) {
                regex.append(".*");
                return index;
            }
            if (glob.charAt(index) == '/') {
                regex.append("(?:[^/]+/)*");
                return index + 1;
            }
        }
        regex.append("[^/]*");
        return index;
    }

    private static int appendEscape(String glob, int index, StringBuilder regex) {
        if (index + 1 < glob.length()) {
            regex.append(Pattern.quote(String.valueOf(glob.charAt(index + 1))));
            return index + 2;
        }
        regex.append("\\\\");
        return index + 1;
    }

    private static int appendBracket(String glob, int index, StringBuilder regex) {
        var close = globBracketClose(glob, index);
        regex.append(translateGlobBracket(glob, index, close));
        return close + 1;
    }

    private static int globBracketClose(String glob, int index) {
        var at = index + 1;
        if (at < glob.length() && (glob.charAt(at) == '!' || glob.charAt(at) == '^')) {
            at++;
        }
        if (at < glob.length() && glob.charAt(at) == ']') {
            at++;
        }
        var close = glob.indexOf(']', at);
        if (close < 0) {
            throw new IllegalArgumentException("unclosed character class in operator-path glob: " + glob);
        }
        return close;
    }

    private static String translateGlobBracket(String glob, int start, int close) {
        var out = new StringBuilder("(?!/)[");
        var at = start + 1;
        if (at < close && (glob.charAt(at) == '!' || glob.charAt(at) == '^')) {
            out.append('^');
            at++;
        }
        if (at < close && glob.charAt(at) == ']') {
            out.append("\\]");
            at++;
        }
        while (at < close) {
            at = appendBracketCharacter(glob, at, close, out);
        }
        out.append(']');
        return out.toString();
    }

    private static int appendBracketCharacter(String glob, int at, int close, StringBuilder out) {
        var character = glob.charAt(at);
        if (character == '\\' && at + 1 < close) {
            var escaped = glob.charAt(at + 1);
            if (escaped == '\\' || escaped == ']' || escaped == '[' || escaped == '^' || escaped == '-') {
                out.append('\\').append(escaped);
            } else {
                out.append(escaped);
            }
            return at + 2;
        }
        if (character == '\\' || character == '[' || character == ']' || character == '^') {
            out.append('\\').append(character);
        } else {
            out.append(character);
        }
        return at + 1;
    }
}
