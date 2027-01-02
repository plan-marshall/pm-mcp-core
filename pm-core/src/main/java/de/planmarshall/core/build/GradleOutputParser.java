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
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The native parse of a Gradle build log, ported from {@code build-gradle/_gradle_cmd_parse.py}.
 * <p>
 * The scanner reads compiler error locations of the form {@code <path>.<java|kt|groovy|scala>:<line>[:<col>]}, the failing
 * tasks and the {@code N tests completed, M failed} summaries through the compiled JVM category table, and derives the
 * status from Gradle's own {@code BUILD SUCCESSFUL} and {@code BUILD FAILED} markers.
 * <p>
 * Gradle's severity follows the category, not a printed level: a compilation, test or dependency category is an error and
 * every other category is a warning. A line whose text matches no category is not filed at all, as in the original.
 * <p>
 * The counts follow the same rule as the Maven parser — every summary block contributes, never the last one alone (a
 * deliberate change against the original, which keeps the last match; ADR {@code core-build/002}). Because a successful
 * Gradle build prints no test count at all, the absence of a count is never read as a verdict: {@code no_tests_ran}
 * needs Gradle's own statement that its filter matched no test.
 * <p>
 * Because a line of no category is not filed, a failure can be missing from the diagnostics. Whether one is, is read from
 * what Gradle and its tasks state about their failures ({@link GradleFailureEvidence}) and kept as
 * {@link ParsedBuild#everyFailureFiled()}. A failed build may have ended at its first failed task, which the log does
 * not say, so it is one that may have stopped early ({@link ParsedBuild#mayHaveStoppedEarly()}).
 * <p>
 * Every line is cut at {@link BuildLogText#MAX_LINE_LENGTH} characters by {@link BuildLogText#boundLines(String)} before
 * any pattern sees it, at the one entry both {@code parse} overloads share (ADR {@code core-build/007}).
 *
 * @since 0.1
 */
@UtilityClass
public class GradleOutputParser {

    @SuppressWarnings("java:S8786") // ported pattern; the fixtures pin its behaviour, a rewrite risks a silent change
    static final Pattern COMPLETED_TESTS =
            Pattern.compile("^\\s*(\\d+) tests? completed(?:, (\\d+) failed)?(?:, (\\d+) skipped)?\\s*$");

    private static final Set<Category> ERROR_CATEGORIES =
            Set.of(Category.COMPILATION_ERROR, Category.TEST_FAILURE, Category.DEPENDENCY_ERROR);

    private static final String SUCCESS_MARKER = "BUILD SUCCESSFUL";

    private static final String FAILURE_MARKER = "BUILD FAILED";

    /** Gradle's explicit statement, on a line of its own, that its test filter matched no test. */
    private static final String NO_TESTS_MARKER = "No tests found for given includes";

    private static final String FRAME_PREFIX = "at ";

    private static final String CAUSED_BY_PREFIX = "Caused by:";

    private static final String CONTINUATION_PREFIX = "->";

    private static final String TASK_PREFIX = ">";

    /** The task-name prefix Gradle gives its compilation tasks: those examine a module. */
    static final String COMPILE_TASK_PREFIX = "compile";

    /** The name of Gradle's own test task, and the suffix its integration-test tasks carry. */
    private static final String TEST_TASK = "test";

    private static final String TEST_TASK_SUFFIX = "Test";

    /** The task-name prefix of Gradle's cleaning tasks, which delete outputs and examine no module. */
    private static final String CLEAN_TASK_PREFIX = "clean";

    /** Gradle task outcomes that report no execution over the task's targets. */
    private static final Set<String> NON_EXECUTED_OUTCOMES = Set.of("SKIPPED", "NO-SOURCE");

    private static final String TASK_HEADER_KEYWORD = "Task";

    /**
     * Gradle's per-test line for a test it skipped, {@code <class> > <test> SKIPPED}. The display name may carry spaces,
     * so everything between the class separator and the marker is the test.
     */
    @SuppressWarnings("java:S8786") // a bounded log line; the lazy group is held by the class separator and the marker
    private static final Pattern SKIPPED_TEST = Pattern.compile("^(\\S+)\\s+>\\s+(.+?)\\s+SKIPPED\\s*$");

    /**
     * Parses a Gradle build log.
     *
     * @param logText the log text as the caller holds it; ANSI escape sequences are stripped here
     * @return the parsed build
     * @throws NullPointerException if the log text is null
     */
    public static ParsedBuild parse(String logText) {
        return parse(logText, false);
    }

    /**
     * Parses a Gradle build log whose text may be the tail of a log a read cut. The diagnostics and the counts are the
     * same as those of {@link #parse(String)}; a cut text never says that every failure is filed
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
     * Reads and parses a Gradle build log.
     *
     * @param logFile the file to read
     * @return the parsed build
     */
    public static ParsedBuild parse(Path logFile) {
        var read = BuildLogText.readLog(logFile);
        return parseStripped(read.text(), read.cut());
    }

    private static ParsedBuild parseStripped(String logText, boolean cut) {
        String bounded = BuildLogText.boundLines(logText);
        List<String> lines = List.of(bounded.split("\n", -1));
        List<Diagnostic> diagnostics = StackTraceCollector.attach(lines, extractDiagnostics(lines));
        TestCounts testCounts = extractTestCounts(lines).orElse(null);
        BuildStatus status = detectStatus(bounded);
        boolean successMarker = bounded.contains(SUCCESS_MARKER);
        boolean noTestsRan = ParsedBuild.noTestsRanFrom(status, successMarker, testCounts,
                hasNoTestsMarker(bounded));
        return new ParsedBuild(diagnostics, status, successMarker, testCounts, noTestsRan,
                skippedTests(lines), ExaminedPopulation.of(examinedModules(lines)),
                !cut && GradleFailureEvidence.everyFailureFiled(lines), status == BuildStatus.FAILURE);
    }

    /**
     * Reads the modules the log says it examined: an executed task line whose task compiles or tests code (never
     * {@code SKIPPED} or {@code NO-SOURCE}) names its project path without the leading colon, preserving multi-segment
     * paths such as {@code a:core} and {@code b:core} rather than collapsing equal last segments; the root project's
     * tasks ({@code :test}) are {@code root}. A task that neither compiles nor tests ({@code :app:clean},
     * {@code :app:jar}) examines no module, so it names none; a log with no executed compiling or testing task names
     * none and the population is {@link ExaminedPopulation.Unknown} (ADR {@code core-build/019}).
     *
     * @param lines the bounded log lines
     * @return the module labels the log named, in log order
     */
    static List<String> examinedModules(List<String> lines) {
        var modules = new ArrayList<String>();
        for (String line : lines) {
            examinedModule(line).ifPresent(modules::add);
        }
        return List.copyOf(modules);
    }

    /**
     * The module label one task line names when its task executed (not {@code SKIPPED} or {@code NO-SOURCE}) and compiles
     * or tests code, or empty for every other line.
     *
     * @param line the line to inspect
     * @return the module label, or empty
     */
    private static Optional<String> examinedModule(String line) {
        Optional<ParsedTaskLine> taskOpt = parseTaskLine(line.strip());
        if (taskOpt.isEmpty()) {
            return Optional.empty();
        }
        ParsedTaskLine task = taskOpt.get();
        String outcome = task.outcome();
        if (outcome != null && NON_EXECUTED_OUTCOMES.contains(outcome)) {
            return Optional.empty();
        }
        String path = task.path();
        int taskSeparator = path.lastIndexOf(':');
        String taskName = taskSeparator < 0 ? path : path.substring(taskSeparator + 1);
        if (!examines(taskName)) {
            return Optional.empty();
        }
        String projectPath = taskSeparator <= 0 ? "" : path.substring(1, taskSeparator);
        String module = projectPath.isEmpty() ? "root" : projectPath;
        return module.isBlank() ? Optional.empty() : Optional.of(module);
    }

    /**
     * Reads a task line, {@code > Task :<path>} with the outcome after it where Gradle prints one.
     *
     * @param stripped the line without white space at its ends
     * @return the task path and its outcome, or empty for every other line
     */
    static Optional<ParsedTaskLine> parseTaskLine(String stripped) {
        if (stripped.length() <= 1 || stripped.charAt(0) != '>' || !Character.isWhitespace(stripped.charAt(1))) {
            return Optional.empty();
        }
        String afterMarker = stripped.substring(1).stripLeading();
        if (!afterMarker.startsWith(TASK_HEADER_KEYWORD)
                || afterMarker.length() <= TASK_HEADER_KEYWORD.length()
                || !Character.isWhitespace(afterMarker.charAt(TASK_HEADER_KEYWORD.length()))) {
            return Optional.empty();
        }
        String remainder = afterMarker.substring(TASK_HEADER_KEYWORD.length()).stripLeading();
        if (!remainder.startsWith(":")) {
            return Optional.empty();
        }
        int firstSpace = indexOfWhitespace(remainder);
        if (firstSpace < 0) {
            return remainder.length() > 1 ? Optional.of(new ParsedTaskLine(remainder, null)) : Optional.empty();
        }
        String path = remainder.substring(0, firstSpace);
        if (path.length() <= 1) {
            return Optional.empty();
        }
        String tail = remainder.substring(firstSpace).stripLeading();
        int outcomeEnd = indexOfWhitespace(tail);
        String outcome = outcomeEnd < 0 ? tail : tail.substring(0, outcomeEnd);
        return Optional.of(new ParsedTaskLine(path, outcome.isEmpty() ? null : outcome));
    }

    private static int indexOfWhitespace(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    /**
     * A task line of the log.
     *
     * @param path    the task path with its leading colon
     * @param outcome the outcome after the path, or {@code null} where the line has none
     */
    record ParsedTaskLine(String path, @Nullable String outcome) {
    }

    /**
     * Whether a task compiles or tests code: Gradle names its compilation tasks {@code compile…} and its test tasks
     * {@code test} and {@code …Test} ({@code integrationTest}), while a cleaning or packaging task examines no module. A
     * cleaning task such as {@code cleanTest} carries the {@code Test} suffix but deletes outputs, so the clean prefix is
     * excluded before the test suffix is read. The skipped-test context reads the same predicate, so the two derivations
     * cannot disagree about what a test task is.
     *
     * @param taskName the last segment of a task path
     * @return whether the task examines code
     */
    private static boolean examines(String taskName) {
        return taskName.startsWith(COMPILE_TASK_PREFIX) || isTestTask(taskName);
    }

    /**
     * Whether a task is a test task: Gradle's {@code test} or one of the {@code …Test} tasks such as
     * {@code integrationTest}, never a cleaning task whose name ends the same way.
     *
     * @param taskName the last segment of a task path
     * @return whether the task runs tests
     */
    static boolean isTestTask(String taskName) {
        return !taskName.startsWith(CLEAN_TASK_PREFIX)
                && (TEST_TASK.equals(taskName) || taskName.endsWith(TEST_TASK_SUFFIX));
    }

    /**
     * Reads the per-test skipped lines Gradle prints under a test task. Each names its test but no reason, so the reason
     * is {@code null}. The module is the project path of the task the output belongs to with its leading colon removed
     * (the same full path rule as the failure label, so {@code :subprojects:app-core:test} gives
     * {@code subprojects:app-core} and {@code :test} gives {@code root}); every task line updates it, so a non-test
     * task that follows a test task clears the test context and a following line is not attributed to the earlier
     * module. A skipped line outside a test task is not recorded.
     *
     * @param lines the bounded log lines
     * @return the skipped tests in log order
     */
    private static List<SkippedTest> skippedTests(List<String> lines) {
        var skipped = new ArrayList<SkippedTest>();
        @Nullable String module = null;
        boolean testTask = false;
        for (String line : lines) {
            String stripped = line.strip();
            Optional<ParsedTaskLine> taskOpt = parseTaskLine(stripped);
            if (taskOpt.isPresent()) {
                ParsedTaskLine task = taskOpt.get();
                String outcome = task.outcome();
                String path = task.path();
                int lastSeparator = path.lastIndexOf(':');
                String name = path.substring(lastSeparator + 1);
                String projectPath = lastSeparator <= 0 ? "" : path.substring(1, lastSeparator);
                module = projectPath.isEmpty() ? "root" : projectPath;
                testTask = isTestTask(name) && (outcome == null || !NON_EXECUTED_OUTCOMES.contains(outcome));
                continue;
            }
            Matcher test = SKIPPED_TEST.matcher(stripped);
            if (testTask && test.matches()) {
                SkippedTest.recorded(module, test.group(1) + " > " + test.group(2), null).ifPresent(skipped::add);
            }
        }
        return List.copyOf(skipped);
    }

    private static boolean hasNoTestsMarker(String logText) {
        return logText.lines().anyMatch(line -> line.strip().startsWith(NO_TESTS_MARKER));
    }

    private static List<Diagnostic> extractDiagnostics(List<String> lines) {
        return DiagnosticCollector.collect(lines, GradleOutputParser::filedDiagnostic);
    }

    /**
     * Files one line of the log.
     *
     * @param line the bounded line
     * @return the diagnostic of the line, or empty where it is skipped or matches no category
     */
    static Optional<Diagnostic> filedDiagnostic(String line) {
        String stripped = line.strip();
        if (isSkippedLine(stripped)) {
            return Optional.empty();
        }
        Category category = JvmCategoryPatterns.gradle().categorize(stripped);
        if (category == Category.OTHER) {
            return Optional.empty();
        }
        var location = JvmFileLocation.parse(stripped);
        Severity severity = ERROR_CATEGORIES.contains(category) ? Severity.ERROR : Severity.WARNING;
        return Optional.of(Diagnostic.builder().file(location.file()).line(location.line())
                .column(location.column()).message(DiagnosticCollector.stored(stripped)).category(category)
                .severity(severity).build());
    }

    private static boolean isSkippedLine(String stripped) {
        return stripped.startsWith(FRAME_PREFIX) || stripped.startsWith(CAUSED_BY_PREFIX)
                || stripped.startsWith(CONTINUATION_PREFIX) || stripped.startsWith(TASK_PREFIX);
    }

    private static Optional<TestCounts> extractTestCounts(List<String> lines) {
        long total = 0;
        long failed = 0;
        long skipped = 0;
        boolean found = false;
        for (String line : lines) {
            Matcher match = COMPLETED_TESTS.matcher(line);
            if (!match.matches()) {
                continue;
            }
            long blockTotal = parseCount(match.group(1));
            long blockFailed = parseCount(match.group(2));
            long blockSkipped = parseCount(match.group(3));
            if (blockTotal < 0 || blockFailed < 0 || blockSkipped < 0 || blockSkipped > blockTotal
                    || blockTotal > Integer.MAX_VALUE - total || blockFailed > Integer.MAX_VALUE - failed
                    || blockSkipped > Integer.MAX_VALUE - skipped) {
                return Optional.of(TestCounts.unmeasured());
            }
            found = true;
            total += blockTotal;
            failed += blockFailed;
            skipped += blockSkipped;
        }
        if (!found) {
            return Optional.empty();
        }
        return Optional.of(TestCounts.from(total - failed - skipped, failed, skipped, null));
    }

    /**
     * @param digits the digits of a count, or {@code null} where the line states none
     * @return the count, {@code 0} where the line states none, or {@code -1} where the digits are no {@code long}
     */
    static long parseCount(@Nullable String digits) {
        if (digits == null) {
            return 0L;
        }
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException _) {
            return -1L;
        }
    }

    private static BuildStatus detectStatus(String logText) {
        if (logText.contains(FAILURE_MARKER)) {
            return BuildStatus.FAILURE;
        }
        return logText.contains(SUCCESS_MARKER) ? BuildStatus.SUCCESS : BuildStatus.FAILURE;
    }
}
