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
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The native parse of a {@code tsc} build log, ported from {@code build-npm/_npm_parse_typescript.py}.
 * <p>
 * The scanner reads the two diagnostic forms the compiler prints — {@code path(line,col): error TSnnnn: message} and
 * {@code path:line:col - error TSnnnn: message} — into one {@link Category#COMPILATION_ERROR} diagnostic each, carrying the
 * file, line, column and the {@code TS} code prefixed to the message.
 * <p>
 * One behaviour is a deliberate change against the original (ADR {@code core-build/003}): the original scans the second
 * form only when the first yielded nothing, so a log that mixes the two forms silently loses every {@code path:line:col -
 * error ...} diagnostic. This port scans both forms over every line and deduplicates across them.
 * <p>
 * The parse says that it filed every failure ({@link ParsedBuild#everyFailureFiled()}) where each error line is filed and
 * each count line agrees, in a whole log that carries no marker of another tool of the npm family and no
 * chain of commands that {@code tsc} is not the last link of ({@link NpmCommandChain}).
 * <p>
 * Every line is cut at {@link BuildLogText#MAX_LINE_LENGTH} characters by {@link BuildLogText#boundLines(String)} before
 * any pattern sees it, at the one entry both {@code parse} overloads share (ADR {@code core-build/007}).
 *
 * @since 0.1
 */
@UtilityClass
public class TypeScriptOutputParser {

    @SuppressWarnings("java:S8786") // ported pattern; the fixtures pin its behaviour, a rewrite risks a silent change
    private static final Pattern PARENTHESIZED =
            Pattern.compile("^(.+?)\\((\\d+),(\\d+)\\):\\s*(error)\\s+(TS\\d+):\\s*(.+)$");

    @SuppressWarnings("java:S8786") // ported pattern; the fixtures pin its behaviour, a rewrite risks a silent change
    private static final Pattern COLON_SEPARATED =
            Pattern.compile("^(.+?):(\\d+):(\\d+)\\s*-\\s*(error)\\s+(TS\\d+):\\s*(.+)$");

    private static final Pattern ERROR_CODE = Pattern.compile("\\berror TS\\d+\\b");

    private static final Pattern ERROR_COUNT = Pattern.compile("\\bFound (\\d+) errors?\\b");

    /**
     * Parses a TypeScript build log.
     *
     * @param logText the log text as the caller holds it; ANSI escape sequences are stripped here
     * @return the parsed build
     * @throws NullPointerException if the log text is null
     */
    public static ParsedBuild parse(String logText) {
        return parse(logText, false);
    }

    /**
     * Parses a TypeScript build log whose text may be the tail of a log a read cut. The diagnostics are the same as those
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
     * Reads and parses a TypeScript build log.
     *
     * @param logFile the file to read
     * @return the parsed build
     */
    public static ParsedBuild parse(Path logFile) {
        var read = BuildLogText.readLog(logFile);
        return parseStripped(read.text(), read.cut());
    }

    private static ParsedBuild parseStripped(String logText, boolean cut) {
        List<String> lines = List.of(BuildLogText.boundLines(logText).split("\n", -1));
        List<Diagnostic> diagnostics = DiagnosticCollector.collect(lines, TypeScriptOutputParser::filedDiagnostic);
        BuildStatus status = diagnostics.isEmpty() ? BuildStatus.SUCCESS : BuildStatus.FAILURE;
        return ParsedBuild.builder().diagnostics(diagnostics).status(status).successMarker(false).testCounts(null)
                .noTestsRan(ParsedBuild.noTestsRanFrom(status, false, null, false)).skippedTests(List.of())
                .examinedPopulation(ExaminedPopulation.unknown())
                .everyFailureFiled(!cut && NpmTool.TYPESCRIPT.readsTheWholeRun(logText)
                        && isEveryErrorFiled(logText, diagnostics.size()))
                .build();
    }

    /**
     * Whether each line that holds an {@code error TSnnnn} left a diagnostic, with at least one, and each count line
     * {@code Found N errors} states the errors printed since the count line before it. An error without a file, one in a
     * form the parser does not know and two errors that leave one diagnostic are lines without a diagnostic of their own.
     */
    private static boolean isEveryErrorFiled(String logText, int filed) {
        int errors = 0;
        int sinceLastCount = 0;
        for (String line : logText.split("\n", -1)) {
            Matcher count = ERROR_COUNT.matcher(line);
            if (ERROR_CODE.matcher(line).find()) {
                errors++;
                sinceLastCount++;
            } else if (count.find()) {
                if (!StatedCount.agrees(List.of(count.group(1)), sinceLastCount)) {
                    return false;
                }
                sinceLastCount = 0;
            }
        }
        return errors > 0 && errors == filed;
    }

    private static Optional<Diagnostic> filedDiagnostic(String rawLine) {
        String line = withoutCarriageReturn(rawLine);
        return diagnostic(PARENTHESIZED.matcher(line)).or(() -> diagnostic(COLON_SEPARATED.matcher(line)));
    }

    private static Optional<Diagnostic> diagnostic(Matcher matcher) {
        if (!matcher.matches()) {
            return Optional.empty();
        }
        String message = matcher.group(5) + ": " + matcher.group(6);
        Integer line = position(matcher.group(2));
        Integer column = line == null ? null : position(matcher.group(3));
        return Optional.of(Diagnostic.builder().file(matcher.group(1)).line(line).column(column)
                .message(DiagnosticCollector.stored(message)).category(Category.COMPILATION_ERROR)
                .severity(Severity.ERROR).build());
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

    private static String withoutCarriageReturn(String line) {
        return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
    }
}
