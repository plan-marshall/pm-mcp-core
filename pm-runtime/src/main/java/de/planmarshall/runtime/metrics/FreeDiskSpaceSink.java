/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.metrics;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * Where a reading of a disk's free space is recorded (Runtime Lifecycle Specification § The Runtime's Metrics), for the
 * figure {@code runtime.disk.free}. {@link MetricsRecorder#recordFreeDiskSpace} records it.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface FreeDiskSpaceSink {

    /** Records nothing. */
    FreeDiskSpaceSink NONE = (projectId, freeBytes, readAt) -> {
    };

    /**
     * @param projectId the project whose disk was read; {@code null} for the disk of the machine store
     * @param freeBytes the free space in bytes; {@code null} when it could not be read
     * @param readAt    the instant of the reading
     */
    void read(@Nullable String projectId, @Nullable Long freeBytes, Instant readAt);
}
