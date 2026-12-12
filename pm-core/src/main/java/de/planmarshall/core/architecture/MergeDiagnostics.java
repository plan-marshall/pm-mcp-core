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
import lombok.experimental.UtilityClass;

/**
 * The note format both merges share (Domain Extensions § Provenance-Preserving Merge Algorithms): the {@code merge: }
 * prefix of every note a merge adds, so a drop of the merge is never confusable with a producer's own suppression, and
 * the sanitised producer failure that the edge derivation merge defines and the path attribution merge cites.
 *
 * @since 0.1
 */
@UtilityClass
final class MergeDiagnostics {

    /** The prefix of every note a merge adds, followed by what the merge dropped or suppressed. */
    static final String NOTE = "merge: ";

    /** The bound of a sanitised producer failure, in characters. */
    static final int MAX_FAILURE_TEXT = 200;

    /** The marker of a truncated failure, counted inside the bound. */
    private static final String ELLIPSIS = "...";

    /**
     * @param failure the failure of a producer
     * @return the simple class name and the single-line message, never longer than the declared bound, never a stack
     *         trace
     */
    static String sanitize(Throwable failure) {
        Objects.requireNonNull(failure, "failure");
        var message = failure.getMessage() == null
                ? ""
                : failure.getMessage().replaceAll("[\\r\\n\\t]+", " ").strip();
        var text = failure.getClass().getSimpleName() + (message.isEmpty() ? "" : ": " + message);
        return text.length() <= MAX_FAILURE_TEXT
                ? text
                : text.substring(0, MAX_FAILURE_TEXT - ELLIPSIS.length()) + ELLIPSIS;
    }
}
