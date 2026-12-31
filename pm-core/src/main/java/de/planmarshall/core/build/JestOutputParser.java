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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The native parse of a Jest test log, ported from {@code build-npm/_npm_parse_jest.py}.
 * <p>
 * The scanner follows Jest's report shape: a {@code FAIL <suite>} header names the file, a {@code ● <test name>} marker
 * opens a test block, the lines below it are its report, and a blank line after a stack frame closes the block. The
 * file is the path alone, without the run time Jest prints behind it for a slow suite ({@code (5.213 s)}). Each
 * closed block is a {@link Category#TEST_FAILURE} diagnostic carrying the suite, the line of the first stack frame and
 * the collected frames. The {@code Tests:} summary line supplies the counts, in the order Jest prints its parts: failed,
 * skipped, to-do, passed and the total. A to-do test did not run, so it counts as a skipped one.
 * <p>
 * A successful run whose summary reports at least one passed test and no failed test is the tool's positive success
 * marker ({@link #printsPassingSummary}). An unreadable or {@link TestCounts.Unmeasured unmeasured} summary, a measured
 * zero, an all-skipped run, a printed failing test or suite count and a filed diagnostic all keep the marker
 * {@code false}.
 * <p>
 * A block that states no failure is not filed: what a suite wrote to the console ({@code ● Console}) and a warning about
 * the configuration ({@code ● Validation Warning:}, {@code ● Deprecation Warning:}). A passing run that prints one keeps
 * its status and its marker. The original files them as failing tests, so this is a deliberate change (ADR
 * {@code core-build/003}, amended 2026-12-28); {@link JestFailureEvidence} holds the rule.
 * <p>
 * Two further behaviours are deliberate changes against it (ADR {@code core-build/003}): the original reads the first
 * {@code Tests:} block only, and it trusts the block's {@code total} over its parts. This port sums every block of a
 * multi-package run, and a block whose total is not the sum of its parts makes the population
 * {@link TestCounts.Unmeasured} rather than a figure that silently disagrees with itself. A count too large for a
 * {@code long}, or counts whose sum overflows a {@code long}, leave the population {@link TestCounts.Unmeasured} as well,
 * so a wrapped sum never reads as a measured population, and a failed count too large for a {@code long} is still a
 * printed failing count, so the status is red.
 * <p>
 * The parse says that it filed every failure ({@link ParsedBuild#everyFailureFiled()}) by the count of failing tests and
 * suites ({@link JestFailureEvidence}), in a whole log that carries no marker of another tool of the npm family. The
 * lines npm prints after the failed script of a workspace are no such marker ({@link NpmScriptFailure}); a chain of
 * commands that Jest is not the last link of takes the evidence away ({@link NpmCommandChain}).
 * <p>
 * Every line is cut at {@link BuildLogText#MAX_LINE_LENGTH} characters by {@link BuildLogText#boundLines(String)} before
 * any pattern sees it, at the one entry both {@code parse} overloads share (ADR {@code core-build/007}).
 * <p>
 * The parse also records the modules the log says it examined: the module label of every {@code PASS} or {@code FAIL}
 * suite header, the same derivation the skipped tests use (ADR {@code core-build/018}). A log with no suite header — a
 * summary alone — records no module, so the population is {@link ExaminedPopulation.Unknown} (ADR {@code
 * core-build/019}).
 *
 * @since 0.1
 */
@UtilityClass
public class JestOutputParser {

    private static final String TEST_MARKER = "●";

    static final String TESTS_PREFIX = "Tests:";

    static final String SUITES_PREFIX = "Test Suites:";

    private static final String STACK_FRAME = "at ";

    /** Jest's verbose line for a test it skipped, {@code ○ skipped <name>}. */
    private static final String SKIPPED_MARKER = "○ skipped";

    private static final String EMPTY_SUITE_MARKER = "must contain at least one test";

    private static final String PASS_PREFIX = "PASS";

    /** Jest's suite header, {@code PASS <path>}, optionally followed by its timing in parentheses. */
    private static final Pattern SUITE_HEADER = Pattern.compile("^\\s*(?:PASS|FAIL)\\s+(\\S+)(?:\\s+\\(.*\\))?\\s*$");

    @SuppressWarnings("java:S8786") // ported pattern; the fixtures pin its behaviour, a rewrite risks a silent change
    private static final Pattern FAIL_HEADER = Pattern.compile("^\\s*FAIL\\s+(.+)$");

    /** The run time Jest prints behind the path of a slow suite, without its parentheses: {@code 5.213 s}. */
    private static final Pattern SUITE_RUN_TIME = Pattern.compile("^\\d++(?:\\.\\d++)?+ m?s$");

    private static final Pattern STACK_LOCATION = Pattern.compile(":(\\d+):\\d+\\)?$");

    /** The failed count of a summary line, read independently of the full summary pattern. */
    private static final Pattern FAILED_COUNT = Pattern.compile("\\b(\\d+) failed\\b");

    @SuppressWarnings({"java:S5843", "java:S8786"}) // ported pattern; the fixtures pin its behaviour
    private static final Pattern SUMMARY =
            Pattern.compile("Tests:\\s+(?:(\\d+)\\s+failed,\\s+)?(?:(\\d+)\\s+skipped,\\s+)?(?:(\\d+)\\s+todo,\\s+)?"
                    + "(?:(\\d+)\\s+passed,\\s+)?(\\d+)\\s+total");

    /**
     * Parses a Jest test log.
     *
     * @param logText the log text as the caller holds it; ANSI escape sequences are stripped here
     * @return the parsed build
     * @throws NullPointerException if the log text is null
     */
    public static ParsedBuild parse(String logText) {
        return parse(logText, false);
    }

    /**
     * Parses a Jest test log whose text may be the tail of a log a read cut. The diagnostics are the same as those of
     * {@link #parse(String)}; a cut text never says that every failure is filed
     * ({@link ParsedBuild#everyFailureFiled()}), because the lost head can hold another one.
     *
     * @param logText the log text as the caller holds it; ANSI escape sequences are stripped here
     * @param cut     whether the text is the tail alone of a log the read cut
     * @return the parsed build
     * @throws NullPointerException if the log text is null
     */
    public static ParsedBuild parse(String logText, boolean cut) {
        Objects.requireNonNull(logText, "logText");
        return parseStripped(BuildLogText.stripAnsi(logText), cut);
    }

    /**
     * Reads and parses a Jest test log.
     *
     * @param logFile the file to read
     * @return the parsed build
     */
    public static ParsedBuild parse(Path logFile) {
        var read = BuildLogText.readLog(logFile);
        return parseStripped(read.text(), read.cut());
    }

    private static ParsedBuild parseStripped(String logText, boolean cut) {
        List<String> lines = withoutCarriageReturns(List.of(BuildLogText.boundLines(logText).split("\n", -1)));
        Blocks blocks = extractBlocks(lines);
        List<Diagnostic> diagnostics = List.copyOf(blocks.filed.values());
        TestCounts testCounts = extractTestCounts(lines).orElse(null);
        BuildStatus status = diagnostics.isEmpty() && !printsFailedSummary(lines)
                ? BuildStatus.SUCCESS : BuildStatus.FAILURE;
        boolean successMarker = printsPassingSummary(status, testCounts);
        return ParsedBuild.builder().diagnostics(diagnostics).status(status).successMarker(successMarker)
                .testCounts(testCounts)
                .noTestsRan(ParsedBuild.noTestsRanFrom(status, successMarker, testCounts, false))
                .skippedTests(skippedTests(lines))
                .examinedPopulation(ExaminedPopulation.of(examinedModules(lines)))
                .everyFailureFiled(!cut && !blocks.lost && NpmTool.JEST.readsTheWholeRun(logText)
                        && JestFailureEvidence.isComplete(lines, diagnostics, testCounts))
                .build();
    }

    /**
     * Reads the modules the log says Jest examined: each {@code PASS} suite header, and each {@code FAIL} suite header
     * whose block did not fail to load/run before executing any test (never {@code Test suite failed to run},
     * empty-suite errors, an output block ({@code ● Console}, the warnings) alone, or a {@code FAIL} header with zero
     * executed test evidence); each suite's module label is its first non-empty path segment via
     * {@link SkippedTest#moduleOf(String)} (ADR {@code core-build/018}). A log with no examined suite header names no
     * module, so the population is {@link ExaminedPopulation.Unknown}; a source-file inventory is not derivable from a
     * Jest log and is not faked (ADR {@code core-build/019}).
     *
     * @param lines the bounded log lines
     * @return the module labels the log named, in log order
     */
    static List<String> examinedModules(List<String> lines) {
        var modules = new ArrayList<String>();
        var pending = new PendingFailState();
        for (String line : lines) {
            String stripped = line.strip();
            Matcher header = SUITE_HEADER.matcher(line);
            if (header.matches()) {
                pending.endSuite(modules);
                String module = SkippedTest.moduleOf(header.group(1));
                if (stripped.startsWith(PASS_PREFIX)) {
                    modules.add(module);
                } else {
                    pending.start(module);
                }
                continue;
            }
            pending.observeBodyLine(line, modules);
        }
        pending.endSuite(modules);
        return List.copyOf(modules);
    }

    private static final class PendingFailState {
        private final List<String> unverifiedInRun = new ArrayList<>();
        private @Nullable String module;
        private boolean sawExecutedTest;
        private boolean rejected;
        private boolean sawBlock;
        private boolean inBlock;
        private @Nullable String blockTitle;
        private boolean blockStartsALine;
        private @Nullable String blockFirstLine;

        private void start(String failedModule) {
            module = failedModule;
            sawExecutedTest = false;
            rejected = false;
            sawBlock = false;
            inBlock = false;
            blockTitle = null;
            blockFirstLine = null;
        }

        private void observeBodyLine(String line, List<String> modules) {
            String stripped = line.strip();
            if (module != null && stripped.startsWith(TEST_MARKER)) {
                finalizeBlock();
                sawBlock = true;
                inBlock = true;
                blockTitle = stripped.substring(TEST_MARKER.length()).strip();
                blockStartsALine = line.startsWith(TEST_MARKER);
                blockFirstLine = null;
            } else if (stripped.startsWith(TESTS_PREFIX)) {
                finalizeBlock();
                endSuite(modules);
                if (hasExecutedFailedTests(stripped)) {
                    modules.addAll(unverifiedInRun);
                }
                unverifiedInRun.clear();
            } else if (module != null && stripped.startsWith(SUITES_PREFIX)) {
                finalizeBlock();
                endSuite(modules);
            } else if (inBlock) {
                if (blockFirstLine == null && !stripped.isEmpty()) {
                    blockFirstLine = stripped;
                }
            } else if (module != null && !sawExecutedTest && isSuiteLoadErrorLine(stripped)) {
                rejected = true;
            }
        }

        private void finalizeBlock() {
            if (!inBlock) {
                return;
            }
            inBlock = false;
            String title = blockTitle;
            boolean startsALine = blockStartsALine;
            List<String> body = blockFirstLine == null ? List.of() : List.of(blockFirstLine);
            blockTitle = null;
            blockFirstLine = null;
            if (title == null) {
                return;
            }
            if (JestFailureEvidence.SUITE_FAILED_TO_RUN.equals(title)) {
                if (!sawExecutedTest) {
                    rejected = true;
                }
            } else if (!JestFailureEvidence.isOutput(title, startsALine, body)) {
                sawExecutedTest = true;
            }
        }

        private void endSuite(List<String> modules) {
            finalizeBlock();
            if (module == null) {
                return;
            }
            if (!rejected) {
                if (sawExecutedTest) {
                    modules.add(module);
                } else if (!sawBlock) {
                    unverifiedInRun.add(module);
                }
            }
            module = null;
            sawExecutedTest = false;
            rejected = false;
            sawBlock = false;
        }

        private static boolean isSuiteLoadErrorLine(String stripped) {
            return JestFailureEvidence.SUITE_FAILED_TO_RUN.equals(stripped) || stripped.contains(EMPTY_SUITE_MARKER);
        }

        private static boolean hasExecutedFailedTests(String line) {
            Matcher matcher = SUMMARY.matcher(line);
            if (!matcher.find()) {
                return false;
            }
            try {
                long failed = parseCount(matcher.group(1));
                long skipped = skippedOrTodo(matcher);
                long passed = parseCount(matcher.group(4));
                long total = parseCount(matcher.group(5));
                return failed > 0 && skipped >= 0 && passed >= 0 && total > 0
                        && Math.addExact(Math.addExact(passed, failed), skipped) == total;
            } catch (ArithmeticException _) {
                return false;
            }
        }
    }

    /**
     * Reads Jest's verbose skipped lines, {@code ○ skipped <name>}, under the suite the preceding header names. Jest
     * prints no reason there, so the reason is {@code null}; a skipped line that stands before any suite header names no
     * module and is not recorded.
     *
     * @param lines the bounded log lines
     * @return the skipped tests in log order
     */
    private static List<SkippedTest> skippedTests(List<String> lines) {
        var skipped = new ArrayList<SkippedTest>();
        @Nullable String module = null;
        for (String line : lines) {
            String stripped = line.strip();
            Matcher header = SUITE_HEADER.matcher(line);
            if (header.matches()) {
                module = SkippedTest.moduleOf(header.group(1));
                continue;
            }
            if (module != null && stripped.startsWith(SKIPPED_MARKER)) {
                String name = stripped.substring(SKIPPED_MARKER.length()).strip();
                if (!name.isEmpty()) {
                    SkippedTest.recorded(module, name, null).ifPresent(skipped::add);
                }
            }
        }
        return List.copyOf(skipped);
    }

    /**
     * Whether the log printed Jest's passing summary: a successful status over a measured population with no failed
     * test and at least one passed test. A measured zero and an all-skipped run carry no passed test, so they are no
     * marker either.
     *
     * @param status     the status the tool printed
     * @param testCounts the counts the summary supplied, or {@code null} when it carried none
     * @return whether the passing summary is the positive success marker
     */
    private static boolean printsPassingSummary(BuildStatus status, @Nullable TestCounts testCounts) {
        return status == BuildStatus.SUCCESS && testCounts instanceof TestCounts.Measured measured
                && measured.failed() == 0 && measured.passed() > 0;
    }

    /** The failure blocks of a log: one diagnostic per block, by its deduplication key in log order. */
    private static final class Blocks {

        private final Map<String, Diagnostic> filed = new LinkedHashMap<>();

        /** Whether a failure left no diagnostic: its block has no body, or was dropped beside one of another content. */
        private boolean lost;

        private void add(@Nullable String file, @Nullable String titleLine, List<String> stack) {
            if (titleLine == null) {
                return;
            }
            String test = titleLine.strip().substring(TEST_MARKER.length()).strip();
            if (JestFailureEvidence.isOutput(test, titleLine.startsWith(TEST_MARKER), stack)) {
                return;
            }
            if (stack.isEmpty()) {
                lost |= JestFailureEvidence.isFailure(test);
                return;
            }
            String message = DiagnosticCollector.storedOrEmpty(test).orElse(NO_VISIBLE_NAME);
            Integer line = file == null ? null : stackLocation(stack).orElse(null);
            String stackTrace = String.join("\n", stack);
            var diagnostic = Diagnostic.builder().file(file).line(line).message(message)
                    .category(Category.TEST_FAILURE).severity(Severity.ERROR).stackTrace(stackTrace).build();
            var first = filed.putIfAbsent(DiagnosticCollector.key(diagnostic), diagnostic);
            lost |= first != null && !first.equals(diagnostic) && JestFailureEvidence.isFailure(message);
        }

        private static Optional<Integer> stackLocation(List<String> stack) {
            for (String frame : stack) {
                Matcher matcher = STACK_LOCATION.matcher(frame);
                if (matcher.find()) {
                    try {
                        return Optional.of(Integer.valueOf(matcher.group(1)));
                    } catch (NumberFormatException _) {
                        return Optional.empty();
                    }
                }
            }
            return Optional.empty();
        }
    }

    private static Blocks extractBlocks(List<String> lines) {
        var blocks = new Blocks();
        var stack = new ArrayList<String>();
        String currentFile = null;
        String currentTitle = null;
        boolean collecting = false;
        for (String line : lines) {
            Matcher fail = FAIL_HEADER.matcher(line);
            if (fail.matches()) {
                String file = withoutRunTime(fail.group(1).strip());
                currentFile = file.isBlank() ? null : file;
            } else if (line.strip().startsWith(TEST_MARKER)) {
                blocks.add(currentFile, currentTitle, stack);
                stack.clear();
                currentTitle = line;
                collecting = true;
            } else if (collecting) {
                String stripped = line.strip();
                if (!stripped.isEmpty()) {
                    stack.add(line);
                } else if (stack.stream().anyMatch(frame -> frame.contains(STACK_FRAME))) {
                    blocks.add(currentFile, currentTitle, stack);
                    stack.clear();
                    collecting = false;
                    currentTitle = null;
                }
            }
        }
        blocks.add(currentFile, currentTitle, stack);
        return blocks;
    }

    /**
     * The file of a suite header without the run time Jest prints behind the path of a slow suite,
     * {@code FAIL src/a.test.js (5.213 s)}. The run time is no part of the file: two runs of one failing suite take
     * another time. The end is read from the last opening parenthesis, so no pattern scans the header for it.
     *
     * @param header the stripped text behind {@code FAIL}
     * @return the path alone
     */
    private static String withoutRunTime(String header) {
        int open = header.lastIndexOf(" (");
        if (open < 0 || !header.endsWith(")")
                || !SUITE_RUN_TIME.matcher(header.substring(open + 2, header.length() - 1)).matches()) {
            return header;
        }
        return header.substring(0, open).stripTrailing();
    }

    /** The name of a Jest failure whose test name is only whitespace or invisible characters: still a failure. */
    private static final String NO_VISIBLE_NAME = "test failure (no visible name)";

    /**
     * Sums the {@code Tests:} blocks of the log. Every addition is exact ({@link Math#addExact(long, long)}): a count
     * too large for a {@code long}, a block whose parts overflow on the way to its total, or a sum over the blocks that
     * overflows a {@code long} leaves the population {@link TestCounts.Unmeasured}, so a wrapped sum never reads as a
     * measured population.
     *
     * @param lines the log lines
     * @return the summed counts, {@link TestCounts.Unmeasured} for an unreadable or inconsistent summary, or empty when
     *         the log carries no {@code Tests:} line
     */
    private static Optional<TestCounts> extractTestCounts(List<String> lines) {
        long passed = 0;
        long failed = 0;
        long skipped = 0;
        boolean found = false;
        boolean unreadSummary = lines.stream()
                .anyMatch(line -> line.strip().startsWith(TESTS_PREFIX) && !SUMMARY.matcher(line).find());
        try {
            for (String line : lines) {
                Matcher matcher = SUMMARY.matcher(line);
                while (matcher.find()) {
                    long blockFailed = parseCount(matcher.group(1));
                    long blockSkipped = skippedOrTodo(matcher);
                    long blockPassed = parseCount(matcher.group(4));
                    long blockTotal = parseCount(matcher.group(5));
                    if (blockPassed < 0 || blockFailed < 0 || blockSkipped < 0 || blockTotal < 0
                            || Math.addExact(Math.addExact(blockPassed, blockFailed), blockSkipped) != blockTotal) {
                        return Optional.of(TestCounts.unmeasured());
                    }
                    found = true;
                    passed = Math.addExact(passed, blockPassed);
                    failed = Math.addExact(failed, blockFailed);
                    skipped = Math.addExact(skipped, blockSkipped);
                }
            }
        } catch (ArithmeticException _) {
            return Optional.of(TestCounts.unmeasured());
        }
        if (!found && !unreadSummary) {
            return Optional.empty();
        }
        return Optional.of(unreadSummary ? TestCounts.unmeasured() : TestCounts.from(passed, failed, skipped, null));
    }

    /**
     * The tests of a {@code Tests:} line that did not run: its skipped and its to-do tests, which Jest counts
     * apart and which are both in its total.
     *
     * @param summary a match of the summary pattern
     * @return their sum, or {@code -1} when one of the two counts is too large for a {@code long}
     * @throws ArithmeticException if the sum overflows a {@code long}
     */
    private static long skippedOrTodo(Matcher summary) {
        long skipped = parseCount(summary.group(2));
        long todo = parseCount(summary.group(3));
        return skipped < 0 || todo < 0 ? -1 : Math.addExact(skipped, todo);
    }

    /**
     * Whether the log printed a failed count: a {@code Tests:} block whose failed count is above zero, or a
     * {@code Test Suites:} block that reports a failed suite. A failed count too large for a {@code long} is above zero
     * as well ({@code parseCount} reports it as {@code -1}). The status is what the tool printed, so a failed summary
     * without a filed diagnostic (truncated output, or a suite that failed to run) is still red and is never a passing
     * marker.
     *
     * @param lines the log lines
     * @return whether a failed count was printed
     */
    private static boolean printsFailedSummary(List<String> lines) {
        return lines.stream()
                .map(String::strip)
                .filter(line -> line.startsWith(TESTS_PREFIX) || line.startsWith(SUITES_PREFIX))
                .anyMatch(line -> {
                    Matcher matcher = FAILED_COUNT.matcher(line);
                    while (matcher.find()) {
                        if (parseCount(matcher.group(1)) != 0) {
                            return true;
                        }
                    }
                    return false;
                });
    }

    private static long parseCount(@Nullable String digits) {
        if (digits == null) {
            return 0L;
        }
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException _) {
            return -1L;
        }
    }

    private static List<String> withoutCarriageReturns(List<String> lines) {
        var result = new ArrayList<String>(lines.size());
        for (String line : lines) {
            result.add(line.endsWith("\r") ? line.substring(0, line.length() - 1) : line);
        }
        return result;
    }
}
