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
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.build.BaselineVerdictEngine.BaselineInput;

/**
 * The baseline match of two runs of one failing build (Job Runtime § Gate Honesty Verification, item 4): the same
 * failure on the plan and on the base is the base's although the two runs took another time and ran another number of
 * passing tests, and a failure the base does not hold stays the plan's.
 * <p>
 * The logs are the contract: each case parses a recorded failing log as the base and the same log with other run times,
 * counts or one more failing test as the plan. The lines changed are named by their recorded text, so a fixture that no
 * longer holds a line fails the case instead of comparing a log with itself; the run times and the number of added
 * passing tests are generated.
 *
 * @since 0.1
 */
@EnableGeneratorController
@DisplayName("The baseline match of two runs of one failing build")
class BaselineVerdictRecordedLogTest {

    private static final String MAVEN_DIRECTORY = "ported/build/maven";

    private static final String GRADLE_DIRECTORY = "ported/build/gradle";

    /** Recorded: the count part of the two lines of the failing module of {@code maven-failure-epilogue.log}. */
    private static final String MAVEN_COUNTS = "Tests run: 1, Failures: 1, Errors: 0, Skipped: 0";

    /** Recorded: the run time of the failing class of {@code maven-failure-epilogue.log}. */
    private static final String MAVEN_CLASS_TIME = "Time elapsed: 0.031 s";

    /** Recorded: the run time of the failing test of {@code maven-failure-epilogue.log}. */
    private static final String MAVEN_TEST_TIME = "Time elapsed: 0.012 s";

    /** Recorded: the per-test line of the failing test of {@code maven-failure-epilogue.log}. */
    private static final String MAVEN_TEST_LINE = "[ERROR] probe.b.BTest.fails -- Time elapsed: 0.012 s  <<< FAILURE!";

    /** Recorded: the count line and the banner of {@code gradle-test-failure-real.log}. */
    private static final String GRADLE_COUNTS = "5 tests completed, 2 failed";

    private static final String GRADLE_BANNER = "BUILD FAILED in 15s";

    /** Recorded: the per-test line of one failing test of {@code gradle-test-failure-real.log}. */
    private static final String GRADLE_TEST_LINE = "GenshinServiceTest > testCalculateDamage() FAILED";

    private static String mavenLog() {
        return BuildLogFixtures.read(MAVEN_DIRECTORY, "maven-failure-epilogue.log");
    }

    private static String gradleLog() {
        return BuildLogFixtures.read(GRADLE_DIRECTORY, "gradle-test-failure-real.log");
    }

    private static String replaced(String log, String recorded, String replacement) {
        assertTrue(log.contains(recorded), "the recorded log holds the line that is changed");
        return log.replace(recorded, replacement);
    }

    /** A run time the recorded Maven log does not hold: its own are below a tenth of a second. */
    private static String otherMavenTime() {
        return "Time elapsed: 0." + Generators.integers(100, 999).next() + " s";
    }

    private static String mavenWithOtherTimesAndCounts(String log) {
        var morePassing = 1 + Generators.integers(1, 40).next();
        var retimed = replaced(replaced(log, MAVEN_CLASS_TIME, otherMavenTime()), MAVEN_TEST_TIME, otherMavenTime());
        return replaced(retimed, MAVEN_COUNTS,
                "Tests run: " + morePassing + ", Failures: 1, Errors: 0, Skipped: 0");
    }

    private static String gradleWithOtherTimeAndCounts(String log) {
        var morePassing = 5 + Generators.integers(1, 40).next();
        var retimed = replaced(log, GRADLE_BANNER,
                "BUILD FAILED in " + Generators.integers(1, 59).next() + "m " + Generators.integers(16, 59).next()
                        + "s");
        return replaced(retimed, GRADLE_COUNTS, morePassing + " tests completed, 2 failed");
    }

    private static BaselineVerdict verdict(ParsedBuild plan, ParsedBuild base) {
        return BaselineVerdictEngine.evaluate(new BaselineInput(plan.diagnostics(), base.diagnostics(), List.of()));
    }

    private static List<String> messages(List<Diagnostic> diagnostics) {
        return diagnostics.stream().map(Diagnostic::message).toList();
    }

    @Nested
    @DisplayName("the same failures in a second run")
    class SameFailures {

        @Test
        @DisplayName("a Maven log with other run times and one more passing test holds no plan-caused diagnostic")
        void mavenRunTimesAndCountsDoNotMakeAFailureNew() {
            var base = MavenOutputParser.parse(mavenLog());
            var plan = MavenOutputParser.parse(mavenWithOtherTimesAndCounts(mavenLog()));

            var verdict = verdict(plan, base);

            assertAll("the second Maven run",
                    () -> assertNotEquals(messages(base.diagnostics()), messages(plan.diagnostics()),
                            "the two runs filed lines that differ"),
                    () -> assertEquals(List.of(), messages(verdict.planCaused()),
                            "no Maven failure of the second run is new"),
                    () -> assertEquals(plan.diagnostics().size(), verdict.baseline().size(),
                            "every Maven diagnostic is on the base"));
        }

        @Test
        @DisplayName("a Gradle log with another run time and one more passing test holds no plan-caused diagnostic")
        void gradleRunTimeAndCountsDoNotMakeAFailureNew() {
            var base = GradleOutputParser.parse(gradleLog());
            var plan = GradleOutputParser.parse(gradleWithOtherTimeAndCounts(gradleLog()));

            var verdict = verdict(plan, base);

            assertAll("the second Gradle run",
                    () -> assertNotEquals(messages(base.diagnostics()), messages(plan.diagnostics()),
                            "the two runs filed lines that differ"),
                    () -> assertEquals(List.of(), messages(verdict.planCaused()),
                            "no Gradle failure of the second run is new"),
                    () -> assertEquals(plan.diagnostics().size(), verdict.baseline().size(),
                            "every Gradle diagnostic is on the base"));
        }

        @Test
        @DisplayName("a Maven run in which fewer tests fail than on the base holds no plan-caused count line")
        void fewerFailingTestsAreNotPlanCaused() {
            var base = MavenOutputParser.parse(replaced(mavenLog(), MAVEN_COUNTS,
                    "Tests run: 4, Failures: 2, Errors: 1, Skipped: 0"));
            var plan = MavenOutputParser.parse(replaced(mavenLog(), MAVEN_COUNTS,
                    "Tests run: 4, Failures: 1, Errors: 1, Skipped: 0"));

            var verdict = verdict(plan, base);

            assertEquals(List.of(), messages(verdict.planCaused()), "a lower failing count is not plan-caused");
        }
    }

    @Nested
    @DisplayName("a failure the base does not hold")
    class NewFailures {

        @Test
        @DisplayName("a new failing Maven test beside the old one stays plan-caused, with the count line that grew")
        void newFailingMavenTestStaysPlanCaused() {
            var base = MavenOutputParser.parse(mavenLog());
            var withSecondTest = replaced(mavenLog(), MAVEN_TEST_LINE, MAVEN_TEST_LINE
                    + "\n[ERROR] probe.b.BTest.failsToo -- Time elapsed: 0.014 s  <<< FAILURE!");
            var plan = MavenOutputParser.parse(replaced(withSecondTest, MAVEN_COUNTS,
                    "Tests run: 2, Failures: 2, Errors: 0, Skipped: 0"));

            var planCaused = messages(verdict(plan, base).planCaused());

            assertAll("the new failing Maven test",
                    () -> assertTrue(planCaused.contains("probe.b.BTest.failsToo -- Time elapsed: 0.014 s  <<< FAILURE!"),
                            "the new failing test is plan-caused"),
                    () -> assertTrue(planCaused.contains("Tests run: 2, Failures: 2, Errors: 0, Skipped: 0"),
                            "the count line that grew is plan-caused"),
                    () -> assertFalse(planCaused.contains("probe.b.BTest.fails -- Time elapsed: 0.012 s  <<< FAILURE!"),
                            "the old failing test is the base's"));
        }

        @Test
        @DisplayName("a new failing Gradle test beside the old ones stays plan-caused, with the count line that grew")
        void newFailingGradleTestStaysPlanCaused() {
            var base = GradleOutputParser.parse(gradleLog());
            var withThirdTest = replaced(gradleLog(), GRADLE_TEST_LINE,
                    GRADLE_TEST_LINE + "\n\nGenshinServiceTest > testNewBehaviour() FAILED");
            var plan = GradleOutputParser.parse(replaced(withThirdTest, GRADLE_COUNTS, "6 tests completed, 3 failed"));

            var planCaused = messages(verdict(plan, base).planCaused());

            assertEquals(List.of("GenshinServiceTest > testNewBehaviour() FAILED", "6 tests completed, 3 failed"),
                    planCaused, "the new test and its count line are plan-caused");
        }

        @Test
        @DisplayName("a count line of a class the base did not run has no counterpart and stays plan-caused")
        void countLineWithoutCounterpartStaysPlanCaused() {
            var base = MavenOutputParser.parse(mavenLog());
            var plan = MavenOutputParser.parse(replaced(mavenLog(), "-- in probe.b.BTest", "-- in probe.b.OtherTest"));

            var planCaused = messages(verdict(plan, base).planCaused());

            assertEquals(List.of("Tests run: 1, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 0.031 s <<< FAILURE! "
                    + "-- in probe.b.OtherTest"), planCaused, "a count line of another class is plan-caused");
        }

        @Test
        @DisplayName("a Gradle task that fails where the base's did not stays plan-caused beside an equal banner")
        void otherFailingGradleTaskStaysPlanCaused() {
            var base = GradleOutputParser.parse(gradleLog());
            var plan = GradleOutputParser.parse(replaced(gradleLog(), "Execution failed for task ':test'.",
                    "Execution failed for task ':integrationTest'."));

            var planCaused = messages(verdict(plan, base).planCaused());

            assertEquals(List.of("Execution failed for task ':integrationTest'."), planCaused,
                    "another failing task is plan-caused");
        }
    }
}
