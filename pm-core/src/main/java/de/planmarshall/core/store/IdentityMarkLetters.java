/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.util.Objects;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

/**
 * The one grammar of the two letters of an identity mark, shared by the project mark and the epic mark: an upper-case
 * letter followed by an upper-case letter or a digit ({@code [A-Z][A-Z0-9]}).
 *
 * @since 0.1
 */
@UtilityClass
class IdentityMarkLetters {

    private static final Pattern PAIR = Pattern.compile("[A-Z][A-Z0-9]");

    /**
     * @param letters the pair of a mark
     * @return the pair, unchanged
     * @throws NullPointerException     if the pair is {@code null}
     * @throws IllegalArgumentException if the pair is not an upper-case letter followed by an upper-case letter or digit
     */
    static String require(String letters) {
        Objects.requireNonNull(letters, "letters");
        if (!PAIR.matcher(letters).matches()) {
            throw new IllegalArgumentException(
                    "The letters of a mark are two upper-case letters or a letter and a digit: " + letters);
        }
        return letters;
    }
}
