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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The closed list of the lines a build tool prints itself (Job Runtime § Gate Honesty Verification, item 4): the forms
 * whose run time takes no part in the fingerprint, the lines that name what failed, and the line of a failing test that
 * names it.
 * <p>
 * The lines are the contract: each is the output format of Maven with surefire or of Gradle, so the tests state them as
 * literals. The forms recorded below {@code ported/build} are marked as recorded; the others are the forms of older or
 * newer versions of the tools.
 *
 * @since 0.1
 */
@DisplayName("The lines a build tool prints itself")
class BuildToolLinesTest {

    private static Diagnostic fileLess(String message, Category category) {
        return new Diagnostic(null, null, null, message, category, Severity.ERROR, null);
    }

    private static Diagnostic testFailure(String message) {
        return fileLess(message, Category.TEST_FAILURE);
    }

    @Nested
    @DisplayName("the run time of a closed form")
    class RunTime {

        /** Contract: the count part of a Maven count line, which the cases below name by {@code COUNTS}. */
        private static final String COUNTS = "Tests run: 3, Failures: 1, Errors: 1, Skipped: 0";

        private static final String COUNTS_MARK = "COUNTS";

        // Contract: the line as the tool prints it, and the line the fingerprint reads in its place.
        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', textBlock = """
                p.BTest.fails -- Time elapsed: 0.012 s <<< FAILURE! | p.BTest.fails -- Time elapsed: <<< FAILURE!
                p.BTest.breaks -- Time elapsed: 3 s <<< ERROR! | p.BTest.breaks -- Time elapsed: <<< ERROR!
                fails(p.BTest) Time elapsed: 0.05 sec <<< FAILURE! | fails(p.BTest) Time elapsed: <<< FAILURE!
                p.BTest.fails -- Time elapsed: 1,204.5 s <<< FAILURE! | p.BTest.fails -- Time elapsed: <<< FAILURE!
                COUNTS, Time elapsed: 0.031 s <<< FAILURE! -- in p.BTest | COUNTS, Time elapsed: <<< FAILURE! -- in p.BTest
                COUNTS, Time elapsed: 0.05 sec <<< ERROR! - in p.BTest | COUNTS, Time elapsed: <<< ERROR! - in p.BTest
                COUNTS, Time elapsed: 1.5 s -- in p.BTest | COUNTS, Time elapsed: -- in p.BTest
                COUNTS, Time elapsed: 7 s | COUNTS, Time elapsed:
                COUNTS, Flakes: 1, Time elapsed: 2.25 s <<< FAILURE! | COUNTS, Flakes: 1, Time elapsed: <<< FAILURE!
                BUILD FAILED in 15s | BUILD FAILED in
                BUILD FAILED in 504ms | BUILD FAILED in
                BUILD FAILED in 1m 12s | BUILD FAILED in
                BUILD FAILED in 2h 1m 12s | BUILD FAILED in
                """)
        @DisplayName("is left out of a line of the closed list")
        void closedFormLosesItsRunTime(String line, String withoutRunTime) {
            assertEquals(withoutRunTime.replace(COUNTS_MARK, COUNTS),
                    BuildToolLines.withoutRunTime(line.replace(COUNTS_MARK, COUNTS)),
                    "the run time is left out of the line");
        }

        // Contract: lines that hold a run time or a number and are none of the closed forms.
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "BTest.fails:10 expected: <Time elapsed: 5 s> but was: <Time elapsed: 6 s>",
                "BTest.waits:21 the job reported Time elapsed: 5 s <<< FAILURE! before it ended",
                "Time elapsed: 5 s <<< FAILURE!",
                "probe.b.BTest.fails -- Time elapsed: soon s <<< FAILURE!",
                "probe.b.BTest.fails -- Time elapsed: 5 min <<< FAILURE!",
                "probe.b.BTest.fails -- Time elapsed: 5 seconds <<< FAILURE!",
                "probe.b.BTest.fails -- Time elapsed: 5. s <<< FAILURE!",
                "probe.b.BTest.fails -- Time elapsed: 5",
                "probe.b.BTest.fails -- Time elapsed: 5.",
                "probe.b.BTest.fails -- Time elapsed: 5,",
                "probe.b.BTest.fails -- Time elapsed: 5 s",
                "probe.b.BTest.fails -- Time elapsed: 5 s <<< FAILURE! <<< FAILURE!",
                "FooSpec.fails:12 expected Time elapsed: 5 s <<< FAILURE!",
                "probe.b.BTest.fails Time elapsed: 5 s <<< FAILURE!",
                "it fails (probe.b.BTest) Time elapsed: 5 s <<< FAILURE!",
                "fails) Time elapsed: 5 s <<< FAILURE!",
                "Tests run: 1, Failures: 1, Errors: 0, Time elapsed: 0.031 s",
                "Tests run: 1, Failures: 1, Errors: 0, Skipped: 0 and Time elapsed: 0.031 s",
                "Tests run: 1, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 0.031 s in probe.b.BTest",
                "Tests run: 1, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 0.031 s <<< FAILURE! probe.b.BTest",
                "Tests run: 1, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 0.031 s -- in ",
                "Tests run: 1234567890, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 0.031 s",
                "Tests run: many, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 0.031 s",
                "Tests run: 5, Failures: 1, Errors: 0, Skipped: 0",
                "BUILD FAILED",
                "BUILD FAILED in",
                "BUILD FAILED in 15 seconds",
                "BUILD FAILED in s",
                "BUILD FAILED in 15s with 2 failures",
                "BUILD FAILED into 15s",
                "E501 Line too long (120 > 88)",
                "5 tests completed, 2 failed"})
        @DisplayName("stays in every other line, and so does every other number")
        void otherLineIsUnchanged(String line) {
            assertEquals(line, BuildToolLines.withoutRunTime(line), "a line of no closed form is unchanged");
        }
    }

    @Nested
    @DisplayName("a line that names what failed")
    class NamedFailure {

        // Contract: result lines of Gradle and Maven. The first, fourth and fifth are recorded in
        // gradle-test-failure-real.log, the second and third by runs of Gradle 9.8.1 with several failed tasks, the
        // goal line in maven-failure-epilogue.log; the last ones are lines of TAP and npm that name nothing.
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "FAILURE: Build failed with an exception.",
                "1: Task failed with an exception.",
                "org.gradle.api.tasks.TaskExecutionException: Execution failed for task ':x'.",
                "Execution failed for task ':test'.",
                "BUILD FAILED in 15s",
                "BUILD FAILED in 15 seconds",
                "Compilation failed; see the compiler error output for details.",
                "5 tests completed, 2 failed",
                "BTest.fails:10 expected: <1> but was: <2>",
                "Failed to execute goal org.apache.maven.plugins:maven-surefire-plugin:3.5.2:test (default-test) "
                        + "on project b: There are test failures.",
                "not ok 1 - adds two numbers",
                "ELIFECYCLE: code ELIFECYCLE"})
        @DisplayName("is no line without a file that only says that the build failed")
        void lineWithoutANameNamesNothing(String message) {
            assertAll("the line that names nothing",
                    () -> assertFalse(BuildToolLines.namesWhatFailed(testFailure(message)),
                            "the line says only that the build failed"),
                    () -> assertFalse(BuildToolLines.namesWhatFailed(fileLess(message, Category.UNRECOGNIZED)),
                            "another category makes it no evidence"));
        }

        // Contract: the line of a failing test of Maven, Gradle and Jest, and Maven's line of an unresolved artifact.
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "probe.b.BTest.fails -- Time elapsed: 0.012 s  <<< FAILURE!",
                "GenshinServiceTest > testCalculateDamage() FAILED",
                "Calculator \u203A adds two numbers",
                "Failed to execute goal on project b: Could not resolve dependencies for project probe:b:jar:1.0: "
                        + "Could not find artifact probe:missing:jar:1.0 in central (https://repo.maven.apache.org/maven2)"})
        @DisplayName("is the line of a failing test and of an artifact that could not be resolved")
        void lineWithANameNamesTheFailure(String message) {
            assertTrue(BuildToolLines.namesWhatFailed(testFailure(message)), "the line names what failed");
        }

        @Test
        @DisplayName("is every diagnostic with a file and every dependency error, and no absent diagnostic")
        void locatedAndDependencyErrorsNameTheFailure() {
            var located = new Diagnostic("build.gradle", 9, null, "BUILD FAILED in 4s", Category.TEST_FAILURE,
                    Severity.ERROR, null);
            // Contract: npm's line of a package that is in no registry.
            var unresolved = fileLess("E404: 404 Not Found - GET https://registry.npmjs.org/no-such-package",
                    Category.DEPENDENCY_ERROR);

            assertAll("the diagnostics that name a place or an artifact",
                    () -> assertTrue(BuildToolLines.namesWhatFailed(located), "a located line names its file"),
                    () -> assertTrue(BuildToolLines.namesWhatFailed(unresolved), "a dependency error names its artifact"),
                    () -> assertThrows(NullPointerException.class, () -> BuildToolLines.namesWhatFailed(null),
                            "an absent diagnostic is refused"));
        }
    }

    @Nested
    @DisplayName("the line of a failing test that names it")
    class FailingTest {

        // Contract: the first and third are recorded in maven-failure-epilogue.log and gradle-test-failure-real.log.
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "probe.b.BTest.fails -- Time elapsed: 0.012 s  <<< FAILURE!",
                "fails(probe.b.BTest)  Time elapsed: 0.05 sec  <<< FAILURE!",
                "GenshinServiceTest > testCalculateDamage() FAILED",
                "Suite > GenshinServiceTest > testCalculateDamage() FAILED",
                "Calculator \u203A adds two numbers"})
        @DisplayName("is recognised for Maven, for Gradle and for Jest")
        void closedFormNamesAFailingTest(String message) {
            assertTrue(BuildToolLines.isFailingTest(testFailure(message)), "the line names one failing test");
        }

        // Contract: the other lines a failing test run files.
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "BTest.fails:10 expected: <1> but was: <2>",
                "FooSpec.fails:12 expected Time elapsed: 5 s <<< FAILURE!",
                "Tests run: 1, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 0.031 s <<< FAILURE! -- in p.BTest",
                "Tests run: 1, Failures: 1, Errors: 0, Skipped: 0",
                "5 tests completed, 2 failed",
                "BUILD FAILED in 15s",
                "Task :test FAILED",
                "> testCalculateDamage() FAILED",
                "GenshinServiceTest > testCalculateDamage() PASSED"})
        @DisplayName("is no assertion text, count line or result line")
        void otherLineNamesNoTest(String message) {
            assertFalse(BuildToolLines.isFailingTest(testFailure(message)), "the line names no failing test");
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Category.class)
        @DisplayName("is recognised in every category: the Maven parser files an erroring test as unrecognised")
        void categoryTakesNoPart(Category category) {
            assertTrue(BuildToolLines.isFailingTest(
                            fileLess("probe.b.BTest.breaks -- Time elapsed: 0.012 s <<< ERROR!", category)),
                    "the line names a failing test in any category");
        }

        @Test
        @DisplayName("is no diagnostic that names a file, and no absent diagnostic")
        void locatedDiagnosticNamesNoTest() {
            var located = new Diagnostic("BTest.java", 10, null, "GenshinServiceTest > testCalculateDamage() FAILED",
                    Category.TEST_FAILURE, Severity.ERROR, null);

            assertAll("the diagnostics outside the rule",
                    () -> assertFalse(BuildToolLines.isFailingTest(located), "a located line is counted by its file"),
                    () -> assertThrows(NullPointerException.class, () -> BuildToolLines.isFailingTest(null),
                            "an absent diagnostic is refused"));
        }
    }

    @Nested
    @DisplayName("the failing tests a list of diagnostics proves")
    class FailingTests {

        private static Diagnostic located(String file, Integer line, String message, Category category) {
            return new Diagnostic(file, line, null, message, category, Severity.ERROR, null);
        }

        // Contract: the lines surefire prints for one failing test, as recorded in maven-failure-real.log and
        // maven-failure-epilogue.log: its place under the class and again under "Failures:", and the line naming it.
        @Test
        @DisplayName("are one test for every line of one failing Maven test")
        void everyLineOfOneTestIsOneTest() {
            var diagnostics = List.of(
                    located("BTest.java", 12, "probe.b.BTest.fails:12 expected: <1> but was: <2>",
                            Category.TEST_FAILURE),
                    located("BTest.java", 12, "BTest.fails:12 expected: <1> but was: <2>", Category.TEST_FAILURE),
                    testFailure("probe.b.BTest.fails -- Time elapsed: 0.012 s  <<< FAILURE!"),
                    testFailure("probe.b.BTest.fails -- Time elapsed: 0.340 s  <<< FAILURE!"));

            assertEquals(1, BuildToolLines.failingTests(diagnostics), "the lines of one test are one test");
        }

        // Contract: two places of one file, and the two diagnostics pytest files for one file without a line
        // (pyproject-pytest-failures.txt).
        @Test
        @DisplayName("are two tests for two places, and for two messages of one file without a line")
        void twoPlacesAreTwoTests() {
            var twoLines = List.of(
                    located("BTest.java", 12, "BTest.fails:12 expected: <1> but was: <2>", Category.TEST_FAILURE),
                    located("BTest.java", 21, "BTest.failsToo:21 expected: <3> but was: <4>", Category.TEST_FAILURE));
            var twoMessages = List.of(
                    located("test/test_main.py", null, "AssertionError: assert 1 == 2", Category.TEST_FAILURE),
                    located("test/test_main.py", null, "Test test_helper failed", Category.TEST_FAILURE),
                    located("test/test_main.py", null, "Test  test_helper  failed", Category.TEST_FAILURE));

            assertAll("two tests",
                    () -> assertEquals(2, BuildToolLines.failingTests(twoLines), "two lines of a file are two tests"),
                    () -> assertEquals(2, BuildToolLines.failingTests(twoMessages),
                            "two messages of a file are two tests"));
        }

        // Contract: the diagnostics the Jest parser files for two tests of one suite whose first stack frame is one
        // line of a shared helper (the form of npm-jest-failures.txt), and the lines surefire prints for one test it
        // ran twice.
        @Test
        @DisplayName("are two tests for two names at one line, and one test for one place printed per run")
        void messageTellsTwoTestsOfOneLineApart() {
            var jest = List.of(
                    located("src/__tests__/Button.test.tsx", 17, "Button › should call onClick when clicked",
                            Category.TEST_FAILURE),
                    located("src/__tests__/Button.test.tsx", 17, "Button › should render its label",
                            Category.TEST_FAILURE));
            var repeated = List.of(
                    located("BTest.java", 12, "Run 1: BTest.fails:12 expected: <1> but was: <2>",
                            Category.TEST_FAILURE),
                    located("BTest.java", 12, "Run 2: BTest.fails:12 expected: <1> but was: <3>",
                            Category.TEST_FAILURE),
                    located("BTest.java", 12, "probe.b.BTest.fails:12", Category.TEST_FAILURE));

            assertAll("the place of a located failure",
                    () -> assertEquals(2, BuildToolLines.failingTests(jest), "two names at one line are two tests"),
                    () -> assertEquals(1, BuildToolLines.failingTests(repeated),
                            "the runs of one test are one test"));
        }

        // Contract: the location surefire prints for a failure below the test method,
        // "<Class>.<method>:<line>-><frame>", once per run of a repeated test, and a test name that holds another
        // number after a colon.
        @Test
        @DisplayName("are one test for a chained location printed per run, and the line is read as a whole number")
        void chainedLocationHoldsItsLine() {
            var chained = List.of(
                    located("BTest.java", 12, "Run 1: BTest.fails:12->helper:20 expected: <1> but was: <2>",
                            Category.TEST_FAILURE),
                    located("BTest.java", 12, "Run 2: BTest.fails:12->helper:20 expected: <1> but was: <3>",
                            Category.TEST_FAILURE));
            var otherNumber = List.of(
                    located("src/__tests__/Port.test.tsx", 12, "Port › rejects host:120", Category.TEST_FAILURE),
                    located("src/__tests__/Port.test.tsx", 12, "Port › rejects host:121", Category.TEST_FAILURE));

            assertAll("the line a message holds",
                    () -> assertEquals(1, BuildToolLines.failingTests(chained),
                            "a chained location of one test is one test"),
                    () -> assertEquals(2, BuildToolLines.failingTests(otherNumber),
                            "a longer number is not the line"));
        }

        // Contract: the Gradle lines of two failing tests (gradle-test-failure-real.log) beside one located failure.
        @Test
        @DisplayName("are the larger of the located and the named group")
        void largerGroupIsTheCount() {
            var diagnostics = List.of(
                    testFailure("GenshinServiceTest > testCalculateDamage() FAILED"),
                    testFailure("GenshinServiceTest > testElementalReaction() FAILED"),
                    located("GenshinServiceTest.java", 40, "expected: <1> but was: <2>", Category.TEST_FAILURE));

            assertEquals(2, BuildToolLines.failingTests(diagnostics), "the named group is the larger one");
        }

        // Contract: a count summary, the lines that say only that the build failed, an assertion text without
        // a file, a TAP "not ok" without a location (npm-tap-failure.txt) and a located line that is no test failure.
        @Test
        @DisplayName("are none for lines that name no test, and for no diagnostic")
        void linesThatNameNoTestProveNone() {
            var diagnostics = List.of(
                    testFailure("Tests run: 3, Failures: 1, Errors: 0, Skipped: 0"),
                    testFailure("BUILD FAILED in 15s"),
                    testFailure("expected: <1> but was: <2>"),
                    testFailure("validator"),
                    located("App.java", 7, "cannot find symbol", Category.COMPILATION_ERROR));

            assertAll("no test",
                    () -> assertEquals(0, BuildToolLines.failingTests(diagnostics), "no line names a failing test"),
                    () -> assertEquals(0, BuildToolLines.failingTests(List.of()), "no diagnostic proves no test"),
                    () -> assertThrows(NullPointerException.class, () -> BuildToolLines.failingTests(null),
                            "an absent list is refused"));
        }
    }

    @Nested
    @DisplayName("the recorded outputs of the other parser families")
    class OtherFamilies {

        /** Contract: the fixture directories of the families that are neither Maven nor Gradle. */
        private static final List<String> DIRECTORIES = List.of("ported/build/pyproject", "ported/build/npm-jest",
                "ported/build/npm-tap", "ported/build/npm-eslint", "ported/build/npm-typescript",
                "ported/build/npm-errors");

        /** A figure with a unit of time, as a runner prints a duration; independent of the closed list. */
        private static final Pattern DURATION =
                Pattern.compile("\\b\\d+(?:[.,]\\d+)?\\s?(?:ms|s|sec|secs|seconds|min|minutes)\\b");

        /** A figure with a word of a test-count summary, as a runner prints its totals. */
        private static final Pattern TEST_COUNT =
                Pattern.compile("\\b\\d+ (?:tests?|failed|passed|skipped|total)\\b");

        private static List<String> filedMessages(String directory) {
            return BuildLogFixtures.load(directory).stream()
                    .flatMap(fixture -> fixture.of("diagnostic").stream())
                    .map(expectation -> expectation.split(6).get(5))
                    .toList();
        }

        @Test
        @DisplayName("hold no line with a run time of a closed form and no count that is read")
        void noOtherFamilyFilesARunTimeOrACount() {
            for (String directory : DIRECTORIES) {
                var messages = filedMessages(directory);
                assertFalse(messages.isEmpty(), "the family has recorded diagnostics");
                for (String message : messages) {
                    var diagnostic = testFailure(message);
                    assertAll(directory + ": " + message,
                            () -> assertEquals(FailureFingerprint.normalize(message),
                                    BuildToolLines.withoutRunTime(FailureFingerprint.normalize(message)),
                                    "the fingerprint reads the whole line"),
                            () -> assertTrue(TestCountSummaries.counts(diagnostic).isEmpty(),
                                    "the line is no summary whose count is read"));
                }
            }
        }

        @Test
        @DisplayName("hold no duration and no test count at all, read without the closed list")
        void noOtherFamilyFilesADurationOrATestCount() {
            for (String directory : DIRECTORIES) {
                for (String message : filedMessages(directory)) {
                    assertAll(directory + ": " + message,
                            () -> assertFalse(DURATION.matcher(message).find(), "the line holds no duration"),
                            () -> assertFalse(TEST_COUNT.matcher(message).find(), "the line holds no test count"));
                }
            }
        }
    }
}
