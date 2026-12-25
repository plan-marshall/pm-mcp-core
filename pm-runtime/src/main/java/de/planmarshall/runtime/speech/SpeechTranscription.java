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

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ConsentGate;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.runtime.job.SpeechStart;
import de.planmarshall.runtime.job.SubprocessJobRunner;

/**
 * A local transcription (Model Work Specification § Speech Transcription (`transcribe`)): the recording is checked
 * against its bounds, the program recorded by the check is verified by its path and digest and runs as a speech job
 * through {@code pm-exec} in the machine scope under the fixed budget, the recording reaches it as a private 16 kHz
 * mono WAV file and its text is read from standard output and kept nowhere. A silent recording starts no job, and a text
 * that holds only a transcriber's notes for sounds is empty: nothing heard is an answer and no failure
 * ({@link HeardSpeech}). An empty text is a failure where the program says that it could not read the recording, and so
 * is a run whose error output cannot be read. A model that knows English only transcribes a request for {@code en} and
 * no other. The job record holds the outcome and the duration, never the audio or the text; the job log keeps no text
 * after the transcription is read.
 * <p>
 * Operator decision of 2026-12-19 (handle-open, answer "2"): the local speech method does not run before the launcher
 * can refuse an outbound connection, so {@link #transcribeLocal} refuses with
 * {@value #LOCAL_TRANSCRIPTION_UNAVAILABLE} until that launcher option exists.
 *
 * @since 0.1
 */
public final class SpeechTranscription {

    /** The named reason code of the local method while the launcher cannot refuse an outbound connection. */
    public static final String LOCAL_TRANSCRIPTION_UNAVAILABLE = "local_transcription_unavailable";

    /** The detail of that refusal. */
    public static final String LOCAL_TRANSCRIPTION_UNAVAILABLE_DETAIL =
            "the local speech method is unavailable until the launcher can refuse an outbound connection";

    /**
     * What {@code whisper-cli} writes to its standard error when it cannot read the recording; up to v1.9.4 it then
     * ends with 0 and an empty output, as for a recording without speech. Source: {@code examples/cli/cli.cpp} of
     * {@code https://github.com/ggml-org/whisper.cpp}, the first text in v1.7.5 to v1.9.6, the second in v1.7.2 to
     * v1.7.4, read on 2026-12-25.
     */
    private static final List<String> UNREAD_RECORDING = List.of("error: failed to read audio file",
            "error: failed to read WAV file");

    /** How long past the transcription timeout the settlement of the speech job is awaited. */
    private static final Duration SETTLE_MARGIN = Duration.ofSeconds(30);

    private final SubprocessJobRunner runner;
    private final Path base;

    /**
     * @param runner the job runner that starts the speech job
     * @param base   the base directory of the runtime, below which the machine store lies
     */
    public SpeechTranscription(SubprocessJobRunner runner, Path base) {
        this.runner = Objects.requireNonNull(runner, "runner");
        this.base = Objects.requireNonNull(base, "base");
    }

    /**
     * A recording: its 16 kHz mono WAV bytes and its length.
     *
     * @param wav      the recording as WAV bytes
     * @param duration the length of the recording
     * @since 0.1
     */
    // java:S6218 does not apply: the compact constructor and accessor clone the WAV array on both sides.
    @SuppressWarnings("java:S6218")
    public record Recording(byte[] wav, Duration duration) {

        /**
         * @throws NullPointerException if the bytes or the duration is {@code null}
         */
        public Recording {
            Objects.requireNonNull(wav, "wav");
            Objects.requireNonNull(duration, "duration");
            wav = wav.clone();
        }

        /** @return a copy of the WAV bytes */
        @Override
        public byte[] wav() {
            return wav.clone();
        }
    }

    /** The outcome of a transcription. */
    public sealed interface Result permits Text, Refused {
    }

    /**
     * The transcription returned its text; the text is the operator's own and is kept nowhere.
     *
     * @param text the transcribed text; empty when nothing was heard
     * @since 0.1
     */
    public record Text(String text) implements Result {

        /** @throws NullPointerException if the text is {@code null} */
        public Text {
            Objects.requireNonNull(text, "text");
        }
    }

    /**
     * The transcription was refused or failed, with its reason.
     *
     * @param reasonCode the reason code, {@code invalid_arguments}, {@code local_transcription_unavailable},
     *                   {@code transcription_not_allowed} or {@code transcription_failed}
     * @param detail     the reason in prose, never the recording or the program's output
     * @since 0.1
     */
    public record Refused(String reasonCode, String detail) implements Result {

        /** @throws NullPointerException if a component is {@code null} */
        public Refused {
            Objects.requireNonNull(reasonCode, "reasonCode");
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * Transcribes a recording by the local model recorded by the check. The local method is refused with
     * {@value #LOCAL_TRANSCRIPTION_UNAVAILABLE} until the launcher can refuse an outbound connection.
     *
     * @param model     the check's result
     * @param recording the recording, within 120 seconds and 8 MB
     * @param language  the language the request names, an ISO 639-1 code; {@code null} for none
     * @return the text, or why the transcription or the recording was refused
     */
    public Result transcribeLocal(SpeechModelCheck.Result model, Recording recording, @Nullable String language) {
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(recording, "recording");
        // Operator decision of 2026-12-19: the local method stays refused until the launcher can refuse an outbound
        // connection; transcribe is the local path's body the tests exercise.
        return SpeechLanguage.violation(language)
                .map(violation -> new Refused(violation.reasonCode(), violation.detail()))
                .orElseGet(() -> new Refused(LOCAL_TRANSCRIPTION_UNAVAILABLE, LOCAL_TRANSCRIPTION_UNAVAILABLE_DETAIL));
    }

    /**
     * The transcription body, for the tests of the speech job path while the public method refuses the local method.
     *
     * @param model     the check's result
     * @param recording the recording
     * @param language  the language the request names; {@code null} for none
     * @param consent   the decision the caller read from the consent gate for the local speech start
     * @return the text, or why the transcription or the recording was refused
     */
    Result transcribe(SpeechModelCheck.Result model, Recording recording, @Nullable String language,
            ConsentGate.Decision consent) {
        var wav = recording.wav();
        var violation = TranscriptionBounds.violation(recording.duration(), wav.length)
                .or(() -> SpeechLanguage.violation(language));
        if (violation.isPresent()) {
            return new Refused(violation.get().reasonCode(), violation.get().detail());
        }
        if (model.englishOnly() && !SpeechLanguage.ENGLISH.equals(language)) {
            return new Refused(TranscriptionBounds.TRANSCRIPTION_NOT_ALLOWED,
                    "the local model knows English only and transcribes a request for 'en' alone");
        }
        if (HeardSpeech.isSilent(wav)) {
            return new Text("");
        }
        var start = new SpeechStart(model.program(), model.model(), language, wav);
        return switch (SpeechJobRun.run(runner, base, start, consent, TranscriptionBounds.TIMEOUT.plus(SETTLE_MARGIN))) {
            case SpeechJobRun.NotStarted(var reason) -> failed("the local model was refused: " + reason);
            case SpeechJobRun.NotSettled() -> failed("the speech job did not settle");
            case SpeechJobRun.Settled(var job, var output, var standardError) -> outcome(job, output, standardError);
        };
    }

    private static Result outcome(JobRecord settled, @Nullable String output, @Nullable String standardError) {
        if (settled.fate() != Fate.SUCCEEDED) {
            return failed(failureReason(settled));
        }
        if (output == null) {
            return failed("the text of the local model could not be read");
        }
        if (standardError == null) {
            return failed("the error output of the local model could not be read");
        }
        var text = HeardSpeech.text(output.strip());
        return text.isEmpty() && UNREAD_RECORDING.stream().anyMatch(standardError::contains)
                ? failed("the local model could not read the recording") : new Text(text);
    }

    private static Refused failed(String detail) {
        return new Refused(TranscriptionBounds.TRANSCRIPTION_FAILED, detail);
    }

    private static String failureReason(JobRecord job) {
        return "the local model ended %s (exit %s)".formatted(job.fate(),
                job.exitCode() == null ? "none" : job.exitCode());
    }

    /** Removes anything a crashed runtime left in the speech logs at startup. */
    public static void sweepLogs(Path base) {
        SpeechLogs.sweep(base);
    }
}
