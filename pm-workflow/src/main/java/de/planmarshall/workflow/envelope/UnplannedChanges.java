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

import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;


import lombok.experimental.UtilityClass;

import de.cuioss.tools.logging.CuiLogger;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ReferencesRecord.Phase;
import de.planmarshall.core.store.ReferencesRecord.Provenance;
import de.planmarshall.core.store.ReferencesRecord.UnplannedChange;
import de.planmarshall.core.store.ReferencesStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.workflow.log.WorkflowLogMessages;

/**
 * Records the unplanned changes of an accepted task submit and of a remediation fix with their provenance (PM-WF-11):
 * every path of the task's Task Diff Record, or of the fix commit, that the plan's {@code declared_files} do not name.
 * <p>
 * {@code declared_files} holds the write intents only, so a modified {@code (read)} entry is an unplanned change like
 * any other path beyond the declared intents. The provenance is the task of the {@code task_diff} row; the row itself
 * names the deliverable. An unplanned change is accepted and recorded, never refused and never reviewed, and it never
 * extends {@code declared_files}: the record is written through the references store with the declared files
 * unchanged. A path is recorded once per task.
 * <p>
 * The commit of a remediation fix records its unplanned changes the same way, with the class and round its
 * {@code commit} row names as the provenance. A path is recorded once per round, beside the record of the task that
 * changed it.
 *
 * @since 0.1
 */
@UtilityClass
public class UnplannedChanges {

    private static final CuiLogger LOGGER = new CuiLogger(UnplannedChanges.class);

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
        return added(references, taskDiffRow.changedPaths(),
                change -> change.provenance() == Provenance.TASK && taskId.equals(change.taskId()),
                path -> UnplannedChange.builder().path(path).provenance(Provenance.TASK).taskId(taskId)
                        .phase(Phase.PHASE_5_EXECUTE).recordedAt(recordedAt).build());
    }

    /**
     * Derives the unplanned changes the commit of a remediation fix adds to a references record.
     *
     * @param references the plan's references record
     * @param commitRow  the {@code commit} row of the fix, which names its class and round
     * @param phase      the phase of the transition that records the commit
     * @param recordedAt when the changes are recorded
     * @return the new unplanned changes, sorted by path; empty when every changed path is declared or already recorded
     *         for the round
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the row is not the commit of a remediation fix
     */
    public static List<UnplannedChange> ofFix(ReferencesRecord references, ChangeLedgerRecord commitRow, Phase phase,
            Instant recordedAt) {
        Objects.requireNonNull(references, "references");
        Objects.requireNonNull(commitRow, "commitRow");
        Objects.requireNonNull(phase, "phase");
        Objects.requireNonNull(recordedAt, "recordedAt");
        var remediation = commitRow.remediation();
        if (remediation == null) {
            throw new IllegalArgumentException("The unplanned changes of a fix are derived from its commit row");
        }
        return added(references, commitRow.changedPaths(), change -> remediation.equals(change.remediation()),
                path -> UnplannedChange.builder().path(path).provenance(Provenance.LOOP_BACK).remediation(remediation)
                        .phase(phase).recordedAt(recordedAt).build());
    }

    private static List<UnplannedChange> added(ReferencesRecord references, List<String> changedPaths,
            Predicate<UnplannedChange> sameProvenance, Function<String, UnplannedChange> change) {
        var known = new HashSet<>(references.declaredFiles());
        references.unplannedChanges().stream().filter(sameProvenance).map(UnplannedChange::path).forEach(known::add);
        return new TreeSet<>(changedPaths).stream().filter(path -> !known.contains(path)).map(change).toList();
    }

    /**
     * Stages the unplanned changes of a Task Diff Record in the accepting transaction of the submit. Nothing is staged
     * when the row adds no unplanned change. Nothing is staged either when the plan has no readable references record or
     * the store refuses the write; that does not block the submit, and the answer says so by being empty, so that a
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
        return stage(transaction, store, references -> of(references, taskDiffRow, recordedAt));
    }

    /**
     * Stages the unplanned changes of the fix commits a transition records, in the transaction of that transition. As
     * for a task, nothing is staged and the answer is empty when the plan has no readable references record or the store
     * refuses the write, which does not hold the commit up.
     *
     * @param transaction the open transaction of the plan scope
     * @param store       the plan's references store
     * @param rows        the rows the transition writes; every one that is not the commit of a remediation fix is left
     *                    out
     * @param phase       the phase of the transition
     * @param recordedAt  when the changes are recorded
     * @return the unplanned changes that were staged, in the order of the rows; empty when they could not be recorded
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the transaction belongs to another scope
     */
    public static Optional<List<UnplannedChange>> stageFixes(ScopeTransaction transaction, ReferencesStore store,
            List<ChangeLedgerRecord> rows, Phase phase, Instant recordedAt) {
        var fixes = Objects.requireNonNull(rows, "rows").stream().filter(row -> row.remediation() != null).toList();
        return stage(transaction, store, references -> {
            // a path two commits of one round changed is recorded once, so the later row does not add it again
            var added = new LinkedHashSet<UnplannedChange>();
            fixes.forEach(row -> added.addAll(ofFix(references, row, phase, recordedAt)));
            return List.copyOf(added);
        });
    }

    private static Optional<List<UnplannedChange>> stage(ScopeTransaction transaction, ReferencesStore store,
            Function<ReferencesRecord, List<UnplannedChange>> changes) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(store, "store");
        var current = readable(store);
        if (current.isEmpty()) {
            return Optional.empty();
        }
        var references = current.get();
        var added = changes.apply(references);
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
        var written = store.write(transaction, next);
        return written instanceof ReferencesStore.Written ? Optional.of(added) : Optional.empty();
    }

    /**
     * The references record; empty when the plan has none, or when it cannot be read, which is logged and holds up no
     * transition.
     */
    private static Optional<ReferencesRecord> readable(ReferencesStore store) {
        try {
            return store.snapshot();
        } catch (StoreRefusal | UncheckedIOException e) {
            LOGGER.warn(e, WorkflowLogMessages.WARN.UNPLANNED_CHANGES_UNRECORDED, e.getMessage());
            return Optional.empty();
        }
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
