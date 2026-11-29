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
 * The closed list of the sources a bound of an awaiting primitive comes from (PM-WF-8).
 *
 * @since 0.1
 */
public enum BoundSource {
    /** The allocated budget of the job or operation. */
    JOB_BUDGET,
    /** A compiled or declared counter whose last unit takes a declared exhaustion outcome. */
    COUNTER,
    /** An instant or span of the specification, named by its key. */
    DEADLINE,
    /** The wait ends with the job or lease of the holder it queues behind. */
    HOLDER_LEASE,
    /** No bound: an operator position, counted in {@code needs_operator}. */
    OPERATOR,
    /** No bound: the resident rest of an epic, the workspace, or the machine. */
    RESIDENT,
    /** No deadline: a stall clock shows the scope as the hold {@code overdue}. */
    STALL_WATCHED;

    /**
     * @return whether a reference to this source names the counter or the deadline key it uses
     */
    public boolean requiresName() {
        return false;
    }
}
