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

import java.util.List;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The result of parsing one build log: its diagnostics, its status, its counts and the verdict on the test population.
 * <p>
 * The record separates three facts a consumer must not conflate:
 * <ul>
 * <li>{@link #status()} is what the tool printed; {@link #successMarker()} is the positive marker it was derived from,
 * so a green banner over a failing test stays visible instead of being resolved here.</li>
 * <li>{@link #testCounts()} is {@code null} when the log carried no count line at all, {@link TestCounts.Unmeasured}
 * when it carried counts the parser could not aggregate, and {@link TestCounts.Measured} otherwise. Nothing reports a
 * zero in place of an absence (the aggregation defect PM-WATCH-JOB-10 recorded, closed by this package and deleted from
 * the watch document).</li>
 * <li>{@link #noTestsRan()} is a verdict, not the complement of a count: it holds only when the build reported success,
 * the tool printed its own positive "no tests" marker, and the log carried no count line. A measured count of zero never
 * produces it. {@link #noTestsRanFrom} states that rule once; the canonical constructor checks the part of
 * it the other components can express — a successful, marked build with no count — because the marker itself is an input
 * of the parse, not a component of the result.</li>
 * <li>{@link #examinedPopulation()} is the set of modules the log says it compiled and tested, as {@link
 * ExaminedPopulation.Unknown} when the log named none: the gate's examined-population check reads it, and an unknown
 * population never passes that check (Job Runtime § Gate Honesty Verification, item 1; ADR {@code core-build/019}).</li>
 * <li>{@link #everyFailureFiled()} says whether {@link #diagnostics()} holds an entry for every failure the log states.
 * A parser files the lines its patterns know, so a failure in other words can be missing beside one that is filed. The
 * baseline proof reads it (Job Runtime § Gate Honesty Verification, item 4): a red is never explained by a failure of the
 * base while another one may stand unfiled beside it. Each tool has its own rule: Maven files every error line, so only a
 * cut log and a dropped line with other words lose one; the parsers of Gradle, TypeScript, ESLint, Jest, pytest, mypy and
 * ruff compare the number of failures the tool states with what they filed, and those of TypeScript, ESLint and Jest say
 * {@code false} where a chain of commands can have stopped before its end ({@link NpmCommandChain}); TAP and npm's own
 * errors state no number that compares and are never complete. A parse that does not know says {@code false}, which is also the value of a builder
 * that does not set it.</li>
 * <li>{@link #mayHaveStoppedEarly()} says whether the log reads as if the run ended before it reached every module.
 * Maven lists the modules it did not build as {@code SKIPPED}. A Gradle build ends at its first failed task unless it
 * was started with {@code --continue}, and its log does not say which, so a failed one answers {@code true}. Pytest
 * prints a banner for a run that ended before its last test. The parsers of the npm tools say {@code false}: a chain of
 * commands they see to have stopped is one whose failures are not all filed. A log can quote such a line, so the member
 * says something about a run that failed only.</li>
 * </ul>
 *
 * @param diagnostics        the diagnostics in log order — or, for a log that several tools wrote, grouped by tool in the
 *                           order the parser handles them — never null
 * @param status             the status derived from the tool's markers, never null
 * @param successMarker      whether the tool printed its positive success marker
 * @param testCounts         the test counts, or {@code null} when the log carried none
 * @param noTestsRan         whether the build positively reported that it ran no tests
 * @param skippedTests       the tests that skipped themselves at run time, per module; never null, empty when the log
 *                           named none
 * @param examinedPopulation the modules the log says it compiled and tested, never null
 * @param everyFailureFiled  whether the parse filed a diagnostic for every failure the log states; {@code false} when it
 *                           did not or does not know
 * @param mayHaveStoppedEarly whether the log reads as if the run ended before it reached every module
 * @since 0.1
 */
@Builder
public record ParsedBuild(
List<Diagnostic> diagnostics,
BuildStatus status,
boolean successMarker,
@Nullable TestCounts testCounts,
boolean noTestsRan,
List<SkippedTest> skippedTests,
ExaminedPopulation examinedPopulation,
boolean everyFailureFiled,
boolean mayHaveStoppedEarly) {

    /**
     * The five-member shape of a parse that recorded no skipped test and no examined population, and that filed a
     * diagnostic for every failure.
     *
     * @param diagnostics   the diagnostics in log order
     * @param status        the status derived from the tool's markers
     * @param successMarker whether the tool printed its positive success marker
     * @param testCounts    the test counts, or {@code null} when the log carried none
     * @param noTestsRan    whether the build positively reported that it ran no tests
     */
    public ParsedBuild(List<Diagnostic> diagnostics, BuildStatus status, boolean successMarker,
            @Nullable TestCounts testCounts, boolean noTestsRan) {
        this(diagnostics, status, successMarker, testCounts, noTestsRan, List.of(), ExaminedPopulation.unknown(),
                true, false);
    }

    /**
     * The six-member shape of a parse that recorded skipped tests but no examined population, and that filed a
     * diagnostic for every failure.
     *
     * @param diagnostics   the diagnostics in log order
     * @param status        the status derived from the tool's markers
     * @param successMarker whether the tool printed its positive success marker
     * @param testCounts    the test counts, or {@code null} when the log carried none
     * @param noTestsRan    whether the build positively reported that it ran no tests
     * @param skippedTests  the tests that skipped themselves at run time, per module
     */
    public ParsedBuild(List<Diagnostic> diagnostics, BuildStatus status, boolean successMarker,
            @Nullable TestCounts testCounts, boolean noTestsRan, List<SkippedTest> skippedTests) {
        this(diagnostics, status, successMarker, testCounts, noTestsRan, skippedTests, ExaminedPopulation.unknown(),
                true, false);
    }

    /**
     * The seven-member shape of a parse that filed a diagnostic for every failure.
     *
     * @param diagnostics        the diagnostics in log order
     * @param status             the status derived from the tool's markers
     * @param successMarker      whether the tool printed its positive success marker
     * @param testCounts         the test counts, or {@code null} when the log carried none
     * @param noTestsRan         whether the build positively reported that it ran no tests
     * @param skippedTests       the tests that skipped themselves at run time, per module
     * @param examinedPopulation the modules the log says it compiled and tested
     */
    public ParsedBuild(List<Diagnostic> diagnostics, BuildStatus status, boolean successMarker,
            @Nullable TestCounts testCounts, boolean noTestsRan, List<SkippedTest> skippedTests,
            ExaminedPopulation examinedPopulation) {
        this(diagnostics, status, successMarker, testCounts, noTestsRan, skippedTests, examinedPopulation, true,
                false);
    }

    /**
     * Validates the verdict and freezes the diagnostics and the skipped tests.
     *
     * @throws IllegalArgumentException if {@code noTestsRan} is claimed without a successful build carrying no count
     * @throws NullPointerException     if the diagnostics, the status, an element of the diagnostics, the skipped
     *                                  tests, or {@code examinedPopulation} is null
     */
    public ParsedBuild {
        Objects.requireNonNull(status, "status");
        diagnostics = List.copyOf(diagnostics);
        skippedTests = List.copyOf(Objects.requireNonNull(skippedTests, "skippedTests"));
        Objects.requireNonNull(examinedPopulation, "examinedPopulation");
        if (noTestsRan
                && (status != BuildStatus.SUCCESS || !successMarker || testCounts != null)) {
            throw new IllegalArgumentException(
                    "no_tests_ran needs a successful build with its success marker and no test count");
        }
    }

    /**
     * Decides the {@code no_tests_ran} verdict of a parse: the rule is stated here once, beside the constructor that
     * enforces it, so no parser can restate it differently.
     *
     * @param status        the status the tool printed
     * @param successMarker whether the tool printed its positive success marker
     * @param testCounts    the test counts of the parse, {@code null} when the log carried no count line
     * @param noTestsMarker whether the tool printed its own positive "no tests" marker
     * @return whether the build positively reported that it ran no test
     */
    public static boolean noTestsRanFrom(BuildStatus status, boolean successMarker,
            @Nullable TestCounts testCounts, boolean noTestsMarker) {
        return status == BuildStatus.SUCCESS && successMarker && testCounts == null && noTestsMarker;
    }
}
