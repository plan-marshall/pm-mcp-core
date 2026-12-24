/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.execute;

/**
 * The port through which the verdict of the verify sweep asks whether a red constituent is red only through failures
 * the base already shows (the baseline-red server rule). The proof itself, a comparison of the failure fingerprints
 * with a build of the merge base, is not built here; its adapter belongs to the assembly. Without a source, and when
 * the source proves nothing, the recorded {@code baseline_red} row of the change ledger is the fallback
 * ({@link VerifySweepVerdict}).
 *
 * @since 0.1
 */
@FunctionalInterface
public interface BaselineRedSource {

    /**
     * @param gateKind    the red verification step, as the ledger names gates
     * @param worktreeSha the working-tree hash the sweep ran against
     * @return what the proof says about the step's failures
     */
    Proof proof(String gateKind, String worktreeSha);

    /** What the proof says about the failures of a red step. */
    enum Proof {
        /** Every failure is present on the base: the step is charged to nobody. */
        BASELINE_ONLY,
        /** A failure is absent from the base: the step is charged to the plan. */
        PLAN_CAUSED,
        /** No proof could be made; the recorded {@code baseline_red} row decides. */
        NOT_PROVEN
    }
}
