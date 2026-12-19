/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.speech;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The bounds of a recording and its transcription (Timeouts &amp; Budgets Specification § Transcription Bounds): a
 * recording of at most 120 seconds and 8 MB, and a negative size is refused as an invalid argument.
 * <p>
 * Contract literals that stay: the bound values and the reason code {@code invalid_arguments}.
 */
@DisplayName("Transcription bounds")
class TranscriptionBoundsTest {

    @Test
    @DisplayName("a negative recording size is refused as an invalid argument")
    void negativeBytesRefused() {
        var duration = Duration.ofSeconds(1);
        assertThrows(IllegalArgumentException.class,
                () -> TranscriptionBounds.violation(duration, -1L),
                "a negative recording size is refused");
    }

    @Test
    @DisplayName("a recording over the size or time bound is refused invalid_arguments")
    void overBoundRefused() {
        var overTime = TranscriptionBounds.violation(TranscriptionBounds.MAX_RECORDING.plusSeconds(1), 1L);
        var overSize = TranscriptionBounds.violation(Duration.ofSeconds(1), TranscriptionBounds.MAX_BYTES + 1);
        var within = TranscriptionBounds.violation(TranscriptionBounds.MAX_RECORDING,
                TranscriptionBounds.MAX_BYTES);

        assertAll(
                () -> assertTrue(overTime.isPresent(), "A recording over the time bound is refused"),
                () -> assertEquals(TranscriptionBounds.INVALID_ARGUMENTS, overTime.orElseThrow().reasonCode(),
                        "The time refusal is invalid_arguments"),
                () -> assertTrue(overSize.isPresent(), "A recording over the size bound is refused"),
                () -> assertEquals(TranscriptionBounds.INVALID_ARGUMENTS, overSize.orElseThrow().reasonCode(),
                        "The size refusal is invalid_arguments"),
                () -> assertTrue(within.isEmpty(), "A recording at both bounds is admitted"));
    }
}
