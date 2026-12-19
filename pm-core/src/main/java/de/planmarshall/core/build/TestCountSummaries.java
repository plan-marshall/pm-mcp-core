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
    private static final Pattern JEST_SUMMARY = Pattern.compile("^Tests:.*\\btotal\\b");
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

    /**
     * @param diagnostic the diagnostic to classify
     * @return whether the diagnostic is Maven's {@code Tests run:} summary line
     */
    public static boolean isMavenSummary(Diagnostic diagnostic) {
        return diagnostic.file() == null && diagnostic.message().startsWith("Tests run:");
    }

    /**
     * @param diagnostic the diagnostic to classify
     * @return whether the diagnostic is Gradle's {@code N tests completed} summary line
     */
    public static boolean isGradleSummary(Diagnostic diagnostic) {
        return diagnostic.file() == null && GRADLE_SUMMARY.matcher(diagnostic.message()).matches();
    }

    /**
     * @param diagnostic the diagnostic to classify
     * @return whether the diagnostic is the npm test family's Jest {@code Tests: ... total} summary line
     */
    public static boolean isNpmSummary(Diagnostic diagnostic) {
        return diagnostic.file() == null && JEST_SUMMARY.matcher(diagnostic.message()).find();
    }

    /**
     * @param diagnostic the diagnostic to classify
     * @return whether the diagnostic is a pyproject pytest summary line
     */
    public static boolean isPyprojectSummary(Diagnostic diagnostic) {
        return diagnostic.file() == null && isPytestSummary(diagnostic.message());
    }

    private static boolean isPytestSummary(String message) {
        var tokens = whitespaceTokens(stripDecorations(message));
        if (tokens.size() < 3 || !"in".equals(tokens.get(tokens.size() - 2))
                || !isDuration(tokens.get(tokens.size() - 1))) {
            return false;
        }
        return arePytestEntries(String.join(" ", tokens.subList(0, tokens.size() - 2)));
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
                index++;
                while (index < counts.length() && Character.isWhitespace(counts.charAt(index))) {
                    index++;
                }
                if (index >= counts.length()) {
                    return false;
                }
            }
            int digitStart = index;
            while (index < counts.length() && Character.isDigit(counts.charAt(index))) {
                index++;
            }
            if (index == digitStart) {
                return false;
            }
            int whitespaceStart = index;
            while (index < counts.length() && Character.isWhitespace(counts.charAt(index))) {
                index++;
            }
            if (index == whitespaceStart) {
                return false;
            }
            int statusStart = index;
            while (index < counts.length() && Character.isLetter(counts.charAt(index))) {
                index++;
            }
            if (!PYTEST_STATUSES.contains(counts.substring(statusStart, index))) {
                return false;
            }
            while (index < counts.length() && Character.isWhitespace(counts.charAt(index))) {
                index++;
            }
            if (index < counts.length() && counts.charAt(index) != ',') {
                return false;
            }
            first = false;
        }
        return !first;
    }
}
