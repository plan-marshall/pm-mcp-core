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
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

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
    @DisplayName("an unobtainable base attributes diagnostics to the plan, reports no debt and attributes every coverage failure to it")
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
                () -> assertEquals(List.of(changed, unchanged), verdict.planCausedCoverageFailures(),
                        "every coverage failure is the plan's"),
                () -> assertTrue(verdict.baselineDebt().isEmpty(), "no baseline debt is reported"),
                () -> assertTrue(verdict.facts().getFirst().contains("coverage failures attributed to the plan: 2"),
                        "the coverage fact counts every attributed failure"));
    }

    /**
     * The match of a test-count summary (Job Runtime § Gate Honesty Verification, item 4): by its failing count and
     * not by its totals. The summary lines are the contract, the output formats of Maven and Gradle; the totals are
     * generated.
     */
    @Nested
    @DisplayName("a test-count summary")
    class TestCountSummary {

        private static Diagnostic summary(String message, Severity severity) {
            return new Diagnostic(null, null, null, message, Category.TEST_FAILURE, severity, null);
        }

        private static Diagnostic maven(int run, int failures, int errors) {
            return summary("Tests run: " + run + ", Failures: " + failures + ", Errors: " + errors + ", Skipped: 0",
                    Severity.ERROR);
        }

        private static Diagnostic mavenOfClass(String testClass, String time, String marker) {
            return summary("Tests run: 4, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: " + time + " s <<< "
                    + marker + "! -- in " + testClass, Severity.ERROR);
        }

        private static BaselineVerdict verdict(List<Diagnostic> plan, List<Diagnostic> base) {
            return BaselineVerdictEngine.evaluate(new BaselineInput(plan, base, List.of()));
        }

        @Test
        @DisplayName("with the base's failing count and other totals is the base's")
        void sameFailingCountWithOtherTotalsIsTheBase() {
            var total = Generators.integers(10, 500).next();
            var failing = Generators.integers(1, 5).next();
            var base = maven(total, failing, 0);
            var plan = maven(total + Generators.integers(1, 40).next(), failing, 0);

            var verdict = verdict(List.of(plan), List.of(base));

            assertAll("the summary of a second run",
                    () -> assertEquals(List.of(plan), verdict.baseline(), "the same failing count is the base's"),
                    () -> assertEquals(List.of(), verdict.planCaused(), "other totals make nothing plan-caused"));
        }

        @Test
        @DisplayName("with fewer failing tests than the base's is the base's, errors and failures counted together")
        void lowerFailingCountIsTheBase() {
            var base = maven(20, 2, 2);
            var plan = maven(20, 3, 0);
            var gradleBase = summary("9 tests completed, 4 failed", Severity.ERROR);
            var gradlePlan = summary("9 tests completed, 1 failed, 2 skipped", Severity.ERROR);

            var verdict = verdict(List.of(plan, gradlePlan), List.of(base, gradleBase));

            assertEquals(List.of(plan, gradlePlan), verdict.baseline(), "a lower failing count is the base's");
        }

        @Test
        @DisplayName("with more failing tests than the base's is plan-caused")
        void higherFailingCountIsPlanCaused() {
            var failing = Generators.integers(1, 5).next();
            var base = maven(20, failing, 0);
            var plan = maven(20, failing, 1);
            var gradleBase = summary("9 tests completed, " + failing + " failed", Severity.ERROR);
            var gradlePlan = summary("9 tests completed, " + (failing + 1) + " failed", Severity.ERROR);

            var verdict = verdict(List.of(plan, gradlePlan), List.of(base, gradleBase));

            assertAll("the summary with one more failing test",
                    () -> assertEquals(List.of(plan, gradlePlan), verdict.planCaused(),
                            "a higher failing count is plan-caused"),
                    () -> assertEquals(List.of(), verdict.baseline(), "no summary is the base's"));
        }

        @Test
        @DisplayName("with no counterpart on the base is plan-caused, also beside a summary of another shape")
        void summaryWithoutCounterpartIsPlanCaused() {
            var plan = maven(8, 1, 0);
            var ofClass = mavenOfClass("probe.b.BTest", "0.031", "FAILURE");
            var gradle = summary("8 tests completed, 1 failed", Severity.ERROR);

            assertAll("the summaries without a counterpart",
                    () -> assertEquals(List.of(plan), verdict(List.of(plan), List.of()).planCaused(),
                            "an empty base holds no counterpart"),
                    () -> assertEquals(List.of(plan), verdict(List.of(plan), List.of(ofClass)).planCaused(),
                            "the line of a class is no total"),
                    () -> assertEquals(List.of(plan), verdict(List.of(plan), List.of(gradle)).planCaused(),
                            "a Gradle summary is no Maven total"),
                    () -> assertEquals(List.of(gradle), verdict(List.of(gradle), List.of(plan)).planCaused(),
                            "a Maven total is no Gradle summary"));
        }

        @Test
        @DisplayName("of a test class is the base's for that class and that result marker alone")
        void classLineMatchesItsClassAndMarker() {
            var base = mavenOfClass("probe.b.BTest", "0.031", "FAILURE");
            var later = mavenOfClass("probe.b.BTest", "0." + Generators.integers(100, 999).next(), "FAILURE");
            var otherClass = mavenOfClass("probe.b.CTest", "0.031", "FAILURE");
            var otherMarker = mavenOfClass("probe.b.BTest", "0.031", "ERROR");

            assertAll("the count line of a test class",
                    () -> assertEquals(List.of(later), verdict(List.of(later), List.of(base)).baseline(),
                            "another run time is the same class line"),
                    () -> assertEquals(List.of(otherClass), verdict(List.of(otherClass), List.of(base)).planCaused(),
                            "another class is plan-caused"),
                    () -> assertEquals(List.of(otherMarker), verdict(List.of(otherMarker), List.of(base)).planCaused(),
                            "another result marker is plan-caused"));
        }

        @Test
        @DisplayName("of the base carries one plan summary: a repeated one is plan-caused")
        void baseSummaryIsConsumedOnce() {
            var base = maven(20, 2, 0);
            var first = maven(21, 2, 0);
            var second = maven(22, 1, 0);

            var verdict = verdict(List.of(first, second), List.of(base));

            assertAll("the repeated summary",
                    () -> assertEquals(List.of(first), verdict.baseline(), "the highest failing count is matched"),
                    () -> assertEquals(List.of(second), verdict.planCaused(), "the base summary is used once"));
        }

        @Test
        @DisplayName("takes the base summary with the lowest sufficient failing count, the highest plan count first")
        void lowestSufficientBaseSummaryIsTaken() {
            var small = maven(10, 1, 0);
            var large = maven(10, 3, 0);
            var planSmall = maven(11, 1, 0);
            var planLarge = maven(11, 3, 0);
            var planMiddle = maven(11, 2, 0);

            assertAll("two summaries on each side",
                    () -> assertEquals(List.of(),
                            verdict(List.of(planSmall, planLarge), List.of(large, small)).planCaused(),
                            "each plan summary finds its base summary"),
                    () -> assertEquals(List.of(planMiddle),
                            verdict(List.of(planMiddle, planMiddle), List.of(large, small)).planCaused(),
                            "one of two middle counts is not covered"));
        }

        @Test
        @DisplayName("is carried by a base summary at least as severe as it is")
        void severityIsAFloorForASummary() {
            var baseWarning = summary("Tests run: 5, Failures: 0, Errors: 0, Skipped: 1", Severity.WARNING);
            var planError = summary("Tests run: 5, Failures: 0, Errors: 0, Skipped: 1", Severity.ERROR);

            assertAll("the severity floor of a summary",
                    () -> assertEquals(List.of(planError),
                            verdict(List.of(planError), List.of(baseWarning)).planCaused(),
                            "a worse severity is plan-caused"),
                    () -> assertEquals(List.of(baseWarning),
                            verdict(List.of(baseWarning), List.of(planError)).baseline(),
                            "a milder summary is the base's"));
        }

        @Test
        @DisplayName("whose counts cannot be read is matched by its fingerprint")
        void unreadableSummaryIsMatchedByFingerprint() {
            // Contract: a line that starts as Maven's summary and holds no readable counts.
            var unreadable = summary("Tests run: many", Severity.ERROR);
            var other = summary("Tests run: some", Severity.ERROR);

            assertAll("the summary without readable counts",
                    () -> assertEquals(List.of(unreadable),
                            verdict(List.of(unreadable), List.of(unreadable)).baseline(),
                            "the same text is the base's"),
                    () -> assertEquals(List.of(other), verdict(List.of(other), List.of(unreadable)).planCaused(),
                            "another text is plan-caused"));
        }
    }
}
