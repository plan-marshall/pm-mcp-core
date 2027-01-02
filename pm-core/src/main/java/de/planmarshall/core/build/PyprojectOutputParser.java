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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The native parse of a pyproject (Python) build log, ported from {@code build-pyproject/_pyproject_cmd_parse.py}.
 * <p>
 * A pyproject log commonly carries the output of several tools of one verify run, so the parser detects each tool by
 * its own content marker and combines the results: mypy ({@code path:line: error: message}), whose category is the
 * first match of the original's Python pattern table (a type error by default, an import failure for an import message,
 * and a lint or test-failure category for a message that table places so), ruff
 * ({@code path:line:column: CODE message} in its concise format and the {@code CODE message} title with the
 * {@code --> path:line:column} location of its default full format) as {@link Category#LINT_ERROR}, and pytest's
 * {@code FAILED} and {@code ERROR} short-summary lines as {@link Category#TEST_FAILURE} and
 * {@link Category#TEST_COLLECTION_ERROR}.
 * <p>
 * The pytest parse follows the original: a block under the {@code FAILURES} or {@code ERRORS} banner supplies the
 * location (the deepest {@code path.py:NN} frame of its traceback, ahead of any captured-output section) and, for a
 * collection error whose summary line carries no message tail, the message from the block's {@code E} gutter. The
 * summary line supplies the counts.
 * <p>
 * The success marker is the passing line a tool of the log prints: a pytest summary with a passed count, and the line of
 * a clean check, {@code All checks passed!} of ruff and {@code Success: no issues found in N source files} of mypy. The
 * line of a clean check is a marker only in a log that holds such lines and nothing else: any further line, a finding, a
 * count of findings, a warning or the output of another tool, takes it away, because the ways in which a log says that
 * a tool failed or never started are an open set. A cut log has no such marker, since its kept tail is not the whole
 * log, and neither has a log with a line that reached {@link BuildLogText#MAX_LINE_LENGTH}, whose end is not seen;
 * pytest's summary, which ends a run, stays a marker in both. The line of a clean check says nothing about tests, so a
 * caller that settles a run which claims tests asks {@link #printsPassingTestSummary(String)} as well (ADR
 * {@code runtime-job/016}, amendment of 2026-12-27).
 * <p>
 * Three behaviours are deliberate changes against the original, all recorded in ADR {@code core-build/003}: the
 * location is the deepest traceback frame rather than the test file's frame; a pytest-xdist {@code @<group>} suffix is
 * stripped before test identity matching; and every pytest summary block of a multi-run log is summed rather than the
 * last one read. A filter that matched nothing is held as in the original: pytest's {@code no tests ran} summary
 * carries no count, so the port reports no count at all rather than a zero.
 * <p>
 * The parse also records the modules the log says it examined: the module label of every path a detected tool names (a
 * mypy or ruff finding, a pytest failure, error or skip), the same derivation the skipped tests use (ADR {@code
 * core-build/018}). A log whose tools name no path — a run of passing tests alone — records no module, so the population
 * is {@link ExaminedPopulation.Unknown} (ADR {@code core-build/019}); a source-file inventory is not derivable from the
 * log and is not faked.
 *
 * @since 0.1
 */
@UtilityClass
public class PyprojectOutputParser {

    private static final String ERROR_LINE_PREFIX = "ERROR ";

    private static final String FAILED_PREFIX = "FAILED ";

    private static final String NODE_SEPARATOR = "::";

    private static final String MESSAGE_DELIMITER = " - ";

    private static final String CAPTURED_SECTION = "\n---";

    private static final String XDIST_GROUP = "@[A-Za-z0-9_.-]+$";

    private static final String NO_TESTS_MARKER = "no tests ran";

    /**
     * The message of a diagnostic whose text is only whitespace or invisible characters: the error is still an error.
     */
    private static final String NO_VISIBLE_MESSAGE = "error (no visible message)";

    private static final String PY_FILE = ".py";

    private static final Pattern MYPY_DETECT = Pattern.compile("\\.pyi?:\\d+(?::\\d+)?: error:");

    /** A ruff title: a rule code such as {@code F401}, or a rule name with its colon such as {@code unused-import:}. */
    private static final String RUFF_TITLE_TOKEN = "(?:[A-Z]+\\d+|[a-z][a-z0-9-]*:)";

    /** A ruff place: a Python source or stub file, or the project file the rule reads its configuration from. */
    private static final String RUFF_PATH = "(?:.+\\.pyi?|(?:.*/)?pyproject\\.toml)";

    private static final Pattern RUFF_TITLE = Pattern.compile("^(" + RUFF_TITLE_TOKEN + ") (.+)$");

    /** The severity words a tool prints where ruff prints the name of its rule. No rule of ruff has such a name. */
    private static final Set<String> SEVERITY_WORDS =
            Set.of("error", "warning", "note", "info", "hint", "help", "fatal");

    /**
     * How a line starts that quotes text and is no row of ruff or mypy, whatever it quotes: the exception and the
     * failing line in a traceback of pytest, each behind its mark and three blanks, the two lines of its short summary,
     * and a changed line below ruff's {@code help:}.
     */
    private static final List<String> QUOTING_PREFIXES =
            List.of("E   ", ">   ", FAILED_PREFIX, ERROR_LINE_PREFIX, "+ ", "- ");

    /** A numbered line below a finding of ruff: the source excerpt {@code 12 | …}, the changes {@code 1 + …}. */
    private static final Pattern NUMBERED_LINE = Pattern.compile("^\\d+(?:\\s*\\||\\s+[+-]\\s)");

    /** A place with its message behind it, as the line of a failure that {@code pytest --tb=line} prints starts. */
    private static final Pattern PLACE = Pattern.compile("\\.pyi?:\\d+: ");

    @SuppressWarnings("java:S8786") // ported pattern; the fixtures pin its behaviour, a rewrite risks a silent change
    private static final Pattern MYPY = Pattern.compile("^(.+\\.pyi?):(\\d+)(?::\\d+)?: error: (.+)$");

    @SuppressWarnings("java:S8786") // ported pattern; the fixtures pin its behaviour, a rewrite risks a silent change
    private static final Pattern RUFF = Pattern.compile(
            "^(" + RUFF_PATH + "):(\\d+):(\\d+): (" + RUFF_TITLE_TOKEN + ") (.+)$");

    private static final Pattern FAILURES_BANNER_LINE = Pattern.compile("^=+ FAILURES =+\\s*$");

    private static final Pattern ERRORS_BANNER_LINE = Pattern.compile("^=+ ERRORS =+\\s*$");

    @SuppressWarnings("java:S8786") // ported pattern; the fixtures pin its behaviour, a rewrite risks a silent change
    private static final Pattern SECTION_LINE = Pattern.compile("^=+\\s+\\S.*\\s+=+\\s*$");

    private static final Pattern ERROR_HEADER_COLLECTING = Pattern.compile("^ERROR collecting (.+)$");

    private static final Pattern ERROR_HEADER_PHASE = Pattern.compile("^ERROR at (?:setup|teardown) of (.+)$");

    @SuppressWarnings("java:S8786") // ported pattern; the fixtures pin its behaviour, a rewrite risks a silent change
    private static final Pattern EXCEPTION_LINE = Pattern.compile("^E([ \\t]+)(\\S.*?)[ \\t]*$", Pattern.MULTILINE);

    private static final Pattern FRAME = Pattern.compile("^(\\S.*\\.py):(\\d+):");

    private static final Pattern SUMMARY_WORD = Pattern.compile("\\b(?:passed|failed|skipped)\\b");

    /**
     * The count part of a pytest summary line, after its verdict word. Both quantifiers are possessive: giving back a
     * whitespace cannot make the next character a digit, and giving back a digit or a dot cannot make it the {@code s},
     * so the expression answers exactly what the greedy form answered without backtracking over either run.
     */
    private static final Pattern SUMMARY_COUNTS = Pattern.compile("\\bin\\s++[\\d.]++s");

    private static final Pattern PASSED_COUNT = Pattern.compile("\\b(\\d+) passed\\b");

    /** The line ruff prints for a check without a finding. */
    private static final String RUFF_CLEAN = "All checks passed!";

    /** The line mypy prints for a check without an error. */
    private static final Pattern MYPY_CLEAN = Pattern.compile("^Success: no issues found in \\d++ source files?$");


    private static final Pattern FAILED_COUNT = Pattern.compile("\\b(\\d+) failed\\b");

    private static final Pattern SKIPPED_COUNT = Pattern.compile("\\b(\\d+) skipped\\b");

    /** Pytest short-summary skipped line, {@code SKIPPED [1] <path>[:<line>]: <reason>}. */
    @SuppressWarnings("java:S8786") // ported short-summary shape; the fixtures pin its behaviour
    private static final Pattern SKIPPED_TEST =
            Pattern.compile("^SKIPPED(?:\\s+\\[\\d+\\])?\\s+(\\S+?)(?::(\\d+))?:\\s*(.*)$");

    private static final String PASSED_TOKEN = "PASSED";

    private static final String PYTEST_NODE_SEPARATOR = ".py::";

    /**
     * Parses Pytest verbose passing node lines without backtracking regex scans:
     * {@code PASSED <path>.py::<node>} or {@code <path>.py::<node> PASSED [ <n>%]}.
     * Prefers the trailing-verdict form so directories whose names begin with {@code PASSED } parse unambiguously.
     */
    private static Optional<String> passedNodePath(String stripped) {
        Optional<String> trailing = trailingPassedNodePath(stripped);
        if (trailing.isPresent()) {
            return trailing;
        }
        return leadingPassedNodePath(stripped);
    }

    private static Optional<String> trailingPassedNodePath(String stripped) {
        int nodeSep = stripped.indexOf(PYTEST_NODE_SEPARATOR);
        if (nodeSep <= 0) {
            return Optional.empty();
        }
        int afterSep = nodeSep + PYTEST_NODE_SEPARATOR.length();
        if (afterSep >= stripped.length() || Character.isWhitespace(stripped.charAt(afterSep))) {
            return Optional.empty();
        }
        return hasPassedPercentageTail(stripped, afterSep + 1)
                ? Optional.of(stripped.substring(0, nodeSep + 3))
                : Optional.empty();
    }

    private static Optional<String> leadingPassedNodePath(String stripped) {
        if (stripped.startsWith(PASSED_TOKEN)) {
            int pos = skipHorizontalWhitespace(stripped, PASSED_TOKEN.length());
            if (pos > PASSED_TOKEN.length()) {
                int nodeSep = stripped.indexOf(PYTEST_NODE_SEPARATOR, pos);
                return nodeSep > pos ? Optional.of(stripped.substring(pos, nodeSep + 3)) : Optional.empty();
            }
        }
        return Optional.empty();
    }

    private static boolean hasPassedPercentageTail(String line, int searchFrom) {
        int end = line.length();
        if (line.endsWith("]") && end > searchFrom) {
            int openBracket = line.lastIndexOf('[', end - 2);
            if (openBracket <= searchFrom) {
                return false;
            }
            String pct = line.substring(openBracket + 1, end - 1).strip();
            if (!pct.endsWith("%") || pct.length() < 2 || !allAsciiDigits(pct, 0, pct.length() - 1)) {
                return false;
            }
            end = trimTrailingHorizontalWhitespace(line, openBracket);
            if (end == openBracket) {
                return false;
            }
        }
        int passedStart = end - PASSED_TOKEN.length();
        return passedStart > searchFrom
                && line.startsWith(PASSED_TOKEN, passedStart)
                && Character.isWhitespace(line.charAt(passedStart - 1));
    }

    private static int skipHorizontalWhitespace(String text, int from) {
        int index = from;
        while (index < text.length() && Character.isWhitespace(text.charAt(index))) {
            index++;
        }
        return index;
    }

    private static int trimTrailingHorizontalWhitespace(String text, int exclusiveEnd) {
        int index = exclusiveEnd;
        while (index > 0 && Character.isWhitespace(text.charAt(index - 1))) {
            index--;
        }
        return index;
    }

    private static boolean allAsciiDigits(String text, int from, int exclusiveEnd) {
        for (int index = from; index < exclusiveEnd; index++) {
            char ch = text.charAt(index);
            if (ch < '0' || ch > '9') {
                return false;
            }
        }
        return from < exclusiveEnd;
    }

    /** Pytest per-file progress line, {@code <path>.py .... [100%]}. */
    @SuppressWarnings("java:S8786") // anchored line pattern bounded at MAX_LINE_LENGTH
    private static final Pattern PYTEST_PROGRESS_LINE =
            Pattern.compile("^(.+?\\.py)\\s+[.sFxXE]+(?:\\s+\\[\\s*\\d+%])?\\s*$");

    /**
     * The metacharacters that make a pattern of the original's Python table a regular expression rather than a literal.
     */
    private static final Pattern PATTERN_METACHARACTERS = Pattern.compile("[\\\\^$.*+?{}\\[\\]|()]");

    /**
     * The original's {@code PYTHON_PATTERNS} table, in its order: the first category whose pattern matches a mypy
     * message wins, and a message that matches none stays a {@link Category#TYPE_ERROR}.
     */
    private static final List<PythonCategory> PYTHON_CATEGORIES = List.of(
            new PythonCategory(Category.TYPE_ERROR,
                    matchers("\\.py:\\d+: error:", "incompatible type", "incompatible return value",
                            "has no attribute", "missing positional argument")),
            new PythonCategory(Category.LINT_ERROR, matchers("\\.py:\\d+:\\d+: [A-Z]+\\d+", "ruff")),
            new PythonCategory(Category.TEST_FAILURE, matchers("^FAILED ", "AssertionError", "assert ")),
            new PythonCategory(Category.IMPORT_ERROR,
                    matchers("ModuleNotFoundError", "ImportError", "No module named")));

    /**
     * Parses a pyproject build log.
     *
     * @param logText the log text as the caller holds it; ANSI escape sequences are stripped here
     * @return the parsed build
     * @throws NullPointerException if the log text is null
     */
    public static ParsedBuild parse(String logText) {
        return parse(logText, false);
    }

    /**
     * Parses a pyproject build log whose text may be the tail of a log a read cut. The diagnostics are the same as those
     * of {@link #parse(String)}; a cut text never says that every failure is filed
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
     * Reads and parses a pyproject build log.
     *
     * @param logFile the file to read
     * @return the parsed build
     */
    public static ParsedBuild parse(Path logFile) {
        var read = BuildLogText.readLog(logFile);
        return parseStripped(read.text(), read.cut());
    }

    /**
     * Whether the log holds pytest's passing summary, a summary line with a passed count. It is the part of the success
     * marker that says that tests ran: the passing line of ruff or mypy sets the marker of a parse too, and a run that
     * claims tests must not settle on it.
     *
     * @param logText the log text as the caller holds it; ANSI escape sequences are stripped here
     * @return whether pytest printed a summary with a passed count
     * @throws NullPointerException if the log text is null
     */
    public static boolean printsPassingTestSummary(String logText) {
        Objects.requireNonNull(logText, "logText");
        String bounded = BuildLogText.boundLines(BuildLogText.stripAnsi(logText));
        List<String> lines = withoutCarriageReturns(List.of(bounded.split("\n", -1)));
        return hasPytestOutput(lines) && hasPassedSummary(lines);
    }

    /**
     * Whether the log is that of a clean check and of nothing else: ruff or mypy printed its passing line, and every
     * other line of the log is such a line or blank. Any further line takes the marker away, whatever it says: a
     * finding, a count of findings, a warning (ruff's warning that it found no Python file stands before its passing
     * line), the output of a second tool, or the words with which a shell, a wrapper or the interpreter reports a tool
     * that failed, never started or was killed. Those words are an open set, so the rule names what a clean run prints
     * and not what a broken one may print. The caller asks only for a log that was read whole: the kept tail of a cut
     * log says nothing about the lines cut off before it, and a shortened line nothing about its end.
     */
    private static boolean hasCleanCheck(List<String> lines) {
        boolean clean = false;
        for (String line : lines) {
            String stripped = line.strip();
            if (RUFF_CLEAN.equals(stripped) || MYPY_CLEAN.matcher(stripped).matches()) {
                clean = true;
            } else if (!stripped.isEmpty()) {
                return false;
            }
        }
        return clean;
    }

    /**
     * Whether a line may have been shortened by {@link BuildLogText#boundLines(String)}. It is read from the length,
     * because a caller may have bounded the text before it came here: a shortened line has the length of the bound, or
     * one character less where the bound would have split a surrogate pair.
     */
    private static boolean hasShortenedLine(List<String> boundedLines) {
        return boundedLines.stream().anyMatch(line -> line.length() >= BuildLogText.MAX_LINE_LENGTH - 1);
    }

    private static ParsedBuild parseStripped(String logText, boolean cut) {
        String bounded = BuildLogText.boundLines(logText);
        List<String> boundedLines = List.of(bounded.split("\n", -1));
        List<String> lines = withoutCarriageReturns(boundedLines);
        List<Diagnostic> mypy = List.of();
        List<Diagnostic> pytest = List.of();
        var examined = new ArrayList<String>();
        @Nullable TestCounts testCounts = null;
        boolean testMarker = false;
        if (MYPY_DETECT.matcher(bounded).find()) {
            mypy = mypyDiagnostics(lines);
            examined.addAll(mypyModules(lines));
        }
        var ruffScan = scanRuff(lines);
        List<Diagnostic> ruff = ruffScan.diagnostics();
        examined.addAll(ruffScan.modules());
        // the population reads the short-summary paths independently of the diagnostics guard: a skip-only log names its
        // module too, and its guard is the pattern itself (ADR core-build/019)
        examined.addAll(pytestModules(lines));
        if (hasPytestOutput(lines)) {
            pytest = pytestDiagnostics(lines);
            testCounts = pytestTestCounts(lines).orElse(null);
            testMarker = hasPassedSummary(lines);
        }
        List<Diagnostic> result = Stream.of(mypy, ruff, pytest).flatMap(List::stream).toList();
        boolean failed = result.stream().anyMatch(diagnostic -> diagnostic.severity() == Severity.ERROR);
        BuildStatus status = failed ? BuildStatus.FAILURE : BuildStatus.SUCCESS;
        boolean readWhole = !cut && !hasShortenedLine(boundedLines);
        boolean successMarker = testMarker || readWhole && hasCleanCheck(lines);
        boolean noTestsRan = ParsedBuild.noTestsRanFrom(status, testMarker, testCounts,
                bounded.contains(NO_TESTS_MARKER));
        return ParsedBuild.builder().diagnostics(result).status(status).successMarker(successMarker)
                .testCounts(testCounts).noTestsRan(noTestsRan).skippedTests(pytestSkippedTests(lines))
                .examinedPopulation(ExaminedPopulation.of(examined))
                .everyFailureFiled(!cut && !ruffScan.unrecognizedPlace() && PythonFailureEvidence.isComplete(lines,
                        new PythonFailureEvidence.Filed(mypy, ruff, pytest)))
                .mayHaveStoppedEarly(PythonFailureEvidence.endedEarly(lines))
                .build();
    }

    private static List<String> mypyModules(List<String> lines) {
        var modules = new ArrayList<String>();
        for (String line : lines) {
            Matcher matcher = MYPY.matcher(line);
            if (matcher.matches() && !isQuoted(line, matcher.group(1))) {
                modules.add(SkippedTest.moduleOf(matcher.group(1)));
            }
        }
        return modules;
    }

    /**
     * One ruff scan result: the located findings, the modules its recognised findings name, and whether a full-form
     * place carried a title the parser does not know (which takes the completeness evidence away).
     */
    private record RuffScan(List<Diagnostic> diagnostics, List<String> modules, boolean unrecognizedPlace) {
    }

    private static RuffScan scanRuff(List<String> lines) {
        var diagnostics = new ArrayList<Diagnostic>();
        var modules = new ArrayList<String>();
        var seen = new HashSet<String>();
        boolean unrecognized = false;
        for (int index = 0; index < lines.size(); index++) {
            var concise = conciseRuffFields(lines.get(index));
            if (concise != null) {
                modules.add(SkippedTest.moduleOf(concise.file()));
                add(diagnostics, seen, Diagnostic.builder().file(concise.file()).line(concise.line())
                        .column(concise.column())
                        .message(DiagnosticCollector.storedOrEmpty(concise.message()).orElse(NO_VISIBLE_MESSAGE))
                        .category(Category.LINT_ERROR).severity(Severity.ERROR).build());
                continue;
            }
            var place = fullRuffPlace(lines.get(index));
            if (place != null) {
                unrecognized = recordFullRuffPlace(lines, index, place, diagnostics, modules, seen) || unrecognized;
            }
        }
        return new RuffScan(List.copyOf(diagnostics), List.copyOf(modules), unrecognized);
    }

    private static boolean recordFullRuffPlace(List<String> lines, int index, RuffPlace place,
            List<Diagnostic> diagnostics, List<String> modules, Set<String> seen) {
        String title = index > 0 ? lines.get(index - 1).strip() : "";
        var titleMatcher = RUFF_TITLE.matcher(title);
        if (!titleMatcher.matches() || !isRuffTitleToken(titleMatcher.group(1))) {
            return true;
        }
        modules.add(SkippedTest.moduleOf(place.file()));
        add(diagnostics, seen, Diagnostic.builder().file(place.file()).line(place.line())
                .column(place.column())
                .message(DiagnosticCollector.storedOrEmpty(title).orElse(NO_VISIBLE_MESSAGE))
                .category(Category.LINT_ERROR).severity(Severity.ERROR).build());
        return false;
    }

    private record RuffPlace(String file, int line, int column) {
    }

    @Builder
    private record RuffConcise(String file, int line, int column, String message) {
    }

    /**
     * Reads a concise ruff row, or {@code null} for every other line. A line that quotes text
     * ({@link #isQuoted(String, String)}) is never a concise row, and a place is a Python file, a stub file or
     * {@code pyproject.toml}.
     */
    private static @Nullable RuffConcise conciseRuffFields(String line) {
        var matcher = RUFF.matcher(line);
        if (!matcher.matches() || isQuoted(line, matcher.group(1)) || !isRuffTitleToken(matcher.group(4))) {
            return null;
        }
        Integer lineNumber = integer(matcher.group(2));
        Integer column = integer(matcher.group(3));
        if (lineNumber == null || column == null) {
            return null;
        }
        return new RuffConcise(matcher.group(1), lineNumber, column, matcher.group(4) + " " + matcher.group(5));
    }

    /**
     * Whether a line quotes the row it holds. Ruff and mypy start a row with its path, so an indented line is no row
     * either, nor one whose path holds the place of another message ({@link #PLACE}).
     */
    private static boolean isQuoted(String line, String path) {
        return !line.isEmpty() && Character.isWhitespace(line.charAt(0))
                || QUOTING_PREFIXES.stream().anyMatch(line::startsWith) || NUMBERED_LINE.matcher(line).find()
                || PLACE.matcher(path).find();
    }

    /**
     * Reads a full-form {@code --> path:line:column} place in linear time, so a hostile line of blanks and arrows is
     * answered without backtracking.
     */
    private static @Nullable RuffPlace fullRuffPlace(String line) {
        int index = 0;
        while (index < line.length() && isHorizontalBlank(line.charAt(index))) {
            index++;
        }
        if (!line.startsWith("-->", index)) {
            return null;
        }
        index += 3;
        int blankStart = index;
        while (index < line.length() && isHorizontalBlank(line.charAt(index))) {
            index++;
        }
        if (index == blankStart) {
            return null;
        }
        int end = line.length();
        while (end > index && isHorizontalBlank(line.charAt(end - 1))) {
            end--;
        }
        int columnColon = line.lastIndexOf(':', end - 1);
        if (columnColon <= index) {
            return null;
        }
        Integer column = parseDigits(line, columnColon + 1, end);
        if (column == null) {
            return null;
        }
        int lineColon = line.lastIndexOf(':', columnColon - 1);
        if (lineColon <= index) {
            return null;
        }
        Integer lineNumber = parseDigits(line, lineColon + 1, columnColon);
        if (lineNumber == null) {
            return null;
        }
        String file = line.substring(index, lineColon);
        if (!isRuffFile(file)) {
            return null;
        }
        return new RuffPlace(file, lineNumber, column);
    }

    private static boolean isHorizontalBlank(char character) {
        return character == ' ' || character == '\t';
    }

    private static @Nullable Integer parseDigits(String text, int start, int end) {
        if (start >= end) {
            return null;
        }
        for (int index = start; index < end; index++) {
            char character = text.charAt(index);
            if (character < '0' || character > '9') {
                return null;
            }
        }
        return integer(text.substring(start, end));
    }

    private static boolean isRuffFile(String file) {
        return file.endsWith(".py") || file.endsWith(".pyi") || "pyproject.toml".equals(file)
                || file.endsWith("/pyproject.toml");
    }

    /**
     * Whether the regex-matched title token is a rule name a ruff title carries: a rule code, or a lowercase rule name
     * with its colon, which may be a single word. A severity word with a colon ({@link #SEVERITY_WORDS}) is what mypy
     * and other tools print there, and no title of ruff.
     */
    private static boolean isRuffTitleToken(String token) {
        if (!token.endsWith(":")) {
            return true;
        }
        String name = token.substring(0, token.length() - 1);
        if (SEVERITY_WORDS.contains(name) || name.isEmpty() || name.startsWith("-")
                || name.endsWith("-") || name.contains("--")) {
            return false;
        }
        for (int index = 0; index < name.length(); index++) {
            char character = name.charAt(index);
            if (!(character >= 'a' && character <= 'z' || character >= '0' && character <= '9'
                    || character == '-')) {
                return false;
            }
        }
        return true;
    }

    /**
     * Reads the module label of every path pytest prints: verbose {@code PASSED} lines, per-file progress lines,
     * {@code FAILED} lines, {@code ERROR} lines, and {@code SKIPPED} lines, each mapped by its first segment via
     * {@link SkippedTest#moduleOf(String)} (ADR {@code core-build/018}). A quiet summary-only run carries no path and
     * yields {@link ExaminedPopulation.Unknown}.
     *
     * @param lines the bounded log lines
     * @return the module labels pytest named, in log order
     */
    private static List<String> pytestModules(List<String> lines) {
        var modules = new ArrayList<String>();
        for (String line : lines) {
            pytestPath(line).ifPresent(modules::add);
        }
        return modules;
    }

    /**
     * The module label of the path one pytest line names, or empty for a line that names none.
     *
     * @param line the line to inspect
     * @return the module label, or empty
     */
    private static Optional<String> pytestPath(String line) {
        ParsedError failed = parseFailedLine(line);
        if (failed != null) {
            return Optional.of(SkippedTest.moduleOf(failed.file()));
        }
        ParsedError error = parseErrorLine(line);
        if (error != null) {
            return Optional.of(SkippedTest.moduleOf(error.file()));
        }
        String stripped = line.strip();
        Matcher skipped = SKIPPED_TEST.matcher(stripped);
        if (skipped.matches()) {
            return Optional.of(SkippedTest.moduleOf(skipped.group(1)));
        }
        Optional<String> passed = passedNodePath(stripped);
        if (passed.isPresent()) {
            return Optional.of(SkippedTest.moduleOf(passed.get()));
        }
        Matcher progress = PYTEST_PROGRESS_LINE.matcher(stripped);
        return progress.matches() ? Optional.of(SkippedTest.moduleOf(progress.group(1))) : Optional.empty();
    }

    /**
     * Reads pytest's short-summary skipped lines, {@code SKIPPED [1] <path>:<line>: <reason>}, which the run prints under
     * {@code -rs}. The test is the file-and-line the line names and the module is the first non-empty segment of its path,
     * so an absolute path names the segment after its separator (ADR {@code core-build/018}); the reason is the text after
     * the line, {@code null} where the line carries none. The progress characters ({@code s}) name no test, so they record
     * nothing.
     *
     * @param lines the bounded log lines
     * @return the skipped tests in log order
     */
    private static List<SkippedTest> pytestSkippedTests(List<String> lines) {
        var skipped = new ArrayList<SkippedTest>();
        for (String line : lines) {
            Matcher match = SKIPPED_TEST.matcher(line.strip());
            if (!match.matches()) {
                continue;
            }
            String path = match.group(1);
            String lineNumber = match.group(2);
            String reason = match.group(3).strip();
            SkippedTest.recorded(SkippedTest.moduleOf(path), lineNumber == null ? path : path + ":" + lineNumber,
                    reason.isEmpty() ? null : reason).ifPresent(skipped::add);
        }
        return List.copyOf(skipped);
    }

    private static boolean hasPassedSummary(List<String> lines) {
        return lines.stream()
                .anyMatch(line -> isSummaryLine(line) && PASSED_COUNT.matcher(line).find());
    }

    /**
     * Whether a line is a pytest summary line: it carries a verdict word ({@code passed}, {@code failed} or
     * {@code skipped}) and, later on it, the {@code in <seconds>s} that closes the summary.
     * <p>
     * The ported form was one expression, {@code ^.*\b(?:passed|failed|skipped)\b.*\bin\s+[\d.]+s.*$}, matched against
     * the whole line. It is answered here in two steps, because that expression rescans the rest of the line for every
     * verdict word it holds, which costs the square of the line's length. The earliest verdict word suffices: if any
     * pair of a verdict word and a later {@code in <seconds>s} exists, so does the pair of the earliest word with that
     * same tail.
     * <p>
     * A line that carries a line terminator is answered by {@link #isSummaryLineAcrossTerminators}, which gives the
     * ported expression's answer in one pass too: there its {@code .} cannot cross the terminator while its {@code \s}
     * can, so {@code 1 passed in\r0.12s} matches through the {@code \s+}.
     *
     * @param line the line to inspect
     * @return whether the line is a pytest summary line
     */
    static boolean isSummaryLine(String line) {
        var firstTerminator = firstLineTerminator(line);
        if (firstTerminator >= 0) {
            return isSummaryLineAcrossTerminators(line, firstTerminator);
        }
        Matcher word = SUMMARY_WORD.matcher(line);
        return word.find() && SUMMARY_COUNTS.matcher(line).find(word.end());
    }

    /**
     * The ported expression's answer for a line that carries a line terminator, in one pass over the line.
     * <p>
     * Only the {@code \s+} after {@code in} can cross a terminator, the verdict word and {@code in} stand before the
     * first one, and nothing after the seconds may carry one. So the whitespace run that holds the first terminator
     * must also hold every later one, {@code in} must stand directly before that run with a word boundary ahead of it
     * and after the earliest verdict word, and {@code [\d.]+s} must follow the run.
     */
    private static boolean isSummaryLineAcrossTerminators(String line, int firstTerminator) {
        Matcher word = SUMMARY_WORD.matcher(line);
        if (!word.find() || word.start() >= firstTerminator) {
            return false;
        }
        var runStart = firstTerminator;
        while (runStart > 0 && isPatternWhitespace(line.charAt(runStart - 1))) {
            runStart--;
        }
        var runEnd = firstTerminator;
        while (runEnd < line.length() && isPatternWhitespace(line.charAt(runEnd))) {
            runEnd++;
        }
        var in = runStart - 2;
        if (in < word.end() || !line.startsWith("in", in)
                || (in > 0 && isPatternWordCharacter(line.charAt(in - 1)))) {
            return false;
        }
        var seconds = runEnd;
        while (seconds < line.length() && (Character.isDigit(line.charAt(seconds)) && line.charAt(seconds) < 128
                || line.charAt(seconds) == '.')) {
            seconds++;
        }
        return seconds > runEnd && seconds < line.length() && line.charAt(seconds) == 's'
                && firstLineTerminator(line.substring(seconds)) < 0;
    }

    /** The index of the first character {@code .} does not match, or {@code -1}. */
    private static int firstLineTerminator(String line) {
        for (var index = 0; index < line.length(); index++) {
            var character = line.charAt(index);
            if (character == '\n' || character == '\r' || character == '\u0085' || character == '\u2028'
                    || character == '\u2029') {
                return index;
            }
        }
        return -1;
    }

    /** Whether {@code \s} of a pattern compiled without flags matches the character. */
    private static boolean isPatternWhitespace(char character) {
        return character == ' ' || character == '\t' || character == '\n' || character == '\u000B'
                || character == '\f' || character == '\r';
    }

    /** Whether {@code \w} of a pattern compiled without flags matches the character. */
    private static boolean isPatternWordCharacter(char character) {
        return character < 128 && (Character.isLetterOrDigit(character) || character == '_');
    }

    private static List<Diagnostic> mypyDiagnostics(List<String> lines) {
        var diagnostics = new ArrayList<Diagnostic>();
        var seen = new HashSet<String>();
        for (String line : lines) {
            Matcher matcher = MYPY.matcher(line);
            Integer number = matcher.matches() && !isQuoted(line, matcher.group(1)) ? integer(matcher.group(2)) : null;
            if (number != null) {
                add(diagnostics, seen, Diagnostic.builder().file(matcher.group(1)).line(number)
                        .message(DiagnosticCollector.storedOrEmpty(matcher.group(3)).orElse(NO_VISIBLE_MESSAGE))
                        .category(categoryOf(matcher.group(3))).severity(Severity.ERROR).build());
            }
        }
        return diagnostics;
    }

    /**
     * Categorises a mypy message through the original's Python pattern table: the first category whose pattern matches
     * wins, a pattern carrying a regular-expression metacharacter is a case-insensitive expression matched anywhere, and
     * every other pattern is a case-insensitive literal substring. A message that matches none stays a type error.
     *
     * @param message the message mypy printed
     * @return the category of the first matching pattern, or {@link Category#TYPE_ERROR}
     */
    private static Category categoryOf(String message) {
        for (PythonCategory category : PYTHON_CATEGORIES) {
            for (PythonPattern pattern : category.patterns()) {
                if (pattern.matches(message)) {
                    return category.category();
                }
            }
        }
        return Category.TYPE_ERROR;
    }

    private static List<PythonPattern> matchers(String... patterns) {
        var matchers = new ArrayList<PythonPattern>();
        for (String pattern : patterns) {
            matchers.add(PATTERN_METACHARACTERS.matcher(pattern).find()
                    ? new PythonPattern.Regex(Pattern.compile(pattern, Pattern.CASE_INSENSITIVE))
                    : new PythonPattern.Literal(pattern.toLowerCase(Locale.ROOT)));
        }
        return List.copyOf(matchers);
    }

    private static List<Diagnostic> pytestDiagnostics(List<String> lines) {
        var diagnostics = new ArrayList<Diagnostic>();
        var seen = new HashSet<String>();
        addFailures(lines, diagnostics, seen);
        addErrors(lines, diagnostics, seen);
        return diagnostics;
    }

    private static void addFailures(List<String> lines, List<Diagnostic> diagnostics, Set<String> seen) {
        Map<String, List<String>> blocks = blocks(lines, FAILURES_BANNER_LINE, PyprojectOutputParser::pytestBlockKey);
        var cursors = new HashMap<String, Integer>();
        for (String line : lines) {
            ParsedError failed = parseFailedLine(line);
            if (failed != null) {
                String testName = failed.testName() == null ? failed.file() : withoutXdistGroup(failed.testName());
                String message = failed.message() == null ? "Test " + testName + " failed" : failed.message();
                String block = consume(blocks, cursors, pytestBlockKey(testName));
                add(diagnostics, seen, pytestDiagnostic(failed.file(), block, message, Category.TEST_FAILURE));
            }
        }
    }

    /**
     * Parses a pytest {@code FAILED <path>::<node>[ - <message>]} short-summary line.
     * <p>
     * The path is the first {@code .py} whose remainder starts a node id, and the node id is split from its message
     * outside parameter brackets, so a parametrized id that carries a space (or the delimiter itself) is still a
     * failure the parser reports.
     *
     * @param line the line to inspect
     * @return the parsed line, or {@code null} when it is no failure short-summary line
     */
    private static @Nullable ParsedError parseFailedLine(String line) {
        if (!line.startsWith(FAILED_PREFIX)) {
            return null;
        }
        String rest = line.substring(FAILED_PREFIX.length());
        int searchFrom = 0;
        int start = rest.indexOf(PY_FILE, searchFrom);
        while (start >= 0) {
            ParsedError parsed = failedAt(rest, start);
            if (parsed != null) {
                return parsed;
            }
            searchFrom = start + PY_FILE.length();
            start = rest.indexOf(PY_FILE, searchFrom);
        }
        return null;
    }

    private static @Nullable ParsedError failedAt(String rest, int start) {
        if (start < 1) {
            return null;
        }
        int end = start + PY_FILE.length();
        String tail = rest.substring(end);
        if (!tail.startsWith(NODE_SEPARATOR)) {
            return null;
        }
        String nodeTail = tail.substring(NODE_SEPARATOR.length());
        if (nodeTail.isEmpty()) {
            return null;
        }
        String[] parts = splitErrorTail(nodeTail);
        return new ParsedError(rest.substring(0, end), parts[0], parts[1]);
    }

    private static void addErrors(List<String> lines, List<Diagnostic> diagnostics, Set<String> seen) {
        Map<String, List<String>> blocks = blocks(lines, ERRORS_BANNER_LINE, PyprojectOutputParser::pytestErrorBlockKey);
        var cursors = new HashMap<String, Integer>();
        for (String line : lines) {
            ParsedError error = parseErrorLine(line);
            if (error != null) {
                String block = consume(blocks, cursors, errorKey(error));
                add(diagnostics, seen,
                        pytestDiagnostic(error.file(), block, errorMessage(error, block),
                                Category.TEST_COLLECTION_ERROR));
            }
        }
    }

    private static String errorKey(ParsedError error) {
        return error.testName() == null ? error.file() : pytestBlockKey(withoutXdistGroup(error.testName()));
    }

    private static String errorMessage(ParsedError error, @Nullable String block) {
        String summary = error.message();
        if (summary != null) {
            return summary;
        }
        String terse = error.testName() == null
                ? "Error collecting " + error.file()
                : "Error in " + withoutXdistGroup(error.testName());
        return block == null ? terse : exceptionMessage(block).orElse(terse);
    }

    private static Diagnostic pytestDiagnostic(String summaryFile, @Nullable String block, String message,
            Category category) {
        Frame location = block == null ? null : frame(block);
        String file = location == null ? summaryFile : location.file();
        Integer line = location == null ? null : location.line();
        return Diagnostic.builder().file(file).line(line)
                .message(DiagnosticCollector.storedOrEmpty(message).orElse(NO_VISIBLE_MESSAGE))
                .category(category).severity(Severity.ERROR).build();
    }

    private static void add(List<Diagnostic> diagnostics, Set<String> seen, Diagnostic diagnostic) {
        if (seen.add(DiagnosticCollector.key(diagnostic))) {
            diagnostics.add(diagnostic);
        }
    }

    private static boolean hasPytestOutput(List<String> lines) {
        if (lines.stream().anyMatch(line -> line.contains(FAILED_PREFIX))) {
            return true;
        }
        if (lines.stream().anyMatch(line -> parseErrorLine(line) != null)) {
            return true;
        }
        String content = String.join("\n", lines);
        return content.contains("==") && (content.contains("passed") || content.contains("failed"));
    }

    /**
     * Parses a pytest {@code ERROR <path>[::<node>][ - <message>]} short-summary line.
     * <p>
     * The path is the first {@code .py} whose remainder is empty, a node-id tail or a message tail — the split the
     * original's lazy path group makes. The node-id tail is then split on the delimiter that lies outside parameter
     * brackets, so a parametrized id such as {@code test_case[a - b]} keeps its bracket.
     *
     * @param line the line to inspect
     * @return the parsed line, or {@code null} when it is no error short-summary line
     */
    private static @Nullable ParsedError parseErrorLine(String line) {
        if (!line.startsWith(ERROR_LINE_PREFIX)) {
            return null;
        }
        String rest = line.substring(ERROR_LINE_PREFIX.length());
        int searchFrom = 0;
        int start = rest.indexOf(PY_FILE, searchFrom);
        while (start >= 0) {
            ParsedError parsed = errorAt(rest, start);
            if (parsed != null) {
                return parsed;
            }
            searchFrom = start + PY_FILE.length();
            start = rest.indexOf(PY_FILE, searchFrom);
        }
        return null;
    }

    private static @Nullable ParsedError errorAt(String rest, int start) {
        if (start < 1) {
            return null;
        }
        int end = start + PY_FILE.length();
        String tail = rest.substring(end);
        if (tail.isEmpty()) {
            return new ParsedError(rest.substring(0, end), null, null);
        }
        if (tail.startsWith(NODE_SEPARATOR)) {
            String nodeTail = tail.substring(NODE_SEPARATOR.length());
            if (nodeTail.isEmpty()) {
                return null;
            }
            String[] parts = splitErrorTail(nodeTail);
            return new ParsedError(rest.substring(0, end), parts[0], parts[1]);
        }
        if (tail.startsWith(MESSAGE_DELIMITER)) {
            String message = tail.substring(MESSAGE_DELIMITER.length());
            return message.isEmpty() ? null : new ParsedError(rest.substring(0, end), null, message);
        }
        return null;
    }

    /**
     * Splits an error line's node-id tail at the first delimiter outside parameter brackets.
     *
     * @param tail everything after {@code ::}
     * @return the node id and the message, the message being {@code null} when no delimiter separates them
     */
    private static String[] splitErrorTail(String tail) {
        int depth = 0;
        for (int index = 0; index < tail.length(); index++) {
            char character = tail.charAt(index);
            if (character == '[') {
                depth++;
            } else if (character == ']') {
                depth = Math.max(depth - 1, 0);
            } else if (depth == 0 && tail.startsWith(MESSAGE_DELIMITER, index)) {
                return new String[]{tail.substring(0, index), tail.substring(index + MESSAGE_DELIMITER.length())};
            }
        }
        return new String[]{tail, null};
    }

    private static String withoutXdistGroup(String nodeId) {
        return nodeId.replaceFirst(XDIST_GROUP, "");
    }

    private static String pytestBlockKey(String name) {
        return name.replace(NODE_SEPARATOR, ".").strip();
    }

    private static String pytestErrorBlockKey(String name) {
        String stripped = name.strip();
        Matcher collecting = ERROR_HEADER_COLLECTING.matcher(stripped);
        if (collecting.matches()) {
            return collecting.group(1);
        }
        Matcher phase = ERROR_HEADER_PHASE.matcher(stripped);
        if (phase.matches()) {
            return pytestBlockKey(phase.group(1));
        }
        return pytestBlockKey(name);
    }

    private static Map<String, List<String>> blocks(List<String> lines, Pattern banner, UnaryOperator<String> key) {
        Map<String, List<String>> blocks = new LinkedHashMap<>();
        var current = new ArrayList<String>();
        var state = new BlockState();
        for (String line : lines) {
            if (banner.matcher(line).matches()) {
                state.inSection = true;
            } else if (state.inSection) {
                acceptBlockLine(line, state, blocks, current, key);
            }
        }
        flush(blocks, state.currentKey, current);
        return blocks;
    }

    private static void acceptBlockLine(String line, BlockState state, Map<String, List<String>> blocks,
            List<String> current, UnaryOperator<String> key) {
        String header = blockHeader(line);
        if (header != null) {
            flush(blocks, state.currentKey, current);
            state.currentKey = key.apply(header);
        } else if (SECTION_LINE.matcher(line).matches()) {
            flush(blocks, state.currentKey, current);
            state.currentKey = null;
            state.inSection = false;
        } else if (state.currentKey != null) {
            current.add(line);
        }
    }

    private static void flush(Map<String, List<String>> blocks, @Nullable String key, List<String> lines) {
        if (key != null) {
            blocks.computeIfAbsent(key, unused -> new ArrayList<>()).add(String.join("\n", lines).strip());
            lines.clear();
        }
    }

    /**
     * Returns the name of a pytest block header such as {@code ____ test_alpha ____}, or {@code null} for a line that is
     * no header. The trailing underscore rule is read from the end, so a long name that collapses the padding to one
     * underscore per side is still recognised.
     *
     * @param line the line to inspect
     * @return the name inside the header, or {@code null}
     */
    private static @Nullable String blockHeader(String line) {
        int end = line.length();
        while (end > 0 && Character.isWhitespace(line.charAt(end - 1))) {
            end--;
        }
        int trailing = end;
        while (trailing > 0 && line.charAt(trailing - 1) == '_') {
            trailing--;
        }
        if (trailing == end || trailing == 0 || !Character.isWhitespace(line.charAt(trailing - 1))) {
            return null;
        }
        int nameEnd = trailing;
        while (nameEnd > 0 && Character.isWhitespace(line.charAt(nameEnd - 1))) {
            nameEnd--;
        }
        int leading = 0;
        while (leading < nameEnd && line.charAt(leading) == '_') {
            leading++;
        }
        if (leading == 0) {
            return null;
        }
        int nameStart = leading;
        while (nameStart < nameEnd && Character.isWhitespace(line.charAt(nameStart))) {
            nameStart++;
        }
        if (nameStart >= nameEnd) {
            return null;
        }
        return line.substring(nameStart, nameEnd);
    }

    private static @Nullable String consume(Map<String, List<String>> blocks, Map<String, Integer> cursors,
            String key) {
        List<String> candidates = blocks.get(key);
        int cursor = cursors.getOrDefault(key, 0);
        if (candidates == null || cursor >= candidates.size()) {
            return null;
        }
        cursors.put(key, cursor + 1);
        return candidates.get(cursor);
    }

    private static @Nullable Frame frame(String block) {
        int captured = block.indexOf(CAPTURED_SECTION);
        String traceback = captured < 0 ? block : block.substring(0, captured);
        @Nullable Frame frame = null;
        for (String line : traceback.split("\n", -1)) {
            Matcher matcher = FRAME.matcher(line);
            if (matcher.find()) {
                frame = new Frame(matcher.group(1), integer(matcher.group(2)));
            }
        }
        return frame;
    }

    private static Optional<String> exceptionMessage(String block) {
        Matcher matcher = EXCEPTION_LINE.matcher(block);
        int minimum = Integer.MAX_VALUE;
        String message = null;
        while (matcher.find()) {
            int indent = matcher.group(1).length();
            if (indent < minimum) {
                minimum = indent;
                message = matcher.group(2);
            }
        }
        return Optional.ofNullable(message);
    }

    private static Optional<TestCounts> pytestTestCounts(List<String> lines) {
        long passed = 0;
        long failed = 0;
        long skipped = 0;
        boolean found = false;
        boolean unrepresentable = false;
        for (String line : lines) {
            if (isSummaryLine(line)) {
                found = true;
                long blockPassed = count(PASSED_COUNT, line);
                long blockFailed = count(FAILED_COUNT, line);
                long blockSkipped = count(SKIPPED_COUNT, line);
                boolean representable = blockPassed >= 0 && blockFailed >= 0 && blockSkipped >= 0
                        && blockPassed <= Integer.MAX_VALUE - passed && blockFailed <= Integer.MAX_VALUE - failed
                        && blockSkipped <= Integer.MAX_VALUE - skipped;
                if (representable) {
                    passed += blockPassed;
                    failed += blockFailed;
                    skipped += blockSkipped;
                } else {
                    unrepresentable = true;
                }
            }
        }
        if (!found) {
            return Optional.empty();
        }
        return Optional.of(unrepresentable
                ? TestCounts.unmeasured()
                : TestCounts.from(passed, failed, skipped, null));
    }

    private static long count(Pattern pattern, String line) {
        Matcher matcher = pattern.matcher(line);
        if (!matcher.find()) {
            return 0L;
        }
        try {
            return Long.parseLong(matcher.group(1));
        } catch (NumberFormatException _) {
            return -1L;
        }
    }

    private static @Nullable Integer integer(String digits) {
        try {
            return Integer.valueOf(digits);
        } catch (NumberFormatException _) {
            return null;
        }
    }

    private static List<String> withoutCarriageReturns(List<String> lines) {
        var result = new ArrayList<String>(lines.size());
        for (String line : lines) {
            result.add(line.endsWith("\r") ? line.substring(0, line.length() - 1) : line);
        }
        return result;
    }

    /** The running state of one pass over a block section of the log. */
    private static final class BlockState {

        private @Nullable String currentKey;

        private boolean inSection;
    }

    private record ParsedError(String file, @Nullable String testName, @Nullable String message) {
    }

    private record Frame(String file, @Nullable Integer line) {
    }

    /**
     * One category of the original's Python pattern table.
     *
     * @param category the category the patterns assign
     * @param patterns the compiled patterns, in the original's order
     */
    private record PythonCategory(Category category, List<PythonPattern> patterns) {
    }

    /**
     * One pattern of the original's Python table: a case-insensitive regular expression matched anywhere, or a
     * case-insensitive literal substring.
     */
    private sealed interface PythonPattern {

        /**
         * Whether the message matches this pattern.
         *
         * @param message the message to inspect
         * @return {@code true} when the pattern matches
         */
        boolean matches(String message);

        /**
         * A literal pattern, matched as a case-insensitive substring.
         *
         * @param lower the pattern in lower case
         */
        record Literal(String lower) implements PythonPattern {

            @Override
            public boolean matches(String message) {
                return message.toLowerCase(Locale.ROOT).contains(lower);
            }
        }

        /**
         * A regular-expression pattern, matched case-insensitively anywhere in the message.
         *
         * @param pattern the compiled expression
         */
        record Regex(Pattern pattern) implements PythonPattern {

            @Override
            public boolean matches(String message) {
                return pattern.matcher(message).find();
            }
        }
    }
}
