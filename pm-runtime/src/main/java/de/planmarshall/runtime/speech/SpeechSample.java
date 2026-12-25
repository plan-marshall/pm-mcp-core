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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

/**
 * The fixed sample of the local speech model's check (Model Work Specification § Speech Transcription, _The check_):
 * 30 seconds of recorded English speech with known words, as long as the stretch of sound a Whisper model works on at
 * once. The recording is in the public domain; its source, its licence and its digest stand beside it in
 * {@code speech-sample-en.LICENSE.txt}.
 *
 * @since 0.1
 */
@UtilityClass
class SpeechSample {

    /** The length of the sample, in seconds. */
    static final double LENGTH_SECONDS = 30.0;

    /** The words spoken in the sample. */
    static final String TEXT = """
            To those new states whom we welcome to the ranks of the free, we pledge our word that one form of colonial \
            control shall not have passed away merely to be replaced by a far more iron tyranny. We shall not always \
            expect to find them supporting our view. But we shall always hope to find them strongly supporting their \
            own freedom.""";

    private static final String RESOURCE = "speech-sample-en.wav";

    private static final Pattern NO_WORD = Pattern.compile("[^\\p{L}\\p{N}]+");

    /** The words of the sample with how often each is spoken. */
    private static final Map<String, Integer> SPOKEN = words(TEXT);

    /** How many words are spoken in the sample. */
    static final int WORD_COUNT = SPOKEN.values().stream().mapToInt(Integer::intValue).sum();

    /** @return the recording, 16 kHz mono 16-bit PCM WAV */
    static byte[] wav() {
        try (var stream = Objects.requireNonNull(SpeechSample.class.getResourceAsStream(RESOURCE), RESOURCE)) {
            return stream.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the speech sample " + RESOURCE, e);
        }
    }

    /**
     * Counts the words of the sample a text holds, whatever their case and punctuation; a word counts at most as often
     * as the sample holds it, so a text that repeats one word is no transcription.
     *
     * @param text the text of the transcription
     * @return how many of the sample's {@link #WORD_COUNT} words the text holds
     */
    static int wordsIn(String text) {
        var heard = words(text);
        return SPOKEN.entrySet().stream()
                .mapToInt(word -> Math.min(word.getValue(), heard.getOrDefault(word.getKey(), 0))).sum();
    }

    private static Map<String, Integer> words(String text) {
        var counts = new HashMap<String, Integer>();
        for (var word : NO_WORD.split(text.toLowerCase(Locale.ROOT))) {
            if (!word.isEmpty()) {
                counts.merge(word, 1, Integer::sum);
            }
        }
        return counts;
    }
}
