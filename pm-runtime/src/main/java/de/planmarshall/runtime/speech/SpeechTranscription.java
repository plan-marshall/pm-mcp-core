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

import de.planmarshall.core.config.ConsentGate;
import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.runtime.job.ProbeCandidate.DigestedFile;
import de.planmarshall.runtime.job.SpeechStart;
import de.planmarshall.runtime.job.SubprocessJobRunner;

/**
 * A local transcription (Model Work Specification § Speech Transcription (`transcribe`)): the recording is checked
 * against its bounds, the program recorded by the check is verified by its path and digest and runs as a speech job
 * through {@code pm-exec} in the machine scope under the fixed budget, the recording reaches it on its standard input
 * as 16 kHz mono WAV and its text is read from standard output and kept nowhere. The job record holds the outcome and
 * the duration, never the audio or the text; the job log keeps no text after the transcription is read.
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
     * @param text the transcribed text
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
     * @param reasonCode the reason code, {@code invalid_arguments}, {@code local_transcription_unavailable} or
     *                   {@code transcription_failed}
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
     * @param model     the check's result, its path, digest and real-time factor
     * @param recording the recording, within 120 seconds and 8 MB
     * @return the text, or why the transcription or the recording was refused
     */
    public Result transcribeLocal(SpeechModelCheck.Result model, Recording recording) {
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(recording, "recording");
        // Operator decision of 2026-12-19: the local method stays refused until the launcher can refuse an outbound
        // connection; transcribe is the local path's body the tests exercise.
        return new Refused(LOCAL_TRANSCRIPTION_UNAVAILABLE, LOCAL_TRANSCRIPTION_UNAVAILABLE_DETAIL);
    }

    /**
     * The transcription body, for the tests of the speech job path while the public method refuses the local method.
     *
     * @param model     the check's result
     * @param recording the recording
     * @param consent   the decision the caller read from the consent gate for the local speech start
     * @return the text, or why the transcription or the recording was refused
     */
    Result transcribe(SpeechModelCheck.Result model, Recording recording, ConsentGate.Decision consent) {
        var violation = TranscriptionBounds.violation(recording.duration(), recording.wav().length);
        if (violation.isPresent()) {
            return new Refused(violation.get().reasonCode(), violation.get().detail());
        }
        var start = new SpeechStart(new DigestedFile(model.path(), model.sha256()), List.of(), recording.wav());
        var started = runner.startSpeech(start, consent);
        if (started instanceof JobRunner.StartResult.Refused(var reason)) {
            return new Refused(TranscriptionBounds.TRANSCRIPTION_FAILED, "the local model was refused: " + reason);
        }
        var jobId = ((JobRunner.StartResult.Started) started).jobId();
        var store = JobRecordStore.ofMachine(base);
        JobRecord settled = null;
        String output;
        try {
            var awaited = runner.awaitSettled(jobId, TranscriptionBounds.TIMEOUT.plus(SETTLE_MARGIN));
            if (awaited.isPresent()) {
                settled = awaited.get();
            } else {
                runner.cancel(jobId, JobRunner.CancelCause.ENGINE_CANCEL);
                settled = runner.awaitSettled(jobId, Duration.ofSeconds(5)).orElse(null);
            }
        } finally {
            output = SpeechLogs.scrub(base, store, jobId, runner.systemTemp());
        }
        if (settled == null) {
            return new Refused(TranscriptionBounds.TRANSCRIPTION_FAILED, "the speech job did not settle");
        }
        return outcome(settled, output);
    }

    private Result outcome(JobRecord settled, String output) {
        if (settled.fate() == Fate.SUCCEEDED) {
            var text = output.strip();
            if (text.isEmpty()) {
                return new Refused(TranscriptionBounds.TRANSCRIPTION_FAILED, "the local model returned no text");
            }
            return new Text(text);
        }
        return new Refused(TranscriptionBounds.TRANSCRIPTION_FAILED, failureReason(settled));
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
