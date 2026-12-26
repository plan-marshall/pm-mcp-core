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
 * The port through which the start's re-check asks where a candidate plan id is taken (State Catalogue § Starting from
 * the Clients, {@code start.create-scope}; Phase Workflows § Plan Source Contracts, No Reuse While Live, Archived, or
 * Staged). The production adapter wraps {@code core.store.PlanLocation} over the project's stores and answers what it
 * found, so that a refused start names the cause; the re-check never guesses a location of its own.
 * <p>
 * Only {@link Location#FREE} is free. A live, archived or deleted plan (a tombstone, {@code archive/<id>/deleted.json})
 * is taken, and an unreadable or contradictory location is refused as well, because the re-check fails closed. The port
 * has no default: a start without an adapter that reads the stores cannot be asked.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface PlanLocationPort {

    /** Where a plan id was found. */
    enum Location {
        /** No plan of the project has or had the id. */
        FREE("free"),
        /** A live plan has the id. */
        LIVE("live"),
        /** An archived plan has the id. */
        ARCHIVED("archived"),
        /** The cleanup deleted the plan of the id and left its tombstone. */
        DELETED("deleted"),
        /** The location cannot be read, or the id is found both live and archived. */
        UNREADABLE("unreadable");

        private final String wireName;

        Location(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the location in the detail of a refusal */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * @param planId the candidate plan id
     * @return where the project's stores hold the id; {@link Location#FREE} only when no store does
     */
    Location locate(String planId);
}
