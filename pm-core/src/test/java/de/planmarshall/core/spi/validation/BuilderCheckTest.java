/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi.validation;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.spi.validation.BuilderCheck.Accepted;
import de.planmarshall.core.spi.validation.BuilderCheck.AwaitingAnswers;
import de.planmarshall.core.spi.validation.BuilderCheck.Continue;
import de.planmarshall.core.spi.validation.BuilderCheck.Question;
import de.planmarshall.core.spi.validation.BuilderCheck.Refused;
import de.planmarshall.core.spi.validation.BuilderCheck.Sort;
import de.planmarshall.core.spi.validation.BuilderCheck.Submission;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.core.store.IntentRecord.Constraint;
import de.planmarshall.core.store.IntentRecord.ConstraintSource;
import de.planmarshall.core.store.IntentRecord.Criterion;
import de.planmarshall.core.store.IntentRecord.CriterionKind;
import de.planmarshall.core.store.IntentRecord.Decision;
import de.planmarshall.core.store.IntentRecord.NonGoal;
import de.planmarshall.core.store.IntentRecord.SourceClaim;
import de.planmarshall.core.store.IntentRecord.VerifiedBy;

@EnableGeneratorController
@DisplayName("The builder check's submission")
class BuilderCheckTest {

    // static: arbitrary question text within the bound, only carried through the submission.
    private static final String OPERATOR_QUESTION = Generators.letterStrings(20, 60).next();
    // static: arbitrary question text within the bound, only carried through the submission.
    private static final String MINOR_QUESTION = Generators.letterStrings(10, 40).next();
    // static: arbitrary decision text within the bound, only carried through the submission.
    private static final String MINOR_DECISION = Generators.letterStrings(10, 40).next();
    // static: arbitrary question text within the bound, only carried through the submission.
    private static final String ANSWERED_QUESTION = Generators.letterStrings(10, 40).next();
    // static: arbitrary text within the record's bound, only carried through the record.
    private static final String WHY = Generators.letterStrings(20, 60).next();
    // static: arbitrary text within the record's bound, only carried through the record.
    private static final String GOAL = Generators.letterStrings(10, 40).next();
    // static: arbitrary text within the record's bound, only carried through the record.
    private static final String NON_GOAL = Generators.letterStrings(5, 40).next();
    // static: arbitrary text within the record's bound, only carried through the record.
    private static final String CONSTRAINT = Generators.letterStrings(5, 40).next();
    // static: arbitrary text within the record's bound, only carried through the record.
    private static final String DECISION = Generators.letterStrings(5, 40).next();
    // static: arbitrary option text, only carried through the decision; duplicates are allowed.
    private static final String OPTION = Generators.letterStrings(5, 20).next();
    // static: arbitrary option text, only carried through the decision; duplicates are allowed.
    private static final String OTHER_OPTION = Generators.letterStrings(5, 20).next();
    // static: arbitrary claim text, only carried through the source claim.
    private static final String CLAIM = Generators.letterStrings(5, 40).next();
    // static: arbitrary claim text, only carried through the source claim.
    private static final String OTHER_CLAIM = Generators.letterStrings(5, 40).next();

    @DisplayName("A question about a constraint is always the operator's")
    @Test
    void constraintQuestionIsTheOperators() {
        var question = new Question(Sort.OPERATOR, OPERATOR_QUESTION, List.of("CN-1", "AC-1"), null);
        var accepted = assertInstanceOf(Accepted.class,
                BuilderCheck.validate(new Submission(List.of(question)), intentRecord()),
                "the operator question about CN-1 is accepted");
        assertEquals(List.of(question), accepted.operatorQuestions(),
                "the accepted round holds exactly the one operator question");
    }

    @DisplayName("A minor question that names a constraint is refused")
    @Test
    void minorQuestionAboutConstraintIsRefused() {
        var question = new Question(Sort.MINOR, MINOR_QUESTION, List.of("CN-1"), MINOR_DECISION);
        var refused = assertInstanceOf(Refused.class,
                BuilderCheck.validate(new Submission(List.of(question)), intentRecord()),
                "a minor question naming CN-1 is refused");
        assertTrue(refused.detail().contains("CN-1"), "the refusal names the constraint CN-1");
    }

    @DisplayName("A minor question that names two criteria is refused")
    @Test
    void minorQuestionAboutTwoCriteriaIsRefused() {
        var question = new Question(Sort.MINOR, MINOR_QUESTION, List.of("AC-1", "AC-2"), MINOR_DECISION);
        assertInstanceOf(Refused.class, BuilderCheck.validate(new Submission(List.of(question)), intentRecord()),
                "a minor question naming two criteria is refused");
    }

    @DisplayName("The builder's own call becomes a model decision of the record")
    @Test
    void minorCallBecomesModelDecision() {
        var question = new Question(Sort.MINOR, MINOR_QUESTION, List.of("AC-1"), MINOR_DECISION);
        var accepted = assertInstanceOf(Accepted.class,
                BuilderCheck.validate(new Submission(List.of(question)), intentRecord()),
                "the builder's minor call is accepted");
        var decision = accepted.intentRecord().choices().getLast();
        assertEquals("DC-2", decision.id(), "the builder's call takes the next decision id");
        assertEquals(DeciderKind.ROLE, decision.decider(), "the decision is attributed to the builder role");
        assertTrue(decision.text().startsWith("from the builder check:"),
                "the decision text is prefixed as a builder call");
        assertFalse(accepted.operatorQuestions().contains(question),
                "the minor call is not an operator question");
    }

    @DisplayName("An answered question names exactly one item the record holds")
    @Test
    void answeredQuestionNamesOneHeldItem() {
        var answered = new Question(Sort.ANSWERED, ANSWERED_QUESTION, List.of("AC-1"), null);
        assertInstanceOf(Accepted.class, BuilderCheck.validate(new Submission(List.of(answered)), intentRecord()),
                "an answered question naming one held item is accepted");

        var unknown = new Question(Sort.ANSWERED, ANSWERED_QUESTION, List.of("AC-9"), null);
        assertTrue(assertInstanceOf(Refused.class,
                        BuilderCheck.validate(new Submission(List.of(unknown)), intentRecord()),
                        "an answered question naming AC-9 is refused").detail().contains("AC-9"),
                "the refusal names the unknown criterion AC-9");

        var two = new Question(Sort.ANSWERED, ANSWERED_QUESTION, List.of("AC-1", "AC-2"), null);
        assertInstanceOf(Refused.class, BuilderCheck.validate(new Submission(List.of(two)), intentRecord()),
                "an answered question naming two items is refused");
    }

    @DisplayName("The facts carry the intent record only")
    @Test
    void factsCarryTheRecordOnly() {
        var facts = BuilderCheck.facts(intentRecord());
        assertEquals(List.of("intent_record"), List.copyOf(facts.keySet()), "the facts hold the intent record alone");
        assertInstanceOf(IntentRecord.class, facts.get("intent_record"), "the fact is the intent record");
        assertFalse(facts.containsKey("capability_index"), "the facts carry no capability index");
        assertFalse(facts.containsKey("request"), "the facts carry no request document");
        assertFalse(facts.containsKey("original_input"), "the facts carry no original input");
        assertFalse(facts.containsKey("clarifications"), "the facts carry no clarifications");
    }

    @DisplayName("A minor decision too long for the record is refused, not thrown")
    @Test
    void refusesOverlongMinorDecision() {
        var question = new Question(Sort.MINOR, MINOR_QUESTION, List.of("AC-1"), "x".repeat(401));
        var refused = assertInstanceOf(Refused.class,
                BuilderCheck.validate(new Submission(List.of(question)), intentRecord()),
                "a minor decision beyond the record bound is refused");
        assertTrue(refused.detail().contains("longer"), "the refusal names the overlong decision");
    }

    @DisplayName("A question's text is bounded")
    @Test
    void questionIsBounded() {
        assertThrows(IllegalArgumentException.class,
                () -> new Question(Sort.OPERATOR, "no", List.of(), null),
                "a question text below the bound is refused");
        assertThrows(IllegalArgumentException.class,
                () -> new Question(Sort.MINOR, MINOR_QUESTION, List.of(), "no"),
                "a minor decision text below the bound is refused");
    }

    @DisplayName("A builder that would exceed the decision bound is refused, not thrown")
    @Test
    void refusesMinorCallsBeyondTheDecisionBound() {
        var base = intentRecord();
        var decisions = new ArrayList<Decision>();
        for (var index = 1; index <= 30; index++) {
            decisions.add(new Decision("DC-" + index, Generators.letterStrings(5, 20).next(), List.of(),
                    DeciderKind.ROLE, null, null, null));
        }
        var full = new IntentRecord(base.why(), base.goal(), base.criteria(), base.currentBehaviour(),
                base.repairs(), base.nonGoals(), base.constraints(), decisions, base.assumptions(),
                base.openQuestions(), base.deferred(), base.sourceClaims());
        var question = new Question(Sort.MINOR, MINOR_QUESTION, List.of("AC-1"), MINOR_DECISION);

        var refused = assertInstanceOf(Refused.class,
                BuilderCheck.validate(new Submission(List.of(question)), full),
                "a builder beyond the 30-decision bound is refused");
        assertTrue(refused.detail().contains("more than the 30"),
                "the refusal names the exceeded decision bound");
    }

    @DisplayName("The facts are an immutable map")
    @Test
    void factsAreImmutable() {
        var facts = BuilderCheck.facts(intentRecord());
        assertThrows(UnsupportedOperationException.class,
                () -> facts.put("request", Map.of()), "the facts refuse a further member");
    }

    @Nested
    @DisplayName("Operator question overflow")
    class Routing {

        private static List<Question> operatorQuestions(int count) {
            var questions = new ArrayList<Question>();
            for (var index = 0; index < count; index++) {
                questions.add(new Question(Sort.OPERATOR, Generators.letterStrings(10, 40).next(), List.of("AC-1"),
                        null));
            }
            return questions;
        }

        private static Accepted accepted(List<Question> questions) {
            return assertInstanceOf(Accepted.class,
                    BuilderCheck.validate(new Submission(questions), intentRecord()),
                    "valid operator questions should be accepted");
        }

        @Test
        @DisplayName("Up to four operator questions route to the clarification round while the relaunch is left")
        void questionsRouteToClarificationRound() {
            var questions = operatorQuestions(4);

            var routing = BuilderCheck.route(accepted(questions), 0);

            var round = assertInstanceOf(AwaitingAnswers.class, routing, "the questions should open the round");
            assertAll(
                    () -> assertEquals(questions, round.batch(), "the batch should hold the four questions"),
                    () -> assertTrue(round.openQuestions().isEmpty(), "no question should remain in the facts"),
                    () -> assertTrue(round.facts().isEmpty(), "the round routing contributes no open facts"));
        }

        @Test
        @DisplayName("Operator questions beyond four are kept as builder_open_questions")
        void questionsBeyondFourAreKeptInFacts() {
            var questions = operatorQuestions(6);

            var round = assertInstanceOf(AwaitingAnswers.class, BuilderCheck.route(accepted(questions), 0),
                    "the first four questions should open the round");

            assertAll(
                    () -> assertEquals(questions.subList(0, 4), round.batch(), "the first four form the batch"),
                    () -> assertEquals(questions.subList(4, 6), round.openQuestions(),
                            "the questions beyond four are kept"),
                    () -> assertEquals(Map.of(RefineSubmission.BUILDER_OPEN_QUESTIONS, questions.subList(4, 6)),
                            round.facts(), "the open questions are facts.builder_open_questions"));
        }

        @Test
        @DisplayName("Operator questions after the spent relaunch are kept in the facts and the check continues")
        void questionsAfterSpentRelaunchAreKeptInFacts() {
            var questions = operatorQuestions(2);

            var continued = assertInstanceOf(Continue.class, BuilderCheck.route(accepted(questions), 1),
                    "with the relaunch spent the check should continue");

            assertAll(
                    () -> assertEquals(questions, continued.openQuestions(), "every question is kept in the facts"),
                    () -> assertEquals(Map.of(RefineSubmission.BUILDER_OPEN_QUESTIONS, questions), continued.facts(),
                            "the kept questions are facts.builder_open_questions"));
        }

        @Test
        @DisplayName("No operator questions continue without facts")
        void noQuestionsContinueWithoutFacts() {
            var continued = assertInstanceOf(Continue.class, BuilderCheck.route(accepted(List.of()), 0),
                    "without operator questions the check should continue");

            assertAll(
                    () -> assertTrue(continued.openQuestions().isEmpty(), "no question is kept in facts"),
                    () -> assertTrue(continued.facts().isEmpty(), "no fact is contributed"));
        }

        @Test
        @DisplayName("The routing refuses a relaunch count outside 0 to 1 and an empty or oversized batch")
        void routingRefusesInvalidInput() {
            var accepted = accepted(operatorQuestions(1));
            var empty = List.<Question>of();
            var tooMany = operatorQuestions(5);

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> BuilderCheck.route(accepted, 2),
                            "a relaunch count above one is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> BuilderCheck.route(accepted, -1),
                            "a negative relaunch count is refused"),
                    () -> assertThrows(NullPointerException.class, () -> BuilderCheck.route(null, 0),
                            "an absent accepted outcome is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new AwaitingAnswers(empty, empty),
                            "an empty batch is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new AwaitingAnswers(tooMany, empty),
                            "a batch beyond four parts is refused"));
        }
    }

    private static IntentRecord intentRecord() {
        return new IntentRecord(
                WHY,
                GOAL,
                List.of(new Criterion("AC-1", "WHEN a plan is refined THE system SHALL write the intent record",
                                CriterionKind.NEW, VerifiedBy.TEST),
                        new Criterion("AC-2",
                                "WHEN a plan is refined THE system SHALL CONTINUE TO keep the previous record intact",
                                CriterionKind.UNCHANGED, VerifiedBy.TEST)),
                null,
                null,
                List.of(new NonGoal("NG-1", NON_GOAL)),
                List.of(new Constraint("CN-1", CONSTRAINT, ConstraintSource.OPERATOR, null)),
                List.of(new Decision("DC-1", DECISION, List.of(OPTION, OTHER_OPTION),
                        DeciderKind.ROLE, null, null, null)),
                List.of(), List.of(), List.of(),
                List.of(new SourceClaim(CLAIM, "goal", null),
                        new SourceClaim(OTHER_CLAIM, "CN-1", null)));
    }
}
