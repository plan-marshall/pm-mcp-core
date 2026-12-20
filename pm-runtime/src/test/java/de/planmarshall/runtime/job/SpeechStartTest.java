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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.runtime.job.ProbeCandidate.DigestedFile;

/**
 * The speech start record: its recording bytes are compared by content and its string states only the byte length,
 * never the recording.
 */
@EnableGeneratorController
@DisplayName("Speech start record")
class SpeechStartTest {

    @TempDir
    Path temp;

    @Test
    @DisplayName("equal speech starts compare the recording bytes and print only their length")
    void equalityAndToString() {
        var executable = new DigestedFile(temp.resolve(Generators.letterStrings(1, 10).next()).toAbsolutePath(),
                "%064x".formatted(Generators.longs(1, Long.MAX_VALUE).next()));
        var arguments = List.of(Generators.letterStrings(1, 10).next());
        var recording = Generators.letterStrings(4, 20).next().getBytes(UTF_8);
        var start = new SpeechStart(executable, arguments, recording);
        var same = new SpeechStart(executable, arguments, recording);
        var different = new SpeechStart(executable, arguments,
                (Generators.letterStrings(4, 20).next() + "x").getBytes(UTF_8));
        var noRecording = new SpeechStart(executable, arguments, null);

        assertAll("equal speech starts compare the recording bytes",
                () -> assertEquals(start, start, "a speech start equals itself"),
                () -> assertEquals(start, same, "two identical speech starts are equal"),
                () -> assertEquals(start.hashCode(), same.hashCode(), "equal speech starts share their hash code"),
                () -> assertNotEquals(start, different, "different recordings make starts unequal"),
                () -> assertTrue(start.toString().contains(recording.length + " bytes"),
                        "the string names the recording byte length"),
                () -> assertTrue(noRecording.toString().contains("none"),
                        "a missing recording prints none in the string"));
    }
}
