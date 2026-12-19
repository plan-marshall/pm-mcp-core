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

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionPart;
import de.planmarshall.core.store.DecisionPart.AnswerType;
import de.planmarshall.core.store.DecisionPart.DecisionKind;
import de.planmarshall.core.store.DecisionPart.PartOption;
import de.planmarshall.core.store.DecisionPart.Recommendation;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.decision.OwnWordsInterpretation.Checked;
import de.planmarshall.workflow.decision.OwnWordsInterpretation.Result;
import de.planmarshall.workflow.decision.OwnWordsInterpretation.ResultKind;
import de.planmarshall.workflow.decision.OwnWordsInterpretation.TaskEnd;
import de.planmarshall.workflow.decision.OwnWordsInterpretation.TaskFacts;

/**
 * The interpretation of the operator's own words and the clarification bound (Model Work § Answers in the Operator's
 * Own Words; State Catalogue § {@code decision.interpret}, § {@code decision.clarify}). The state ids, decision points
 * and wire names are the contract of the state catalogue and of the decision-log schema; the other values are
 * generated.
 */
@EnableGeneratorController
@DisplayName("Own words interpretation")
class OwnWordsInterpretationTest {

    private static final Instant AT = Instant.parse("2026-12-18T10:00:00Z");
    private static final String FACTS_DIGEST = "a".repeat(64);
    private static final String QUEUE_TASK = "qt-0123456789abcdef";

    private static String branchKey() {
        return CoreGenerators.lowerCaseWords(3, 12).next();
    }

    private static DecisionPart part(boolean ownWords, boolean delegation, Recommendation recommendation) {
        return partWith(ownWords, delegation, recommendation, branchKey());
    }

    private static DecisionPart partWith(boolean ownWords, boolean delegation, Recommendation recommendation,
            String option) {
        return DecisionPart.builder()
                .partKey("part")
                .questionText(Generators.letterStrings(12, 40).next())
                .decisionKind(DecisionKind.APPROACH)
                .answerType(AnswerType.ONE)
                .options(List.of(option(option), option(branchKey())))
                .recommendation(recommendation)
                .ownWords(ownWords)
                .note(false)
                .delegation(delegation)
                .build();
    }

    private static PartOption option(String branchKey) {
        return new PartOption(branchKey, CoreGenerators.lowerCaseWords(2, 10).next(),
                CoreGenerators.lowerCaseWords(5, 12).next(), CoreGenerators.lowerCaseWords(5, 12).next());
    }

    private static Result result(ResultKind kind, String branchKey, String condition, String passage) {
        return Result.builder().kind(kind).branchKey(branchKey).condition(condition)
                .passages(List.of(passage)).reading(Generators.letterStrings(5, 20).next())
                .confidence(Generators.integers(0, 100).next()).build();
    }

    @Nested
    @DisplayName("Task facts")
    class TaskFactsTests {

        @Test
        @DisplayName("the interpreting task receives the question, options with descriptions, words, never the recommendation")
        void factsCarryNoRecommendation() {
            var option = branchKey();
            var rationale = Generators.letterStrings(15, 40).next();
            var part = DecisionPart.builder().partKey("part")
                    .questionText(Generators.letterStrings(12, 40).next()).decisionKind(DecisionKind.APPROACH)
                    .answerType(AnswerType.ONE)
                    .options(List.of(option(option), option(branchKey())))
                    .recommendation(new Recommendation(option, 77, rationale)).ownWords(true).note(false)
                    .delegation(false).build();
            var words = Generators.letterStrings(20, 50).next();

            var facts = OwnWordsInterpretation.taskFacts(part, words);

            assertAll("The task facts exclude the recommendation",
                    () -> assertEquals(part.questionText(), facts.question(), "the facts carry the question"),
                    () -> assertEquals(part.options(), facts.options(), "the facts carry the full options"),
                    () -> assertFalse(facts.options().getFirst().description().isBlank(),
                            "the option description is carried"),
                    () -> assertFalse(facts.options().getFirst().consequences().isBlank(),
                            "the option consequences are carried"),
                    () -> assertEquals(words, facts.words(), "the facts carry the operator words"),
                    () -> assertFalse(facts.toString().contains(rationale), "no recommendation leaks into facts"));
        }

        @Test
        @DisplayName("a recommendation leaking into the task facts is refused")
        void recommendationLeakIsRefused() {
            var option = branchKey();
            var rationale = Generators.letterStrings(15, 40).next();
            var recommendation = new Recommendation(option, 77, rationale);
            var words = Generators.letterStrings(20, 50).next();
            var leaked = new TaskFacts(rationale, List.of(option(option)), words);

            var partWithRationale = DecisionPart.builder().partKey("part").questionText(rationale)
                    .decisionKind(DecisionKind.APPROACH).answerType(AnswerType.ONE)
                    .options(List.of(option(option), option(branchKey()))).recommendation(recommendation)
                    .ownWords(true).note(false).delegation(false).build();

            assertAll("A recommendation in the facts is refused",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> leaked.refuseRecommendation(recommendation),
                            "a facts question carrying the rationale is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> OwnWordsInterpretation.taskFacts(partWithRationale, words),
                            "taskFacts refuses a question carrying the recommendation"),
                    () -> assertFalse(Arrays.stream(TaskFacts.class.getRecordComponents())
                                    .anyMatch(component -> component.getName().toLowerCase(Locale.ROOT)
                                            .contains("recommendation")),
                            "the facts record carries no recommendation component"));
        }

        @Test
        @DisplayName("blank words are refused")
        void blankWordsRefused() {
            var part = part(false, false, null);

            assertThrows(IllegalArgumentException.class,
                    () -> OwnWordsInterpretation.taskFacts(part, "   "),
                    "blank words are refused");
        }
    }

    @Nested
    @DisplayName("The server check")
    class CheckTests {

        @Test
        @DisplayName("an offered option with a passage of the words passes the check")
        void offeredOptionPasses() {
            var option = branchKey();
            var part = partWith(false, false, null, option);
            var words = Generators.letterStrings(20, 50).next();

            var checked = OwnWordsInterpretation.check(part, words,
                    result(ResultKind.OPTION, option, null, words.substring(0, 5)));

            assertAll("The check accepts an offered option",
                    () -> assertTrue(checked.passed(), "the check should pass"),
                    () -> assertEquals(ResultKind.OPTION, checked.effective().kind(), "the result stays an option"),
                    () -> assertEquals(BigDecimal.ONE, checked.measurements().getFirst().value(),
                            "the option exists measurement is one"));
        }

        @Test
        @DisplayName("an option the part does not offer counts as unclear")
        void unknownOptionIsUnclear() {
            var part = part(true, false, null);
            var words = Generators.letterStrings(20, 50).next();

            var checked = OwnWordsInterpretation.check(part, words,
                    result(ResultKind.OPTION, branchKey(), null, words));

            assertAll("An unknown option counts as unclear",
                    () -> assertFalse(checked.passed(), "the check should fail"),
                    () -> assertEquals("option_not_in_part", checked.refusal(),
                            "the refusal names the unknown option"),
                    () -> assertEquals(ResultKind.UNCLEAR, checked.effective().kind(),
                            "the effective result is unclear"));
        }

        @Test
        @DisplayName("a quote that does not occur in the words counts as unclear")
        void absentPassageIsUnclear() {
            var option = branchKey();
            var part = partWith(true, false, null, option);
            var words = Generators.letterStrings(20, 50).next();

            var checked = OwnWordsInterpretation.check(part, words,
                    result(ResultKind.OPTION, option, null, words + "x"));

            assertAll("A passage outside the words counts as unclear",
                    () -> assertFalse(checked.passed(), "the check should fail"),
                    () -> assertEquals("passage_not_in_words", checked.refusal(),
                            "the refusal names the missing passage"),
                    () -> assertEquals(ResultKind.UNCLEAR, checked.effective().kind(),
                            "the effective result is unclear"));
        }

        @Test
        @DisplayName("a delegation is unclear where the part allows none")
        void delegationNotAllowed() {
            var words = Generators.letterStrings(20, 50).next();

            var refused = OwnWordsInterpretation.check(part(false, false, null), words,
                    result(ResultKind.DELEGATION, null, null, words));
            var allowed = OwnWordsInterpretation.check(part(false, true, null), words,
                    result(ResultKind.DELEGATION, null, null, words));

            assertAll("A delegation needs the part's allowance",
                    () -> assertFalse(refused.passed(), "a forbidden delegation should fail"),
                    () -> assertEquals(ResultKind.UNCLEAR, refused.effective().kind(),
                            "the forbidden delegation becomes unclear"),
                    () -> assertTrue(allowed.passed(), "an allowed delegation should pass"));
        }

        @Test
        @DisplayName("a genuine unclear result without passages reports no failed passage check")
        void unclearWithoutPassagesIsNoPassageFailure() {
            var part = part(true, false, null);
            var words = Generators.letterStrings(20, 50).next();
            var unclear = Result.builder().kind(ResultKind.UNCLEAR).passages(List.of())
                    .reading(Generators.letterStrings(5, 20).next())
                    .confidence(Generators.integers(0, 100).next()).build();

            var checked = OwnWordsInterpretation.check(part, words, unclear);

            assertAll("An unclear result without passages reports no false passage check",
                    () -> assertTrue(checked.passed(), "the check accepts the unclear result"),
                    () -> assertEquals(ResultKind.UNCLEAR, checked.effective().kind(),
                            "the effective result stays unclear"),
                    () -> assertFalse(checked.measurements().stream()
                                    .anyMatch(measurement -> "passages_occur".equals(measurement.name())),
                            "no passages_occur measurement is added without passages"));
        }

        @Test
        @DisplayName("a checked result cannot be built around the server check")
        void checkedIsBuiltByCheckOnly() {
            assertEquals(0, Checked.class.getConstructors().length,
                    "the checked result exposes no public constructor");
        }

        @Test
        @DisplayName("an own option is unclear where the part allows no own words or takes a value")
        void ownOptionNotAllowed() {
            var words = Generators.letterStrings(20, 50).next();
            var valuePart = DecisionPart.builder().partKey("cap")
                    .questionText(Generators.letterStrings(12, 40).next()).decisionKind(DecisionKind.ASSURANCE)
                    .answerType(AnswerType.VALUE)
                    .valueSchema(new DecisionPart.ValueSchema.IntegerRange(1, 5)).options(List.of())
                    .ownWords(true).note(false).delegation(false).build();

            var refused = OwnWordsInterpretation.check(part(false, false, null), words,
                    result(ResultKind.OWN_OPTION, null, null, words));
            var valueRefused = OwnWordsInterpretation.check(valuePart, words,
                    result(ResultKind.OWN_OPTION, null, null, words));

            assertAll("An own option needs an allowed option part",
                    () -> assertFalse(refused.passed(), "forbidden own words should fail"),
                    () -> assertEquals("own_words_not_allowed", refused.refusal(),
                            "the refusal names the own words rule"),
                    () -> assertFalse(valueRefused.passed(), "own words on a value part should fail"),
                    () -> assertEquals("own_option_not_allowed_for_value", valueRefused.refusal(),
                            "the refusal names the value answer type reason"),
                    () -> assertEquals(ResultKind.UNCLEAR, valueRefused.effective().kind(),
                            "the value part own option counts as unclear"));
        }
    }

    @Nested
    @DisplayName("Clarification bound")
    class ClarifyBoundTests {

        @Test
        @DisplayName("unclear within the bound goes to one clarification question")
        void unclearWithinBoundClarifies() {
            var part = part(true, false, null);
            var words = Generators.letterStrings(20, 50).next();
            var checked = OwnWordsInterpretation.check(part, words,
                    result(ResultKind.OPTION, branchKey(), null, words));

            var step = OwnWordsInterpretation.next(checked, 0, OwnWordsInterpretation.CLARIFY_MAX);

            assertAll("An unclear result asks one clarification",
                    () -> assertInstanceOf(OwnWordsInterpretation.Clarify.class, step,
                            "the step should clarify the words"),
                    () -> assertEquals("decision.clarify", step.stateId(),
                            "the step enters the clarify state"));
        }

        @Test
        @DisplayName("the bound reached leaves the part unanswered with unclear_bound")
        void boundReachedUnanswered() {
            var part = part(true, false, null);
            var words = Generators.letterStrings(20, 50).next();
            var checked = OwnWordsInterpretation.check(part, words,
                    result(ResultKind.OPTION, branchKey(), null, words));

            var step = OwnWordsInterpretation.next(checked, OwnWordsInterpretation.CLARIFY_MAX,
                    OwnWordsInterpretation.CLARIFY_MAX);
            var zeroBound = OwnWordsInterpretation.next(checked, 0, 0);

            assertAll("Reaching the bound returns to the answer",
                    () -> assertEquals("decision.answer", step.stateId(), "the step enters the answer state"),
                    () -> assertEquals("unclear_bound",
                            ((OwnWordsInterpretation.Unanswered) step).reason(), "the reason is unclear_bound"),
                    () -> assertEquals("decision.answer", zeroBound.stateId(),
                            "a zero bound returns to the answer at once"));
        }

        @Test
        @DisplayName("an understood result goes to the read-back")
        void understoodGoesToReadBack() {
            var part = part(true, true, null);
            var words = Generators.letterStrings(20, 50).next();
            var option = part.options().getFirst().branchKey();
            var checked = OwnWordsInterpretation.check(part, words,
                    result(ResultKind.OPTION, option, null, words));

            var step = OwnWordsInterpretation.next(checked, 0, 0);

            assertAll("An understood result goes to the read-back",
                    () -> assertEquals("decision.read-back", step.stateId(),
                            "the step enters the read-back state"),
                    () -> assertInstanceOf(OwnWordsInterpretation.ReadBack.class, step,
                            "the step is a read-back"));
        }

        @Test
        @DisplayName("an infeasible or lost task leaves the part unanswered with its reason")
        void taskEndLeavesUnanswered() {
            var infeasible = OwnWordsInterpretation.taskEnded(TaskEnd.INFEASIBLE);
            var lost = OwnWordsInterpretation.taskEnded(TaskEnd.LOST);

            assertAll("A task without a result leaves the part unanswered",
                    () -> assertEquals("decision.answer", infeasible.stateId(),
                            "the infeasible step enters the answer state"),
                    () -> assertEquals("infeasible", infeasible.reason(), "the reason is infeasible"),
                    () -> assertEquals("lost", lost.reason(), "the lost task reports the lost reason"));
        }

        @Test
        @DisplayName("a reply is added to the words and the bound stays within the unit bounds")
        void replyAddedAndBoundsChecked() {
            var words = Generators.letterStrings(10, 30).next();
            var reply = Generators.letterStrings(5, 20).next();
            var combined = OwnWordsInterpretation.addReply(words, reply);
            var aboveBound = OwnWordsInterpretation.check(part(true, false, null), words,
                    result(ResultKind.UNCLEAR, null, null, words));

            assertAll("A reply extends the words",
                    () -> assertTrue(combined.startsWith(words), "the words keep their prefix"),
                    () -> assertTrue(combined.endsWith(reply), "the reply extends the words"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> OwnWordsInterpretation.next(aboveBound, 0, 4),
                            "a bound above the unit bound is refused"));
        }
    }

    @Nested
    @DisplayName("Decision-log line")
    class DecisionLineTests {

        @ParameterizedTest
        @EnumSource(ResultKind.class)
        @DisplayName("every result kind is one decided line of decision.interpret")
        void everyResultBecomesADecidedLine(ResultKind kind) {
            var part = part(true, true, null);
            var words = Generators.letterStrings(20, 50).next();
            var option = part.options().getFirst().branchKey();
            var outcome = switch (kind) {
                case OPTION -> result(kind, option, null, words);
                case OPTION_WITH_CONDITION -> result(kind, option, words, words);
                case OWN_OPTION, DELEGATION, UNCLEAR -> result(kind, null, null, words);
            };
            var harness = CoreGenerators.lowerCaseWords(3, 10).next();
            var model = CoreGenerators.lowerCaseWords(3, 10).next();
            var effort = CoreGenerators.lowerCaseWords(3, 10).next();
            var checked = OwnWordsInterpretation.check(part, words, outcome);
            var target = OwnWordsInterpretation.Target.builder().decisionId("D-0001").questionId("Q-001")
                    .partKind(part.decisionKind()).factsDigest(FACTS_DIGEST)
                    .uris(List.of("pm://plan/fix-relay/request")).build();
            var task = OwnWordsInterpretation.TaskIdentity.builder().queueTaskId(QUEUE_TASK).harness(harness)
                    .model(model).effort(effort).build();
            var line = OwnWordsInterpretation.decidedLine(target, checked, task, AT);

            assertAll("Each result yields its decided line",
                    () -> assertEquals(DecisionRecord.Event.DECIDED, line.event(),
                            "the record event should be decided"),
                    () -> assertEquals("decision.interpret", line.decisionPoint(),
                            "the decision point is decision.interpret"),
                    () -> assertEquals("decision.interpret", line.stateId(), "the state is decision.interpret"),
                    () -> assertEquals(DecisionRecord.DecisionKind.APPROACH, line.decisionKind(),
                            "the decision kind is the question kind"),
                    () -> assertEquals(DeciderKind.ROLE, line.decider().kind(), "the decider is the role"),
                    () -> assertEquals("interpret", line.decider().role(), "the role is interpret"),
                    () -> assertEquals(harness, line.decider().harness(), "the decider names the harness"),
                    () -> assertEquals(model, line.decider().model(), "the decider names the model"),
                    () -> assertEquals(effort, line.decider().effort(), "the decider names the effort"),
                    () -> assertEquals(outcome.kind().wireName(), line.choice(),
                            "the choice names the result kind"),
                    () -> assertEquals(checked.measurements(), line.measurements(),
                            "the server checks ride as measurements"));
        }

        @Test
        @DisplayName("the task identity accepts a null effort for the default effort")
        void taskIdentityAcceptsDefaultEffort() {
            var harness = CoreGenerators.lowerCaseWords(3, 10).next();
            var model = CoreGenerators.lowerCaseWords(3, 10).next();

            var task = OwnWordsInterpretation.TaskIdentity.builder().queueTaskId(QUEUE_TASK).harness(harness)
                    .model(model).effort(null).build();

            assertAll("A null effort stays the default effort",
                    () -> assertEquals(harness, task.harness(), "the task identity keeps the harness"),
                    () -> assertEquals(model, task.model(), "the task identity keeps the model"),
                    () -> assertNull(task.effort(), "the default effort stays null"));
        }

        @Test
        @DisplayName("a failed check is recorded as unclear")
        void failedCheckIsRecordedAsUnclear() {
            var part = part(true, false, null);
            var words = Generators.letterStrings(20, 50).next();
            var harness = CoreGenerators.lowerCaseWords(3, 10).next();
            var model = CoreGenerators.lowerCaseWords(3, 10).next();
            var effort = CoreGenerators.lowerCaseWords(3, 10).next();
            var checked = OwnWordsInterpretation.check(part, words,
                    result(ResultKind.OPTION, branchKey(), null, words));
            var target = OwnWordsInterpretation.Target.builder().decisionId("D-0001").questionId("Q-001")
                    .partKind(part.decisionKind()).factsDigest(FACTS_DIGEST)
                    .uris(List.of("pm://plan/fix-relay/request")).build();
            var task = OwnWordsInterpretation.TaskIdentity.builder().queueTaskId(QUEUE_TASK).harness(harness)
                    .model(model).effort(effort).build();

            var line = OwnWordsInterpretation.decidedLine(target, checked, task, AT);

            assertAll("A failed check is recorded unclear",
                    () -> assertEquals("unclear", line.choice(), "the choice is unclear"),
                    () -> assertEquals("Q-001", line.subject().ref(), "the subject names the question"));
        }
    }
}
