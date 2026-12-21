/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.decision;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.DecisionPart;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.DecisionRecord.Cause;
import de.planmarshall.core.store.DecisionRecord.Decider;
import de.planmarshall.core.store.DecisionRecord.Evidence;
import de.planmarshall.core.store.DecisionRecord.Subject;
import de.planmarshall.core.store.DecisionRecord.SubjectKind;
import de.planmarshall.core.store.DecisionVote;
import de.planmarshall.core.store.IdentifierCounters;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.QuestionChannel;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.ast.DecisionDeclaration;
import de.planmarshall.workflow.ast.SourceLocation;
import de.planmarshall.workflow.decision.AdjudicationUnit.AppliedDeclaration;
import de.planmarshall.workflow.decision.AdjudicationUnit.DeclarationSource;
import de.planmarshall.workflow.decision.QuorumAvailability.ListedRole;
import de.planmarshall.workflow.decision.QuorumRule.Ballot;
import de.planmarshall.workflow.decision.QuorumRule.QuestionResult;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * The record of a question set's adjudication (Model Work § Record, Delivery &amp; Audit; deliverable 5): one
 * decision-log record per question with its own votes in one transaction, the rollback leaving none, the
 * {@code adjudicated} line, the quorum amendment, the {@code answered_differently} and {@code reverted} corrections
 * and the escalated set delivered whole.
 */
@EnableGeneratorController
@DisplayName("Adjudication record")
class AdjudicationRecordTest {

    private static final String PROJECT = "project-a";
    private static final String SITE = "adjudicate.decisions";
    private static final Clock CLOCK = Clock.fixed(QuorumFixtures.AT, ZoneOffset.UTC);
    private static final List<String> ROLES = List.of("quorum-a", "quorum-b");
    private static final String RATIONALE = Generators.letterStrings(10, 40).next();

    @TempDir
    Path root;

    private static long sequence = 0;

    private static String nextTaskId() {
        sequence++;
        return "qt-%016x".formatted(sequence);
    }

    private QuestionRecord asked(String questionId, String questionSet,
            QuestionRecord.@Nullable Decision decision, String phase) {
        var effective = decision != null ? decision
                : questionId.equals(questionSet) ? QuorumFixtures.decisionWithRevisits(null) : null;
        var builder = QuestionRecord.builder().event(QuestionEvent.ASKED).questionId(questionId)
                .questionClass(QuestionRecord.QuestionClass.CLARIFICATION).origin(QuestionRecord.Origin.SERVER)
                .sourceEntity("quorum-record-test").phase(phase).questionSet(questionSet).revision(1)
                .envelope("{}").at(QuorumFixtures.AT);
        if (effective != null) {
            builder.decision(effective);
        }
        return builder.build();
    }

    private JournalScope scopeWithAsked(String planId, QuestionRecord... asked) {
        var journal = QuorumFixtures.createdScope(root, planId);
        try (var lock = LockDoubles.holdingEverything()) {
            lock.acquire(journal.lockKey());
            var transaction = ScopeTransaction.open(lock, journal, event -> {
            }, CLOCK);
            var refusal = new QuestionLog(journal).ask(transaction, List.of(asked));
            if (refusal.isPresent()) {
                throw new IllegalStateException("fixture ask refused: " + refusal.get());
            }
            transaction.commit();
        }
        return journal;
    }

    private static List<ListedRole> listed() {
        return List.of(new ListedRole("quorum-a", QuorumFixtures.readOnly("quorum-a", "model-a")),
                new ListedRole("quorum-b", QuorumFixtures.readOnly("quorum-b", "model-b")));
    }

    private static AppliedDeclaration applied(String questionId, DecisionPart part, DecisionDeclaration declaration) {
        if (declaration instanceof DecisionDeclaration.Quorum) {
            return new AppliedDeclaration(questionId, part, declaration,
                    DeclarationSource.compiled(SITE), listed());
        }
        return new AppliedDeclaration(questionId, part, declaration, DeclarationSource.compiled(SITE), List.of());
    }

    private static Ballot ballot(String role, String option, int confidence) {
        return Ballot.builder().role(role).asker(false).harness("opencode").model("model-" + role)
                .queueTaskId(nextTaskId()).taskOutcome(DecisionVote.Outcome.SUBMITTED).revision(1)
                .choice(new QuorumRule.Option(option)).confidence(confidence).rationale(RATIONALE)
                .build();
    }

    private static AdjudicationRecord.Request duplicateRequest(AppliedDeclaration declaration,
            QuorumRule.Outcome outcome) {
        return AdjudicationRecord.Request.builder().questionSet(QuorumFixtures.QUESTION).revision(1)
                .declarations(List.of(declaration, declaration)).outcome(outcome)
                .factsDigest("a".repeat(64)).evidenceUris(List.of()).build();
    }

    private static QuorumRule.QuestionVote vote(String questionId, DecisionPart part, String option, int first,
            int second) {
        return QuorumRule.QuestionVote.builder().questionId(questionId).part(part).score(90).revision(1)
                .listedRoles(ROLES)
                .ballots(List.of(ballot("quorum-a", option, first), ballot("quorum-b", option, second))).build();
    }

    private static DecisionScopes.Scope decisionScope(JournalScope journal) {
        return new DecisionScopes.Scope(journal, null, PROJECT);
    }

    private static QuorumRule.Decided decided(QuorumRule.QuestionVote... votes) {
        return (QuorumRule.Decided) QuorumRule.decide(List.of(votes), null);
    }

    @Nested
    @DisplayName("One transaction")
    class OneTransaction {

        @Test
        @DisplayName("one record per question with its own votes, one adjudicated line and the answered line")
        void oneRecordPerQuestion() {
            var first = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
            var second = QuorumFixtures.onePart(QuorumFixtures.SECOND_QUESTION, "alpha");
            var journal = scopeWithAsked("record-one",
                    asked(QuorumFixtures.QUESTION, QuorumFixtures.QUESTION, null, "phase-4-plan"),
                    asked(QuorumFixtures.SECOND_QUESTION, QuorumFixtures.QUESTION, null, "phase-4-plan"));
            var scope = decisionScope(journal);
            var outcome = decided(vote(QuorumFixtures.QUESTION, first, "alpha", 95, 96),
                    vote(QuorumFixtures.SECOND_QUESTION, second, "alpha", 91, 92));
            var request = AdjudicationRecord.Request.builder().questionSet(QuorumFixtures.QUESTION).revision(1)
                    .declarations(List.of(
                            applied(QuorumFixtures.QUESTION, first,
                                    QuorumFixtures.quorum(ROLES, 90)),
                            applied(QuorumFixtures.SECOND_QUESTION, second,
                                    QuorumFixtures.quorum(ROLES, 90))))
                    .outcome(outcome).factsDigest("a".repeat(64)).evidenceUris(List.of("pm://plan/record-one/facts"))
                    .build();

            AdjudicationRecord.Result result;
            try (var lock = LockDoubles.holdingEverything()) {
                lock.acquire(journal.lockKey());
                var transaction = ScopeTransaction.open(lock, journal, event -> {
                }, CLOCK);
                result = AdjudicationRecord.write(transaction, scope, request, CLOCK);
                assertTrue(result.recorded(), "the record should be staged");
                transaction.commit();
            }

            var decisions = new DecisionLog(journal).read().records();
            var lines = new QuestionLog(journal).read();
            var recorded = assertInstanceOf(AdjudicationRecord.Recorded.class, result, "the record was staged");
            assertAll("One record per question is written in one transaction",
                    () -> assertEquals(4, recorded.questionLines().size(),
                            "two adjudicated and two answered lines are staged"),
                    () -> assertEquals(2, decisions.size(), "the decision log holds one record per question"),
                    () -> assertEquals(2, decisions.stream().flatMap(decision -> decision.measurements().stream())
                                    .filter(measurement -> "declared_score".equals(measurement.name())
                                            && measurement.value().intValue() == 90).count(),
                            "every record carries its declared score measurement"),
                    () -> assertTrue(decisions.stream().allMatch(decision -> "agreement".equals(decision.reason())),
                            "every record carries the agreement reason"),
                    () -> assertTrue(decisions.stream().allMatch(decision ->
                                    "question.adjudicate".equals(decision.decisionPoint())),
                            "the point is question.adjudicate"),
                    () -> assertTrue(decisions.stream().allMatch(decision ->
                                    decision.decider().kind() == DeciderKind.QUORUM
                                            && decision.decider().votes().size() == 2),
                            "each record has the quorum decider with its two votes"),
                    () -> assertEquals(95, decisions.getFirst().decider().votes().getFirst().confidence(),
                            "the first question carries its own first vote"),
                    () -> assertEquals(91, decisions.get(1).decider().votes().getFirst().confidence(),
                            "the second question carries its own first vote"),
                    () -> assertTrue(decisions.stream().allMatch(decision ->
                                    decision.declarationDigest() != null
                                            && decision.declarationDigest().matches("[0-9a-f]{64}")),
                            "the declaration digest of PLAN-CL-36 is recorded"),
                    () -> assertTrue(decisions.stream().allMatch(decision ->
                                    decision.measurements().stream().anyMatch(measurement ->
                                            "agreeing_votes".equals(measurement.name())
                                                    && measurement.value().intValue() == 2)),
                            "the agreeing votes against the listed roles are measured"),
                    () -> assertTrue(decisions.stream().allMatch(decision ->
                                    decision.evidence().factsDigest().equals("a".repeat(64))),
                            "the facts digest is recorded"),
                    () -> assertEquals("alpha", decisions.getFirst().choice(), "the agreed option is the choice"),
                    () -> assertEquals(QuestionEvent.ANSWERED,
                            lines.current(QuorumFixtures.QUESTION).orElseThrow().event(),
                            "the first question is closed answered"),
                    () -> assertEquals(QuestionChannel.QUORUM,
                            lines.current(QuorumFixtures.QUESTION).orElseThrow().channel(),
                            "the answer channel is quorum"),
                    () -> assertEquals(decisions.getFirst().decisionId(),
                            lines.current(QuorumFixtures.QUESTION).orElseThrow().decisionId(),
                            "the answered line names its adjudication record"),
                    () -> assertTrue(lines.of(QuorumFixtures.SECOND_QUESTION).stream()
                                    .anyMatch(line -> line.event() == QuestionEvent.ADJUDICATED),
                            "the adjudicated line names the record"),
                    () -> assertEquals(List.of("alpha"),
                            lines.current(QuorumFixtures.QUESTION).orElseThrow().answer().branchKeys(),
                            "the answer carries the agreed option"));
        }

        @Test
        @DisplayName("a request naming one question twice is refused before anything is staged")
        void duplicateQuestionRefused() {
            var part = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
            var journal = scopeWithAsked("record-duplicate",
                    asked(QuorumFixtures.QUESTION, QuorumFixtures.QUESTION, null, "phase-4-plan"));
            var declaration = applied(QuorumFixtures.QUESTION, part, QuorumFixtures.quorum(ROLES, 90));
            var outcome = decided(vote(QuorumFixtures.QUESTION, part, "alpha", 95, 96));

            assertThrows(IllegalArgumentException.class, () -> duplicateRequest(declaration, outcome),
                    "the request refuses the repeated question");
            assertTrue(new DecisionLog(journal).read().records().isEmpty(),
                    "no decision line was staged");
        }

        @Test
        @DisplayName("a second revision after none fits records its votes but closes nothing and amends nothing")
        void secondRevisionIsAdvisory() {
            var part = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
            var journal = scopeWithAsked("record-advisory",
                    asked(QuorumFixtures.QUESTION, QuorumFixtures.QUESTION, null, "phase-4-plan"));
            try (var lock = LockDoubles.holdingEverything()) {
                lock.acquire(journal.lockKey());
                var transaction = ScopeTransaction.open(lock, journal, event -> {
                }, CLOCK);
                var revised = QuestionRecord.builder().event(QuestionEvent.REVISED)
                        .questionId(QuorumFixtures.QUESTION).revision(2).envelope("{}")
                        .decision(QuorumFixtures.decisionWithRevisits(null)).at(QuorumFixtures.AT).build();
                var refusal = new QuestionLog(journal).revise(transaction, List.of(revised));
                if (refusal.isPresent()) {
                    throw new IllegalStateException("fixture revise refused: " + refusal.get());
                }
                transaction.commit();
            }
            var request = AdjudicationRecord.Request.builder().questionSet(QuorumFixtures.QUESTION).revision(2)
                    .declarations(List.of(applied(QuorumFixtures.QUESTION, part,
                            QuorumFixtures.quorum(ROLES, 90))))
                    .outcome(decided(vote(QuorumFixtures.QUESTION, part, "alpha", 95, 96)))
                    .factsDigest("a".repeat(64)).evidenceUris(List.of()).build();

            try (var lock = LockDoubles.holdingEverything()) {
                lock.acquire(journal.lockKey());
                var transaction = ScopeTransaction.open(lock, journal, event -> {
                }, CLOCK);
                assertTrue(AdjudicationRecord.write(transaction, decisionScope(journal), request, CLOCK).recorded(),
                        "the advisory rerun should be recorded");
                transaction.commit();
            }

            var decision = new DecisionLog(journal).read().records().getFirst();
            var status = new WorkflowStatusStore(journal).read().orElseThrow();
            var current = new QuestionLog(journal).read().current(QuorumFixtures.QUESTION).orElseThrow();
            assertAll("The advisory rerun keeps the votes and closes nothing",
                    () -> assertEquals("adjudicate.escalated", decision.stateId(),
                            "the advisory rerun sits in the escalated state"),
                    () -> assertNull(decision.choice(), "the advisory rerun records no automatic choice"),
                    () -> assertEquals(QuorumRule.AGREEMENT, decision.reason(),
                            "the rule result stays agreement"),
                    () -> assertEquals(2, decision.decider().votes().size(),
                            "the votes are retained for the operator"),
                    () -> assertEquals(QuestionEvent.ADJUDICATED, current.event(),
                            "the question receives its adjudicated line"),
                    () -> assertFalse(current.closes(), "the question stays open for the operator"),
                    () -> assertTrue(status.amendments().isEmpty(), "no intent amendment is staged"),
                    () -> assertNull(current.amendmentId(), "the question names no amendment"));
        }

        @Test
        @DisplayName("a rolled-back adjudication leaves no decision line, no counter, no amendment and no question line")
        void rollbackLeavesNothing() {
            var part = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
            var journal = scopeWithAsked("record-rollback",
                    asked(QuorumFixtures.QUESTION, QuorumFixtures.QUESTION, null, "phase-4-plan"));
            var scope = decisionScope(journal);
            var request = AdjudicationRecord.Request.builder().questionSet(QuorumFixtures.QUESTION).revision(1)
                    .declarations(List.of(applied(QuorumFixtures.QUESTION, part,
                            QuorumFixtures.quorum(ROLES, 90))))
                    .outcome(decided(vote(QuorumFixtures.QUESTION, part, "alpha", 95, 96)))
                    .factsDigest("a".repeat(64)).evidenceUris(List.of()).build();

            try (var lock = LockDoubles.holdingEverything()) {
                lock.acquire(journal.lockKey());
                var transaction = ScopeTransaction.open(lock, journal, event -> {
                }, CLOCK);
                assertTrue(AdjudicationRecord.write(transaction, scope, request, CLOCK).recorded(),
                        "the record should be staged before the rollback");
            }

            var status = new WorkflowStatusStore(journal).read().orElseThrow();
            assertAll("A rollback leaves none of the adjudication",
                    () -> assertTrue(new DecisionLog(journal).read().records().isEmpty(),
                            "the decision log should hold no line"),
                    () -> assertEquals(0, status.counters().counter(
                                    IdentifierCounters.Kind.DECISION_ID),
                            "the decision counter should stay zero"),
                    () -> assertEquals(0, status.counters().counter(
                                    IdentifierCounters.Kind.AMENDMENT_ID),
                            "the amendment counter should stay zero"),
                    () -> assertTrue(status.amendments().isEmpty(), "the status should hold no amendment"),
                    () -> assertEquals(QuestionEvent.ASKED,
                            new QuestionLog(journal).read().current(QuorumFixtures.QUESTION).orElseThrow().event(),
                            "the question stays asked"));
        }
    }

    @Nested
    @DisplayName("Amendment and corrections")
    class AmendmentAndCorrections {

        @Test
        @DisplayName("a decided question that changes the plan's intent appends a quorum amendment in the transaction")
        void quorumAmendment() {
            var part = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
            var journal = scopeWithAsked("record-amendment",
                    asked(QuorumFixtures.QUESTION, QuorumFixtures.QUESTION, null, "phase-4-plan"));
            var request = AdjudicationRecord.Request.builder().questionSet(QuorumFixtures.QUESTION).revision(1)
                    .declarations(List.of(applied(QuorumFixtures.QUESTION, part,
                            QuorumFixtures.quorum(ROLES, 90))))
                    .outcome(decided(vote(QuorumFixtures.QUESTION, part, "alpha", 95, 96)))
                    .factsDigest("a".repeat(64)).evidenceUris(List.of()).build();

            try (var lock = LockDoubles.holdingEverything()) {
                lock.acquire(journal.lockKey());
                var transaction = ScopeTransaction.open(lock, journal, event -> {
                }, CLOCK);
                assertTrue(AdjudicationRecord.write(transaction, decisionScope(journal), request, CLOCK)
                        .recorded(), "the record should be staged");
                transaction.commit();
            }

            var status = new WorkflowStatusStore(journal).read().orElseThrow();
            assertAll("The quorum amendment is appended through the one appender",
                    () -> assertEquals(1, status.amendments().size(), "the status holds one amendment"),
                    () -> assertEquals(DeciderKind.QUORUM, status.amendments().getFirst().source(),
                            "the amendment source is quorum"),
                    () -> assertEquals(QuorumFixtures.QUESTION, status.amendments().getFirst().questionId(),
                            "the amendment names the question"),
                    () -> assertEquals("phase-4-plan", status.amendments().getFirst().phase(),
                            "the amendment carries the phase"),
                    () -> assertEquals("A-1", new QuestionLog(journal).read()
                                    .current(QuorumFixtures.QUESTION).orElseThrow().amendmentId(),
                            "the answered line names the amendment"));
        }

        @Test
        @DisplayName("a revisiting quorum choosing another option appends answered_differently; the same adds none")
        void answeredDifferently() {
            var changedJournal = seedQuestionAnswer("record-revisit-changed");
            var changed = adjudicateRevisited(changedJournal, "beta");
            var sameJournal = seedQuestionAnswer("record-revisit-same");
            var same = adjudicateRevisited(sameJournal, "alpha");

            var decisions = new DecisionLog(changedJournal).read().records();
            var correction = decisions.stream().filter(line -> line.event() == DecisionRecord.Event.CORRECTED)
                    .findFirst();

            assertAll("Only the changed revisiting choice is corrected",
                    () -> assertTrue(changed.recorded(), "the changed revisiting adjudication is recorded"),
                    () -> assertTrue(same.recorded(), "the same-choice revisiting adjudication is recorded"),
                    () -> assertFalse(decisions.isEmpty(), "the decision log holds its records"),
                    () -> assertTrue(correction.isPresent(), "a correction line is appended"),
                    () -> assertEquals(Cause.ANSWERED_DIFFERENTLY, correction.orElseThrow().cause(),
                            "the cause is answered_differently"),
                    () -> assertEquals("D-0001", correction.orElseThrow().decisionId(),
                            "the correction names the revisited decision"),
                    () -> assertEquals("beta", correction.orElseThrow().choice(),
                            "the correction carries the new choice"),
                    () -> assertEquals("D-0002", correction.orElseThrow().ref(),
                            "the correction names the new decision"),
                    () -> assertTrue(new DecisionLog(sameJournal).read().records().stream()
                                    .noneMatch(line -> line.event() == DecisionRecord.Event.CORRECTED),
                            "the same choice adds no correction"));
        }

        @Test
        @DisplayName("a revisit is compared once per set for the first part only")
        void revisitComparesFirstPartOnly() {
            var journal = seedTwoQuestionRevisit("record-revisit-set");

            var result = adjudicateTwo(journal, "alpha", "beta");
            var decisions = new DecisionLog(journal).read().records();

            assertAll("A revisit compares only the first part",
                    () -> assertTrue(result.recorded(), "the set is recorded in the log"),
                    () -> assertTrue(decisions.stream().noneMatch(line -> line.event() == DecisionRecord.Event.CORRECTED),
                            "no answered_differently correction is added"),
                    () -> assertEquals(2, decisions.stream()
                            .filter(line -> line.event() == DecisionRecord.Event.DECIDED
                                    && "question.adjudicate".equals(line.decisionPoint()))
                            .count(), "the set records two decided lines"));
        }

        @Test
        @DisplayName("a set whose first question is decided differently adds exactly one correction")
        void firstQuestionDifferentAddsOneCorrection() {
            var journal = seedTwoQuestionRevisit("record-revisit-first");

            var result = adjudicateTwo(journal, "beta", "alpha");
            var corrections = new DecisionLog(journal).read().records().stream()
                    .filter(line -> line.event() == DecisionRecord.Event.CORRECTED).toList();

            assertAll("The first differing question adds one correction",
                    () -> assertTrue(result.recorded(), "the set is recorded in the log"),
                    () -> assertEquals(1, corrections.size(), "exactly one correction is appended"),
                    () -> assertEquals("D-0001", corrections.getFirst().decisionId(),
                            "the correction names the revisited decision"),
                    () -> assertEquals(Cause.ANSWERED_DIFFERENTLY, corrections.getFirst().cause(),
                            "the cause is answered_differently"),
                    () -> assertEquals("beta", corrections.getFirst().choice(),
                            "the correction carries the first part's choice"));
        }

        @Test
        @DisplayName("a set where both questions differ adds exactly one correction")
        void bothQuestionsDifferentAddOneCorrection() {
            var journal = seedTwoQuestionRevisit("record-revisit-both");

            var result = adjudicateTwo(journal, "beta", "beta");
            var corrections = new DecisionLog(journal).read().records().stream()
                    .filter(line -> line.event() == DecisionRecord.Event.CORRECTED).toList();

            assertAll("Both differing questions add one correction",
                    () -> assertTrue(result.recorded(), "the set is recorded in the log"),
                    () -> assertEquals(1, corrections.size(), "exactly one correction is appended"));
        }

        @Test
        @DisplayName("a later adjudication of the same question taking another choice appends a reverted correction")
        void revertedCorrection() {
            var journal = scopeWithAsked("record-reverted",
                    asked(QuorumFixtures.QUESTION, QuorumFixtures.QUESTION, null, "phase-4-plan"));
            seedStandingDecision(journal, "D-0001", "question.adjudicate", "alpha");
            var part = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
            var request = AdjudicationRecord.Request.builder().questionSet(QuorumFixtures.QUESTION).revision(1)
                    .declarations(List.of(applied(QuorumFixtures.QUESTION, part,
                            QuorumFixtures.quorum(ROLES, 90))))
                    .outcome(decided(vote(QuorumFixtures.QUESTION, part, "beta", 95, 96)))
                    .factsDigest("a".repeat(64)).evidenceUris(List.of()).build();

            try (var lock = LockDoubles.holdingEverything()) {
                lock.acquire(journal.lockKey());
                var transaction = ScopeTransaction.open(lock, journal, event -> {
                }, CLOCK);
                assertTrue(AdjudicationRecord.write(transaction, decisionScope(journal), request, CLOCK)
                        .recorded(), "the later adjudication is recorded");
                transaction.commit();
            }

            var decisions = new DecisionLog(journal).read().records();
            var correction = decisions.stream().filter(line -> line.event() == DecisionRecord.Event.CORRECTED)
                    .findFirst();
            assertAll("A later different choice reverts the earlier adjudication",
                    () -> assertTrue(correction.isPresent(), "a correction line is appended"),
                    () -> assertEquals(Cause.REVERTED, correction.orElseThrow().cause(),
                            "the cause is reverted"),
                    () -> assertEquals("D-0001", correction.orElseThrow().decisionId(),
                            "the correction names the earlier decision"),
                    () -> assertEquals("beta", correction.orElseThrow().choice(),
                            "the correction carries the new choice"));
        }

        private JournalScope seedTwoQuestionRevisit(String planId) {
            var journal = scopeWithAsked(planId,
                    asked(QuorumFixtures.QUESTION, QuorumFixtures.QUESTION,
                            QuorumFixtures.decisionWithRevisits("D-0001"), "phase-4-plan"),
                    asked(QuorumFixtures.SECOND_QUESTION, QuorumFixtures.QUESTION, null, "phase-4-plan"));
            seedStandingDecision(journal, "D-0001", "question.answer", "alpha");
            return journal;
        }

        private AdjudicationRecord.Result adjudicateTwo(JournalScope journal, String firstChoice, String secondChoice) {
            var first = QuorumFixtures.onePart(QuorumFixtures.QUESTION, firstChoice);
            var second = QuorumFixtures.onePart(QuorumFixtures.SECOND_QUESTION, secondChoice);
            var outcome = decided(vote(QuorumFixtures.QUESTION, first, firstChoice, 95, 96),
                    vote(QuorumFixtures.SECOND_QUESTION, second, secondChoice, 95, 96));
            var request = AdjudicationRecord.Request.builder().questionSet(QuorumFixtures.QUESTION).revision(1)
                    .declarations(List.of(
                            applied(QuorumFixtures.QUESTION, first, QuorumFixtures.quorum(ROLES, 90)),
                            applied(QuorumFixtures.SECOND_QUESTION, second, QuorumFixtures.quorum(ROLES, 90))))
                    .outcome(outcome).factsDigest("a".repeat(64)).evidenceUris(List.of()).build();
            try (var lock = LockDoubles.holdingEverything()) {
                lock.acquire(journal.lockKey());
                var transaction = ScopeTransaction.open(lock, journal, event -> {
                }, CLOCK);
                var result = AdjudicationRecord.write(transaction, decisionScope(journal), request, CLOCK);
                if (result.recorded()) {
                    transaction.commit();
                }
                return result;
            }
        }

        private AdjudicationRecord.Result adjudicateRevisited(JournalScope journal, String choice) {
            var part = QuorumFixtures.onePart(QuorumFixtures.QUESTION, choice);
            var request = AdjudicationRecord.Request.builder().questionSet(QuorumFixtures.QUESTION).revision(1)
                    .declarations(List.of(applied(QuorumFixtures.QUESTION, part,
                            QuorumFixtures.quorum(ROLES, 90))))
                    .outcome(decided(vote(QuorumFixtures.QUESTION, part, choice, 95, 96)))
                    .factsDigest("a".repeat(64)).evidenceUris(List.of()).build();
            try (var lock = LockDoubles.holdingEverything()) {
                lock.acquire(journal.lockKey());
                var transaction = ScopeTransaction.open(lock, journal, event -> {
                }, CLOCK);
                var result = AdjudicationRecord.write(transaction, decisionScope(journal), request, CLOCK);
                if (result.recorded()) {
                    transaction.commit();
                }
                return result;
            }
        }
    }

    @Nested
    @DisplayName("Escalated sets")
    class EscalatedSets {

        @Test
        @DisplayName("a mixed set is recorded whole with the set's reason and its own votes per question")
        void mixedSetEscalatedWhole() {
            var first = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
            var second = QuorumFixtures.onePart(QuorumFixtures.SECOND_QUESTION, "alpha");
            var journal = scopeWithAsked("record-mixed",
                    asked(QuorumFixtures.QUESTION, QuorumFixtures.QUESTION, null, "phase-4-plan"),
                    asked(QuorumFixtures.SECOND_QUESTION, QuorumFixtures.QUESTION, null, "phase-4-plan"));
            var outcome = QuorumRule.decide(List.of(
                    vote(QuorumFixtures.QUESTION, first, "alpha", 95, 96),
                    QuorumRule.QuestionVote.builder().questionId(QuorumFixtures.SECOND_QUESTION).part(second)
                            .score(90).revision(1).listedRoles(ROLES)
                            .ballots(List.of(ballot("quorum-a", "alpha", 95),
                                    ballot("quorum-b", "beta", 95))).build()), null);
            var request = AdjudicationRecord.Request.builder().questionSet(QuorumFixtures.QUESTION).revision(1)
                    .declarations(List.of(
                            applied(QuorumFixtures.QUESTION, first, QuorumFixtures.quorum(ROLES, 90)),
                            applied(QuorumFixtures.SECOND_QUESTION, second,
                                    QuorumFixtures.quorum(ROLES, 90))))
                    .outcome(outcome).factsDigest("a".repeat(64)).evidenceUris(List.of()).build();

            try (var lock = LockDoubles.holdingEverything()) {
                lock.acquire(journal.lockKey());
                var transaction = ScopeTransaction.open(lock, journal, event -> {
                }, CLOCK);
                assertTrue(AdjudicationRecord.write(transaction, decisionScope(journal), request, CLOCK)
                        .recorded(), "the escalated set is recorded");
                transaction.commit();
            }

            var decisions = new DecisionLog(journal).read().records();
            var questionLog = new QuestionLog(journal).read();
            assertAll("The escalated set is recorded whole",
                    () -> assertEquals(2, decisions.size(), "one record per question"),
                    () -> assertTrue(decisions.stream().allMatch(decision ->
                                    "disagreement".equals(decision.reason())),
                            "every question carries the set's escalated reason"),
                    () -> assertTrue(decisions.stream().allMatch(decision -> decision.choice() == null),
                            "an escalated record carries no choice"),
                    () -> assertTrue(decisions.stream().allMatch(decision ->
                                    decision.decider().kind() == DeciderKind.QUORUM),
                            "the quorum decider carries the votes taken"),
                    () -> assertTrue(questionLog.of(QuorumFixtures.QUESTION).stream()
                                    .noneMatch(line -> line.event() == QuestionEvent.ANSWERED),
                            "an escalated question stays open"),
                    () -> assertEquals(1, questionLog.of(QuorumFixtures.QUESTION).stream()
                                    .filter(line -> line.event() == QuestionEvent.ADJUDICATED).count(),
                            "the first question gets its adjudicated line"));
        }

        @Test
        @DisplayName("an escalation of the check without votes is a server_rule adjudicate.check record")
        void checkEscalationIsServerRule() {
            var part = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
            var journal = scopeWithAsked("record-check-escalation",
                    asked(QuorumFixtures.QUESTION, QuorumFixtures.QUESTION, null, "phase-4-plan"));
            var ask = new DecisionDeclaration.Ask(new SourceLocation("adjudicate-decisions.pmwf", 16, 1));
            var outcome = QuorumRule.Escalated.builder().reason(AdjudicationUnit.KIND_ASK)
                    .questions(List.of(new QuestionResult(QuorumFixtures.QUESTION, List.of(), null)))
                    .questionId(QuorumFixtures.QUESTION).detail("the kind is ask").build();
            var request = AdjudicationRecord.Request.builder().questionSet(QuorumFixtures.QUESTION).revision(1)
                    .declarations(List.of(applied(QuorumFixtures.QUESTION, part, ask))).outcome(outcome)
                    .factsDigest(null).evidenceUris(List.of()).build();

            try (var lock = LockDoubles.holdingEverything()) {
                lock.acquire(journal.lockKey());
                var transaction = ScopeTransaction.open(lock, journal, event -> {
                }, CLOCK);
                assertTrue(AdjudicationRecord.write(transaction, decisionScope(journal), request, CLOCK)
                        .recorded(), "the check escalation is recorded");
                transaction.commit();
            }

            var recordedDecision = new DecisionLog(journal).read().records().getFirst();
            assertAll("A check escalation is a server_rule record",
                    () -> assertEquals(DeciderKind.SERVER_RULE, recordedDecision.decider().kind(),
                            "the decider kind is server_rule"),
                    () -> assertEquals("adjudicate.check", recordedDecision.decider().rule(),
                            "the rule is adjudicate.check"),
                    () -> assertEquals(AdjudicationUnit.KIND_ASK, recordedDecision.reason(),
                            "the reason is kind_ask"),
                    () -> assertNull(recordedDecision.choice(), "the escalated record carries no choice"),
                    () -> assertNull(recordedDecision.declarationDigest(),
                            "an ask declaration has no quorum digest"));
        }
    }

    private JournalScope seedQuestionAnswer(String planId) {
        var journal = scopeWithAsked(planId,
                asked(QuorumFixtures.QUESTION, QuorumFixtures.QUESTION, QuorumFixtures.decisionWithRevisits("D-0001"),
                        "phase-4-plan"));
        seedStandingDecision(journal, "D-0001", "question.answer", "alpha");
        return journal;
    }

    private void seedStandingDecision(JournalScope journal, String decisionId, String point, String choice) {
        try (var lock = LockDoubles.holdingEverything()) {
            lock.acquire(journal.lockKey());
            var transaction = ScopeTransaction.open(lock, journal, event -> {
            }, CLOCK);
            var allocated = new DecisionLog(journal).allocateDecisionId(transaction);
            if (!allocated.equals(decisionId)) {
                throw new IllegalStateException("the fixture allocation should be " + decisionId);
            }
            var decisionRecord = DecisionRecord.builder().event(DecisionRecord.Event.DECIDED).decisionId(decisionId)
                    .decisionPoint(point).stateId("decision.record")
                    .subject(new Subject(SubjectKind.QUESTION, QuorumFixtures.QUESTION))
                    .decisionKind(DecisionRecord.DecisionKind.APPROACH)
                    .decider(Decider.builder().kind(DeciderKind.OPERATOR)
                            .channel(DecisionRecord.Channel.CLI).answer(DecisionRecord.AnswerKind.CHOSEN)
                            .afterChat(false).build())
                    .evidence(new Evidence(null, List.of())).options(null).confidence(null)
                    .measurements(List.of()).choice(choice).reason(null).rationale(null).headSha(null).follows(null)
                    .at(QuorumFixtures.AT).build();
            var refusal = new DecisionLog(journal).append(transaction, decisionRecord);
            if (refusal.isPresent()) {
                throw new IllegalStateException("fixture decision refused: " + refusal.get());
            }
            transaction.commit();
        }
    }
}
