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
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** Recordings of the speech tests: 16 kHz mono 16-bit PCM WAV files of a constant level, with louder stretches. */
final class SpeechRecordings {

    static final int RATE = 16_000;

    /** A level of ordinary speech, about -20 dBFS. */
    static final int SPEECH_AMPLITUDE = 3_277;

    private static final int HEADER_BYTES = 44;

    private SpeechRecordings() {
    }

    /** @return a recording of silence */
    static byte[] silent(Duration length) {
        return level(length, 0);
    }

    /** @return a recording whose every sample has the amplitude, so each window has exactly this level */
    static byte[] level(Duration length, int amplitude) {
        var wav = header(Math.toIntExact(length.toMillis() * RATE / 1000) * Short.BYTES);
        fill(wav, 0, (wav.length - HEADER_BYTES) / Short.BYTES, amplitude);
        return wav;
    }

    /** @return the recording with a stretch of the amplitude in it */
    static byte[] with(byte[] wav, Duration from, Duration length, int amplitude) {
        var changed = wav.clone();
        var first = Math.toIntExact(from.toMillis() * RATE / 1000);
        fill(changed, first, first + Math.toIntExact(length.toMillis() * RATE / 1000), amplitude);
        return changed;
    }

    private static void fill(byte[] wav, int first, int end, int amplitude) {
        var buffer = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        for (var frame = first; frame < end; frame++) {
            buffer.putShort(HEADER_BYTES + frame * Short.BYTES, (short) (frame % 2 == 0 ? amplitude : -amplitude));
        }
    }

    private static byte[] header(int dataBytes) {
        var wav = new byte[HEADER_BYTES + dataBytes];
        ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
                .put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + dataBytes)
                .put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16)
                .putShort((short) 1).putShort((short) 1).putInt(RATE).putInt(RATE * Short.BYTES)
                .putShort((short) Short.BYTES).putShort((short) 16)
                .put("data".getBytes(StandardCharsets.US_ASCII)).putInt(dataBytes);
        return wav;
    }
}
