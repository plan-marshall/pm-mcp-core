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
import lombok.Builder;

/**
 * The separation of a plan's diagnostics into baseline failures and plan-caused ones (Job Runtime § Gate Honesty
 * Verification, item 4).
 * <p>
 * A diagnostic present on the base with the same {@link FailureFingerprint fingerprint} is {@link #baseline baseline}
 * and never becomes a plan finding; the rest is {@link #planCaused plan-caused} and goes to the build or CI remediation
 * policy. A fingerprint belongs to the base as often as the base holds it: a plan diagnostic is baseline only while an
 * unused base occurrence of its fingerprint is at least as severe as it is, so a repeat beyond the base's occurrences
 * and a severity the base does not show are plan-caused. When the base run or its result could not be obtained or
 * parsed, {@link #failClosed} is {@code true}, every diagnostic and every coverage failure is plan-caused, no debt is
 * reported and {@link #facts} says so — the fail-closed direction, never a silent pass.
 * <p>
 * A coverage failure in a module whose main sources the plan did not change is {@link #baselineDebt baseline debt}: one
 * non-blocking finding of severity {@code info} per module, never fanned out into build-error or Q-Gate findings. Every
 * other coverage failure of the plan run — and, when the base could not be used, every one of them — is
 * {@link #planCausedCoverageFailures plan-caused}, so no coverage failure is dropped: the caller reports it like any
 * other plan-caused failure.
 *
 * @param baseline                   the diagnostics present on both sides, in plan order
 * @param planCaused                 the diagnostics not present on the base, in plan order
 * @param baselineDebt               the coverage debt of unchanged modules, one entry per module
 * @param planCausedCoverageFailures the coverage failures attributed to the plan: those of the modules whose main
 *                                   sources it changed, or every one when the base could not be used
 * @param failClosed                 whether the base could not be used, so every diagnostic is plan-caused
 * @param facts                      the statements the gate's facts carry about the verdict
 * @since 0.1
 */
@Builder
public record BaselineVerdict(List<Diagnostic> baseline, List<Diagnostic> planCaused, List<BaselineDebt> baselineDebt,
List<BaselineVerdictEngine.CoverageFailure> planCausedCoverageFailures, boolean failClosed, List<String> facts) {

    /**
     * Validates the verdict and freezes its collections.
     *
     * @throws IllegalArgumentException if a fact is blank
     */
    public BaselineVerdict {
        baseline = List.copyOf(baseline);
        planCaused = List.copyOf(planCaused);
        baselineDebt = List.copyOf(baselineDebt);
        planCausedCoverageFailures = List.copyOf(planCausedCoverageFailures);
        facts = List.copyOf(facts);
        for (String fact : facts) {
            if (fact.isBlank()) {
                throw new IllegalArgumentException("a baseline fact must not be blank");
            }
        }
    }

    /**
     * One non-blocking coverage-debt finding of a module the plan did not change.
     *
     * @param module  the module whose coverage failed
     * @param message the finding's message, of severity {@code info}
     * @since 0.1
     */
    public record BaselineDebt(String module, String message) {

        /**
         * Validates the finding.
         *
         * @throws IllegalArgumentException if the module or the message is blank
         */
        public BaselineDebt {
            if (module.isBlank() || message.isBlank()) {
                throw new IllegalArgumentException("a baseline debt names its module and its message");
            }
        }
    }
}
