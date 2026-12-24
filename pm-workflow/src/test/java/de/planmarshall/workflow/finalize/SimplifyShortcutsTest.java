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

import static de.planmarshall.workflow.finalize.SectionFixtures.completed;
import static de.planmarshall.workflow.finalize.SectionFixtures.design;
import static de.planmarshall.workflow.finalize.SectionFixtures.shortcut;
import static de.planmarshall.workflow.finalize.SectionFixtures.words;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.OwnCall;
import de.planmarshall.workflow.finalize.ProposalRecord.Disposition;
import de.planmarshall.workflow.finalize.SimplifyStep.Shortcut;

/**
 * A writer's deliberate shortcut stands until the condition that ends it has occurred (PM-WF-11). The simplify
 * review, which sees only code that looks removable, would otherwise propose its removal: so the review is given the
 * shortcuts as facts, and the server refuses a proposal over the site of one that has not ended, naming it, in place
 * of dropping the proposal or trusting the model that the condition occurred. The fact names and the refusal code
 * are the contract.
 */
@EnableGeneratorController
@DisplayName("Shortcuts of the plan in the simplify review")
class SimplifyShortcutsTest {

    // The paths, the task id and the decision id are fixture values of their grammars.
    private static final String SITE = "src/main/java/de/example/Buffer.java";
    private static final String OTHER = "src/main/java/de/example/Other.java";

    private static final OwnCall.Recorded SHORTCUT = shortcut("D-0007", SITE);

    private static List<Shortcut> shortcuts(Set<String> ended) {
        var calls = OwnCallsSection.of(List.of(completed("TASK-001", "D1", design("D-0006"), SHORTCUT)));
        return SimplifyStep.shortcuts(calls, ended);
    }

    private static SimplifyProposal proposal(String file) {
        return new SimplifyProposal(file, words(), words());
    }

    @Test
    @DisplayName("gives the review the shortcuts with site, limit and ends_when; a design call is none (fact names)")
    void givesTheReviewTheShortcuts() {
        var facts = SimplifyStep.reviewFacts(List.of(), shortcuts(Set.of()));

        var expected = new LinkedHashMap<String, Object>();
        expected.put("id", "D-0007");
        expected.put("site", SHORTCUT.call().site());
        expected.put("limit", SHORTCUT.call().limit());
        expected.put("ends_when", SHORTCUT.call().endsWhen());
        expected.put("ended", false);
        assertAll("The facts carry the one shortcut",
                () -> assertEquals(List.of(expected), facts.get("shortcuts"), "The shortcut is a fact of the review"),
                () -> assertEquals(List.of(), facts.get("clone_candidates"), "The candidates stay a fact"));
    }

    @Test
    @DisplayName("refuses a submission with a proposal over the site of a standing shortcut, naming both")
    void refusesAProposalOverAStandingShortcut() {
        var proposals = List.of(proposal(OTHER), proposal(SITE));
        var standing = shortcuts(Set.of());

        var refused = assertThrows(SimplifyStep.ProposalRefused.class,
                () -> SimplifyStep.recordProposals(proposals, 1, standing),
                "A proposal over a standing shortcut is refused");

        assertAll("The refusal names the proposal and the shortcut",
                () -> assertEquals("invalid_link_args", refused.code(), "The refusal carries its code"),
                () -> assertEquals(1, refused.getIndex(), "The refusal names the proposal"),
                () -> assertEquals("D-0007", refused.getShortcutId(), "The refusal names the shortcut"),
                () -> assertTrue(refused.detail().startsWith("proposals[1] changes '" + SITE + "'"),
                        "The detail names the item and its file"),
                () -> assertTrue(refused.detail().contains("D-0007 (" + SHORTCUT.call().site() + ")"),
                        "The detail names the shortcut and its site"),
                () -> assertTrue(refused.detail().endsWith(String.valueOf(SHORTCUT.call().endsWhen())),
                        "The detail names the ending condition"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"./src/main/java/de/example/Buffer.java", "src//main/java/de/example/Buffer.java",
            "src/main/./java/de/example/Buffer.java", "src/main/java/de/example/Buffer.java/"})
    @DisplayName("refuses a proposal that spells the file of a standing shortcut's site another way")
    void refusesAnotherSpellingOfTheSite(String file) {
        var proposals = List.of(proposal(file));
        var standing = shortcuts(Set.of());

        var refused = assertThrows(SimplifyStep.ProposalRefused.class,
                () -> SimplifyStep.recordProposals(proposals, 1, standing),
                "Another spelling of the file is refused");

        assertEquals("D-0007", refused.getShortcutId(), "The refusal names the shortcut");
    }

    @Test
    @DisplayName("records a proposal over the site once the ending condition is recorded as occurred")
    void recordsAProposalOverAnEndedShortcut() {
        var ended = shortcuts(Set.of("D-0007"));

        var records = SimplifyStep.recordProposals(List.of(proposal(SITE)), 4, ended);

        assertAll("The proposal is recorded",
                () -> assertEquals(List.of("SP-4"), records.stream().map(ProposalRecord::proposalId).toList(),
                        "The proposal takes the next number"),
                () -> assertEquals(Disposition.OPEN, records.getFirst().disposition(), "The proposal is open"),
                () -> assertEquals(List.of(true), ended.stream().map(Shortcut::ended).toList(),
                        "The shortcut is given as ended"));
    }

    @Test
    @DisplayName("records a proposal over another file beside a standing shortcut")
    void recordsAProposalOverAnotherFile() {
        var records = SimplifyStep.recordProposals(List.of(proposal(OTHER)), 1, shortcuts(Set.of()));

        assertEquals(1, records.size(), "A proposal beside the site is recorded");
    }

    @Test
    @DisplayName("leaves a plan without a shortcut unchanged: the same facts and the same records")
    void leavesAPlanWithoutShortcutsUnchanged() {
        var none = SimplifyStep.shortcuts(OwnCallsSection.of(List.of(completed("TASK-001", "D1",
                design("D-0001")))), Set.of());
        var proposals = List.of(proposal(SITE), proposal(OTHER));

        assertAll("Nothing changes without a shortcut",
                () -> assertEquals(List.of(), none, "A design call is no shortcut"),
                () -> assertEquals(SimplifyStep.reviewFacts(List.of()), SimplifyStep.reviewFacts(List.of(), none),
                        "The facts are those without shortcuts"),
                () -> assertFalse(SimplifyStep.reviewFacts(List.of(), none).containsKey("shortcuts"),
                        "The facts carry no shortcuts member"),
                () -> assertEquals(List.of(new ProposalRecord("SP-2", proposals.getFirst(), Disposition.OPEN),
                                new ProposalRecord("SP-3", proposals.getLast(), Disposition.OPEN)),
                        SimplifyStep.recordProposals(proposals, 2, none), "Every proposal is recorded open"));
    }
}
