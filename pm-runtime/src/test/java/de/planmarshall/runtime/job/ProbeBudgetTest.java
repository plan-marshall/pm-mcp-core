/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.store.JobRecord.BudgetDerivation;

/**
 * The fixed probe budgets (Job Runtime Developer Guide § Probe Jobs): a compiled constant per kind of probe, recorded
 * with the derivation {@code floor_default} and never learned or escalated.
 * <p>
 * Every datum here is a contract literal: the budget keys and the seconds are the values the guide names, so the test
 * holds no generated data.
 */
@DisplayName("Probe budgets")
class ProbeBudgetTest {

    /** The budget key and seconds per kind of probe, as the guide names them. */
    static Stream<Arguments> kinds() {
        return Stream.of(
                Arguments.of(ProbeCandidate.Kind.VERSION, "probe:version", 15L),
                Arguments.of(ProbeCandidate.Kind.MODELS, "probe:models", 30L),
                Arguments.of(ProbeCandidate.Kind.LOGIN, "probe:login", 120L),
                Arguments.of(ProbeCandidate.Kind.SCRIPT, "probe:script", 600L));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("kinds")
    @DisplayName("is fixed per kind of probe, at the value the guide names")
    void fixed(ProbeCandidate.Kind kind, String key, long seconds) {
        var budget = ProbeBudget.of(kind);

        assertAll(
                () -> assertEquals(key, budget.key(), "the budget key is the guide's key"),
                () -> assertEquals(seconds, budget.seconds(), "the budget is the guide's seconds"),
                () -> assertEquals(BudgetDerivation.Kind.FLOOR_DEFAULT, budget.derivation().kind(),
                        "the budget is recorded as floor_default"),
                () -> assertNull(budget.derivation().observations(), "a fixed budget has no observations"));
    }

    @Test
    @DisplayName("the four compiled constants are the guide's values")
    void constants() {
        assertAll(
                () -> assertEquals(15, ProbeBudget.VERSION_SECONDS, "a version probe has 15 seconds"),
                () -> assertEquals(30, ProbeBudget.MODELS_SECONDS, "a models probe has 30 seconds"),
                () -> assertEquals(120, ProbeBudget.LOGIN_SECONDS, "a login probe has 120 seconds"),
                () -> assertEquals(600, ProbeBudget.SCRIPT_SECONDS, "a script probe has 600 seconds"));
    }

    @Test
    @DisplayName("a test lowers one kind's budget and the clear restores the compiled value")
    void theTestSeamLowersAndRestores() {
        ProbeBudget.override(ProbeCandidate.Kind.LOGIN, 1L);

        var lowered = ProbeBudget.of(ProbeCandidate.Kind.LOGIN);
        var otherKind = ProbeBudget.of(ProbeCandidate.Kind.MODELS);
        ProbeBudget.clearOverrides();
        var restored = ProbeBudget.of(ProbeCandidate.Kind.LOGIN);

        assertAll(
                () -> assertEquals(1L, lowered.seconds(), "the seam lowers the overridden kind"),
                () -> assertEquals(ProbeBudget.MODELS_SECONDS, otherKind.seconds(),
                        "the seam leaves the other kinds alone"),
                () -> assertEquals(ProbeBudget.LOGIN_SECONDS, restored.seconds(),
                        "the clear restores the compiled budget"));
    }

    @Test
    @DisplayName("the seam refuses to raise a budget above the compiled value")
    void theTestSeamNeverEscalates() {
        var above = ProbeBudget.LOGIN_SECONDS + 1;

        var refusal = assertThrows(IllegalArgumentException.class,
                () -> ProbeBudget.override(ProbeCandidate.Kind.LOGIN, above), "an escalation is refused");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("only lowers"),
                        "the refusal names the lowering rule"),
                () -> assertEquals(ProbeBudget.LOGIN_SECONDS, ProbeBudget.of(ProbeCandidate.Kind.LOGIN).seconds(),
                        "the compiled budget stays in force"));
    }

    @Test
    @DisplayName("the seam refuses a non-positive budget")
    void theTestSeamRefusesZero() {
        assertThrows(IllegalArgumentException.class, () -> ProbeBudget.override(ProbeCandidate.Kind.LOGIN, 0L),
                "a non-positive override is refused");
    }
}
