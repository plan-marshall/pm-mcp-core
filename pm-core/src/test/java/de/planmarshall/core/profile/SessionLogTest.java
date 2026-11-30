/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.UsagePointers;

/**
 * The reader of the harness's own session log (PM-CLIENT-5, Harness Profiles § Profile Verification, row {@code usage}):
 * one JSON value per line, a blank line skipped, a bound on the line count, a refusal of a line that is not JSON, and the
 * figures read through the profile's own pointers. The pointer is the profile's wire contract, so it is a literal here.
 */
@EnableGeneratorController
@DisplayName("Session log")
class SessionLogTest {

    private static final String INPUT = "/usage/input_tokens";
    private static final UsagePointers POINTERS = UsagePointers.builder().inputTokens(INPUT).build();

    @Test
    @DisplayName("a log of two lines is read and its figures summed")
    void twoLinesAreRead() {
        var first = Generators.longs(1, 1_000).next();
        var second = Generators.longs(1, 1_000).next();
        var bytes = (line(first) + "\n" + line(second) + "\n").getBytes(UTF_8);

        var log = SessionLog.parse(bytes, "session.log");
        var figures = log.figures(POINTERS, Accumulation.PER_TURN, null);

        assertAll(
                () -> assertEquals(2, log.lines().size(), "two lines are parsed"),
                () -> assertEquals(Map.of("input_tokens", BigDecimal.valueOf(first + second)), figures,
                        "the figures are summed over the log"));
    }

    @Test
    @DisplayName("a blank line and a CRLF ending are read without an error")
    void blankLinesAreSkipped() {
        var value = Generators.longs(1, 1_000).next();
        var bytes = (line(value) + "\r\n\r\n").getBytes(UTF_8);

        var log = SessionLog.parse(bytes, "session.log");

        assertEquals(1, log.lines().size(), "the blank line is skipped");
    }

    @Test
    @DisplayName("a line that is not JSON is refused with its line number")
    void aBrokenLineIsRefused() {
        var bytes = "{\"usage\":{\"input_tokens\":1}}\nnot json\n".getBytes(UTF_8);

        var refusal = assertThrows(ProfileRefusal.class, () -> SessionLog.parse(bytes, "session.log"),
                "a broken line is refused");

        assertEquals("session.log:2", refusal.document(), "the refusal names the line");
    }

    private static String line(long inputTokens) {
        return CanonicalJson.write(JsonNode.object(
                Map.of("usage", JsonNode.object(Map.of("input_tokens", JsonNode.integer(inputTokens))))));
    }

    @Test
    @DisplayName("a broken line after a blank one names the file's line number")
    void aBrokenLineAfterABlankLineNamesItsLine() {
        var bytes = "{\"usage\":{\"input_tokens\":1}}\n\nnot json\n".getBytes(UTF_8);

        var refusal = assertThrows(ProfileRefusal.class, () -> SessionLog.parse(bytes, "session.log"),
                "a broken line names its own line");

        assertEquals("session.log:3", refusal.document(), "the blank line is counted");
    }

    @Test
    @DisplayName("a log over the byte bound is refused before it is read")
    void anOversizedLogIsRefused() {
        var bytes = new byte[SessionLog.MAX_BYTES + 1];

        assertThrows(ProfileRefusal.class, () -> SessionLog.parse(bytes, "session.log"),
                "an oversized log is refused");
    }

    @Test
    @DisplayName("a log with more lines than the reader accepts is refused")
    void aLongLogIsRefused() {
        var line = "{\"usage\":{\"input_tokens\":1}}\n";
        var bytes = line.repeat(SessionLog.MAX_LINES + 1).getBytes(UTF_8);

        assertThrows(ProfileRefusal.class, () -> SessionLog.parse(bytes, "session.log"),
                "a log over the bound is refused");
    }
}
