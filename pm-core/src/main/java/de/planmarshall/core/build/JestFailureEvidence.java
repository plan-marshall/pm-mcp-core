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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * Whether the Jest parser filed a diagnostic for every failure the log states ({@link ParsedBuild#everyFailureFiled()}).
 * <p>
 * Jest states the failing tests in its {@code Tests:} lines and the failing suites in its {@code Test Suites:} lines. The
 * parser files a block per failing test and one per suite that failed to run, so both numbers are compared with what was
 * filed: the tests with the blocks that name a test, the suites with the files that hold a filed failure. A block of
 * console output and one that warns about the configuration are filed as well and are no failures, so they count for
 * neither.
 * <p>
 * Two failing tests that leave one diagnostic are one filed test too few. A failure Jest prints in a line of its own, as
 * a missed coverage threshold ({@code Jest: "global" coverage threshold for lines (80%) not met: 75%}) or a global
 * teardown that failed ({@code Error: Jest: Got error running globalTeardown - …}), is counted nowhere, so a log with such
 * a line has no evidence. Neither has one with {@code No tests found, exiting with code 1}, nor one whose {@code
 * Snapshots:} line names an obsolete snapshot: Jest ends such a run with an error although no test failed.
 *
 * @since 0.1
 */
@UtilityClass
class JestFailureEvidence {

    /** The title of the block of a suite that failed before it ran a test. */
    static final String SUITE_FAILED_TO_RUN = "Test suite failed to run";

    /** The titles of the blocks that hold no failure: what a suite wrote to the console, and an unknown option. */
    private static final Set<String> NO_FAILURE = Set.of("Console", "Validation Warning:");

    private static final Pattern JEST_MESSAGE = Pattern.compile("^\\s*+(?:Error: )?Jest: ");

    private static final Pattern OBSOLETE_SNAPSHOT = Pattern.compile("^\\s*+Snapshots:.*\\bobsolete\\b");

    private static final Pattern NO_TESTS_FOUND = Pattern.compile("^\\s*+No tests found, exiting with code 1\\b");

    private static final Pattern FAILED = Pattern.compile("\\b(\\d+) failed\\b");

    private static final Pattern TOTAL = Pattern.compile("\\b\\d+ total\\b");

    /**
     * @param title the title of a block
     * @return whether a block of that title states a failure
     */
    static boolean isFailure(String title) {
        return !NO_FAILURE.contains(title);
    }

    /**
     * @param lines      the bounded log lines
     * @param filed      the diagnostics the parser filed
     * @param testCounts the counts the {@code Tests:} lines supplied, or {@code null} when the log has none
     * @return whether the filed failing tests and suites are as many as the log states, with at least one
     */
    static boolean isComplete(List<String> lines, List<Diagnostic> filed, @Nullable TestCounts testCounts) {
        var failures = filed.stream().filter(diagnostic -> isFailure(diagnostic.message())).toList();
        if (failures.isEmpty() || !(testCounts instanceof TestCounts.Measured measured)
                || lines.stream().anyMatch(JestFailureEvidence::isUncounted)) {
            return false;
        }
        long failingTests = failures.stream()
                .filter(diagnostic -> !SUITE_FAILED_TO_RUN.equals(diagnostic.message())).count();
        return failingTests == measured.failed() && everySuiteIsFiled(lines, failures);
    }

    private static boolean isUncounted(String line) {
        return JEST_MESSAGE.matcher(line).find() || OBSOLETE_SNAPSHOT.matcher(line).find()
                || NO_TESTS_FOUND.matcher(line).find();
    }

    private static boolean everySuiteIsFiled(List<String> lines, List<Diagnostic> failures) {
        var suiteLines = startingWith(lines, JestOutputParser.SUITES_PREFIX);
        if (suiteLines.size() != startingWith(lines, JestOutputParser.TESTS_PREFIX).size()
                || !suiteLines.stream().allMatch(line -> TOTAL.matcher(line).find())) {
            return false;
        }
        var stated = new ArrayList<String>();
        for (var line : suiteLines) {
            Matcher matcher = FAILED.matcher(line);
            if (matcher.find()) {
                stated.add(matcher.group(1));
            }
        }
        long suites = failures.stream().map(Diagnostic::file).filter(Objects::nonNull).distinct().count();
        return StatedCount.agrees(stated, suites);
    }

    private static List<String> startingWith(List<String> lines, String prefix) {
        return lines.stream().map(String::strip).filter(line -> line.startsWith(prefix)).toList();
    }
}
