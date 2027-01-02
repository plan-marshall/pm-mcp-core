/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.runtime.launch.HeadlessBlock;

/**
 * The usage-limit line of a harness (Harness Profiles § A Usage Limit): the last line the profile names decides, and no
 * text of an error is read. The lines are the wire format of the harness {@code claude}.
 */
@EnableGeneratorController
@DisplayName("The usage-limit line of a worker's output")
class UsageLimitLineTest {

    private static final HeadlessBlock.UsageLimit DECLARED = HeadlessBlock.UsageLimit.builder()
            .matchPointer("/type").match(List.of("rate_limit_event"))
            .status("/rate_limit_info/status").refused(List.of("rejected"))
            .resetsAt("/rate_limit_info/resetsAt").build();

    private final Instant reset = Instant.ofEpochSecond(Generators.longs(1_800_000_000L, 1_900_000_000L).next());

    private static String line(String status, String resetsAt) {
        return """
                {"type":"rate_limit_event","rate_limit_info":{"status":"%s","resetsAt":%s},"session_id":"s"}"""
                .formatted(status, resetsAt);
    }

    private String refusal() {
        return line("rejected", Long.toString(reset.getEpochSecond()));
    }

    private static Optional<Instant> read(String... lines) {
        return UsageLimitLine.refusedUntil(String.join("\n", lines), DECLARED);
    }

    @Test
    @DisplayName("a refusal is read with its reset time, whatever lines surround it")
    void aRefusalIsRead() {
        assertAll(
                () -> assertEquals(Optional.of(reset), read(refusal()), "the refusal names its reset time"),
                () -> assertEquals(Optional.of(reset), read("{\"type\":\"system\"}", refusal(),
                        "{\"type\":\"result\",\"is_error\":true}", "no JSON at all", "{\"cut"),
                        "other lines do not hide the refusal"));
    }

    @Test
    @DisplayName("the last usage-limit line decides")
    void theLastLineDecides() {
        var later = reset.plusSeconds(3_600);

        assertAll(
                () -> assertEquals(Optional.empty(), read(refusal(), line("allowed", "1")),
                        "a later line that allows requests wins"),
                () -> assertEquals(Optional.of(later), read(refusal(), line("rejected",
                        Long.toString(later.getEpochSecond()))), "a later refusal replaces the first"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "\"2027-01-02T12:00:00Z\"", "1.5", "true", "9223372036854775807"})
    @DisplayName("a reset that is no instant in whole seconds is none")
    void anUnreadableReset(String resetsAt) {
        assertEquals(Optional.empty(), read(line("rejected", resetsAt)), "the unreadable reset is no evidence");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "You've hit your usage limit, resets at 1800000000",
            "{\"type\":\"result\",\"result\":\"usage limit rejected\",\"rate_limit_info\":{\"status\":\"rejected\"}}",
            "{\"type\":\"rate_limit_event\"}", "{\"type\":7}", "[\"rate_limit_event\"]"})
    @DisplayName("an output without the declared line reports no limit, whatever its text says")
    void noDeclaredLine(String output) {
        assertEquals(Optional.empty(), read(output), "only the declared line is evidence");
    }

    @Test
    @DisplayName("a refusal without the member of the reset reports none")
    void noResetMember() {
        assertEquals(Optional.empty(), read("""
                {"type":"rate_limit_event","rate_limit_info":{"status":"rejected"}}"""),
                "a missing reset is no evidence");
    }
}
