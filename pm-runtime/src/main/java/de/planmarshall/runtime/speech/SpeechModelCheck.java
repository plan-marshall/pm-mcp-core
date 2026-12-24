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
import java.nio.channels.SeekableByteChannel;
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
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ConsentGate;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.runtime.job.ProbeCandidate.DigestedFile;
import de.planmarshall.runtime.job.SpeechStart;
import de.planmarshall.runtime.job.SubprocessJobRunner;

/**
 * The search for the local speech model and its check (Model Work Specification § Speech Transcription
 * (`transcribe`), _The check_ and real-time factor): only the program {@code whisper-cli} of {@code whisper.cpp} is
 * looked for, on the login {@code PATH}, and its check transcribes {@link SpeechSample} with the model file the operator
 * named, by the call a dictation uses. A symbolic link, by which a package manager installs a program, is resolved, and
 * the path and digest recorded are those of the file it leads to. The check passes when at least half of the sample's
 * words are in the text. It leaves the language to the program, reads from the program's own warning whether the model
 * knows English only, and records the real-time factor (the time the sample took divided by the sample's length). The
 * longest recording in time is the transcription timeout divided by the factor and at most the longest recording
 * allowed; it is recorded where the sample took longer than half its length (factor above {@code 0.5}) and none is
 * recorded for a fast one.
 *
 * @since 0.1
 */
@UtilityClass
public class SpeechModelCheck {

    /** The one program looked for on the login {@code PATH}; no other local speech program is looked for. */
    public static final String PROGRAM = "whisper-cli";

    /**
     * What {@code whisper-cli} writes to its standard error when it is given a model that knows English only and was not
     * told {@code en}. Source: {@code examples/cli/cli.cpp} of {@code https://github.com/ggml-org/whisper.cpp} at the
     * commit {@code c331e9ca30b539cb5104150cabd654b6d6cd011c}, read and run on 2026-12-24.
     */
    static final String ENGLISH_ONLY_WARNING = "model is not multilingual, ignoring language and translation options";

    /** The real-time factor above which a longest recording in time is recorded. */
    public static final double SLOW_FACTOR = 0.5;

    /** How long past the budget of the check its job may take to settle. */
    private static final Duration SETTLE_MARGIN = Duration.ofSeconds(30);

    /** The result of the search on the login {@code PATH}. */
    public sealed interface Lookup permits Found, NotFound {
    }

    /**
     * The program was found.
     *
     * @param path the absolute path of the program, every symbolic link resolved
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
     * What the check of the program and its model file recorded.
     *
     * @param program          the program, by the absolute path and SHA-256 of the file itself
     * @param model            the model file, by the absolute path and SHA-256 of the file itself
     * @param englishOnly      whether the model knows English only
     * @param realTimeFactor   the time the sample took divided by its length
     * @param longestRecording the longest recording in time where the factor is above {@code 0.5}; {@code null} for a
     *                         fast program
     * @since 0.1
     */
    @Builder
    public record Result(DigestedFile program, DigestedFile model, boolean englishOnly, double realTimeFactor,
    @Nullable Duration longestRecording) {

        /**
         * @throws NullPointerException     if the program or the model file is {@code null}
         * @throws IllegalArgumentException if the factor is not a positive finite number
         */
        public Result {
            Objects.requireNonNull(program, "program");
            Objects.requireNonNull(model, "model");
            if (!(realTimeFactor > 0.0) || Double.isInfinite(realTimeFactor)) {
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

    /** What one run of the fixed sample gave. */
    sealed interface Sample permits Transcribed, NotTranscribed {
    }

    /**
     * The program transcribed the sample.
     *
     * @param text        the text it wrote
     * @param englishOnly whether it warned that its model knows English only
     * @param tookMillis  how long it took, in milliseconds
     */
    record Transcribed(String text, boolean englishOnly, long tookMillis) implements Sample {
    }

    /**
     * The program did not transcribe the sample.
     *
     * @param reason why
     */
    record NotTranscribed(String reason) implements Sample {
    }

    /** Runs the fixed sample through the verified program, the seam of the check. */
    @FunctionalInterface
    interface SampleRunner {

        /**
         * @param start the program, the model file, no language and the fixed sample
         * @return what the run gave
         */
        Sample run(SpeechStart start);
    }

    /**
     * Looks for {@value #PROGRAM} in the directories of the login {@code PATH}. A symbolic link is resolved to the file
     * it leads to; a link that leads nowhere and anything but a regular executable file is passed over.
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
            var program = executable(Path.of(directory).resolve(PROGRAM));
            if (program.isPresent()) {
                return new Found(program.get());
            }
        }
        return new NotFound();
    }

    private static Optional<Path> executable(Path candidate) {
        try {
            var file = candidate.toRealPath();
            return Files.isRegularFile(file) && Files.isExecutable(file) ? Optional.of(file) : Optional.empty();
        } catch (IOException _) {
            return Optional.empty();
        }
    }

    /**
     * Names a file as the check records it: the program found, or the model file the operator named. A symbolic link is
     * resolved, so the path and the digest are those of the file it leads to.
     *
     * @param file the file
     * @return the absolute path and the SHA-256 of the file itself
     * @throws IllegalArgumentException if the file does not exist, is no regular file or cannot be read
     */
    public static DigestedFile digested(Path file) {
        Objects.requireNonNull(file, "file");
        Path resolved;
        try {
            resolved = file.toRealPath();
        } catch (NoSuchFileException _) {
            throw new IllegalArgumentException("The file of the local speech model does not exist: " + file);
        } catch (IOException e) {
            throw new IllegalArgumentException("The file of the local speech model cannot be read: " + file, e);
        }
        return new DigestedFile(resolved, digest(resolved));
    }

    private static String digest(Path file) {
        try {
            var attributes = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!attributes.isRegularFile()) {
                throw new IllegalArgumentException("The local speech model needs a regular file: " + file);
            }
            try (SeekableByteChannel channel = Files.newByteChannel(file, StandardOpenOption.READ,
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
        } catch (IOException e) {
            throw new IllegalArgumentException("The file of the local speech model cannot be read: " + file, e);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is available on every Java platform", e);
        }
    }

    /**
     * The check's measurement of a sample: the real-time factor and the longest recording in time.
     *
     * @param program      the program
     * @param model        the model file
     * @param englishOnly  whether the model knows English only
     * @param sampleMillis how long the sample took, in milliseconds, positive
     * @param sampleLength the length of the sample, in seconds, positive
     * @return the recorded result
     * @throws IllegalArgumentException if the sample length or the time it took is not positive
     */
    static Result evaluate(DigestedFile program, DigestedFile model, boolean englishOnly, long sampleMillis,
            double sampleLength) {
        if (!(sampleLength > 0.0) || Double.isInfinite(sampleLength)) {
            throw new IllegalArgumentException("The sample length is positive: " + sampleLength);
        }
        if (sampleMillis <= 0) {
            throw new IllegalArgumentException("The time the sample took is positive: " + sampleMillis);
        }
        var factor = (sampleMillis / 1000.0) / sampleLength;
        return new Result(program, model, englishOnly, factor, longestRecording(factor).orElse(null));
    }

    /**
     * Transcribes the fixed sample through the speech job and checks its words, its time and its model's languages.
     *
     * @param runner  the job runner that starts the speech job
     * @param base    the base directory of the runtime, below which the machine store lies
     * @param program the program, as {@link #digested(Path)} names it
     * @param model   the model file the operator named, as {@link #digested(Path)} names it
     * @param budget  the time budget of the check, positive
     * @param consent the decision the caller read from the consent gate for the speech start
     * @return the measured result or why the check failed
     */
    public static Outcome probe(SubprocessJobRunner runner, Path base, DigestedFile program, DigestedFile model,
            Duration budget, ConsentGate.Decision consent) {
        Objects.requireNonNull(runner, "runner");
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(budget, "budget");
        Objects.requireNonNull(consent, "consent");
        return probe(start -> runSample(runner, base, start, budget, consent), program, model, budget);
    }

    /**
     * Transcribes the fixed sample through the given runner, the seam of the check.
     *
     * @param runner  the runner of the fixed sample
     * @param program the program
     * @param model   the model file
     * @param budget  the time budget of the check, positive
     * @return the measured result or why the check failed
     */
    static Outcome probe(SampleRunner runner, DigestedFile program, DigestedFile model, Duration budget) {
        Objects.requireNonNull(budget, "budget");
        if (budget.isNegative() || budget.isZero()) {
            throw new IllegalArgumentException("The check budget is positive: " + budget);
        }
        // no language: a program told 'en' would not warn that its model knows English only
        var start = new SpeechStart(program, model, null, SpeechSample.wav());
        return switch (runner.run(start)) {
            case NotTranscribed(var reason) -> new Failed("the speech check failed: " + reason);
            case Transcribed transcribed -> judge(transcribed, program, model, budget);
        };
    }

    private static Outcome judge(Transcribed sample, DigestedFile program, DigestedFile model, Duration budget) {
        if (sample.tookMillis() > budget.toMillis()) {
            return new Failed("the speech check took %d ms, over its budget of %d ms".formatted(sample.tookMillis(),
                    budget.toMillis()));
        }
        if (sample.tookMillis() <= 0) {
            return new Failed("the speech check measured no time");
        }
        var heard = SpeechSample.wordsIn(sample.text());
        if (heard * 2 < SpeechSample.WORD_COUNT) {
            return new Failed("the speech check heard %d of the sample's %d words, fewer than half".formatted(heard,
                    SpeechSample.WORD_COUNT));
        }
        return new Checked(evaluate(program, model, sample.englishOnly(), sample.tookMillis(),
                SpeechSample.LENGTH_SECONDS));
    }

    private static Sample runSample(SubprocessJobRunner runner, Path base, SpeechStart start, Duration budget,
            ConsentGate.Decision consent) {
        var started = System.nanoTime();
        return switch (SpeechJobRun.run(runner, base, start, consent, budget.plus(SETTLE_MARGIN))) {
            case SpeechJobRun.NotStarted(var reason) -> new NotTranscribed("the speech job was refused: " + reason);
            case SpeechJobRun.NotSettled() -> new NotTranscribed("the speech job did not settle");
            case SpeechJobRun.Settled(var job, var output, var standardError) -> {
                if (job.fate() != Fate.SUCCEEDED) {
                    yield new NotTranscribed("the speech job ended " + job.fate().wireName());
                }
                if (output == null || standardError == null) {
                    // without its warnings a model that knows English only would pass for one that knows every language
                    yield new NotTranscribed("the output of the speech program could not be read");
                }
                yield new Transcribed(output, standardError.contains(ENGLISH_ONLY_WARNING), wallMillis(job, started));
            }
        };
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
}
