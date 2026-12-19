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
import java.util.Set;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The pure baseline-verdict engine of the gate (Job Runtime § Gate Honesty Verification, item 4).
 * <p>
 * A red gate is checked for failures already present on the base before any routing. Diagnostics are compared by their
 * {@link FailureFingerprint}, so a failure that only changed around a volatile detail is still the base's, and by
 * occurrence: one fingerprint belongs to the base as often as the base holds it, so a repeat beyond the base's
 * occurrences is plan-caused. A plan diagnostic is baseline only on a base occurrence at least as severe as it is, so a
 * severity the base does not show is plan-caused while the line, which shifts, is no part of the match. A coverage
 * failure in a module whose main sources the plan did not change is baseline debt, one non-blocking finding per module;
 * every other one is plan-caused.
 * <p>
 * The engine is fail-closed: a base run or result that could not be obtained or parsed is no evidence of a passing base,
 * so every diagnostic and every coverage failure of a module whose main sources the plan changed is attributed to the
 * plan and the verdict's facts say so. A coverage failure in a module whose main sources the plan did not change needs
 * no base evidence and is accepted as baseline debt even in that fail-closed state. It is pure — the plan's diagnostics, the base's diagnostics and the coverage failures are supplied by the
 * caller, so nothing here reads a store, a worktree or a process.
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
            var planCausedCoverage = planCausedCoverageFailures(input.coverageFailures());
            var debt = baselineDebt(input.coverageFailures());
            return BaselineVerdict.builder()
                    .baseline(List.of())
                    .planCaused(input.planDiagnostics())
                    .baselineDebt(debt)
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
                        + " plan diagnostics are present on the base by fingerprint; coverage failures attributed to the "
                        + "plan: " + planCausedCoverage.size()))
                .build();
    }

    /**
     * Decides, for every plan diagnostic, whether an unused base occurrence of its fingerprint can carry it.
     * <p>
     * The comparison is by {@link FailureFingerprint} — so the line is no part of it, because lines shift — and by
     * occurrence: a fingerprint belongs to the base as often as the base holds it, so a repeated plan failure beyond the
     * base's occurrences is plan-caused. Severity is a floor, not part of the identity: a plan diagnostic is baseline
     * only on a base occurrence at least as severe as it is, so a failure the base showed as a warning and the plan
     * shows as an error is plan-caused, while a milder repeat is still the base's.
     * <p>
     * The plan's diagnostics are matched most severe first, each to the most severe unused occurrence of at least its
     * severity, so a severe occurrence is never spent on a milder repeat while a severe one is left without. The severity
     * order the floor reads is the enum's declaration order, most severe first ({@link Severity#ERROR} before
     * {@link Severity#WARNING}), which {@code BaselineVerdictMatchTest} pins.
     *
     * @param planDiagnostics the plan run's located diagnostics
     * @param baseDiagnostics the base run's diagnostics
     * @return one flag per plan diagnostic, in plan order
     */
    private static boolean[] occurrencesOnTheBase(List<Diagnostic> planDiagnostics,
            List<Diagnostic> baseDiagnostics) {
        var remaining = new LinkedHashMap<String, EnumMap<Severity, Integer>>();
        for (Diagnostic diagnostic : baseDiagnostics) {
            remaining.computeIfAbsent(FailureFingerprint.of(diagnostic), _ -> new EnumMap<>(Severity.class))
                    .merge(diagnostic.severity(), 1, Integer::sum);
        }
        var order = new ArrayList<Integer>();
        for (int index = 0; index < planDiagnostics.size(); index++) {
            order.add(index);
        }
        order.sort(Comparator.comparing(index -> planDiagnostics.get(index).severity()));
        var matched = new boolean[planDiagnostics.size()];
        for (int index : order) {
            Diagnostic diagnostic = planDiagnostics.get(index);
            matched[index] = consume(remaining.get(FailureFingerprint.of(diagnostic)), diagnostic.severity());
        }
        return matched;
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
