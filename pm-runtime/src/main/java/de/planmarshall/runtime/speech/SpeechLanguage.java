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

import java.util.Optional;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The language of a transcription request (Model Work Specification § Speech Transcription, _The language_): an ISO
 * 639-1 code of two lower-case letters, or none, which leaves it to the transcriber to detect it. A value of another
 * form is refused before anything starts, so it can never be read as an option of the local program. The runtime never
 * derives the language from the interface or the model languages.
 *
 * @since 0.1
 */
@UtilityClass
public class SpeechLanguage {

    /** What the local program is told where the request names no language: it detects the language. */
    public static final String AUTO = "auto";

    /** The one language a model that knows English only transcribes. */
    public static final String ENGLISH = "en";

    private static final Pattern CODE = Pattern.compile("[a-z]{2}");

    /**
     * @param language the language a request names; {@code null} for none
     * @return whether the value is a code of two lower-case letters or absent
     */
    public static boolean isValid(@Nullable String language) {
        return language == null || CODE.matcher(language).matches();
    }

    /**
     * @param language the language a request names; {@code null} for none
     * @return the refusal of a value that is no code of two letters; empty for a code or none
     */
    static Optional<TranscriptionBounds.Refusal> violation(@Nullable String language) {
        return isValid(language) ? Optional.empty()
                : Optional.of(new TranscriptionBounds.Refusal(TranscriptionBounds.INVALID_ARGUMENTS,
                        "the language is no ISO 639-1 code of two lower-case letters"));
    }
}
