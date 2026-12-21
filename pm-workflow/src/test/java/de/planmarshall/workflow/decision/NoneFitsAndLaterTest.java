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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.DecisionVote;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.decision.AdjudicationUnit.AppliedDeclaration;
import de.planmarshall.workflow.decision.AdjudicationUnit.DeclarationSource;
import de.planmarshall.workflow.decision.QuorumAvailability.ListedRole;
import de.planmarshall.workflow.decision.QuorumRule.Ballot;
import de.planmarshall.workflow.hypermedia.AnswerFact;
import de.planmarshall.workflow.question.QuestionBound;
import de.planmarshall.workflow.question.QuestionBound.Axis;
import de.planmarshall.workflow.question.QuestionBound.Key;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * <em>None fits</em> and <em>later</em> (Model Work § The Decision Structure; State Catalogue § {@code decision.answer},
 * § {@code decision.announce}). The state ids, the answer {@code none_fits}, the question and task id forms and the
 * envelope text are the contract of the catalogue and the store; the other values are generated. The decision-log
 * half of the record-path tests is asserted on a decision log written by the production path
 * ({@link AdjudicationRecord#write}) and commits the quorum revision, so an appended decision-log line would change
 * its bytes.
 */
// S5778 presumes a checked exception; the refusals here are unchecked IllegalArgumentException.
@SuppressWarnings("java:S5778")
@EnableGeneratorController
@DisplayName("None fits and later")
class NoneFitsAndLaterTest {

    private static final Instant AT = Instant.parse("2026-12-18T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);
    private static final String RATIONALE = Generators.letterStrings(10, 40).next();
    private static final List<String> ROLES = List.of("quorum-a", "quorum-b");

    @TempDir
    Path root;

    @Test
    @DisplayName("none fits is offered by a role that can ask anew or a quorum that can vote again")
    void noneFitsOfferedByTheTwoConditions() {
        assertAll("The two conditions offer none fits",
                () -> assertTrue(NoneFitsAndLater.noneFitsOffered(true, false, false),
                        "a role that can ask anew offers none fits"),
                () -> assertTrue(NoneFitsAndLater.noneFitsOffered(false, true, false),
                        "a quorum that can vote again offers none fits"),
                () -> assertFalse(NoneFitsAndLater.noneFitsOffered(false, false, false),
                        "no role and no quorum refuses none fits"),
                () -> assertFalse(NoneFitsAndLater.noneFitsOffered(false, true, true),
                        "a quorum that voted again already refuses none fits"));
    }

    @Test
    @DisplayName("a worker's none fits answer is carried in facts.answers with its ask link state")
    void workersNoneFitsFactAndAskLink() {
        var questionText = Generators.letterStrings(12, 40).next();
        var note = Generators.letterStrings(5, 30).next();
        var bound = new QuestionBound();
        var entry = new Key(Axis.STATE_ENTRY, CoreGenerators.lowerCaseWords(3, 10).next());
        var planTask = new Key(Axis.PLAN_TASK, "TASK-001");
        bound.count(entry, planTask);
        bound.count(entry, planTask);

        var withinBound = NoneFitsAndLater.workerContinues("Q-001", "TASK-001", questionText, note, true,
                NoneFitsAndLater.askOfferedAgain(bound, entry, planTask));
        var stateOnly = NoneFitsAndLater.askOfferedAgain(bound, entry, null);
        bound.count(entry, planTask);
        var boundSpent = NoneFitsAndLater.askOfferedAgain(bound, entry, planTask);

        assertAll("The continuing task carries none fits in facts.answers",
                () -> assertEquals(AnswerFact.Kind.NONE_FITS, withinBound.fact().kind(),
                        "the fact kind is none fits"),
                () -> assertEquals("none_fits", withinBound.fact().branchKey(),
                        "the branch key is none_fits"),
                () -> assertEquals(note, withinBound.fact().text(), "the fact carries the note"),
                () -> assertEquals(1, withinBound.answers().items().size(), "the answer fact is carried"),
                () -> assertTrue(withinBound.askOfferedAgain(), "the ask link is offered within the bound"),
                () -> assertFalse(boundSpent, "the ask link is withheld once the bound is spent"),
                () -> assertTrue(stateOnly, "the state entry bound still offers the ask link"));
    }

    @Test
    @DisplayName("a quorum's none fits writes the new revision the quorum votes on")
    void quorumNoneFitsRevises() throws Exception {
        var project = CoreGenerators.lowerCaseWords(3, 10).next();
        var plan = CoreGenerators.lowerCaseWords(3, 10).next();
        var base = root.toRealPath();
        var scope = JournalScope.plan(base, project, plan);
        Files.createDirectories(scope.pathBase());
        Files.createDirectories(scope.journalFile().getParent());
        var decision = decision();
        var envelope = "{}";
        var first = asked("Q-001", "Q-001", envelope, decision);
        var second = asked("Q-002", "Q-001", envelope, null);
        var log = new QuestionLog(scope);
        try (var lock = LockDoubles.holdingEverything()) {
            lock.acquire(scope.lockKey());
            var write = ScopeTransaction.open(lock, scope, event -> {
            }, CLOCK);
            log.ask(write, List.of(first, second));
            write.commit();
        }
        var revision = NoneFitsAndLater.quorumRevision(List.of(first, second), 1, decision, true, false,
                AT.plusSeconds(1));

        try (var lock = LockDoubles.holdingEverything()) {
            lock.acquire(scope.lockKey());
            var write = ScopeTransaction.open(lock, scope, event -> {
            }, CLOCK);
            log.revise(write, revision.lines());
            write.commit();
        }
        var lines = log.read();

        assertAll("The new revision is written for the quorum",
                () -> assertEquals("decision.record", revision.stateId(), "the answer enters the record state"),
                () -> assertEquals(2, revision.revision(), "the new revision is the current plus one"),
                () -> assertEquals(QuestionEvent.REVISED, lines.current("Q-001").orElseThrow().event(),
                        "the first part carries the revised line"),
                () -> assertEquals(2, lines.current("Q-001").orElseThrow().revision(),
                        "the first part carries the new revision"),
                () -> assertEquals(2, lines.current("Q-002").orElseThrow().revision(),
                        "the second part carries the new revision"),
                () -> assertEquals(decision, lines.current("Q-001").orElseThrow().decision(),
                        "the decision rides on the first question only"),
                () -> assertNull(lines.current("Q-002").orElseThrow().decision(),
                        "the second part carries no decision"));
    }

    @Test
    @DisplayName("later reports announce and an open decision with no line")
    void laterResultDescribesOpenDecision() {
        var later = NoneFitsAndLater.later();

        assertAll("Later reports what it returns",
                () -> assertEquals("decision.announce", later.stateId(), "later returns to announce"),
                () -> assertTrue(later.decisionOpen(), "the decision stays open"),
                () -> assertTrue(later.lines().isEmpty(), "later reports no line"));
    }

    @Test
    @DisplayName("the record path consuming later stages no line and leaves the question log and the decision log unchanged")
    void laterConsumedByRecordPathChangesNoLog() throws Exception {
        var plan = CoreGenerators.lowerCaseWords(3, 10).next();
        var scope = scopeWithAdjudicationAndOpenQuestion(plan);
        var questionLog = new QuestionLog(scope);
        var decisionLog = new DecisionLog(scope);
        var questionBefore = Files.readAllBytes(questionLog.store());
        var decisionBefore = Files.readAllBytes(decisionLog.store());

        try (var lock = LockDoubles.holdingEverything()) {
            lock.acquire(scope.lockKey());
            var write = ScopeTransaction.open(lock, scope, event -> {
            }, CLOCK);
            var written = NoneFitsAndLater.recordOutcome(write, questionLog, decisionLog, NoneFitsAndLater.later(),
                    AT.plusSeconds(5));
            assertEquals(0, written, "later writes no question line");
            assertThrows(IllegalStateException.class, write::commit,
                    "later stages no target to commit");
        }

        assertAll("The production path consuming later changes neither log",
                () -> assertArrayEquals(questionBefore, Files.readAllBytes(questionLog.store()),
                        "the question log does not change"),
                () -> assertArrayEquals(decisionBefore, Files.readAllBytes(decisionLog.store()),
                        "the decision log does not change"),
                () -> assertEquals(QuestionEvent.ASKED, questionLog.read().current("Q-002").orElseThrow().event(),
                        "the open question stays asked"));
    }

    @Test
    @DisplayName("matched control: the same record path with a quorum none fits revises the question log only")
    void noneFitsConsumedByRecordPathRevisesQuestionLog() throws Exception {
        var plan = CoreGenerators.lowerCaseWords(3, 10).next();
        var scope = scopeWithAdjudicationAndOpenQuestion(plan);
        var questionLog = new QuestionLog(scope);
        var decisionLog = new DecisionLog(scope);
        var decisionBefore = Files.readAllBytes(decisionLog.store());
        var first = questionLog.read().current("Q-002").orElseThrow();
        var revision = NoneFitsAndLater.quorumRevision(List.of(first), 1, decision(), true, false, AT.plusSeconds(5));

        try (var lock = LockDoubles.holdingEverything()) {
            lock.acquire(scope.lockKey());
            var write = ScopeTransaction.open(lock, scope, event -> {
            }, CLOCK);
            var written = NoneFitsAndLater.recordOutcome(write, questionLog, decisionLog, revision,
                    AT.plusSeconds(5));
            assertEquals(1, written, "the none fits outcome writes its revised line");
            write.commit();
        }

        assertAll("The same production path appends the none fits revision",
                () -> assertEquals(QuestionEvent.REVISED, questionLog.read().current("Q-002").orElseThrow().event(),
                        "the question is revised"),
                () -> assertEquals(2, questionLog.read().current("Q-002").orElseThrow().revision(),
                        "the revised line carries revision two"),
                () -> assertArrayEquals(decisionBefore, Files.readAllBytes(decisionLog.store()),
                        "the decision log does not change"));
    }

    private JournalScope scopeWithAdjudicationAndOpenQuestion(String planId) throws Exception {
        var scope = JournalScope.plan(root.toRealPath(), "project-a", planId);
        createScope(scope);
        var questionLog = new QuestionLog(scope);
        ask(scope, questionLog, asked("Q-001", "Q-001", "{}", decision()));
        seedAdjudicationDecision(scope);
        ask(scope, questionLog, asked("Q-002", "Q-002", "{}", decision()));
        return scope;
    }

    private static void ask(JournalScope scope, QuestionLog questionLog, QuestionRecord question) {
        try (var lock = LockDoubles.holdingEverything()) {
            lock.acquire(scope.lockKey());
            var write = ScopeTransaction.open(lock, scope, event -> {
            }, CLOCK);
            var refusal = questionLog.ask(write, List.of(question));
            if (refusal.isPresent()) {
                throw new IllegalStateException("fixture ask refused: " + refusal.get());
            }
            write.commit();
        }
    }

    private static void seedAdjudicationDecision(JournalScope scope) {
        var part = QuorumFixtures.onePart("Q-001", "alpha");
        var listed = new ArrayList<ListedRole>();
        var ballots = new ArrayList<Ballot>();
        for (var index = 0; index < ROLES.size(); index++) {
            var name = ROLES.get(index);
            var model = "model-" + CoreGenerators.lowerCaseWords(2, 8).next();
            listed.add(new ListedRole(name, QuorumFixtures.readOnly(name, model)));
            ballots.add(ballot(name, model, index + 1));
        }
        var declaration = new AppliedDeclaration("Q-001", part,
                QuorumFixtures.quorum(ROLES, 90), DeclarationSource.compiled("adjudicate.decisions"),
                List.copyOf(listed));
        var outcome = QuorumRule.decide(List.of(QuorumRule.QuestionVote.builder().questionId("Q-001").part(part)
                .score(90).revision(1).listedRoles(ROLES).ballots(List.copyOf(ballots)).build()), null);
        var request = AdjudicationRecord.Request.builder().questionSet("Q-001").revision(1)
                .declarations(List.of(declaration)).outcome(outcome).factsDigest("a".repeat(64))
                .evidenceUris(List.of()).build();
        try (var lock = LockDoubles.holdingEverything()) {
            lock.acquire(scope.lockKey());
            var write = ScopeTransaction.open(lock, scope, event -> {
            }, CLOCK);
            var result = AdjudicationRecord.write(write, new DecisionScopes.Scope(scope, null, "project-a"), request,
                    CLOCK);
            if (!result.recorded()) {
                throw new IllegalStateException("fixture adjudication refused");
            }
            write.commit();
        }
    }

    private static Ballot ballot(String role, String model, int sequence) {
        return Ballot.builder().role(role).asker(false).harness("opencode").model(model)
                .queueTaskId("qt-%016x".formatted(sequence))
                .taskOutcome(DecisionVote.Outcome.SUBMITTED).revision(1)
                .choice(new QuorumRule.Option("alpha")).confidence(95).rationale(RATIONALE).build();
    }

    @Test
    @DisplayName("none fits is refused where no role can ask anew or the quorum cannot vote again")
    void noneFitsConditionsEnforcedWhereProduced() {
        var decision = decision();
        var asked = asked("Q-001", "Q-001", "{}", decision);
        var questionText = Generators.letterStrings(10, 30).next();

        assertAll("The none-fits conditions hold where the acts are produced",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> NoneFitsAndLater.workerContinues("Q-001", null, questionText, null, false, true),
                        "a worker without a role that asks anew gets no none fits"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> NoneFitsAndLater.quorumRevision(List.of(asked), 1, decision, false, false, AT),
                        "no quorum declared offers no quorum revision"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> NoneFitsAndLater.quorumRevision(List.of(asked), 1, decision, true, true, AT),
                        "a quorum that voted again already offers no second revision"));
    }

    private static QuestionRecord.Decision decision() {
        return new QuestionRecord.Decision(Generators.letterStrings(5, 20).next(),
                Generators.letterStrings(5, 20).next(), Generators.letterStrings(10, 30).next(), List.of(),
                QuestionRecord.Reversibility.COSTLY);
    }

    private static void createScope(JournalScope scope) throws IOException {
        Files.createDirectories(scope.pathBase());
        Files.createDirectories(scope.journalFile().getParent());
        var status = WorkflowStatus.builder().scopeType(scope.type()).scopeId(scope.scopeId())
                .phase("phase-4-plan").state("plan.await").callStack(List.of()).policyCounters(Map.of())
                .waiverRequests(List.of()).retryCounters(RetryCounters.empty()).activeJobs(Map.of())
                .activeTasks(Map.of()).createdAt(AT).phaseEnteredAt(AT).updatedAt(AT).retained(Map.of()).build();
        var store = new WorkflowStatusStore(scope);
        Files.createDirectories(store.store().getParent());
        Files.write(store.store(), WorkflowStatusCodec.write(status));
    }

    private static QuestionRecord asked(String questionId, String questionSet, String envelope,
            QuestionRecord.@Nullable Decision decision) {
        var builder = QuestionRecord.builder().event(QuestionEvent.ASKED).questionId(questionId)
                .questionClass(QuestionRecord.QuestionClass.CLARIFICATION).origin(QuestionRecord.Origin.SERVER)
                .sourceEntity("none-fits-test").questionSet(questionSet).revision(1).envelope(envelope).at(AT);
        if (decision != null) {
            builder.decision(decision);
        }
        return builder.build();
    }
}
