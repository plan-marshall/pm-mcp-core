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
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.job.ProbeCandidate.DigestedFile;
import de.planmarshall.runtime.job.SpeechStart;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The search for the local speech model and its check (Model Work Specification § Speech Transcription (`transcribe`)):
 * only {@code whisper-cli} is looked for on the login {@code PATH}, a link to it is resolved, the check passes on the
 * words of its sample alone, and its real-time factor decides whether a longest recording in time is recorded and how
 * long it is.
 */
@EnableGeneratorController
@DisplayName("Speech model check")
class SpeechModelCheckTest {

    private static final Duration BUDGET = Duration.ofSeconds(60);

    @TempDir
    Path temp;

    @Test
    @DisplayName("the whisper-cli program of the login PATH is found, another speech program is not")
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

        assertAll("whisper-cli is found on the login PATH",
                () -> assertEquals(program.toRealPath(), found.path(), "the found program is whisper-cli"),
                () -> assertEquals("whisper-cli", SpeechModelCheck.PROGRAM, "the name is the one whisper.cpp installs"));
    }

    private DigestedFile file() {
        return new DigestedFile(temp.resolve(CoreGenerators.lowerCaseWords(4, 10).next()).toAbsolutePath(),
                RuntimeGenerators.sha256Digests().next());
    }

    private SpeechModelCheck.Outcome check(String text, boolean englishOnly, long millis) {
        return SpeechModelCheck.probe(start -> new SpeechModelCheck.Transcribed(text, englishOnly, millis), file(),
                file(), BUDGET);
    }

    @Test
    @DisplayName("the check transcribes the fixed sample without a language and records the files and the factor")
    void probeMeasuresThroughSampleRunner() {
        var program = file();
        var model = file();
        var asked = new AtomicReference<SpeechStart>();
        var englishOnly = Generators.booleans().next();

        var outcome = SpeechModelCheck.probe(start -> {
            asked.set(start);
            return new SpeechModelCheck.Transcribed(SpeechSample.TEXT, englishOnly, 24_000L);
        }, program, model, BUDGET);

        var result = assertInstanceOf(SpeechModelCheck.Checked.class, outcome, "the check of the sample passes").result();
        assertAll("the check runs a dictation's call on the sample",
                () -> assertEquals(new SpeechStart(program, model, null, SpeechSample.wav()), asked.get(),
                        "the sample is sent and no language named"),
                () -> assertEquals(program, result.program(), "the program is recorded"),
                () -> assertEquals(model, result.model(), "the model file is recorded"),
                () -> assertEquals(englishOnly, result.englishOnly(), "what the program warned is recorded"),
                () -> assertEquals(0.8, result.realTimeFactor(), "the factor is measured on the 30 s sample"));
    }

    @Test
    @DisplayName("the check passes from half of the sample's words on, in any case and punctuation")
    void halfOfTheWordsPass() {
        var words = List.of(SpeechSample.TEXT.toUpperCase(Locale.ROOT).replaceAll("[,.]", "").split(" "));
        var half = String.join("; ", words.subList(0, SpeechSample.WORD_COUNT / 2));
        var fewer = String.join("; ", words.subList(0, SpeechSample.WORD_COUNT / 2 - 1));

        var failed = assertInstanceOf(SpeechModelCheck.Failed.class, check(fewer, false, 1_000L),
                "one word fewer than half fails the check");
        assertAll("half of the words decide",
                () -> assertInstanceOf(SpeechModelCheck.Checked.class, check(half, false, 1_000L),
                        "half of the words pass the check"),
                () -> assertTrue(failed.reason().contains("30 of the sample's 62 words"),
                        "the failure names the shortfall"));
    }

    // what whisper.cpp answers to a tone, and texts a broken program invents
    @ParameterizedTest
    @ValueSource(strings = {"", "(crickets chirping)", "you", "Thank you for watching!", "the the the the the the"})
    @DisplayName("a tone or an invented text fails the check")
    void inventedTextFails(String text) {
        assertInstanceOf(SpeechModelCheck.Failed.class, check(text, false, 1_000L), "an invented text is no speech");
    }

    @Test
    @DisplayName("a check over its budget, without a time or without a transcription fails")
    void failedSamplesFail() {
        var reason = CoreGenerators.lowerCaseWords(4, 10).next();
        var broken = SpeechModelCheck.probe(start -> new SpeechModelCheck.NotTranscribed(reason), file(), file(),
                BUDGET);

        assertAll("the check fails with its reason",
                () -> assertInstanceOf(SpeechModelCheck.Failed.class,
                        check(SpeechSample.TEXT, false, BUDGET.toMillis() + 1), "a check over its budget fails"),
                () -> assertInstanceOf(SpeechModelCheck.Failed.class, check(SpeechSample.TEXT, false, 0L),
                        "a check that measured no time fails"),
                () -> assertTrue(assertInstanceOf(SpeechModelCheck.Failed.class, broken, "a broken program fails")
                        .reason().contains(reason), "the failure names the reason"));
    }

    @Test
    @DisplayName("a program or model file behind a symbolic link is recorded by the file it leads to")
    void linkIsResolved() throws Exception {
        var real = temp.resolve("Cellar").resolve("whisper-cli-1.8");
        Files.createDirectories(real.getParent());
        Files.writeString(real, "#!/bin/sh\n");
        Files.setPosixFilePermissions(real, PosixFilePermissions.fromString("rwx------"));
        var bin = Files.createDirectories(temp.resolve("bin"));
        var link = Files.createSymbolicLink(bin.resolve(SpeechModelCheck.PROGRAM), real);
        var dangling = Files.createDirectories(temp.resolve("dangling"));
        Files.createSymbolicLink(dangling.resolve(SpeechModelCheck.PROGRAM), temp.resolve("nothing"));

        var digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(real)));

        assertAll("a package manager's link is followed once, at the check",
                () -> assertEquals(new SpeechModelCheck.Found(real.toRealPath()),
                        SpeechModelCheck.findOn(dangling + File.pathSeparator + bin), "the file itself is found"),
                () -> assertEquals(new DigestedFile(real.toRealPath(), digest), SpeechModelCheck.digested(link),
                        "the path and digest are those of the file"),
                () -> assertInstanceOf(SpeechModelCheck.NotFound.class,
                        SpeechModelCheck.findOn(dangling.toString()), "a link to nothing is no program"));
    }

    @Test
    @DisplayName("a slow sample records the longest recording in time and a fast one none")
    void longestRecordingFollowsFactor() {
        var slow = SpeechModelCheck.evaluate(file(), file(), false, 8_000L, 10.0);
        var fast = SpeechModelCheck.evaluate(file(), file(), false, 4_000L, 10.0);

        assertAll("the factor decides the longest recording",
                () -> assertEquals(0.8, slow.realTimeFactor(), "the factor is the time over the length"),
                () -> assertEquals(Duration.ofSeconds(75), slow.longestRecording(),
                        "the longest recording is 60 seconds over the factor"),
                () -> assertEquals(0.4, fast.realTimeFactor(), "a fast sample records its factor"),
                () -> assertNull(fast.longestRecording(), "a fast sample records no longest recording"));
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY})
    @DisplayName("a factor or sample length that is not positive and finite is refused")
    void invalidMeasurementsRefused(double value) {
        var program = file();
        var model = file();

        assertAll("an invalid measurement is refused",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SpeechModelCheck.Result(program, model, false, value, null),
                        "the real-time factor is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> SpeechModelCheck.evaluate(program, model, false, 1_000L, value),
                        "the sample length is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> SpeechModelCheck.evaluate(program, model, false, 0L, 1.0),
                        "a time of zero is refused"));
    }

    @Test
    @DisplayName("an absent PATH finds nothing; a missing file, a directory and a zero budget are refused")
    void refusesInvalidInputs() {
        var missing = temp.resolve("missing");
        var program = file();
        var model = file();

        assertAll("the check refuses invalid inputs",
                () -> assertInstanceOf(SpeechModelCheck.NotFound.class, SpeechModelCheck.findOn(null),
                        "a null login PATH finds no program"),
                () -> assertInstanceOf(SpeechModelCheck.NotFound.class, SpeechModelCheck.findOn(""),
                        "an empty login PATH finds no program"),
                () -> assertThrows(IllegalArgumentException.class, () -> SpeechModelCheck.digested(missing),
                        "a missing model file is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> SpeechModelCheck.digested(temp),
                        "a directory is no model file"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> SpeechModelCheck.probe(start -> new SpeechModelCheck.NotTranscribed("unused"), program,
                                model, Duration.ZERO), "a zero check budget is refused"));
    }
}
