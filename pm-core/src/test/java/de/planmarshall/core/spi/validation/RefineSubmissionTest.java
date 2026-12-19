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
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.spi.validation.RefineSubmission.Accepted;
import de.planmarshall.core.spi.validation.RefineSubmission.ClarificationRound;
import de.planmarshall.core.spi.validation.RefineSubmission.Continue;
import de.planmarshall.core.spi.validation.RefineSubmission.Outcome;
import de.planmarshall.core.spi.validation.RefineSubmission.Refused;
import de.planmarshall.core.spi.validation.RefineSubmission.Routing;
import de.planmarshall.core.spi.validation.RefineSubmission.Scores;
import de.planmarshall.core.store.DecisionPart;
import de.planmarshall.core.store.DecisionPart.AnswerType;
import de.planmarshall.core.store.DecisionPart.DecisionKind;
import de.planmarshall.core.store.DecisionPart.PartOption;
import de.planmarshall.core.store.IntentAcceptance;
import de.planmarshall.core.store.IntentAcceptance.AnswerChannel;
import de.planmarshall.core.store.IntentAcceptance.AnsweredPart;
import de.planmarshall.core.store.IntentAcceptance.EvidenceClass;

@EnableGeneratorController
@DisplayName("The refine submission and its clarification routing")
class RefineSubmissionTest {

    // static: generated plan id in the plan-id grammar; only compared as a record key.
    private static final String PLAN_ID = Generators.letterStrings(3, 20).next().toLowerCase(Locale.ROOT);
    // static: generated plan id of another plan; only compared as a foreign record key.
    private static final String OTHER_PLAN_ID = Generators.letterStrings(3, 12).next().toLowerCase(Locale.ROOT)
            + "-other";
    // Contract path: the status schema the store reads; checks it declares no evidence_class member.
    private static final String STATUS_SCHEMA = "de/planmarshall/core/store/status.schema.json";

    private static DecisionPart part() {
        return DecisionPart.builder()
                .questionText(Generators.letterStrings(12, 40).next())
                .decisionKind(DecisionKind.APPROACH)
                .answerType(AnswerType.ONE)
                .options(List.of(PartOption.builder()
                        .branchKey(Generators.letterStrings(3, 10).next().toLowerCase(Locale.ROOT))
                        .label(Generators.letterStrings(4, 20).next())
                        .description(Generators.letterStrings(10, 40).next())
                        .consequences(Generators.letterStrings(10, 40).next())
                        .build()))
                .ownWords(false).note(false).delegation(false)
                .build();
    }

    private static Scores scores(int value) {
        return Scores.builder().correctness(value).completeness(value).consistency(value)
                .nonDuplication(value).ambiguity(value).moduleMapping(value).build();
    }

    private static RefineSubmission submission(int score, int promptParts) {
        return new RefineSubmission(scores(score),
                IntStream.range(0, promptParts).mapToObj(_ -> part()).toList(), null);
    }

    private static Routing acceptedRouting(RefineSubmission submission, int relaunchCount) {
        var accepted = assertInstanceOf(Accepted.class, RefineSubmission.route(submission, relaunchCount),
                "the submission should be accepted");
        return accepted.routing();
    }

    @Nested
    @DisplayName("Clarification batch bound")
    class ClarificationBatch {

        @Test
        @DisplayName("A refine_prompt of five parts is refused with invalid_link_args")
        void fivePartPromptIsRefused() {
            var refused = assertInstanceOf(Refused.class, RefineSubmission.route(submission(100, 5), 0),
                    "a five-part prompt should be refused");

            assertAll(
                    () -> assertEquals(RefineSubmission.INVALID_LINK_ARGS, refused.code(),
                            "the refusal code should be invalid_link_args"),
                    () -> assertTrue(refused.detail().contains("5"), "the refusal should name the part count"),
                    () -> assertTrue(refused.detail().contains("4"), "the refusal should name the bound"));
        }

        @Test
        @DisplayName("A refine_prompt of four parts is accepted")
        void fourPartPromptIsAccepted() {
            var parts = IntStream.range(0, 4).mapToObj(_ -> part()).toList();

            var accepted = assertInstanceOf(Accepted.class,
                    RefineSubmission.route(new RefineSubmission(scores(100), parts, null), 0),
                    "a four-part prompt should be accepted");

            assertAll(
                    () -> assertInstanceOf(ClarificationRound.class, accepted.routing(),
                            "a first-pass prompt should open the round"),
                    () -> assertEquals(parts, ((ClarificationRound) accepted.routing()).batch(),
                            "the batch should hold the four parts"));
        }

    }

    @Nested
    @DisplayName("First pass routing")
    class FirstPassRouting {

        @Test
        @DisplayName("A submission with questions at score 100 opens the clarification round")
        void questionsAtScore100OpenTheRound() {
            var submission = submission(100, 2);

            var routing = acceptedRouting(submission, 0);

            assertAll(
                    () -> assertInstanceOf(ClarificationRound.class, routing,
                            "questions at score 100 should open the round"),
                    () -> assertEquals(submission.refinePrompt(), ((ClarificationRound) routing).batch(),
                            "the batch should hold the submitted questions"));
        }

        @Test
        @DisplayName("A submission without questions below 95 continues with low_confidence_manual_review")
        void noQuestionsBelow95ContinueWithLowConfidence() {
            var routing = acceptedRouting(submission(94, 0), 0);

            var continued = assertInstanceOf(Continue.class, routing,
                    "a below-threshold score should continue the pass");
            assertAll(
                    () -> assertTrue(continued.lowConfidenceManualReview(),
                            "the low confidence flag should be set"),
                    () -> assertTrue(continued.openQuestions().isEmpty(), "no question is kept in the facts"),
                    () -> assertEquals(Map.of(RefineSubmission.LOW_CONFIDENCE_MANUAL_REVIEW, Boolean.TRUE),
                            continued.facts(), "the facts should carry the low confidence reason"));
        }

        @Test
        @DisplayName("A score of exactly 95 without questions continues without the low confidence flag")
        void scoreAtThresholdContinuesWithoutFlag() {
            var continued = assertInstanceOf(Continue.class, acceptedRouting(submission(95, 0), 0),
                    "the threshold is not below the threshold");

            assertAll(
                    () -> assertFalse(continued.lowConfidenceManualReview(),
                            "a score at 95 should not set the flag"),
                    () -> assertTrue(continued.facts().isEmpty(), "a clean pass contributes no facts"));
        }

        @Test
        @DisplayName("A question opens the round whatever the score below the threshold")
        void lowScoreWithQuestionsStillOpensTheRound() {
            var routing = acceptedRouting(submission(20, 1), 0);

            assertInstanceOf(ClarificationRound.class, routing,
                    "a question opens the round whatever the score");
        }

        @Test
        @DisplayName("Questions after the relaunch was used continue with low_confidence_manual_review and facts")
        void questionsAfterSpentRelaunchContinueWithFacts() {
            var submission = submission(100, 2);

            var continued = assertInstanceOf(Continue.class, acceptedRouting(submission, 1),
                    "a question after the relaunch should continue the pass");

            assertAll(
                    () -> assertTrue(continued.lowConfidenceManualReview(),
                            "a late question sets the low confidence flag"),
                    () -> assertEquals(submission.refinePrompt(), continued.openQuestions(),
                            "the late questions are kept in the facts"),
                    () -> assertEquals(Map.of(
                                    RefineSubmission.LOW_CONFIDENCE_MANUAL_REVIEW, Boolean.TRUE,
                                    RefineSubmission.BUILDER_OPEN_QUESTIONS, submission.refinePrompt()),
                            continued.facts(), "the facts should carry the flag and the open questions"));
        }
    }

    @Nested
    @DisplayName("Submission refusals")
    class SubmissionRefusals {

        @Test
        @DisplayName("A submission naming an evidence class is refused")
        void submissionNamingEvidenceClassIsRefused() {
            var submission = new RefineSubmission(scores(100), List.of(),
                    EvidenceClass.OPERATOR_ANSWERED.wireName());

            var refused = assertInstanceOf(Refused.class, RefineSubmission.route(submission, 0),
                    "a submitted evidence class should be refused");

            assertAll(
                    () -> assertEquals(RefineSubmission.INVALID_LINK_ARGS, refused.code(),
                            "the refusal code should be invalid_link_args"),
                    () -> assertTrue(refused.detail().contains("evidence_class"),
                            "the refusal should name the evidence class field"));
        }

        @Test
        @DisplayName("A score outside 0 to 100 and a relaunch count outside 0 to 1 are refused")
        void invalidInputsAreRefused() {
            var valid = submission(100, 0);
            var emptyPrompt = List.<DecisionPart>of();
            var all100 = scores(100);

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> scores(101),
                            "a score above 100 is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> scores(-1),
                            "a negative score is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> RefineSubmission.route(valid, 2),
                            "a relaunch count above one is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> RefineSubmission.route(valid, -1),
                            "a negative relaunch count is refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> RefineSubmission.route(null, 0),
                            "an absent submission is refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new RefineSubmission(null, emptyPrompt, null),
                            "a submission without scores is refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new RefineSubmission(all100, null, null),
                            "a submission without a prompt list is refused"));
        }

        @Test
        @DisplayName("The scores aggregate the six dimensions with the fixed weights and floor")
        void scoresAggregateWithFixedWeights() {
            var uneven = Scores.builder().correctness(98).completeness(96).consistency(100)
                    .nonDuplication(100).ambiguity(95).moduleMapping(100).build();
            var correctnessOnly = Scores.builder().correctness(100).completeness(0).consistency(0)
                    .nonDuplication(0).ambiguity(0).moduleMapping(0).build();

            assertAll(
                    () -> assertEquals(100, scores(100).confidence(), "all 100 give confidence 100"),
                    () -> assertEquals(0, scores(0).confidence(), "all zero give confidence zero"),
                    () -> assertEquals(97, uneven.confidence(), "the weighted sum is floored to 97"),
                    () -> assertEquals(20, correctnessOnly.confidence(), "correctness weighs 20 percent"));
        }

        @Test
        @DisplayName("The routing records refuse invalid parts and nulls")
        void routingRecordsValidateTheirValues() {
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new ClarificationRound(List.of()),
                            "a clarification round needs at least one part"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new ClarificationRound(null),
                            "a clarification round without a batch is refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new Continue(false, null),
                            "a continuation without a question list is refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new Accepted(null),
                            "an accepted outcome needs a routing"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new Refused(null),
                            "a refusal needs a detail"));
        }
    }

    @Nested
    @DisplayName("Evidence class")
    class Evidence {

        @Test
        @DisplayName("All six dimensions at 100 with an unanswered round derive self_assessment")
        void unansweredRoundDerivesSelfAssessment() {
            var submission = submission(100, 0);

            var evidenceClass = IntentAcceptance.evidenceClass(PLAN_ID, List.of());

            assertAll(
                    () -> assertEquals(EvidenceClass.SELF_ASSESSMENT, evidenceClass,
                            "an unanswered round should derive self-assessment"),
                    () -> assertEquals(100, submission.scores().confidence(),
                            "the submission's scores are still all 100"),
                    () -> assertEquals(Map.of(IntentAcceptance.EVIDENCE_CLASS_FACT,
                                    EvidenceClass.SELF_ASSESSMENT.wireName()),
                            IntentAcceptance.evidenceClassFact(PLAN_ID, List.of()),
                            "the facts should show the derived class"));
        }

        @ParameterizedTest
        @EnumSource(AnswerChannel.class)
        @DisplayName("An answer in web or cli derives operator_answered and a quorum answer never counts")
        void answerChannelDerivesTheClass(AnswerChannel channel) {
            var answers = List.of(new AnsweredPart(PLAN_ID, channel));

            var expected = channel == AnswerChannel.WEB || channel == AnswerChannel.CLI
                    ? EvidenceClass.OPERATOR_ANSWERED : EvidenceClass.SELF_ASSESSMENT;

            assertAll(
                    () -> assertEquals(expected, IntentAcceptance.evidenceClass(PLAN_ID, answers),
                            "the channel should decide the derived class"),
                    () -> assertEquals(Map.of(IntentAcceptance.EVIDENCE_CLASS_FACT, expected.wireName()),
                            IntentAcceptance.evidenceClassFact(PLAN_ID, answers),
                            "the facts should write the class by its wire name"));
        }

        @Test
        @DisplayName("An answer of another plan never counts for this plan")
        void answerOfAnotherPlanNeverCounts() {
            var answers = List.of(new AnsweredPart(OTHER_PLAN_ID, AnswerChannel.WEB));

            assertEquals(EvidenceClass.SELF_ASSESSMENT, IntentAcceptance.evidenceClass(PLAN_ID, answers),
                    "another plan's answer should not derive operator-answered");
        }

        @Test
        @DisplayName("The class read twice over the same records is the same and the status schema stores no class")
        void classReadTwiceIsStableAndNotStored() {
            var answers = List.of(new AnsweredPart(PLAN_ID, AnswerChannel.WEB), new AnsweredPart(PLAN_ID,
                    AnswerChannel.QUORUM));
            var schema = SchemaResource.load(STATUS_SCHEMA);
            var properties = SchemaResource.object(schema.get("properties"));

            var first = IntentAcceptance.evidenceClass(PLAN_ID, answers);
            var second = IntentAcceptance.evidenceClass(PLAN_ID, answers);

            assertAll(
                    () -> assertEquals(first, second, "reading the same records should be stable"),
                    () -> assertEquals(EvidenceClass.OPERATOR_ANSWERED, first,
                            "the operator answer should decide the class"),
                    () -> assertFalse(properties.containsKey(IntentAcceptance.EVIDENCE_CLASS_FACT),
                            "the status schema stores no evidence_class member"));
        }

        @Test
        @DisplayName("The derivation refuses a null plan, list or answer")
        void derivationRefusesNulls() {
            var noAnswers = List.<AnsweredPart>of();
            var nullAnswerList = Arrays.asList((AnsweredPart) null);
            var webAndNull = Arrays.asList(new AnsweredPart(PLAN_ID, AnswerChannel.WEB), null);

            assertAll(
                    () -> assertThrows(NullPointerException.class,
                            () -> IntentAcceptance.evidenceClass(null, noAnswers),
                            "a derivation without a plan is refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> IntentAcceptance.evidenceClass(PLAN_ID, null),
                            "a derivation without answers is refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> IntentAcceptance.evidenceClass(PLAN_ID, nullAnswerList),
                            "a derivation with a null answer is refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> IntentAcceptance.evidenceClass(PLAN_ID, webAndNull),
                            "a null answer after a matching one is refused"));
        }
    }

    @Test
    @DisplayName("The outcome keeps its routing")
    void outcomeKeepsRouting() {
        Outcome accepted = new Accepted(new Continue(false, List.of()));

        assertInstanceOf(RefineSubmission.Continue.class,
                assertInstanceOf(Accepted.class, accepted, "the outcome should be accepted").routing(),
                "the accepted outcome should keep the continuation");
    }
}
