/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import lombok.Builder;
import lombok.experimental.UtilityClass;

/**
 * The attribution of a wait interval to its slices: a pure derivation from the interval and the kept sleep spans
 * (doc/specification/runtime-lifecycle/02-plan-pause-and-stalled-plans.adoc, Clock Gap; Job Runtime Specification, Wait
 * Attribution).
 * <p>
 * Every kept span that overlaps the interval becomes a slice with the wait reason {@link #PAUSED} and
 * {@code deliberate: true}, because a sleep span takes the reason's value; the rest of the interval keeps the wait's own
 * reason and its own {@code deliberate}. Overlapping spans are merged, a span that lies outside the interval changes
 * nothing, and the slices are contiguous and sum to the interval. Each slice carries the members of the {@code wait} row
 * of {@code metrics.schema.json} — {@code wait_reason}, {@code deliberate}, {@code duration_ms} and {@code started_at};
 * the {@code phase} is the caller's.
 * <p>
 * This is the derivation and its contract only: no wait registry exists yet to call it, so this class writes no
 * {@code wait} row and adds no codec member and no enum of reasons. The wiring into the wait recorder is the metrics
 * registry's.
 *
 * @since 0.1
 */
@UtilityClass
public class PauseSlices {

    /** The wait reason of a sleep span; the closed enum of {@code metrics.schema.json} names it. */
    public static final String PAUSED = "paused";

    /**
     * One slice of a wait interval, shaped as the members of the {@code wait} row.
     *
     * @param waitReason the wait attribution reason of the slice
     * @param deliberate whether the wait was deliberate
     * @param durationMs the duration of the slice in milliseconds
     * @param startedAt  the instant the slice starts at
     * @since 0.1
     */
    @Builder
    public record WaitSlice(String waitReason, boolean deliberate, long durationMs, Instant startedAt) {

        /** @throws NullPointerException if a component is {@code null}; a negative duration is refused */
        public WaitSlice {
            Objects.requireNonNull(waitReason, "waitReason");
            Objects.requireNonNull(startedAt, "startedAt");
            if (durationMs < 0) {
                throw new IllegalArgumentException("a wait slice is not negative");
            }
        }
    }

    /**
     * Derives the slices of one wait interval.
     *
     * @param waitStart  the start of the wait interval
     * @param waitEnd    the end of the wait interval
     * @param waitReason the wait's own reason, kept by every slice the spans do not cover
     * @param deliberate the wait's own deliberate flag, kept by every slice the spans do not cover
     * @param spans      the kept sleep spans
     * @return the slices, contiguous and summing to the interval; empty when the interval is empty
     */
    public static List<WaitSlice> derive(Instant waitStart, Instant waitEnd, String waitReason, boolean deliberate,
            List<SleepSpan> spans) {
        Objects.requireNonNull(waitStart, "waitStart");
        Objects.requireNonNull(waitEnd, "waitEnd");
        Objects.requireNonNull(waitReason, "waitReason");
        Objects.requireNonNull(spans, "spans");
        var start = waitStart.toEpochMilli();
        var end = waitEnd.toEpochMilli();
        if (end <= start) {
            return List.of();
        }
        var merged = mergedSpans(spans, start, end);
        var slices = new ArrayList<WaitSlice>();
        var cursor = start;
        for (var span : merged) {
            if (span[0] > cursor) {
                slices.add(new WaitSlice(waitReason, deliberate, span[0] - cursor, Instant.ofEpochMilli(cursor)));
            }
            slices.add(new WaitSlice(PAUSED, true, span[1] - span[0], Instant.ofEpochMilli(span[0])));
            cursor = span[1];
        }
        if (cursor < end) {
            slices.add(new WaitSlice(waitReason, deliberate, end - cursor, Instant.ofEpochMilli(cursor)));
        }
        return List.copyOf(slices);
    }

    /** @return the spans clipped to the interval and merged where they overlap, in time order */
    private static List<long[]> mergedSpans(List<SleepSpan> spans, long start, long end) {
        var clipped = new ArrayList<long[]>();
        for (var span : spans) {
            var from = Math.max(start, span.start().toEpochMilli());
            var to = Math.min(end, span.end().toEpochMilli());
            if (to > from) {
                clipped.add(new long[] {from, to});
            }
        }
        clipped.sort(Comparator.comparingLong(span -> span[0]));
        var merged = new ArrayList<long[]>();
        for (var span : clipped) {
            var last = merged.isEmpty() ? null : merged.getLast();
            if (last != null && span[0] <= last[1]) {
                last[1] = Math.max(last[1], span[1]);
            } else {
                merged.add(new long[] {span[0], span[1]});
            }
        }
        return merged;
    }
}
