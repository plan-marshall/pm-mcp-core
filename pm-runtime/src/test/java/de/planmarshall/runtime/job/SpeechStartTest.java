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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.runtime.job.ProbeCandidate.DigestedFile;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The speech start record: its recording bytes are compared by content and its string states only the byte length,
 * never the recording.
 */
@EnableGeneratorController
@DisplayName("Speech start record")
class SpeechStartTest {

    @TempDir
    Path temp;

    private DigestedFile file() {
        return new DigestedFile(temp.resolve(Generators.letterStrings(5, 10).next()).toAbsolutePath(),
                RuntimeGenerators.sha256Digests().next());
    }

    private static byte[] recording() {
        return Generators.letterStrings(4, 20).next().getBytes(UTF_8);
    }

    @Test
    @DisplayName("equal speech starts compare the recording bytes and print only their length")
    void equalityAndToString() {
        var executable = file();
        var model = file();
        var recording = recording();
        var start = new SpeechStart(executable, model, "de", recording);
        var longer = Arrays.copyOf(recording, recording.length + 1);

        assertAll("equal speech starts compare the recording bytes",
                () -> assertEquals(start, start, "a speech start equals itself"),
                () -> assertEquals(start, new SpeechStart(executable, model, "de", recording.clone()),
                        "two identical speech starts are equal"),
                () -> assertEquals(start.hashCode(), new SpeechStart(executable, model, "de", recording).hashCode(),
                        "equal speech starts share their hash code"),
                () -> assertNotEquals(start, new SpeechStart(file(), model, "de", recording),
                        "different programs make starts unequal"),
                () -> assertNotEquals(start, new SpeechStart(executable, file(), "de", recording),
                        "different model files make starts unequal"),
                () -> assertNotEquals(start, new SpeechStart(executable, model, null, recording),
                        "different languages make starts unequal"),
                () -> assertNotEquals(start, new SpeechStart(executable, model, "de", longer),
                        "different recordings make starts unequal"),
                () -> assertNotEquals(start, new Object(), "a speech start equals no other type"),
                () -> assertTrue(start.toString().contains(recording.length + " bytes"),
                        "the string names the recording byte length"),
                () -> assertFalse(start.toString().contains(new String(recording, UTF_8)),
                        "the string never prints the recording"));
    }

    @Test
    @DisplayName("the arguments name the model, the recording, the language or auto, and no timestamps")
    void argumentsNameEverything() {
        var model = file();
        var wav = temp.resolve("a recording; with $(shell) text.wav");
        var named = new SpeechStart(file(), model, "de", recording());
        var unnamed = new SpeechStart(file(), model, null, recording());

        // the options are the contract: the command line of whisper-cli
        assertAll("the call leaves the program nothing to choose",
                () -> assertEquals(List.of("-m", model.path().toString(), "-f", wav.toString(), "-l", "de", "-nt"),
                        named.arguments(wav), "the request's language is named"),
                () -> assertEquals(List.of("-m", model.path().toString(), "-f", wav.toString(), "-l", "auto", "-nt"),
                        unnamed.arguments(wav), "without a language the program detects it"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "d", "deu", "DE", "de-DE", "-h", "auto", "d1", "ä1"})
    @DisplayName("a language of another form never reaches the arguments")
    void otherLanguageRefused(String language) {
        var executable = file();
        var model = file();
        var recording = recording();

        assertThrows(IllegalArgumentException.class,
                () -> new SpeechStart(executable, model, language, recording), "no other form becomes an argument");
    }
}
