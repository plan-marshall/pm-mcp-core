/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import de.planmarshall.core.spi.SleepSpans;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.PauseSlices;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WaitRow;

/**
 * The writer seam of the {@code pm-workflow} waits (ADR {@code core-store/108}): a wait opens when the scope enters it
 * and closes when it leaves, and the closing transaction appends the {@code wait} rows of the span through the plan's
 * {@link MetricsStore}. The span is sliced by {@link PauseSlices} over the sleep spans the {@link SleepSpans} port
 * reads, so a sleep span inside a wait becomes an {@code asleep} slice and the rest keeps the wait's own reason. The
 * open instant is taken from the plan's own records by the caller, so a wait open over a restart closes with its true
 * beginning. A wait still open appends nothing.
 *
 * @since 0.1
 */
public final class WaitSlices {

    private static final String PHASE = "phase";
    private static final String TRANSACTION = "transaction";

    private final MetricsStore store;
    private final SleepSpans sleepSpans;

    /**
     * @param store      the plan's metrics store
     * @param sleepSpans the sleep spans the runtime observed
     */
    public WaitSlices(MetricsStore store, SleepSpans sleepSpans) {
        this.store = Objects.requireNonNull(store, "store");
        this.sleepSpans = Objects.requireNonNull(sleepSpans, "sleepSpans");
    }

    /**
     * Opens a wait.
     *
     * @param reason    the wait's reason
     * @param phase     the phase of the creating state
     * @param startedAt the instant the wait was entered
     * @return the open wait
     */
    public OpenWait open(WaitReason reason, MetricsRow.Phase phase, Instant startedAt) {
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(phase, PHASE);
        Objects.requireNonNull(startedAt, "startedAt");
        return new OpenWait(reason, phase, startedAt);
    }

    /**
     * Closes a wait and appends its rows to the transaction.
     *
     * @param transaction the transaction that leaves the wait
     * @param reason      the wait's reason
     * @param phase       the phase of the creating state
     * @param startedAt   the instant the wait was entered
     * @param endedAt     the instant the wait was left
     * @return the appended rows, in time order; empty when the span is shorter than one millisecond
     */
    public List<WaitRow> close(ScopeTransaction transaction, WaitReason reason, MetricsRow.Phase phase,
            Instant startedAt, Instant endedAt) {
        Objects.requireNonNull(transaction, TRANSACTION);
        var rows = rows(reason, phase, startedAt, endedAt);
        if (!rows.isEmpty()) {
            store.append(transaction, rows);
        }
        return rows;
    }

    /**
     * The rows of one ended wait, sliced like those {@link #close} appends, and not appended: a caller that closes
     * several waits in one transaction appends their rows together, since a transaction takes one replacement of the
     * store.
     *
     * @param reason    the wait's reason
     * @param phase     the phase of the creating state
     * @param startedAt the instant the wait was entered
     * @param endedAt   the instant the wait was left
     * @return the rows, in time order; empty when the span is shorter than one millisecond
     */
    public List<WaitRow> rows(WaitReason reason, MetricsRow.Phase phase, Instant startedAt, Instant endedAt) {
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(phase, PHASE);
        Objects.requireNonNull(startedAt, "startedAt");
        Objects.requireNonNull(endedAt, "endedAt");
        var end = endedAt.isBefore(startedAt) ? startedAt : endedAt;
        if (Duration.between(startedAt, end).toMillis() == 0L) {
            return List.of();
        }
        var slices = PauseSlices.derive(startedAt, end, reason, reason.deliberate(), sleepSpans.spans());
        if (slices.isEmpty()) {
            return List.of();
        }
        var rows = new ArrayList<WaitRow>(slices.size());
        for (var slice : slices) {
            rows.add(WaitRow.builder()
                    .phase(phase)
                    .waitReason(slice.waitReason())
                    .deliberate(slice.deliberate())
                    .durationMs(slice.durationMs())
                    .startedAt(slice.startedAt())
                    .build());
        }
        return List.copyOf(rows);
    }

    /**
     * Appends one already sliced wait row, for a caller that slices outside this seam (the review-bot hand-over port).
     *
     * @param transaction the transaction that carries the hand-over
     * @param phase       the phase of the plan at the wait
     * @param slice       the slice
     * @return the appended row; empty when the slice's duration is zero
     */
    public List<WaitRow> append(ScopeTransaction transaction, MetricsRow.Phase phase, PauseSlices.WaitSlice slice) {
        Objects.requireNonNull(transaction, TRANSACTION);
        Objects.requireNonNull(phase, PHASE);
        Objects.requireNonNull(slice, "slice");
        if (slice.durationMs() == 0L) {
            return List.of();
        }
        var row = WaitRow.builder()
                .phase(phase)
                .waitReason(slice.waitReason())
                .deliberate(slice.deliberate())
                .durationMs(slice.durationMs())
                .startedAt(slice.startedAt())
                .build();
        store.append(transaction, row);
        return List.of(row);
    }

    /**
     * One open wait of one plan.
     *
     * @since 0.1
     */
    public final class OpenWait {

        private final WaitReason reason;
        private final MetricsRow.Phase phase;
        private final Instant startedAt;
        private boolean open = true;

        private OpenWait(WaitReason reason, MetricsRow.Phase phase, Instant startedAt) {
            this.reason = reason;
            this.phase = phase;
            this.startedAt = startedAt;
        }

        /** @return the wait's reason */
        public WaitReason reason() {
            return reason;
        }

        /** @return the phase of the creating state */
        public MetricsRow.Phase phase() {
            return phase;
        }

        /** @return the instant the wait started at */
        public Instant startedAt() {
            return startedAt;
        }

        /** @return whether the wait is still open */
        public boolean isOpen() {
            return open;
        }

        /**
         * Closes the wait in the transaction that leaves it.
         *
         * @param transaction the transaction that leaves the wait
         * @param endedAt     the instant the wait was left
         * @return the appended rows, or empty when the span is shorter than one millisecond
         */
        public List<WaitRow> close(ScopeTransaction transaction, Instant endedAt) {
            Objects.requireNonNull(transaction, TRANSACTION);
            Objects.requireNonNull(endedAt, "endedAt");
            if (!open) {
                throw new IllegalStateException(
                        "The wait of the reason '" + reason.wireName() + "' ended already");
            }
            var rows = WaitSlices.this.close(transaction, reason, phase, startedAt, endedAt);
            open = false;
            return rows;
        }
    }
}
