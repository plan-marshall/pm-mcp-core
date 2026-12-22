/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.envelope;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ReferencesRecord.Phase;
import de.planmarshall.core.store.ReferencesRecord.Provenance;
import de.planmarshall.core.store.ReferencesRecord.UnplannedChange;
import de.planmarshall.core.store.ReferencesStore;
import de.planmarshall.core.store.ScopeTransaction;

/**
 * Records the unplanned changes of an accepted task submit with their provenance (PM-WF-11): every path of the task's
 * Task Diff Record that the plan's {@code declared_files} do not name.
 * <p>
 * {@code declared_files} holds the write intents only, so a modified {@code (read)} entry is an unplanned change like
 * any other path beyond the declared intents. The provenance is the task of the {@code task_diff} row; the row itself
 * names the deliverable. An unplanned change is accepted and recorded, never refused and never reviewed, and it never
 * extends {@code declared_files}: the record is written through the references store with the declared files
 * unchanged. A path is recorded once per task.
 * <p>
 * The provenance of a loop-back round is not built here: the {@code commit} row of the change ledger carries no round
 * member yet.
 *
 * @since 0.1
 */
@UtilityClass
public class UnplannedChanges {

    /**
     * Derives the unplanned changes a Task Diff Record adds to a references record.
     *
     * @param references  the plan's references record
     * @param taskDiffRow the {@code task_diff} row of the accepted submit
     * @param recordedAt  when the changes are recorded
     * @return the new unplanned changes, sorted by path; empty when every changed path is declared or already recorded
     *         for the task
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the row is no {@code task_diff} row
     */
    public static List<UnplannedChange> of(ReferencesRecord references, ChangeLedgerRecord taskDiffRow,
            Instant recordedAt) {
        Objects.requireNonNull(references, "references");
        Objects.requireNonNull(taskDiffRow, "taskDiffRow");
        Objects.requireNonNull(recordedAt, "recordedAt");
        var taskId = taskDiffRow.taskId();
        if (taskDiffRow.kind() != ChangeLedgerRecord.Kind.TASK_DIFF || taskId == null) {
            throw new IllegalArgumentException("Unplanned changes are derived from a task_diff row");
        }
        var declared = new HashSet<>(references.declaredFiles());
        var recorded = new HashSet<String>();
        for (var change : references.unplannedChanges()) {
            if (change.provenance() == Provenance.TASK && taskId.equals(change.taskId())) {
                recorded.add(change.path());
            }
        }
        var added = new ArrayList<UnplannedChange>();
        for (var path : new TreeSet<>(taskDiffRow.changedPaths())) {
            if (!declared.contains(path) && !recorded.contains(path)) {
                added.add(UnplannedChange.builder().path(path).provenance(Provenance.TASK).taskId(taskId)
                        .phase(Phase.PHASE_5_EXECUTE).recordedAt(recordedAt).build());
            }
        }
        return List.copyOf(added);
    }

    /**
     * Stages the unplanned changes of a Task Diff Record in the accepting transaction of the submit. Nothing is staged
     * when the row adds no unplanned change. Nothing is staged either when the plan has no references record or the
     * store refuses the write; that does not block the submit, and the answer says so by being empty, so that a
     * record that could not be written is not taken for a task without unplanned changes.
     *
     * @param transaction the open transaction of the plan scope
     * @param store       the plan's references store
     * @param taskDiffRow the {@code task_diff} row of the accepted submit
     * @param recordedAt  when the changes are recorded
     * @return the unplanned changes that were staged, sorted by path; empty when they could not be recorded
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the row is no {@code task_diff} row or the transaction belongs to another
     *                                  scope
     */
    public static Optional<List<UnplannedChange>> stage(ScopeTransaction transaction, ReferencesStore store,
            ChangeLedgerRecord taskDiffRow, Instant recordedAt) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(store, "store");
        var current = store.snapshot();
        if (current.isEmpty()) {
            return Optional.empty();
        }
        var references = current.get();
        var added = of(references, taskDiffRow, recordedAt);
        if (added.isEmpty()) {
            return Optional.of(added);
        }
        var all = new ArrayList<>(references.unplannedChanges());
        all.addAll(added);
        var next = ReferencesRecord.builder()
                .declaredFiles(references.declaredFiles())
                .derivedFiles(references.derivedFiles())
                .unplannedChanges(all)
                .realizedFiles(references.realizedFiles())
                .realizedRenames(references.realizedRenames())
                .realizedState(references.realizedState())
                .capturedChanges(references.capturedChanges())
                .build();
        var written = store.write(transaction, next, ReferencesStore.GateState.AFTER_OUTLINE_GATE);
        return written instanceof ReferencesStore.Written ? Optional.of(added) : Optional.empty();
    }

    /**
     * Notes where an unplanned path of an epic plan overlaps the declared surface of a sibling plan, for the landing
     * record only; an overlap never blocks.
     *
     * @param unplannedChanges the plan's unplanned changes
     * @param siblingDeclared  the declared files of each sibling plan of the epic, by plan id
     * @return the overlapping paths with the sibling plans that declare them, both sorted; empty without an overlap
     * @throws NullPointerException if an argument is {@code null}
     */
    public static SortedMap<String, List<String>> siblingOverlaps(List<UnplannedChange> unplannedChanges,
            Map<String, List<String>> siblingDeclared) {
        Objects.requireNonNull(unplannedChanges, "unplannedChanges");
        Objects.requireNonNull(siblingDeclared, "siblingDeclared");
        var overlaps = new TreeMap<String, List<String>>();
        for (var change : unplannedChanges) {
            var siblings = new TreeSet<String>();
            siblingDeclared.forEach((planId, declared) -> {
                if (declared.contains(change.path())) {
                    siblings.add(planId);
                }
            });
            if (!siblings.isEmpty()) {
                overlaps.put(change.path(), List.copyOf(siblings));
            }
        }
        return Collections.unmodifiableSortedMap(overlaps);
    }
}
