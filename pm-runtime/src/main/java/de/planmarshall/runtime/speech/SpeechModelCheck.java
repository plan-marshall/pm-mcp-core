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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The search for the local speech model and its check (Model Work Specification § Speech Transcription
 * (`transcribe`), real-time factor): only the {@code whisper.cpp} program is looked for, on the login {@code PATH},
 * and its check transcribes a fixed sample. The check records the program's path and digest and its real-time factor
 * (the time the sample took divided by the sample's length). The longest recording in time is the transcription
 * timeout divided by the factor and at most the longest recording allowed; it is recorded where the sample took longer
 * than half its length (factor above {@code 0.5}) and none is recorded for a fast one.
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

    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");

    /** The result of the search on the login {@code PATH}. */
    public sealed interface Lookup permits Found, NotFound {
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
     * What the check of the program recorded.
     *
     * @param path              the absolute path of the program
     * @param sha256            the SHA-256 digest of the program
     * @param realTimeFactor    the time the sample took divided by its length
     * @param longestRecording  the longest recording in time where the factor is above {@code 0.5}; {@code null} for
     *                          a fast program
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

    /**
     * Looks for {@code whisper.cpp} in the directories of the login {@code PATH}.
     *
     * @param loginPath the login {@code PATH}, directories separated by the path separator; {@code null} when none is
     *                  captured
     * @return the found program or {@link NotFound}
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
            if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                return new Found(candidate);
            }
        }
        return new NotFound();
    }

    /**
     * Digests the found program for its {@link Result}.
     *
     * @param program the found program
     * @return the SHA-256 digest
     * @throws IllegalArgumentException if the program is not a readable regular file
     */
    public static String digest(Path program) {
        Objects.requireNonNull(program, "program");
        if (!Files.isRegularFile(program)) {
            throw new IllegalArgumentException("The speech program is no regular file: " + program);
        }
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(Files.readAllBytes(program)));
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
        return new Result(path, sha256, factor, longestRecording(factor));
    }

    /**
     * @param realTimeFactor the factor the check measured
     * @return the longest recording in time where the factor is above {@code 0.5}; {@code null} for a fast program
     */
    static @Nullable Duration longestRecording(double realTimeFactor) {
        if (realTimeFactor <= SLOW_FACTOR) {
            return null;
        }
        var millis = Math.min(TranscriptionBounds.MAX_RECORDING.toMillis(),
                Math.round(TranscriptionBounds.TIMEOUT.toMillis() / realTimeFactor));
        return Duration.ofMillis(millis);
    }

    /** @return the fixed sample's bytes: a short 16 kHz mono WAV recording */
    public static byte[] fixedSample() {
        return "RIFF-sample-16kHz-mono-wav".getBytes(StandardCharsets.UTF_8);
    }
}
