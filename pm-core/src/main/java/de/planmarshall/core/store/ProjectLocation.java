/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.util.Objects;

import de.planmarshall.core.spi.PlanLocationPort;

/**
 * The start's location port over one project's stores: it answers where a candidate plan or epic identifier is taken,
 * through {@link PlanLocation}, which reads the project's machine store and the shared epic worktree's two ledger roots.
 * A plan or epic that does not exist is {@link Location#FREE}; a live, archived or deleted plan or epic answers its
 * location; an unreadable or contradictory place answers {@link Location#UNREADABLE} or
 * {@link Location#EPIC_UNREADABLE}, because the re-check fails closed.
 *
 * @since 0.1
 */
public final class ProjectLocation implements PlanLocationPort {

    private final PlanLocation plans;

    /**
     * @param store the project's machine store
     * @throws NullPointerException if the store is {@code null}
     */
    public ProjectLocation(ProjectStore store) {
        this.plans = new PlanLocation(Objects.requireNonNull(store, "store"));
    }

    @Override
    public Location locate(String identifier) {
        return switch (plans.locate(identifier)) {
            case PlanLocation.Absent _ -> Location.FREE;
            case PlanLocation.Live _ -> Location.LIVE;
            case PlanLocation.Archived _ -> Location.ARCHIVED;
            case PlanLocation.Deleted _ -> Location.DELETED;
            case PlanLocation.Unreadable _, PlanLocation.Fault _ -> Location.UNREADABLE;
            case PlanLocation.EpicLive _ -> Location.EPIC_LIVE;
            case PlanLocation.EpicArchived _ -> Location.EPIC_ARCHIVED;
            case PlanLocation.EpicDeleted _ -> Location.EPIC_DELETED;
            case PlanLocation.EpicUnreadable _ -> Location.EPIC_UNREADABLE;
        };
    }
}
