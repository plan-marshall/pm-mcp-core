/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import java.util.Objects;

import de.planmarshall.core.spi.EpicSettingsSource;

/**
 * An epic's three coordination settings: {@code parallelization_scope}, {@code auto_start} and
 * {@code overlap_max_files} (Model Work § Epic Workflow, creation transaction). The bounds are those
 * {@code EffectiveConfigKeys} declares: the scope is at least 1 and the overlap limit lies in 0 to 20.
 * <p>
 * The values, including the machine defaults of unset project values, arrive through {@link EpicSettingsSource}; this
 * class reads no default of its own and only validates the bounds. An out-of-bound value is refused.
 *
 * @param parallelizationScope the upper limit of running, pausing and paused plans, at least 1
 * @param autoStart            whether the epic starts every admitted row by itself
 * @param overlapMaxFiles      how many files a row's surface may share with a running plan, 0 to 20
 * @since 0.1
 */
public record EpicSettings(int parallelizationScope, boolean autoStart, int overlapMaxFiles) {

    /** The bound {@code EffectiveConfigKeys} declares for {@code overlap_max_files}. */
    public static final int OVERLAP_MAX_FILES_BOUND = 20;

    /**
     * @throws IllegalArgumentException if a value lies outside its bound
     */
    public EpicSettings {
        if (parallelizationScope < 1) {
            throw new IllegalArgumentException(
                    "'parallelization_scope' is at least 1: " + parallelizationScope);
        }
        if (overlapMaxFiles < 0 || overlapMaxFiles > OVERLAP_MAX_FILES_BOUND) {
            throw new IllegalArgumentException(
                    "'overlap_max_files' is 0 to " + OVERLAP_MAX_FILES_BOUND + ": " + overlapMaxFiles);
        }
    }

    /**
     * Resolves a new epic's settings from the project through the port. The source has already turned an unset project
     * value into its machine default; an out-of-bound answer is refused here.
     *
     * @param source the settings source
     * @return the validated settings
     * @throws NullPointerException     if the source is {@code null}
     * @throws IllegalArgumentException if a resolved value lies outside its bound
     */
    public static EpicSettings resolve(EpicSettingsSource source) {
        Objects.requireNonNull(source, "source");
        var values = source.values();
        return new EpicSettings(values.parallelizationScope(), values.autoStart(), values.overlapMaxFiles());
    }
}
