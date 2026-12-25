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
import java.util.stream.Collectors;
import lombok.experimental.UtilityClass;

/**
 * Whether a Maven log holds the failing tests of every project it names as one with failing tests.
 * <p>
 * The goal lines {@code Failed to execute goal … on project <project>: There are test failures.} of two projects are one
 * diagnostic, because they start alike. That loses nothing where the tests of each project are in the log. Surefire and
 * Failsafe end the tests of a project with a count line of the whole run, {@code Tests run: 13, Failures: 1, Errors: 0,
 * Skipped: 0}, at error level where a test failed. {@code failsafe:verify} started alone reads the results of an earlier
 * run and prints neither, so a project without such a line has no test in the log. The line does not name its project;
 * it belongs to the one Maven named last where it started a goal, {@code --- surefire:3.7.0:test (default-test) @
 * <project> ---}. A log without these headers, as a quiet one, ties no line to a project and proves nothing.
 *
 * @since 0.1
 */
@UtilityClass
class MavenFailureEvidence {

    private static final String ERROR_MARKER = "[ERROR]";

    /** The line with which Maven starts a goal in a project. */
    private static final Pattern GOAL_HEADER = Pattern.compile("^\\[INFO] --- \\S++ \\([^)]*+\\) @ (\\S++) ---$");

    /** The count line of a whole run; that of one test class goes on with its run time. */
    private static final Pattern FAILED_RUN = Pattern.compile(
            "^Tests run: \\d++, Failures: \\d++, Errors: \\d++, Skipped: \\d++(?:, Flakes: \\d++)?$");

    /**
     * @param lines the bounded log lines
     * @return whether the log holds a failing count of a whole run for each project with failing tests, where it names
     *         more than one; the goal line of a single project is filed and needs none
     */
    static boolean everyFailingRunIsPrinted(List<String> lines) {
        var named = lines.stream().map(MavenFailureEvidence::error).flatMap(Optional::stream)
                .map(BuildToolLines::projectWithFailingTests).flatMap(Optional::stream).collect(Collectors.toSet());
        return named.size() < 2 || projectsWithAFailedRun(lines).containsAll(named);
    }

    private static Set<String> projectsWithAFailedRun(List<String> lines) {
        var projects = new HashSet<String>();
        var current = Optional.<String> empty();
        for (var line : lines) {
            Matcher header = GOAL_HEADER.matcher(line);
            if (header.find()) {
                current = Optional.of(header.group(1));
            } else if (error(line).filter(message -> FAILED_RUN.matcher(message).matches()).isPresent()) {
                current.ifPresent(projects::add);
            }
        }
        return projects;
    }

    private static Optional<String> error(String line) {
        return line.startsWith(ERROR_MARKER) ? Optional.of(line.substring(ERROR_MARKER.length()).strip())
                : Optional.empty();
    }
}
