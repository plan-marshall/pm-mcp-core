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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.DecisionPart;
import de.planmarshall.core.toon.ToonValue.ToonArray;
import de.planmarshall.core.toon.ToonValue.ToonObject;
import de.planmarshall.core.toon.ToonValue.ToonString;

/**
 * The blind input of a vote task (Model Work § Blind Input; {@code PM-WATCH-DISP-45}, {@code PM-WATCH-DISP-52}; deliverable
 * 3): options sorted by {@code branch_key} whatever their recorded order, the asking state's facts beside them, and the
 * whole serialised facts carrying no recommendation, confidence, score or other role's answer.
 */
@EnableGeneratorController
@DisplayName("Blind vote input")
class BlindVoteInputTest {

    private static ToonObject stateFacts() {
        return ToonObject.builder()
                .add("evidence", new ToonArray(List.of(new ToonString("pm://plan/fix-relay/file"))))
                .add("goal", Generators.letterStrings(10, 30).next())
                .build();
    }

    @Test
    @DisplayName("a recommended option listed first reaches the voter sorted by branch_key; the part keeps its order")
    void recommendedOptionListedFirstReachesVoterSorted() {
        var part = QuorumFixtures.onePartWithRecommendedFirst(QuorumFixtures.QUESTION);

        var facts = BlindVoteInput.facts(List.of(part), stateFacts());

        assertAll("The options arrive sorted and the recorded order stays the question's own",
                () -> assertEquals(List.of("alpha", "middle", "zulu"),
                        facts.questions().getFirst().options().stream()
                                .map(BlindVoteInput.Option::branchKey).toList(),
                        "the voter sees the options sorted by branch_key"),
                () -> assertEquals("alpha", facts.questions().getFirst().options().getFirst().branchKey(),
                        "the first sorted option is alpha"),
                () -> assertEquals(List.of("zulu", "alpha", "middle"),
                        part.options().stream().map(DecisionPart.PartOption::branchKey).toList(),
                        "the question's own representation keeps the recorded order"),
                () -> assertEquals(QuorumFixtures.QUESTION, facts.questions().getFirst().questionId(),
                        "the facts carry the question id"));
    }

    @Test
    @DisplayName("the whole serialised facts carry no recommendation, confidence, score or other role's answer")
    void serialisedFactsCarryNoWithheldValues() {
        var part = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha", 93,
                "ASKER-RATIONALE-SECRET-VALUE", DecisionPart.DecisionKind.APPROACH,
                QuorumFixtures.option("beta", "Beta"), QuorumFixtures.option("alpha", "Alpha"));
        var facts = BlindVoteInput.facts(List.of(part), stateFacts());

        var serialised = facts.serialised();

        assertAll("The serialised facts carry only the blind fields",
                () -> assertFalse(serialised.contains("ASKER-RATIONALE-SECRET-VALUE"),
                        "the asker's rationale is withheld"),
                () -> assertFalse(serialised.contains("recommendation"),
                        "no recommendation member is rendered"),
                () -> assertFalse(serialised.contains("confidence"),
                        "neither the asker's confidence nor a score is rendered"),
                () -> assertFalse(serialised.contains("93"),
                        "the confidence value itself is absent"),
                () -> assertFalse(serialised.contains("score"), "the declaration's score is withheld"),
                () -> assertTrue(serialised.contains(part.questionText()),
                        "the question text is carried"),
                () -> assertTrue(serialised.contains("decision_kind")
                        && serialised.contains("answer_type"), "the kind and the answer type are carried"),
                () -> assertTrue(serialised.contains("alpha") && serialised.contains("beta"),
                        "the options are carried sorted"),
                () -> assertTrue(serialised.contains("pm://plan/fix-relay/file")
                        && serialised.contains("goal"), "the asking state's facts and evidence are carried"));
    }

    @Test
    @DisplayName("a value part carries its answer type and no options")
    void valuePartCarriesNoOptions() {
        var facts = BlindVoteInput.facts(List.of(QuorumFixtures.valuePart(QuorumFixtures.QUESTION)), stateFacts());

        assertAll("A value part carries no options",
                () -> assertEquals("value", facts.questions().getFirst().answerType(),
                        "the answer type is value"),
                () -> assertTrue(facts.questions().getFirst().options().isEmpty(),
                        "a value part offers no options"));
    }

    @Test
    @DisplayName("a repeated question and withheld asking-state fields are refused")
    void malformedInputIsRefused() {
        var part = QuorumFixtures.onePart(QuorumFixtures.QUESTION, "alpha");
        var repeated = List.of(part, part);
        var state = stateFacts();
        var collidingState = ToonObject.builder().add("questions", new ToonString("mine")).build();
        var facts = BlindVoteInput.facts(List.of(part), collidingState);
        var leakyState = ToonObject.builder().add("recommendation", new ToonString("alpha")).build();
        var leakyFacts = BlindVoteInput.facts(List.of(part), leakyState);
        var nestedLeak = ToonObject.builder().add("evidence",
                ToonObject.builder().add("rationale", new ToonString("hidden")).build()).build();
        var nestedFacts = BlindVoteInput.facts(List.of(part), nestedLeak);

        assertAll("Malformed blind facts are refused",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> BlindVoteInput.facts(repeated, state),
                        "a question repeated in one vote task is refused"),
                () -> assertThrows(IllegalArgumentException.class, facts::toToon,
                        "the questions owned by the vote facts cannot be overwritten"),
                () -> assertThrows(IllegalArgumentException.class, leakyFacts::toToon,
                        "a recommendation in state facts is refused"),
                () -> assertThrows(IllegalArgumentException.class, nestedFacts::toToon,
                        "a nested withheld field is refused"));
    }
}
