/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import java.util.List;

/**
 * The port to the projects and epics that have an item switched on (PM-SKILL-6). The registry sees neither a project's
 * configuration nor an epic's selection. The port is asked while the kit's lock is held, so it reads without a lock.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface KitItemUsers {

    /**
     * @param itemId the id of a registered item
     * @return the projects and epics that have it switched on; empty if none does
     */
    List<KitItemUser> usersOf(String itemId);
}
