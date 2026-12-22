/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.TreeMap;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.store.ChangeAttribution.State;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.PlanTaskRecord.Profile;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.PlanTaskRecord.Step;
import de.planmarshall.core.store.PlanTaskRecord.StepStatus;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The attribution state derived from the {@code task_diff} rows (PM-IMPL-7): measured when every completed task has
 * its row, unavailable when one has none, with the per-task and per-deliverable counts absent, never zero, under an
 * unavailable deliverable; and the Task Diff Record itself, built by its factory and read back from the ledger.
 */
@EnableGeneratorController
@DisplayName("Change attribution")
@SuppressWarnings("java:S5778") // the lambdas name the refused call; hoisting its arguments hides the case
class ChangeAttributionTest {

    // The grammar of worktree_sha: a SHA-256 in hex.
    private static final String DIGEST = "a".repeat(64);

    @TempDir
    Path base;

    private Instant at;
    private String pathA;
    private String pathB;

    @BeforeEach
    void drawData() {
        at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        var name = Generators.letterStrings(3, 10).next();
        pathA = "a/" + name + ".java";
        pathB = "b/" + name + ".java";
    }

    // The task and deliverable ids follow the grammar of their records (TASK-NNN, D<n>).
    private static PlanTaskRecord task(String taskId, String deliverableId, Status status) {
        return PlanTaskRecord.builder()
                .taskId(taskId)
                .deliverableId(deliverableId)
                .title(Generators.letterStrings(5, 20).next())
                .profile(Profile.IMPLEMENTATION)
                .status(status)
                .dependsOn(List.of())
                .derivationDependsOn(List.of())
                .skills(List.of())
                .targetFiles(List.of())
                .steps(List.of(Step.builder().stepNumber(1).description(Generators.letterStrings(5, 20).next())
                        .status(StepStatus.PENDING).build()))
                .build();
    }

    private ChangeLedgerRecord row(String taskId, String deliverableId, List<String> paths) {
        return ChangeLedgerRecord.taskDiff(taskId, deliverableId, paths, DIGEST, null, at);
    }

    @Test
    @DisplayName("is measured when every completed task has its row; an empty diff counts zero, not absent")
    void measuredWithCounts() {
        var tasks = List.of(task("TASK-001", "D1", Status.COMPLETED), task("TASK-002", "D1", Status.COMPLETED),
                task("TASK-003", "D2", Status.COMPLETED), task("TASK-004", "D2", Status.PENDING));
        var rows = List.of(row("TASK-001", "D1", List.of(pathA, pathB)), row("TASK-002", "D1", List.of(pathA)),
                row("TASK-003", "D2", List.of()));

        var attribution = ChangeAttribution.derive(rows, tasks);

        assertAll("The measured attribution",
                () -> assertEquals(State.MEASURED, attribution.state(), "Every completed task has a row"),
                () -> assertEquals(Map.of("D1", State.MEASURED, "D2", State.MEASURED),
                        attribution.deliverableStates(), "Both deliverables are measured"),
                () -> assertEquals(OptionalInt.of(2), attribution.taskPathCount("TASK-001"),
                        "The first task changed two paths"),
                () -> assertEquals(OptionalInt.of(0), attribution.taskPathCount("TASK-003"),
                        "A measured empty diff counts zero"),
                () -> assertEquals(OptionalInt.of(2), attribution.deliverablePathCount("D1"),
                        "The deliverable counts distinct paths"),
                () -> assertEquals(OptionalInt.empty(), attribution.taskPathCount("TASK-004"),
                        "A task not completed has no count"));
    }

    @Test
    @DisplayName("is unavailable when a completed task has no row, and that deliverable's keys are absent, not zero")
    void unavailableWithAbsentKeys() {
        var tasks = List.of(task("TASK-001", "D1", Status.COMPLETED), task("TASK-002", "D1", Status.COMPLETED),
                task("TASK-003", "D2", Status.COMPLETED));
        var rows = List.of(row("TASK-001", "D1", List.of(pathA)), row("TASK-003", "D2", List.of(pathB)),
                ChangeLedgerRecord.builder().kind(Kind.CHANGE).worktreeSha(DIGEST)
                        .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).changedPaths(List.of(pathA))
                        .commitSha("b".repeat(40)).changeOrigin(ChangeLedgerRecord.ChangeOrigin.PLAN_CHANGE)
                        .recordedAt(at).build());

        var attribution = ChangeAttribution.derive(rows, tasks);

        assertAll("The unavailable attribution",
                () -> assertEquals(State.UNAVAILABLE, attribution.state(), "A completed task has no row"),
                () -> assertEquals(State.UNAVAILABLE, attribution.deliverableStates().get("D1"),
                        "The deliverable of that task is unavailable"),
                () -> assertFalse(attribution.taskPathCounts().containsKey("TASK-001"),
                        "The measured sibling's key is absent too"),
                () -> assertFalse(attribution.taskPathCounts().containsKey("TASK-002"),
                        "The unmeasured task's key is absent"),
                () -> assertNull(attribution.deliverablePathCounts().get("D1"),
                        "The deliverable's count is absent, not zero"),
                () -> assertEquals(OptionalInt.empty(), attribution.deliverablePathCount("D1"),
                        "The count of the deliverable reads empty"),
                () -> assertEquals(OptionalInt.of(1), attribution.deliverablePathCount("D2"),
                        "The other deliverable stays measured"));
    }

    @Test
    @DisplayName("is measured with no key for a plan without a completed task; a count needs a measured deliverable")
    void emptyPlanAndInvariant() {
        var attribution = ChangeAttribution.derive(List.of(), List.of(task("TASK-001", "D1", Status.PENDING)));
        var counts = new TreeMap<String, Integer>(Map.of("D1", 1));
        var states = new TreeMap<String, State>(Map.of("D1", State.UNAVAILABLE));

        assertAll("The edge cases",
                () -> assertEquals(State.MEASURED, attribution.state(), "Nothing completed leaves nothing unmeasured"),
                () -> assertTrue(attribution.deliverableStates().isEmpty(), "No deliverable has a completed task"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ChangeAttribution(State.UNAVAILABLE, states, new TreeMap<>(), counts),
                        "An unavailable deliverable carries no count"),
                () -> assertEquals(Optional.of(State.UNAVAILABLE), State.fromWireName("unavailable"),
                        "The wire name unavailable is read"),
                () -> assertEquals("measured", State.MEASURED.wireName(), "The wire name of measured is written"));
    }

    @Test
    @DisplayName("the Task Diff Record names task, deliverable and sorted-as-given paths, with a null commit_sha")
    void taskDiffRowFactory() {
        var row = row("TASK-001", "D1", List.of(pathA, pathB));

        assertAll("The task_diff row",
                () -> assertEquals(Kind.TASK_DIFF, row.kind(), "The row kind is task_diff"),
                () -> assertEquals("TASK-001", row.taskId(), "The row names its task"),
                () -> assertEquals("D1", row.deliverableId(), "The row names its deliverable"),
                () -> assertEquals(List.of(pathA, pathB), row.changedPaths(), "The row carries the changed paths"),
                () -> assertNull(row.commitSha(), "A task diff never names a commit"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> row("TASK-001", "D1", List.of(pathA, pathA)),
                        "A changed path is listed once per row"));
    }

    @Test
    @DisplayName("the ledger reads its task_diff rows back under the scope lock, for the derivation")
    void ledgerReadsTaskDiffs() throws Exception {
        var scope = JournalScope.plan(base, "project-" + CoreGenerators.lowerCaseWords(3, 10).next(),
                "plan-" + CoreGenerators.lowerCaseWords(3, 10).next());
        Files.createDirectories(scope.journalFile().getParent());
        var ledger = new ChangeLedger(scope);
        var locks = new RecordingLockManager();
        var taskDiff = row("TASK-001", "D1", List.of(pathA));
        for (var appended : List.of(taskDiff, ChangeLedgerRecord.builder().kind(Kind.JOB).worktreeSha(DIGEST)
                .worktreeShaVersion(1).recordedAt(at).build())) {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope,
                        AuditSinkDoubles.capturing(newCapture(CaptureType.ALL)), Clock.fixed(at, ZoneOffset.UTC));
                ledger.append(write, appended);
                write.commit();
            }
        }

        List<ChangeLedgerRecord> rows;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            rows = ledger.taskDiffs(transaction);
        }

        assertEquals(List.of(taskDiff), rows, "Only the task_diff row is read back");
    }
}
