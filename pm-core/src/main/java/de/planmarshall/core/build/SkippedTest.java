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

    /** The schema's bound on the test name. */
    public static final int MAX_TEST = 512;

    /** The schema's bound on the skip reason. */
    public static final int MAX_REASON = 1000;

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
        if (test.length() > MAX_TEST) {
            throw new IllegalArgumentException("a skipped test name is at most " + MAX_TEST + " characters");
        }
        if (reason != null && reason.isBlank()) {
            reason = null;
        }
        if (reason != null && reason.length() > MAX_REASON) {
            throw new IllegalArgumentException("a skip reason is at most " + MAX_REASON + " characters");
        }
    }

    /**
     * Records a skipped test read from a build log, cutting a value longer than the schema's bound.
     * <p>
     * The parsers read untrusted log text whose per-line cap admits a name or reason longer than the schema's bounds, so
     * a value is cut here rather than thrown: a throwing parse would lose every diagnostic of the run for one hostile
     * line. A caller that already holds a bounded value uses the constructor, which refuses an over-long one.
     *
     * @param module the module label the parser read the test under
     * @param test   the test name as the log printed it
     * @param reason the skip reason the log printed, or {@code null} where it printed none
     * @return the record
     */
    public static SkippedTest recorded(String module, String test, @Nullable String reason) {
        return new SkippedTest(module, cut(test, MAX_TEST), reason == null ? null : cut(reason, MAX_REASON));
    }

    private static String cut(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
