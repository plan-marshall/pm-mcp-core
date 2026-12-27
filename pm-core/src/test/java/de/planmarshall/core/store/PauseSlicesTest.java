/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.PauseSlices.WaitSlice;

/**
 * The attribution of a wait interval to its slices (Runtime Lifecycle Specification, Clock Gap; Job Runtime
 * Specification, Wait Attribution): every kept sleep span becomes an {@code asleep} slice with {@code deliberate: true},
 * the rest keeps the wait's own reason, and the slices are contiguous and sum to the interval.
 * <p>
 * The interval and the span offsets are the arithmetic contract of the derivation; the {@code asleep} reason is pinned
 * to the {@code wait_reason} enum of {@code metrics.schema.json} by a contract test.
 */
@EnableGeneratorController
@DisplayName("Pause slices")
class PauseSlicesTest {

    private static final String SCHEMA = "/de/planmarshall/core/store/metrics.schema.json";
    private static final Instant START = Instant.parse("2026-11-30T10:00:00Z");
    /** Fixture: the wait's own reason, a value of the closed enum. */
    private static final WaitReason CI = WaitReason.CI;

    private static SleepSpan span(long fromSeconds, long toSeconds) {
        var start = START.plusSeconds(fromSeconds);
        var duration = Duration.ofSeconds(toSeconds - fromSeconds);
        return new SleepSpan(start, duration, start.plus(duration));
    }

    private static long sum(List<WaitSlice> slices) {
        return slices.stream().mapToLong(WaitSlice::durationMs).sum();
    }

    @Test
    @DisplayName("a span inside the interval splits it into the wait's reason, asleep, and the wait's reason")
    void splitsAroundAnInsideSpan() {
        var slices = PauseSlices.derive(START, START.plusSeconds(100), CI, false, List.of(span(20, 50)));

        assertAll(
                () -> assertEquals(3, slices.size(), "the span must split the interval in three"),
                () -> assertEquals(new WaitSlice(CI, false, 20_000, START), slices.get(0),
                        "the leading rest must keep the wait's reason"),
                () -> assertEquals(new WaitSlice(WaitReason.ASLEEP, true, 30_000, START.plusSeconds(20)),
                        slices.get(1), "the span must be a deliberate asleep slice"),
                () -> assertEquals(new WaitSlice(CI, false, 50_000, START.plusSeconds(50)), slices.get(2),
                        "the trailing rest must keep the wait's reason"),
                () -> assertEquals(100_000, sum(slices), "the slices must sum to the interval"));
    }

    @Test
    @DisplayName("a span inside the operator's pause is asleep and the rest of the pause stays paused")
    void splitsAPauseAroundASpan() {
        var slices = PauseSlices.derive(START, START.plusSeconds(100), WaitReason.PAUSED, true, List.of(span(20, 50)));

        assertAll(
                () -> assertEquals(List.of(WaitReason.PAUSED, WaitReason.ASLEEP, WaitReason.PAUSED),
                        slices.stream().map(WaitSlice::waitReason).toList(), "the span must be apart from the pause"),
                () -> assertEquals(List.of(20_000L, 30_000L, 50_000L),
                        slices.stream().map(WaitSlice::durationMs).toList(), "each slice must keep its own time"),
                () -> assertTrue(slices.stream().allMatch(WaitSlice::deliberate), "every slice must be deliberate"));
    }

    @Test
    @DisplayName("a span outside the interval changes nothing")
    void ignoresASpanOutsideTheInterval() {
        var slices = PauseSlices.derive(START, START.plusSeconds(100), CI, false, List.of(span(-20, -5)));

        assertAll(
                () -> assertEquals(List.of(new WaitSlice(CI, false, 100_000, START)), slices,
                        "an outside span must change nothing"),
                () -> assertEquals(100_000, sum(slices), "the slices must sum to the interval"));
    }

    @Test
    @DisplayName("a span that only overlaps the edge is clipped to the interval")
    void clipsAnOverlappingSpan() {
        var slices = PauseSlices.derive(START, START.plusSeconds(100), CI, true, List.of(span(-20, 20)));

        assertAll(
                () -> assertEquals(2, slices.size(), "a clipped span splits the interval in two"),
                () -> assertEquals(new WaitSlice(WaitReason.ASLEEP, true, 20_000, START), slices.get(0),
                        "the clipped span must be the first slice"),
                () -> assertEquals(new WaitSlice(CI, true, 80_000, START.plusSeconds(20)), slices.get(1),
                        "the rest must keep the wait's own deliberate flag"),
                () -> assertEquals(100_000, sum(slices), "the slices must sum to the interval"));
    }

    @Test
    @DisplayName("overlapping spans are merged into one asleep slice")
    void mergesOverlappingSpans() {
        var slices = PauseSlices.derive(START, START.plusSeconds(100), CI, false,
                List.of(span(10, 30), span(20, 40)));

        assertAll(
                () -> assertEquals(3, slices.size(), "the merged span splits the interval in three"),
                () -> assertEquals(new WaitSlice(WaitReason.ASLEEP, true, 30_000, START.plusSeconds(10)),
                        slices.get(1), "the merged span must be one slice"),
                () -> assertEquals(100_000, sum(slices), "the slices must sum to the interval"));
    }

    @Test
    @DisplayName("a span that covers the whole interval is one asleep slice")
    void coversTheWholeInterval() {
        var slices = PauseSlices.derive(START, START.plusSeconds(100), CI, false, List.of(span(0, 100)));

        assertAll(
                () -> assertEquals(List.of(new WaitSlice(WaitReason.ASLEEP, true, 100_000, START)), slices,
                        "the whole interval must be one asleep slice"),
                () -> assertEquals(100_000, sum(slices), "the slices must sum to the interval"));
    }

    @Test
    @DisplayName("an empty interval has no slice")
    void emptyIntervalHasNoSlice() {
        assertAll(
                () -> assertEquals(List.of(), PauseSlices.derive(START, START, CI, false, List.of()),
                        "an empty interval must have no slice"),
                () -> assertEquals(List.of(), PauseSlices.derive(START.plusSeconds(1), START, CI, false, List.of()),
                        "a reversed interval must have no slice"));
    }

    @Test
    @DisplayName("the reasons paused and asleep are values of the wait_reason enum of metrics.schema.json")
    void reasonsAreInTheSchemaEnum() throws Exception {
        var reasons = waitReasons();

        assertAll(
                () -> assertTrue(reasons.contains(WaitReason.PAUSED.wireName()),
                        "paused must be a wait_reason value"),
                () -> assertTrue(reasons.contains("asleep"), "asleep must be a wait_reason value"),
                () -> assertEquals(14, reasons.size(), "the enum must hold its fourteen values"));
    }

    private static Set<String> waitReasons() throws IOException {
        try (InputStream in = PauseSlicesTest.class.getResourceAsStream(SCHEMA);
             JsonParser parser = new JsonFactory().createParser(in)) {
            while (parser.nextToken() != null) {
                if (parser.currentToken() == JsonToken.FIELD_NAME && "wait_reason".equals(parser.currentName())) {
                    parser.nextToken();
                    return readEnum(parser);
                }
            }
        }
        throw new IllegalStateException("the schema declares no wait_reason");
    }

    private static Set<String> readEnum(JsonParser parser) throws IOException {
        var reasons = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = parser.currentName();
            parser.nextToken();
            if ("enum".equals(field)) {
                while (parser.nextToken() != JsonToken.END_ARRAY) {
                    reasons.add(parser.getText());
                }
            } else {
                parser.skipChildren();
            }
        }
        return reasons;
    }

    @Test
    @DisplayName("a slice without a reason or a start, and a negative duration, are refused")
    void refusesMissingValues() {
        assertAll(
                () -> assertThrows(NullPointerException.class,
                        () -> new WaitSlice(null, false, 1, START), "a slice without a reason is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new WaitSlice(CI, false, 1, null), "a slice without a start is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new WaitSlice(CI, false, -1, START), "a negative duration is refused"));
    }

    @Test
    @DisplayName("two touching spans merge into one asleep slice")
    void mergesTouchingSpans() {
        var slices = PauseSlices.derive(START, START.plusSeconds(100), CI, false,
                List.of(span(10, 20), span(20, 30)));

        assertAll(
                () -> assertEquals(3, slices.size(), "touching spans must split the interval in three"),
                () -> assertEquals(new WaitSlice(WaitReason.ASLEEP, true, 20_000, START.plusSeconds(10)),
                        slices.get(1), "touching spans must be one asleep slice"),
                () -> assertEquals(100_000, sum(slices), "the slices must sum to the interval"));
    }

    @Test
    @DisplayName("an interval shorter than a millisecond has no slice")
    void subMillisecondIntervalHasNoSlice() {
        assertEquals(List.of(), PauseSlices.derive(START, START.plusNanos(500_000), CI, false, List.of()),
                "a sub-millisecond interval must have no slice");
    }

    @Test
    @DisplayName("sub-millisecond members truncate to the millisecond")
    void truncatesSubMillisecondMembers() {
        var spanStart = START.plusSeconds(20).plusNanos(500_000);
        var span = new SleepSpan(spanStart, Duration.ofSeconds(30), spanStart.plusSeconds(30));

        var slices = PauseSlices.derive(START, START.plusSeconds(100), CI, false, List.of(span));

        assertAll(
                () -> assertEquals(new WaitSlice(WaitReason.ASLEEP, true, 30_000, START.plusSeconds(20)),
                        slices.get(1), "the start must truncate to the millisecond"),
                () -> assertEquals(100_000, sum(slices), "the slices must sum to the interval"));
    }
}
