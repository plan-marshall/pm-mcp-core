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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The shared test-count summary contract: a file-less summary line of Maven, Gradle, npm or pytest is recognised across
 * the baseline verdict and the parser registry, while a located diagnostic or arbitrary error prose is never mistaken
 * for a summary. The literals are the build tools' contract output formats.
 */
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
}
