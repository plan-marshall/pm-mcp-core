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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.DecisionPart;
import de.planmarshall.core.store.DecisionPart.AnswerType;
import de.planmarshall.core.store.DecisionPart.DecisionKind;
import de.planmarshall.core.store.DecisionPart.PartOption;
import de.planmarshall.core.store.QuestionRecord.AnswerKind;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.decision.OwnWordsInterpretation.Result;
import de.planmarshall.workflow.decision.OwnWordsInterpretation.ResultKind;
import de.planmarshall.workflow.decision.ReadBack.Act;

/**
 * The read-back of the interpretation of own words (Model Work § Answers in the Operator's Own Words; State Catalogue §
 * {@code decision.read-back}). The act names and the "I understood:" prefix are the contract of the catalogue; the other
 * values are generated.
 */
// S5778 presumes a checked exception; the refusals here are unchecked IllegalArgumentException.
@SuppressWarnings("java:S5778")
@EnableGeneratorController
@DisplayName("Own words read-back")
class ReadBackTest {

    private static String branchKey() {
        return CoreGenerators.lowerCaseWords(3, 12).next();
    }

    private static DecisionPart part(String option, String second) {
        return DecisionPart.builder().partKey("part")
                .questionText(Generators.letterStrings(12, 40).next()).decisionKind(DecisionKind.APPROACH)
                .answerType(AnswerType.ONE)
                .options(List.of(option(option), option(second)))
                .ownWords(true).note(false).delegation(true).build();
    }

    private static PartOption option(String branchKey) {
        return new PartOption(branchKey, CoreGenerators.lowerCaseWords(2, 10).next(),
                CoreGenerators.lowerCaseWords(5, 12).next(), CoreGenerators.lowerCaseWords(5, 12).next());
    }

    private static Result result(ResultKind kind, String branchKey, String reading) {
        return Result.builder().kind(kind).branchKey(branchKey)
                .passages(List.of(Generators.letterStrings(5, 10).next())).reading(reading)
                .confidence(Generators.integers(0, 100).next()).build();
    }

    @Test
    @DisplayName("the read-back shows I understood beside the words and records no answer")
    void showsTheReadBack() {
        var option = branchKey();
        var words = Generators.letterStrings(20, 50).next();
        var reading = Generators.letterStrings(5, 25).next();

        var prompt = ReadBack.show(words, result(ResultKind.OPTION, option, reading));

        assertAll("The read-back shows the reading beside the words",
                () -> assertEquals("I understood: " + reading, prompt.text(), "the text names the reading"),
                () -> assertEquals(words, prompt.words(), "the prompt keeps the operator words"),
                () -> assertNull(prompt.ownOption(), "an option result offers no own option"));
    }

    @Test
    @DisplayName("words that fit no option stay the operator's own option verbatim, even matching an option key")
    void ownOptionInTheOperatorsWords() {
        var option = branchKey();
        var part = part(option, branchKey());
        var words = option;
        var reading = Generators.letterStrings(5, 25).next();
        var ownResult = result(ResultKind.OWN_OPTION, null, reading);

        var prompt = ReadBack.show(words, ownResult);
        var transition = ReadBack.act(part, prompt, ownResult, Act.CONFIRM, null, null);

        assertAll("Own words become the operator's own option verbatim from the production code",
                () -> assertEquals(words, prompt.ownOption(), "the own option is the operator words"),
                () -> assertEquals(words, transition.value(),
                        "confirm keeps words equal to an offered option key"),
                () -> assertEquals(AnswerKind.OWN_OPTION, ReadBack.answerKind(ownResult.kind()),
                        "the answer is recorded as the operator's own option"));
    }

    @Test
    @DisplayName("confirming an option with a condition keeps the condition")
    void optionWithConditionKeepsItsCondition() {
        var option = branchKey();
        var part = part(option, branchKey());
        var words = Generators.letterStrings(20, 50).next();
        var condition = Generators.letterStrings(10, 30).next();
        var reading = Generators.letterStrings(5, 25).next();
        var result = Result.builder().kind(ResultKind.OPTION_WITH_CONDITION).branchKey(option).condition(condition)
                .passages(List.of(words.substring(0, 5))).reading(reading)
                .confidence(Generators.integers(0, 100).next()).build();

        var transition = ReadBack.act(part, ReadBack.show(words, result), result, Act.CONFIRM, null, null);

        assertAll("Confirm keeps the option and its condition",
                () -> assertEquals(option, transition.value(), "confirm keeps the interpreted option"),
                () -> assertEquals(condition, transition.condition(), "confirm keeps the condition"));
    }

    @Test
    @DisplayName("a prompt that does not show the result and an own option without words are refused")
    void promptAndResultMustMatch() {
        var option = branchKey();
        var part = part(option, branchKey());
        var words = Generators.letterStrings(20, 50).next();
        var reading = Generators.letterStrings(5, 25).next();
        var ownResult = result(ResultKind.OWN_OPTION, null, reading);
        var optionResult = result(ResultKind.OPTION, option, reading);
        var unclear = result(ResultKind.UNCLEAR, null, reading);

        assertAll("The read-back checks its prompt against the result",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ReadBack.act(part, new ReadBack.Prompt(words, "other reading", null), ownResult,
                                Act.CONFIRM, null, null),
                        "a prompt with another reading is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ReadBack.act(part, new ReadBack.Prompt(words, reading, null), ownResult, Act.CONFIRM,
                                null, null),
                        "an own-option result without an own option is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ReadBack.act(part, new ReadBack.Prompt(words, reading, option), optionResult,
                                Act.CONFIRM, null, null),
                        "an option result with an own option is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ReadBack.act(part, new ReadBack.Prompt(words, reading, words + "x"), ownResult,
                                Act.CONFIRM, null, null),
                        "an own option that is not the operator's words is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ReadBack.act(part, ReadBack.show(words, unclear), unclear, Act.CHOOSE, null, option),
                        "an unclear result has no read-back action"));
    }

    @Test
    @DisplayName("confirm records the interpreted answer and names how it is recorded")
    void confirmRecordsTheInterpreation() {
        var option = branchKey();
        var part = part(option, branchKey());
        var words = Generators.letterStrings(20, 50).next();
        var reading = Generators.letterStrings(5, 25).next();
        var result = result(ResultKind.OPTION, option, reading);
        var prompt = ReadBack.show(words, result);

        var transition = ReadBack.act(part, prompt, result, Act.CONFIRM, null, null);

        assertAll("Confirm records the interpreted option",
                () -> assertEquals("decision.answer", transition.stateId(), "confirm enters the answer state"),
                () -> assertTrue(transition.answerRecorded(), "confirm records an answer"),
                () -> assertEquals(option, transition.value(), "confirm keeps the interpreted option"),
                () -> assertEquals(AnswerKind.INTERPRETED, ReadBack.answerKind(result.kind()),
                        "an option is recorded as interpreted"));
    }

    @Test
    @DisplayName("confirm records the own option in the operator's words and a delegation as delegated")
    void confirmRecordsOwnOptionAndDelegation() {
        var part = part(branchKey(), branchKey());
        var words = Generators.letterStrings(20, 50).next();
        var reading = Generators.letterStrings(5, 25).next();
        var ownResult = result(ResultKind.OWN_OPTION, null, reading);
        var ownPrompt = ReadBack.show(words, ownResult);
        var delegationResult = result(ResultKind.DELEGATION, null, reading);
        var delegationPrompt = ReadBack.show(words, delegationResult);

        var own = ReadBack.act(part, ownPrompt, ownResult, Act.CONFIRM, null, null);
        var delegated = ReadBack.act(part, delegationPrompt, delegationResult, Act.CONFIRM, null, null);

        assertAll("Confirm records the own option and delegation",
                () -> assertEquals(words, own.value(), "the own option keeps the operator words"),
                () -> assertEquals(AnswerKind.OWN_OPTION, ReadBack.answerKind(ResultKind.OWN_OPTION),
                        "an own option is recorded as own option"),
                () -> assertEquals("delegated", delegated.value(), "a delegation is recorded as delegated"),
                () -> assertEquals(AnswerKind.DELEGATED, ReadBack.answerKind(ResultKind.DELEGATION),
                        "a delegation is recorded as delegated kind"));
    }

    @Test
    @DisplayName("edit re-interprets new words and records nothing")
    void editRecordsNothing() {
        var option = branchKey();
        var part = part(option, branchKey());
        var words = Generators.letterStrings(20, 50).next();
        var result = result(ResultKind.OPTION, option, Generators.letterStrings(5, 25).next());
        var newWords = Generators.letterStrings(20, 50).next();

        var transition = ReadBack.act(part, ReadBack.show(words, result), result, Act.EDIT, newWords, null);

        assertAll("Edit returns to the interpretation without an answer",
                () -> assertEquals("decision.interpret", transition.stateId(),
                        "edit enters the interpret state"),
                () -> assertFalse(transition.answerRecorded(), "edit records no answer"),
                () -> assertEquals(newWords, transition.value(), "edit hands over the new words"));
    }

    @Test
    @DisplayName("choose records an offered option instead")
    void chooseRecordsAnOption() {
        var option = branchKey();
        var part = part(option, branchKey());
        var words = Generators.letterStrings(20, 50).next();
        var result = result(ResultKind.OPTION, option, Generators.letterStrings(5, 25).next());

        var transition = ReadBack.act(part, ReadBack.show(words, result), result, Act.CHOOSE, null, option);

        assertAll("Choose records the chosen option",
                () -> assertEquals("decision.answer", transition.stateId(), "choose enters the answer state"),
                () -> assertTrue(transition.answerRecorded(), "choose records an answer"),
                () -> assertEquals(option, transition.value(), "choose keeps the chosen option"));
    }

    @Test
    @DisplayName("choose refuses an option the part does not offer and confirm refuses unclear")
    void refusals() {
        var option = branchKey();
        var part = part(option, branchKey());
        var words = Generators.letterStrings(20, 50).next();
        var result = result(ResultKind.OPTION, option, Generators.letterStrings(5, 25).next());
        var prompt = ReadBack.show(words, result);
        var unknownOption = branchKey();
        var unclear = result(ResultKind.UNCLEAR, null, Generators.letterStrings(5, 25).next());

        assertAll("The read-back refuses invalid acts",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ReadBack.act(part, prompt, result, Act.CHOOSE, null, unknownOption),
                        "an unoffered option is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ReadBack.act(part, prompt, result, Act.EDIT, "  ", null),
                        "blank new words are refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ReadBack.act(part, prompt, unclear, Act.CONFIRM, null, null),
                        "an unclear result is not confirmed"));
    }

    @Test
    @DisplayName("the confirmed kinds map to the question answer kinds")
    void confirmedKindsMap() {
        assertAll("Each result kind maps to its answer kind",
                () -> assertEquals(AnswerKind.INTERPRETED,
                        ReadBack.answerKind(ResultKind.OPTION_WITH_CONDITION), "a condition stays interpreted"),
                () -> assertEquals(AnswerKind.OWN_OPTION, ReadBack.answerKind(ResultKind.OWN_OPTION),
                        "an own option stays an own option"),
                () -> assertEquals(AnswerKind.DELEGATED, ReadBack.answerKind(ResultKind.DELEGATION),
                        "a delegation stays delegated"));
    }
}
