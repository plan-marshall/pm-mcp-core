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
 * The port through which the start re-checks whether a plan identifier is free (State Catalogue § Starting from the
 * Clients, {@code start.create-scope}; Phase Workflows § Plan Source Contracts, No Reuse While Live, Archived, or
 * Staged). The production adapter wraps {@code core.store.PlanLocation} over the project's stores; the start's
 * re-check reads only whether the resolver answers the identifier free, never guessing a location state of its own.
 * <p>
 * Only a plan location that answers absent is free. A live, archived or deleted plan (a tombstone, {@code
 * archive/<id>/deleted.json}) is taken, and an unreadable or contradictory location is refused as not free as well,
 * because the re-check fails closed.
 *
 * @since 0.1
 */
public interface PlanLocationPort {

    /**
     * @param planId the candidate plan id
     * @return whether the plan location resolves the identifier free
     */
    boolean isFree(String planId);

    /**
     * The port of a store without plans: every valid identifier is free.
     *
     * @return the port that answers free for every id
     */
    static PlanLocationPort free() {
        return planId -> true;
    }
}
