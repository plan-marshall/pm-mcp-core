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

import java.util.Objects;

/**
 * The capture-ref git port of {@code start.create-scope}: writes {@code refs/pm-mcp/captures/<plan_id>} at the
 * recorded {@code captured_changes.snapshot_sha} and reads whether the ref is present. The assembly wires the adapter
 * over the capture-ref write of {@code PLAN-PV-09} deliverable 4; this plan never makes the snapshot commit itself.
 *
 * @since 0.1
 */
public interface CaptureRefPort {

    /**
     * @param planId the plan id the capture ref is named for
     * @return whether the capture ref exists
     */
    boolean exists(String planId);

    /**
     * Writes {@code refs/pm-mcp/captures/<plan_id>} at {@code snapshotSha} when it is absent.
     *
     * @param planId      the plan id the capture ref is named for
     * @param snapshotSha the snapshot commit id
     */
    void write(String planId, String snapshotSha);

    /**
     * The request of one capture-ref write.
     *
     * @param planId      the plan id
     * @param snapshotSha the snapshot commit id
     * @since 0.1
     */
    record WriteRequest(String planId, String snapshotSha) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public WriteRequest {
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(snapshotSha, "snapshotSha");
        }
    }
}
