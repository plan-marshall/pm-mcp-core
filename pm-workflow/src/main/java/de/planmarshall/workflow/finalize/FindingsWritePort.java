/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

/**
 * The port onto {@code PLAN-CL-51}'s findings ledger for the merge path: when a merge dispatch refused
 * {@code checks_failed} and the red check carried only a non-blocking finding, the finding is made blocking
 * (Phase Workflows § Merge Path item 6; State Catalogue § {@code finalize.merge-refused}). The caller wires the ledger;
 * this plan declares only the write.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface FindingsWritePort {

    /**
     * Makes a finding blocking.
     *
     * @param findingId the finding made blocking
     */
    void markBlocking(String findingId);
}
