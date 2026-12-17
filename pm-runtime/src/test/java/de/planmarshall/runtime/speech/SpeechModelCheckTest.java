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

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.File;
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
