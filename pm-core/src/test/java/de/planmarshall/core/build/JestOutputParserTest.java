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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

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
        // Contract: a part Jest does not print; the parts it prints are failed, skipped, to-do and passed.
        ParsedBuild build = JestOutputParser.parse("PASS src/a.test.ts\nTests:       1 failed, 1 flaky, 2 total\n");

        assertAll(
                () -> assertInstanceOf(TestCounts.Unmeasured.class, build.testCounts(),
                        "A summary the pattern cannot read is no measurement"),
                () -> assertEquals(BuildStatus.FAILURE, build.status(), "Its printed failure count is red"),
                () -> assertFalse(build.noTestsRan(), "An unmeasured population is no no-tests verdict"));
    }

    // Recorded: the Tests: lines of Jest 30.5.2 on 2026-12-27; the to-do part stands between skipped and passed.
    @Test
    @DisplayName("counts the todo tests of a Tests summary as skipped (Jest wire format)")
    void todoTestsCountAsSkipped() {
        ParsedBuild red = JestOutputParser.parse("FAIL src/a.test.js\nTests:       2 failed, 1 todo, 2 passed, 5 total\n");
        ParsedBuild passing = JestOutputParser.parse("PASS src/a.test.js\nTests:       1 todo, 2 passed, 3 total\n");
        ParsedBuild both = JestOutputParser
                .parse("PASS src/a.test.js\nTests:       1 skipped, 2 todo, 3 passed, 6 total\n");
        ParsedBuild alone = JestOutputParser.parse("PASS src/a.test.js\nTests:       1 todo, 1 total\n");

        assertAll(
                () -> assertEquals(TestCounts.from(2, 2, 1, null), red.testCounts(), "A red run with a todo is measured"),
                () -> assertEquals(TestCounts.from(2, 0, 1, null), passing.testCounts(),
                        "A passing run with a todo is measured"),
                () -> assertTrue(passing.successMarker(), "A passing run with a todo has its marker"),
                () -> assertEquals(TestCounts.from(3, 0, 3, null), both.testCounts(),
                        "Skipped and todo tests are added up"),
                () -> assertEquals(TestCounts.from(0, 0, 1, null), alone.testCounts(), "A todo alone is measured"),
                () -> assertFalse(alone.successMarker(), "A run of todo tests alone has no marker"));
    }

    // Recorded: the header Jest 30.5.2 printed on 2026-12-27 for a suite that ran longer than five seconds.
    @Test
    @DisplayName("names the file of a slow suite without the run time behind it (Jest wire format)")
    void fileOfASlowSuiteIsThePathAlone() {
        ParsedBuild build = JestOutputParser.parse("""
                FAIL slow/s.test.js (5.444 s)
                  ● slow fail

                    expect(received).toBe(expected) // Object.is equality
                      at Object.toBe (slow/s.test.js:1:95)

                Test Suites: 1 failed, 1 total
                Tests:       1 failed, 1 total
                """);

        assertAll(
                () -> assertEquals(1, build.diagnostics().size(), "The failing test is filed"),
                () -> assertEquals("slow/s.test.js", build.diagnostics().getFirst().file(),
                        "The file is the path without the run time"),
                () -> assertTrue(build.everyFailureFiled(), "The slow suite is counted as one failed suite"));
    }

    // Contract: the run time has the form Jest prints; any other text in parentheses belongs to the path.
    @ParameterizedTest(name = "{0}")
    @CsvSource({"src/a.test.js (812 ms), src/a.test.js", "src/a (copy).test.js, src/a (copy).test.js",
            "src/a.test.js (slow), src/a.test.js (slow)", "src/a.test.js (5.213 s) x, src/a.test.js (5.213 s) x"})
    @DisplayName("takes only a run time at the end of a suite header off the file (Jest wire format)")
    void onlyARunTimeIsTakenOffTheFile(String header, String file) {
        ParsedBuild build = JestOutputParser.parse("FAIL " + header + "\n  ● fails\n\n      at Object.x (a.js:1:1)\n");

        assertEquals(file, build.diagnostics().getFirst().file(), "The file is the header without a run time");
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

    /** Recorded: a passing run of two suites of Jest 30.5.2 on 2026-12-28, one of which writes to the console. */
    private static final String PASSING_WITH_CONSOLE = """

            > web@1.0.0 test
            > jest

            PASS src/b.test.js
            PASS src/a.test.js
              ● Console

                console.log
                  hello

                  at Object.log (src/a.test.js:1:30)


            Test Suites: 2 passed, 2 total
            Tests:       2 passed, 2 total
            Snapshots:   0 total
            Time:        0.511 s, estimated 1 s
            Ran all test suites.
            """;

    /** Recorded: the two warnings Jest 30.5.2 printed on 2026-12-28 about its configuration, before the first suite. */
    private static final String VALIDATION_WARNING = """
            ● Validation Warning:

              Unknown option "unknownOption" with value true was found.
              This is probably a typing mistake. Fixing it will remove this message.

              Configuration Documentation:
              https://jestjs.io/docs/configuration

            """;

    private static final String DEPRECATION_WARNING = """
            ● Deprecation Warning:

              Option "testURL" was replaced by passing the URL via "testEnvironmentOptions.url".

              Please update your configuration.

              Configuration Documentation:
              https://jestjs.io/docs/configuration

            """;

    @ParameterizedTest(name = "[{index}]")
    @ValueSource(strings = {PASSING_WITH_CONSOLE, VALIDATION_WARNING + PASSING_WITH_CONSOLE,
            DEPRECATION_WARNING + DEPRECATION_WARNING + PASSING_WITH_CONSOLE})
    @DisplayName("files nothing for console output and warnings of a passing run, which keeps its marker")
    void blockThatStatesNoFailureIsNotFiled(String log) {
        var build = JestOutputParser.parse(log);

        assertAll(
                () -> assertEquals(List.of(), build.diagnostics(), "Console output and a warning are no findings"),
                () -> assertEquals(BuildStatus.SUCCESS, build.status(), "The run printed no failure"),
                () -> assertTrue(build.successMarker(), "The passing summary is the success marker"));
    }

    @Test
    @DisplayName("files the failing test alone where its suite writes to the console (Jest wire format)")
    void failingRunWithConsoleOutputStaysRedAndComplete() {
        var build = JestOutputParser.parse(VALIDATION_WARNING + """
                FAIL src/c.test.js
                  ● Console

                    console.warn
                      side effect

                      at Object.warn (src/c.test.js:1:29)

                  ● old

                    expect(received).toBe(expected) // Object.is equality

                      at Object.toBe (src/c.test.js:1:75)

                Test Suites: 1 failed, 1 total
                Tests:       1 failed, 1 total
                """);

        assertAll(
                () -> assertEquals(List.of("old"), build.diagnostics().stream().map(Diagnostic::message).toList(),
                        "Only the failing test is filed"),
                () -> assertEquals(BuildStatus.FAILURE, build.status(), "The status of the run is red"),
                () -> assertTrue(build.everyFailureFiled(), "The one stated failure is filed"));
    }

    // Recorded: Jest 30.5.2 on 2026-12-28 for a failing test that is itself named Console and writes to the console.
    @Test
    @DisplayName("files a failing test that is named Console, and its log gives no evidence (Jest wire format)")
    void failingTestNamedConsoleStaysFiled() {
        var build = JestOutputParser.parse("""
                FAIL src/c.test.js
                  ● Console

                    console.error
                      x

                      at Object.error (src/c.test.js:1:33)

                  ● Console

                    expect(received).toBe(expected) // Object.is equality

                    Expected: 3
                    Received: 2

                      at Object.toBe (src/c.test.js:1:59)

                Test Suites: 1 failed, 1 total
                Tests:       1 failed, 1 total
                """);

        assertAll(
                () -> assertEquals(1, build.diagnostics().size(), "The failing test is filed, its output is not"),
                () -> assertTrue(build.diagnostics().getFirst().stackTrace().contains("Expected: 3"),
                        "The filed block is the one of the failure"),
                () -> assertEquals(BuildStatus.FAILURE, build.status(), "The status of the run is red"),
                () -> assertFalse(build.everyFailureFiled(), "The title does not tell a failure from output"),
                () -> assertEquals(ExaminedPopulation.of(List.of("src")), build.examinedPopulation(),
                        "The failing test named Console counts as executed"));
    }

    // Recorded: Jest 30.5.2 on 2026-12-28 leaves the "Error: " of a thrown error out.
    @Test
    @DisplayName("files a failing test named Console whose message starts as console output does (Jest wire format)")
    void failingTestNamedConsoleWithSuchAMessageStaysFiled() {
        var build = JestOutputParser.parse("""
                FAIL src/c.test.js
                  ● Console

                    console.log must not be called here

                      at Object.<anonymous> (src/c.test.js:1:59)

                Test Suites: 1 failed, 1 total
                Tests:       1 failed, 1 total
                """);

        assertAll(
                () -> assertEquals(1, build.diagnostics().size(), "The failing test is filed"),
                () -> assertFalse(build.everyFailureFiled(), "The title does not tell a failure from output"));
    }

    @Test
    @DisplayName("files a failing test that is named as a warning is, which Jest indents (Jest wire format)")
    void failingTestNamedAsAWarningStaysFiled() {
        var build = JestOutputParser.parse("""
                FAIL src/c.test.js
                  ● Validation Warning:

                    expect(received).toBe(expected) // Object.is equality

                      at Object.toBe (src/c.test.js:1:59)

                Test Suites: 1 failed, 1 total
                Tests:       1 failed, 1 total
                """);

        assertAll(
                () -> assertEquals(1, build.diagnostics().size(), "The failing test is filed"),
                () -> assertFalse(build.everyFailureFiled(), "The title does not tell a failure from a warning"));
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

    static Stream<Arguments> failHeaderAndSummaryEvidenceCases() {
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
                        ExaminedPopulation.Unknown.INSTANCE),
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
                        """, ExaminedPopulation.of(List.of("src"))),
                Arguments.of("test title containing suite-load-error phrase still counts as executed test", """
                        FAIL src/title.test.js
                          ● Suite › must contain at least one test

                        Tests:       1 failed, 1 total
                        """, ExaminedPopulation.of(List.of("src"))),
                Arguments.of("a suite whose test failed and whose afterAll then threw names no module", """
                        FAIL src/after.test.js
                          ● adds

                            expect(received).toBe(expected)

                              at Object.toBe (src/after.test.js:2:29)

                          ● Test suite failed to run

                            afterAll failed

                              at Object.afterAll (src/after.test.js:5:13)

                        Test Suites: 1 failed, 1 total
                        Tests:       1 failed, 1 total
                        """, ExaminedPopulation.Unknown.INSTANCE),
                Arguments.of("console output before a suite that failed to run names no module", """
                        FAIL src/console.test.js
                          ● Console

                            console.log
                              hello

                              at Object.log (src/console.test.js:1:9)

                          ● Test suite failed to run

                            Cannot find module './missing'

                              at Object.<anonymous> (src/console.test.js:3:1)

                        Test Suites: 1 failed, 1 total
                        Tests:       0 total
                        """, ExaminedPopulation.Unknown.INSTANCE),
                Arguments.of("a configuration warning before a suite that failed to run names no module", """
                        FAIL src/warn.test.js
                        ● Validation Warning:

                          Unknown option "unknownOption".

                          ● Test suite failed to run

                            Cannot find module './missing'

                              at Object.<anonymous> (src/warn.test.js:3:1)

                        Test Suites: 1 failed, 1 total
                        Tests:       0 total
                        """, ExaminedPopulation.Unknown.INSTANCE),
                Arguments.of("a real failing test beside console output keeps its module", """
                        FAIL src/real.test.js
                          ● Console

                            console.log
                              hello

                              at Object.log (src/real.test.js:1:9)

                          ● real

                            expect(received).toBe(expected)

                              at Object.<anonymous> (src/real.test.js:4:9)

                        Test Suites: 1 failed, 1 total
                        Tests:       1 failed, 1 total
                        """, ExaminedPopulation.of(List.of("src"))),
                Arguments.of("an output-only FAIL suite is no fallback candidate beside a failing summary", """
                        FAIL idle/a.test.js
                          ● Console

                            console.log
                              hello

                        FAIL actual/b.test.js
                          ● fails

                            expect(received).toBe(expected)

                              at Object.x (actual/b.test.js:1:1)

                        Test Suites: 2 failed, 2 total
                        Tests:       1 failed, 1 total
                        """, ExaminedPopulation.of(List.of("actual"))),
                Arguments.of("a warning-only FAIL suite is no fallback candidate beside a failing summary", """
                        FAIL idle/w.test.js
                        ● Validation Warning:

                          Unknown option "unknownOption".

                        FAIL actual/b.test.js
                          ● fails

                            expect(received).toBe(expected)

                              at Object.x (actual/b.test.js:1:1)

                        Test Suites: 2 failed, 2 total
                        Tests:       1 failed, 1 total
                        """, ExaminedPopulation.of(List.of("actual"))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("failHeaderAndSummaryEvidenceCases")
    @DisplayName("excludes unexecuted FAIL suites, keeps per-run/validated summaries, and preserves assertion text")
    void failHeaderWithoutExecutedTestsIsNotExamined(String caseName, String logText, ExaminedPopulation expected) {
        var build = JestOutputParser.parse(logText);

        assertEquals(expected, build.examinedPopulation(), "examined population matches expected modules");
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
