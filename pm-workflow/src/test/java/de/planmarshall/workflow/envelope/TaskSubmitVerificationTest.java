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

import static org.easymock.EasyMock.anyInt;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;


import org.easymock.Capture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.spi.JobStarter;
import de.planmarshall.core.spi.JobStarter.StartRequest;
import de.planmarshall.core.spi.JobStarter.StartResult;
import de.planmarshall.core.store.ChangeAttribution;
import de.planmarshall.core.store.ChangeLedger;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;
import de.planmarshall.core.store.JournalRecovery;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PlanTaskCodec;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskRecord.Profile;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.PlanTaskRecord.Step;
import de.planmarshall.core.store.PlanTaskRecord.StepStatus;
import de.planmarshall.core.store.PlanTaskRecord.Verification;
import de.planmarshall.core.store.PlanTaskWriter;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ReferencesRecord.Derived;
import de.planmarshall.core.store.ReferencesRecord.Provenance;
import de.planmarshall.core.store.ReferencesRecord.RealizedState;
import de.planmarshall.core.store.ReferencesStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.TaskSnapshot;
import de.planmarshall.core.store.TaskSnapshot.Entry;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.envelope.TaskBoundaryCheck.Within;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Accept;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Acceptance;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.BoundaryRefused;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Completed;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Decision;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Held;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Indeterminate;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.NotAccepted;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.NotStarted;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Rejected;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Settlement;
import de.planmarshall.workflow.task.TestLocks;

/**
 * The server's verification of a task submit (PM-WF-11, PM-IMPL-7): the independent re-run started as a build job
 * with the task held in progress, the decision over the job's end, and the accepting transaction that writes the task
 * status, the {@code task_diff} row and the unplanned changes as one.
 */
@EnableGeneratorController
@DisplayName("Task submit verification")
@SuppressWarnings("java:S5778") // the lambdas name the refused call; hoisting its arguments hides the case
class TaskSubmitVerificationTest {

    // The grammar of worktree_sha and of a content digest: a SHA-256 in hex.
    private static final String WORKTREE_SHA = "a".repeat(64);
    private static final String DIGEST = "b".repeat(64);
    // The grammar of a build job id.
    private static final String JOB_ID = "b-0123456789abcdef";

    private Instant at;
    private String planId;
    private String declared;
    private String unplanned;

    @BeforeEach
    void drawData() {
        at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        planId = "plan-" + CoreGenerators.lowerCaseWords(3, 10).next();
        var name = Generators.letterStrings(3, 10).next();
        declared = "declared/" + name + ".java";
        unplanned = "unplanned/" + name + ".java";
    }

    // The task and deliverable ids follow the grammar of their records (TASK-NNN, D<n>).
    private static PlanTaskRecord.PlanTaskRecordBuilder task(String taskId, String deliverableId, Status status) {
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
                        .status(StepStatus.PENDING).build()));
    }

    private static Verification verification(String... commands) {
        return Verification.builder().commands(List.of(commands)).criteria(List.of()).manual(false).build();
    }

    @Nested
    @DisplayName("the independent re-run")
    class ReRun {

        @Test
        @DisplayName("starts the declared commands as a build job and holds the task in envelope.task.active")
        void startsTheDeclaredVerificationAndHolds() {
            var first = Generators.letterStrings(5, 20).next();
            var second = Generators.letterStrings(5, 20).next();
            var inProgress = task("TASK-001", "D1", Status.IN_PROGRESS).verification(verification(first, second))
                    .build();
            Capture<StartRequest> request = newCapture();
            JobStarter starter = createMock(JobStarter.class);
            expect(starter.start(capture(request))).andReturn(new StartResult.Started(JOB_ID));
            replay(starter);

            var start = TaskSubmitVerification.start(starter, planId, inProgress);

            var held = assertInstanceOf(Held.class, start, "A started job holds the task");
            assertAll("The held submit",
                    // The state id, the primitive id and the argument names are the contract of the re-run.
                    () -> assertEquals("envelope.task.active", held.activeJob().stateId(),
                            "The job is bound to the task's state"),
                    () -> assertEquals(JOB_ID, held.activeJob().jobId(), "The binding names the started job"),
                    () -> assertEquals("build.verify-task", request.getValue().primitiveId(),
                            "The request names the build primitive"),
                    () -> assertEquals(planId, request.getValue().scopeId(), "The request names the plan"),
                    () -> assertEquals(Map.of("verb", first, "verb_2", second), request.getValue().arguments(),
                            "The arguments are the declared commands"),
                    () -> assertEquals(Status.IN_PROGRESS, inProgress.status(), "The task stays in progress"));
            verify(starter);
        }

        @Test
        @DisplayName("is indeterminate, never a pass, when the runtime refuses the start")
        void refusedStartIsIndeterminate() {
            var reason = Generators.letterStrings(5, 20).next();
            var inProgress = task("TASK-001", "D1", Status.IN_PROGRESS)
                    .verification(verification(Generators.letterStrings(5, 20).next())).build();
            JobStarter starter = createMock(JobStarter.class);
            expect(starter.start(anyObject(StartRequest.class))).andReturn(new StartResult.Refused(reason));
            replay(starter);

            var start = TaskSubmitVerification.start(starter, planId, inProgress);

            assertEquals(new Indeterminate(reason),
                    assertInstanceOf(NotStarted.class, start, "A refused start starts no job").decision(),
                    "A refused start is indeterminate");
            verify(starter);
        }

        @Test
        @DisplayName("starts nothing for a task without a usable declared command, and only for a task in progress")
        void nothingDeclaredStartsNothing() {
            JobStarter starter = createMock(JobStarter.class);
            replay(starter);
            var undeclared = task("TASK-001", "D1", Status.IN_PROGRESS).build();
            var empty = task("TASK-002", "D1", Status.IN_PROGRESS).verification(verification()).build();
            // A line break is no printable ASCII, which the argument grammar of the port refuses.
            var illegal = task("TASK-003", "D1", Status.IN_PROGRESS).verification(verification("a\nb")).build();
            var pending = task("TASK-004", "D1", Status.PENDING).build();

            assertAll("Nothing is started",
                    // The reason is the contract of a start without a declared command.
                    () -> assertEquals(new NotStarted("verification_not_declared"),
                            TaskSubmitVerification.start(starter, planId, undeclared),
                            "A task without verification starts nothing"),
                    () -> assertInstanceOf(NotStarted.class, TaskSubmitVerification.start(starter, planId, empty),
                            "A task without a command starts nothing"),
                    // The reason is the contract of a start whose command the port's grammar refuses.
                    () -> assertEquals(new NotStarted("verification_command_invalid"),
                            TaskSubmitVerification.start(starter, planId, illegal),
                            "An illegal command value starts nothing"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> TaskSubmitVerification.startRequest(planId, undeclared),
                            "A request needs a declared command"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> TaskSubmitVerification.start(starter, planId, pending),
                            "Only a task in progress is verified"));
            verify(starter);
        }

        @ParameterizedTest(name = "end {0}")
        @EnumSource(Outcome.class)
        @DisplayName("is decided over the job's end: succeeded accepts, a failure rejects, any other is indeterminate")
        void decisionOverTheJobEnd(Outcome end) {
            var decision = TaskSubmitVerification.judge(end);

            Decision expected = switch (end) {
                case SUCCEEDED -> new Accept();
                case FAILED, FAILED_UNPARSED -> new Rejected(end);
                default -> new Indeterminate(end.wireName());
            };
            assertEquals(expected, decision, "The end decides the verification");
        }
    }

    @Nested
    @DisplayName("the accepting transaction")
    class AcceptingTransaction {

        @TempDir
        Path base;

        private JournalScope scope;
        private TestLocks locks;
        private ChangeLedger ledger;
        private ReferencesStore references;
        private PlanTaskRecord first;
        private PlanTaskRecord second;

        @BeforeEach
        void seed() throws IOException {
            scope = JournalScope.plan(base, "project-" + CoreGenerators.lowerCaseWords(3, 10).next(), planId);
            Files.createDirectories(scope.journalFile().getParent());
            Files.createDirectories(scope.pathBase().resolve("tasks"));
            locks = new TestLocks();
            ledger = new ChangeLedger(scope);
            references = new ReferencesStore(scope);
            first = task("TASK-001", "D1", Status.IN_PROGRESS).build();
            second = task("TASK-002", "D2", Status.IN_PROGRESS).build();
            inTransaction(transaction -> {
                transaction.replace(PlanTaskWriter.storePath("TASK-001"), PlanTaskCodec.write(first));
                transaction.replace(PlanTaskWriter.storePath("TASK-002"), PlanTaskCodec.write(second));
                references.write(transaction, ReferencesRecord.builder().declaredFiles(List.of(declared))
                                .derivedFiles(Derived.empty()).unplannedChanges(List.of()).realizedFiles(List.of())
                                .realizedRenames(List.of()).realizedState(RealizedState.notCaptured()).build(),
                        ReferencesStore.GateState.BEFORE_OUTLINE_GATE);
                return true;
            }, null);
        }

        /** Runs the action in one transaction of the scope and commits it when the action staged something. */
        private <T> T inTransaction(Function<ScopeTransaction, T> action, ScopeTransaction.StepHook hook) {
            AuditSink audit = createNiceMock(AuditSink.class);
            try (var lock = locks.openTransaction()) {
                lock.acquire(scope.lockKey());
                var clock = Clock.fixed(at, ZoneOffset.UTC);
                var transaction = hook == null ? ScopeTransaction.open(lock, scope, audit, clock)
                        : ScopeTransaction.open(lock, scope, audit, clock, hook);
                var result = action.apply(transaction);
                if (!(result instanceof NotAccepted) && !(result instanceof BoundaryRefused)) {
                    transaction.commit();
                }
                return result;
            }
        }

        private Settlement settle(Decision decision, PlanTaskRecord submitted, TaskSnapshot end, Instant instant) {
            return inTransaction(transaction -> TaskSubmitVerification.settle(decision, transaction, ledger,
                            references, Acceptance.builder().task(submitted).planTasks(stored()).endSnapshot(end)
                                    .boundary(new Within()).worktreeSha(WORKTREE_SHA).at(instant).build()),
                    null);
        }

        private List<PlanTaskRecord> stored() {
            return List.of(stored("TASK-001"), stored("TASK-002"));
        }

        private PlanTaskRecord stored(String taskId) {
            var file = scope.resolve(PlanTaskWriter.storePath(taskId));
            try {
                return PlanTaskCodec.read(file, Files.readAllBytes(file));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        private List<ChangeLedgerRecord> taskDiffs() {
            try (var lock = locks.openTransaction()) {
                lock.acquire(scope.lockKey());
                return ledger.taskDiffs(lock);
            }
        }

        @Test
        @DisplayName("of an accepted submit completes the task, appends its task_diff row and records the unplanned path")
        void acceptedSubmitWritesStatusRowAndUnplannedChanges() {
            var end = TaskSnapshot.measured(List.of(new Entry(declared, DIGEST), new Entry(unplanned, null)), at);

            var settlement = settle(new Accept(), first, end, at);

            var completed = assertInstanceOf(Completed.class, settlement, "The accepted submit is completed");
            var row = taskDiffs().getFirst();
            var recorded = references.snapshot().orElseThrow();
            assertAll("The accepting transaction",
                    () -> assertEquals(Status.COMPLETED, stored("TASK-001").status(), "The task is completed"),
                    () -> assertEquals(Optional.of(end), stored("TASK-001").endSnapshot(),
                            "The end snapshot is persisted"),
                    () -> assertEquals(Optional.of(row), completed.row(), "The settlement names the appended row"),
                    () -> assertEquals("TASK-001", row.taskId(), "The row names the task"),
                    () -> assertEquals("D1", row.deliverableId(), "The row names the deliverable"),
                    () -> assertEquals(List.of(declared, unplanned), row.changedPaths(),
                            "The row lists the changed paths"),
                    () -> assertEquals(List.of(unplanned),
                            recorded.unplannedChanges().stream().map(ReferencesRecord.UnplannedChange::path)
                                    .toList(),
                            "Only the undeclared path is an unplanned change"),
                    () -> assertEquals(Provenance.TASK, recorded.unplannedChanges().getFirst().provenance(),
                            "The provenance is the task"),
                    () -> assertEquals("TASK-001", recorded.unplannedChanges().getFirst().taskId(),
                            "The provenance names the task"),
                    () -> assertEquals(List.of(declared), recorded.declaredFiles(),
                            "The declared files are not extended"),
                    () -> assertEquals(completed.unplanned().orElseThrow(), recorded.unplannedChanges(),
                            "The settlement names the recorded changes"));
        }

        @Test
        @DisplayName("of two tasks in turn attributes each path once: the second row lists only the second task's")
        void twoTasksInTurnAreAttributedDisjointly() {
            settle(new Accept(), first, TaskSnapshot.measured(List.of(new Entry(declared, DIGEST)), at), at);

            settle(new Accept(), second, TaskSnapshot.measured(
                            List.of(new Entry(declared, DIGEST), new Entry(unplanned, DIGEST)), at.plusSeconds(60)),
                    at.plusSeconds(60));

            var rows = taskDiffs();
            var attribution = ChangeAttribution.derive(rows, stored());
            assertAll("The two rows",
                    () -> assertEquals(List.of(declared), rows.getFirst().changedPaths(),
                            "The first row lists the first task's path"),
                    () -> assertEquals(List.of(unplanned), rows.getLast().changedPaths(),
                            "The second row lists only the second's path"),
                    () -> assertEquals(ChangeAttribution.State.MEASURED, attribution.state(),
                            "Both completed tasks are measured"));
        }

        @ParameterizedTest(name = "end {0}")
        @EnumSource(value = Outcome.class, mode = EnumSource.Mode.EXCLUDE, names = "SUCCEEDED")
        @DisplayName("of a failed or indeterminate re-run stages nothing: no row, the task stays in progress")
        void failedOrIndeterminateReRunWritesNothing(Outcome end) {
            var decision = TaskSubmitVerification.judge(end);

            var settlement = settle(decision, first, TaskSnapshot.measured(List.of(new Entry(unplanned, null)), at),
                    at);

            assertAll("The refused submit",
                    () -> assertEquals(new NotAccepted(decision), settlement, "The decision holds the submit back"),
                    () -> assertTrue(taskDiffs().isEmpty(), "A refused submit appends no row"),
                    () -> assertEquals(first, stored("TASK-001"), "The task stays in progress, unchanged"),
                    () -> assertTrue(references.snapshot().orElseThrow().unplannedChanges().isEmpty(),
                            "No unplanned change is recorded"));
        }

        @Test
        @DisplayName("of a snapshot that could not be taken completes the task without a row: attribution unavailable")
        void unavailableSnapshotAppendsNoRow() {
            var reason = Generators.letterStrings(8, 30).next();

            var settlement = settle(new Accept(), first, TaskSnapshot.unavailable(reason, at), at);

            var completed = assertInstanceOf(Completed.class, settlement, "The submit is still accepted");
            var attribution = ChangeAttribution.derive(taskDiffs(), stored());
            assertAll("The unmeasured task",
                    () -> assertTrue(completed.row().isEmpty(), "No row is appended for an unmeasured diff"),
                    () -> assertTrue(taskDiffs().isEmpty(), "The ledger holds no task_diff row"),
                    () -> assertEquals(reason, stored("TASK-001").endSnapshot().orElseThrow().reason(),
                            "The snapshot is recorded unavailable with its reason"),
                    () -> assertEquals(ChangeAttribution.State.UNAVAILABLE, attribution.state(),
                            "The attribution is unavailable"),
                    () -> assertTrue(attribution.taskPathCounts().isEmpty(), "The per-task keys are absent"),
                    () -> assertTrue(attribution.deliverablePathCounts().isEmpty(),
                            "The per-deliverable keys are absent"));
        }

        @Test
        @DisplayName("of a plan without a references record says that the unplanned changes were not recorded")
        void missingReferencesAreNotReadAsNoUnplannedChange() throws IOException {
            Files.delete(scope.pathBase().resolve(ReferencesStore.STORE_PATH));
            var end = TaskSnapshot.measured(List.of(new Entry(unplanned, DIGEST)), at);

            var completed = assertInstanceOf(Completed.class, settle(new Accept(), first, end, at),
                    "The submit is accepted without references");

            assertAll("The settlement without a references record",
                    () -> assertTrue(completed.row().isPresent(), "The Task Diff Record is appended"),
                    () -> assertTrue(completed.unplanned().isEmpty(),
                            "The unplanned changes are not recorded"));
        }

        @Test
        @DisplayName("of a submit the boundary check refused stages nothing, whatever the re-run answered")
        void boundaryRefusalWritesNothing() {
            var end = TaskSnapshot.measured(List.of(new Entry(unplanned, null)), at);
            var violation = new TaskBoundaryCheck.FootprintViolation(TaskBoundaryCheck.Kind.BOUNDARY,
                    List.of(unplanned), new TreeMap<>());

            var settlement = inTransaction(transaction -> TaskSubmitVerification.settle(new Accept(), transaction,
                            ledger, references, Acceptance.builder().task(first).planTasks(stored()).endSnapshot(end)
                                    .boundary(violation).worktreeSha(WORKTREE_SHA).at(at).build()),
                    null);

            assertAll("The refused submit",
                    () -> assertEquals(new BoundaryRefused(violation), settlement,
                            "The breach holds the submit back"),
                    () -> assertTrue(taskDiffs().isEmpty(), "A breaching submit appends no row"),
                    () -> assertEquals(first, stored("TASK-001"), "The task stays in progress, unchanged"));
        }

        @Test
        @DisplayName("of an empty measured diff is refused even when the caller passed it as within; read-only passes")
        void emptyDiffIsRefusedAtTheSettlement() {
            var verifying = task("TASK-002", "D2", Status.IN_PROGRESS).profile(Profile.VERIFICATION).build();
            inTransaction(transaction -> {
                transaction.replace(PlanTaskWriter.storePath("TASK-002"), PlanTaskCodec.write(verifying));
                return true;
            }, null);
            var empty = TaskSnapshot.measured(List.of(), at);

            var refused = settle(new Accept(), first, empty, at);
            var readOnly = settle(new Accept(), verifying, empty, at);

            assertAll("The empty diff",
                    () -> assertEquals(new BoundaryRefused(new TaskBoundaryCheck.EmptyDiff()), refused,
                            "An empty diff of a writing task is refused"),
                    () -> assertEquals(first, stored("TASK-001"), "The writing task stays in progress"),
                    () -> assertEquals(List.of(),
                            assertInstanceOf(Completed.class, readOnly, "The read-only task is completed").row()
                                    .orElseThrow().changedPaths(),
                            "The read-only task's row lists no path"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new BoundaryRefused(new Within()),
                            "A submit within its boundary is not refused"));
        }

        @Test
        @DisplayName("of a change set holding a blank file name is judged, completed, and recorded without a row")
        void blankFileNameIsMeasuredAndLeavesNoRow() {
            // A single space is a legal file name the ledger's changed_paths grammar refuses.
            var end = TaskSnapshot.measured(List.of(new Entry(" ", DIGEST), new Entry(unplanned, DIGEST)), at);

            var settlement = settle(new Accept(), first, end, at);

            assertAll("The blank file name",
                    () -> assertEquals(Optional.of(List.of(" ", unplanned)), end.changedPathsSince(null),
                            "The snapshot measures the blank name"),
                    () -> assertTrue(assertInstanceOf(Completed.class, settlement, "The submit is accepted").row()
                            .isEmpty(), "No row is appended for the change set"),
                    () -> assertEquals(ChangeAttribution.State.UNAVAILABLE,
                            ChangeAttribution.derive(taskDiffs(), stored()).state(),
                            "The attribution is unavailable"));
        }

        @Test
        @DisplayName("is written once: a second settlement of the same submit stages nothing and appends no second row")
        void secondSettlementWritesNothing() {
            var end = TaskSnapshot.measured(List.of(new Entry(unplanned, null)), at);
            settle(new Accept(), first, end, at);

            var again = settle(new Accept(), first, end, at.plusSeconds(60));

            assertAll("The repeated settlement",
                    // The reason is the contract of a settlement on a changed record.
                    () -> assertEquals(new NotAccepted(new Indeterminate("task_record_changed")), again,
                            "The changed record holds the settlement back"),
                    () -> assertEquals(1, taskDiffs().size(), "The ledger holds one row for the task"));
        }

        @Test
        @DisplayName("is one transaction: a crash after the journal is rolled forward to all three writes")
        void crashAfterTheJournalLeavesAllWrites() {
            var end = TaskSnapshot.measured(List.of(new Entry(unplanned, null)), at);
            ScopeTransaction.StepHook hook = createMock(ScopeTransaction.StepHook.class);
            hook.after(eq(ScopeTransaction.Step.STAGE), anyInt());
            expectLastCall().anyTimes();
            hook.after(ScopeTransaction.Step.JOURNAL, 0);
            expectLastCall().andThrow(new IllegalStateException("crash after journal"));
            replay(hook);
            var acceptance = Acceptance.builder().task(first).planTasks(stored()).endSnapshot(end)
                    .boundary(new Within()).worktreeSha(WORKTREE_SHA).at(at).build();

            assertThrows(IllegalStateException.class, () -> inTransaction(
                    transaction -> TaskSubmitVerification.settle(new Accept(), transaction, ledger, references,
                            acceptance),
                    hook), "The crash stops the commit after the journal");
            try (var lock = locks.openTransaction()) {
                lock.acquire(scope.lockKey());
                JournalRecovery.recover(lock, scope, createNiceMock(AuditSink.class));
            }

            assertAll("After the recovery",
                    () -> assertEquals(Status.COMPLETED, stored("TASK-001").status(),
                            "The task status was rolled forward"),
                    () -> assertEquals(1, taskDiffs().size(), "The task_diff row was rolled forward"),
                    () -> assertEquals(1, references.snapshot().orElseThrow().unplannedChanges().size(),
                            "The unplanned change was rolled forward"));
            verify(hook);
        }

        @Test
        @DisplayName("is one transaction: a crash while staging leaves none of the three writes")
        void crashWhileStagingLeavesNoWrite() {
            var end = TaskSnapshot.measured(List.of(new Entry(unplanned, null)), at);
            ScopeTransaction.StepHook hook = createMock(ScopeTransaction.StepHook.class);
            hook.after(ScopeTransaction.Step.STAGE, 0);
            expectLastCall().andThrow(new IllegalStateException("crash while staging"));
            replay(hook);
            var acceptance = Acceptance.builder().task(first).planTasks(stored()).endSnapshot(end)
                    .boundary(new Within()).worktreeSha(WORKTREE_SHA).at(at).build();

            assertThrows(IllegalStateException.class, () -> inTransaction(
                    transaction -> TaskSubmitVerification.settle(new Accept(), transaction, ledger, references,
                            acceptance),
                    hook), "The crash stops the commit while staging");
            try (var lock = locks.openTransaction()) {
                lock.acquire(scope.lockKey());
                JournalRecovery.recover(lock, scope, createNiceMock(AuditSink.class));
            }

            assertAll("After the recovery",
                    () -> assertEquals(first, stored("TASK-001"), "The task is still in progress"),
                    () -> assertTrue(taskDiffs().isEmpty(), "No task_diff row was appended"),
                    () -> assertTrue(references.snapshot().orElseThrow().unplannedChanges().isEmpty(),
                            "No unplanned change was recorded"));
            verify(hook);
        }
    }
}
