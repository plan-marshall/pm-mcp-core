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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The ported tests of {@link JestOutputParser} (PM-TEST-2): one case per plain-file fixture below
 * {@code ported/build/npm-jest}, derived by hand from the original's log and its pytest case.
 * <p>
 * Contract: the fixture data is the golden data and is never generated; the {@code crlf}, {@code filter-out} and
 * inline {@code log} directives assemble the parser input from it.
 *
 * @since 0.1
 */
@DisplayName("JestOutputParser")
class JestOutputParserTest extends ParsedBuildPortedTest {

    private static final String DIRECTORY = "ported/build/npm-jest";

    private static final int FIXTURE_FLOOR = 3;

    private static final int ROSTER_CASES = 31;

    static List<BuildLogFixtures.Case> fixtures() {
        return BuildLogFixtures.load(DIRECTORY);
    }

    @Test
    @DisplayName("closes a failure block before the summary line that follows it")
    void closesTheFailureBlock() {
        String logText = """
                FAIL  src/a.test.ts
                  ● a › fails

                      at Object.<anonymous> (src/a.test.ts:7:9)

                Tests:       1 failed, 2 passed, 3 total
                """;

        ParsedBuild build = JestOutputParser.parse(logText);

        assertAll(
                () -> assertEquals(1, build.diagnostics().size(), "One block is filed as one diagnostic"),
                () -> assertEquals("src/a.test.ts", build.diagnostics().getFirst().file(),
                        "The suite header names the reported file"),
                () -> assertEquals(Integer.valueOf(7), build.diagnostics().getFirst().line(),
                        "The first stack frame supplies the line"),
                () -> assertEquals("a › fails", build.diagnostics().getFirst().message(),
                        "The test marker supplies the message"),
                () -> assertTrue(build.diagnostics().getFirst().stackTrace().endsWith("src/a.test.ts:7:9)"),
                        "The stack ends at the failure frame"));
    }

    @Test
    @DisplayName("ignores a FAIL header that names no suite")
    void ignoresABlankSuite() {
        String logText = String.join("\n", "FAIL   ", "  ● a › b", "",
                "      at Object.<anonymous> (src/a.ts:3:1)", "",
                "Tests:       1 failed, 0 passed, 1 total");

        ParsedBuild build = JestOutputParser.parse(logText);

        assertAll(
                () -> assertEquals(1, build.diagnostics().size(), "The block is still filed as one diagnostic"),
                () -> assertNull(build.diagnostics().getFirst().file(), "A blank suite header names no file"));
    }

    @Test
    @DisplayName("reads a failed Tests summary as a red status without a filed diagnostic")
    void readsAFailedSummaryAsFailure() {
        ParsedBuild build = JestOutputParser.parse("PASS src/a.test.ts\nTests:       1 failed, 2 passed, 3 total\n");

        assertAll(
                () -> assertEquals(0, build.diagnostics().size(), "The log carries no FAIL block"),
                () -> assertEquals(BuildStatus.FAILURE, build.status(), "The printed failure count is red"));
    }

    @Test
    @DisplayName("reports a Tests summary the pattern cannot read as unmeasured")
    void reportsAnUnreadSummaryAsUnmeasured() {
        ParsedBuild build = JestOutputParser.parse("PASS src/a.test.ts\nTests:       1 failed, 1 todo, 2 total\n");

        assertAll(
                () -> assertInstanceOf(TestCounts.Unmeasured.class, build.testCounts(),
                        "A summary the pattern cannot read is no measurement"),
                () -> assertEquals(BuildStatus.FAILURE, build.status(), "Its printed failure count is red"),
                () -> assertFalse(build.noTestsRan(), "An unmeasured population is no no-tests verdict"));
    }

    @Test
    @DisplayName("keeps the marker false for a todo-only summary (Jest wire format)")
    void todoOnlySummaryIsNoMarker() {
        ParsedBuild build = JestOutputParser.parse("PASS src/a.test.ts\nTests:       2 todo, 2 total\n");

        assertAll(
                () -> assertEquals(BuildStatus.SUCCESS, build.status(), "A todo-only run prints no failure"),
                () -> assertFalse(build.successMarker(), "A todo-only summary is no passing summary"));
    }

    @Test
    @DisplayName("keeps the marker false for a passing summary beside a filed diagnostic (Jest wire format)")
    void passingSummaryBesideADiagnosticIsNoMarker() {
        String logText = """
                FAIL  src/a.test.ts
                  ● a › fails

                      at Object.<anonymous> (src/a.test.ts:7:9)

                Tests:       2 passed, 2 total
                """;

        ParsedBuild build = JestOutputParser.parse(logText);

        assertAll(
                () -> assertEquals(1, build.diagnostics().size(), "The failure block is filed as a diagnostic"),
                () -> assertEquals(TestCounts.from(2, 0, 0, null), build.testCounts(),
                        "The counts stay as the summary printed them"),
                () -> assertFalse(build.successMarker(), "A filed diagnostic keeps the marker false"));
    }

    @Test
    @DisplayName("sets the marker for a plain passing summary (Jest wire format)")
    void plainPassingSummaryIsTheMarker() {
        ParsedBuild build = JestOutputParser.parse("PASS src/a.test.ts\nTests:       3 passed, 3 total\n");

        assertAll(
                () -> assertEquals(BuildStatus.SUCCESS, build.status(), "A plain passing run prints no failure"),
                () -> assertTrue(build.successMarker(), "A plain passing summary is the success marker"));
    }

    @Test
    @DisplayName("leaves the counts unmeasured when the summed passed counts overflow a long (Jest wire format)")
    void overflowingPassedSumIsUnmeasured() {
        // The Long.MAX_VALUE counts and the log shape are the contract: the passed counts wrap to 0.
        String logText = String.join("\n", "Tests:       9223372036854775807 passed, 9223372036854775807 total",
                "Tests:       9223372036854775807 passed, 9223372036854775807 total",
                "Tests:       2 passed, 2 total");

        ParsedBuild build = JestOutputParser.parse(logText);

        assertAll(
                () -> assertEquals(TestCounts.unmeasured(), build.testCounts(),
                        "An overflowed passed sum is no measurement"),
                () -> assertFalse(build.successMarker(), "An overflowed sum is no passing summary"),
                () -> assertFalse(build.noTestsRan(), "An overflowed sum is no no-tests verdict"));
    }

    @Test
    @DisplayName("reads a failed count beyond the long range as a red status (Jest wire format)")
    void failedCountBeyondTheLongRangeIsRed() {
        // The count above Long.MAX_VALUE and the log shape are the contract: a printed failed count is red.
        ParsedBuild build = JestOutputParser.parse("Tests:       99999999999999999999 failed, 1 passed, 1 total\n");

        assertAll(
                () -> assertEquals(BuildStatus.FAILURE, build.status(), "A failed count of any size is red"),
                () -> assertEquals(TestCounts.unmeasured(), build.testCounts(),
                        "An unreadable failed count is no measurement"));
    }

    @Test
    @DisplayName("an absolute suite path keeps the parse and its module label")
    void anAbsoluteSuitePathKeepsTheParse() {
        String logText = String.join("\n",
                "PASS /abs/x.test.js",
                "  ○ skipped t",
                "PASS src/y.test.js",
                "  ○ skipped u",
                "FAIL  src/z.test.ts",
                "  ● z › fails",
                "",
                "      at Object.<anonymous> (src/z.test.ts:7:9)",
                "",
                "Tests:       1 failed, 2 skipped, 1 passed, 4 total");

        ParsedBuild build = JestOutputParser.parse(logText);

        assertAll("the absolute suite path",
                () -> assertEquals(List.of(new SkippedTest("abs", "t", null), new SkippedTest("src", "u", null)),
                        build.skippedTests(), "Both skips keep their module labels"),
                () -> assertEquals(1, build.diagnostics().size(), "The failing block is still filed"),
                () -> assertEquals(TestCounts.from(1, 1, 2, null), build.testCounts(),
                        "The summary still supplies the counts"),
                () -> assertEquals(BuildStatus.FAILURE, build.status(), "The failing summary is still red"));
    }

    static Stream<Arguments> failHeaderWithoutExecutedTestsCases() {
        return Stream.of(
                Arguments.of("suite crash with no tests", """
                        FAIL src/broken.test.ts
                          ● Test suite failed to run

                            Cannot find module './missing'

                        Test Suites: 1 failed, 1 total
                        Tests:       0 total
                        """, ExaminedPopulation.Unknown.INSTANCE),
                Arguments.of("crashed FAIL suite excluded beside PASS", """
                        PASS app/ok.test.ts
                        FAIL crashed/bad.test.ts
                          ● Test suite failed to run

                            SyntaxError

                        Tests:       2 passed, 2 total
                        """, ExaminedPopulation.of(List.of("app"))),
                Arguments.of("FAIL header without test run", "FAIL empty/no_tests.test.ts\n",
                        ExaminedPopulation.Unknown.INSTANCE));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("failHeaderWithoutExecutedTestsCases")
    @DisplayName("FAIL header of a suite that executed no test is not an examined module")
    void failHeaderWithoutExecutedTestsIsNotExamined(String caseName, String logText, ExaminedPopulation expected) {
        var build = JestOutputParser.parse(logText);

        assertEquals(expected, build.examinedPopulation(), caseName);
    }

    static Stream<Arguments> perRunSummaryAndExecutedCountCases() {
        return Stream.of(
                Arguments.of("earlier summary does not certify trailing FAIL without tests", """
                        PASS other/b.test.js
                        Tests:       1 passed, 1 total
                        FAIL src/a.test.js
                        """, ExaminedPopulation.of(List.of("other"))),
                Arguments.of("FAIL without detail beside PASS with passing-only summary excludes FAIL module", """
                        FAIL src/a.test.js
                        PASS other/b.test.js
                        Tests:       1 passed, 1 total
                        """, ExaminedPopulation.of(List.of("other"))),
                Arguments.of("inconsistent Tests summary total rejects pending FAIL fallback", """
                        FAIL src/a.test.js
                        Tests:       1 passed, 0 total
                        """, ExaminedPopulation.Unknown.INSTANCE),
                Arguments.of("all-skipped summary carries no executed test evidence", """
                        FAIL src/a.test.js
                        Tests:       1 skipped, 1 total
                        """, ExaminedPopulation.Unknown.INSTANCE),
                Arguments.of("assertion text after ● keeps executed FAIL suite", """
                        FAIL src/a.test.js
                          ● Suite › throws validation message
                            Expected substring: "Your test suite must contain at least one test"

                        Tests:       1 failed, 1 total
                        """, ExaminedPopulation.of(List.of("src"))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("perRunSummaryAndExecutedCountCases")
    @DisplayName("keeps summary attribution per run, excludes all-skipped/inconsistent summaries, and keeps assertion text")
    void enforcesPerRunSummaryAndExecutedTestCounts(String caseName, String logText, ExaminedPopulation expected) {
        var build = JestOutputParser.parse(logText);

        assertEquals(expected, build.examinedPopulation(), caseName);
    }

    @Test
    @DisplayName("Jest names top-level segment for tests/unit and shared packages directory")
    void jestTestsUnitAndSharedPackagesLabels() {
        var logText = """
                PASS tests/unit/core.test.ts
                PASS packages/a/index.test.ts
                PASS packages/b/index.test.ts
                Tests:       3 passed, 3 total
                """;

        var build = JestOutputParser.parse(logText);

        assertAll(
                () -> assertEquals(List.of("packages", "tests"),
                        ((ExaminedPopulation.Measured) build.examinedPopulation()).modules(),
                        "Jest reads the first path segment"),
                () -> assertEquals(List.of("src"),
                        PopulationCheck.evaluate(build.examinedPopulation(), List.of("src")).missingModules(),
                        "unmapped src misses tests label"));
    }

    @Override
    ParsedBuild parse(String logText) {
        return JestOutputParser.parse(logText);
    }

    @Override
    String directory() {
        return DIRECTORY;
    }

    @Override
    int fixtureFloor() {
        return FIXTURE_FLOOR;
    }

    @Override
    int rosterCases() {
        return ROSTER_CASES;
    }
}
