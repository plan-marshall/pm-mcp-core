/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import static de.planmarshall.workflow.finalize.ChangeMapFixtures.answered;
import static de.planmarshall.workflow.finalize.ChangeMapFixtures.asked;
import static de.planmarshall.workflow.finalize.ChangeMapFixtures.corrected;
import static de.planmarshall.workflow.finalize.ChangeMapFixtures.decided;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Locale;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.QuestionRecord.Reversibility;
import de.planmarshall.workflow.finalize.HardToUndo.Entry;

/**
 * The hard-to-undo list of the change map holds every taken decision of the plan whose reversibility is
 * {@code costly} or {@code irreversible}, {@code irreversible} first, with its title, the option taken, the decider
 * kind and its {@code pm://} URI (PM-WF-30). A hard-to-undo decision that is drawn nowhere is one nobody weighs
 * before the merge. The question ids, decision ids and option keys are the contract of the records; the records are
 * built as values, no store is read.
 */
@EnableGeneratorController
@DisplayName("Hard-to-undo decisions of a plan")
class HardToUndoTest {

    private final String planId = Generators.letterStrings(4, 12).next().toLowerCase(Locale.ROOT);

    private String uri(String questionId) {
        return "pm://plan/" + planId + "/questions#" + questionId;
    }

    @Test
    @DisplayName("lists irreversible before costly and leaves a reversible decision out")
    void listsIrreversibleFirst() {
        List<QuestionRecord> questions = List.of(
                asked("Q-001", "Q-001", Reversibility.COSTLY, "Replace the JSON library"),
                asked("Q-002", "Q-002", Reversibility.REVERSIBLE, "Name the helper"),
                asked("Q-003", "Q-003", Reversibility.IRREVERSIBLE, "Drop the legacy module"),
                answered("Q-001", "D-0001", "replace"),
                answered("Q-002", "D-0002", "short"),
                answered("Q-003", "D-0003", "drop"));
        List<DecisionRecord> log = List.of(decided("D-0001", DeciderKind.QUORUM, "replace"),
                decided("D-0002", DeciderKind.OPERATOR, "short"),
                decided("D-0003", DeciderKind.OPERATOR, "drop"));

        var entries = HardToUndo.of(planId, questions, log);

        assertEquals(List.of(
                        new Entry(Reversibility.IRREVERSIBLE, "Drop the legacy module", "drop", DeciderKind.OPERATOR,
                                uri("Q-003")),
                        new Entry(Reversibility.COSTLY, "Replace the JSON library", "replace", DeciderKind.QUORUM,
                                uri("Q-001"))),
                entries, "Irreversible should precede costly");
    }

    @Test
    @DisplayName("names a later correction as the option and its decider as the one who took it")
    void namesTheCorrectedOption() {
        List<QuestionRecord> questions = List.of(
                asked("Q-010", "Q-010", Reversibility.COSTLY, "Keep the old schema"),
                answered("Q-010", "D-0010", "keep"));
        List<DecisionRecord> log = List.of(decided("D-0010", DeciderKind.SERVER_RULE, "keep"),
                corrected("D-0010", null), corrected("D-0010", "drop"), corrected("D-0099", "other"));

        var entries = HardToUndo.of(planId, questions, log);

        assertEquals(List.of(new Entry(Reversibility.COSTLY, "Keep the old schema", "drop",
                DeciderKind.OPERATOR, uri("Q-010"))), entries, "The correction and its decider stand");
    }

    @Test
    @DisplayName("joins the options of the parts of one decision and takes the title of its latest revision")
    void joinsTheParts() {
        var revised = QuestionRecord.builder().event(QuestionEvent.REVISED)
                .questionId("Q-020").revision(2)
                .decision(new QuestionRecord.Decision("Split the module in two", "Header", "Description",
                        List.of(), Reversibility.IRREVERSIBLE))
                .envelope("{}").at(Instant.EPOCH).build();
        List<QuestionRecord> questions = List.of(
                asked("Q-020", "Q-020", Reversibility.COSTLY, "Split the module"),
                asked("Q-021", "Q-020", null, "unused"),
                revised,
                answered("Q-020", "D-0020", "split"),
                answered("Q-021", "D-0021", "later"));
        List<DecisionRecord> log = List.of(decided("D-0021", DeciderKind.QUORUM, "later"),
                decided("D-0020", DeciderKind.OPERATOR, "split"));

        var entries = HardToUndo.of(planId, questions, log);

        assertEquals(List.of(new Entry(Reversibility.IRREVERSIBLE, "Split the module in two", "split; later",
                DeciderKind.OPERATOR, uri("Q-020"))), entries, "The parts should join into one entry");
    }

    @Test
    @DisplayName("names no decider when the record of the first answered part is missing")
    void namesNoDeciderOfALaterPart() {
        List<QuestionRecord> questions = List.of(
                asked("Q-050", "Q-050", Reversibility.COSTLY, "Split the store"),
                asked("Q-051", "Q-050", null, "unused"),
                answered("Q-050", "D-0050", "split"),
                answered("Q-051", "D-0051", "later"));
        List<DecisionRecord> log = List.of(decided("D-0051", DeciderKind.OPERATOR, "later"));

        var entries = HardToUndo.of(planId, questions, log);

        assertAll(
                () -> assertEquals("split; later", entries.getFirst().optionTaken(), "Both options should join"),
                () -> assertNull(entries.getFirst().decider(), "The first part has no record of a decider"));
    }

    @Test
    @DisplayName("leaves out a decision that is not answered")
    void leavesOutAnOpenDecision() {
        List<QuestionRecord> questions = List.of(
                asked("Q-030", "Q-030", Reversibility.IRREVERSIBLE, "Delete the archive"));

        var entries = HardToUndo.of(planId, questions, List.of());

        assertTrue(entries.isEmpty(), "An open decision was not taken");
    }

    @Test
    @DisplayName("keeps a decision whose decision record is missing, with the keys of its answer")
    void keepsADecisionWithoutItsRecord() {
        List<QuestionRecord> questions = List.of(
                asked("Q-040", "Q-040", Reversibility.IRREVERSIBLE, "Rewrite the history"),
                asked("Q-041", "Q-041", Reversibility.COSTLY, "Rename the package"),
                asked("Q-042", "Q-042", Reversibility.COSTLY, "Move the store"),
                answered("Q-040", "D-0040", "rewrite", "squash"),
                answered("Q-041", "D-0041"),
                answered("Q-042", "D-0042", "move"));
        List<DecisionRecord> log = List.of(decided("D-0042", DeciderKind.ROLE, null));

        var entries = HardToUndo.of(planId, questions, log);

        assertAll(
                () -> assertEquals("rewrite, squash", entries.get(0).optionTaken(),
                        "The answer's keys should be the option"),
                () -> assertNull(entries.get(0).decider(), "A missing record names no decider"),
                () -> assertEquals(HardToUndo.OPTION_NOT_RECORDED, entries.get(1).optionTaken(),
                        "An answer without keys is not recorded"),
                () -> assertEquals("move", entries.get(2).optionTaken(),
                        "A record without a choice falls back"),
                () -> assertEquals(DeciderKind.ROLE, entries.get(2).decider(),
                        "The record's decider should be named"));
    }

    @Test
    @DisplayName("refuses an entry of a reversible decision")
    void refusesAReversibleEntry() {
        var uri = uri("Q-050");

        assertThrows(IllegalArgumentException.class,
                () -> new Entry(Reversibility.REVERSIBLE, "title", "option", DeciderKind.OPERATOR, uri),
                "A reversible decision is no entry");
    }
}
