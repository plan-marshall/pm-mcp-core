/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci;

/**
 * Whether a pull request is in the base branch's merge queue, as {@code ci.queue-membership} answers it: the read's
 * finding and whether it was complete.
 * <p>
 * The read is its own operation, and {@code ci.enqueue} counts an enqueue only from it, never from the enqueue call's
 * own answer. A read the page cap cut is {@code complete} {@code false}: a cut list is no evidence of absence, so a
 * caller that needs a positive answer never reads it as "not queued".
 *
 * @param queued   whether the pull request holds an entry of the base branch's queue
 * @param complete whether the read reached the end of the queue; {@code false} when a page cap cut it
 * @since 0.1
 */
public record QueueMembership(boolean queued, boolean complete) {

    /**
     * @param complete whether the read reached the end of the queue
     * @return the membership of a read that found the pull request
     */
    public static QueueMembership queued(boolean complete) {
        return new QueueMembership(true, complete);
    }

    /**
     * @param complete whether the read reached the end of the queue
     * @return the membership of a completed read that found no entry
     */
    public static QueueMembership absent(boolean complete) {
        return new QueueMembership(false, complete);
    }
}
