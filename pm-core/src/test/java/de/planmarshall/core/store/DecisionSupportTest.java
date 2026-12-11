/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.DecisionVote.Outcome;

/**
 * The support per option is derived from the quorum's votes (Model Work Specification, The Decision Structure): the count,
 * the roles and models, the band of the confidences, and the dissent with its rationale. It is a read — nothing is stored
 * — and a vote without a valid answer counts for no option.
 * <p>
 * The ids and confidence values below are the contract of the vote's shape; the roles are the markers of the derivation.
 */
@EnableGeneratorController
@DisplayName("Decision support")
class DecisionSupportTest {

    private static final String QUEUE_TASK_A = "qt-0123456789abcdef";
    private static final String QUEUE_TASK_B = "qt-fedcba9876543210";

    private static DecisionVote vote(String role, String branchKey, int confidence, String rationale) {
        return new DecisionVote(role, false, "opencode", "deepseek-v4.1-flash", QUEUE_TASK_A, Outcome.SUBMITTED,
                branchKey, confidence, rationale);
    }

    private static DecisionVote asker(String branchKey, int confidence) {
        return new DecisionVote("implement", true, null, null, null, null, branchKey, confidence, "the asker reasons");
    }

    @Test
    @DisplayName("the support counts the votes, their roles and models, and their confidence band")
    void supportOfTheAgreeingVotes() {
        var votes = List.of(asker("keep", 80), vote("review", "keep", 60, "the simpler option"),
                vote("qgate", "replace", 90, "the cheaper option"));

        var support = DecisionSupport.derive(votes, List.of("keep", "replace"));

        assertAll("The support follows the votes",
                () -> assertEquals(List.of("keep", "replace"),
                        support.stream().map(OptionSupport::branchKey).toList(),
                        "the support should keep the options' order"),
                () -> assertEquals(2, support.get(0).votes(), "keep should count two votes"),
                () -> assertEquals(List.of("implement", "review"), support.get(0).roles(),
                        "keep should name its two roles"),
                () -> assertEquals(List.of("deepseek-v4.1-flash"), support.get(0).models(),
                        "keep should name the model of its task vote"),
                () -> assertEquals(60, support.get(0).lowestConfidence(), "keep should report its low band"),
                () -> assertEquals(80, support.get(0).highestConfidence(), "keep should report its high band"),
                () -> assertEquals(1, support.get(0).dissent().size(), "keep should carry one dissent"),
                () -> assertEquals("qgate", support.get(0).dissent().getFirst().role(),
                        "the dissent should name its role"),
                () -> assertEquals("the cheaper option", support.get(0).dissent().getFirst().rationale(),
                        "the dissent should keep its rationale"));
    }

    @Test
    @DisplayName("an option no vote chose carries an empty support")
    void optionWithoutVotes() {
        var support = DecisionSupport.derive(List.of(vote("review", "keep", 70, "it is right")),
                List.of("keep", "replace"));

        assertAll("An unchosen option is still offered",
                () -> assertEquals(0, support.get(1).votes(), "replace should count no vote"),
                () -> assertTrue(support.get(1).roles().isEmpty(), "replace should name no role"),
                () -> assertNull(support.get(1).lowestConfidence(), "replace should report no band"),
                () -> assertEquals(1, support.get(1).dissent().size(), "replace should carry one dissent"),
                () -> assertEquals("keep", support.get(1).dissent().getFirst().branchKey(),
                        "the dissent should name the option it chose"));
    }

    @Test
    @DisplayName("a vote without a valid answer counts for no option and dissents against none")
    void voteWithoutAnAnswer() {
        var lost = new DecisionVote("qgate", false, "opencode", "deepseek-v4.1-flash", QUEUE_TASK_B, Outcome.LOST,
                null, null, null);

        var support = DecisionSupport.derive(List.of(vote("review", "keep", 70, "it is right"), lost),
                List.of("keep", "replace"));

        assertAll("A missing vote is no agreement and no dissent",
                () -> assertEquals(1, support.get(0).votes(), "keep should count only the valid vote"),
                () -> assertTrue(support.get(0).dissent().isEmpty(), "keep should carry no dissent"),
                () -> assertEquals(0, support.get(1).votes(), "replace should count no vote"));
    }

    @Test
    @DisplayName("the same model counts once even when two roles voted for the option")
    void distinctRolesAndModels() {
        var votes = List.of(vote("review", "keep", 70, "first"), vote("qgate", "keep", 75, "second"));

        var support = DecisionSupport.derive(votes, List.of("keep"));

        assertAll("A role and a model are named once",
                () -> assertEquals(2, support.getFirst().votes(), "keep should count both votes"),
                () -> assertEquals(List.of("review", "qgate"), support.getFirst().roles(),
                        "both roles should be named"),
                () -> assertEquals(List.of("deepseek-v4.1-flash"), support.getFirst().models(),
                        "the model should be named once"));
    }

    @Test
    @DisplayName("a confidence outside its bounds is refused by the vote")
    void confidenceOutOfBounds() {
        assertThrows(IllegalArgumentException.class, () -> vote("review", "keep", 101, "too sure"),
                "a confidence above 100 should be refused");
    }

    @Test
    @DisplayName("an asking role's vote names no vote task")
    void askerNamesNoTask() {
        assertThrows(IllegalArgumentException.class,
                () -> new DecisionVote("implement", true, null, null, QUEUE_TASK_A, null, "keep", 80, "reasons"),
                "an asking role's vote with a task should be refused");
    }
}
