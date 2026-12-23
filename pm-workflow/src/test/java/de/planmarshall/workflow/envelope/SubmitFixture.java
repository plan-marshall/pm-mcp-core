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

import static org.easymock.EasyMock.createNiceMock;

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
import java.util.function.Function;


import org.jspecify.annotations.Nullable;

import de.cuioss.test.generator.Generators;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.ChangeLedger;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.core.store.IntentRecord.Assumption;
import de.planmarshall.core.store.IntentRecord.AssumptionStatus;
import de.planmarshall.core.store.IntentRecord.Constraint;
import de.planmarshall.core.store.IntentRecord.ConstraintSource;
import de.planmarshall.core.store.IntentRecord.Criterion;
import de.planmarshall.core.store.IntentRecord.CriterionKind;
import de.planmarshall.core.store.IntentRecord.Decision;
import de.planmarshall.core.store.IntentRecord.NonGoal;
import de.planmarshall.core.store.IntentRecord.SourceClaim;
import de.planmarshall.core.store.IntentRecord.VerifiedBy;
import de.planmarshall.core.store.JournalRecovery;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.OutlineRecord.AffectedFile;
import de.planmarshall.core.store.OutlineRecord.ChangeType;
import de.planmarshall.core.store.OutlineRecord.Deliverable;
import de.planmarshall.core.store.OutlineRecord.ExecutionMode;
import de.planmarshall.core.store.OutlineRecord.FileIntent;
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
import de.planmarshall.core.store.ReferencesRecord.RealizedState;
import de.planmarshall.core.store.ReferencesStore;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.task.TestLocks;

/**
 * The plan scope the tests of a task submit run over: the real stores of the plan below a temporary directory, with a
 * status document that counts the decision ids, a references record and the tasks a test seeds; and the fixture intent
 * record and outline the server checks of the own calls are proved over.
 */
// Every identifier here follows the grammar of its record (TASK-NNN, D<n>, AC-<n>, DC-<n>): each is a contract.
final class SubmitFixture {

    /** The role that submits, a name of the role grammar. */
    static final String ROLE = "implement";

    /** The decision of the fixture intent record a role took. */
    static final String ROLE_DECISION = "DC-1";

    /** The decision of the fixture intent record the operator took. */
    static final String OPERATOR_DECISION = "DC-2";

    /** The decision of the fixture intent record a quorum took. */
    static final String QUORUM_DECISION = "DC-3";

    final JournalScope scope;
    final TaskSubmitVerification.Stores stores;
    private final TestLocks locks = new TestLocks();
    private final Instant at;
    private final Path base;
    private final String projectId;
    private final String planId;

    private SubmitFixture(SubmitFixture before) {
        at = before.at;
        base = before.base;
        projectId = before.projectId;
        planId = before.planId;
        scope = JournalScope.plan(base, projectId, planId);
        stores = new TaskSubmitVerification.Stores(new ChangeLedger(scope), new ReferencesStore(scope),
                new DecisionLog(scope));
    }

    SubmitFixture(Path base, String planId, Instant at, List<String> declaredFiles) {
        this.at = at;
        this.base = base;
        this.planId = planId;
        projectId = "project-" + CoreGenerators.lowerCaseWords(3, 10).next();
        scope = JournalScope.plan(base, projectId, planId);
        try {
            Files.createDirectories(scope.journalFile().getParent());
            Files.createDirectories(scope.pathBase().resolve(PlanTaskWriter.TASKS_DIRECTORY));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        stores = new TaskSubmitVerification.Stores(new ChangeLedger(scope), new ReferencesStore(scope),
                new DecisionLog(scope));
        committed(transaction -> {
            // The phase and state names are those of the execute phase's task state.
            new WorkflowStatusStore(scope).write(transaction, WorkflowStatus.builder()
                    .scopeType(JournalScopeType.PLAN).scopeId(planId).phase("phase-5-execute")
                    .state("envelope.task.active").callStack(List.of()).policyCounters(Map.of())
                    .waiverRequests(List.of()).retryCounters(RetryCounters.empty()).activeJobs(Map.of())
                    .activeTasks(Map.of()).createdAt(at).phaseEnteredAt(at).updatedAt(at).retained(Map.of())
                    .build());
            stores.references().write(transaction, ReferencesRecord.builder().declaredFiles(declaredFiles)
                    .derivedFiles(Derived.empty()).unplannedChanges(List.of()).realizedFiles(List.of())
                    .realizedRenames(List.of()).realizedState(RealizedState.notCaptured()).build());
            return true;
        }, null);
    }

    static PlanTaskRecord.PlanTaskRecordBuilder task(String taskId, String deliverableId, Status status) {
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

    static Verification verification(String... commands) {
        return Verification.builder().commands(List.of(commands)).criteria(List.of()).manual(false).build();
    }

    private static String text(int min, int max) {
        return CoreGenerators.punctuatedTexts(min, max).next();
    }

    /** The intent record: AC-1, NG-1, CN-1 and the decisions DC-1 of a role, DC-2 of the operator, DC-3 of a quorum. */
    static IntentRecord intent() {
        return new IntentRecord(text(20, 60), text(10, 40),
                List.of(new Criterion("AC-1", "WHEN a task is submitted THE system SHALL keep its own calls",
                        CriterionKind.NEW, VerifiedBy.TEST)),
                null, null, List.of(new NonGoal("NG-1", text(5, 40))),
                List.of(new Constraint("CN-1", text(10, 60), ConstraintSource.OPERATOR, null)),
                List.of(new Decision(ROLE_DECISION, text(10, 60), List.of(), DeciderKind.ROLE, null, null, null),
                        new Decision(OPERATOR_DECISION, text(10, 60), List.of(), DeciderKind.OPERATOR, "Q-1", null,
                                null),
                        new Decision(QUORUM_DECISION, text(10, 60), List.of(), DeciderKind.QUORUM, "Q-2", null,
                                null)),
                List.of(new Assumption("AN-1", text(5, 40), AssumptionStatus.VERIFIED, false, null)),
                List.of(), List.of(), List.of(new SourceClaim(text(10, 60), "goal", null)));
    }

    /** The outline: the deliverables 1 and 2. */
    static OutlineRecord outline() {
        return new OutlineRecord(text(20, 80), null, List.of(deliverable(1), deliverable(2)));
    }

    private static Deliverable deliverable(int number) {
        return new Deliverable(number, "Deliverable " + number + " " + text(3, 20), text(5, 60), ChangeType.FEATURE,
                ExecutionMode.AUTOMATED, CoreGenerators.lowerCaseWords(1, 30).next(),
                CoreGenerators.lowerCaseWords(1, 30).next(), List.of(), text(1, 60),
                List.of(OutlineRecord.Profile.IMPLEMENTATION),
                List.of(new AffectedFile("pm-core/src/main/java/Fixture%d.java".formatted(number),
                        FileIntent.WRITE_NEW, null)),
                text(10, 80), List.of(new OutlineRecord.Verification(text(1, 40), text(5, 60))), List.of("AC-1"));
    }

    /** Who submits: the role of the fixture. */
    static OwnCallRecords.Context context() {
        return OwnCallRecords.Context.builder()
                .decider(DecisionRecord.Decider.builder().kind(DeciderKind.ROLE).role(ROLE).build()).build();
    }

    /** Runs the action in one transaction of the scope and commits it when the action staged something. */
    <T> T committed(Function<ScopeTransaction, T> action, ScopeTransaction.@Nullable StepHook hook) {
        AuditSink audit = createNiceMock(AuditSink.class);
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            var clock = Clock.fixed(at, ZoneOffset.UTC);
            var transaction = hook == null ? ScopeTransaction.open(lock, scope, audit, clock)
                    : ScopeTransaction.open(lock, scope, audit, clock, hook);
            var result = action.apply(transaction);
            if (staged(result)) {
                transaction.commit();
            }
            return result;
        }
    }

    <T> T committed(Function<ScopeTransaction, T> action) {
        return committed(action, null);
    }

    private static boolean staged(Object result) {
        return switch (result) {
            case TaskSubmitVerification.Submitted submitted -> submitted.staged();
            case TaskSubmitVerification.Settlement settlement -> settlement.staged();
            case Optional<?> written -> written.isPresent();
            default -> true;
        };
    }

    /** Recovers the journal, as a restart does. */
    void recover() {
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            JournalRecovery.recover(lock, scope, createNiceMock(AuditSink.class));
        }
    }

    void seed(PlanTaskRecord... tasks) {
        committed(transaction -> {
            for (var task : tasks) {
                transaction.replace(PlanTaskWriter.storePath(task.taskId()), PlanTaskCodec.write(task));
            }
            return true;
        });
    }

    PlanTaskRecord stored(String taskId) {
        var file = scope.resolve(PlanTaskWriter.storePath(taskId));
        try {
            return PlanTaskCodec.read(file, Files.readAllBytes(file));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    List<ChangeLedgerRecord> taskDiffs() {
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            return stores.ledger().taskDiffs(lock);
        }
    }

    List<DecisionRecord> decisions() {
        return stores.decisions().read().records();
    }

    /**
     * The same plan scope opened again, as a restart opens it: new store objects and a new lock manager over the files
     * the first fixture wrote, and nothing of its memory.
     */
    static final class Reopened {

        private final SubmitFixture restarted;

        Reopened(SubmitFixture before) {
            restarted = new SubmitFixture(before);
        }

        TaskSubmitVerification.Stores stores() {
            return restarted.stores;
        }

        PlanTaskRecord stored(String taskId) {
            return restarted.stored(taskId);
        }

        <T> T committed(Function<ScopeTransaction, T> action) {
            return restarted.committed(action);
        }
    }
}
