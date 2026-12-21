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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.DecisionPart;
import de.planmarshall.core.store.DecisionVote;
import de.planmarshall.core.store.QuestionRecord.AnswerValue;

/**
 * The decision rule of a quorum (Model Work § Decision Rule; {@code PM-WATCH-DISP-45}; deliverable 4): one fixture per
 * escalation reason, the reason order when two hold, a missing vote under unanimous agreement, the score at and below
 * its edge, the asking role's recommendation counted only where listed, the same set or value, and a mixed set
 * delivered whole.
 */
@EnableGeneratorController
@DisplayName("Quorum rule")
class QuorumRuleTest {

    private static final List<String> ROLES = List.of("quorum-a", "quorum-b");
    private static final String RATIONALE = Generators.letterStrings(10, 40).next();

    private static long sequence = 0;

    private static String nextTaskId() {
        sequence++;
        return "qt-%016x".formatted(sequence);
    }

    private static QuorumRule.Ballot ballot(String role, String option, int confidence) {
        return QuorumRule.Ballot.builder().role(role).asker(false).harness("opencode").model("model-" + role)
                .queueTaskId(nextTaskId()).taskOutcome(DecisionVote.Outcome.SUBMITTED).revision(1)
                .choice(new QuorumRule.Option(option)).confidence(confidence).rationale(RATIONALE)
                .build();
    }

    private static QuorumRule.Ballot choiceBallot(String role, QuorumRule.Choice choice, int confidence) {
        return QuorumRule.Ballot.builder().role(role).asker(false).harness("opencode").model("model-" + role)
                .queueTaskId(nextTaskId()).taskOutcome(DecisionVote.Outcome.SUBMITTED).revision(1).choice(choice)
                .confidence(confidence).rationale(RATIONALE).build();
    }

    private static QuorumRule.Ballot lost(String role) {
        return QuorumRule.Ballot.builder().role(role).asker(false).harness("opencode").model("model-" + role)
                .queueTaskId(nextTaskId()).taskOutcome(DecisionVote.Outcome.LOST).revision(1).choice(null)
                .confidence(null).rationale(null).build();
    }

    private static QuorumRule.QuestionVote question(String questionId, DecisionPart part, int score,
            List<String> roles, QuorumRule.Ballot... ballots) {
        return QuorumRule.QuestionVote.builder().questionId(questionId).part(part).score(score).revision(1)
                .listedRoles(roles).ballots(List.of(ballots)).build();
    }

    private static QuorumRule.QuestionVote question(DecisionPart part, int score, QuorumRule.Ballot... ballots) {
        return question(part.questionId(), part, score, ROLES, ballots);
    }

    @Nested
    @DisplayName("Decided")
    class Decided {

        @Test
        @DisplayName("the set is decided when every listed role picks the same option at least at the score")
        void agreedAtTheScore() {
            var part = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
            var outcome = QuorumRule.decide(
                    List.of(question(part, 90, ballot("quorum-a", "beta", 90), ballot("quorum-b", "beta", 90))),
                    null);

            var decided = assertInstanceOf(QuorumRule.Decided.class, outcome, "the quorum decides the set");
            assertAll("The agreed option is decided at the score edge",
                    () -> assertEquals(new QuorumRule.Option("beta"),
                            decided.questions().getFirst().agreedChoice(),
                            "both roles agreed on beta"),
                    () -> assertEquals(2, decided.questions().getFirst().ballots().size(),
                            "both votes are carried"));
        }

        @Test
        @DisplayName("the same set of options in another order and the same value are the same choice")
        void sameSetAndSameValue() {
            var several = QuorumFixtures.severalPart(QuorumFixtures.QUESTION, "alpha");
            var severalOutcome = QuorumRule.decide(List.of(question(several, 90,
                    choiceBallot("quorum-a", new QuorumRule.Options(List.of("gamma", "alpha")), 95),
                    choiceBallot("quorum-b", new QuorumRule.Options(List.of("alpha", "gamma")), 95))), null);
            var value = QuorumFixtures.valuePart(QuorumFixtures.SECOND_QUESTION);
            var valueOutcome = QuorumRule.decide(List.of(question(value, 90,
                    choiceBallot("quorum-a", new QuorumRule.Value(new AnswerValue.Numeric(new BigDecimal("3"))), 95),
                    choiceBallot("quorum-b", new QuorumRule.Value(new AnswerValue.Numeric(new BigDecimal("3.0"))),
                            95))), null);

            assertAll("Sets compare sorted and values numerically",
                    () -> assertEquals(new QuorumRule.Options(List.of("alpha", "gamma")),
                            assertInstanceOf(QuorumRule.Decided.class, severalOutcome,
                                    "the options set should be decided")
                                    .questions().getFirst().agreedChoice(),
                            "the same set in another order is decided"),
                    () -> assertEquals("3", assertInstanceOf(QuorumRule.Decided.class, valueOutcome,
                                    "the numeric value should be decided")
                                    .questions().getFirst().agreedChoice().text(),
                            "the same numeric value is decided"));
        }
    }

    @Nested
    @DisplayName("Escalation reasons")
    class EscalationReasons {

        @Test
        @DisplayName("a lost vote with the other role at 95 escalates role_unavailable, never agreement")
        void lostVoteIsRoleUnavailable() {
            var part = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
            var outcome = QuorumRule.decide(
                    List.of(question(part, 90, ballot("quorum-a", "beta", 95), lost("quorum-b"))), null);

            var escalated = assertInstanceOf(QuorumRule.Escalated.class, outcome, "a lost role escalates");
            var lostVote = escalated.questions().getFirst().ballots().get(1).toDecisionVote();
            assertAll("A missing vote never counts as agreement",
                    () -> assertEquals(QuorumRule.ROLE_UNAVAILABLE, escalated.reason(),
                            "the reason should be role_unavailable"),
                    () -> assertEquals(DecisionVote.Outcome.LOST, lostVote.taskOutcome(),
                            "the lost vote names its task outcome"),
                    () -> assertNull(lostVote.branchKey(), "the lost vote names no branch key"));
        }

        @Test
        @DisplayName("a lost task that retained a choice and confidence still counts as no vote")
        void lostTaskWithRetainedChoiceIsNoVote() {
            var part = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
            var retained = QuorumRule.Ballot.builder().role("quorum-b").asker(false).harness("opencode")
                    .model("model-quorum-b").queueTaskId(nextTaskId()).taskOutcome(DecisionVote.Outcome.LOST)
                    .revision(1).choice(new QuorumRule.Option("beta")).confidence(95).rationale(RATIONALE).build();
            var outcome = QuorumRule.decide(List.of(question(part, 90, ballot("quorum-a", "beta", 95), retained)),
                    null);

            var escalated = assertInstanceOf(QuorumRule.Escalated.class, outcome,
                    "a lost task with a retained choice escalates");
            assertAll("Only a submitted task counts as a vote",
                    () -> assertEquals(QuorumRule.ROLE_UNAVAILABLE, escalated.reason(),
                            "only a submitted task counts as a vote"),
                    () -> assertNull(escalated.questions().getFirst().ballots().get(1).choice(),
                            "the excluded ballot keeps no countable choice"));
        }

        @Test
        @DisplayName("a missing vote under otherwise unanimous agreement escalates role_unavailable")
        void missingVoteUnderUnanimity() {
            var part = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
            var outcome = QuorumRule.decide(List.of(question(part, 90, ballot("quorum-a", "beta", 95))), null);

            var escalated = assertInstanceOf(QuorumRule.Escalated.class, outcome, "a missing vote escalates");
            assertEquals(QuorumRule.ROLE_UNAVAILABLE, escalated.reason(),
                    "a missing vote is role_unavailable under unanimity");
        }

        @Test
        @DisplayName("different options escalate disagreement")
        void disagreement() {
            var part = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
            var outcome = QuorumRule.decide(List.of(question(part, 90, ballot("quorum-a", "alpha", 95),
                    ballot("quorum-b", "beta", 95))), null);

            var escalated = assertInstanceOf(QuorumRule.Escalated.class, outcome, "disagreement escalates");
            assertEquals(QuorumRule.DISAGREEMENT, escalated.reason(), "the reason should be disagreement");
        }

        @Test
        @DisplayName("agreement below the score escalates below_score")
        void belowScore() {
            var part = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
            var outcome = QuorumRule.decide(List.of(question(part, 90, ballot("quorum-a", "beta", 95),
                    ballot("quorum-b", "beta", 85))), null);

            var escalated = assertInstanceOf(QuorumRule.Escalated.class, outcome, "a low confidence escalates");
            assertEquals(QuorumRule.BELOW_SCORE, escalated.reason(), "the reason should be below_score");
        }

        @Test
        @DisplayName("the reason order holds when disagreement and a missing vote both occur")
        void reasonOrderRoleUnavailableFirst() {
            var first = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
            var second = QuorumFixtures.onePart(QuorumFixtures.SECOND_QUESTION, "alpha");
            var outcome = QuorumRule.decide(List.of(
                    question(first, 90, ballot("quorum-a", "alpha", 95), ballot("quorum-b", "beta", 95)),
                    question(second, 90, ballot("quorum-a", "alpha", 95))), null);

            var escalated = assertInstanceOf(QuorumRule.Escalated.class, outcome,
                    "the mixed set should escalate");
            assertEquals(QuorumRule.ROLE_UNAVAILABLE, escalated.reason(),
                    "a missing vote is the first reason that holds");
        }

        @Test
        @DisplayName("the reason order holds when below score and disagreement both occur")
        void reasonOrderDisagreementBeforeBelowScore() {
            var first = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
            var second = QuorumFixtures.onePart(QuorumFixtures.SECOND_QUESTION, "alpha");
            var outcome = QuorumRule.decide(List.of(
                    question(first, 90, ballot("quorum-a", "alpha", 95), ballot("quorum-b", "alpha", 85)),
                    question(second, 90, ballot("quorum-a", "alpha", 95), ballot("quorum-b", "beta", 95))), null);

            var escalated = assertInstanceOf(QuorumRule.Escalated.class, outcome,
                    "the two-question set should escalate");
            assertEquals(QuorumRule.DISAGREEMENT, escalated.reason(),
                    "disagreement is the first reason that holds");
        }

        @Test
        @DisplayName("confidence one below the score escalates below_score")
        void confidenceOneBelowScore() {
            var part = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
            var outcome = QuorumRule.decide(List.of(question(part, 90, ballot("quorum-a", "beta", 90),
                    ballot("quorum-b", "beta", 89))), null);

            assertEquals(QuorumRule.BELOW_SCORE,
                    assertInstanceOf(QuorumRule.Escalated.class, outcome,
                            "one below the score should escalate").reason(),
                    "a confidence one below the score escalates below_score");
        }
    }

    @Nested
    @DisplayName("Asking role and mixed sets")
    class AskingRoleAndMixedSets {

        @Test
        @DisplayName("the asking role's recommendation counts as a vote where it is listed, and nowhere else")
        void askerRecommendationCountsOnlyWhereListed() {
            var part = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha", 95,
                    "the asker recommends alpha", DecisionPart.DecisionKind.APPROACH,
                    QuorumFixtures.option("alpha", "Alpha"), QuorumFixtures.option("beta", "Beta"));
            var listedAgrees = QuorumRule.decide(List.of(question(part, 90, ballot("quorum-b", "alpha", 95))),
                    "quorum-a");
            var listedDisagrees = QuorumRule.decide(List.of(question(part, 90, ballot("quorum-b", "beta", 95))),
                    "quorum-a");
            var unlisted = QuorumRule.decide(List.of(question(part, 90, ballot("quorum-a", "beta", 95),
                    ballot("quorum-b", "beta", 95))), "quorum-c");

            assertAll("The recommendation is a vote only for a listed asking role",
                    () -> assertInstanceOf(QuorumRule.Decided.class, listedAgrees,
                            "the listed asker's recommendation should agree"),
                    () -> assertEquals(QuorumRule.DISAGREEMENT,
                            assertInstanceOf(QuorumRule.Escalated.class, listedDisagrees,
                                    "a listed asking role's recommendation can disagree").reason(),
                            "the listed asking role votes its recommendation"),
                    () -> assertEquals(new QuorumRule.Option("beta"),
                            assertInstanceOf(QuorumRule.Decided.class, unlisted,
                                    "an unlisted asking role is ignored").questions().getFirst().agreedChoice(),
                            "the unlisted asking role's recommendation is not counted"));
        }

        @Test
        @DisplayName("the asking role's recommendation on a several part agrees with a singleton set")
        void askerSeveralSingletonAgrees() {
            var part = QuorumFixtures.severalPart(QuorumFixtures.QUESTION, "alpha");
            var outcome = QuorumRule.decide(List.of(QuorumRule.QuestionVote.builder()
                    .questionId(QuorumFixtures.QUESTION).part(part).score(90).revision(1).listedRoles(ROLES)
                    .ballots(List.of(choiceBallot("quorum-b", new QuorumRule.Options(List.of("alpha")), 95)))
                    .build()), "quorum-a");

            var decided = assertInstanceOf(QuorumRule.Decided.class, outcome,
                    "the singleton set should agree with the recommendation");
            assertEquals(new QuorumRule.Options(List.of("alpha")),
                    decided.questions().getFirst().agreedChoice(),
                    "the several recommendation is a singleton set");
        }

        @Test
        @DisplayName("a mixed set is delivered whole: every question carries the set's escalated reason")
        void mixedSetDeliveredWhole() {
            var first = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
            var second = QuorumFixtures.onePart(QuorumFixtures.SECOND_QUESTION, "alpha");
            var outcome = QuorumRule.decide(List.of(
                    question(first, 90, ballot("quorum-a", "alpha", 95), ballot("quorum-b", "alpha", 95)),
                    question(second, 90, ballot("quorum-a", "alpha", 95), ballot("quorum-b", "beta", 95))), null);

            var escalated = assertInstanceOf(QuorumRule.Escalated.class, outcome, "the mixed set escalates");
            assertAll("The whole set is escalated",
                    () -> assertEquals(QuorumRule.DISAGREEMENT, escalated.reason(),
                            "the set carries the escalated reason"),
                    () -> assertEquals(2, escalated.questions().size(),
                            "both questions stay in the escalated set"),
                    () -> assertTrue(escalated.questions().stream()
                                    .allMatch(result -> result.agreedChoice() == null),
                            "no question of an escalated set is delivered as decided"));
        }
    }
}
