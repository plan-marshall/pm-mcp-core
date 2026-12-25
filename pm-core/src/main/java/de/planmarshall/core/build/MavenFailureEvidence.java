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

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.build.BuildToolLines.MavenGoalLine;

/**
 * Whether a Maven log holds the failing tests of every project it names as one with failing tests.
 * <p>
 * The goal lines {@code Failed to execute goal … on project <project>: There are test failures.} of two projects are one
 * diagnostic, because they start alike. That loses nothing where the tests of each project are in the log. Surefire and
 * Failsafe end the tests of a project with a count line of the whole run, {@code Tests run: 13, Failures: 1, Errors: 0,
 * Skipped: 0}, at error level where a test failed. {@code failsafe:verify} started alone reads the results of an earlier
 * run and prints neither, so a project without such a line of the plugin that failed has no test in the log.
 * <p>
 * The line names neither its project nor its plugin; it belongs to the goal Maven started last, {@code ---
 * surefire:3.7.0:test (default-test) @ <project> ---}. Two kinds of log tie no line to a project and prove nothing: one
 * without these headers, as a quiet one, and that of a build with several threads, whose lines interleave. The execution
 * takes no part: a build can bind {@code failsafe:integration-test} and {@code failsafe:verify} under two names.
 *
 * @since 0.1
 */
@UtilityClass
class MavenFailureEvidence {

    private static final String ERROR_MARKER = "[ERROR]";

    /** What Maven and its daemon print, after the name of the builder, where a build has more than one thread. */
    private static final String SEVERAL_THREADS = " implementation with a thread count of ";

    private static final String GOAL_HEADER_START = "[INFO] --- ";

    /** The line with which Maven starts a goal in a project; the name of an execution can hold a parenthesis. */
    private static final Pattern GOAL_HEADER =
            Pattern.compile("^\\[INFO] --- (\\S++) \\(.*\\) @ (\\S++) ---$");

    /** The plugin of a goal, the third part from the end of its coordinates. */
    private static final Pattern PLUGIN = Pattern.compile("^(?:[^:\\s]++:)??([^:\\s]++):[^:\\s]++:[^:\\s]++(?:\\s|$)");

    /** The count line of a whole run; that of one test class goes on with its run time. */
    private static final Pattern FAILED_RUN = Pattern.compile(
            "^Tests run: \\d++, Failures: \\d++, Errors: \\d++, Skipped: \\d++(?:, Flakes: \\d++)?$");

    /**
     * The tests of one plugin in one project.
     *
     * @param project the project
     * @param runner  the plugin that runs or verifies them
     */
    private record TestRun(String project, String runner) {

        static Optional<TestRun> of(String project, String goal) {
            Matcher plugin = PLUGIN.matcher(goal);
            return plugin.find() ? MavenOutputParser.testRunner(plugin.group(1))
                    .map(runner -> new TestRun(project, runner)) : Optional.empty();
        }
    }

    /**
     * @param lines the bounded log lines
     * @return whether the log holds a failing count of a whole run for each project with failing tests, where it names
     *         more than one; the goal line of a single project is filed and needs none
     */
    static boolean everyFailingRunIsPrinted(List<String> lines) {
        List<MavenGoalLine> failed = lines.stream().map(MavenFailureEvidence::error).flatMap(Optional::stream)
                .map(BuildToolLines::goalWithFailingTests).flatMap(Optional::stream).toList();
        if (failed.stream().map(MavenGoalLine::project).distinct().count() < 2) {
            return true;
        }
        if (lines.stream().anyMatch(line -> line.contains(SEVERAL_THREADS))) {
            return false;
        }
        Set<TestRun> printed = printedFailingRuns(lines);
        return failed.stream()
                .allMatch(line -> TestRun.of(line.project(), line.goal()).filter(printed::contains).isPresent());
    }

    private static Set<TestRun> printedFailingRuns(List<String> lines) {
        var printed = new HashSet<TestRun>();
        var current = Optional.<TestRun>empty();
        for (var line : lines) {
            var stripped = line.strip();
            if (stripped.startsWith(GOAL_HEADER_START)) {
                Matcher header = GOAL_HEADER.matcher(stripped);
                current = header.find() ? TestRun.of(header.group(2), header.group(1)) : Optional.empty();
            } else if (error(line).filter(message -> FAILED_RUN.matcher(message).matches()).isPresent()) {
                current.ifPresent(printed::add);
            }
        }
        return printed;
    }

    private static Optional<String> error(String line) {
        var stripped = line.strip();
        return stripped.startsWith(ERROR_MARKER)
                ? Optional.of(stripped.substring(ERROR_MARKER.length()).strip())
                : Optional.empty();
    }
}
