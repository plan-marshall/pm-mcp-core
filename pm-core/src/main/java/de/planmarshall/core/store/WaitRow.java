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

import java.time.Instant;
import java.util.Objects;
import lombok.Builder;

/**
 * One {@code wait} row of a {@code metrics.json} (Store Schemas § Metrics &amp; Quality Report, {@code waitRow}; Job
 * Runtime Specification § Wait Attribution): the interval a plan spent waiting, with its one reason.
 * <p>
 * The row is the typed shape of the schema: {@code kind}, {@code phase}, {@code wait_reason}, {@code deliberate},
 * {@code duration_ms} and {@code started_at}, and nothing else — a member the schema does not declare is refused by
 * the codec rather than kept. The reason is the closed enum {@link WaitReason}, so a row cannot be written with a
 * reason the schema does not declare (ADR {@code core-store/104}).
 * <p>
 * A wait that crossed a sleep span the runtime observed is written as its {@code paused} slice beside its own row, and
 * the slices of one interval are contiguous and sum to it ({@link PauseSlices}).
 *
 * @param phase      the phase of the creating state
 * @param waitReason the reason of the wait
 * @param deliberate whether the wait was deliberate
 * @param durationMs the measured duration in milliseconds
 * @param startedAt  the instant the wait started at
 * @since 0.1
 */
@Builder
public record WaitRow(MetricsRow.Phase phase, WaitReason waitReason, boolean deliberate, long durationMs,
Instant startedAt) {

    /** The kind of every row this record writes. */
    public static final String KIND = "wait";

    /**
     * @throws NullPointerException     if the phase, the reason or the start is {@code null}
     * @throws IllegalArgumentException if the duration is negative, or the deliberation is not the one the reason
     *                                  fixes ({@link WaitReason#deliberate()})
     */
    public WaitRow {
        Objects.requireNonNull(phase, "phase");
        Objects.requireNonNull(waitReason, "waitReason");
        Objects.requireNonNull(startedAt, "startedAt");
        if (durationMs < 0) {
            throw new IllegalArgumentException("A wait is not negative: " + durationMs);
        }
        if (deliberate != waitReason.deliberate()) {
            throw new IllegalArgumentException("The reason '%s' is deliberate: %s"
                    .formatted(waitReason.wireName(), waitReason.deliberate()));
        }
    }
}
