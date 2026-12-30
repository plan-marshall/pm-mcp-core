/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview;

import lombok.experimental.UtilityClass;

import de.planmarshall.workflow.finalize.LineRange;

/**
 * The passage around a hunk where the structure of a text says nothing better: the lines up to the next blank ones.
 *
 * @since 0.1
 */
@UtilityClass
public class EnclosingPassage {

    /**
     * @param text  the content of a file
     * @param lines the lines of a hunk
     * @return the hunk with the lines around it up to the next blank line on each side
     */
    public static LineRange paragraph(String text, LineRange lines) {
        var all = text.split("\n", -1);
        var first = Math.min(lines.first(), all.length);
        while (first > 1 && !all[first - 2].isBlank()) {
            first--;
        }
        var last = Math.min(lines.last(), all.length);
        while (last < all.length && !all[last].isBlank()) {
            last++;
        }
        return new LineRange(first, Math.max(first, last));
    }
}
