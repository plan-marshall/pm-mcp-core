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

import java.time.Instant;

import de.planmarshall.core.store.EntryId;

/**
 * The engine port that ends the open queue tasks of a pending entry before the release of its project deletes the entry
 * (PM-MIG-5). The tasks of an entry belong to the workspace scope and name the entry as their entity; each is closed
 * {@code withdrawn}, so the worker that holds one can submit nothing for it any more. The engine implements the port
 * ({@code pm-workflow}, the task protocol), and the runtime calls it.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface EntryTaskEndPort {

    /**
     * Withdraws the open tasks of the entry; an entry without one ends nothing.
     *
     * @param entryId the pending entry
     * @param at      the instant of the end
     * @return the number of tasks the call closed
     */
    int endEntry(EntryId entryId, Instant at);
}
