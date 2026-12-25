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

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Duration;
import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Nothing heard (Model Work Specification § Speech Transcription (`transcribe`)): a recording that stays below -55 dBFS
 * in every window of 30 ms is silent, and a text without a word outside a transcriber's notes is empty.
 */
@EnableGeneratorController
@DisplayName("Nothing heard")
class HeardSpeechTest {

    @Nested
    @DisplayName("a silent recording")
    class Silence {

        @Test
        @DisplayName("is one whose every window stays below -55 dBFS")
        void levelDecides() {
            var length = Duration.ofMillis(Generators.integers(100, 2_000).next());

            assertAll("the level of -55 dBFS, an amplitude of 58.27, decides",
                    () -> assertTrue(HeardSpeech.isSilent(SpeechRecordings.silent(length)), "digital silence is silent"),
                    () -> assertTrue(HeardSpeech.isSilent(SpeechRecordings.level(length, 58)),
                            "noise just below the level is silent"),
                    () -> assertFalse(HeardSpeech.isSilent(SpeechRecordings.level(length, 59)),
                            "sound just above the level is heard"));
        }

        @Test
        @DisplayName("is not one with 100 ms of speech in 110 s of silence")
        void shortWordInLongPauseIsHeard() {
            var pause = SpeechRecordings.silent(Duration.ofSeconds(110));
            var at = Duration.ofMillis(Generators.integers(0, 109_000).next());

            assertFalse(HeardSpeech.isSilent(SpeechRecordings.with(pause, at, Duration.ofMillis(100),
                    SpeechRecordings.SPEECH_AMPLITUDE)), "one short word in a long pause is heard");
        }

        @Test
        @DisplayName("is not one whose last window is shorter and loud")
        void loudTailIsHeard() {
            var recording = SpeechRecordings.with(SpeechRecordings.silent(Duration.ofMillis(310)),
                    Duration.ofMillis(300), Duration.ofMillis(10), SpeechRecordings.SPEECH_AMPLITUDE);

            assertFalse(HeardSpeech.isSilent(recording), "the shorter last window is measured too");
        }

        @Test
        @DisplayName("is found behind another chunk and in a data chunk of no length")
        void otherChunksAndStreamedLength() {
            var plain = SpeechRecordings.silent(Duration.ofSeconds(1));
            var listed = ByteBuffer.allocate(plain.length + 12).order(ByteOrder.LITTLE_ENDIAN)
                    .put(plain, 0, 36).put("LIST".getBytes(US_ASCII)).putInt(3).put(new byte[]{1, 2, 3, 0})
                    .put(plain, 36, plain.length - 36).array();
            var streamed = plain.clone();
            ByteBuffer.wrap(streamed).order(ByteOrder.LITTLE_ENDIAN).putInt(40, -1);
            var streamedLoud = SpeechRecordings.level(Duration.ofSeconds(1), SpeechRecordings.SPEECH_AMPLITUDE);
            ByteBuffer.wrap(streamedLoud).order(ByteOrder.LITTLE_ENDIAN).putInt(40, 0);

            assertAll("the samples are found where the file holds them",
                    () -> assertTrue(HeardSpeech.isSilent(listed), "an odd chunk before the samples is passed"),
                    () -> assertTrue(HeardSpeech.isSilent(streamed), "a length past the end runs to the end"),
                    () -> assertFalse(HeardSpeech.isSilent(streamedLoud), "a length of zero runs to the end"));
        }

        @Test
        @DisplayName("is never one that cannot be measured")
        void unmeasurableIsNotSilent() {
            var silent = SpeechRecordings.silent(Duration.ofSeconds(1));
            var eightBits = silent.clone();
            eightBits[34] = 8;
            var compressed = silent.clone();
            compressed[20] = 85;
            var noChannel = silent.clone();
            noChannel[22] = 0;
            var noWave = silent.clone();
            noWave[8] = 'X';

            assertAll("a recording that is no 16-bit PCM WAV is transcribed",
                    () -> assertFalse(HeardSpeech.isSilent(new byte[0]), "no bytes are no silent recording"),
                    () -> assertFalse(HeardSpeech.isSilent(eightBits), "eight bits per sample are not measured"),
                    () -> assertFalse(HeardSpeech.isSilent(compressed), "a compressed format is not measured"),
                    () -> assertFalse(HeardSpeech.isSilent(noChannel), "a format without channel is not measured"),
                    () -> assertFalse(HeardSpeech.isSilent(noWave), "another RIFF file is not measured"),
                    () -> assertFalse(HeardSpeech.isSilent(Arrays.copyOf(silent, 36)), "no samples are not measured"));
        }
    }

    // the texts are the contract: the notes transcribers write and what an operator dictates in brackets
    @ParameterizedTest
    @ValueSource(strings = {"", "  \n", "[BLANK_AUDIO]", " [BLANK_AUDIO]\n [BLANK_AUDIO]", "(coughing)", "*laughs*",
            "**music**", "[ (wind) blowing ]", "(a) [b] *c* ...", "..."})
    @DisplayName("a text of notes alone is empty")
    void notesAloneAreEmpty(String text) {
        assertEquals("", HeardSpeech.text(text), "a text without a word outside notes is empty");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Rename the method (the old one stays)", "[BLANK_AUDIO] yes", "a * b", "open ( bracket",
            "closing ) bracket", "(never closed", "[mixed) up", "*bold* and plain", "7", "größer", "(a) b (c)"})
    @DisplayName("a text with a word beside its passages is unchanged")
    void wordsBesidePassagesStay(String text) {
        assertEquals(text, HeardSpeech.text(text), "a text with a word returns unchanged");
    }
}
