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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

/**
 * Whether the pyproject parser filed a diagnostic for every failure the log states
 * ({@link ParsedBuild#everyFailureFiled()}).
 * <p>
 * One log holds the output of pytest, mypy and ruff, and each of them states how many failures it found. The number of
 * each tool is compared with the lines filed for that tool:
 * <ul>
 * <li>pytest: the {@code failed} and the {@code error} counts of its count lines
 * ({@code 1 failed, 5 passed, 1 error in 2.10s}), each with the filed entries of its kind; a session that printed no
 * count line did not end;</li>
 * <li>mypy: {@code Found N errors in M files};</li>
 * <li>ruff: {@code Found N errors.}</li>
 * </ul>
 * A count line without filed lines, and filed lines without a count line, are two numbers that differ. Two failures that
 * leave one diagnostic are one filed line too few. A line that starts as a count of errors and has the form of neither
 * mypy nor ruff counts for nobody, and a failure that no count includes (an internal error of pytest, a run a test or
 * the user ended, an unreached coverage threshold, a file or a configuration a tool could not read, a file to reformat,
 * a finding of unittest, pylint or pyright) leaves the log without evidence. A tool whose output has none of these forms
 * is not seen.
 *
 * @since 0.1
 */
@UtilityClass
class PythonFailureEvidence {

    private static final String SESSION_BANNER = " test session starts ";

    private static final Pattern MYPY_COUNT = Pattern.compile("^Found (\\d+) errors? in \\d+ files?(?: \\(.*\\))?$");

    private static final Pattern RUFF_COUNT = Pattern.compile("^Found (\\d+) errors?\\.$");

    private static final Pattern ERROR_COUNT = Pattern.compile("^Found \\d+ errors?\\b");

    /** The end of a pytest count line; the quantifiers are possessive, as those of the parser's own summary pattern. */
    private static final Pattern RUN_TIME = Pattern.compile("\\bin\\s++[\\d.]++s");

    private static final Pattern PYTEST_COUNT_WORD =
            Pattern.compile("\\b(?:passed|failed|skipped|deselected|xfailed|xpassed|errors?|no tests ran)\\b");

    /** How a pytest count line starts, which keeps the message of a failing test from being read as one. */
    private static final Pattern PYTEST_COUNT_START = Pattern.compile("^=*+ *+(?:\\d|no tests ran\\b)");

    /** A failing count of a pytest count line; the number is missing where the word belongs to another count. */
    private static final Pattern PYTEST_FAILING = Pattern.compile("(?:\\b(\\d+) )?\\b(failed|errors?)\\b");

    /** What the tools print for a failure none of their counts includes. */
    private static final List<Pattern> UNCOUNTED = List.of(
            Pattern.compile("^INTERNALERROR"),
            Pattern.compile("^(?:ERROR|error): "),
            Pattern.compile("^(?:mypy|ruff|pytest): (?:error:|can't )"),
            Pattern.compile("^ruff failed\\b"),
            Pattern.compile("^There are no \\.py\\[i\\] files"),
            // the banner of a pytest run that ended early; the two that are left out stop at failures the run counts
            Pattern.compile("^!++ (?![\\w.]*(?:Interrupted: )?(?:stopping after \\d+ failures?|\\d+ errors? during collection) )"),
            Pattern.compile("^FAILED \\("),
            Pattern.compile("^[^:]++:\\d++:\\d++: [CRWEF]\\d{4}: "),
            Pattern.compile("^[1-9]\\d*+ errors?, \\d"),
            Pattern.compile("FAIL Required test coverage of "),
            Pattern.compile("^Coverage failure: "),
            Pattern.compile("^\\d+ files? would be reformatted"));

    /**
     * The diagnostics the parser filed, by the tool that reported them.
     *
     * @param mypy   the errors of mypy
     * @param ruff   the findings of ruff
     * @param pytest the failed and the errored tests of pytest
     */
    record Filed(List<Diagnostic> mypy, List<Diagnostic> ruff, List<Diagnostic> pytest) {

        private long pytestOf(Category category) {
            return pytest.stream().filter(diagnostic -> diagnostic.category() == category).count();
        }

        private boolean isEmpty() {
            return mypy.isEmpty() && ruff.isEmpty() && pytest.isEmpty();
        }
    }

    /**
     * @param lines the bounded log lines
     * @param filed the diagnostics the parser filed
     * @return whether each tool filed as many failures as it states, with at least one in all
     */
    static boolean isComplete(List<String> lines, Filed filed) {
        if (filed.isEmpty() || lines.stream().anyMatch(PythonFailureEvidence::isUncounted)) {
            return false;
        }
        return StatedCount.agrees(stated(lines, MYPY_COUNT), filed.mypy().size())
                && StatedCount.agrees(stated(lines, RUFF_COUNT), filed.ruff().size())
                && isPytestComplete(lines, filed);
    }

    private static boolean isUncounted(String line) {
        return UNCOUNTED.stream().anyMatch(pattern -> pattern.matcher(line).find())
                || ERROR_COUNT.matcher(line).find() && !MYPY_COUNT.matcher(line).matches()
                        && !RUFF_COUNT.matcher(line).matches();
    }

    private static List<String> stated(List<String> lines, Pattern count) {
        return lines.stream().map(count::matcher).filter(Matcher::matches).map(matcher -> matcher.group(1)).toList();
    }

    private static boolean isPytestComplete(List<String> lines, Filed filed) {
        var countLines = lines.stream().filter(PythonFailureEvidence::isPytestCountLine).toList();
        if (lines.stream().filter(line -> line.contains(SESSION_BANNER)).count() > countLines.size()) {
            return false;
        }
        var failed = new ArrayList<String>();
        var errors = new ArrayList<String>();
        for (var line : countLines) {
            Matcher matcher = PYTEST_FAILING.matcher(line);
            while (matcher.find()) {
                if (matcher.group(1) == null) {
                    return false;
                }
                ("failed".equals(matcher.group(2)) ? failed : errors).add(matcher.group(1));
            }
        }
        return StatedCount.agrees(failed, filed.pytestOf(Category.TEST_FAILURE))
                && StatedCount.agrees(errors, filed.pytestOf(Category.TEST_COLLECTION_ERROR));
    }

    private static boolean isPytestCountLine(String line) {
        Matcher word = PYTEST_COUNT_WORD.matcher(line);
        return PYTEST_COUNT_START.matcher(line).find() && word.find() && RUN_TIME.matcher(line).find(word.end());
    }
}
