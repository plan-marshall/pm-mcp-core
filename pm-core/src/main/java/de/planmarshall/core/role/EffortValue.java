/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The effort a level of the effective configuration names (PM-WORK-1, Role Assignment): a value the harness takes, or
 * {@code null} because the level names the absence of an effort flag. The two are different: a level that does not name
 * the member at all is {@code null} <em>outside</em> this type (an {@code Optional} that is empty), while a level that
 * names {@code null} keeps the earlier levels' effort cleared.
 *
 * @param value the effort value, or {@code null} for no effort flag
 * @since 0.1
 */
public record EffortValue(@Nullable String value) {

    private static final List<String> ASCENDING = List.of("low", "medium", "high", "xhigh", "max");

    /**
     * The one order of the effort levels, which the role validation and the narrowing of an effort share. The order is
     * the one of the levels, never the alphabetical one of their names.
     *
     * @param accepted the efforts a harness accepts for a model
     * @param declared the effort to compare them with
     * @return the highest accepted level below {@code declared}; empty when none is below it, or when
     *         {@code declared} is not a level
     */
    public static Optional<String> highestBelow(List<String> accepted, String declared) {
        var rank = ASCENDING.indexOf(declared);
        return accepted.stream()
                .filter(candidate -> ASCENDING.contains(candidate) && ASCENDING.indexOf(candidate) < rank)
                .max(Comparator.comparingInt(ASCENDING::indexOf));
    }
}
