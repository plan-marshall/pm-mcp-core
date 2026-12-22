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

import de.planmarshall.core.findings.TransmitOutcome;

/**
 * The port onto {@code PLAN-CL-51}'s transmission seam for the merge gate entry: it re-attempts the transmission of
 * every finding whose {@code transmit_outcome} is {@code not_sent}, {@code partial} or {@code sent_unresolved}, so
 * that the barrier never fails on a transmission a retry would repair (Phase Workflows § Merge Path item 1). The
 * caller wires the ledger; this plan declares only the re-attempt.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface TransmissionRetryPort {

    /**
     * Re-attempts the transmission of one finding.
     *
     * @param findingId     the finding whose transmission is re-attempted
     * @param transmitOutcome the outcome the finding currently carries
     */
    void retry(String findingId, TransmitOutcome transmitOutcome);
}
