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
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * One test a build run skipped at run time (Job Runtime § Gate Honesty Verification, item 3).
 * <p>
 * A test that skips itself — an assumption, a skip marker, a missing fixture — was not excluded by the run's filter and
 * is no divergence. It is recorded here with the module the parser read it under — the settlement maps that label to the
 * module of the realized footprint — and with the reason the parser read, which is {@code null} where the log gives
 * none. The record blocks nothing, changes no {@link GateCoverage} and is never rendered to the model.
 *
 * @param module the module label the parser read the test under, never blank
 * @param test   the test name as the log printed it, never blank
 * @param reason the skip reason the log printed, or {@code null} where it printed none
 * @since 0.1
 */
public record SkippedTest(String module, String test, @Nullable String reason) {

    /** The schema's bound on the test name, counted in code points. */
    public static final int MAX_TEST = 512;

    /** The schema's bound on the skip reason, counted in code points. */
    public static final int MAX_REASON = 1000;

    /** The label of a path that names no module segment. */
    private static final String ROOT_MODULE = "root";

    /**
     * Validates the record.
     *
     * @throws IllegalArgumentException if the module or the test name is blank, or a value exceeds the schema's bound
     * @throws NullPointerException     if the module or the test name is null
     */
    public SkippedTest {
        Objects.requireNonNull(module, "module");
        Objects.requireNonNull(test, "test");
        if (module.isBlank()) {
            throw new IllegalArgumentException("a skipped test needs its module");
        }
        if (test.isBlank()) {
            throw new IllegalArgumentException("a skipped test needs its test name");
        }
        if (codePoints(test) > MAX_TEST) {
            throw new IllegalArgumentException("a skipped test name is at most " + MAX_TEST + " characters");
        }
        if (reason != null && reason.isBlank()) {
            reason = null;
        }
        if (reason != null && codePoints(reason) > MAX_REASON) {
            throw new IllegalArgumentException("a skip reason is at most " + MAX_REASON + " characters");
        }
    }

    /**
     * Records a skipped test read from a build log, cutting a value longer than the schema's bound.
     * <p>
     * The parsers read untrusted log text whose per-line cap admits a name or reason longer than the schema's bounds, so
     * a value is cut here rather than thrown: a throwing parse would lose every diagnostic of the run for one hostile
     * line. For the same reason a line that leaves no label to record the test under — a blank module or a blank test
     * name, which the schema refuses — records nothing and returns empty, and never throws. The test name is cut before it
     * is judged, so a name whose first {@value #MAX_TEST} code points hold nothing visible is blank after the cut and is
     * dropped as well. A caller that already holds a bounded value uses the constructor, which refuses an over-long one.
     *
     * @param module the module label the parser read the test under
     * @param test   the test name as the log printed it
     * @param reason the skip reason the log printed, or {@code null} where it printed none
     * @return the record, or empty when the log named no label the schema accepts
     */
    public static Optional<SkippedTest> recorded(String module, String test, @Nullable String reason) {
        String cutTest = cut(test, MAX_TEST);
        if (module.isBlank() || cutTest.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(new SkippedTest(module, cutTest, reason == null ? null : cut(reason, MAX_REASON)));
    }

    /**
     * Derives the module label of a skipped test from the path its log line names: the first non-empty segment, so an
     * absolute path whose first segment is empty names the segment after its separator ({@code /abs/x.py} is
     * {@code abs}). A path without a separator, or one whose only non-empty segment is a file name — a leading separator
     * and a file name alone, {@code /x.js} — names no module and is the root module {@code root}: a file name is no
     * module. An empty trailing segment names nothing, so {@code a/} answers {@code a} where the pre-ADR-018 code
     * answered {@code root}; a path of several segments is unaffected ({@code a/b/} is {@code a}).
     * <p>
     * This derivation intentionally differs from {@link TestScopeDivergence}'s internal {@code moduleForPath}:
     * {@code moduleOf} always takes the first non-empty segment, whereas {@code moduleForPath} reads the segment after
     * {@code marketplace/bundles/} or a registered test root and returns {@code null} otherwise (so {@code test/foo/x.py}
     * is {@code test} here and {@code foo} there). The Jest and pytest parsers share this derivation, so their labels
     * stay consistent (ADR {@code core-build/018}); {@code root} is the label the Gradle root-task fixture pins.
     *
     * @param path the path the log line names
     * @return the module label, never blank
     */
    static String moduleOf(String path) {
        if (path.indexOf('/') < 0) {
            return ROOT_MODULE;
        }
        String[] segments = path.split("/", -1);
        boolean trailingSeparator = segments.length > 1 && segments[segments.length - 1].isEmpty();
        for (int index = 0; index < segments.length; index++) {
            if (segments[index].isBlank()) {
                continue;
            }
            boolean fileOnly = index == segments.length - 1 && !trailingSeparator;
            return fileOnly ? ROOT_MODULE : segments[index];
        }
        return ROOT_MODULE;
    }

    private static String cut(String value, int max) {
        int codePoints = codePoints(value);
        if (codePoints <= max) {
            return value;
        }
        return value.substring(0, value.offsetByCodePoints(0, max));
    }

    private static int codePoints(String value) {
        return value.codePointCount(0, value.length());
    }
}
