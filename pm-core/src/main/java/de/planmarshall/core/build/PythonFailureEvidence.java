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
 * ({@code 1 failed, 5 passed, 1 error in 2.10s}), each with the filed entries of its kind; a session with no count line
 * after its banner did not end. A banner in the captured output of a test counts as one too: the log does not say where
 * captured output ends, and to skip it could hide a session that broke off;</li>
 * <li>mypy: {@code Found N errors in M files};</li>
 * <li>ruff: {@code Found N errors.}</li>
 * </ul>
 * A count line without filed lines, and filed lines without a count line, are two numbers that differ. Two failures that
 * leave one diagnostic are one filed line too few. A line that starts as a count of errors and has the form of neither
 * mypy nor ruff counts for nobody, and a failure that no count includes (an internal error of pytest, a run a test or
 * the user ended, a run that found no test, deselected all or states only skips, an unreached coverage threshold, a file or a
 * configuration a tool could not read, a file to reformat, a finding of unittest, pylint or pyright) leaves the log
 * without evidence. A tool whose output has none of these forms is not seen.
 * <p>
 * A run that broke off leaves the log without evidence as well, because the tests it did not reach are stated nowhere:
 * <ul>
 * <li>pytest that could not load a {@code conftest.py} ({@code ImportError while loading conftest '…'}), which prints
 * neither a banner nor a count;</li>
 * <li>an interpreter that does not find the tool ({@code <interpreter>: No module named pytest}, and so for mypy and
 * ruff);</li>
 * <li>an interpreter that died ({@code Fatal Python error: …}), a line that follows the progress dots of a quiet run or
 * the file name of a verbose one, so it is looked for anywhere in a line. A test that prints such a line gives up the
 * evidence of its log;</li>
 * <li>pytest stopped by an option after its first failures ({@code !!! stopping after N failures !!!}, and the form of
 * {@code pytest-xdist}): the count line of such a run agrees with what is filed, and the tests behind the stop did not
 * run.</li>
 * </ul>
 * A collection that was interrupted ({@code Interrupted: N errors during collection}) keeps its evidence: pytest counts
 * each file it could not collect as an error and files it, and it ran no test at all. That is the limit of this rule:
 * the tests of the files that were collected did not run either, and the log names none of them.
 *
 * @since 0.1
 */
@UtilityClass
class PythonFailureEvidence {

    private static final Pattern SESSION_BANNER = Pattern.compile("^=++ test session starts\\b");

    private static final Pattern MYPY_COUNT = Pattern.compile("^Found (\\d+) errors? in \\d+ files?(?: \\(.*\\))?$");

    private static final Pattern RUFF_COUNT = Pattern.compile("^Found (\\d+) errors?\\.$");

    private static final Pattern ERROR_COUNT = Pattern.compile("^Found \\d+ errors?\\b");

    /** The end of a pytest count line; the quantifiers are possessive, as those of the parser's own summary pattern. */
    private static final Pattern RUN_TIME = Pattern.compile("\\bin\\s++[\\d.]++s");

    private static final Pattern PYTEST_COUNT_WORD =
            Pattern.compile("\\b(?:passed|failed|skipped|deselected|xfailed|xpassed|errors?|no tests ran)\\b");

    /** How a pytest count line starts, which keeps the message of a failing test from being read as one. */
    private static final Pattern PYTEST_COUNT_START = Pattern.compile("^=*+ *+(?:\\d|no tests ran\\b)");

    /**
     * The counts that show that a pytest run found a test. One that found none ends with an error, also where its only
     * module skips itself, which prints {@code 1 skipped} as a skipped test does.
     */
    private static final Pattern PYTEST_FOUND =
            Pattern.compile("\\b(?:passed|failed|xfailed|xpassed|errors?)\\b");

    /** A failing count of a pytest count line; the number is missing where the word belongs to another count. */
    private static final Pattern PYTEST_FAILING = Pattern.compile("(?:\\b(\\d+) )?\\b(failed|errors?)\\b");

    /** What the tools print for a failure none of their counts includes. */
    private static final List<Pattern> UNCOUNTED = List.of(
            Pattern.compile("^INTERNALERROR"),
            Pattern.compile("^(?:ERROR|error): "),
            Pattern.compile("^(?:mypy|ruff|pytest): (?:error:|can't )"),
            Pattern.compile("^ruff failed\\b"),
            Pattern.compile("^There are no \\.py\\[i\\] files"),
            Pattern.compile("^FAILED \\("),
            Pattern.compile("^NO TESTS RAN\\b"),
            Pattern.compile("^[^:]++:\\d++:\\d++: [CRWEF]\\d{4}: "),
            Pattern.compile("^[1-9]\\d*+ errors?, \\d"),
            Pattern.compile("FAIL Required test coverage of "),
            Pattern.compile("^Coverage failure: "),
            Pattern.compile("^\\d+ files? would be reformatted"),
            Pattern.compile("^ImportError while loading conftest "),
            Pattern.compile(": No module named (?:pytest|mypy|ruff)$"),
            Pattern.compile("Fatal Python error: "));

    /** The banner of a pytest run that ended early. */
    private static final Pattern STOPPED = Pattern.compile("^!++ ");

    /**
     * The one reason to end early that is a failure the run counts completely, as the whole banner: a test can end the
     * run in the same words, which its banner names after the exception. A run an option stopped after its first
     * failures is none: the tests behind the stop did not run.
     */
    private static final Pattern STOPPED_AT_A_FAILURE =
            Pattern.compile("^!++ Interrupted: \\d++ errors? during collection !++$");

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
        if (filed.isEmpty() || lines.stream().anyMatch(PythonFailureEvidence::statesAFailureOutsideTheCounts)) {
            return false;
        }
        return StatedCount.agrees(stated(lines, MYPY_COUNT), filed.mypy().size())
                && StatedCount.agrees(stated(lines, RUFF_COUNT), filed.ruff().size())
                && isPytestComplete(lines, filed);
    }

    /**
     * Whether a line states a failure that none of the counts of mypy, ruff and pytest includes: an error of a tool
     * itself, a tool or an interpreter that ended before it counted, a run that an option stopped. Such a line takes
     * the evidence from a log.
     *
     * @param line one line of the log
     * @return whether the line states such a failure
     */
    static boolean statesAFailureOutsideTheCounts(String line) {
        return UNCOUNTED.stream().anyMatch(pattern -> pattern.matcher(line).find())
                || STOPPED.matcher(line).find() && !STOPPED_AT_A_FAILURE.matcher(line).find()
                || ERROR_COUNT.matcher(line).find() && !MYPY_COUNT.matcher(line).matches()
                && !RUFF_COUNT.matcher(line).matches();
    }

    private static List<String> stated(List<String> lines, Pattern count) {
        return lines.stream().map(count::matcher).filter(Matcher::matches).map(matcher -> matcher.group(1)).toList();
    }

    private static boolean isPytestComplete(List<String> lines, Filed filed) {
        if (!everySessionEnded(lines)) {
            return false;
        }
        var failed = new ArrayList<String>();
        var errors = new ArrayList<String>();
        for (var line : lines.stream().filter(PythonFailureEvidence::isPytestCountLine).toList()) {
            if (!PYTEST_FOUND.matcher(line).find()) {
                return false;
            }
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

    /** Whether a count line follows the banner of each session, before the banner of the next one. */
    private static boolean everySessionEnded(List<String> lines) {
        boolean open = false;
        for (var line : lines) {
            if (SESSION_BANNER.matcher(line).find()) {
                if (open) {
                    return false;
                }
                open = true;
            } else if (open && isPytestCountLine(line)) {
                open = false;
            }
        }
        return !open;
    }

    /**
     * Whether a line takes the meaning from the line of a clean check beside it: it states a failure outside every
     * count ({@link #statesAFailureOutsideTheCounts(String)}), or it is a count line of pytest with a failed test or
     * an error, which a run without short-summary rows leaves as its only trace.
     *
     * @param line one line of the log
     * @return whether the log of this line holds a failure, filed or not
     */
    static boolean statesAFailure(String line) {
        return statesAFailureOutsideTheCounts(line)
                || isPytestCountLine(line) && PYTEST_FAILING.matcher(line).find();
    }

    private static boolean isPytestCountLine(String line) {
        Matcher word = PYTEST_COUNT_WORD.matcher(line);
        return PYTEST_COUNT_START.matcher(line).find() && word.find() && RUN_TIME.matcher(line).find(word.end());
    }
}
