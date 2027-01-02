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
 * The port through which the start's re-check asks where a candidate identifier is taken (State Catalogue § Starting
 * from the Clients, {@code start.create-scope} and {@code start-epic.create}; Phase Workflows § Plan Source Contracts,
 * No Reuse While Live, Archived, or Staged; Identifier Registry, {@code plan_id} and {@code epic_id}). It answers for
 * plans and epics, which share one project-wide namespace: a live, archived or deleted plan or epic and a waiting row
 * of an epic all reserve the identifier. What this repository can answer is built in {@code core.store.PlanLocation} and
 * {@code core.store.ProjectLocation}, not left to the assembly.
 * <p>
 * Only {@link Location#FREE} is free. A live, archived or deleted plan or epic (a tombstone,
 * {@code archive/<id>/deleted.json} or {@code epics/<id>/deleted.json}) is taken, and an unreadable or contradictory
 * location is refused as well, because the re-check fails closed. The port has no default: a start without an adapter
 * that reads the stores cannot be asked.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface PlanLocationPort {

    /** Where a plan or epic identifier was found. */
    enum Location {
        /** No plan or epic of the project has or had the id. */
        FREE("free"),
        /** A live plan has the id. */
        LIVE("live"),
        /** An archived plan has the id. */
        ARCHIVED("archived"),
        /** The cleanup deleted the plan of the id and left its tombstone. */
        DELETED("deleted"),
        /** The plan location cannot be read, or the id is found both live and archived. */
        UNREADABLE("unreadable"),
        /** A live epic has the id. */
        EPIC_LIVE("live"),
        /** An archived epic has the id. */
        EPIC_ARCHIVED("archived"),
        /** The cleanup deleted the epic of the id and left its tombstone. */
        EPIC_DELETED("deleted"),
        /** The epic place cannot be read. */
        EPIC_UNREADABLE("unreadable");

        private final String wireName;

        Location(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the location in the detail of a refusal */
        public String wireName() {
            return wireName;
        }

        /** @return whether the identifier names an epic */
        public boolean epic() {
            return this == EPIC_LIVE || this == EPIC_ARCHIVED || this == EPIC_DELETED || this == EPIC_UNREADABLE;
        }

        /** @return whether the location cannot be read */
        public boolean unreadable() {
            return this == UNREADABLE || this == EPIC_UNREADABLE;
        }
    }

    /**
     * @param identifier the candidate plan or epic identifier
     * @return where the project's stores hold the id; {@link Location#FREE} only when no plan and no epic holds it
     */
    Location locate(String identifier);
}
