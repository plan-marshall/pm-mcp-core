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

/**
 * One violation of the bounds of the awaiting primitives, as a value (PM-WF-8).
 *
 * @param subject the primitive id the violation is about, or the group of a row
 * @param reason the closed reason of the violation
 * @since 0.1
 */
public record BoundViolation(String subject, Reason reason) {

    /**
     * The closed reasons a bound of an awaiting primitive violates the contract for (PM-WF-8).
     *
     * @since 0.1
     */
    public enum Reason {
        /** A primitive that awaits an event has no group. */
        AWAITING_PRIMITIVE_WITHOUT_GROUP,
        /** The group of a primitive has no row. */
        GROUP_WITHOUT_ROW,
        /** A row names no source, so it is unbounded. */
        ROW_WITHOUT_SOURCE,
        /** A {@link BoundSource#STALL_WATCHED} row names no hold. */
        STALL_WATCHED_WITHOUT_HOLD,
        /** A counter or deadline reference names no name. */
        NAMED_SOURCE_WITHOUT_NAME,
        /** The awaited event of a primitive is not one of the events of its row. */
        EVENT_OUTSIDE_ROW
    }
}
