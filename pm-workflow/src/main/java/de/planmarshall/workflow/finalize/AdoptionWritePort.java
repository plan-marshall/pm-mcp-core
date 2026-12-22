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
 * The port onto the adoption's transaction of the merge path: when {@code finalize.adopt-pr} or
 * {@code merge.gate-entry} follows a pull request retargeted to another base, the observed base is written as the
 * plan's {@code base_branch}, a decision-log record names both bases and {@code main_sha} is re-stamped from the
 * observed base head, all in one transaction (Phase Workflows § Merge Path item 1; State Catalogue §
 * {@code finalize.adopt-pr}, § {@code finalize.merge-gate}).
 * <p>
 * {@link MergeGateEntry} decides the adoption and calls this port once per adoption; it writes no store itself. The
 * adapter owns the transaction: it opens the plan's transaction, writes
 * {@link DecisionLogPort.BaseRetarget#newBaseBranch()} as {@code base_branch} of the plan's {@code overrides.json},
 * re-stamps {@code main_sha} of the plan's status from {@link DecisionLogPort.BaseRetarget#mainSha()}, which
 * {@link MergeGateEntry} never hands over as {@code null}, runs the given decision-log append inside the same
 * transaction and commits. The caller wires the adapter; this repository declares only the port.
 * <p>
 * The port promises no rollback. The three writes share the fate of the plan scope's transaction: a failure before
 * its journal is durable leaves none of them, and one after it is completed by the transaction's recovery, so a
 * caller that saw the call fail must not assume the adoption undone. The adoption is safe to meet again: a re-entry
 * of the gate reads the plan's base, and when recovery completed the adoption it finds the pull request no longer
 * retargeted and neither calls this port nor appends the decision-log record again; when nothing was written it
 * adopts anew.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface AdoptionWritePort {

    /**
     * Runs the adoption's transaction for one retargeted base.
     *
     * @param retarget          the plan, the base it carried, the observed base to write as {@code base_branch} and
     *                          the base head to stamp as {@code main_sha}
     * @param decisionLogAppend the append of the decision-log record naming both bases, to be run inside the
     *                          transaction before it commits
     */
    void adopt(DecisionLogPort.BaseRetarget retarget, Runnable decisionLogAppend);
}
