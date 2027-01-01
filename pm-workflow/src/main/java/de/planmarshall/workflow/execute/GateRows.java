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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.GateJobs;
import de.planmarshall.core.store.ChangeLedger;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.JsonlStoreFile;

/**
 * The one rule by which this package reads the row of a gate from the change ledger, a build row or a baseline-red
 * proof. The rows the job runtime writes carry no job id, so the gate, the build system, the tree and the modules
 * identify them. For each required module it reads the latest row of that gate and build system that covers the module
 * (a whole-tree row of that build system covers every module of it).
 *
 * @since 0.1
 */
@UtilityClass
class GateRows {

    /**
     * The latest row of a gate for a single build system, when it was recorded for the same measured tree and covers
     * the modules of the run. An older row never stands in for a latest one that does not match. A hash that was not
     * measured equals no other.
     *
     * @param rows        the readable rows of the ledger, in ledger order
     * @param gateKind    the gate; {@code null} has no row
     * @param worktreeSha the working-tree hash of the run
     * @param modules     the modules of the run; empty for the whole tree
     * @param buildSystem the build system that ran the gate
     * @return the row, or empty
     */
    static Optional<ChangeLedgerRecord> latestCovering(List<ChangeLedgerRecord> rows, @Nullable String gateKind,
            String worktreeSha, List<String> modules, String buildSystem) {
        var required = modules.stream()
                .map(module -> new GateJobs.RequiredModule(module, buildSystem))
                .toList();
        return latestRows(rows, gateKind, worktreeSha, required, Set.of(buildSystem))
                .filter(found -> found.size() == 1)
                .map(List::getFirst);
    }

    /**
     * For each required module the latest row of that gate and build system that covers it, with the modules of both
     * build systems read together. A required set that is empty asks for one whole-tree row of every build system
     * named. An absent row for any job answers empty.
     *
     * @param rows            the readable rows of the ledger, in ledger order
     * @param gateKind        the gate; {@code null} has no row
     * @param worktreeSha     the working-tree hash of the run
     * @param requiredModules the required modules with their build systems
     * @param buildSystems    the project's build systems
     * @return the latest covering row per required module, distinct in ledger order; empty when any job lacks one
     */
    static Optional<List<ChangeLedgerRecord>> latestRows(List<ChangeLedgerRecord> rows, @Nullable String gateKind,
            String worktreeSha, List<GateJobs.RequiredModule> requiredModules, Set<String> buildSystems) {
        Objects.requireNonNull(rows, "rows");
        Objects.requireNonNull(worktreeSha, "worktreeSha");
        Objects.requireNonNull(requiredModules, "requiredModules");
        Objects.requireNonNull(buildSystems, "buildSystems");
        if (gateKind == null || !ChangeLedgerRecord.isMeasuredDigest(worktreeSha)) {
            return Optional.empty();
        }
        var jobs = GateJobs.jobs(requiredModules, buildSystems);
        if (jobs.isEmpty()) {
            return Optional.empty();
        }
        var found = new LinkedHashSet<ChangeLedgerRecord>();
        for (var job : jobs) {
            if (job.modules().isEmpty()) {
                Optional<ChangeLedgerRecord> wholeTree = latestFor(rows, gateKind, worktreeSha, job.buildSystem(),
                        null);
                if (wholeTree.isEmpty()) {
                    return Optional.empty();
                }
                found.add(wholeTree.get());
            } else {
                for (var module : job.modules()) {
                    Optional<ChangeLedgerRecord> row = latestFor(rows, gateKind, worktreeSha, job.buildSystem(),
                            module);
                    if (row.isEmpty()) {
                        return Optional.empty();
                    }
                    found.add(row.get());
                }
            }
        }
        return Optional.of(List.copyOf(new ArrayList<>(found)));
    }

    /**
     * Whether every required module's latest row of the gate and build system is a {@code baseline_red} proof of the
     * measured tree.
     *
     * @param rows        the readable rows of the ledger, in ledger order
     * @param gateKind    the gate; {@code null} has no proof
     * @param worktreeSha the working-tree hash of the run
     * @param modules     the modules of the run; empty for the whole tree
     * @param buildSystem the build system that ran the gate
     * @return whether every latest covering row is a baseline-red proof
     */
    static boolean allBaselineRed(List<ChangeLedgerRecord> rows, @Nullable String gateKind, String worktreeSha,
            List<String> modules, String buildSystem) {
        var required = modules.stream()
                .map(module -> new GateJobs.RequiredModule(module, buildSystem))
                .toList();
        return latestRows(rows, gateKind, worktreeSha, required, Set.of(buildSystem))
                .map(found -> found.stream().allMatch(row -> row.kind() == Kind.BASELINE_RED))
                .orElse(false);
    }

    private static Optional<ChangeLedgerRecord> latestFor(List<ChangeLedgerRecord> rows, String gateKind,
            String worktreeSha, String buildSystem, @Nullable String module) {
        @Nullable ChangeLedgerRecord latest = null;
        for (var row : rows) {
            if (row.kind() != Kind.BUILD && row.kind() != Kind.BASELINE_RED) {
                continue;
            }
            if (!gateKind.equals(row.gateKind()) || !buildSystem.equals(row.buildSystem())
                    || !worktreeSha.equals(row.worktreeSha())) {
                continue;
            }
            if (coversModule(row, module)) {
                latest = row;
            }
        }
        return Optional.ofNullable(latest);
    }

    private static boolean coversModule(ChangeLedgerRecord row, @Nullable String module) {
        if (module == null) {
            return row.modules().isEmpty();
        }
        return row.modules().isEmpty() || row.modules().contains(module);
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
