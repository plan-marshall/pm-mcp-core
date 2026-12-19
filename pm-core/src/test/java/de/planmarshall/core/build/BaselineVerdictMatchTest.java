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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.build.BaselineVerdict.BaselineDebt;
import de.planmarshall.core.build.BaselineVerdictEngine.BaselineInput;
import de.planmarshall.core.build.BaselineVerdictEngine.CoverageFailure;

/**
 * The occurrence-counted baseline match (Job Runtime § Gate Honesty Verification, item 4; landing defect L3-1): one
 * fingerprint belongs to the base as often as the base holds it, a plan occurrence more severe than the base's
 * remaining one is plan-caused, and the fail-closed verdict reports no debt while it attributes every coverage failure
 * to the plan.
 * <p>
 * The message texts are the contract: the same text on both sides is one failure, so the fixture pins one spelling and
 * varies only the line and the severity, which take no part in the fingerprint.
 *
 * @since 0.1
 */
@EnableGeneratorController
@DisplayName("The baseline match")
class BaselineVerdictMatchTest {

    private static final String MESSAGE = "cannot find symbol: class Bar";

    private static final String OTHER_MESSAGE = "cannot find symbol: class Baz";

    private static final String FILE = "src/main/java/com/example/Foo.java";

    private static Diagnostic diagnostic(String message, int line, Severity severity) {
        return Diagnostic.builder().file(FILE).line(line).message(message)
                .category(Category.COMPILATION_ERROR).severity(severity).build();
    }

    @Test
    @DisplayName("a repeated fingerprint is the base's once and plan-caused after that")
    void repeatsAreConsumedOnce() {
        var base = diagnostic(MESSAGE, 12, Severity.WARNING);
        var first = diagnostic(MESSAGE, 40, Severity.WARNING);
        var second = diagnostic(MESSAGE, 77, Severity.WARNING);
        var worse = diagnostic(MESSAGE, 90, Severity.ERROR);

        var verdict = BaselineVerdictEngine.evaluate(
                new BaselineInput(List.of(first, second, worse), List.of(base), List.of()));

        assertAll("the occurrence match",
                () -> assertEquals(List.of(first), verdict.baseline(), "one occurrence is the base's"),
                () -> assertEquals(List.of(second, worse), verdict.planCaused(), "the repeats are plan-caused"),
                () -> assertFalse(verdict.failClosed(), "the base result was usable"));
    }

    @Test
    @DisplayName("a worse severity than the base's occurrence is plan-caused")
    void worseSeverityIsPlanCaused() {
        var base = diagnostic(MESSAGE, 12, Severity.WARNING);
        var escalated = diagnostic(MESSAGE, 12, Severity.ERROR);

        var verdict = BaselineVerdictEngine.evaluate(
                new BaselineInput(List.of(escalated), List.of(base), List.of()));

        assertAll("the escalated severity",
                () -> assertTrue(verdict.baseline().isEmpty(), "nothing is attributed to the base"),
                () -> assertEquals(List.of(escalated), verdict.planCaused(), "a worse severity is plan-caused"));
    }

    @Test
    @DisplayName("a milder severity than the base's occurrence is still the base's")
    void milderSeverityIsTheBase() {
        var base = diagnostic(MESSAGE, 12, Severity.ERROR);
        var milder = diagnostic(MESSAGE, 40, Severity.WARNING);

        var verdict = BaselineVerdictEngine.evaluate(
                new BaselineInput(List.of(milder), List.of(base), List.of()));

        assertEquals(List.of(milder), verdict.baseline(), "a milder severity is still the base's");
    }

    @Test
    @DisplayName("the severity order the match reads as its floor is ERROR before WARNING")
    void severityOrderIsMostSevereFirst() {
        assertTrue(Severity.ERROR.compareTo(Severity.WARNING) < 0, "ERROR is the more severe severity");
    }

    @Test
    @DisplayName("the mixed case names its baseline and its plan-caused diagnostic")
    void mixedCaseNamesBothSides() {
        var shared = diagnostic(MESSAGE, 12, Severity.ERROR);
        var shift = diagnostic(MESSAGE, 31, Severity.ERROR);
        var fresh = diagnostic(OTHER_MESSAGE, 12, Severity.ERROR);

        var verdict = BaselineVerdictEngine.evaluate(
                new BaselineInput(List.of(shift, fresh), List.of(shared), List.of()));

        assertAll("the mixed verdict",
                () -> assertEquals(List.of(shift), verdict.baseline(), "the shifted line is the base's"),
                () -> assertEquals(List.of(fresh), verdict.planCaused(), "the other message is the plan's"));
    }

    @Test
    @DisplayName("the facts name the counts the verdict reports")
    void factsNameTheCounts() {
        var shared = diagnostic(MESSAGE, 12, Severity.ERROR);
        var fresh = diagnostic(OTHER_MESSAGE, 31, Severity.ERROR);

        var verdict = BaselineVerdictEngine.evaluate(new BaselineInput(List.of(shared, fresh), List.of(shared),
                List.of(new CoverageFailure("pm-core", true))));
        var fact = verdict.facts().getFirst();

        assertAll("the facts of the verdict",
                () -> assertTrue(fact.contains("1 of 2 plan diagnostics"), "the fact pairs the baseline count"),
                () -> assertTrue(fact.contains("coverage failures attributed to the plan: 1"),
                        "the fact states the attributed coverage"));
    }

    @Test
    @DisplayName("the most severe plan diagnostic consumes the base's occurrence")
    void mostSeverePlanDiagnosticConsumesTheBase() {
        var warningLine = Generators.integers(1, 1_000).next();
        var errorLine = warningLine + Generators.integers(1, 1_000).next();
        var baseLine = Generators.integers(1, 1_000).next();
        var warning = diagnostic(MESSAGE, warningLine, Severity.WARNING);
        var error = diagnostic(MESSAGE, errorLine, Severity.ERROR);
        var base = diagnostic(MESSAGE, baseLine, Severity.ERROR);

        var verdict = BaselineVerdictEngine.evaluate(
                new BaselineInput(List.of(warning, error), List.of(base), List.of()));

        assertAll("the severity-first match",
                () -> assertEquals(List.of(error), verdict.baseline(), "the ERROR is the base's occurrence"),
                () -> assertEquals(List.of(warning), verdict.planCaused(), "the WARNING is plan-caused"));
    }

    @Test
    @DisplayName("an unobtainable base attributes diagnostics to the plan and keeps unchanged coverage as debt")
    void unobtainableBaseAttributesEverything() {
        var plan = diagnostic(MESSAGE, 12, Severity.ERROR);
        var changed = new CoverageFailure("pm-core", true);
        var unchanged = new CoverageFailure("pm-other", false);

        var verdict = BaselineVerdictEngine.evaluate(
                new BaselineInput(List.of(plan), null, List.of(changed, unchanged)));

        assertAll("the fail-closed verdict",
                () -> assertTrue(verdict.failClosed(), "the verdict is fail-closed"),
                () -> assertTrue(verdict.baseline().isEmpty(), "the base holds nothing"),
                () -> assertEquals(List.of(plan), verdict.planCaused(), "the diagnostic is the plan's"),
                () -> assertEquals(List.of(changed), verdict.planCausedCoverageFailures(),
                        "changed coverage stays the plan's"),
                () -> assertEquals(List.of("pm-other"),
                        verdict.baselineDebt().stream().map(BaselineDebt::module).toList(),
                        "unchanged coverage is baseline debt"),
                () -> assertTrue(verdict.facts().getFirst().contains("coverage failures attributed to the plan: 1"),
                        "the coverage fact counts only the plan-caused failure"));
    }
}
