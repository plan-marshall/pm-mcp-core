/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.runtime.job.ProbeCandidate.DigestedFile;
import de.planmarshall.runtime.speech.SpeechLanguage;

/**
 * What a speech job runs (Job Runtime Specification § Speech Jobs): the local program and its model file, each verified
 * by its absolute path and SHA-256 digest before the job starts, the language and the recording. The call names
 * everything the program would otherwise choose by itself ({@link #arguments(Path)}). The job runs in the machine scope
 * under the fixed budget of {@link SpeechBudget}; exit {@code 0} is its success marker, and its standard output is the
 * text, which is empty when the program heard nothing.
 *
 * @param executable the verified program, by absolute path and SHA-256
 * @param model      the verified model file, by absolute path and SHA-256
 * @param language   the language of the recording, an ISO 639-1 code; {@code null} leaves it to the program to detect it
 * @param recording  the recording, 16 kHz mono WAV, byte for byte
 * @since 0.1
 */
@Builder
public record SpeechStart(DigestedFile executable, DigestedFile model, @Nullable String language, byte[] recording) {

    /** The option naming the model file; without it the program looks for a model relative to its working directory. */
    static final String OPTION_MODEL = "-m";

    /** The option naming the recording. */
    static final String OPTION_RECORDING = "-f";

    /** The option naming the language; without it the program takes the speech for English. */
    static final String OPTION_LANGUAGE = "-l";

    /** The option that keeps the time of every segment out of the text. */
    static final String OPTION_NO_TIMESTAMPS = "-nt";

    /**
     * @throws NullPointerException     if the program, the model file or the recording is {@code null}
     * @throws IllegalArgumentException if the language is no code of two lower-case letters
     */
    public SpeechStart {
        Objects.requireNonNull(executable, "executable");
        Objects.requireNonNull(model, "model");
        if (!SpeechLanguage.isValid(language)) {
            throw new IllegalArgumentException("The language is no ISO 639-1 code of two lower-case letters");
        }
        recording = Objects.requireNonNull(recording, "recording").clone();
    }

    /** @return a copy of the recording bytes */
    @Override
    public byte[] recording() {
        return recording.clone();
    }

    /**
     * The arguments of the program, a vector that no shell reads.
     *
     * @param recordingFile the private file that holds the recording
     * @return the model file, the recording, the language or {@value SpeechLanguage#AUTO}, and no timestamps
     */
    public List<String> arguments(Path recordingFile) {
        return List.of(OPTION_MODEL, model.path().toString(), OPTION_RECORDING, recordingFile.toString(),
                OPTION_LANGUAGE, language == null ? SpeechLanguage.AUTO : language, OPTION_NO_TIMESTAMPS);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof SpeechStart(var otherExecutable, var otherModel, var otherLanguage,
                var otherRecording))) {
            return false;
        }
        return Objects.equals(executable, otherExecutable) && Objects.equals(model, otherModel)
                && Objects.equals(language, otherLanguage) && Arrays.equals(recording, otherRecording);
    }

    @Override
    public int hashCode() {
        return 31 * Objects.hash(executable, model, language) + Arrays.hashCode(recording);
    }

    @Override
    public String toString() {
        return "SpeechStart[executable=%s, model=%s, language=%s, recording=%d bytes]".formatted(executable, model,
                language, recording.length);
    }
}
