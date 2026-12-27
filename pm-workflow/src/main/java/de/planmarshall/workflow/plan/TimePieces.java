/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.WaitReason;
import de.planmarshall.workflow.plan.PlanTime.Split;
import de.planmarshall.workflow.plan.PlanTime.TimeSpan;
import de.planmarshall.workflow.plan.PlanTime.Unmeasured;

/**
 * The span of a plan cut into pieces of which each counts once: in the first group that covers it, as time in a wait
 * nobody recorded, or as the runtime's. It works in whole milliseconds, the unit of the wait rows, so the pieces of any
 * window add up to the window exactly.
 *
 * @since 0.1
 */
final class TimePieces {

    /** The longest wait that can have no row although its writer saw it, because a row counts whole milliseconds. */
    private static final long ROUNDING_MS = 1L;

    private final List<Piece> pieces;
    private final @Nullable List<Interval> queued;

    private TimePieces(List<Piece> pieces, @Nullable List<Interval> queued) {
        this.pieces = pieces;
        this.queued = queued;
    }

    /**
     * An interval in epoch milliseconds.
     *
     * @param from the first millisecond
     * @param to   the millisecond behind the last
     */
    record Interval(long from, long to) {

        static Interval of(Instant from, Instant to) {
            return new Interval(from.toEpochMilli(), Math.max(from.toEpochMilli(), to.toEpochMilli()));
        }

        long length() {
            return Math.max(0L, to - from);
        }

        Interval clipped(Interval window) {
            var start = Math.clamp(from, window.from(), window.to());
            return new Interval(start, Math.clamp(to, start, window.to()));
        }

        boolean overlaps(Interval other) {
            return from < other.to() && other.from() < to;
        }

        boolean covers(long at) {
            return from <= at && at < to;
        }
    }

    /**
     * An interval a wait covers.
     *
     * @param interval the interval
     * @param group    the group of the wait
     */
    record Covered(Interval interval, TimeGroup group) {
    }

    /**
     * An interval in which the plan waited and nobody recorded it.
     *
     * @param interval the interval
     * @param reason   the reason of the wait; {@code null} when it is not known
     * @param nodeId   the state the plan waited in
     */
    record Unrecorded(Interval interval, @Nullable WaitReason reason, String nodeId) {
    }

    private record Piece(Interval interval, @Nullable TimeGroup group, List<Unrecorded> unrecorded) {
    }

    /**
     * Cuts the span.
     *
     * @param span       the span of the plan
     * @param covered    the intervals the waits cover
     * @param unrecorded the intervals in which the plan waited without a record; they count only where no wait covers
     *                   them
     * @param queued     the intervals in which a model task stood in the queue; {@code null} when not measured
     * @return the pieces, contiguous over the span
     */
    static TimePieces cut(Interval span, List<Covered> covered, List<Unrecorded> unrecorded,
            @Nullable List<Interval> queued) {
        var bounds = new TreeSet<Long>();
        bounds.add(span.from());
        bounds.add(span.to());
        covered.forEach(item -> addBounds(bounds, item.interval().clipped(span)));
        unrecorded.forEach(item -> addBounds(bounds, item.interval().clipped(span)));
        var pieces = new ArrayList<Piece>();
        var from = span.from();
        for (var to : bounds.tailSet(span.from(), false)) {
            append(pieces, piece(new Interval(from, to), covered, unrecorded));
            from = to;
        }
        return new TimePieces(pieces.stream().map(TimePieces::withoutRounding).toList(), queued);
    }

    private static void addBounds(TreeSet<Long> bounds, Interval interval) {
        bounds.add(interval.from());
        bounds.add(interval.to());
    }

    private static Piece piece(Interval interval, List<Covered> covered, List<Unrecorded> unrecorded) {
        var group = covered.stream()
                .filter(item -> item.interval().covers(interval.from()))
                .map(Covered::group)
                .min(Comparator.naturalOrder());
        if (group.isPresent()) {
            return new Piece(interval, group.get(), List.of());
        }
        var open = unrecorded.stream().filter(item -> item.interval().covers(interval.from())).toList();
        return new Piece(interval, open.isEmpty() ? TimeGroup.RUNTIME : null, open);
    }

    private static void append(List<Piece> pieces, Piece next) {
        var last = pieces.isEmpty() ? null : pieces.getLast();
        if (last != null && last.group() == next.group() && last.unrecorded().equals(next.unrecorded())) {
            pieces.set(pieces.size() - 1,
                    new Piece(new Interval(last.interval().from(), next.interval().to()), next.group(),
                            next.unrecorded()));
        } else {
            pieces.add(next);
        }
    }

    /** A wait of up to a millisecond can have no row, because its writer drops it; it is no wait nobody recorded. */
    private static Piece withoutRounding(Piece piece) {
        return piece.group() == null && piece.interval().length() <= ROUNDING_MS
                ? new Piece(piece.interval(), TimeGroup.RUNTIME, List.of()) : piece;
    }

    /**
     * @param windows the disjoint windows to split together
     * @return the split of the windows' time; its groups and its unmeasured part add up to the windows exactly
     */
    Split split(List<Interval> windows) {
        var sums = new long[TimeGroup.values().length];
        var unmeasured = 0L;
        var reasons = EnumSet.noneOf(WaitReason.class);
        var nodes = new TreeSet<String>();
        for (var window : windows) {
            for (var piece : pieces) {
                var length = piece.interval().clipped(window).length();
                var group = piece.group();
                if (group != null) {
                    sums[group.ordinal()] += length;
                } else if (length > 0) {
                    unmeasured += length;
                    name(piece.unrecorded(), reasons, nodes);
                }
            }
        }
        var groups = new EnumMap<TimeGroup, Duration>(TimeGroup.class);
        Arrays.stream(TimeGroup.values()).forEach(group -> groups.put(group, Duration.ofMillis(sums[group.ordinal()])));
        return new Split(groups, queuedIn(windows).orElse(null),
                unmeasured == 0 ? null : new Unmeasured(Duration.ofMillis(unmeasured), reasons, nodes));
    }

    private static void name(List<Unrecorded> unrecorded, EnumSet<WaitReason> reasons, TreeSet<String> nodes) {
        for (var item : unrecorded) {
            var reason = item.reason();
            if (reason == null) {
                nodes.add(item.nodeId());
            } else {
                reasons.add(reason);
            }
        }
    }

    private Optional<Duration> queuedIn(List<Interval> windows) {
        if (queued == null) {
            return Optional.empty();
        }
        var sum = 0L;
        for (var window : windows) {
            for (var piece : pieces) {
                if (piece.group() == TimeGroup.MODELS) {
                    var part = piece.interval().clipped(window);
                    sum += queued.stream().mapToLong(item -> item.clipped(part).length()).sum();
                }
            }
        }
        return Optional.of(Duration.ofMillis(sum));
    }

    /**
     * @param group a group
     * @return the time that counted in the group, in time order
     */
    List<TimeSpan> of(TimeGroup group) {
        return pieces.stream()
                .filter(piece -> piece.group() == group && piece.interval().length() > 0)
                .map(piece -> new TimeSpan(Instant.ofEpochMilli(piece.interval().from()),
                        Instant.ofEpochMilli(piece.interval().to())))
                .toList();
    }

    /**
     * @param intervals intervals in any order
     * @return the union of the intervals, disjoint and in time order
     */
    static List<Interval> union(List<Interval> intervals) {
        var merged = new ArrayList<Interval>();
        intervals.stream()
                .filter(interval -> interval.length() > 0)
                .sorted(Comparator.comparingLong(Interval::from))
                .forEach(next -> {
                    var last = merged.isEmpty() ? null : merged.getLast();
                    if (last != null && next.from() <= last.to()) {
                        merged.set(merged.size() - 1, new Interval(last.from(), Math.max(last.to(), next.to())));
                    } else {
                        merged.add(next);
                    }
                });
        return List.copyOf(merged);
    }
}
