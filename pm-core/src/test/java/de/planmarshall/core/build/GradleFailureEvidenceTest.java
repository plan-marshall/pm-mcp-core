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

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Whether the Gradle parser filed a diagnostic for every failure the log states (Job Runtime § Gate Honesty
 * Verification, item 4).
 * <p>
 * The logs are the contract: two are recorded, the others hold the lines Gradle 9.8.1 and {@code javac} print, so the
 * tests state them as literals.
 *
 * @since 0.1
 */
@DisplayName("The evidence of every failure of a Gradle log")
class GradleFailureEvidenceTest {

    private static final String COMPILE_ERROR = "/w/src/main/java/p/A.java:4: error: cannot find symbol";

    private static final String OTHER_COMPILE_ERROR = "/w/src/main/java/p/B.java:9: error: cannot find symbol";

    /** A compile error in words no category of the parser holds, so it is not filed. */
    private static final String UNFILED_COMPILE_ERROR = "/w/src/main/java/p/C.java:7: error: missing return statement";

    private static final String FAILING_TEST = "ATest > adds() FAILED";

    private static boolean everyFailureFiled(String... lines) {
        return GradleOutputParser.parse(String.join("\n", lines)).everyFailureFiled();
    }

    private static String report(String... tasks) {
        var report = new StringBuilder("\nFAILURE: Build failed with an exception.\n");
        for (var task : tasks) {
            report.append("\n* What went wrong:\nExecution failed for task '").append(task)
                    .append("'.\n> See the output above.\n");
        }
        return report.append("\nBUILD FAILED in 4s").toString();
    }

    @ParameterizedTest(name = "{0} is answered {1}")
    @CsvSource({"gradle-failure-real.log, true", "gradle-test-failure-real.log, true",
            "gradle-success-real.log, false"})
    @DisplayName("is complete in the recorded failing logs, and is not claimed for a log without a failed task")
    void recordedLogs(String log, boolean expected) {
        var build = GradleOutputParser.parse(BuildLogFixtures.read("ported/build/gradle", log));

        assertEquals(expected, build.everyFailureFiled(), "the recorded log is answered as expected");
    }

    @Test
    @DisplayName("is never complete in a cut log, whose counts and diagnostics stay those of its text")
    void cutLogIsNeverComplete() {
        var log = String.join("\n", "> Task :a:compileJava FAILED", COMPILE_ERROR, "1 error", "",
                "> Task :b:test", FAILING_TEST, "", "3 tests completed, 1 failed", "", "> Task :b:test FAILED",
                report(":a:compileJava", ":b:test"));

        var whole = GradleOutputParser.parse(log, false);
        var cut = GradleOutputParser.parse(log, true);

        assertAll("a cut Gradle log",
                () -> assertTrue(whole.everyFailureFiled(), "the whole log files every failure"),
                () -> assertFalse(cut.everyFailureFiled(), "the lost head can hold another failure"),
                () -> assertEquals(whole.diagnostics(), cut.diagnostics(), "the diagnostics do not change"),
                () -> assertEquals(whole.testCounts(), cut.testCounts(), "the counts do not change"),
                () -> assertEquals(whole.status(), cut.status(), "the status does not change"));
    }

    @Test
    @DisplayName("is complete where a compile task and a test task state as many failures as are filed")
    void tasksWithTheirEvidence() {
        assertAll("failed tasks with their evidence",
                () -> assertTrue(everyFailureFiled("> Task :a:compileJava FAILED", COMPILE_ERROR, "1 error", "",
                        "> Task :b:test", FAILING_TEST, "", "3 tests completed, 1 failed", "",
                        "> Task :b:test FAILED", report(":a:compileJava", ":b:test")),
                        "both tasks have as many lines as they state"),
                () -> assertTrue(everyFailureFiled("> Task :compileJava FAILED", COMPILE_ERROR, "",
                        "> Task :processResources", "", "> Task :compileJava", OTHER_COMPILE_ERROR, "2 errors",
                        report(":compileJava")),
                        "the parts of one task are read together"),
                () -> assertTrue(everyFailureFiled("> Task :compileJava", COMPILE_ERROR, "1 error",
                        report(":compileJava")),
                        "a task only the report names is a failed task"));
    }

    @Test
    @DisplayName("is missing where a compile task states more errors than are filed, or states none")
    void compileTaskWithoutItsEvidence() {
        var task = "> Task :compileJava FAILED";

        assertAll("a compile task without its evidence",
                () -> assertFalse(everyFailureFiled(task, COMPILE_ERROR, UNFILED_COMPILE_ERROR, "2 errors",
                        report(":compileJava")), "an error in other words is missing"),
                () -> assertFalse(everyFailureFiled(task, COMPILE_ERROR, report(":compileJava")),
                        "a task without a count states nothing"),
                () -> assertFalse(everyFailureFiled(task, COMPILE_ERROR, "1 Fehler", report(":compileJava")),
                        "a count in another language is not read"),
                () -> assertFalse(everyFailureFiled(task, COMPILE_ERROR, "99999999999999999999 errors",
                        report(":compileJava")), "a count that is no number is not read"),
                () -> assertFalse(everyFailureFiled(task, "error: warnings found and -Werror specified", "1 error",
                        report(":compileJava")), "an error without a place is not counted"),
                () -> assertFalse(everyFailureFiled(task, COMPILE_ERROR, "1 error",
                        "only showing the first 1 errors, of 7 total; use -Xmaxerrs if you would like to see more",
                        report(":compileJava")), "errors the compiler did not show are missing"));
    }

    @Test
    @DisplayName("is missing where a test task states another number of failing tests than are filed")
    void taskWithoutItsEvidence() {
        var task = "> Task :test FAILED";

        assertAll("a test task without its evidence",
                () -> assertFalse(everyFailureFiled(task, FAILING_TEST, "3 tests completed, 2 failed",
                        report(":test")), "a failing test is missing"),
                () -> assertFalse(everyFailureFiled(task, FAILING_TEST, report(":test")),
                        "a task without a count states nothing"),
                () -> assertFalse(everyFailureFiled(task, "3 tests completed", report(":test")),
                        "a count without a failing test states nothing"));
    }

    @Test
    @DisplayName("is complete where the assertion of the failing test holds the separator of a Jest title")
    void assertionWithAJestSeparatorIsNoTest() {
        assertTrue(everyFailureFiled("> Task :test FAILED", FAILING_TEST,
                "    java.lang.AssertionError: expected: <a \u203A b> but was: <a \u203A c>", "",
                "3 tests completed, 1 failed", report(":test")), "the assertion is no second failing test");
    }

    // Contract: failed tasks that state no number of failures.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {":styleCheck", ":cleanTest", ":jacocoTestCoverageVerification", ":app:jar"})
    @DisplayName("is missing where another task failed beside one that has it")
    void otherFailedTask(String other) {
        assertFalse(everyFailureFiled("> Task :test FAILED", FAILING_TEST, "3 tests completed, 1 failed", "",
                "> Task " + other + " FAILED", COMPILE_ERROR, "1 error", report(":test", other)),
                "a task that states no number has no evidence");
    }

    @Test
    @DisplayName("is missing where a failure names no task")
    void failureWithoutATask() {
        var compile = List.of("> Task :compileJava FAILED", COMPILE_ERROR, "1 error", report(":compileJava"));
        var log = String.join("\n", compile);

        assertAll("a report beside a complete task",
                () -> assertTrue(everyFailureFiled(log), "the task alone has its evidence"),
                () -> assertFalse(everyFailureFiled(log, "* What went wrong:",
                        "A problem occurred configuring root project 'demo'."), "a cause without a task is a failure"),
                () -> assertFalse(everyFailureFiled(log, "* What went wrong:", ""),
                        "a cause that is cut off names no task"),
                () -> assertFalse(everyFailureFiled("* What went wrong:", log), "a cause a task line follows names none"),
                () -> assertFalse(everyFailureFiled("BUILD FAILED in 4s"), "a log that names no failed task"));
    }

    @Test
    @DisplayName("is missing where two failures are filed as one diagnostic")
    void equalLinesOfTwoModules() {
        assertFalse(everyFailureFiled("> Task :a:test FAILED", FAILING_TEST, "1 test completed, 1 failed", "",
                "> Task :b:test FAILED", FAILING_TEST, "1 test completed, 1 failed", report(":a:test", ":b:test")),
                "one of two equal lines is not filed");
    }
}
