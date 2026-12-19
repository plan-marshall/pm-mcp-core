/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.question;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.IdentifierCounters;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.PendingEntryCreation;
import de.planmarshall.core.store.PendingEntryRecord;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.QuestionChannel;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.QuestionRecord.AnswerKind;
import de.planmarshall.core.store.QuestionRecord.QuestionClass;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.runtime.lock.FileLockManager;

/**
 * The end-to-end copy of an entry's decision at {@code start.create-scope} (Model Work § Answers &amp; Amendments;
 * Store Schemas § Decision Log): an entry's decision is answered through the answer endpoint, the scope is created
 * through {@link PendingEntryCreation}, and the new plan's stores hold the answered lines and the decision-log line
 * with its identifier, the plan's counter continuing after the highest copied identifier. The fixture project id, plan
 * id, entry id and the store paths and decision ids are contract literals of the store.
 */
@EnableGeneratorController
@DisplayName("Entry decision copy at creation")
class EntryDecisionCopyTest {

    private static final String SET = "Q-001";
    private static final String PLAN = "fix-relay";

    @TempDir
    Path temp;

    private static WorkflowStatus planStatus(String planId) {
        return WorkflowStatus.builder().scopeType(JournalScopeType.PLAN).scopeId(planId)
                .phase("phase-5-execute").state("execute.run").callStack(List.of()).policyCounters(Map.of())
                .waiverRequests(List.of()).retryCounters(RetryCounters.empty()).activeJobs(Map.of())
                .activeTasks(Map.of()).createdAt(DecisionStore.AT).phaseEnteredAt(DecisionStore.AT)
                .updatedAt(DecisionStore.AT).retained(Map.of()).build();
    }

    @Test
    @DisplayName("an entry's answer reaches the plan scope with its decision line and identifier")
    void entryDecisionMovesIntoNewPlan() throws Exception {
        var base = temp.toRealPath();
        var entryId = new EntryId("ent-01234567");
        var workspace = JournalScope.workspace(base, DecisionStore.PROJECT);
        var plan = JournalScope.plan(base, DecisionStore.PROJECT, PLAN);
        Files.createDirectories(workspace.pathBase());
        Files.createDirectories(workspace.journalFile().getParent());
        Files.createDirectories(plan.pathBase());
        Files.createDirectories(plan.journalFile().getParent());
        var locks = new FileLockManager(event -> {
            // a lock acquisition of this test records nothing
        });
        var store = new PendingEntryStore(workspace);
        var entry = PendingEntryRecord.builder().entryId(entryId).kind(PendingEntryRecord.Kind.PLAN)
                .createdAt(DecisionStore.AT).updatedAt(DecisionStore.AT)
                .bootstrap(PendingEntryRecord.Bootstrap.builder().state("start.ready").callStack(List.of())
                        .facts("{}").options("{}").build())
                .build();
        try (var lock = locks.openTransaction()) {
            lock.acquire(workspace.lockKey());
            var transaction = ScopeTransaction.open(lock, workspace, event -> {
            }, DecisionStore.CLOCK);
            store.create(transaction, entry);
            transaction.commit();
        }
        DecisionStore.appendToEntry(locks, workspace, entryId.value(),
                DecisionStore.asked(SET, SET, DecisionStore.LANE_PART, QuestionClass.ASK, null, null, false),
                DecisionStore.delivered(SET, 1));
        var endpoint = new DecisionAnswerEndpoint(base, DecisionStore.PROJECT, DecisionStore.CLOCK);
        var scope = endpoint.resolve(entryId.value()).orElseThrow();
        try (var lock = locks.openTransaction()) {
            lock.acquire(workspace.lockKey());
            var transaction = ScopeTransaction.open(lock, workspace, event -> {
            }, DecisionStore.CLOCK);
            var outcome = endpoint.answer(scope, transaction, AnswerRequest.builder().scopeId(entryId.value())
                    .questionId(SET).revision(1)
                    .parts(Map.of(SET, PartAnswer.builder().kind(AnswerKind.CHOSEN).branchKeys(List.of("light"))
                            .build()))
                    .channel(QuestionChannel.CLI).build());
            assertTrue(outcome.accepted(), "the entry answer should be accepted");
            transaction.commit();
        }
        assertEquals("D-0001", DecisionLog.ofEntry(workspace, entryId).read().records().getFirst().decisionId(),
                "the entry decision log should hold the answer line");
        var statusStore = new WorkflowStatusStore(plan);
        Files.write(statusStore.store(), WorkflowStatusCodec.write(planStatus(PLAN)));
        var creation = new PendingEntryCreation(workspace);
        try (var lock = locks.openTransaction()) {
            lock.acquire(workspace.lockKey());
            lock.acquire(plan.lockKey());
            var workspaceTransaction = ScopeTransaction.open(lock, workspace, event -> {
            }, DecisionStore.CLOCK);
            var planTransaction = ScopeTransaction.open(lock, plan, event -> {
            }, DecisionStore.CLOCK);
            creation.move(workspaceTransaction, planTransaction, entryId);
            planTransaction.commit();
            workspaceTransaction.commit();
        }
        creation.finish(entryId);

        var planQuestions = new QuestionLog(plan).read();
        var planDecisions = new DecisionLog(plan).read();
        String nextDecisionId;
        try (var lock = locks.openTransaction()) {
            lock.acquire(plan.lockKey());
            var transaction = ScopeTransaction.open(lock, plan, event -> {
            }, DecisionStore.CLOCK);
            nextDecisionId = new DecisionLog(plan).allocateDecisionId(transaction);
            transaction.commit();
        }
        var planStatus = statusStore.read().orElseThrow();
        assertAll("The new plan scope holds the entry's lines and continues after the highest identifier",
                () -> assertEquals(QuestionEvent.ANSWERED, planQuestions.current(SET).orElseThrow().event(),
                        "the plan question log holds the answered line"),
                () -> assertEquals("D-0001", planQuestions.current(SET).orElseThrow().decisionId(),
                        "the answered line keeps its decision id"),
                () -> assertEquals(1, planDecisions.records().size(), "the plan decision log holds one line"),
                () -> assertEquals(DecisionRecord.Event.DECIDED, planDecisions.records().getFirst().event(),
                        "the copied line is the decided answer line"),
                () -> assertEquals("D-0001", planDecisions.records().getFirst().decisionId(),
                        "the copied decision keeps its identifier"),
                () -> assertEquals("question.answer", planDecisions.records().getFirst().decisionPoint(),
                        "the copied decision names its decision point"),
                () -> assertEquals("D-0002", nextDecisionId, "the plan continues after the copied id"),
                () -> assertEquals(2, planStatus.counters().counter(IdentifierCounters.Kind.DECISION_ID),
                        "the plan counter counts the copied and the next id"),
                () -> assertFalse(Files.exists(store.entryDirectory(entryId)), "the entry directory is deleted"));
    }
}
