/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain.documentation;

/**
 * Tracks the delimited literal-style blocks of one AsciiDoc document — literal ({@code ----}), listing
 * ({@code ....}), passthrough ({@code ++++}), comment ({@code ////}) and Markdown-style backtick fences — so the link
 * checker and the formatter share one delimiter grammar (ADR core-domain/006).
 * <p>
 * A delimiter starts in column 0 and consists solely of one repeated character; an indented run of four or more
 * {@code -}, {@code .}, {@code +} or {@code /} is a literal paragraph and flips nothing, and three or more backticks
 * open a listing block. A block closes on a delimiter of the same character and length.
 *
 * @since 0.1
 */
final class BlockTracker {

    private char marker;
    private int length;
    private boolean open;

    /** @return whether the scan is inside a tracked block */
    boolean inside() {
        return open;
    }

    /** @return whether the scan is inside a comment block whose content is no rendered macro text */
    boolean commentBlock() {
        return open && marker == '/';
    }

    /** @return whether the scan is inside a three-or-more-backtick listing fence */
    boolean backtickFence() {
        return open && marker == '`';
    }

    /** @return whether the scan is inside a literal or listing block whose trailing whitespace stays verbatim */
    boolean literalOrListing() {
        return open && (marker == '-' || marker == '.' || marker == '`');
    }

    /**
     * Consumes one raw line and reports whether it toggled a block boundary.
     *
     * @param rawLine the line as written, without its line terminator
     * @return {@code true} when the line opened or closed a block
     */
    boolean toggled(String rawLine) {
        var stripped = rawLine.stripTrailing();
        if (open) {
            if (closes(stripped)) {
                open = false;
                marker = 0;
                length = 0;
                return true;
            }
            return false;
        }
        return opens(stripped);
    }

    private boolean closes(String stripped) {
        return !stripped.isEmpty() && stripped.charAt(0) == marker && runLength(stripped, marker) == stripped.length()
                && stripped.length() == length;
    }

    private boolean opens(String stripped) {
        if (stripped.isEmpty() || Character.isWhitespace(stripped.charAt(0))) {
            return false;
        }
        var candidate = stripped.charAt(0);
        var run = runLength(stripped, candidate);
        if (candidate == '`') {
            if (run < 3 || stripped.indexOf('`', run) >= 0) {
                return false;
            }
            return open(candidate, run);
        }
        if (run != stripped.length() || run < 4) {
            return false;
        }
        if (candidate != '-' && candidate != '.' && candidate != '+' && candidate != '/') {
            return false;
        }
        return open(candidate, run);
    }

    private boolean open(char candidate, int length) {
        marker = candidate;
        this.length = length;
        open = true;
        return true;
    }

    private static int runLength(String text, char character) {
        var run = 0;
        while (run < text.length() && text.charAt(run) == character) {
            run++;
        }
        return run;
    }
}
