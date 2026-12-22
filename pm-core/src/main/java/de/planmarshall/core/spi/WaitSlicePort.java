/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.time.Instant;
import java.util.Objects;

import de.planmarshall.core.store.WaitReason;

/**
 * The port onto {@code PLAN-CL-23} deliverable 5's wait-slice writer seam for the waits of the merge path: the
 * admission wait of the cross-plan merge mutex ({@link WaitReason#MERGE_MUTEX}), the CI and analysis waits
 * ({@link WaitReason#CI}), the merge-queue landing wait ({@link WaitReason#MERGE_QUEUE}) and the deferral a provider's
 * {@code Retry-After} or rate-limit reset imposes ({@link WaitReason#PROVIDER_RATE_LIMIT}) (Phase Workflows §
 * Cross-Plan Merge Mutex; Timeouts § CI Wait, § {@code Retry-After} Cap; Job Runtime § Wait Attribution).
 * <p>
 * An interval is opened on entry and closed when it ends; the adapter adds the plan's phase and writes the metrics
 * {@code wait} row through the seam. The pair of calls carries a stable id so a repeated hand-over of one interval
 * writes no second row.
 *
 * @since 0.1
 */
public interface WaitSlicePort {

    /**
     * Opens a wait interval.
     *
     * @param sliceId the stable id of this interval
     * @param reason  the wait reason of the interval
     * @param startedAt the instant the interval began
     */
    void open(String sliceId, WaitReason reason, Instant startedAt);

    /**
     * Closes a wait interval opened before.
     *
     * @param sliceId the stable id of the interval
     * @param endedAt the instant the interval ended
     */
    void close(String sliceId, Instant endedAt);

    /** @return a port that ignores every call */
    static WaitSlicePort noop() {
        return SILENT_PORT;
    }

    /** The port that records no slice; a caller threads its own port where slices are recorded. */
    WaitSlicePort SILENT_PORT = new WaitSlicePort() {
        @Override
        public void open(String sliceId, WaitReason reason, Instant startedAt) {
            Objects.requireNonNull(sliceId, "sliceId");
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(startedAt, "startedAt");
        }

        @Override
        public void close(String sliceId, Instant endedAt) {
            Objects.requireNonNull(sliceId, "sliceId");
            Objects.requireNonNull(endedAt, "endedAt");
        }
    };
}
