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
