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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The pure baseline-verdict engine of the gate (Job Runtime § Gate Honesty Verification, item 4).
 * <p>
 * A red gate is checked for failures already present on the base before any routing. Diagnostics are compared by their
 * {@link FailureFingerprint}, so a failure whose line was only wrapped another way or printed with another run time is
 * still the base's, and by occurrence: one fingerprint belongs to the base as often as the base holds it, so a repeat beyond the base's
 * occurrences is plan-caused. A plan diagnostic is baseline only on a base occurrence at least as severe as it is, so a
 * severity the base does not show is plan-caused while the line, which shifts, is no part of the match. The fingerprint
 * leaves out the run time of the lines a build tool prints itself ({@link BuildToolLines}), so the same failing test of
 * a second run is the base's. A test-count summary whose counts can be read ({@link TestCountSummaries#counts}) is
 * compared by its failing count and not by its fingerprint: it is baseline on an unused summary of the base that is the
 * same line but for its counts and its run time and whose failing count is not below its own, so a run with more
 * passing tests, or with fewer failing ones, makes no summary plan-caused, while one with more failing tests, or one
 * the base has no counterpart for, stays plan-caused. A coverage failure in a module whose main sources the plan did
 * not change is baseline debt, one non-blocking finding per module; every other one is plan-caused.
 * <p>
 * The engine is fail-closed: a base run or result that could not be obtained or parsed is no evidence of a passing base,
 * so every diagnostic and every coverage failure is attributed to the plan, no baseline debt is reported and the
 * verdict's facts say so. A coverage failure in a module whose main sources the plan did not change is baseline debt
 * only when the base is usable. It is pure — the plan's diagnostics, the base's diagnostics and the coverage failures
 * are supplied by the caller, so nothing here reads a store, a worktree or a process.
 *
 * @since 0.1
 */
@UtilityClass
public class BaselineVerdictEngine {

    /**
     * A coverage threshold failure of one module.
     *
     * @param module             the module whose coverage threshold failed
     * @param mainSourcesChanged whether the plan changed the module's main sources
     * @since 0.1
     */
    public record CoverageFailure(String module, boolean mainSourcesChanged) {

        /**
         * Validates the failure.
         *
         * @throws IllegalArgumentException if the module is blank
         */
        public CoverageFailure {
            if (module.isBlank()) {
                throw new IllegalArgumentException("a coverage failure names its module");
            }
        }
    }

    /**
     * The inputs of one baseline comparison.
     * <p>
     * A coverage threshold failure is part of {@code coverageFailures} and is NOT also handed in {@code planDiagnostics}:
     * the diagnostic list carries the build's located diagnostics, so one coverage shortfall is either plan-caused or
     * baseline debt, never both. The caller owns that separation because only it knows which diagnostic belongs to a
     * coverage failure.
     *
     * @param planDiagnostics  the plan run's located diagnostics, without its coverage threshold failures
     * @param baseDiagnostics  the base run's diagnostics, or {@code null} when the base run or result could not be
     *                         obtained or parsed
     * @param coverageFailures the coverage threshold failures of the plan run
     * @since 0.1
     */
    @Builder
    public record BaselineInput(List<Diagnostic> planDiagnostics, @Nullable List<Diagnostic> baseDiagnostics,
    List<CoverageFailure> coverageFailures) {

        /**
         * Validates the input and freezes its lists.
         *
         * @throws IllegalArgumentException if a listed diagnostic or failure is null
         */
        public BaselineInput {
            planDiagnostics = List.copyOf(planDiagnostics);
            coverageFailures = List.copyOf(coverageFailures);
            if (baseDiagnostics != null) {
                baseDiagnostics = List.copyOf(baseDiagnostics);
            }
        }
    }

    /**
     * Separates the plan's diagnostics into baseline and plan-caused ones and records the plan-caused coverage failures
     * and the baseline debt.
     *
     * @param input the comparison's inputs
     * @return the verdict
     */
    public static BaselineVerdict evaluate(BaselineInput input) {
        if (input.baseDiagnostics() == null) {
            var planCausedCoverage = List.copyOf(input.coverageFailures());
            return BaselineVerdict.builder()
                    .baseline(List.of())
                    .planCaused(input.planDiagnostics())
                    .baselineDebt(List.of())
                    .planCausedCoverageFailures(planCausedCoverage)
                    .failClosed(true)
                    .facts(List.of("the base run or result could not be obtained or parsed; diagnostics attributed to the "
                            + "plan: " + input.planDiagnostics().size() + "; coverage failures attributed to the plan: "
                            + planCausedCoverage.size()))
                    .build();
        }
        boolean[] onTheBase = occurrencesOnTheBase(input.planDiagnostics(), input.baseDiagnostics());
        var baseline = new ArrayList<Diagnostic>();
        var planCaused = new ArrayList<Diagnostic>();
        for (int index = 0; index < input.planDiagnostics().size(); index++) {
            Diagnostic diagnostic = input.planDiagnostics().get(index);
            (onTheBase[index] ? baseline : planCaused).add(diagnostic);
        }
        var planCausedCoverage = planCausedCoverageFailures(input.coverageFailures());
        return BaselineVerdict.builder()
                .baseline(baseline)
                .planCaused(planCaused)
                .baselineDebt(baselineDebt(input.coverageFailures()))
                .planCausedCoverageFailures(planCausedCoverage)
                .failClosed(false)
                .facts(List.of(baseline.size() + " of " + input.planDiagnostics().size()
                        + " plan diagnostics are present on the base by fingerprint, a test-count summary by its "
                        + "failing count; coverage failures attributed to the plan: " + planCausedCoverage.size()))
                .build();
    }

    /**
     * A test-count summary of the base that no plan summary has taken yet.
     *
     * @param severity the summary's severity
     * @param failing  its failing count
     */
    private record BaseSummary(Severity severity, long failing) {
    }

    /**
     * Decides, for every plan diagnostic, whether an unused base occurrence can carry it.
     * <p>
     * The comparison is by {@link FailureFingerprint} — so the line is no part of it, because lines shift — and by
     * occurrence: a fingerprint belongs to the base as often as the base holds it, so a repeated plan failure beyond the
     * base's occurrences is plan-caused. Severity is a floor, not part of the identity: a plan diagnostic is baseline
     * only on a base occurrence at least as severe as it is, so a failure the base showed as a warning and the plan
     * shows as an error is plan-caused, while a milder repeat is still the base's.
     * <p>
     * A test-count summary whose counts can be read is no part of the fingerprint comparison on either side. It is
     * carried by an unused base summary of its shape, under the same severity floor, whose failing count is not below
     * its own; among those the one with the lowest failing count is taken, so a summary with many failing tests on the
     * base is left for a plan summary that needs it.
     * <p>
     * The plan's diagnostics are matched most severe first, each to the most severe unused occurrence of at least its
     * severity, so a severe occurrence is never spent on a milder repeat while a severe one is left without; summaries
     * of one severity are matched with the highest failing count first. The severity order the floor reads is the
     * enum's declaration order, most severe first ({@link Severity#ERROR} before {@link Severity#WARNING}), which
     * {@code BaselineVerdictMatchTest} pins.
     *
     * @param planDiagnostics the plan run's located diagnostics
     * @param baseDiagnostics the base run's diagnostics
     * @return one flag per plan diagnostic, in plan order
     */
    private static boolean[] occurrencesOnTheBase(List<Diagnostic> planDiagnostics,
            List<Diagnostic> baseDiagnostics) {
        var remaining = new LinkedHashMap<String, EnumMap<Severity, Integer>>();
        var summaries = new LinkedHashMap<String, List<BaseSummary>>();
        for (Diagnostic diagnostic : baseDiagnostics) {
            TestCountSummaries.counts(diagnostic).ifPresentOrElse(
                    counts -> summaries.computeIfAbsent(counts.shape(), _ -> new ArrayList<>())
                            .add(new BaseSummary(diagnostic.severity(), counts.failing())),
                    () -> remaining.computeIfAbsent(FailureFingerprint.of(diagnostic),
                            _ -> new EnumMap<>(Severity.class)).merge(diagnostic.severity(), 1, Integer::sum));
        }
        List<Optional<TestCountSummaries.Counts>> planCounts =
                planDiagnostics.stream().map(TestCountSummaries::counts).toList();
        var order = new ArrayList<Integer>();
        for (int index = 0; index < planDiagnostics.size(); index++) {
            order.add(index);
        }
        order.sort(Comparator.<Integer, Severity>comparing(index -> planDiagnostics.get(index).severity())
                .thenComparing(index -> failingCount(planCounts.get(index)), Comparator.reverseOrder()));
        var matched = new boolean[planDiagnostics.size()];
        for (int index : order) {
            Diagnostic diagnostic = planDiagnostics.get(index);
            matched[index] = planCounts.get(index)
                    .map(counts -> consumeSummary(summaries, counts, diagnostic.severity()))
                    .orElseGet(() -> consume(remaining.get(FailureFingerprint.of(diagnostic)),
                            diagnostic.severity()));
        }
        return matched;
    }

    private static long failingCount(Optional<TestCountSummaries.Counts> counts) {
        return counts.map(TestCountSummaries.Counts::failing).orElse(0L);
    }

    /**
     * Takes the unused base summary of the plan summary's shape that can carry it: one at least as severe whose failing
     * count is not below the plan summary's, the one with the lowest such count.
     *
     * @param unused the base's unused summaries by shape
     * @param counts the plan summary's shape and failing count
     * @param floor  the plan summary's severity, the least severe base summary that can carry it
     * @return whether a base summary carried it
     */
    private static boolean consumeSummary(Map<String, List<BaseSummary>> unused, TestCountSummaries.Counts counts,
            Severity floor) {
        List<BaseSummary> candidates = unused.getOrDefault(counts.shape(), List.of());
        Optional<BaseSummary> carrier = candidates.stream()
                .filter(summary -> summary.severity().compareTo(floor) <= 0 && summary.failing() >= counts.failing())
                .min(Comparator.comparingLong(BaseSummary::failing));
        carrier.ifPresent(candidates::remove);
        return carrier.isPresent();
    }

    /**
     * Takes one unused occurrence of the plan diagnostic's severity or a more severe one, the most severe first.
     *
     * @param unused the fingerprint's unused occurrences by severity, or {@code null} where the base holds none
     * @param floor  the plan diagnostic's severity, the least severe occurrence that can carry it
     * @return whether an occurrence carried it
     */
    private static boolean consume(@Nullable EnumMap<Severity, Integer> unused, Severity floor) {
        if (unused == null) {
            return false;
        }
        for (Severity severity : Severity.values()) {
            if (severity.compareTo(floor) <= 0 && unused.getOrDefault(severity, 0) > 0) {
                unused.put(severity, unused.getOrDefault(severity, 0) - 1);
                return true;
            }
        }
        return false;
    }

    /**
     * The coverage failures attributed to the plan: those of the modules whose main sources it changed, so every
     * coverage failure is either plan-caused or debt and never both and never none.
     *
     * @param failures the plan run's coverage threshold failures
     * @return the plan-caused failures, in input order
     */
    static List<CoverageFailure> planCausedCoverageFailures(List<CoverageFailure> failures) {
        return failures.stream().filter(CoverageFailure::mainSourcesChanged).toList();
    }

    /**
     * The baseline debt of the coverage failures: one non-blocking finding per module whose main sources the plan did
     * not change, never fanned out and never twice for one module.
     *
     * @param failures the plan run's coverage threshold failures
     * @return the debt findings, one per unchanged module
     */
    public static List<BaselineVerdict.BaselineDebt> baselineDebt(List<CoverageFailure> failures) {
        Set<String> modules = new LinkedHashSet<>();
        for (CoverageFailure failure : failures) {
            if (!failure.mainSourcesChanged()) {
                modules.add(failure.module());
            }
        }
        var debt = new ArrayList<BaselineVerdict.BaselineDebt>();
        for (String module : modules) {
            debt.add(new BaselineVerdict.BaselineDebt(module,
                    "coverage failure in " + module + ", whose main sources the plan did not change"));
        }
        return List.copyOf(debt);
    }
}
