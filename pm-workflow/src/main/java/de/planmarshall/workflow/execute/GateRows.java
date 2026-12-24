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

import java.util.List;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;

/**
 * The one rule by which this package reads the row of a gate from the change ledger, a build row or a baseline-red
 * proof. The rows the job runtime writes carry no job id, so the gate, the tree and the modules identify them.
 *
 * @since 0.1
 */
@UtilityClass
class GateRows {

    /**
     * The latest row of a gate, when it was recorded for the same measured tree and covers the modules of the run. An
     * older row never stands in for a latest one that does not match. A hash that was not measured equals no other.
     *
     * @param rows        the readable rows of the ledger, in ledger order
     * @param gateKind    the gate; {@code null} has no row
     * @param worktreeSha the working-tree hash of the run
     * @param modules     the modules of the run; empty for the whole tree
     * @return the row, or empty
     */
    static Optional<ChangeLedgerRecord> latestCovering(List<ChangeLedgerRecord> rows, @Nullable String gateKind,
            String worktreeSha, List<String> modules) {
        if (gateKind == null || !ChangeLedgerRecord.isMeasuredDigest(worktreeSha)) {
            return Optional.empty();
        }
        return rows.stream()
                .filter(row -> row.kind() == Kind.BUILD || row.kind() == Kind.BASELINE_RED)
                .filter(row -> gateKind.equals(row.gateKind()))
                .reduce((_, later) -> later)
                .filter(row -> worktreeSha.equals(row.worktreeSha()) && covers(row, modules));
    }

    /** A row of the whole tree covers every scope; a module-scoped row covers the modules it names, never the tree. */
    private static boolean covers(ChangeLedgerRecord row, List<String> modules) {
        return row.modules().isEmpty() || !modules.isEmpty() && row.modules().containsAll(modules);
    }
}
