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

import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.DecisionVote.Outcome;

/**
 * One vote of a quorum decision (Store Schemas Specification, Decision Log, the {@code vote} member): the role, the
 * asking-role flag, the vote task and its outcome, the chosen option, the confidence and the rationale. The ids are the
 * contract of the record and of the queue-task grammar.
 */
@EnableGeneratorController
@DisplayName("Decision vote")
class DecisionVoteTest {

    private static final String QUEUE_TASK = "qt-0123456789abcdef";

    @Test
    @DisplayName("a vote task's vote names its task and outcome")
    void voteTask() {
        var vote = new DecisionVote("review", false, "opencode", "deepseek-v4.1-flash:32b", QUEUE_TASK,
                Outcome.SUBMITTED, "keep", 70, "the simpler option");

        assertAll("A vote task's vote keeps its facts",
                () -> assertEquals("review", vote.role(), "the vote should carry its role"),
                () -> assertEquals("deepseek-v4.1-flash:32b", vote.model(), "the vote should carry its model"),
                () -> assertTrue(vote.chose(), "the vote should name an option"),
                () -> assertEquals(Outcome.SUBMITTED, vote.taskOutcome(), "the vote should carry its outcome"));
    }

    @Test
    @DisplayName("a vote task's vote without a task is refused")
    void voteTaskWithoutTask() {
        assertThrows(IllegalArgumentException.class, () -> new DecisionVote("review", false, "opencode", "model", null,
                        Outcome.SUBMITTED, "keep", 70, "the simpler option"),
                "a vote task's vote should name its task");
    }

    @Test
    @DisplayName("the asking role's vote names no task and no outcome")
    void askerWithoutTask() {
        var vote = new DecisionVote("implement", true, null, null, null, null, "keep", 80, "the work is bounded");

        assertAll("The asking role's vote is minimal",
                () -> assertNull(vote.harness(), "the asker should name no harness"),
                () -> assertNull(vote.queueTaskId(), "the asker should name no task"));
    }

    @Test
    @DisplayName("the asking role's vote with a task is refused")
    void askerWithTask() {
        assertThrows(IllegalArgumentException.class, () -> new DecisionVote("implement", true, null, null, QUEUE_TASK,
                        null, "keep", 80, "the work is bounded"),
                "the asking role's vote should name no task");
    }

    @Test
    @DisplayName("a confidence outside its bounds is refused")
    void confidenceOutOfBounds() {
        assertThrows(IllegalArgumentException.class, () -> new DecisionVote("review", false, "opencode", "model",
                        QUEUE_TASK, Outcome.SUBMITTED, "keep", 101, "the simpler option"),
                "a confidence above 100 should be refused");
    }

    @Test
    @DisplayName("a role outside its grammar is refused")
    void roleOutsideItsGrammar() {
        assertThrows(IllegalArgumentException.class, () -> new DecisionVote("Review", true, null, null, null, null,
                        "keep", 80, "the work is bounded"),
                "an upper-case role should be refused");
    }

    @Test
    @DisplayName("a rationale above its bound is refused")
    void rationaleAboveItsBound() {
        var rationale = "x".repeat(501);

        assertThrows(IllegalArgumentException.class,
                () -> new DecisionVote("review", false, "opencode", "model", QUEUE_TASK, Outcome.SUBMITTED, "keep", 70,
                        rationale),
                "a rationale above 500 characters should be refused");
    }

    @Test
    @DisplayName("an outcome reads back from its wire name")
    void outcomeFromWireName() {
        assertAll("The outcomes read back",
                () -> assertEquals(Outcome.SUBMITTED, Outcome.fromWireName("submitted").orElseThrow(),
                        "submitted should read back"),
                () -> assertTrue(Outcome.fromWireName("answered").isEmpty(), "an unknown outcome should read none"));
    }
}
