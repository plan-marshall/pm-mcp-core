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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.QuestionRecord.AnswerValue;
import de.planmarshall.core.toon.ToonValue.ToonObject;

/**
 * The vote task entity and its one closing link {@code submit:vote} (Model Work § Blind Input; deliverable 3): the
 * entity key, the link offered once and no {@code ask} or {@code consult}, and each refused vote with its reason.
 */
@EnableGeneratorController
@DisplayName("Vote task")
class VoteTaskTest {

    private static final String RATIONALE = Generators.letterStrings(10, 40).next();

    private static VoteTask.Task task() {
        return VoteTask.task(QuorumFixtures.QUESTION, 1, "quorum-a",
                List.of(QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha"),
                        QuorumFixtures.severalPart(QuorumFixtures.SECOND_QUESTION, "alpha")),
                ToonObject.builder().build());
    }

    private static VoteTask.Item one(String key, int confidence) {
        return new VoteTask.Item(QuorumFixtures.QUESTION, List.of(key), null, confidence, RATIONALE);
    }

    private static VoteTask.Item several(List<String> keys, int confidence) {
        return new VoteTask.Item(QuorumFixtures.SECOND_QUESTION, keys, null, confidence, RATIONALE);
    }

    private static VoteTask.Item value(int number) {
        return new VoteTask.Item(QuorumFixtures.QUESTION, List.of(), new AnswerValue.Numeric(BigDecimal.valueOf(number)),
                90, RATIONALE);
    }

    static Stream<Arguments> entityShapeRefusals() {
        return Stream.of(
                Arguments.of("unknown question", new VoteTask.Submission(List.of(
                        one("alpha", 95), several(List.of("alpha"), 90),
                        new VoteTask.Item("Q-009", List.of("alpha"), null, 90, RATIONALE)))),
                Arguments.of("missing item", new VoteTask.Submission(List.of(one("alpha", 95)))),
                Arguments.of("duplicate item", new VoteTask.Submission(List.of(
                        one("alpha", 95), one("beta", 95), several(List.of("alpha"), 90)))));
    }

    @Test
    @DisplayName("the entity key names the set and the role and exactly the submit:vote link is offered once")
    void entityKeyAndOneLink() {
        var task = task();

        assertAll("The vote entity offers one closing link and no ask or consult",
                () -> assertEquals("vote-Q-001-quorum-a", task.entityKey(),
                        "the entity key names the set and the role"),
                () -> assertEquals(1, task.offeredLinks().size(), "exactly one link is offered"),
                () -> assertEquals("submit:vote", task.offeredLinks().getFirst().id(),
                        "the link is submit:vote"),
                () -> assertEquals("submit", task.offeredLinks().getFirst().rel(),
                        "the relation of submit:vote is submit"),
                () -> assertTrue(task.offeredLinks().stream()
                                .noneMatch(link -> "ask".equals(link.id()) || "consult".equals(link.id())),
                        "the vote task offers no ask and no consult"));
    }

    @Test
    @DisplayName("a valid submission is accepted and each choice keeps its option, set or value")
    void validSubmissionAccepted() {
        var task = task();
        var submission = new VoteTask.Submission(List.of(one("alpha", 95), several(List.of("beta", "alpha"), 90)));

        var result = VoteTask.submit(task, submission, false);

        var accepted = assertInstanceOf(VoteTask.Accepted.class, result, "a valid vote is accepted");
        assertAll("The accepted vote carries both items in part order",
                () -> assertEquals(2, accepted.items().size(), "two items are accepted"),
                () -> assertEquals(new QuorumRule.Option("alpha"),
                        VoteTask.choice(task.parts().getFirst(), accepted.items().getFirst()),
                        "the one part keeps its option"),
                () -> assertEquals(new QuorumRule.Options(List.of("alpha", "beta")),
                        VoteTask.choice(task.parts().get(1), accepted.items().get(1)),
                        "the several part keeps its set sorted"));
    }

    @Test
    @DisplayName("a value part takes a value of its schema and refuses one outside it")
    void valuePartValidation() {
        var valueTask = VoteTask.task(QuorumFixtures.QUESTION, 1, "quorum-a",
                List.of(QuorumFixtures.valuePart(QuorumFixtures.QUESTION)), ToonObject.builder().build());

        var accepted = VoteTask.submit(valueTask, new VoteTask.Submission(List.of(value(3))), false);
        var refused = VoteTask.submit(valueTask, new VoteTask.Submission(List.of(value(9))), false);

        assertAll("A value is checked against the part's value schema",
                () -> assertInstanceOf(VoteTask.Accepted.class, accepted,
                        "an integer in the schema is accepted"),
                () -> assertEquals(VoteTask.INVALID_LINK_ARGS,
                        assertInstanceOf(VoteTask.Refused.class, refused, "out-of-range is refused").reason(),
                        "the refusal names invalid_link_args"));
    }

    @Test
    @DisplayName("a vote naming an option the question lacks is refused invalid_link_args")
    void unknownOptionRefused() {
        var result = VoteTask.submit(task(),
                new VoteTask.Submission(List.of(one("gamma", 95), several(List.of("alpha"), 90))), false);

        var refused = assertInstanceOf(VoteTask.Refused.class, result, "an unknown option is refused");
        assertAll("An unknown option is invalid_link_args",
                () -> assertEquals(VoteTask.INVALID_LINK_ARGS, refused.reason(),
                        "the refusal names invalid_link_args"),
                () -> assertTrue(refused.detail().contains("gamma"), "the refusal names the option"));
    }

    @Test
    @DisplayName("a confidence outside 0 to 100 is refused invalid_link_args")
    void confidenceOutsideBoundRefused() {
        var negative = VoteTask.submit(task(),
                new VoteTask.Submission(List.of(one("alpha", -1), several(List.of("alpha"), 90))), false);
        var above = VoteTask.submit(task(),
                new VoteTask.Submission(List.of(one("alpha", 101), several(List.of("alpha"), 90))), false);

        assertAll("The confidence lies between 0 and 100",
                () -> assertEquals(VoteTask.INVALID_LINK_ARGS,
                        assertInstanceOf(VoteTask.Refused.class, negative, "a negative confidence is refused")
                                .reason(),
                        "the negative confidence is invalid_link_args"),
                () -> assertEquals(VoteTask.INVALID_LINK_ARGS,
                        assertInstanceOf(VoteTask.Refused.class, above, "a confidence above 100 is refused")
                                .reason(),
                        "the confident above the bound is invalid_link_args"));
    }

    @Test
    @DisplayName("a second vote of the same task is refused with already_voted")
    void secondVoteRefused() {
        var result = VoteTask.submit(task(),
                new VoteTask.Submission(List.of(one("alpha", 95), several(List.of("alpha"), 90))), true);

        var refused = assertInstanceOf(VoteTask.Refused.class, result, "a second vote is refused");
        assertAll("A second vote is refused",
                () -> assertEquals(VoteTask.ALREADY_VOTED, refused.reason(),
                        "the refusal names already_voted"),
                () -> assertFalse(result.accepted(), "the second vote is not accepted"));
    }

    @Test
    @DisplayName("an item with a value for an option part or options for a value part is refused")
    void contradictoryItemShapeRefused() {
        var oneWithValue = VoteTask.submit(task(), new VoteTask.Submission(List.of(
                new VoteTask.Item(QuorumFixtures.QUESTION, List.of("alpha"), new AnswerValue.Text("some text"), 95,
                        RATIONALE),
                several(List.of("alpha"), 90))), false);
        var valueWithKeys = VoteTask.submit(VoteTask.task(QuorumFixtures.QUESTION, 1, "quorum-a",
                        List.of(QuorumFixtures.valuePart(QuorumFixtures.QUESTION)), ToonObject.builder().build()),
                new VoteTask.Submission(List.of(new VoteTask.Item(QuorumFixtures.QUESTION, List.of("alpha"),
                        new AnswerValue.Numeric(BigDecimal.valueOf(3)), 90, RATIONALE))), false);

        assertAll("The item matches the part's answer type",
                () -> assertEquals(VoteTask.INVALID_LINK_ARGS,
                        assertInstanceOf(VoteTask.Refused.class, oneWithValue, "an option item with a value is refused")
                                .reason(), "the option item with a value is invalid_link_args"),
                () -> assertEquals(VoteTask.INVALID_LINK_ARGS,
                        assertInstanceOf(VoteTask.Refused.class, valueWithKeys, "a value item with keys is refused")
                                .reason(), "the value item with keys is invalid_link_args"));
    }

    @Test
    @DisplayName("an item without a rationale is refused invalid_link_args")
    void missingRationaleRefused() {
        var result = VoteTask.submit(task(), new VoteTask.Submission(List.of(one("alpha", 95),
                new VoteTask.Item(QuorumFixtures.SECOND_QUESTION, List.of("alpha"), null, 90, null))), false);

        var refused = assertInstanceOf(VoteTask.Refused.class, result, "the missing rationale is refused");
        assertAll("A missing rationale is invalid_link_args",
                () -> assertEquals(VoteTask.INVALID_LINK_ARGS, refused.reason(),
                        "the refusal names invalid_link_args"),
                () -> assertTrue(refused.detail().contains("rationale"), "the refusal names the rationale"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("entityShapeRefusals")
    @DisplayName("an unknown, missing or duplicate item is refused invalid_link_args")
    void entityShapeRefusals(String variant, VoteTask.Submission submission) {
        var result = VoteTask.submit(task(), submission, false);

        var refused = assertInstanceOf(VoteTask.Refused.class, result, "the malformed submission is refused");
        assertAll("The submission fits the task entity",
                () -> assertEquals(VoteTask.INVALID_LINK_ARGS, refused.reason(),
                        "the refusal names invalid_link_args"));
    }
}
