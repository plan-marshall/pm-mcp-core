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
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.FreshnessGate;
import de.planmarshall.core.build.GateJobs;
import de.planmarshall.core.store.ChangeLedger;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;
import de.planmarshall.core.store.JsonlStoreFile;

/**
 * How this package reads the rows of a gate from the change ledger, a build row or a baseline-red proof. The rows the
 * job runtime writes carry no job id, so the gate, the build system, the tree and the modules identify them.
 * <p>
 * Which rows decide is the rule of the gate itself, {@link FreshnessGate#coveringRows}: for each required module the
 * latest row that covers it, and for the whole tree the latest whole-tree row with the red runs of single modules after
 * it. Only then are their trees compared with the one of the run, so a later row of another or of an unmeasured tree
 * is not passed over for an older one that fits. A build row with {@code expect: red} is no row here either: no caller
 * needs it, and it would end a proof although that run was to fail.
 * <p>
 * The rows are the same as the gate's, the question is another one. The gate asks whether every part is covered, so a
 * green row beside a proof is fresh on the basis of the proof. {@link #allBaselineRed} asks whether the failure of a
 * step is the baseline's, so every part needs a proof of its own and a green row is none.
 *
 * @since 0.1
 */
@UtilityClass
class GateRows {

    /**
     * The rows that decide a gate for the tree of a run. A required set that is empty asks for the whole tree of every
     * build system named.
     *
     * @param rows            the readable rows of the ledger, in ledger order
     * @param gateKind        the gate; {@code null} has no row
     * @param worktreeSha     the working-tree hash of the run
     * @param requiredModules the required modules with their build systems
     * @param buildSystems    the project's build systems
     * @return the deciding rows of every required module or whole tree; empty when one of them has none, when one of
     *         the rows was recorded for another tree or for none, and when no build system is named
     */
    static Optional<List<FreshnessGate.CoveringRows>> latestRows(List<ChangeLedgerRecord> rows,
            @Nullable String gateKind, String worktreeSha, List<GateJobs.RequiredModule> requiredModules,
            Set<String> buildSystems) {
        Objects.requireNonNull(rows, "rows");
        Objects.requireNonNull(worktreeSha, "worktreeSha");
        if (gateKind == null || !ChangeLedgerRecord.isMeasuredDigest(worktreeSha)) {
            return Optional.empty();
        }
        var found = new ArrayList<FreshnessGate.CoveringRows>();
        for (var job : GateJobs.jobs(requiredModules, buildSystems)) {
            for (@Nullable String module : parts(job)) {
                var covering = FreshnessGate.coveringRows(rows, gateKind, job.buildSystem(), module);
                if (covering.isEmpty()
                        || !covering.get().all().stream().allMatch(row -> isOfTree(row, worktreeSha))) {
                    return Optional.empty();
                }
                found.add(covering.get());
            }
        }
        return found.isEmpty() ? Optional.empty() : Optional.of(List.copyOf(found));
    }

    private static Optional<List<FreshnessGate.CoveringRows>> latestRows(List<ChangeLedgerRecord> rows,
            @Nullable String gateKind, String worktreeSha, List<String> modules, String buildSystem) {
        var required = modules.stream().map(module -> new GateJobs.RequiredModule(module, buildSystem)).toList();
        return latestRows(rows, gateKind, worktreeSha, required, Set.of(buildSystem));
    }

    /**
     * Whether the recorded proofs explain a red run of the gate: the latest covering row of every required module, or
     * of the whole tree, is a {@code baseline_red} proof of the measured tree, and no red run after it is left open.
     *
     * @param rows        the readable rows of the ledger, in ledger order
     * @param gateKind    the gate; {@code null} has no proof
     * @param worktreeSha the working-tree hash of the run
     * @param modules     the modules of the run; empty for the whole tree
     * @param buildSystem the build system that ran the gate
     * @return whether the run is red through the baseline alone
     */
    static boolean allBaselineRed(List<ChangeLedgerRecord> rows, @Nullable String gateKind, String worktreeSha,
            List<String> modules, String buildSystem) {
        return latestRows(rows, gateKind, worktreeSha, modules, buildSystem)
                .filter(parts -> parts.stream().allMatch(part -> part.latest().kind() == Kind.BASELINE_RED
                        && part.later().stream().noneMatch(GateRows::isRed)))
                .isPresent();
    }

    /**
     * Whether the ledger holds the row of a job that did not succeed: for every module of the job, or for its whole
     * tree, the latest covering row is a build row of the measured tree with the job's own end. A proof is none,
     * although it carries the outcome {@code failed} as well.
     *
     * @param rows        the readable rows of the ledger, in ledger order
     * @param gateKind    the gate of the job
     * @param worktreeSha the working-tree hash of the job
     * @param modules     the modules of the job; empty for the whole tree
     * @param buildSystem the build system that ran the job
     * @param end         how the job ended
     * @return whether the job has its row
     */
    static boolean holdsRowOf(List<ChangeLedgerRecord> rows, String gateKind, String worktreeSha,
            List<String> modules, String buildSystem, Outcome end) {
        return latestRows(rows, gateKind, worktreeSha, modules, buildSystem)
                .filter(parts -> parts.stream().map(FreshnessGate.CoveringRows::latest)
                        .allMatch(row -> row.kind() == Kind.BUILD && row.outcome() == end))
                .isPresent();
    }

    private static Collection<@Nullable String> parts(GateJobs.Job job) {
        return job.modules().isEmpty() ? Collections.singletonList(null) : new TreeSet<>(job.modules());
    }

    private static boolean isOfTree(ChangeLedgerRecord row, String worktreeSha) {
        return row.worktreeShaVersion() == ChangeLedgerRecord.WORKTREE_SHA_VERSION
                && worktreeSha.equals(row.worktreeSha());
    }

    private static boolean isRed(ChangeLedgerRecord row) {
        return row.kind() == Kind.BUILD && row.outcome() != Outcome.SUCCEEDED;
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
}
