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
 * console output and one that warns about the configuration ({@code ● Validation Warning:},
 * {@code ● Deprecation Warning:}) are no failures: the parser files none of them ({@link #isOutput}), and a failing test
 * that has such a title is filed and counts for neither number, so its log has no evidence.
 * <p>
 * Two failing tests that leave one diagnostic are one filed test too few. A failure Jest prints in a line of its own, as
 * a missed coverage threshold ({@code Jest: "global" coverage threshold for lines (80%) not met: 75%}) or a global
 * teardown that failed ({@code Error: Jest: Got error running globalTeardown - …}), is counted nowhere, so a log with such
 * a line has no evidence. Neither has one with {@code No tests found, exiting with code 1}, nor one whose {@code
 * Snapshots:} line names an obsolete snapshot: Jest ends such a run with an error although no test failed.
 * <p>
 * A run that ended before its last suite has no evidence either. Each {@code Test Suites:} line states the suites that
 * failed, were skipped and passed and their total, so a line whose parts are not its total names suites that did not
 * run ({@code 1 failed, 1 of 3 total} after {@code --bail}), and the tests of those are stated nowhere. Jest leaves the
 * skipped suites out of the number before {@code of}, so {@code 1 failed, 1 skipped, 4 passed, 5 of 6 total} is a whole
 * run.
 *
 * @since 0.1
 */
@UtilityClass
class JestFailureEvidence {

    /** The title of the block of a suite that failed before it ran a test. */
    static final String SUITE_FAILED_TO_RUN = "Test suite failed to run";

    /** The title of the block of what a suite wrote to the console. */
    private static final String CONSOLE = "Console";

    /**
     * The titles of the blocks that hold no failure: what a suite wrote to the console, an unknown option and a
     * deprecated one.
     */
    private static final Set<String> NO_FAILURE =
            Set.of(CONSOLE, "Validation Warning:", "Deprecation Warning:");

    /** The first line of a block of console output, the call that wrote it and nothing else: {@code console.log}. */
    private static final Pattern CONSOLE_CALL = Pattern.compile("^\\s*+console\\.\\w++\\s*+$");

    private static final Pattern JEST_MESSAGE = Pattern.compile("^\\s*+(?:Error: )?Jest: ");

    private static final Pattern OBSOLETE_SNAPSHOT = Pattern.compile("^\\s*+Snapshots:.*\\bobsolete\\b");

    private static final Pattern NO_TESTS_FOUND = Pattern.compile("^\\s*+No tests found, exiting with code 1\\b");

    /** A {@code Test Suites:} line behind its prefix: the failed, the skipped and the passed suites and their total. */
    private static final Pattern SUITES = Pattern.compile(
            "^\\s*+(?:(\\d++) failed, )?(?:(\\d++) skipped, )?(?:(\\d++) passed, )?(?:\\d++ of )?(\\d++) total$");

    /**
     * @param title the title of a block
     * @return whether a block of that title states a failure
     */
    static boolean isFailure(String title) {
        return !NO_FAILURE.contains(title);
    }

    /**
     * Whether a block is output of the run and states no failure. The title alone does not say that, because a test can
     * be named as such a block is: console output is a block whose first line is the call that wrote it and nothing
     * else, and a warning about the configuration starts its line, while Jest indents the title of a failing test. A
     * failing test named {@code Console} whose message has such a call alone in its first line is taken for output; the
     * log then gives no evidence, because it filed one failure less than it states.
     *
     * @param title       the title of the block
     * @param startsALine whether the marker of the block is the first character of its line
     * @param body        the lines below the title
     * @return whether the block is console output or a warning about the configuration
     */
    static boolean isOutput(String title, boolean startsALine, List<String> body) {
        if (isFailure(title)) {
            return false;
        }
        return CONSOLE.equals(title)
                ? body.stream().findFirst().filter(line -> CONSOLE_CALL.matcher(line).matches()).isPresent()
                : startsALine;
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
        if (suiteLines.size() != startingWith(lines, JestOutputParser.TESTS_PREFIX).size()) {
            return false;
        }
        var stated = new ArrayList<String>();
        for (var line : suiteLines) {
            Matcher matcher = SUITES.matcher(line.substring(JestOutputParser.SUITES_PREFIX.length()));
            if (!matcher.matches() || !everySuiteRan(matcher)) {
                return false;
            }
            if (matcher.group(1) != null) {
                stated.add(matcher.group(1));
            }
        }
        long suites = failures.stream().map(Diagnostic::file).filter(Objects::nonNull).distinct().count();
        return StatedCount.agrees(stated, suites);
    }

    /** Whether the failed, the skipped and the passed suites of a line are as many as its total. */
    private static boolean everySuiteRan(Matcher suites) {
        try {
            long parts = 0;
            for (int group = 1; group <= 3; group++) {
                parts = Math.addExact(parts, suites.group(group) == null ? 0 : Long.parseLong(suites.group(group)));
            }
            return parts == Long.parseLong(suites.group(4));
        } catch (NumberFormatException | ArithmeticException _) {
            return false;
        }
    }

    private static List<String> startingWith(List<String> lines, String prefix) {
        return lines.stream().map(String::strip).filter(line -> line.startsWith(prefix)).toList();
    }
}
