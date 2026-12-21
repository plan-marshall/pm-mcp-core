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

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ConsentGate;
import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.runtime.job.ProbeCandidate.DigestedFile;
import de.planmarshall.runtime.job.SpeechStart;
import de.planmarshall.runtime.job.SubprocessJobRunner;

/**
 * The search for the local speech model and its check (Model Work Specification § Speech Transcription
 * (`transcribe`), real-time factor): only the {@code whisper.cpp} program is looked for, on the login {@code PATH},
 * and its check runs a fixed 16 kHz mono WAV sample through the speech job. The program is found and digested by the
 * same rule the speech job applies: a regular file whose symbolic links are never followed. The check records the
 * program's path and digest and its real-time factor (the time the sample took divided by the sample's length). The
 * longest recording in time is the transcription timeout divided by the factor and at most the longest recording
 * allowed; it is recorded where the sample took longer than half its length (factor above {@code 0.5}) and none is
 * recorded for a fast one.
 *
 * @since 0.1
 */
@UtilityClass
public class SpeechModelCheck {

    /** The one program looked for on the login {@code PATH}; no other local speech program is looked for. */
    public static final String PROGRAM = "whisper.cpp";

    /** The length of the fixed sample transcribed by the check, in seconds. */
    public static final double SAMPLE_LENGTH_SECONDS = 10.0;

    /** The real-time factor above which a longest recording in time is recorded. */
    public static final double SLOW_FACTOR = 0.5;

    /** The sample rate of the fixed WAV sample. */
    public static final int SAMPLE_RATE = 16_000;

    /** The number of channels of the fixed WAV sample. */
    public static final int CHANNELS = 1;

    /** The bits per sample of the fixed WAV sample. */
    public static final int BITS_PER_SAMPLE = 16;

    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");

    /** The result of the search on the login {@code PATH}. */
    public sealed interface Lookup permits Found, NotFound, Refused {
    }

    /**
     * The program was found.
     *
     * @param path the absolute path of the program
     * @since 0.1
     */
    public record Found(Path path) implements Lookup {

        /** @throws NullPointerException if the path is {@code null} */
        public Found {
            Objects.requireNonNull(path, "path");
        }
    }

    /** The program was not found on the login {@code PATH}. */
    public record NotFound() implements Lookup {
    }

    /**
     * The program was found as a symbolic link and refused, never accepted as the program.
     *
     * @param reason why the found entry is refused
     * @since 0.1
     */
    public record Refused(String reason) implements Lookup {

        /** @throws NullPointerException if the reason is {@code null} */
        public Refused {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * What the check of the program recorded.
     *
     * @param path              the absolute path of the program
     * @param sha256            the SHA-256 digest of the program
     * @param realTimeFactor    the time the sample took divided by its length
     * @param longestRecording  the longest recording in time where the factor is above {@code 0.5}; {@code null} for a
     *                          fast program
     * @since 0.1
     */
    @Builder
    public record Result(Path path, String sha256, double realTimeFactor,
    @Nullable Duration longestRecording) {

        /**
         * @throws NullPointerException     if path or digest is {@code null}
         * @throws IllegalArgumentException if the path is not absolute, the digest is not a SHA-256 or the factor is
         *                                  not a positive finite number
         */
        public Result {
            Objects.requireNonNull(path, "path");
            if (!path.isAbsolute()) {
                throw new IllegalArgumentException("The speech model path is absolute: " + path);
            }
            Objects.requireNonNull(sha256, "sha256");
            if (!SHA256.matcher(sha256).matches()) {
                throw new IllegalArgumentException("Not a SHA-256 digest of the local model: " + sha256);
            }
            if (realTimeFactor <= 0.0 || Double.isInfinite(realTimeFactor)) {
                throw new IllegalArgumentException("The real-time factor is positive and finite: " + realTimeFactor);
            }
        }
    }

    /** The outcome of a check. */
    public sealed interface Outcome permits Checked, Failed {
    }

    /**
     * The check measured the program.
     *
     * @param result the measured result
     * @since 0.1
     */
    public record Checked(Result result) implements Outcome {
    }

    /**
     * The check failed.
     *
     * @param reason why the check failed
     * @since 0.1
     */
    public record Failed(String reason) implements Outcome {

        /** @throws NullPointerException if the reason is {@code null} */
        public Failed {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * One run of the fixed sample through the speech program, the seam of the check's timing.
     *
     * @param succeeded  whether the sample transcription succeeded
     * @param tookMillis how long the sample took, in milliseconds
     * @param detail     why it failed; {@code null} on success
     * @since 0.1
     */
    public record Sample(boolean succeeded, long tookMillis, @Nullable String detail) {

        /** @throws NullPointerException when the detail is {@code null} on a failed sample */
        public Sample {
            if (!succeeded && detail == null) {
                detail = "the speech program failed";
            }
        }
    }

    /** Runs the fixed sample through the verified program and measures the time. */
    @FunctionalInterface
    public interface SampleRunner {

        /**
         * @param program the verified program
         * @param sha256  the verified SHA-256 digest of the program
         * @param sample  the fixed WAV sample
         * @return the measured sample run
         */
        Sample run(Path program, String sha256, byte[] sample);
    }

    /**
     * Looks for {@code whisper.cpp} in the directories of the login {@code PATH}, following no symbolic link and
     * accepting a regular executable file only.
     *
     * @param loginPath the login {@code PATH}, directories separated by the path separator; {@code null} when none is
     *                  captured
     * @return the found program, {@link NotFound}, or {@link Refused} for a symbolic link
     */
    public static Lookup findOn(@Nullable String loginPath) {
        if (loginPath == null || loginPath.isEmpty()) {
            return new NotFound();
        }
        for (var directory : loginPath.split(Pattern.quote(File.pathSeparator))) {
            if (directory.isBlank()) {
                continue;
            }
            var candidate = Path.of(directory).resolve(PROGRAM).toAbsolutePath().normalize();
            var lookup = inspect(candidate);
            if (lookup.isPresent()) {
                return lookup.get();
            }
        }
        return new NotFound();
    }

    private static Optional<Lookup> inspect(Path candidate) {
        try {
            var attributes = Files.readAttributes(candidate, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (attributes.isSymbolicLink()) {
                return Optional.of(new Refused(
                        "the speech program is a symbolic link and is not followed: " + candidate));
            }
            if (attributes.isRegularFile() && Files.isExecutable(candidate)) {
                return Optional.of(new Found(candidate));
            }
            return Optional.empty();
        } catch (IOException _) {
            return Optional.empty();
        }
    }

    /**
     * Digests the found program for its {@link Result}, never following a symbolic link.
     *
     * @param program the found program
     * @return the SHA-256 digest
     * @throws IllegalArgumentException if the program is not a readable regular file or is a symbolic link
     */
    public static String digest(Path program) {
        Objects.requireNonNull(program, "program");
        try {
            var attributes = Files.readAttributes(program, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!attributes.isRegularFile()) {
                throw new IllegalArgumentException(
                        "The speech program is no regular file (a symbolic link is not followed): " + program);
            }
            try (SeekableByteChannel channel = Files.newByteChannel(program, StandardOpenOption.READ,
                         LinkOption.NOFOLLOW_LINKS)) {
                var digest = MessageDigest.getInstance("SHA-256");
                var buffer = ByteBuffer.allocate(64 * 1024);
                while (channel.read(buffer) >= 0) {
                    buffer.flip();
                    digest.update(buffer);
                    buffer.clear();
                }
                return HexFormat.of().formatHex(digest.digest());
            }
        } catch (NoSuchFileException _) {
            throw new IllegalArgumentException("The speech program does not exist: " + program);
        } catch (IOException e) {
            throw new IllegalArgumentException("The speech program cannot be read: " + program, e);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is available on every Java platform", e);
        }
    }

    /**
     * The check's measurement of a sample: the real-time factor and the longest recording in time.
     *
     * @param path           the absolute path of the program
     * @param sha256         the SHA-256 digest of the program
     * @param sampleMillis   how long the sample took, in milliseconds
     * @param sampleLength   the length of the sample, in seconds, positive
     * @return the recorded result
     * @throws IllegalArgumentException if the sample length is not positive or the took-time is negative
     */
    public static Result evaluate(Path path, String sha256, long sampleMillis, double sampleLength) {
        if (sampleLength <= 0.0 || Double.isInfinite(sampleLength)) {
            throw new IllegalArgumentException("The sample length is positive: " + sampleLength);
        }
        if (sampleMillis < 0) {
            throw new IllegalArgumentException("The sample took a negative time: " + sampleMillis);
        }
        var factor = (sampleMillis / 1000.0) / sampleLength;
        if (factor <= 0.0) {
            throw new IllegalArgumentException("The real-time factor is positive: " + factor);
        }
        return new Result(path, sha256, factor, longestRecording(factor).orElse(null));
    }

    /**
     * Runs the fixed sample through the speech job and checks that the program answered inside the budget.
     *
     * @param runner  the job runner that starts the speech job
     * @param base    the base directory of the runtime, below which the machine store lies
     * @param program the absolute path of the program
     * @param sha256  the SHA-256 digest of the program
     * @param budget  the time budget of the check, positive
     * @param consent the decision the caller read from the consent gate for the speech start
     * @return the measured result or why the check failed
     */
    public static Outcome probe(SubprocessJobRunner runner, Path base, Path program, String sha256, Duration budget,
            ConsentGate.Decision consent) {
        Objects.requireNonNull(runner, "runner");
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(budget, "budget");
        Objects.requireNonNull(consent, "consent");
        return probe((path, digest, sample) -> runSample(runner, base, path, digest, sample, budget, consent),
                program, sha256, budget);
    }

    /**
     * Runs the fixed sample through the given runner, the seam of the check.
     *
     * @param runner  the runner of the fixed sample
     * @param program the absolute path of the program
     * @param sha256  the SHA-256 digest of the program
     * @param budget  the time budget of the check, positive
     * @return the measured result or why the check failed
     */
    public static Outcome probe(SampleRunner runner, Path program, String sha256, Duration budget) {
        Objects.requireNonNull(runner, "runner");
        Objects.requireNonNull(program, "program");
        Objects.requireNonNull(sha256, "sha256");
        Objects.requireNonNull(budget, "budget");
        if (budget.isNegative() || budget.isZero()) {
            throw new IllegalArgumentException("The check budget is positive: " + budget);
        }
        var sample = runner.run(program, sha256, fixedSample());
        if (!sample.succeeded()) {
            return new Failed("the speech check failed: " + sample.detail());
        }
        if (sample.tookMillis() > budget.toMillis()) {
            return new Failed("the speech check took %d ms, over its budget of %d ms".formatted(sample.tookMillis(),
                    budget.toMillis()));
        }
        if (sample.tookMillis() <= 0) {
            return new Failed("the speech check measured no time");
        }
        return new Checked(evaluate(program, sha256, sample.tookMillis(), SAMPLE_LENGTH_SECONDS));
    }

    private static Sample runSample(SubprocessJobRunner runner, Path base, Path program, String sha256, byte[] sample,
            Duration budget, ConsentGate.Decision consent) {
        var store = JobRecordStore.ofMachine(base);
        var started = System.nanoTime();
        var result = runner.startSpeech(new SpeechStart(new DigestedFile(program, sha256), List.of(), sample), consent);
        if (result instanceof JobRunner.StartResult.Refused(var reason)) {
            return new Sample(false, 0L, "the speech job was refused: " + reason);
        }
        var jobId = ((JobRunner.StartResult.Started) result).jobId();
        Sample measured;
        String output;
        try {
            measured = measure(runner, jobId, budget, started);
        } finally {
            output = SpeechLogs.scrub(base, store, jobId, runner.systemTemp());
        }
        if (measured.succeeded() && output.isBlank()) {
            return new Sample(false, measured.tookMillis(), "the speech check produced no text");
        }
        return measured;
    }

    private static Sample measure(SubprocessJobRunner runner, JobId jobId, Duration budget, long started) {
        var awaited = runner.awaitSettled(jobId, budget.plus(Duration.ofSeconds(30)));
        if (awaited.isEmpty()) {
            runner.cancel(jobId, JobRunner.CancelCause.ENGINE_CANCEL);
            var ended = runner.awaitSettled(jobId, Duration.ofSeconds(5)).orElse(null);
            return new Sample(false, ended == null ? elapsedMillis(started) : wallMillis(ended, started),
                    "the speech check did not settle");
        }
        var settled = awaited.get();
        if (settled.fate() != Fate.SUCCEEDED) {
            return new Sample(false, wallMillis(settled, started),
                    "the speech check ended " + settled.fate().wireName());
        }
        return new Sample(true, wallMillis(settled, started), null);
    }

    private static long wallMillis(JobRecord settled, long started) {
        return settled.jobWallTime().map(Duration::toMillis).orElseGet(() -> elapsedMillis(started));
    }

    private static long elapsedMillis(long started) {
        return Math.round((System.nanoTime() - started) / 1_000_000.0);
    }

    /**
     * @param realTimeFactor the factor the check measured
     * @return the longest recording in time where the factor is above {@code 0.5}; empty for a fast program
     */
    static Optional<Duration> longestRecording(double realTimeFactor) {
        if (realTimeFactor <= SLOW_FACTOR) {
            return Optional.empty();
        }
        var millis = Math.min(TranscriptionBounds.MAX_RECORDING.toMillis(),
                Math.round(TranscriptionBounds.TIMEOUT.toMillis() / realTimeFactor));
        return Optional.of(Duration.ofMillis(millis));
    }

    /**
     * @return the fixed sample's bytes: a real 16 kHz mono 16-bit PCM WAV recording of 10 seconds with generated
     *         samples
     */
    public static byte[] fixedSample() {
        return fixedSampleValue().clone();
    }

    private static byte[] fixedSampleValue() {
        var frames = (int) Math.round(SAMPLE_LENGTH_SECONDS * SAMPLE_RATE);
        var dataBytes = frames * CHANNELS * (BITS_PER_SAMPLE / 8);
        var wav = new byte[44 + dataBytes];
        var header = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        header.put("RIFF".getBytes(StandardCharsets.US_ASCII));
        header.putInt(36 + dataBytes);
        header.put("WAVE".getBytes(StandardCharsets.US_ASCII));
        header.put("fmt ".getBytes(StandardCharsets.US_ASCII));
        header.putInt(16);
        header.putShort((short) 1);
        header.putShort((short) CHANNELS);
        header.putInt(SAMPLE_RATE);
        header.putInt(SAMPLE_RATE * CHANNELS * (BITS_PER_SAMPLE / 8));
        header.putShort((short) (CHANNELS * (BITS_PER_SAMPLE / 8)));
        header.putShort((short) BITS_PER_SAMPLE);
        header.put("data".getBytes(StandardCharsets.US_ASCII));
        header.putInt(dataBytes);
        for (var frame = 0; frame < frames; frame++) {
            var sample = (short) Math.round(Math.sin(2.0 * Math.PI * 440.0 * frame / SAMPLE_RATE) * 8_000.0);
            header.putShort(sample);
        }
        return wav;
    }
}
