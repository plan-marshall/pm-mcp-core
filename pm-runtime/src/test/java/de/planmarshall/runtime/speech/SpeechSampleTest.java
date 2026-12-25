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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The fixed sample of the speech check: 30 s of recorded speech in the public domain, its source, licence and digest
 * beside it, and the count of its words in a text.
 */
@DisplayName("Speech sample")
class SpeechSampleTest {

    @Test
    @DisplayName("is 30 s of 16 kHz mono 16-bit speech")
    void isRecordedSpeech() {
        var wav = SpeechSample.wav();
        var header = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);

        assertAll("the sample is a WAV recording as a dictation is",
                () -> assertEquals(1, header.getShort(22), "the sample has one channel"),
                () -> assertEquals(16_000, header.getInt(24), "the sample rate is 16 kHz"),
                () -> assertEquals(16, header.getShort(34), "a sample value has 16 bits"),
                () -> assertEquals(SpeechSample.LENGTH_SECONDS, header.getInt(40) / 32_000.0, "the sample lasts 30 s"),
                () -> assertEquals(44 + header.getInt(40), wav.length, "the file holds the whole recording"),
                () -> assertFalse(HeardSpeech.isSilent(wav), "the sample is heard as speech"));
    }

    @Test
    @DisplayName("has its source, its public-domain licence and its digest beside it")
    void sourceAndLicenceBesideIt() throws Exception {
        String notice;
        try (var stream = SpeechSample.class.getResourceAsStream("speech-sample-en.LICENSE.txt")) {
            assertNotNull(stream, "the notice stands beside the recording");
            notice = new String(stream.readAllBytes(), UTF_8);
        }
        var digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(SpeechSample.wav()));

        assertAll("the notice describes this recording",
                () -> assertTrue(notice.contains(digest), "the notice names the recording's digest"),
                () -> assertTrue(notice.contains("Public domain"), "the notice states the public domain"),
                () -> assertTrue(notice.contains("https://commons.wikimedia.org/wiki/File:"), "the notice names the source"),
                () -> assertTrue(notice.replaceAll("\\s+", " ").contains(SpeechSample.TEXT),
                        "the notice holds the words the check knows"));
    }

    @Test
    @DisplayName("counts its words in a text whatever their case and punctuation, none twice")
    void countsWords() {
        var shouted = SpeechSample.TEXT.toUpperCase(Locale.ROOT).replaceAll("[,.]", " -- ");

        assertAll("the words of the sample are counted",
                () -> assertEquals(62, SpeechSample.WORD_COUNT, "the sample has its spoken words"),
                () -> assertEquals(SpeechSample.WORD_COUNT, SpeechSample.wordsIn(shouted),
                        "case and punctuation change no count"),
                () -> assertEquals(1, SpeechSample.wordsIn("tyranny ".repeat(100)), "a repeated word counts as spoken"),
                () -> assertEquals(0, SpeechSample.wordsIn("(crickets chirping)"), "another text holds no word"));
    }
}
