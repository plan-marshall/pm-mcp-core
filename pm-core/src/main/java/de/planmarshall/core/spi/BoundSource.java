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
 * The closed list of the sources a bound of an awaiting primitive comes from (PM-WF-8): where the bound of the wait
 * comes from, and whether it is a bound at all. Primitives that wait alike share one row of the
 * {@link AwaitingBoundsTable}, and the row references one or more of these sources as an {@link AwaitingBound}.
 * <p>
 * The list is closed and the specification is its authority on what each source means:
 * <em>Timeouts &amp; Budgets § Bounds of Awaiting Primitives</em>. Only {@link #COUNTER} and {@link #DEADLINE} name
 * the value the bound is read from ({@link #requiresName()}); the rest are a source without a name.
 *
 * @since 0.1
 */
public enum BoundSource {
    /** The wait ends with the allocated budget of the job or operation it runs in. */
    JOB_BUDGET,
    /**
     * The wait ends with a compiled or declared counter whose last unit takes a declared exhaustion outcome; the
     * reference names the counter.
     */
    COUNTER,
    /** The wait ends with an instant or span of the specification; the reference names its key. */
    DEADLINE,
    /** The wait ends with the job or the lease of the holder it queues behind. */
    HOLDER_LEASE,
    /**
     * No bound: an operator position. The wait ends with an act of the operator or an act that ends its scope, and the
     * position is counted in {@code needs_operator} and always offers a way out.
     */
    OPERATOR,
    /** No bound: the resident rest of an epic, of the workspace, or of the machine, which rests until its next event. */
    RESIDENT,
    /**
     * No deadline: a stall clock and the wait's own duration show the scope as the hold {@code overdue}, and nothing is
     * decided by time. The row names the hold.
     */
    STALL_WATCHED;

    /**
     * @return whether a reference to this source names the counter or the deadline key the bound is read from
     */
    public boolean requiresName() {
        return this == COUNTER || this == DEADLINE;
    }
}
