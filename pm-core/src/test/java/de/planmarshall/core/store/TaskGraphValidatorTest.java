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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.OutlineRecord.AffectedFile;
import de.planmarshall.core.store.OutlineRecord.ChangeType;
import de.planmarshall.core.store.OutlineRecord.Deliverable;
import de.planmarshall.core.store.OutlineRecord.ExecutionMode;
import de.planmarshall.core.store.OutlineRecord.FileIntent;
import de.planmarshall.core.store.OutlineRecord.Profile;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The plan-task graph check ({@link TaskGraphValidator}) and the guarded task writer ({@link PlanTaskWriter}): the
 * Kahn order with ties broken by task id, every cycle refused as a value naming its path, an unresolved dependency,
 * a dependency on a {@code removed} or {@code infeasible} task, the deliverable-level refusals {@link OutlineRecord}
 * already holds, and an amendment through the writer that is refused without writing anything.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
@DisplayName("Task graph validator and writer")
class TaskGraphValidatorTest {

    @TempDir
    Path base;

    private RecordingLockManager locks;
    private AuditSink audit;
    private JournalScope scope;
    private Clock clock;

    @BeforeEach
    void setUp() throws IOException {
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
        clock = Clock.fixed(Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()),
                ZoneOffset.UTC);
        scope = JournalScope.plan(base, "project-" + CoreGenerators.lowerCaseWords(2, 10).next(),
                "plan-" + CoreGenerators.lowerCaseWords(2, 10).next());
        Files.createDirectories(scope.journalFile().getParent());
        Files.createDirectories(scope.resolve(PlanTaskWriter.TASKS_DIRECTORY));
    }

    private static PlanTaskRecord task(String id, String deliverable, PlanTaskRecord.Status status,
            List<String> dependsOn) {
        var builder = PlanTaskRecord.builder()
                .taskId(id)
                .deliverableId(deliverable)
                .title(Generators.letterStrings(5, 20).next())
                .profile(PlanTaskRecord.Profile.IMPLEMENTATION)
                .status(status)
                .dependsOn(dependsOn)
                .derivationDependsOn(dependsOn)
                .skills(List.of("skill://pm/core/SKILL.md"))
                .targetFiles(List.of("module/" + Generators.letterStrings(4, 10).next() + ".java"))
                .verification(covered())
                .steps(List.of(PlanTaskRecord.Step.builder().stepNumber(1)
                        .description(Generators.letterStrings(5, 20).next())
                        .status(PlanTaskRecord.StepStatus.PENDING).build()));
        var recordedAt = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        if (status == PlanTaskRecord.Status.REMOVED) {
            builder.disposition(PlanTaskRecord.Disposition.builder().by(PlanTaskRecord.DispositionBy.OUTLINE_GATE)
                    .reason(Generators.letterStrings(5, 20).next()).recordedAt(recordedAt).build());
        } else if (status == PlanTaskRecord.Status.INFEASIBLE) {
            builder.disposition(PlanTaskRecord.Disposition.builder().by(PlanTaskRecord.DispositionBy.WORKER)
                    .reason(Generators.letterStrings(5, 20).next()).evidence(Generators.letterStrings(5, 20).next())
                    .recordedAt(recordedAt).build());
        }
        return builder.build();
    }

    private static PlanTaskRecord.Verification covered() {
        return PlanTaskRecord.Verification.builder().commands(List.of(Generators.letterStrings(5, 20).next()))
                .criteria(List.of(Generators.letterStrings(5, 20).next())).manual(false).build();
    }

    private static PlanTaskRecord pending(String id, String deliverable, List<String> dependsOn) {
        return task(id, deliverable, PlanTaskRecord.Status.PENDING, dependsOn);
    }

    private static List<String> ids(TaskGraphValidator.Result result) {
        var accepted = assertInstanceOf(TaskGraphValidator.Accepted.class, result,
                "The graph should be accepted");
        return accepted.order().stream().map(PlanTaskRecord::taskId).toList();
    }

    private static TaskGraphValidator.Refused refused(TaskGraphValidator.Result result) {
        return assertInstanceOf(TaskGraphValidator.Refused.class, result, "The graph should be refused");
    }

    private static Deliverable deliverable(int number, List<Integer> depends, List<AffectedFile> files) {
        return Deliverable.builder()
                .number(number)
                .title(Generators.letterStrings(5, 20).next())
                .intentGloss(Generators.letterStrings(5, 20).next())
                .changeType(ChangeType.FEATURE)
                .executionMode(ExecutionMode.AUTOMATED)
                .domain("pm-dev-java")
                .module("pm-core")
                .depends(depends)
                .profiles(List.of(Profile.IMPLEMENTATION))
                .affectedFiles(files)
                .changePerFile(Generators.letterStrings(5, 20).next())
                .verification(List.of(new OutlineRecord.Verification("mvn verify",
                        Generators.letterStrings(5, 20).next())))
                .satisfies(List.of("AC-1"))
                .build();
    }

    @Nested
    @DisplayName("the accepted order")
    class AcceptedOrder {

        @Test
        @DisplayName("returns Kahn's order and breaks ties by task id")
        void kahnOrderWithTieBreak() {
            var first = pending("TASK-001", "D1", List.of());
            var second = pending("TASK-002", "D1", List.of());
            var third = pending("TASK-003", "D1", List.of("TASK-001"));
            var fourth = pending("TASK-004", "D2", List.of("TASK-002", "TASK-003"));

            var ordered = ids(TaskGraphValidator.validate(List.of(fourth, third, second, first)));

            assertEquals(List.of("TASK-001", "TASK-002", "TASK-003", "TASK-004"), ordered,
                    "The dependency order should break ties by task id");
        }

        @Test
        @DisplayName("accepts a dependency on a completed task with a pending dependent")
        void completedDependencyAccepted() {
            var completed = task("TASK-001", "D1", PlanTaskRecord.Status.COMPLETED, List.of());
            var dependent = pending("TASK-002", "D1", List.of("TASK-001"));

            var ordered = ids(TaskGraphValidator.validate(List.of(dependent, completed)));

            assertEquals(List.of("TASK-001", "TASK-002"), ordered,
                    "A completed dependency should be accepted");
        }

        @Test
        @DisplayName("ignores the historical dependencies of terminal tasks")
        void terminalDependenciesAreIgnored() {
            var removed = task("TASK-001", "D1", PlanTaskRecord.Status.REMOVED, List.of());
            var removedDependent = task("TASK-002", "D1", PlanTaskRecord.Status.REMOVED, List.of("TASK-001"));
            var completed = task("TASK-003", "D1", PlanTaskRecord.Status.COMPLETED, List.of("TASK-002"));
            var infeasible = task("TASK-004", "D1", PlanTaskRecord.Status.INFEASIBLE, List.of("TASK-001"));
            var pending = pending("TASK-005", "D2", List.of("TASK-003"));

            var ordered = ids(TaskGraphValidator.validate(
                    List.of(pending, infeasible, completed, removedDependent, removed)));

            assertEquals(List.of("TASK-001", "TASK-002", "TASK-003", "TASK-004", "TASK-005"), ordered,
                    "A terminal task's historical dependencies are ignored");
        }
    }

    @Nested
    @DisplayName("the refusals are values")
    class Refusals {

        @Test
        @DisplayName("refuses a two-task cycle naming the path")
        void twoTaskCycle() {
            var a = pending("TASK-001", "D1", List.of("TASK-002"));
            var b = pending("TASK-002", "D1", List.of("TASK-001"));

            var refused = refused(TaskGraphValidator.validate(List.of(a, b)));

            assertAll(
                    () -> assertEquals(TaskGraphValidator.TASK_DEPENDENCY_CYCLE, refused.detail(),
                            "A cycle carries the cycle detail"),
                    () -> assertEquals(List.of("TASK-001", "TASK-002", "TASK-001"), refused.tasks(),
                            "The cycle path starts and ends at the first task"),
                    () -> assertTrue(refused.message().contains("TASK-001 -> TASK-002 -> TASK-001"),
                            "The refusal message names the path"));
        }

        @Test
        @DisplayName("refuses a three-task cycle and a self-dependency")
        void threeTaskAndSelfCycle() {
            var a = pending("TASK-001", "D1", List.of("TASK-002"));
            var b = pending("TASK-002", "D1", List.of("TASK-003"));
            var c = pending("TASK-003", "D1", List.of("TASK-001"));
            var self = pending("TASK-009", "D2", List.of("TASK-009"));

            var three = refused(TaskGraphValidator.validate(List.of(a, b, c)));
            var one = refused(TaskGraphValidator.validate(List.of(self)));

            assertAll(
                    () -> assertEquals(List.of("TASK-001", "TASK-002", "TASK-003", "TASK-001"), three.tasks(),
                            "The three-task cycle is named along its path"),
                    () -> assertEquals(List.of("TASK-009", "TASK-009"), one.tasks(),
                            "A self-dependency is a cycle of one task"),
                    () -> assertEquals(TaskGraphValidator.TASK_DEPENDENCY_CYCLE, one.detail(),
                            "A self-dependency carries the cycle detail"));
        }

        @Test
        @DisplayName("refuses a dependency naming a task the plan does not hold")
        void unknownDependency() {
            var dangling = pending("TASK-001", "D1", List.of("TASK-404"));

            var refused = refused(TaskGraphValidator.validate(List.of(dangling)));

            assertAll(
                    () -> assertEquals(TaskGraphValidator.TASK_DEPENDENCY_UNRESOLVED, refused.detail(),
                            "The unknown dependency carries the unresolved detail"),
                    () -> assertEquals(List.of("TASK-001", "TASK-404"), refused.tasks(),
                            "The refusal names the dependent and the unknown task"),
                    () -> assertTrue(refused.message().contains("TASK-404"),
                            "The refusal message names the unknown task"));
        }

        @Test
        @DisplayName("refuses a cycle through a terminal task across every edge")
        void terminalCycleRefused() {
            var completed = task("TASK-001", "D1", PlanTaskRecord.Status.COMPLETED, List.of("TASK-002"));
            var pending = pending("TASK-002", "D1", List.of("TASK-001"));

            var refused = refused(TaskGraphValidator.validate(List.of(completed, pending)));

            assertAll("The terminal cycle",
                    () -> assertEquals(TaskGraphValidator.TASK_DEPENDENCY_CYCLE, refused.detail(),
                            "The cycle through the completed task is refused"),
                    () -> assertEquals(List.of("TASK-001", "TASK-002", "TASK-001"), refused.tasks(),
                            "The cycle path names the terminal task"));
        }

        @Test
        @DisplayName("refuses an unknown dependency of a terminal task")
        void terminalUnknownDependencyRefused() {
            var dangling = task("TASK-001", "D1", PlanTaskRecord.Status.REMOVED, List.of("TASK-404"));

            var refused = refused(TaskGraphValidator.validate(List.of(dangling)));

            assertAll("The terminal unknown dependency",
                    () -> assertEquals(TaskGraphValidator.TASK_DEPENDENCY_UNRESOLVED, refused.detail(),
                            "The unknown dependency carries the unresolved detail"),
                    () -> assertEquals(List.of("TASK-001", "TASK-404"), refused.tasks(),
                            "The refusal names the terminal task and the unknown task"));
        }

        @Test
        @DisplayName("refuses a dependency on a removed and on an infeasible task")
        void removedAndInfeasibleDependencies() {
            var removed = task("TASK-001", "D1", PlanTaskRecord.Status.REMOVED, List.of());
            var infeasible = task("TASK-002", "D1", PlanTaskRecord.Status.INFEASIBLE, List.of());
            var onRemoved = pending("TASK-003", "D1", List.of("TASK-001"));
            var onInfeasible = pending("TASK-004", "D1", List.of("TASK-002"));

            var removedRefusal = refused(TaskGraphValidator.validate(List.of(removed, onRemoved)));
            var infeasibleRefusal = refused(TaskGraphValidator.validate(List.of(infeasible, onInfeasible)));

            assertAll(
                    () -> assertEquals(TaskGraphValidator.TASK_DEPENDENCY_UNRESOLVED, removedRefusal.detail(),
                            "A removed dependency is unresolved"),
                    () -> assertEquals(List.of("TASK-003", "TASK-001"), removedRefusal.tasks(),
                            "The refusal names the dependent and the removed task"),
                    () -> assertTrue(removedRefusal.message().contains("removed"),
                            "The refusal names the removed status"),
                    () -> assertEquals(TaskGraphValidator.TASK_DEPENDENCY_UNRESOLVED, infeasibleRefusal.detail(),
                            "An infeasible dependency is unresolved"),
                    () -> assertEquals(List.of("TASK-004", "TASK-002"), infeasibleRefusal.tasks(),
                            "The refusal names the dependent and the infeasible task"),
                    () -> assertTrue(infeasibleRefusal.message().contains("infeasible"),
                            "The refusal names the infeasible status"));
        }

        @Test
        @DisplayName("reports the deliverable-level OutlineRecord refusals as held")
        void outlineRecordRefusalsAreHeld() {
            var file = List.of(new AffectedFile("module/a.java", FileIntent.WRITE_REPLACE, null));

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new OutlineRecord("A summary long enough for the outline rule", null,
                                    List.of(deliverable(1, List.of(1), file))),
                            "OutlineRecord refuses a self dependency"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new OutlineRecord("A summary long enough for the outline rule", null,
                                    List.of(deliverable(1, List.of(2), file))),
                            "OutlineRecord refuses an unknown dependency"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new OutlineRecord("A summary long enough for the outline rule", null,
                                    List.of(deliverable(1, List.of(), file), deliverable(1, List.of(), file))),
                            "OutlineRecord refuses a duplicate deliverable"));
        }
    }

    @Nested
    @DisplayName("the guarded writer")
    class Writer {

        private TaskGraphValidator.Result runAmendment(List<PlanTaskRecord> existing, PlanTaskRecord amended) {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                var result = PlanTaskWriter.amend(write, existing, amended);
                commitUnlessEmpty(write);
                return result;
            }
        }

        private void commitUnlessEmpty(ScopeTransaction write) {
            try {
                write.commit();
            } catch (IllegalStateException noTargets) {
                if (!noTargets.getMessage().contains("has no target")) {
                    throw noTargets;
                }
            }
        }

        private Path fileOf(String taskId) {
            return scope.resolve(PlanTaskWriter.storePath(taskId));
        }

        @Test
        @DisplayName("refuses an amendment closing a cycle and writes no file")
        void amendmentClosingCycleRefused() {
            var a = pending("TASK-001", "D1", List.of());
            var b = pending("TASK-002", "D1", List.of("TASK-001"));
            var closing = b.withEnvelopeId(null);
            var cyclic = PlanTaskRecord.builder()
                    .taskId(closing.taskId()).deliverableId(closing.deliverableId()).title(closing.title())
                    .profile(closing.profile()).status(closing.status()).dependsOn(List.of("TASK-002"))
                    .derivationDependsOn(List.of("TASK-002"))
                    .skills(closing.skills()).targetFiles(closing.targetFiles())
                    .verification(closing.verification()).steps(closing.steps()).build();

            var result = runAmendment(List.of(a, b), cyclic);

            assertAll(
                    () -> assertEquals(TaskGraphValidator.TASK_DEPENDENCY_CYCLE, refused(result).detail(),
                            "The cyclic amendment is refused as a value"),
                    () -> assertFalse(Files.exists(fileOf("TASK-002")),
                            "No task file is written on a refusal"));
        }

        @Test
        @DisplayName("refuses an amended implementing task with no criterion and writes no file")
        void amendmentWithoutCriterionRefused() {
            var a = pending("TASK-001", "D1", List.of());
            var uncovered = PlanTaskRecord.builder()
                    .taskId(a.taskId()).deliverableId(a.deliverableId()).title(a.title())
                    .profile(PlanTaskRecord.Profile.IMPLEMENTATION).status(a.status()).dependsOn(List.of())
                    .derivationDependsOn(List.of()).skills(a.skills()).targetFiles(a.targetFiles())
                    .verification(PlanTaskRecord.Verification.builder().commands(List.of("mvn verify"))
                            .criteria(List.of()).manual(false).build())
                    .steps(a.steps()).build();

            var result = runAmendment(List.of(a), uncovered);

            assertAll(
                    () -> assertEquals(PlanTaskRecord.VERIFICATION_CRITERION_MISSING, refused(result).detail(),
                            "The amendment with no criterion is refused"),
                    () -> assertEquals(List.of("TASK-001"), refused(result).tasks(),
                            "The refusal names the amended task"),
                    () -> assertFalse(Files.exists(fileOf("TASK-001")),
                            "No task file is written on a refusal"));
        }

        @Test
        @DisplayName("accepts the removal of a stored implementing task that carries no criterion")
        void removalWithoutCriterionAccepted() {
            var a = pending("TASK-001", "D1", List.of());
            var removed = PlanTaskRecord.builder()
                    .taskId(a.taskId()).deliverableId(a.deliverableId()).title(a.title())
                    .profile(PlanTaskRecord.Profile.IMPLEMENTATION).status(PlanTaskRecord.Status.REMOVED)
                    .dependsOn(List.of()).derivationDependsOn(List.of()).skills(a.skills())
                    .targetFiles(a.targetFiles())
                    .verification(PlanTaskRecord.Verification.builder().commands(List.of("mvn verify"))
                            .criteria(List.of()).manual(false).build())
                    .steps(a.steps())
                    .disposition(PlanTaskRecord.Disposition.builder().by(PlanTaskRecord.DispositionBy.OUTLINE_GATE)
                            .reason(Generators.letterStrings(5, 20).next()).recordedAt(Instant.EPOCH).build())
                    .build();

            var result = runAmendment(List.of(a), removed);

            assertAll(
                    () -> assertInstanceOf(TaskGraphValidator.Accepted.class, result,
                            "The removal needs no criterion"),
                    () -> assertTrue(Files.exists(fileOf("TASK-001")), "The removed task is written"));
        }

        @Test
        @DisplayName("accepts an amendment keeping the graph acyclic")
        void amendmentKeepingAcyclicAccepted() {
            var a = pending("TASK-001", "D1", List.of());
            var b = pending("TASK-002", "D1", List.of("TASK-001"));
            var amended = PlanTaskRecord.builder()
                    .taskId("TASK-002").deliverableId("D1").title(Generators.letterStrings(5, 20).next())
                    .profile(PlanTaskRecord.Profile.MODULE_TESTING).status(PlanTaskRecord.Status.PENDING)
                    .dependsOn(List.of("TASK-001")).derivationDependsOn(List.of("TASK-001"))
                    .skills(List.of("skill://pm/core/SKILL.md"))
                    .targetFiles(List.of("module/" + Generators.letterStrings(4, 10).next() + ".java"))
                    .verification(covered())
                    .steps(List.of(PlanTaskRecord.Step.builder().stepNumber(1)
                            .description(Generators.letterStrings(5, 20).next())
                            .status(PlanTaskRecord.StepStatus.PENDING).build()))
                    .build();

            var result = runAmendment(List.of(a, b), amended);

            assertAll(
                    () -> assertEquals(List.of("TASK-001", "TASK-002"), ids(result),
                            "The acyclic amendment is accepted in dependency order"),
                    () -> assertTrue(Files.exists(fileOf("TASK-002")),
                            "The accepted amendment writes the task file"),
                    () -> assertEquals(amended,
                            PlanTaskCodec.read(fileOf("TASK-002"), readBytes(fileOf("TASK-002"))),
                            "The written task reads back through the codec"));
        }

        @Test
        @DisplayName("writes a whole accepted batch and nothing for a refused one")
        void batchAllOrNothing() {
            var first = pending("TASK-001", "D1", List.of());
            var second = pending("TASK-002", "D1", List.of("TASK-001"));
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                var result = PlanTaskWriter.writeBatch(write, List.of(), List.of(first, second));
                assertInstanceOf(TaskGraphValidator.Accepted.class, result, "The acyclic batch is accepted");
                write.commit();
            }

            var cyclic = List.of(pending("TASK-003", "D2", List.of("TASK-004")),
                    pending("TASK-004", "D2", List.of("TASK-003")));
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                var result = PlanTaskWriter.writeBatch(write, List.of(first, second), cyclic);
                assertEquals(TaskGraphValidator.TASK_DEPENDENCY_CYCLE, refused(result).detail(),
                        "The cyclic batch is refused as a value");
                commitUnlessEmpty(write);
            }

            assertAll(
                    () -> assertTrue(Files.exists(fileOf("TASK-001")), "The accepted first task is written"),
                    () -> assertTrue(Files.exists(fileOf("TASK-002")), "The accepted second task is written"),
                    () -> assertFalse(Files.exists(fileOf("TASK-003")), "No refused task is written"),
                    () -> assertFalse(Files.exists(fileOf("TASK-004")), "The refused batch is all-or-nothing"));
        }

        @Test
        @DisplayName("refuses a batch create when the task file already exists")
        void batchCreateRefusesExistingFile() {
            var first = pending("TASK-001", "D1", List.of());
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                PlanTaskWriter.writeBatch(write, List.of(), List.of(first));
                write.commit();
            }
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var write = ScopeTransaction.open(transaction, scope, audit, clock);
                PlanTaskWriter.writeBatch(write, List.of(), List.of(first));
                assertThrows(IllegalStateException.class, write::commit,
                        "A create refuses a task file that exists at commit");
            }
            assertAll(
                    () -> assertTrue(Files.exists(fileOf("TASK-001")), "The first task file remains"),
                    () -> assertEquals(first,
                            PlanTaskCodec.read(fileOf("TASK-001"), readBytes(fileOf("TASK-001"))),
                            "The existing task file is not overwritten"));
        }

        private byte[] readBytes(Path file) {
            try {
                return Files.readAllBytes(file);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
