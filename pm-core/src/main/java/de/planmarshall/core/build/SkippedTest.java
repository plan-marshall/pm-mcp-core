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
 * is no divergence. It is recorded here, per module of the realized footprint, with the reason the parser read, which is
 * {@code null} where the log gives none. The record blocks nothing, changes no {@link GateCoverage} and is never
 * rendered to the model.
 *
 * @param module the module the parser read the test under, never blank
 * @param test   the test name as the log printed it, never blank
 * @param reason the skip reason the log printed, or {@code null} where it printed none
 * @since 0.1
 */
public record SkippedTest(String module, String test, @Nullable String reason) {

    /**
     * Validates the record.
     *
     * @throws IllegalArgumentException if the module or the test name is blank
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
        if (reason != null && reason.isBlank()) {
            reason = null;
        }
    }
}
