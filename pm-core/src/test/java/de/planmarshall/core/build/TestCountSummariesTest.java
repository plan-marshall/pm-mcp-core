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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The shared test-count summary contract: a file-less summary line of Maven, Gradle, npm or pytest is recognised across
 * the baseline verdict and the parser registry, while a located diagnostic or arbitrary error prose is never mistaken
 * for a summary. The literals are the build tools' contract output formats.
 */
@EnableGeneratorController
@DisplayName("Test-count summary contract")
class TestCountSummariesTest {

    private static Diagnostic unlocated(String message) {
        return new Diagnostic(null, null, null, message, Category.TEST_FAILURE, Severity.ERROR, null);
    }

    private static Diagnostic located(String message) {
        return new Diagnostic("src/App.java", 1, null, message, Category.TEST_FAILURE, Severity.ERROR, null);
    }

    @Test
    @DisplayName("each build family recognises its own summary contract")
    void eachFamilyRecognisesItsSummary() {
        assertAll("family summaries",
                () -> assertTrue(TestCountSummaries.isMavenSummary(
                                unlocated("Tests run: 5, Failures: 1, Errors: 0, Skipped: 0")),
                        "the Maven Tests run summary is recognised"),
                () -> assertTrue(TestCountSummaries.isGradleSummary(unlocated("5 tests completed, 2 failed")),
                        "the Gradle tests completed summary is recognised"),
                () -> assertTrue(TestCountSummaries.isNpmSummary(unlocated("Tests: 1 failed, 2 total")),
                        "the Jest Tests total summary is recognised"),
                () -> assertTrue(TestCountSummaries.isPyprojectSummary(unlocated("1 failed in 2.00s")),
                        "the pytest summary is recognised"),
                () -> assertTrue(TestCountSummaries.isSummary(unlocated("1 failed in 2.00s")),
                        "the shared contract recognises a summary"));
    }

    @Test
    @DisplayName("Jest Test Suites totals are summaries and prose from another parser is kept")
    void jestTestSuitesAndForeignProse() {
        var foreignProse = unlocated("Tests: the suite total is unknown");
        var foreignCategory = new Diagnostic(null, null, null, "Tests: 1 failed, 2 total",
                Category.COMPILATION_ERROR, Severity.ERROR, null);
        var suiteName = unlocated("Test Suites: handles 1 total");

        assertAll("parser-scoped summaries",
                () -> assertTrue(TestCountSummaries.isNpmSummary(unlocated("Test Suites: 1 passed, 1 total")),
                        "the Jest Test Suites total is recognised"),
                () -> assertFalse(TestCountSummaries.isSummary(foreignProse),
                        "prose mentioning Tests and total is not a summary"),
                () -> assertFalse(TestCountSummaries.isSummary(foreignCategory),
                        "a summary-shaped message of another parser category is kept"),
                () -> assertFalse(TestCountSummaries.isSummary(suiteName),
                        "a suite name carrying a count word is not a summary"));
    }

    @Test
    @DisplayName("located diagnostics and arbitrary prose are never summaries")
    void locatedAndProseAreNotSummaries() {
        var prose = "Connection pool exhausted: 1 failed acquisition in 2s";

        assertAll("non-summaries",
                () -> assertFalse(TestCountSummaries.isSummary(located("Tests run: 5, Failures: 1, Errors: 0, "
                        + "Skipped: 0")), "a located Maven summary is not a summary"),
                () -> assertFalse(TestCountSummaries.isSummary(unlocated(prose)),
                        "error prose mentioning a count is not a summary"),
                () -> assertFalse(TestCountSummaries.isGradleSummary(unlocated("tests completed")),
                        "a Gradle phrase without counts is not a summary"),
                () -> assertFalse(TestCountSummaries.isNpmSummary(unlocated("Tests: 1 failed")),
                        "a Jest line without total is not a summary"));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "1 failed in 2.00s",
            "2 passed, 1 warning in 0.12s",
            "1 failed in 120.00s (0:02:00)",
            "no tests ran in 0.01s",
            "=== 1 passed in 0.10s ===",
            "1 error, 2 skipped, 1 xfailed in 4.5s",
            "0 deselected, 3 xpassed in 0.3s"
    })
    @DisplayName("complete pytest summary lines are recognised")
    void completePytestSummariesAreRecognised(String line) {
        assertTrue(TestCountSummaries.isPyprojectSummary(unlocated(line)),
                "the complete pytest summary line is recognised");
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "Connection pool exhausted: 1 failed acquisition in 2s",
            "1 failed acquisition in 2s",
            "1 failed, in 2s",
            "1 failed 2 passed in 2s",
            "1 failed in .s",
            "1 failed in 2.0.0s",
            "1 failed in 2s (0:02:00",
            "1 failed in 2s (abc)",
            "1 failed in 2s trailing",
            "1 failed in",
            "no tests ran in nope",
            "1 bogus in 2s",
            "1 failed in 2s extra"
    })
    @DisplayName("incomplete or prose lines are no pytest summary")
    void incompletePytestLinesAreNotSummaries(String line) {
        assertFalse(TestCountSummaries.isPyprojectSummary(unlocated(line)),
                "the prose or incomplete line is rejected");
    }

    @Nested
    @DisplayName("the failing count the baseline match reads")
    class CountsOfASummary {

        /** Recorded: the count part and the tail of the class line of {@code maven-failure-epilogue.log}. */
        private static final String ONE_FAILURE = "Tests run: 1, Failures: 1, Errors: 0, Skipped: 0";

        private static final String RECORDED_TAIL = ", Time elapsed: 0.031 s <<< FAILURE! -- in probe.b.BTest";

        // Contract: the summary forms the Maven and Gradle parsers file, with the failing count each states.
        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', textBlock = """
                Tests run: 5, Failures: 1, Errors: 0, Skipped: 0 | 1
                Tests run: 12, Failures: 2, Errors: 3, Skipped: 1 | 5
                Tests run: 5, Failures: 0, Errors: 0, Skipped: 2 | 0
                Tests run: 1, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 0.031 s <<< FAILURE! -- in p.BTest | 1
                5 tests completed, 2 failed | 2
                7 tests completed, 1 failed, 2 skipped | 1
                5 tests completed, 2 skipped | 0
                1 test completed | 0
                9 tests completed,4 failed | 4
                """)
        @DisplayName("is read from a Maven and from a Gradle summary")
        void failingCountIsRead(String message, long failing) {
            assertEquals(failing, TestCountSummaries.counts(unlocated(message)).orElseThrow().failing(),
                    "the summary states its failing count");
        }

        // Contract: the class lines and the totals line surefire prints, and the summary Gradle prints per test task.
        @Test
        @DisplayName("of one run are added up by kind: the classes apart from the whole runs, the larger sum counts")
        void statedFailingAddsUpByKind() {
            var classA = unlocated(ONE_FAILURE + ", Time elapsed: 0.031 s <<< FAILURE! -- in probe.a.ATest");
            var classB = unlocated(ONE_FAILURE + RECORDED_TAIL);
            var totals = unlocated("Tests run: 9, Failures: 1, Errors: 1, Skipped: 0");
            var otherModule = unlocated("Tests run: 4, Failures: 3, Errors: 0, Skipped: 0");
            var task = unlocated("5 tests completed, 2 failed");
            var otherTask = unlocated("7 tests completed, 1 failed");
            var noSummary = unlocated("probe.b.BTest.fails -- Time elapsed: 0.012 s <<< FAILURE!");

            assertAll("the failing tests the summaries state",
                    () -> assertEquals(2, TestCountSummaries.statedFailing(List.of(classA, classB)),
                            "two classes without totals state two tests"),
                    () -> assertEquals(2, TestCountSummaries.statedFailing(List.of(classA, classB, totals)),
                            "the totals count the classes' tests again"),
                    () -> assertEquals(5, TestCountSummaries.statedFailing(List.of(classA, totals, otherModule)),
                            "the totals of two modules are added up"),
                    () -> assertEquals(3, TestCountSummaries.statedFailing(List.of(task, otherTask)),
                            "the summaries of two tasks are added up"),
                    () -> assertEquals(0, TestCountSummaries.statedFailing(List.of(noSummary)),
                            "a run without a summary states none"),
                    () -> assertThrows(NullPointerException.class, () -> TestCountSummaries.statedFailing(null),
                            "an absent list is refused"));
        }

        @Test
        @DisplayName("two summaries that differ in counts and run time alone have one shape")
        void countsAndRunTimeAreNoPartOfTheShape() {
            var recorded = unlocated(ONE_FAILURE + RECORDED_TAIL);
            var later = unlocated("Tests run: " + Generators.integers(2, 90).next()
                    + ", Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 0." + Generators.integers(100, 999).next()
                    + " s <<< FAILURE! -- in probe.b.BTest");
            var gradle = unlocated("5 tests completed, 2 failed");
            var laterGradle = unlocated(Generators.integers(6, 90).next() + " tests completed, 1 failed, 3 skipped");

            assertAll("the shape of a summary",
                    () -> assertEquals(shape(recorded), shape(later), "the class line keeps its shape"),
                    () -> assertEquals(shape(gradle), shape(laterGradle), "every Gradle summary has one shape"));
        }

        @Test
        @DisplayName("what a Maven summary holds after its counts is part of the shape")
        void theRestOfTheLineIsPartOfTheShape() {
            var total = unlocated(ONE_FAILURE);
            var ofClass = unlocated(ONE_FAILURE + RECORDED_TAIL);
            var otherClass = unlocated(ONE_FAILURE + ", Time elapsed: 0.031 s <<< FAILURE! -- in probe.b.CTest");
            var otherMarker = unlocated(ONE_FAILURE + ", Time elapsed: 0.031 s <<< ERROR! -- in probe.b.BTest");
            var unknownTail = unlocated(ONE_FAILURE + ", Time elapsed: 5 minutes");

            assertAll("the shape of a Maven summary",
                    () -> assertNotEquals(shape(total), shape(ofClass), "the total is no line of a class"),
                    () -> assertNotEquals(shape(ofClass), shape(otherClass), "another class is another shape"),
                    () -> assertNotEquals(shape(ofClass), shape(otherMarker), "another marker is another shape"),
                    () -> assertNotEquals(shape(total), shape(unknownTail), "an unknown tail keeps its text"),
                    () -> assertNotEquals(shape(total), shape(unlocated("5 tests completed, 1 failed")),
                            "a Gradle summary is no Maven summary"));
        }

        // Contract: diagnostics whose counts the match does not read.
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "Tests: 1 failed, 2 total",
                "1 failed in 2.00s",
                "Tests run: many",
                "Tests run: 5, Failures: 1, Errors: 0",
                "5 tests completed, 1234567890 failed",
                "BTest.fails:10 expected: <1> but was: <2>"})
        @DisplayName("is not read from another family's summary, an unreadable count or a failure line")
        void otherDiagnosticsHaveNoCounts(String message) {
            assertTrue(TestCountSummaries.counts(unlocated(message)).isEmpty(), "the match reads no count of it");
        }

        @Test
        @DisplayName("is not read from a located line, and an absent diagnostic or shape is refused")
        void locatedLineHasNoCounts() {
            assertAll("the diagnostics outside the reading",
                    () -> assertTrue(TestCountSummaries.counts(
                                    located("Tests run: 5, Failures: 1, Errors: 0, Skipped: 0")).isEmpty(),
                            "a located line is no summary"),
                    () -> assertThrows(NullPointerException.class, () -> TestCountSummaries.counts(null),
                            "an absent diagnostic is refused"),
                    () -> assertThrows(NullPointerException.class, () -> new TestCountSummaries.Counts(null, 1),
                            "an absent shape is refused"));
        }

        private static String shape(Diagnostic summary) {
            return TestCountSummaries.counts(summary).orElseThrow().shape();
        }
    }
}
