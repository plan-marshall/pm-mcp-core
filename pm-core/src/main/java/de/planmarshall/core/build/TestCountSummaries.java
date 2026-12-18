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

import java.util.Objects;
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
    private static final String PYTEST_ENTRY =
            "\\d+\\s+(?:passed|failed|skipped|errors?|warnings?|deselected|xfailed|xpassed)";
    private static final Pattern PYTEST_SUMMARY = Pattern.compile(
            "^\\s*=*\\s*(?:" + PYTEST_ENTRY + "(?:\\s*,\\s*" + PYTEST_ENTRY + ")*|no tests ran)"
                    + "\\s+in\\s+[\\d.]+s\\s*=*\\s*$");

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
        return diagnostic.file() == null && PYTEST_SUMMARY.matcher(diagnostic.message()).matches();
    }
}
