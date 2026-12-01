/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.service;

import java.util.OptionalLong;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.JournalScopeType;

/**
 * The in-memory awake-clock stamp of a scope's last progress (PM-ARCH-7, Runtime Lifecycle Specification, Clock Gap).
 * <p>
 * The stalled hold counts awake time from the scope's progress. The persisted status carries the wall instant
 * {@code updated_at}; a wall-clock step before the stall detector's first sighting cannot be told from awake time. The
 * workflow engine therefore stamps the awake clock of the running runtime into this seam when it writes a progress,
 * and the stall detector reads it. The stamp is process-local ({@code System.nanoTime()}): it lives in memory and is
 * never persisted, because a monotonic reading is not comparable across runtime instances. A runtime without a stamp,
 * or a stamp outside the detector's own awake lifetime, falls back to the persisted wall instant.
 * <p>
 * The seam is written by the engine and read by the runtime; the assembly wires one instance of both.
 *
 * @since 0.1
 */
public interface ProgressAwakeClock {

    /** The seam of a runtime that keeps no stamp: it records nothing and answers an empty reading. */
    ProgressAwakeClock NONE = new ProgressAwakeClock() {

        @Override
        public void progressed(String projectId, JournalScopeType scopeType, @Nullable String scopeId,
                long awakeNanos) {
            // the runtime keeps no stamp
        }

        @Override
        public OptionalLong lastAwake(String projectId, JournalScopeType scopeType, @Nullable String scopeId) {
            return OptionalLong.empty();
        }
    };

    /**
     * Records the awake-clock reading of a scope's progress.
     *
     * @param projectId  the project the scope belongs to; plan and epic ids are unique per project only
     * @param scopeType  the type of the scope
     * @param scopeId    the plan or epic id; {@code null} for the workspace and the machine scope
     * @param awakeNanos the awake clock of the running runtime at the progress
     */
    void progressed(String projectId, JournalScopeType scopeType, @Nullable String scopeId, long awakeNanos);

    /**
     * @param projectId the project the scope belongs to
     * @param scopeType the type of the scope
     * @param scopeId   the plan or epic id; {@code null} for the workspace and the machine scope
     * @return the awake clock of the scope's last progress, or empty when none was recorded
     */
    OptionalLong lastAwake(String projectId, JournalScopeType scopeType, @Nullable String scopeId);
}
