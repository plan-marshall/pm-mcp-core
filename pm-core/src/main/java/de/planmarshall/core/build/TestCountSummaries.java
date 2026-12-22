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
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

/**
 * The one contract that classifies a file-less test-count summary diagnostic of a build log across the parsers: a
 * Maven {@code Tests run: ...} line, a Gradle {@code N tests completed, M failed} line, a Jest
 * {@code Tests: ... total} line and a pytest summary line. Both the baseline-attribution side ({@link BaselineRedRow})
 * and the parser registry ({@code BuildLogParsers} in {@code pm-runtime}) read this contract, so a summary is never
 * mistaken for a located failure and the classifier does not drift between layers.
 *
 * @since 0.1
 */
@UtilityClass
public class TestCountSummaries {

    private static final Pattern GRADLE_SUMMARY = Pattern.compile(
            "^\\s*\\d+\\s+tests?\\s+completed(?:,\\s*\\d+\\s+failed)?(?:,\\s*\\d+\\s+skipped)?\\s*$");
    private static final Set<String> PYTEST_STATUSES = Set.of("passed", "failed", "skipped", "error", "errors",
            "warning", "warnings", "deselected", "xfailed", "xpassed");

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
