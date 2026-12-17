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

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;

/**
 * The bounds of a recording and its transcription (Timeouts &amp; Budgets Specification § Transcription Bounds): a
 * recording of at most 120 seconds and 8 MB, and a transcription within 60 seconds. A larger recording is refused
 * {@code invalid_arguments} for each method; the transcription timeout is the fixed budget of the speech job.
 *
 * @since 0.1
 */
@UtilityClass
public class TranscriptionBounds {

    /** The longest recording in time, 120 seconds. */
    public static final Duration MAX_RECORDING = Duration.ofSeconds(120);

    /** The largest recording, 8 MB. */
    public static final long MAX_BYTES = 8L * 1024 * 1024;

    /** The transcription timeout, 60 seconds. */
    public static final Duration TIMEOUT = Duration.ofSeconds(60);

    /** The reason code of a recording outside the bounds. */
    public static final String INVALID_ARGUMENTS = "invalid_arguments";

    /** The reason code of a transcription that failed. */
    public static final String TRANSCRIPTION_FAILED = "transcription_failed";

    /**
     * @param duration the length of the recording
     * @param bytes    the size of the recording in bytes
     * @return the refusal when the recording is over 120 seconds or 8 MB; empty when it lies within the bounds
     */
    public static Optional<Refusal> violation(Duration duration, long bytes) {
        Objects.requireNonNull(duration, "duration");
        if (bytes < 0) {
            throw new IllegalArgumentException("A recording size is never negative: " + bytes);
        }
        if (duration.compareTo(MAX_RECORDING) > 0) {
            return Optional.of(new Refusal(INVALID_ARGUMENTS,
                    "the recording is longer than %d seconds".formatted(MAX_RECORDING.toSeconds())));
        }
        if (bytes > MAX_BYTES) {
            return Optional.of(new Refusal(INVALID_ARGUMENTS,
                    "the recording is larger than %d bytes".formatted(MAX_BYTES)));
        }
        return Optional.empty();
    }

    /**
     * A refusal of a recording or its transcription.
     *
     * @param reasonCode the reason code
     * @param detail     what is refused
     * @since 0.1
     */
    public record Refusal(String reasonCode, String detail) {

        /** @throws NullPointerException if a component is {@code null} */
        public Refusal {
            Objects.requireNonNull(reasonCode, "reasonCode");
            Objects.requireNonNull(detail, "detail");
        }
    }
}
