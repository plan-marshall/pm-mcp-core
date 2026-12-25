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

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ChangeLedger;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.JsonlStoreFile;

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

    /**
     * @param ledger the change ledger of the plan
     * @return its readable rows, in ledger order; an unreadable line is left out
     */
    static List<ChangeLedgerRecord> readable(ChangeLedger ledger) {
        var rows = new ArrayList<ChangeLedgerRecord>();
        for (var entry : ledger.read()) {
            if (entry instanceof JsonlStoreFile.Accepted<ChangeLedgerRecord>(_, var row)) {
                rows.add(row);
            }
        }
        return rows;
    }

    /** A row of the whole tree covers every scope; a module-scoped row covers the modules it names, never the tree. */
    private static boolean covers(ChangeLedgerRecord row, List<String> modules) {
        return row.modules().isEmpty() || !modules.isEmpty() && row.modules().containsAll(modules);
    }
}
