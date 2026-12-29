/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.service;

/**
 * The one lock manager of the runtime (PM-IMPL-7). Locks are taken for one transaction at a time: a caller opens a
 * transaction, acquires the keys it needs in the total lock order, and closes the transaction, which releases them.
 * Implemented by {@code pm-runtime}.
 * <p>
 * Every lock that has a {@link de.planmarshall.core.store.LockKey} is acquired here. Four locks have none and are taken
 * by their owners: those of a chat record, a chat transcript and the git metadata baseline by their stores, and that of
 * the decoy manifest by the placement of the profile verification (Store Schemas § Lock-Free Snapshot Reads,
 * Transaction Locks &amp; Leases, <em>Lock Manager</em>). No lock is acquired inside the action a store runs under one
 * of the first three, and the fourth is refused where it is held, never waited for, so none of them can close a cycle.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface LockManager {

    /**
     * @return a new transaction that holds no lock yet; the caller closes it
     * @throws RuntimeException if the implementation fails; an implementation may fail with any runtime exception,
     *                          which callers treat as a fault of the store they were opening a transaction for
     */
    LockTransaction openTransaction();
}
