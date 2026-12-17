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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Objects;

import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.store.JobId;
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
 *
 * @since 0.1
 */
public final class SpeechTranscription {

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
     * @param reasonCode the reason code, {@code invalid_arguments} or {@code transcription_failed}
     * @param detail     the reason in prose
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
     * Transcribes a recording by the local model recorded by the check.
     *
     * @param model     the check's result, its path, digest and real-time factor
     * @param recording the recording, within 120 seconds and 8 MB
     * @return the text, or why the transcription or the recording was refused
     */
    public Result transcribeLocal(SpeechModelCheck.Result model, Recording recording) {
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(recording, "recording");
        var violation = TranscriptionBounds.violation(recording.duration(), recording.wav().length);
        if (violation.isPresent()) {
            return new Refused(violation.get().reasonCode(), violation.get().detail());
        }
        var start = new SpeechStart(new DigestedFile(model.path(), model.sha256()), List.of(),
                new String(recording.wav(), StandardCharsets.UTF_8));
        var started = runner.startSpeech(start);
        if (started instanceof JobRunner.StartResult.Refused(var reason)) {
            return new Refused(TranscriptionBounds.TRANSCRIPTION_FAILED, "the local model was refused: " + reason);
        }
        var jobId = ((JobRunner.StartResult.Started) started).jobId();
        var settled = runner.awaitSettled(jobId, TranscriptionBounds.TIMEOUT.plus(SETTLE_MARGIN));
        if (settled.isEmpty()) {
            runner.cancel(jobId, JobRunner.CancelCause.ENGINE_CANCEL);
            runner.awaitSettled(jobId, Duration.ofSeconds(5));
            takeAndScrubLog(jobId);
            return new Refused(TranscriptionBounds.TRANSCRIPTION_FAILED,
                    "the speech job %s did not settle".formatted(jobId.value()));
        }
        var output = takeAndScrubLog(jobId);
        if (settled.get().fate() == Fate.SUCCEEDED) {
            var text = output.strip();
            if (text.isEmpty()) {
                return new Refused(TranscriptionBounds.TRANSCRIPTION_FAILED, "the local model returned no text");
            }
            return new Text(text);
        }
        return new Refused(TranscriptionBounds.TRANSCRIPTION_FAILED, failureReason(settled.get(), output));
    }

    /**
     * Reads the job log's output and scrubs it from the log: the launch report's first line stays, the text or the
     * program's error is kept nowhere.
     */
    private String takeAndScrubLog(JobId jobId) {
        var log = JobRecordStore.ofMachine(base).logPath(jobId);
        try {
            var content = Files.readString(log);
            var end = content.indexOf('\n');
            if (end < 0) {
                Files.writeString(log, content);
                return "";
            }
            var output = content.substring(end + 1);
            Files.writeString(log, content.substring(0, end + 1));
            return output;
        } catch (IOException _) {
            return "";
        }
    }

    private static String failureReason(JobRecord job, String output) {
        var trimmed = output.strip();
        if (!trimmed.isEmpty()) {
            return "the local model failed: " + trimmed;
        }
        if (job.refusalReason() != null) {
            return "the local model was refused: " + job.refusalReason();
        }
        return "the local model ended %s (exit %s)".formatted(job.fate(),
                job.exitCode() == null ? "none" : job.exitCode());
    }
}
