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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.RemediationClass;
import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ReferencesRecord.Derived;
import de.planmarshall.core.store.ReferencesRecord.Phase;
import de.planmarshall.core.store.ReferencesRecord.Provenance;
import de.planmarshall.core.store.ReferencesRecord.RealizedState;
import de.planmarshall.core.store.ReferencesRecord.UnplannedChange;

/**
 * The unplanned changes of an accepted task submit (PM-WF-11): each path of the task's Task Diff Record beyond the
 * declared intents, recorded with the task as its provenance; a modified read entry among them; never an extension of
 * the declared files; and the sibling overlap that is noted and never blocks.
 */
@EnableGeneratorController
@DisplayName("Unplanned changes")
@SuppressWarnings("java:S5778") // the lambdas name the refused call; hoisting its arguments hides the case
class UnplannedChangesTest {

    // The grammar of worktree_sha: a SHA-256 in hex.
    private static final String WORKTREE_SHA = "a".repeat(64);

    private Instant at;
    private String declared;
    private String readOnly;
    private String beyond;

    @BeforeEach
    void drawData() {
        at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        var name = Generators.letterStrings(3, 10).next();
        declared = "declared/" + name + ".java";
        readOnly = "read/" + name + ".java";
        beyond = "beyond/" + name + ".java";
    }

    private ReferencesRecord references(List<UnplannedChange> recorded) {
        return ReferencesRecord.builder().declaredFiles(List.of(declared))
                .derivedFiles(new Derived(List.of(declared), List.of(), List.of(readOnly)))
                .unplannedChanges(recorded).realizedFiles(List.of()).realizedRenames(List.of())
                .realizedState(RealizedState.notCaptured()).build();
    }

    private ChangeLedgerRecord row(String taskId, List<String> paths) {
        return ChangeLedgerRecord.taskDiff(taskId, "D1", paths, WORKTREE_SHA, null, at);
    }

    @Test
    @DisplayName("are the changed paths beyond the declared intents, a modified read entry among them, by task")
    void pathsBeyondTheDeclaredIntentsAreRecordedWithTheirTask() {
        var changes = UnplannedChanges.of(references(List.of()), row("TASK-001", List.of(readOnly, declared, beyond)),
                at);

        assertAll("The unplanned changes",
                () -> assertEquals(List.of(beyond, readOnly), changes.stream().map(UnplannedChange::path).toList(),
                        "The undeclared paths are recorded, sorted"),
                () -> assertTrue(changes.stream().allMatch(change -> change.provenance() == Provenance.TASK),
                        "The provenance of each is the task"),
                () -> assertTrue(changes.stream().allMatch(change -> "TASK-001".equals(change.taskId())),
                        "Each names the task of the row"),
                () -> assertNull(changes.getFirst().loopBackIteration(), "A task change names no loop-back round"),
                () -> assertEquals(Phase.PHASE_5_EXECUTE, changes.getFirst().phase(),
                        "The change is recorded in the execute phase"),
                () -> assertEquals(at, changes.getFirst().recordedAt(), "The change carries its instant"));
    }

    @Test
    @DisplayName("are recorded once per task, and again for another task that changes the same path")
    void recordedOncePerTask() {
        var first = UnplannedChanges.of(references(List.of()), row("TASK-001", List.of(beyond)), at);

        var repeated = UnplannedChanges.of(references(first), row("TASK-001", List.of(beyond)), at);
        var otherTask = UnplannedChanges.of(references(first), row("TASK-002", List.of(beyond)), at);

        assertAll("The repeated path",
                () -> assertTrue(repeated.isEmpty(), "A recorded path is not recorded again"),
                () -> assertEquals("TASK-002", otherTask.getFirst().taskId(),
                        "Another task's change of the path is recorded"));
    }

    private ChangeLedgerRecord fixRow(RemediationRound remediation, List<String> paths) {
        return ChangeLedgerRecord.builder().kind(ChangeLedgerRecord.Kind.COMMIT).worktreeSha(WORKTREE_SHA)
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).commitSha("c".repeat(40))
                .changedPaths(paths).changeOrigin(ChangeLedgerRecord.ChangeOrigin.REMEDIATION_FIX)
                .remediation(remediation).recordedAt(at).build();
    }

    @Test
    @DisplayName("of a remediation fix name its class and round, once per round, beside the task that changed the path")
    void changesOfAFixNameTheirRound() {
        var first = new RemediationRound(Generators.enumValues(RemediationClass.class).next(),
                Generators.integers(1, 5).next());
        var second = new RemediationRound(first.remediationClass(), first.round() + 1);
        var byTask = UnplannedChanges.of(references(List.of()), row("TASK-001", List.of(beyond)), at);

        var ofFix = UnplannedChanges.ofFix(references(byTask), fixRow(first, List.of(readOnly, declared, beyond)),
                Phase.PHASE_5_EXECUTE, at);
        var repeated = UnplannedChanges.ofFix(references(ofFix), fixRow(first, List.of(beyond)),
                Phase.PHASE_5_EXECUTE, at);
        var nextRound = UnplannedChanges.ofFix(references(ofFix), fixRow(second, List.of(beyond)),
                Phase.PHASE_6_FINALIZE, at);

        assertAll("The unplanned changes of a fix",
                () -> assertEquals(List.of(beyond, readOnly), ofFix.stream().map(UnplannedChange::path).toList(),
                        "The undeclared paths of the commit are named"),
                () -> assertTrue(ofFix.stream().allMatch(change -> first.equals(change.remediation())
                                && change.provenance() == Provenance.LOOP_BACK && change.taskId() == null),
                        "Each names the class and round of the fix"),
                () -> assertNull(byTask.getFirst().remediation(), "A task's change names the task as before"),
                () -> assertTrue(repeated.isEmpty(), "A path is recorded once per round"),
                () -> assertEquals(second, nextRound.getFirst().remediation(), "The next round is recorded again"),
                () -> assertEquals(Phase.PHASE_6_FINALIZE, nextRound.getFirst().phase(),
                        "The change carries the phase it was given"));
    }

    @Test
    @DisplayName("of a fix are refused for a row that names no remediation round")
    void aRowWithoutARoundIsNoFix() {
        var ofATask = row("TASK-001", List.of(beyond));
        var references = references(List.of());

        assertThrows(IllegalArgumentException.class,
                () -> UnplannedChanges.ofFix(references, ofATask, Phase.PHASE_5_EXECUTE, at),
                "A row without a round is no fix commit");
    }

    @Test
    @DisplayName("come from a task_diff row only")
    void onlyATaskDiffRow() {
        var change = ChangeLedgerRecord.builder().kind(ChangeLedgerRecord.Kind.JOB).worktreeSha(WORKTREE_SHA)
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).recordedAt(at).build();

        var references = references(List.of());

        assertThrows(IllegalArgumentException.class, () -> UnplannedChanges.of(references, change, at),
                "Another row kind attributes no task change");
    }

    @Test
    @DisplayName("that overlap a sibling plan's declared surface are noted for the landing, by path and sibling")
    void siblingOverlapIsNoted() {
        var changes = UnplannedChanges.of(references(List.of()), row("TASK-001", List.of(beyond, readOnly)), at);
        var siblings = Map.of("plan-b", List.of(beyond), "plan-a", List.of(beyond, declared),
                "plan-c", List.of(declared));

        var overlaps = UnplannedChanges.siblingOverlaps(changes, siblings);

        assertAll("The noted overlap",
                () -> assertEquals(Map.of(beyond, List.of("plan-a", "plan-b")), overlaps,
                        "The overlapping path names its sibling plans"),
                () -> assertTrue(UnplannedChanges.siblingOverlaps(changes, Map.of()).isEmpty(),
                        "A plan without siblings has no overlap"));
    }
}
