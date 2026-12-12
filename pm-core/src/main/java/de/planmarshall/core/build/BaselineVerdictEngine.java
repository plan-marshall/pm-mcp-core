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
 * {@link FailureFingerprint}, so a failure that only changed around a volatile detail is still the base's. A coverage
 * failure in a module whose main sources the plan did not change is baseline debt, one non-blocking finding per module.
 * <p>
 * The engine is fail-closed: a base run or result that could not be obtained or parsed is no evidence of a passing base,
 * so every diagnostic is attributed to the plan and the verdict's facts say so. It is pure — the plan's diagnostics, the
 * base's diagnostics and the coverage failures are supplied by the caller, so nothing here reads a store, a worktree or
 * a process.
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
     * Separates the plan's diagnostics into baseline and plan-caused ones and records the baseline debt.
     *
     * @param input the comparison's inputs
     * @return the verdict
     */
    public static BaselineVerdict evaluate(BaselineInput input) {
        if (input.baseDiagnostics() == null) {
            return BaselineVerdict.builder()
                    .baseline(List.of())
                    .planCaused(input.planDiagnostics())
                    .baselineDebt(baselineDebt(input.coverageFailures()))
                    .failClosed(true)
                    .facts(List.of("the base run or result could not be obtained or parsed; every diagnostic is "
                            + "attributed to the plan"))
                    .build();
        }
        Set<String> baseFingerprints = new LinkedHashSet<>();
        for (Diagnostic diagnostic : input.baseDiagnostics()) {
            baseFingerprints.add(FailureFingerprint.of(diagnostic));
        }
        var baseline = new ArrayList<Diagnostic>();
        var planCaused = new ArrayList<Diagnostic>();
        for (Diagnostic diagnostic : input.planDiagnostics()) {
            if (baseFingerprints.contains(FailureFingerprint.of(diagnostic))) {
                baseline.add(diagnostic);
            } else {
                planCaused.add(diagnostic);
            }
        }
        return BaselineVerdict.builder()
                .baseline(baseline)
                .planCaused(planCaused)
                .baselineDebt(baselineDebt(input.coverageFailures()))
                .failClosed(false)
                .facts(List.of(baseline.size() + " of " + input.planDiagnostics().size()
                        + " plan diagnostics are present on the base by fingerprint"))
                .build();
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
