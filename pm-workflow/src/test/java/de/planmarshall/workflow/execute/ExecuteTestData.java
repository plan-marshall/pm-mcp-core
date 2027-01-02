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

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;


import lombok.experimental.UtilityClass;

import de.cuioss.test.generator.Generators;
import de.planmarshall.core.store.ChangeLedger;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Baseline;
import de.planmarshall.core.store.JsonlStoreFile;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/** The generated values the tests of the execute phase share. */
@UtilityClass
class ExecuteTestData {

    static String text() {
        return Generators.letterStrings(4, 12).next();
    }

    /** A working-tree hash: sixty-four lower-case hexadecimal digits. */
    static String worktreeSha() {
        return Generators.strings("0123456789abcdef", 64, 64).next();
    }

    static String commit() {
        return WorkflowGenerators.commitShas().next();
    }

    /** Distinct commit ids, oldest first. */
    static List<String> commits(int count) {
        var commits = new ArrayList<String>();
        while (commits.size() < count) {
            var next = commit();
            if (!commits.contains(next)) {
                commits.add(next);
            }
        }
        return List.copyOf(commits);
    }

    /** The id of a build job: the prefix {@code b-} and sixteen hexadecimal digits. */
    static String buildJobId() {
        return "b-" + Generators.strings("0123456789abcdef", 16, 16).next();
    }

    /** The readable rows of a change ledger, in ledger order. */
    static List<ChangeLedgerRecord> rows(ChangeLedger ledger) {
        var rows = new ArrayList<ChangeLedgerRecord>();
        for (var entry : ledger.read()) {
            if (entry instanceof JsonlStoreFile.Accepted<ChangeLedgerRecord>(_, var row)) {
                rows.add(row);
            }
        }
        return List.copyOf(rows);
    }

    /** A baseline-red proof of a gate for a tree, with generated commits and digests. */
    static ChangeLedgerRecord baselineRow(String gate, String worktreeSha, Instant at) {
        var digest = worktreeSha();
        return ChangeLedgerRecord.builder().kind(ChangeLedgerRecord.Kind.BASELINE_RED).worktreeSha(worktreeSha)
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).gateKind(gate).buildSystem("maven")
                .baseline(Baseline.builder().gateKind(gate).mergeBase(commit()).baseCommit(commit())
                        .proofSource(Baseline.ProofSource.LOCAL_MERGE_BASE_BUILD).diagnosticsDigest(digest)
                        .fingerprints(List.of(digest)).build())
                .recordedAt(at).build();
    }

    /** A build row of a tree git could not hash, which the record names {@code unavailable}. */
    static ChangeLedgerRecord unmeasured(ChangeLedgerRecord row) {
        return row.toBuilder().worktreeSha("unavailable")
                .worktreeShaFailure(ChangeLedgerRecord.WorktreeShaFailure.builder().command(List.of("git", "status"))
                        .failure(ChangeLedgerRecord.WorktreeShaFailure.FailureKind.EXIT_CODE).exitCode(128).build())
                .build();
    }

    static String path() {
        return WorkflowGenerators.repoPaths().next();
    }

    static String absolutePath() {
        return "/" + text() + "/.marshall/local/worktrees/" + text();
    }
}
