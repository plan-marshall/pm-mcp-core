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

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import lombok.experimental.UtilityClass;

/**
 * Whether a Maven log holds the failing tests of every project it names as one with failing tests.
 * <p>
 * The goal lines {@code Failed to execute goal … on project <project>: There are test failures.} of two projects are one
 * diagnostic, because they start alike. That loses nothing where the tests of each project are in the log. Surefire and
 * Failsafe end the tests of a project with a count line of the whole run, {@code Tests run: 13, Failures: 1, Errors: 0,
 * Skipped: 0}, at error level where a test failed. {@code failsafe:verify} started alone reads the results of an earlier
 * run and prints neither, so a log with fewer of these lines than projects is missing the tests of one.
 *
 * @since 0.1
 */
@UtilityClass
class MavenFailureEvidence {

    private static final String ERROR_MARKER = "[ERROR]";

    /** The count line of a whole run; that of one test class goes on with its run time. */
    private static final Pattern FAILED_RUN = Pattern.compile(
            "^Tests run: \\d++, Failures: \\d++, Errors: \\d++, Skipped: \\d++(?:, Flakes: \\d++)?$");

    /**
     * @param lines the bounded log lines
     * @return whether the log holds a failing count of a whole run for each project with failing tests, where it names
     *         more than one; the goal line of a single project is filed and needs none
     */
    static boolean everyFailingRunIsPrinted(List<String> lines) {
        var errors = lines.stream().filter(line -> line.startsWith(ERROR_MARKER))
                .map(line -> line.substring(ERROR_MARKER.length()).strip()).toList();
        long projects = errors.stream().map(BuildToolLines::projectWithFailingTests).flatMap(Optional::stream)
                .distinct().count();
        return projects < 2 || errors.stream().filter(line -> FAILED_RUN.matcher(line).matches()).count() >= projects;
    }
}
