/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.architecture;

import java.util.Objects;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The note format both merges share (Domain Extensions § Provenance-Preserving Merge Algorithms): the {@code merge: }
 * prefix of every note a merge adds, so a drop of the merge is never confusable with a producer's own suppression, and
 * the sanitised producer failure and echoed producer text that the edge derivation merge defines and the path
 * attribution merge cites.
 *
 * @since 0.1
 */
@UtilityClass
final class MergeDiagnostics {

    /** The prefix of every note a merge adds, followed by what the merge dropped or suppressed. */
    static final String NOTE = "merge: ";

    /** The bound of a sanitised producer failure or echoed producer text, in characters. */
    static final int MAX_FAILURE_TEXT = 200;

    /** The marker of a truncated text, counted inside the bound. */
    private static final String ELLIPSIS = "...";

    /**
     * Every Unicode line terminator and every control character, replaced by one space so a note stays single-line.
     * The class covers {@code U+0085}, {@code U+2028} and {@code U+2029} beside the C0 and C1 control range.
     */
    private static final Pattern LINE_TERMINATORS_AND_CONTROLS = Pattern.compile("[\\p{Cc}\\u0085\\u2028\\u2029]+");

    /**
     * @param failure the failure of a producer
     * @return the simple class name and the single-line message, never longer than the declared bound, never a stack
     *         trace
     */
    static String sanitize(Throwable failure) {
        Objects.requireNonNull(failure, "failure");
        var message = failure.getMessage() == null ? "" : sanitizeText(failure.getMessage());
        var text = failure.getClass().getSimpleName() + (message.isEmpty() ? "" : ": " + message);
        return bound(text);
    }

    /**
     * @param text producer text the merge echoes in a note; may be {@code null}, which reads as {@code null}
     * @return the text stripped of every line terminator and control character, single-line and bounded
     */
    static String echo(@Nullable String text) {
        return text == null ? "null" : bound(sanitizeText(text));
    }

    /**
     * @param text one producer text
     * @return the text with every line terminator and control character collapsed to one space and trimmed
     */
    static String sanitizeText(String text) {
        Objects.requireNonNull(text, "text");
        return LINE_TERMINATORS_AND_CONTROLS.matcher(text).replaceAll(" ").strip();
    }

    private static String bound(String text) {
        return text.length() <= MAX_FAILURE_TEXT
                ? text
                : text.substring(0, MAX_FAILURE_TEXT - ELLIPSIS.length()) + ELLIPSIS;
    }
}
