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
import java.util.Objects;
import java.util.Optional;

/**
 * The port of the figure {@code runtime.disk.machine_store}: the size of the machine's store as the periodic sweep
 * measured it (Runtime Lifecycle Specification § The Runtime's Metrics, and § Periodic Sweep).
 * <p>
 * The measurement belongs to the sweep of the one cleanup ({@code PLAN-CL-29}), which implements this port in its own
 * module and hands the figure over; until that lands, the port answers none and the figure reads {@code unavailable},
 * never {@code 0} (operator decision 2026-12-11, grilling pass 2, H5).
 *
 * @since 0.1
 */
public interface MachineStoreSize {

    /**
     * Measures the machine store and records the measurement with its instant.
     *
     * @return the measured size and the instant it was measured at; empty when the store cannot be read
     */
    Optional<Size> measure();

    /**
     * Answers the last measurement taken by a sweep pass with its instant, without walking the store again.
     *
     * @return the last measured size and the instant it was measured at; empty when nothing was measured yet
     */
    Optional<Size> last();

    /**
     * One measurement of the machine's store.
     *
     * @param bytes      the size of the store in bytes
     * @param measuredAt the instant the size was measured at
     * @since 0.1
     */
    record Size(long bytes, Instant measuredAt) {

        /**
         * @throws NullPointerException     if the instant is {@code null}
         * @throws IllegalArgumentException if the size is negative
         */
        public Size {
            Objects.requireNonNull(measuredAt, "measuredAt");
            if (bytes < 0) {
                throw new IllegalArgumentException("A store's size is not negative: " + bytes);
            }
        }
    }
}
