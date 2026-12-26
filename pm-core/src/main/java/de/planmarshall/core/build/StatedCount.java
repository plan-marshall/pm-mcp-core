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
import lombok.experimental.UtilityClass;

/**
 * Compares the numbers a tool states with the number of failures its parser filed.
 *
 * @since 0.1
 */
@UtilityClass
class StatedCount {

    /**
     * Whether the stated numbers add up to the filed failures. A number too large for a {@code long}, or a sum that is,
     * agrees with nothing, so a count nobody can read never proves a complete parse.
     *
     * @param stated the digit runs the tool printed, one per count
     * @param filed  the number of failures the parser filed
     * @return whether the numbers can be read and their sum is the filed number
     */
    static boolean agrees(List<String> stated, long filed) {
        long sum = 0;
        try {
            for (var digits : stated) {
                sum = Math.addExact(sum, Long.parseLong(digits));
            }
        } catch (NumberFormatException | ArithmeticException _) {
            return false;
        }
        return sum == filed;
    }
}
