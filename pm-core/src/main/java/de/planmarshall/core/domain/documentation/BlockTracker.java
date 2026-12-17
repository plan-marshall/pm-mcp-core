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

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;

/**
 * Tracks the delimited blocks of one AsciiDoc document — the listing ({@code ----}), literal ({@code ....}),
 * passthrough ({@code ++++}), comment ({@code ////}) and Markdown-style three-backtick fence blocks, the compound
 * blocks ({@code ====}, {@code ****}, {@code ____}, {@code --}) and the table blocks ({@code |===} and its separator
 * variants) — so the link checker and the formatter share one delimiter grammar (ADR core-domain/006).
 * <p>
 * A delimiter starts in column 0 and consists solely of one repeated character; an indented run of four or more
 * {@code -}, {@code .}, {@code +} or {@code /} is a literal paragraph and flips nothing, exactly three backticks open
 * a listing fence and a line of four or more backticks opens none. A literal-style block closes on a delimiter of the
 * same character and length, and its content is verbatim; the nested compound and table blocks close on the same
 * delimiter that opened them.
 *
 * @since 0.1
 */
final class BlockTracker {

    private enum Kind {LITERAL_STYLE, COMPOUND, TABLE}

    private record Delimiter(char marker, int length, Kind kind) {
    }

    private static final String REPEATED_DELIMITER_CHARACTERS = "-.+/";
    private static final String COMPOUND_DELIMITER_CHARACTERS = "=*_";
    private static final String TABLE_DELIMITER_SEPARATORS = "|,:!";

    private final Deque<Delimiter> stack = new ArrayDeque<>();

    /** @return whether the scan is inside a literal-style block whose content is not rendered text */
    boolean inside() {
        return !stack.isEmpty() && stack.peek().kind() == Kind.LITERAL_STYLE;
    }

    /** @return whether the scan is inside a comment block whose content is no rendered macro text */
    boolean commentBlock() {
        return inside() && stack.peek().marker() == '/';
    }

    /** @return whether the scan is inside a three-backtick listing fence */
    boolean backtickFence() {
        return inside() && stack.peek().marker() == '`';
    }

    /**
     * @return whether the scan is inside a literal, listing, passthrough or backtick-fence block whose content stays
     *         verbatim
     */
    boolean verbatim() {
        return inside() && stack.peek().marker() != '/';
    }

    /** @return whether the scan is inside a compound block */
    boolean insideCompound() {
        return !stack.isEmpty() && stack.peek().kind() == Kind.COMPOUND;
    }

    /** @return whether the scan is inside a table block */
    boolean insideTable() {
        return !stack.isEmpty() && stack.peek().kind() == Kind.TABLE;
    }

    /** @return the active table cell separator, or {@code 0} when the scan is outside a table */
    char tableSeparator() {
        return insideTable() ? stack.peek().marker() : 0;
    }

    /**
     * @param rawLine one line as written, without its line terminator
     * @return whether the line is the closing delimiter of the innermost open block
     */
    boolean closes(String rawLine) {
        var top = stack.peek();
        return top != null && matches(top, rawLine.stripTrailing());
    }

    /**
     * Consumes one raw line and reports whether it toggled a block boundary.
     *
     * @param rawLine the line as written, without its line terminator
     * @return {@code true} when the line opened or closed a block
     */
    boolean toggled(String rawLine) {
        var stripped = rawLine.stripTrailing();
        var top = stack.peek();
        if (top != null && top.kind() == Kind.LITERAL_STYLE) {
            if (matches(top, stripped)) {
                stack.pop();
                return true;
            }
            return false;
        }
        if (top != null && matches(top, stripped)) {
            stack.pop();
            return true;
        }
        var delimiter = delimiter(rawLine);
        if (delimiter.isEmpty()) {
            return false;
        }
        stack.push(delimiter.get());
        return true;
    }

    /**
     * @param rawLine one line as written, without its line terminator
     * @return whether the line is a block delimiter of the shared grammar
     */
    static boolean isDelimiter(String rawLine) {
        return delimiter(rawLine).isPresent();
    }

    private static Optional<Delimiter> delimiter(String rawLine) {
        var stripped = rawLine.stripTrailing();
        if (stripped.isEmpty() || Character.isWhitespace(stripped.charAt(0))) {
            return Optional.empty();
        }
        if ("--".equals(stripped)) {
            return Optional.of(new Delimiter('-', 2, Kind.COMPOUND));
        }
        var candidate = stripped.charAt(0);
        var run = runLength(stripped, candidate);
        if (candidate == '`') {
            return backtickFence(stripped, run);
        }
        if (COMPOUND_DELIMITER_CHARACTERS.indexOf(candidate) >= 0) {
            return compoundDelimiter(stripped, candidate, run);
        }
        if (TABLE_DELIMITER_SEPARATORS.indexOf(candidate) >= 0) {
            return tableDelimiter(stripped, candidate);
        }
        if (REPEATED_DELIMITER_CHARACTERS.indexOf(candidate) >= 0) {
            return literalStyleDelimiter(stripped, candidate, run);
        }
        return Optional.empty();
    }

    private static Optional<Delimiter> backtickFence(String stripped, int run) {
        return run == 3 && stripped.indexOf('`', run) < 0
                ? Optional.of(new Delimiter('`', 3, Kind.LITERAL_STYLE)) : Optional.empty();
    }

    private static Optional<Delimiter> compoundDelimiter(String stripped, char marker, int run) {
        return run == stripped.length() && run >= 4
                ? Optional.of(new Delimiter(marker, run, Kind.COMPOUND)) : Optional.empty();
    }

    private static Optional<Delimiter> tableDelimiter(String stripped, char marker) {
        return stripped.length() >= 4 && allSame(stripped, '=', 1)
                ? Optional.of(new Delimiter(marker, stripped.length(), Kind.TABLE)) : Optional.empty();
    }

    private static Optional<Delimiter> literalStyleDelimiter(String stripped, char marker, int run) {
        return run == stripped.length() && run >= 4
                ? Optional.of(new Delimiter(marker, run, Kind.LITERAL_STYLE)) : Optional.empty();
    }

    private static boolean matches(Delimiter delimiter, String stripped) {
        if (stripped.length() != delimiter.length()) {
            return false;
        }
        if (delimiter.kind() == Kind.TABLE) {
            return stripped.charAt(0) == delimiter.marker() && allSame(stripped, '=', 1);
        }
        return allSame(stripped, delimiter.marker(), 0);
    }

    private static boolean allSame(String text, char character, int start) {
        for (int index = start; index < text.length(); index++) {
            if (text.charAt(index) != character) {
                return false;
            }
        }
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
