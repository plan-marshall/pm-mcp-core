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

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;

/**
 * Decides that nothing was heard, for the local model and the provider alike (Model Work Specification § Speech
 * Transcription, _Nothing heard_): before a transcription whether the recording is silent, and after it whether the
 * text holds no word. Both give an empty text, which is an answer and no failure.
 *
 * @since 0.1
 */
@UtilityClass
class HeardSpeech {

    private static final int RIFF_HEADER_BYTES = 12;
    private static final int CHUNK_HEADER_BYTES = 8;
    private static final int FORMAT_BYTES = 16;
    private static final int PCM = 1;
    private static final int PCM_BITS = 16;
    private static final int RIFF = 0x46464952;
    private static final int WAVE = 0x45564157;
    private static final int FMT = 0x20746d66;
    private static final int DATA = 0x61746164;
    private static final double FULL_SCALE = 32_768.0;
    private static final long NANOS_PER_SECOND = 1_000_000_000L;

    /**
     * The 16-bit PCM samples of a WAV recording.
     *
     * @param data         the samples, little-endian, the channels interleaved
     * @param windowValues how many values one window of the silence level holds
     */
    private record Pcm(ByteBuffer data, int windowValues) {
    }

    /**
     * Whether a recording stays below the silence level throughout. The level is the root mean square of each window of
     * {@link TranscriptionBounds#SILENCE_WINDOW}, never of the whole recording, so one short word in a long pause is
     * heard. A recording that is no 16-bit PCM WAV cannot be measured and is never called silent, so nothing the
     * operator said is dropped unheard.
     *
     * @param wav the recording
     * @return whether every window lies below {@link TranscriptionBounds#SILENCE_LEVEL_DBFS}
     */
    static boolean isSilent(byte[] wav) {
        Objects.requireNonNull(wav, "wav");
        return pcm(wav).map(HeardSpeech::everyWindowSilent).orElse(false);
    }

    private static boolean everyWindowSilent(Pcm pcm) {
        var threshold = FULL_SCALE * Math.pow(10.0, TranscriptionBounds.SILENCE_LEVEL_DBFS / 20.0);
        var samples = pcm.data().asShortBuffer();
        while (samples.hasRemaining()) {
            var values = Math.min(pcm.windowValues(), samples.remaining());
            var squares = 0.0;
            for (var index = 0; index < values; index++) {
                double value = samples.get();
                squares += value * value;
            }
            if (Math.sqrt(squares / values) >= threshold) {
                return false;
            }
        }
        return true;
    }

    /** Finds the samples of a 16-bit PCM WAV; a data chunk without a usable length, as a stream writes it, runs to the end. */
    private static Optional<Pcm> pcm(byte[] wav) {
        var buffer = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        if (wav.length < RIFF_HEADER_BYTES || buffer.getInt(0) != RIFF || buffer.getInt(8) != WAVE) {
            return Optional.empty();
        }
        var windowValues = 0;
        long position = RIFF_HEADER_BYTES;
        while (position + CHUNK_HEADER_BYTES <= wav.length) {
            var chunk = buffer.getInt((int) position);
            var declared = Integer.toUnsignedLong(buffer.getInt((int) position + 4));
            var start = (int) position + CHUNK_HEADER_BYTES;
            var remaining = wav.length - start;
            if (chunk == DATA) {
                var length = declared == 0 || declared > remaining ? remaining : (int) declared;
                return windowValues == 0 ? Optional.empty()
                        : Optional.of(new Pcm(buffer.slice(start, length).order(ByteOrder.LITTLE_ENDIAN),
                        windowValues));
            }
            if (chunk == FMT && remaining >= FORMAT_BYTES) {
                windowValues = windowValues(buffer, start);
            }
            // a chunk of an odd length is padded to the next even position
            position = start + declared + (declared & 1);
        }
        return Optional.empty();
    }

    /** @return the values of one window for a 16-bit PCM format; {@code 0} for every other format */
    private static int windowValues(ByteBuffer buffer, int start) {
        var channels = Short.toUnsignedInt(buffer.getShort(start + 2));
        var rate = Integer.toUnsignedLong(buffer.getInt(start + 4));
        if (buffer.getShort(start) != PCM || buffer.getShort(start + 14) != PCM_BITS || channels == 0) {
            return 0;
        }
        var frames = rate * TranscriptionBounds.SILENCE_WINDOW.toNanos() / NANOS_PER_SECOND;
        return (int) Math.min(Integer.MAX_VALUE, frames * channels);
    }

    /**
     * The text a transcriber heard. A text that holds no letter or digit outside bracketed, parenthesised or starred
     * passages, the notes transcribers write for sounds, is empty; every other text is returned unchanged, its passages
     * included, since the operator may have dictated them.
     *
     * @param text the text of the local model or the provider
     * @return the text, or the empty text when nothing was heard
     */
    static String text(String text) {
        Objects.requireNonNull(text, "text");
        var notes = passages(text);
        for (var index = 0; index < text.length(); index += Character.charCount(text.codePointAt(index))) {
            if (Character.isLetterOrDigit(text.codePointAt(index)) && !notes.get(index)) {
                return text;
            }
        }
        return "";
    }

    /** @return the positions inside a closed passage; a bracket or star that is never closed opens none */
    private static BitSet passages(String text) {
        var inside = new BitSet(text.length());
        var open = new ArrayDeque<Integer>();
        var star = -1;
        for (var index = 0; index < text.length(); index++) {
            switch (text.charAt(index)) {
                case '[', '(' -> open.push(index);
                case ']' -> close(text, '[', open, index, inside);
                case ')' -> close(text, '(', open, index, inside);
                case '*' -> star = star(text, star, index, inside);
                default -> {
                    // every other character opens and closes nothing
                }
            }
        }
        return inside;
    }

    /** @return the position of the star that is open after this one; {@code -1} when it closed the open one */
    private static int star(String text, int open, int index, BitSet inside) {
        if (index > 0 && text.charAt(index - 1) == '*') {
            // a run of stars is one mark, as in a note written **music**
            return open;
        }
        if (open < 0) {
            return index;
        }
        inside.set(open, index);
        return -1;
    }

    private static void close(String text, char opening, ArrayDeque<Integer> open, int index, BitSet inside) {
        if (!open.isEmpty() && text.charAt(open.peek()) == opening) {
            inside.set(open.pop(), index);
        }
    }
}
