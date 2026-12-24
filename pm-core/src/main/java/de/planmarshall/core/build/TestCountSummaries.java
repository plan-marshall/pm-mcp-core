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
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

/**
 * The one contract that classifies a file-less test-count summary diagnostic of a build log across the parsers: a
 * Maven {@code Tests run: ...} line, a Gradle {@code N tests completed, M failed} line, a Jest
 * {@code Tests: ... total} line and a pytest summary line. Both the baseline-attribution side ({@link BaselineRedRow})
 * and the parser registry ({@code BuildLogParsers} in {@code pm-runtime}) read this contract, so a summary is never
 * mistaken for a located failure and the classifier does not drift between layers.
 * <p>
 * {@link #counts(Diagnostic)} reads the failing count of a Maven and of a Gradle summary, the two the parsers file, so
 * the baseline match compares two summaries by that count and not by their totals ({@link BaselineVerdictEngine}). The
 * Jest and pytest parsers file no summary line, so their forms are classified here and their counts are not read: such a
 * diagnostic is matched by its fingerprint.
 *
 * @since 0.1
 */
@UtilityClass
public class TestCountSummaries {

    private static final Pattern GRADLE_SUMMARY = Pattern.compile(
            "^\\s*\\d+\\s+tests?\\s+completed(?:,\\s*\\d+\\s+failed)?(?:,\\s*\\d+\\s+skipped)?\\s*$");
    /** The word a summary of pytest and of Gradle puts after its failing count. */
    private static final String FAILED = "failed";
    private static final Set<String> PYTEST_STATUSES = Set.of("passed", FAILED, "skipped", "error", "errors",
            "warning", "warnings", "deselected", "xfailed", "xpassed");

    /** The shape of every Gradle summary: its line holds counts and nothing else. */
    private static final String GRADLE_SHAPE = "gradle";

    /** The start of the shape of a Maven summary, before what the line holds after its counts. */
    private static final String MAVEN_SHAPE = "maven";

    /** A count of more digits is no count a build prints, and it is not read. */
    private static final int MAX_COUNT_DIGITS = 9;

    /**
     * What the baseline match reads of a test-count summary in place of its text.
     *
     * @param shape   the summary without its counts and its run time, behind the name of its build tool: two summaries
     *                of one shape are the same line but for those figures, so one is the counterpart of the other. A
     *                Gradle summary holds nothing but counts; a Maven one keeps what follows them, which for the line
     *                of a test class is its result marker and the class
     * @param failing the failing count of the summary: Maven's failures and errors, Gradle's failed tests
     * @since 0.1
     */
    public record Counts(String shape, long failing) {

        /**
         * Refuses an absent shape.
         *
         * @throws NullPointerException if the shape is {@code null}
         */
        public Counts {
            Objects.requireNonNull(shape, "shape");
        }

        /**
         * Whether the summary counts a whole test run, of a Maven module or a Gradle task, and not one test class: its
         * line holds its counts and nothing after them.
         *
         * @return whether the shape is that of a summary of a whole run
         */
        public boolean ofAWholeRun() {
            return MAVEN_SHAPE.equals(shape) || GRADLE_SHAPE.equals(shape);
        }
    }

    /**
     * Reads the shape and the failing count of a summary.
     *
     * @param diagnostic the diagnostic to read
     * @return the counts of a Maven or a Gradle summary; empty for every other diagnostic, also for a summary of
     *         another build tool and for one whose counts cannot be read
     */
    public static Optional<Counts> counts(Diagnostic diagnostic) {
        Objects.requireNonNull(diagnostic, "diagnostic");
        if (isMavenSummary(diagnostic)) {
            String message = FailureFingerprint.normalize(diagnostic.message());
            return MavenCountLine.parse(message).map(line -> new Counts(
                    MAVEN_SHAPE + BuildToolLines.withoutRunTime(message).substring(line.end()), line.failing()));
        }
        return isGradleSummary(diagnostic) ? gradleCounts(diagnostic.message()) : Optional.empty();
    }

    /**
     * The failing tests the summaries of one run state. A summary of a test class and a summary of a whole test run
     * count the same tests, so the two kinds are added up apart and the larger sum is the answer: the classes of a run
     * are independent of each other, and so are the runs of several modules or tasks. A run whose log holds the
     * summaries of two classes with one failing test each states two failing tests, also where it holds no summary of
     * the whole run.
     *
     * @param diagnostics the diagnostics of the run
     * @return the failing tests its Maven and Gradle summaries state, {@code 0} where it holds none
     */
    public static long statedFailing(List<Diagnostic> diagnostics) {
        Objects.requireNonNull(diagnostics, "diagnostics");
        List<Counts> stated = diagnostics.stream().map(TestCountSummaries::counts).flatMap(Optional::stream).toList();
        long ofRuns = stated.stream().filter(Counts::ofAWholeRun).mapToLong(Counts::failing).sum();
        long ofClasses = stated.stream().filter(counts -> !counts.ofAWholeRun()).mapToLong(Counts::failing).sum();
        return Math.max(ofRuns, ofClasses);
    }

    /** The failing count of a Gradle summary: the figure before {@code failed}, or none where every test passed. */
    private static Optional<Counts> gradleCounts(String message) {
        var tokens = whitespaceTokens(message);
        for (int index = 1; index < tokens.size(); index++) {
            if (tokens.get(index).startsWith(FAILED)) {
                String before = tokens.get(index - 1);
                String figure = before.substring(before.lastIndexOf(',') + 1);
                return figure.length() > MAX_COUNT_DIGITS ? Optional.empty()
                        : Optional.of(new Counts(GRADLE_SHAPE, Long.parseLong(figure)));
            }
        }
        return Optional.of(new Counts(GRADLE_SHAPE, 0));
    }

    /**
     * @param diagnostic the diagnostic to classify
     * @return whether the diagnostic is a test-count summary line of any supported build system
     */
    public static boolean isSummary(Diagnostic diagnostic) {
        Objects.requireNonNull(diagnostic, "diagnostic");
        return isMavenSummary(diagnostic) || isGradleSummary(diagnostic) || isNpmSummary(diagnostic)
                || isPyprojectSummary(diagnostic);
    }

    private static boolean isTestParserDiagnostic(Diagnostic diagnostic) {
        return diagnostic.file() == null && diagnostic.category() == Category.TEST_FAILURE;
    }

    /**
     * @param diagnostic the diagnostic to classify
     * @return whether the diagnostic is Maven's {@code Tests run:} summary line
     */
    public static boolean isMavenSummary(Diagnostic diagnostic) {
        return isTestParserDiagnostic(diagnostic) && diagnostic.message().startsWith("Tests run:");
    }

    /**
     * @param diagnostic the diagnostic to classify
     * @return whether the diagnostic is Gradle's {@code N tests completed} summary line
     */
    public static boolean isGradleSummary(Diagnostic diagnostic) {
        return isTestParserDiagnostic(diagnostic) && GRADLE_SUMMARY.matcher(diagnostic.message()).matches();
    }

    /**
     * @param diagnostic the diagnostic to classify
     * @return whether the diagnostic is the npm test family's Jest {@code Tests: ... total} or
     *         {@code Test Suites: ... total} summary line
     */
    public static boolean isNpmSummary(Diagnostic diagnostic) {
        return isTestParserDiagnostic(diagnostic) && isJestSummary(diagnostic.message());
    }

    private static boolean isJestSummary(String message) {
        var trimmed = message.strip();
        String rest;
        if (trimmed.startsWith("Tests:")) {
            rest = trimmed.substring("Tests:".length()).strip();
        } else if (trimmed.startsWith("Test Suites:")) {
            rest = trimmed.substring("Test Suites:".length()).strip();
        } else {
            return false;
        }
        var entries = rest.split(",", -1);
        for (int index = 0; index < entries.length; index++) {
            var parts = whitespaceTokens(entries[index].strip());
            if (parts.size() != 2 || !isDigits(parts.getFirst())) {
                return false;
            }
            boolean total = "total".equals(parts.getLast());
            if (index == entries.length - 1) {
                if (!total) {
                    return false;
                }
            } else if (total) {
                return false;
            }
        }
        return entries.length > 0;
    }

    private static boolean isDigits(String token) {
        if (token.isEmpty()) {
            return false;
        }
        for (int index = 0; index < token.length(); index++) {
            if (!Character.isDigit(token.charAt(index))) {
                return false;
            }
        }
        return true;
    }

    /**
     * @param diagnostic the diagnostic to classify
     * @return whether the diagnostic is a pyproject pytest summary line
     */
    public static boolean isPyprojectSummary(Diagnostic diagnostic) {
        return isTestParserDiagnostic(diagnostic) && isPytestSummary(diagnostic.message());
    }

    private static boolean isPytestSummary(String message) {
        var tokens = whitespaceTokens(stripDecorations(message));
        int durationIndex = tokens.size() - 1;
        if (durationIndex >= 0 && isParenthesizedDuration(tokens.get(durationIndex))) {
            durationIndex--;
        }
        if (durationIndex < 2 || !"in".equals(tokens.get(durationIndex - 1))
                || !isDuration(tokens.get(durationIndex))) {
            return false;
        }
        return arePytestEntries(String.join(" ", tokens.subList(0, durationIndex - 1)));
    }

    private static boolean isParenthesizedDuration(String token) {
        if (token.length() < 4 || token.charAt(0) != '(' || token.charAt(token.length() - 1) != ')') {
            return false;
        }
        boolean digit = false;
        for (int index = 1; index < token.length() - 1; index++) {
            char value = token.charAt(index);
            if (value >= '0' && value <= '9') {
                digit = true;
            } else if (value != ':' && value != '.') {
                return false;
            }
        }
        return digit;
    }

    private static String stripDecorations(String message) {
        int start = 0;
        int end = message.length();
        while (start < end && isDecoration(message.charAt(start))) {
            start++;
        }
        while (end > start && isDecoration(message.charAt(end - 1))) {
            end--;
        }
        return message.substring(start, end);
    }

    private static boolean isDecoration(char value) {
        return value == '=' || Character.isWhitespace(value);
    }

    private static List<String> whitespaceTokens(String text) {
        var tokens = new ArrayList<String>();
        int index = 0;
        while (index < text.length()) {
            while (index < text.length() && Character.isWhitespace(text.charAt(index))) {
                index++;
            }
            int start = index;
            while (index < text.length() && !Character.isWhitespace(text.charAt(index))) {
                index++;
            }
            if (index > start) {
                tokens.add(text.substring(start, index));
            }
        }
        return tokens;
    }

    private static boolean isDuration(String token) {
        if (token.length() < 2 || token.charAt(token.length() - 1) != 's') {
            return false;
        }
        boolean digit = false;
        boolean dot = false;
        for (int index = 0; index < token.length() - 1; index++) {
            char value = token.charAt(index);
            if (value >= '0' && value <= '9') {
                digit = true;
            } else if (value == '.' && !dot) {
                dot = true;
            } else {
                return false;
            }
        }
        return digit;
    }

    private static boolean arePytestEntries(String counts) {
        if ("no tests ran".equals(counts)) {
            return true;
        }
        int index = 0;
        boolean first = true;
        while (index < counts.length()) {
            if (!first) {
                if (counts.charAt(index) != ',') {
                    return false;
                }
                index = skipWhitespace(counts, index + 1);
                if (index >= counts.length()) {
                    return false;
                }
            }
            int entryEnd = parsePytestEntry(counts, index);
            if (entryEnd < 0) {
                return false;
            }
            index = skipWhitespace(counts, entryEnd);
            if (index < counts.length() && counts.charAt(index) != ',') {
                return false;
            }
            first = false;
        }
        return !first;
    }

    private static int parsePytestEntry(String counts, int start) {
        int index = start;
        while (index < counts.length() && Character.isDigit(counts.charAt(index))) {
            index++;
        }
        if (index == start) {
            return -1;
        }
        int afterDigits = index;
        index = skipWhitespace(counts, index);
        if (index == afterDigits) {
            return -1;
        }
        int statusStart = index;
        while (index < counts.length() && Character.isLetter(counts.charAt(index))) {
            index++;
        }
        return PYTEST_STATUSES.contains(counts.substring(statusStart, index)) ? index : -1;
    }

    private static int skipWhitespace(String text, int start) {
        int index = start;
        while (index < text.length() && Character.isWhitespace(text.charAt(index))) {
            index++;
        }
        return index;
    }
}
