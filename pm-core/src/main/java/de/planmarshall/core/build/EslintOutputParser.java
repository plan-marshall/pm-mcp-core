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
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The native parse of an ESLint stylish-formatter log, ported from {@code build-npm/_npm_parse_eslint.py}.
 * <p>
 * The scanner keeps the last file-header line it saw and files every {@code line:column severity message rule} row
 * below it as a {@link Category#LINT_ERROR} diagnostic, with the rule prefixed to the message, as in the original. The
 * problem summary ({@code ✖ N problems (E errors, W warnings)}) is parsed beside the rows and returned as
 * {@link EslintResult#problems()}. The summaries of a multi-run log are summed; a count too large for a {@code long}, or
 * a sum that overflows one or the {@code int} of a count, is reported as no summary, never as a wrapped count.
 * <p>
 * Two behaviours differ from the original, both recorded in ADR {@code core-build/003}. The original defines the summary
 * pattern and never reads it, so the counts it carries are lost; this port reports them. And a row whose message and rule
 * are separated by a single space does not match the original's pattern either, but this port reaches the same verdict
 * without the pattern's backtracking, so a hostile line cannot make the parse polynomial.
 * <p>
 * The parse says that it filed every failure ({@link ParsedBuild#everyFailureFiled()}) where the filed errors are as many
 * as the summaries state, with at least one, in a whole log that carries no marker of another tool of the npm family
 * and no chain of commands that ESLint is not the last link of ({@link NpmCommandChain}).
 * <p>
 * Every line is cut at {@link BuildLogText#MAX_LINE_LENGTH} characters by {@link BuildLogText#boundLines(String)} before
 * any pattern sees it, at the one entry both {@code parse} overloads share (ADR {@code core-build/007}).
 *
 * @since 0.1
 */
@UtilityClass
public class EslintOutputParser {

    private static final String ERROR = "error";

    @SuppressWarnings("java:S8786") // ported pattern; the fixtures pin its behaviour, a rewrite risks a silent change
    private static final Pattern FILE_PATH =
            Pattern.compile("^(/[^\\s:]+|[A-Z]:\\\\[^\\s:]+|\\.{0,2}/[^\\s:]+\\.\\w+)$");

    @SuppressWarnings("java:S8786") // ported pattern; the fixtures pin its behaviour, a rewrite risks a silent change
    private static final Pattern ISSUE_HEAD = Pattern.compile("^\\s+(\\d+):(\\d+)\\s+(error|warning)\\s+(.+)$");

    private static final Pattern PROBLEM_SUMMARY =
            Pattern.compile("[✖✗]\\s*(\\d+)\\s+problems?\\s*\\((\\d+)\\s+errors?,\\s*(\\d+)\\s+warnings?\\)");

    private static final Pattern PROBLEM_SUMMARY_START = Pattern.compile("[✖✗]\\s*\\d+\\s+problems?");

    /** What ESLint prints for a failure its problem summary does not count. */
    private static final List<String> UNCOUNTED_FAILURES =
            List.of("ESLint found too many warnings", "Oops! Something went wrong");

    /**
     * Parses an ESLint stylish-formatter log.
     *
     * @param logText the log text as the caller holds it; ANSI escape sequences are stripped here
     * @return the parsed result
     * @throws NullPointerException if the log text is null
     */
    public static EslintResult parse(String logText) {
        return parse(logText, false);
    }

    /**
     * Parses an ESLint stylish-formatter log whose text may be the tail of a log a read cut. The diagnostics are the same
     * as those of {@link #parse(String)}; a cut text never says that every failure is filed
     * ({@link ParsedBuild#everyFailureFiled()}), because the lost head can hold another one.
     *
     * @param logText the log text as the caller holds it; ANSI escape sequences are stripped here
     * @param cut     whether the text is the tail alone of a log the read cut
     * @return the parsed result
     * @throws NullPointerException if the log text is null
     */
    public static EslintResult parse(String logText, boolean cut) {
        Objects.requireNonNull(logText, "logText");
        return parseStripped(BuildLogText.stripAnsi(logText), cut);
    }

    /**
     * Reads and parses an ESLint stylish-formatter log.
     *
     * @param logFile the file to read
     * @return the parsed result
     */
    public static EslintResult parse(Path logFile) {
        var read = BuildLogText.readLog(logFile);
        return parseStripped(read.text(), read.cut());
    }

    private static EslintResult parseStripped(String logText, boolean cut) {
        List<String> lines = List.of(BuildLogText.boundLines(logText).split("\n", -1));
        List<Diagnostic> diagnostics = extractDiagnostics(lines);
        boolean failed = diagnostics.stream().anyMatch(diagnostic -> diagnostic.severity() == Severity.ERROR);
        BuildStatus status = failed ? BuildStatus.FAILURE : BuildStatus.SUCCESS;
        ParsedBuild build = ParsedBuild.builder().diagnostics(diagnostics).status(status).successMarker(false)
                .testCounts(null).noTestsRan(ParsedBuild.noTestsRanFrom(status, false, null, false))
                .skippedTests(List.of()).examinedPopulation(ExaminedPopulation.unknown())
                .everyFailureFiled(!cut && NpmTool.ESLINT.readsTheWholeRun(logText)
                        && isEveryErrorFiled(lines, diagnostics))
                .build();
        return new EslintResult(build, problemCounts(lines).orElse(null));
    }

    /**
     * Whether the filed errors are as many as the summaries of the log state, with at least one. An error row the parser
     * could not read and two errors that leave one diagnostic are then missing in the number, a summary without its parts
     * states none, and a failure ESLint counts nowhere (too many warnings, a crash) leaves the question open.
     */
    private static boolean isEveryErrorFiled(List<String> lines, List<Diagnostic> diagnostics) {
        long filed = diagnostics.stream().filter(diagnostic -> diagnostic.severity() == Severity.ERROR).count();
        if (filed == 0 || lines.stream().anyMatch(line -> UNCOUNTED_FAILURES.stream().anyMatch(line::contains))) {
            return false;
        }
        var stated = new ArrayList<String>();
        for (String line : lines) {
            Matcher summary = PROBLEM_SUMMARY.matcher(line);
            Matcher start = PROBLEM_SUMMARY_START.matcher(line);
            while (start.find()) {
                if (!summary.find(start.start()) || summary.start() != start.start()) {
                    return false;
                }
                stated.add(summary.group(2));
            }
        }
        return StatedCount.agrees(stated, filed);
    }

    private static List<Diagnostic> extractDiagnostics(List<String> lines) {
        var diagnostics = new ArrayList<Diagnostic>();
        var seen = new HashSet<String>();
        String currentFile = null;
        for (String rawLine : lines) {
            String line = withoutCarriageReturn(rawLine);
            Optional<String> file = filePath(line);
            if (file.isPresent()) {
                currentFile = file.get();
            } else if (currentFile != null) {
                Optional<Diagnostic> diagnostic = issue(line, currentFile);
                if (diagnostic.isPresent() && seen.add(DiagnosticCollector.key(diagnostic.get()))) {
                    diagnostics.add(diagnostic.get());
                }
            }
        }
        return List.copyOf(diagnostics);
    }

    private static Optional<String> filePath(String line) {
        Matcher matcher = FILE_PATH.matcher(line);
        return matcher.matches() ? Optional.of(matcher.group(1)) : Optional.empty();
    }

    private static Optional<Diagnostic> issue(String line, String file) {
        Matcher head = ISSUE_HEAD.matcher(line);
        if (!head.matches()) {
            return Optional.empty();
        }
        String remainder = head.group(4);
        int end = endWithoutTrailingWhitespace(remainder);
        int tokenStart = startOfLastToken(remainder, end);
        if (tokenStart < 0) {
            return Optional.empty();
        }
        int whitespaceStart = startOfWhitespaceRun(remainder, tokenStart);
        if (whitespaceStart <= 0 || tokenStart - whitespaceStart < 2) {
            return Optional.empty();
        }
        String message = remainder.substring(0, whitespaceStart).strip();
        if (message.isEmpty()) {
            return Optional.empty();
        }
        String rule = remainder.substring(tokenStart, end);
        Severity severity = ERROR.equals(head.group(3)) ? Severity.ERROR : Severity.WARNING;
        Integer lineNumber = position(head.group(1));
        Integer column = lineNumber == null ? null : position(head.group(2));
        return Optional.of(Diagnostic.builder().file(file).line(lineNumber).column(column)
                .message(DiagnosticCollector.stored(rule + ": " + message)).category(Category.LINT_ERROR)
                .severity(severity).build());
    }

    /**
     * Reads a line or column number, or reports it absent when the digits do not fit an {@code int}: a hostile or
     * truncated log must not make the parse throw.
     *
     * @param digits the digit run of the line or column
     * @return the number, or {@code null} when it is not representable
     */
    private static @Nullable Integer position(String digits) {
        try {
            return Integer.valueOf(digits);
        } catch (NumberFormatException _) {
            return null;
        }
    }

    private static int endWithoutTrailingWhitespace(String text) {
        int end = text.length();
        while (end > 0 && Character.isWhitespace(text.charAt(end - 1))) {
            end--;
        }
        return end;
    }

    private static int startOfLastToken(String text, int end) {
        int start = end;
        while (start > 0 && !Character.isWhitespace(text.charAt(start - 1))) {
            start--;
        }
        return start == 0 || start == end ? -1 : start;
    }

    private static int startOfWhitespaceRun(String text, int tokenStart) {
        int start = tokenStart;
        while (start > 0 && Character.isWhitespace(text.charAt(start - 1))) {
            start--;
        }
        return start;
    }

    /**
     * Sums the problem summaries of the log. Every addition is exact ({@link Math#addExact(long, long)}): a count too
     * large for a {@code long}, or a sum that overflows a {@code long} or does not fit the {@code int} of
     * {@link EslintResult.ProblemCounts}, is no summary, so a wrapped sum never reads as a printed count.
     *
     * @param lines the log lines
     * @return the summed counts, or empty when the log carries no summary or its counts cannot be represented
     */
    private static Optional<EslintResult.ProblemCounts> problemCounts(List<String> lines) {
        long errors = 0;
        long warnings = 0;
        boolean found = false;
        try {
            for (String rawLine : lines) {
                Matcher matcher = PROBLEM_SUMMARY.matcher(withoutCarriageReturn(rawLine));
                while (matcher.find()) {
                    found = true;
                    errors = Math.addExact(errors, Long.parseLong(matcher.group(2)));
                    warnings = Math.addExact(warnings, Long.parseLong(matcher.group(3)));
                }
            }
        } catch (NumberFormatException | ArithmeticException _) {
            return Optional.empty();
        }
        if (!found || errors > Integer.MAX_VALUE || warnings > Integer.MAX_VALUE) {
            return Optional.empty();
        }
        return Optional.of(new EslintResult.ProblemCounts((int) errors, (int) warnings));
    }

    private static String withoutCarriageReturn(String line) {
        return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
    }
}
