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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The search for the local speech model and its check (Model Work Specification § Speech Transcription (`transcribe`)):
 * only {@code whisper.cpp} is looked for on the login {@code PATH}, and the check's real-time factor decides whether a
 * longest recording in time is recorded and how long it is.
 */
@EnableGeneratorController
@DisplayName("Speech model check")
class SpeechModelCheckTest {

    @TempDir
    Path temp;

    @Test
    @DisplayName("the whisper.cpp program of the login PATH is found, another speech program is not")
    void findsWhisper() throws Exception {
        var empty = temp.resolve(CoreGenerators.lowerCaseWords(4, 10).next());
        var directory = temp.resolve(CoreGenerators.lowerCaseWords(4, 10).next());
        Files.createDirectories(empty);
        Files.createDirectories(directory);
        var other = directory.resolve("other-speech");
        Files.writeString(other, "#!/bin/sh\n");
        Files.setPosixFilePermissions(other, PosixFilePermissions.fromString("rwx------"));
        var otherOnly = SpeechModelCheck.findOn(empty + File.pathSeparator + directory);
        assertInstanceOf(SpeechModelCheck.NotFound.class, otherOnly,
                "no other speech program is looked for");

        var program = directory.resolve(SpeechModelCheck.PROGRAM);
        Files.writeString(program, "#!/bin/sh\n");
        Files.setPosixFilePermissions(program, PosixFilePermissions.fromString("rwx------"));

        var found = assertInstanceOf(SpeechModelCheck.Found.class,
                SpeechModelCheck.findOn(empty + File.pathSeparator + directory), "the program is found");

        assertAll("whisper.cpp is found on the login PATH",
                () -> assertEquals(program.toAbsolutePath().normalize(), found.path(),
                        "the found program is whisper.cpp"));
    }

    @Test
    @DisplayName("the fixed sample is a real 16 kHz mono WAV with samples, not ASCII text")
    void fixedSampleIsRealWav() {
        var sample = SpeechModelCheck.fixedSample();
        var buffer = ByteBuffer.wrap(sample).order(ByteOrder.LITTLE_ENDIAN);
        assertAll("the fixed sample is a real WAV recording",
                () -> assertEquals("RIFF", new String(sample, 0, 4, StandardCharsets.US_ASCII),
                        "the header starts with RIFF"),
                () -> assertEquals("WAVE", new String(sample, 8, 4, StandardCharsets.US_ASCII),
                        "the WAV format marker is WAVE"),
                () -> assertEquals(1, buffer.getShort(22), "the WAV sample is mono channel"),
                () -> assertEquals(16_000, buffer.getInt(24), "the sample rate is 16 kHz"),
                () -> assertEquals(16, buffer.getShort(34), "the bits per sample are 16"),
                () -> assertTrue(sample.length > 44, "the sample carries frames after the header"));
    }

    @Test
    @DisplayName("the check is a probe through the speech job and a slower runner than the budget fails it")
    void probeMeasuresThroughSampleRunner() {
        var path = temp.resolve(SpeechModelCheck.PROGRAM).toAbsolutePath().normalize();
        var digest = "%064x".formatted(Generators.longs().next());
        var budget = Duration.ofSeconds(30);

        var measured = SpeechModelCheck.probe((program, sha, sample) -> new SpeechModelCheck.Sample(true, 8_000L, null),
                path, digest, budget);
        var checked = assertInstanceOf(SpeechModelCheck.Checked.class, measured, "the probe measures the factor");
        var tooSlow = SpeechModelCheck.probe((program, sha, sample) -> new SpeechModelCheck.Sample(true,
                budget.toMillis() + 1, null), path, digest, budget);

        assertAll("the probe measures and enforces its budget",
                () -> assertEquals(0.8, checked.result().realTimeFactor(), "the factor comes from the measurement"),
                () -> assertInstanceOf(SpeechModelCheck.Failed.class, tooSlow,
                        "a runner slower than the budget fails the check"));
    }

    @Test
    @DisplayName("a symlinked whisper.cpp is refused at the check, never recorded as checked")
    void symlinkedProgramRefused() throws Exception {
        var real = temp.resolve("real-program");
        Files.writeString(real, "#!/bin/sh\n");
        Files.setPosixFilePermissions(real, PosixFilePermissions.fromString("rwx------"));
        var link = temp.resolve("link-directory").resolve(SpeechModelCheck.PROGRAM);
        Files.createDirectories(link.getParent());
        Files.createSymbolicLink(link, real);

        assertAll("a symlinked install is refused at find and digest",
                () -> {
                    var refused = assertInstanceOf(SpeechModelCheck.Refused.class,
                            SpeechModelCheck.findOn(link.getParent().toString()), "the symlink is refused");
                    assertTrue(refused.reason().contains("symbolic link"), "the refusal names the symbolic link");
                },
                () -> assertThrows(IllegalArgumentException.class, () -> SpeechModelCheck.digest(link),
                        "the symlink is not digested"));
    }

    @Test
    @DisplayName("a slow sample records the factor and the longest recording in time")
    void slowSampleRecordsLongestRecording() {
        var path = temp.resolve(SpeechModelCheck.PROGRAM).toAbsolutePath().normalize();
        var digest = "%064x".formatted(Generators.longs().next());

        var result = SpeechModelCheck.evaluate(path, digest, 8_000L, 10.0);

        assertAll("the slow sample records its factor and length",
                () -> assertEquals(0.8, result.realTimeFactor(), "the factor is the time over the length"),
                () -> assertEquals(Duration.ofSeconds(75), result.longestRecording(),
                        "the longest recording is 60 seconds over the factor"));
    }

    @Test
    @DisplayName("a fast sample records the factor and no longest recording in time")
    void fastSampleRecordsNoLongestRecording() {
        var path = temp.resolve(SpeechModelCheck.PROGRAM).toAbsolutePath().normalize();
        var digest = "%064x".formatted(Generators.longs().next());

        var result = SpeechModelCheck.evaluate(path, digest, 4_000L, 10.0);

        assertAll("the fast sample records no shorter length",
                () -> assertEquals(0.4, result.realTimeFactor(), "the factor is the time over the length"),
                () -> assertNull(result.longestRecording(), "a fast sample records no longest recording"));
    }

    @Test
    @DisplayName("the check refuses invalid results, absent PATH and failed samples")
    void refusesInvalidResultsAndSamples() {
        var absolute = temp.resolve(SpeechModelCheck.PROGRAM).toAbsolutePath().normalize();
        var digest = "%064x".formatted(Generators.longs().next());
        var relative = Path.of(SpeechModelCheck.PROGRAM);
        var budget = Duration.ofSeconds(1);

        assertAll("the check refuses invalid results and inputs",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SpeechModelCheck.Result(relative, digest, 1.0, null),
                        "a relative program path is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SpeechModelCheck.Result(absolute, "not-a-digest", 1.0, null),
                        "an invalid program digest is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SpeechModelCheck.Result(absolute, digest, 0.0, null),
                        "a zero real-time factor is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SpeechModelCheck.Result(absolute, digest, Double.POSITIVE_INFINITY, null),
                        "an infinite real-time factor is refused"),
                () -> assertInstanceOf(SpeechModelCheck.NotFound.class, SpeechModelCheck.findOn(null),
                        "a null login PATH finds no program"),
                () -> assertInstanceOf(SpeechModelCheck.NotFound.class, SpeechModelCheck.findOn(""),
                        "an empty login PATH finds no program"),
                () -> assertInstanceOf(SpeechModelCheck.Failed.class,
                        SpeechModelCheck.probe(
                                (program, sha, sample) -> new SpeechModelCheck.Sample(false, 0L, "broken"),
                                absolute, digest, budget),
                        "a failed sample fails the check"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> SpeechModelCheck.probe((program, sha, sample) -> new SpeechModelCheck.Sample(true, 1L,
                                null), absolute, digest, Duration.ZERO),
                        "a zero check budget is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> SpeechModelCheck.digest(temp),
                        "a directory is not digested"));
    }

    @Test
    @DisplayName("the check refuses a non-positive sample length or a negative took-time")
    void refusesInvalidMeasurements() {
        var value = SpeechModelCheck.evaluate(temp.resolve(SpeechModelCheck.PROGRAM).toAbsolutePath().normalize(),
                "0".repeat(64), 1_000L, 10.0);
        var path = value.path();
        var sha256 = value.sha256();

        assertAll("invalid measurements are refused",
                () -> assertNull(value.longestRecording(), "the fast sample has no length"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> SpeechModelCheck.evaluate(path, sha256, 1_000L, 0.0),
                        "a zero sample length is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> SpeechModelCheck.evaluate(path, sha256, -1L, 1.0),
                        "a negative took-time is refused"));
    }
}
