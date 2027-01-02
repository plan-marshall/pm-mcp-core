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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The ported tests of {@link MavenOutputParser} (PM-TEST-2): one case per plain-file fixture below
 * {@code ported/build/maven}, derived by hand from the original's log and its pytest case.
 * <p>
 * Contract: the fixture data is the golden data and is never generated; the {@code crlf}, {@code filter-out} and
 * inline {@code log} directives assemble the parser input from it.
 *
 * @since 0.1
 */
@DisplayName("MavenOutputParser")
class MavenOutputParserTest extends ParsedBuildPortedTest {

    private static final String DIRECTORY = "ported/build/maven";

    private static final int FIXTURE_FLOOR = 18;

    private static final int ROSTER_CASES = 35;

    static List<BuildLogFixtures.Case> fixtures() {
        return BuildLogFixtures.load(DIRECTORY);
    }

    @Test
    @DisplayName("strips the colour codes of a log before matching its patterns")
    void stripsAnsiEscapes() {
        String logText = "\u001B[1;31m[ERROR]\u001B[0m /p/Foo.java:[7,3] cannot find symbol\n";

        ParsedBuild build = MavenOutputParser.parse(logText);

        assertEquals(1, build.diagnostics().size(), "The coloured error line is filed once");
        assertEquals(Category.COMPILATION_ERROR, build.diagnostics().getFirst().category(),
                "The stripped line keeps its category");
    }

    @Test
    @DisplayName("a text a read cut reports its count as unmeasured")
    void cutTextReportsUnmeasured() {
        var tail = """
                [INFO] Results:
                [INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0
                [INFO] BUILD SUCCESS
                """;

        assertAll(
                () -> assertSame(TestCounts.Unmeasured.INSTANCE, MavenOutputParser.parse(tail, true).testCounts(),
                        "a cut text's count is unmeasured"),
                () -> assertInstanceOf(TestCounts.Measured.class, MavenOutputParser.parse(tail, false).testCounts(),
                        "an uncut text keeps its measured count"));
    }

    @Test
    @DisplayName("every failure of a whole log is filed, and that is not claimed for a cut one")
    void everyFailureOfAWholeLogIsFiled() {
        // Contract: an error line in words no category of the parser holds.
        var log = """
                [ERROR] /w/src/main/java/p/C.java:[7,5] missing return statement
                [INFO] BUILD FAILURE
                """;

        var whole = MavenOutputParser.parse(log);

        assertAll("the member of a Maven parse",
                () -> assertEquals(1, whole.diagnostics().size(), "an error line in any words is filed"),
                () -> assertTrue(whole.everyFailureFiled(), "a whole log misses no failure"),
                () -> assertFalse(MavenOutputParser.parse(log, true).everyFailureFiled(),
                        "a cut log can have lost a failure"));
    }

    @Test
    @DisplayName("an error line dropped beside a longer one with the same start leaves a failure unfiled")
    void errorDroppedAsADuplicateOfAnotherIsUnfiled() {
        // Contract: the goal lines of two modules that fail in one rule under --fail-at-end; their first 100 characters,
        // which are what the diagnostics are deduplicated by, are equal.
        var goal = "[ERROR] Failed to execute goal org.apache.maven.plugins:maven-enforcer-plugin:3.5.0:enforce (enforce) "
                + "on project %s: Some Enforcer rules have failed.";

        var twoModules = MavenOutputParser.parse(String.join("\n", goal.formatted("a"), goal.formatted("b"),
                "[INFO] BUILD FAILURE"));
        var printedTwice = MavenOutputParser.parse(String.join("\n", goal.formatted("a"), goal.formatted("a"),
                "[INFO] BUILD FAILURE"));

        assertAll("the member of a parse that dropped a line",
                () -> assertEquals(1, twoModules.diagnostics().size(), "the second goal line is a duplicate"),
                () -> assertFalse(twoModules.everyFailureFiled(), "the failure of module b is not filed"),
                () -> assertTrue(printedTwice.everyFailureFiled(), "the same line printed twice loses nothing"));
    }

    /** Contract: the goal line of a plugin goal that failed in one project, as Maven prints it under --fail-at-end. */
    private static String goalLine(String goal, String project, String ending) {
        return "[ERROR] Failed to execute goal org.apache.maven.plugins:%s on project %s: %s".formatted(goal, project, ending);
    }

    private static final String SUREFIRE = "maven-surefire-plugin:3.7.0:test (default-test)";

    private static final String COMPILER = "maven-compiler-plugin:3.16.0:compile (default-compile)";

    private static final String TEST_FAILURES = "There are test failures.";

    @Test
    @DisplayName("the failing tests of two modules are all filed although their goal lines are one diagnostic")
    void goalLinesOfTwoModulesWithFailingTestsLoseNothing() {
        // Contract: the lines recorded on 2026-12-23 for two modules with failing tests, without the frames.
        var build = MavenOutputParser.parse(String.join("\n",
                "[INFO] --- surefire:3.7.0:test (default-test) @ pm-workflow ---",
                "[ERROR] probe.a.ATest.fails -- Time elapsed: 0.087 s <<< FAILURE!",
                "[ERROR] Tests run: 13, Failures: 1, Errors: 0, Skipped: 0",
                "[INFO] --- surefire:3.7.0:test (default-test) @ pm-provider-git ---",
                "[ERROR] probe.b.BTest.fails -- Time elapsed: 0.065 s <<< FAILURE!",
                "[ERROR] Tests run: 17, Failures: 1, Errors: 0, Skipped: 0",
                "[INFO] BUILD FAILURE",
                goalLine(SUREFIRE, "pm-workflow", TEST_FAILURES),
                goalLine(SUREFIRE, "pm-provider-git", TEST_FAILURES)));

        assertAll("two modules with failing tests",
                () -> assertEquals(1, build.diagnostics().stream()
                                .filter(diagnostic -> diagnostic.message().contains("Failed to execute goal")).count(),
                        "the second goal line is a duplicate"),
                () -> assertTrue(build.everyFailureFiled(), "each failing test has its own filed line"));
    }

    @Test
    @DisplayName("the compile errors of two modules are all filed although their goal lines are one diagnostic")
    void goalLinesOfTwoModulesThatDoNotCompileLoseNothing() {
        // Contract: the lines Maven printed on 2026-12-25 for two modules that do not compile.
        var build = MavenOutputParser.parse(String.join("\n",
                "[ERROR] /w/a/src/main/java/p/A.java:[1,39] cannot find symbol",
                "[ERROR] /w/b/src/main/java/p/B.java:[1,51] cannot find symbol",
                "[INFO] BUILD FAILURE",
                goalLine(COMPILER, "a", "Compilation failure"),
                goalLine(COMPILER, "b", "Compilation failure")));

        assertAll("two modules that do not compile",
                () -> assertEquals(3, build.diagnostics().size(), "two compile errors and one goal line are filed"),
                () -> assertTrue(build.everyFailureFiled(), "each compile error has its own filed line"));
    }

    // Contract: goal lines of Maven whose first 100 characters are equal, so the second one is dropped.
    static Stream<Arguments> goalLinePairs() {
        return Stream.of(
                Arguments.of("two modules with failing tests", goalLine(SUREFIRE, "a", TEST_FAILURES),
                        goalLine(SUREFIRE, "b", TEST_FAILURES), true),
                Arguments.of("two modules that do not compile", goalLine(COMPILER, "a", "Compilation failure"),
                        goalLine(COMPILER, "b", "Compilation failure"), true),
                Arguments.of("two modules with several compile errors",
                        goalLine(COMPILER, "a", "Compilation failure: Compilation failure: "),
                        goalLine(COMPILER, "b", "Compilation failure: Compilation failure: "), true),
                Arguments.of("two compile failures with another ending", goalLine(COMPILER, "a", "Compilation failure"),
                        goalLine(COMPILER, "b", "Compilation failure: Compilation failure: "), false),
                Arguments.of("two crashed test processes",
                        goalLine(SUREFIRE, "a", "The forked VM terminated without properly saying goodbye."),
                        goalLine(SUREFIRE, "b", "The forked VM terminated without properly saying goodbye."), false),
                Arguments.of("two missed coverage checks",
                        goalLine("jacoco-maven-plugin:0.8.13:check (jacoco-check-of-the-merged-report)", "a",
                                "Coverage checks have not been met. See log for details."),
                        goalLine("jacoco-maven-plugin:0.8.13:check (jacoco-check-of-the-merged-report)", "b",
                                "Coverage checks have not been met. See log for details."), false),
                Arguments.of("two executions of one plugin",
                        goalLine("maven-surefire-plugin:3.7.0:test (first-execution-with-a-long-name-one)", "a",
                                TEST_FAILURES),
                        goalLine("maven-surefire-plugin:3.7.0:test (first-execution-with-a-long-name-two)", "b",
                                TEST_FAILURES), false),
                Arguments.of("two executions whose names hold the words before a project",
                        goalLine("maven-surefire-plugin:3.7.0:test (a-long-name on project one)", "a", TEST_FAILURES),
                        goalLine("maven-surefire-plugin:3.7.0:test (a-long-name on project two)", "b", TEST_FAILURES),
                        false),
                Arguments.of("a goal line without its project",
                        goalLine("maven-surefire-plugin:3.7.0:test (an-execution-with-a-long-name)", "a", TEST_FAILURES),
                        goalLine("maven-surefire-plugin:3.7.0:test (an-execution-with-a-long-name)", "b", TEST_FAILURES)
                                .replace(" on project b: ", " in module b: "), false));
    }

    @ParameterizedTest(name = "{0}: {3}")
    @MethodSource("goalLinePairs")
    @DisplayName("a dropped goal line loses a failure unless its ending says that its failures have lines of their own")
    void droppedGoalLineLosesAFailure(String name, String filed, String dropped, boolean everyFailureFiled) {
        // the count line of each module, so that no pair is lost for the want of it
        var build = MavenOutputParser.parse(String.join("\n", "[INFO] --- surefire:3.7.0:test (default-test) @ a ---",
                "[ERROR] Tests run: 13, Failures: 1, Errors: 0, Skipped: 0",
                "[INFO] --- surefire:3.7.0:test (default-test) @ b ---",
                "[ERROR] Tests run: 17, Failures: 0, Errors: 1, Skipped: 0", filed, dropped, "[INFO] BUILD FAILURE"));

        assertAll(name,
                () -> assertEquals(3, build.diagnostics().size(), "the second goal line is a duplicate"),
                () -> assertEquals(everyFailureFiled, build.everyFailureFiled(),
                        "the member says whether a failure was lost"));
    }

    // Contract: failsafe:verify alone reads the results of an earlier run and prints the goal line without a test.
    static Stream<Arguments> logsWithoutTheTestsOfAModule() {
        var moduleA = "[INFO] --- failsafe:3.7.0:integration-test (integration-test-of-the-module) @ a ---";
        var secondRunOfModuleA = "[INFO] --- failsafe:3.7.0:integration-test (second-run-of-the-module) @ a ---";
        var integrationTestOfModuleB = "[INFO] --- failsafe:3.7.0:integration-test (integration-test-of-the-module) @ b ---";
        var verifyOfModuleB = "[INFO] --- failsafe:3.7.0:verify (integration-test-of-the-module) @ b ---";
        var run = "[ERROR] Tests run: 13, Failures: 1, Errors: 0, Skipped: 0";
        var tests = String.join("\n", "[ERROR] probe.a.AIT.fails -- Time elapsed: 0.087 s <<< FAILURE!",
                "[ERROR] Tests run: 13, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 0.1 s <<< FAILURE! -- in probe.a.AIT",
                run);
        return Stream.of(Arguments.of("neither module printed its tests", "[INFO] Building a 1.0"),
                Arguments.of("one of the two printed its tests", String.join("\n", moduleA, tests, verifyOfModuleB)),
                Arguments.of("one of the two printed two runs of its tests",
                        String.join("\n", moduleA, tests, secondRunOfModuleA, run, verifyOfModuleB)),
                Arguments.of("two runs without the header of their module", String.join("\n", tests, run)),
                Arguments.of("the unit tests of the other one", String.join("\n", moduleA, tests,
                        "[INFO] --- surefire:3.7.0:test (default-test) @ b ---", run, verifyOfModuleB)),
                Arguments.of("the unit tests of the other one, whose execution has a parenthesis in its name",
                        String.join("\n", moduleA, tests, integrationTestOfModuleB,
                                "[INFO] --- surefire:3.7.0:test (unit)tests) @ b ---", run, verifyOfModuleB)),
                Arguments.of("tests below a header in no known form", String.join("\n", moduleA, tests,
                        integrationTestOfModuleB, "[INFO] --- surefire:3.7.0:test @ b ---", run, verifyOfModuleB)),
                Arguments.of("two runs of one module, the second below the header of the other one",
                        String.join("\n", "[INFO] Using the MultiThreadedBuilder implementation with a thread count of 4",
                                moduleA, tests, secondRunOfModuleA, verifyOfModuleB, run)));
    }

    @Test
    @DisplayName("indented goal lines of two modules without their tests lose a failure as well")
    void indentedGoalLinesWithoutTheirTestsAreLost() {
        var verify = "maven-failsafe-plugin:3.7.0:verify (integration-test-of-the-module)";

        var build = MavenOutputParser.parse(String.join("\n", "[INFO] BUILD FAILURE",
                " " + goalLine(verify, "a", TEST_FAILURES), " " + goalLine(verify, "b", TEST_FAILURES)));

        assertFalse(build.everyFailureFiled(), "the tests of a module are not in the log");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("logsWithoutTheTestsOfAModule")
    @DisplayName("the goal lines of two modules lose a failure where a module printed no count of its failing tests")
    void goalLineOfAModuleWithoutItsTestsIsLost(String name, String printed) {
        var verify = "maven-failsafe-plugin:3.7.0:verify (integration-test-of-the-module)";

        var build = MavenOutputParser.parse(String.join("\n", printed, "[INFO] BUILD FAILURE",
                goalLine(verify, "a", TEST_FAILURES), goalLine(verify, "b", TEST_FAILURES)));

        assertFalse(build.everyFailureFiled(), "the tests of a module are not in the log");
    }

    @Test
    @DisplayName("a failing test printed again with another run time leaves nothing unfiled")
    void sameLineWithAnotherRunTimeIsNoOtherFailure() {
        // Contract: surefire's line of one failing test, whose name is longer than what is deduplicated by.
        var test = "[ERROR] de.example." + "a".repeat(100) + "Test.fails -- Time elapsed: %s s <<< FAILURE!";

        var build = MavenOutputParser.parse(String.join("\n", test.formatted("0.1"), test.formatted("0.2"),
                "[INFO] BUILD FAILURE"));

        assertTrue(build.everyFailureFiled(), "the run time makes no other failure");
    }

    @Test
    @DisplayName("clean and validate logs with lifecycle and reactor rows stay unknown")
    void cleanAndValidateAreUnknown() {
        var cleanLog = """
                [INFO] Building pm-core 1.0-SNAPSHOT
                [INFO] --- clean:3.3.2:clean (default-clean) @ pm-core ---
                [INFO] Deleting /w/pm-core/target
                [INFO] Reactor Summary:
                [INFO] pm-core ............................................ SUCCESS [  0.1 s]
                [INFO] BUILD SUCCESS
                """;
        var validateLog = """
                [INFO] Building pm-core 1.0-SNAPSHOT
                [INFO] --- enforcer:3.5.0:enforce (enforce) @ pm-core ---
                [INFO] Reactor Summary:
                [INFO] pm-core ............................................ SUCCESS [  0.1 s]
                [INFO] BUILD SUCCESS
                """;

        var cleanBuild = MavenOutputParser.parse(cleanLog);
        var validateBuild = MavenOutputParser.parse(validateLog);

        assertAll(
                () -> assertSame(ExaminedPopulation.Unknown.INSTANCE, cleanBuild.examinedPopulation(),
                        "clean compiles and tests nothing"),
                () -> assertSame(ExaminedPopulation.Unknown.INSTANCE, validateBuild.examinedPopulation(),
                        "validate compiles and tests nothing"),
                () -> assertEquals(PopulationCheck.Verdict.UNKNOWN,
                        PopulationCheck.evaluate(cleanBuild.examinedPopulation(), List.of("pm-core")).verdict(),
                        "clean fails closed as unknown verdict"));
    }

    @Test
    @DisplayName("package -DskipTests without compiling stays unknown beside a matched test run")
    void packageSkipTestsWithoutCompileStaysUnknownWithTestControl() {
        var skipTestsLog = """
                [INFO] Building pm-core 1.0-SNAPSHOT
                [INFO] --- compiler:3.13.0:compile (default-compile) @ pm-core ---
                [INFO] Nothing to compile - all classes are up to date
                [INFO] --- surefire:3.5.0:test (default-test) @ pm-core ---
                [INFO] Tests are skipped.
                [INFO] --- jar:3.4.2:jar (default-jar) @ pm-core ---
                [INFO] Reactor Summary:
                [INFO] pm-core ............................................ SUCCESS [  0.3 s]
                [INFO] BUILD SUCCESS
                """;
        var testControlLog = """
                [INFO] Building pm-core 1.0-SNAPSHOT
                [INFO] --- surefire:3.5.0:test (default-test) @ pm-core ---
                [INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0
                [INFO] Reactor Summary:
                [INFO] pm-core ............................................ SUCCESS [  1.1 s]
                [INFO] BUILD SUCCESS
                """;

        var skipBuild = MavenOutputParser.parse(skipTestsLog);
        var testBuild = MavenOutputParser.parse(testControlLog);

        assertAll(
                () -> assertSame(ExaminedPopulation.Unknown.INSTANCE, skipBuild.examinedPopulation(),
                        "skipTests with no compile is unknown"),
                () -> assertEquals(PopulationCheck.Verdict.UNKNOWN,
                        PopulationCheck.evaluate(skipBuild.examinedPopulation(), List.of("pm-core")).verdict(),
                        "skipTests does not pass footprint"),
                () -> assertEquals(PopulationCheck.Verdict.PASS,
                        PopulationCheck.evaluate(testBuild.examinedPopulation(), List.of("pm-core")).verdict(),
                        "matched test run passes footprint"));
    }

    @Test
    @DisplayName("lifecycle header alone supplies the examined module when reactor summary is absent")
    void lifecycleSourceAloneSuppliesModule() {
        var logText = """
                [INFO] Building pm-core 1.0-SNAPSHOT
                [INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0
                """;

        var build = MavenOutputParser.parse(logText);

        assertEquals(PopulationCheck.Verdict.PASS,
                PopulationCheck.evaluate(build.examinedPopulation(), List.of("pm-core")).verdict(),
                "lifecycle header covers module alone");
    }

    @Test
    @DisplayName("reactor row alone supplies the examined module when lifecycle header is absent")
    void reactorRowSourceAloneSuppliesModule() {
        var logText = """
                [INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0
                [INFO] Reactor Summary:
                [INFO] pm-core ............................................ SUCCESS [  1.2 s]
                [INFO] BUILD SUCCESS
                """;

        var build = MavenOutputParser.parse(logText);

        assertEquals(PopulationCheck.Verdict.PASS,
                PopulationCheck.evaluate(build.examinedPopulation(), List.of("pm-core")).verdict(),
                "reactor row covers module alone");
    }

    // Contract: the outcomes of a reactor row, and whether one of them says that Maven did not build the project.
    @ParameterizedTest(name = "{0}")
    @CsvSource({"SUCCESS [  1.2 s], false", "FAILURE [  1.2 s], false", "SKIPPED, true"})
    @DisplayName("a reactor that lists a project as SKIPPED may have stopped early")
    void skippedReactorRowIsAnEarlyEnd(String outcome, boolean stoppedEarly) {
        var build = MavenOutputParser.parse("""
                [INFO] Tests run: 2, Failures: 1, Errors: 0, Skipped: 0
                [INFO] Reactor Summary:
                [INFO] pm-core ............................................ FAILURE [  1.2 s]
                [INFO] pm-runtime ......................................... %s
                [INFO] BUILD FAILURE
                """.formatted(outcome));

        assertEquals(stoppedEarly, build.mayHaveStoppedEarly(), "only a skipped project is an early end");
    }

    // Contract: Maven fills a row with dots up to a fixed width, so a long project name leaves none.
    @Test
    @DisplayName("a skipped project is read without dots, and a line before the summary is no row of it")
    void skippedProjectIsReadFromTheSummaryAlone() {
        var longName = MavenOutputParser.parse("""
                [INFO] Reactor Summary for Engine 1.0-SNAPSHOT:
                [INFO] pm-core ............................................ FAILURE [  1.2 s]
                [INFO] Plan Marshall Provider For Continuous Integration Systems SKIPPED
                [INFO] BUILD FAILURE
                """);
        var plugin = MavenOutputParser.parse("""
                [INFO] licence check ...................................... SKIPPED
                [INFO] Reactor Summary for Engine 1.0-SNAPSHOT:
                [INFO] pm-core ............................................ SUCCESS [  1.2 s]
                [INFO] BUILD SUCCESS
                """);

        assertAll(
                () -> assertTrue(longName.mayHaveStoppedEarly(), "the long name is a skipped project"),
                () -> assertFalse(plugin.mayHaveStoppedEarly(), "a line of a plugin is no skipped project"));
    }

    static Stream<Arguments> noExecutionEvidenceCases() {
        return Stream.of(
                Arguments.of("no-sources compile and No tests to run", """
                        [INFO] Building pm-core 1.0-SNAPSHOT
                        [INFO] --- compiler:3.13.0:compile (default-compile) @ pm-core ---
                        [INFO] No sources to compile
                        [INFO] --- failsafe:3.5.4:integration-test (default) @ pm-core ---
                        [INFO] No tests to run.
                        [INFO] Reactor Summary:
                        [INFO] pm-core ............................................ SUCCESS [  0.2 s]
                        [INFO] BUILD SUCCESS
                        """),
                Arguments.of("standalone failsafe:verify without executed tests", """
                        [INFO] Building pm-core 1.0-SNAPSHOT
                        [INFO] --- failsafe:3.5.4:verify (default) @ pm-core ---
                        [INFO] Reactor Summary:
                        [INFO] pm-core ............................................ SUCCESS [  0.1 s]
                        [INFO] BUILD SUCCESS
                        """),
                Arguments.of("Not compiling main and test sources", """
                        [INFO] Building pm-core 1.0-SNAPSHOT
                        [INFO] --- compiler:3.13.0:compile (default-compile) @ pm-core ---
                        [INFO] Not compiling main sources
                        [INFO] --- compiler:3.13.0:testCompile (default-testCompile) @ pm-core ---
                        [INFO] Not compiling test sources
                        [INFO] --- surefire:3.5.2:test (default-test) @ pm-core ---
                        [INFO] Tests are skipped.
                        [INFO] Reactor Summary:
                        [INFO] pm-core ............................................ SUCCESS [  0.1 s]
                        [INFO] BUILD SUCCESS
                        """));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("noExecutionEvidenceCases")
    @DisplayName("runs without compile or test execution stay Unknown")
    void noSourcesAndNoTestsStaysUnknown(String caseName, String logText) {
        var build = MavenOutputParser.parse(logText);

        assertSame(ExaminedPopulation.Unknown.INSTANCE, build.examinedPopulation(),
                "non-executing Maven run yields Unknown");
    }

    @Override
    ParsedBuild parse(String logText) {
        return MavenOutputParser.parse(logText);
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
