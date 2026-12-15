/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import java.util.Objects;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The one sanitiser of every text a resolver takes from outside — a script status, an undeclared member name, a script
 * id, a link token, an I/O exception message and an edge detail — before it enters a note or a diagnostic message
 * (Domain Extensions § Core Architectural Invariants; § Provenance-Preserving Merge Algorithms).
 * <p>
 * The text is made single-line, every control character ({@code Cc}), the line separators {@code U+0085},
 * {@code U+2028} and {@code U+2029} and every format character ({@code Cf}, the bidirectional overrides among them)
 * are collapsed to one space and the text is trimmed and bounded to {@value #MAX_LENGTH} characters without cutting a
 * surrogate pair. The merge diagnostics delegate here, so the architecture package imports the domain package as the
 * dependency rule requires.
 *
 * @since 0.1
 */
@UtilityClass
public final class DiagnosticText {

    /** The bound of a sanitised text, in characters. */
    public static final int MAX_LENGTH = 200;

    private static final String ELLIPSIS = "...";

    /**
     * Every control character ({@code Cc}), every format character ({@code Cf}), and the separators {@code U+0085},
     * {@code U+2028} and {@code U+2029}, collapsed to one space so a note stays single-line.
     */
    private static final Pattern UNSAFE = Pattern.compile("[\\p{Cc}\\p{Cf}\\u0085\\u2028\\u2029]+");

    /**
     * @param text one text from outside
     * @return the single-line text stripped of unsafe characters and bounded
     * @throws NullPointerException if the text is {@code null}
     */
    public static String sanitize(String text) {
        Objects.requireNonNull(text, "text");
        return bound(UNSAFE.matcher(text).replaceAll(" ").strip());
    }

    /**
     * @param text text the merge echoes in a note; may be {@code null}, which reads as the literal text {@code null}
     * @return the sanitised text, or the literal {@code "null"} where the text is {@code null}
     */
    public static String echo(@Nullable String text) {
        return text == null ? "null" : sanitize(text);
    }

    /**
     * @param failure the failure of a producer
     * @return the simple class name and the single-line message, never longer than the bound, never a stack trace
     * @throws NullPointerException if the failure is {@code null}
     */
    public static String failure(Throwable failure) {
        Objects.requireNonNull(failure, "failure");
        var message = failure.getMessage() == null ? "" : sanitize(failure.getMessage());
        var text = failure.getClass().getSimpleName() + (message.isEmpty() ? "" : ": " + message);
        return bound(text);
    }

    private static String bound(String text) {
        if (text.length() <= MAX_LENGTH) {
            return text;
        }
        var end = MAX_LENGTH - ELLIPSIS.length();
        if (end > 0 && Character.isHighSurrogate(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(0, end) + ELLIPSIS;
    }
}
