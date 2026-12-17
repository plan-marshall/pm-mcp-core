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
 * re-check reads only the contract, so a started plan's identifier is decided against the location and not against a
 * second copy of the resolution rules.
 * <p>
 * A tombstone ({@code archive/<id>/deleted.json}) answers {@link State#DELETED}: the identifier stays taken. An
 * unreadable or contradictory location is refused as not free as well, because the re-check fails closed.
 *
 * @since 0.1
 */
public interface PlanLocationPort {

    /**
     * Where a plan id is located.
     *
     * @since 0.1
     */
    enum State {
        /** The plan is live under {@code plans/}. */
        LIVE,
        /** The plan is archived under {@code archive/}. */
        ARCHIVED,
        /** Only the tombstone remains: the identifier stays taken. */
        DELETED,
        /** Neither directory exists: the identifier is free. */
        ABSENT,
        /** The location cannot be read. */
        UNREADABLE,
        /** The plan is present under both directories. */
        FAULT
    }

    /**
     * @param planId the candidate plan id
     * @return where the id is located
     */
    State locate(String planId);

    /**
     * The port of a store without plans: every valid identifier is free.
     *
     * @return the port that answers {@link State#ABSENT} for every id
     */
    static PlanLocationPort free() {
        return planId -> State.ABSENT;
    }
}
