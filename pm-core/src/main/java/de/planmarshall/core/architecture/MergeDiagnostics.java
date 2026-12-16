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

import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.domain.DiagnosticText;

/**
 * The note format both merges share (Domain Extensions § Provenance-Preserving Merge Algorithms): the {@code merge: }
 * prefix of every note a merge adds, so a drop of the merge is never confusable with a producer's own suppression, and
 * the sanitised producer failure and echoed producer text that the edge derivation merge defines and the path
 * attribution merge cites. The sanitising itself lives once in {@link DiagnosticText} of {@code core.domain}, which the
 * architecture package imports as the dependency rule requires; the merge keeps its own call.
 *
 * @since 0.1
 */
@UtilityClass
final class MergeDiagnostics {

    /** The prefix of every note a merge adds, followed by what the merge dropped or suppressed. */
    static final String NOTE = "merge: ";

    /** The bound of a sanitised producer failure or echoed producer text, in characters. */
    static final int MAX_FAILURE_TEXT = DiagnosticText.MAX_LENGTH;

    /**
     * @param failure the failure of a producer
     * @return the simple class name and the single-line message, never longer than the declared bound, never a stack
     *         trace
     */
    static String sanitize(Throwable failure) {
        return DiagnosticText.failure(failure);
    }

    /**
     * @param text producer text the merge echoes in a note; may be {@code null}, which reads as {@code null}
     * @return the text stripped of every line terminator and control character, single-line and bounded
     */
    static String echo(@Nullable String text) {
        return DiagnosticText.echo(text);
    }

    /**
     * @param text one producer text
     * @return the text with every line terminator, control, separator and format character collapsed to one space
     *         and trimmed
     */
    static String sanitizeText(String text) {
        return DiagnosticText.sanitize(text);
    }
}
