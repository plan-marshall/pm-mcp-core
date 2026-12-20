/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

/**
 * The outcome of deleting one cleanup item's payload, before the deletion engine records its journal event and audit
 * record.
 *
 * @since 0.1
 */
sealed interface DeletionResult permits DeletionResult.Deleted, DeletionResult.NoLongerDue, DeletionResult.Failed {

    /**
     * The item was deleted.
     *
     * @param sizeBytes the size removed, in bytes
     * @since 0.1
     */
    record Deleted(long sizeBytes) implements DeletionResult {
    }

    /**
     * The item was no longer due when its turn came.
     *
     * @since 0.1
     */
    record NoLongerDue() implements DeletionResult {
    }

    /**
     * The deletion failed.
     *
     * @param reason the wire name of the reason
     * @since 0.1
     */
    record Failed(String reason) implements DeletionResult {
    }
}
