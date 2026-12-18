/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.IdentityColour;
import de.planmarshall.core.store.ProjectMark;

/**
 * The proposal of a project's identity mark (Provenance item 4): letters from the id and the active projects, colour as
 * the least-used among the active projects, and the collision steps in the stated order.
 */
@DisplayName("Project mark proposal")
class ProjectMarkProposalTest {

    @Test
    @DisplayName("drops the leading words shared with another active project")
    void dropsSharedLeadingWords() {
        var proposal = ProjectMarkProposal.propose("pm-mcp-core",
                List.of(new ActiveIdentity("pm-mcp-clients", "CL")), List.of());

        assertAll("the shared prefix is dropped",
                () -> assertEquals("CR", proposal.letters(), "The one left word gives CR"),
                () -> assertEquals(IdentityColour.INDIGO, proposal.colour(), "The least-used colour is first"),
                () -> assertNull(proposal.glyph(), "The proposal names no glyph"));
    }

    @Test
    @DisplayName("one word gives its first letter and its next consonant")
    void oneWordGivesFirstLetterAndNextConsonant() {
        var consonant = IdentityLetters.propose("core", List.of(), Set.of());
        var vowel = IdentityLetters.propose("ocean", List.of(), Set.of());

        assertAll("the single-word pairs",
                () -> assertEquals("CR", consonant, "core should give its first letter and next consonant"),
                () -> assertEquals("OC", vowel, "ocean should give its first letter and next consonant"));
    }

    @Test
    @DisplayName("two or more words give their initials")
    void twoOrMoreWordsGiveInitials() {
        var two = IdentityLetters.propose("alpha beta", List.of(), Set.of());
        var three = IdentityLetters.propose("alpha beta gamma", List.of(), Set.of());

        assertAll("the multi-word pairs",
                () -> assertEquals("AB", two, "Two words should give their initials"),
                () -> assertEquals("AB", three, "Three words should give the first two initials"));
    }

    @Test
    @DisplayName("when every word is shared the initials of the whole id are used")
    void noWordLeftGivesWholeIdInitials() {
        var proposal = ProjectMarkProposal.propose("pm-mcp-core",
                List.of(new ActiveIdentity("pm-mcp-core-extra", null)), List.of());

        assertEquals("PM", proposal.letters(), "The whole id should give PM");
    }

    @Test
    @DisplayName("a taken pair moves through the next consonant, next letter and a digit in order")
    void collisionStepsInOrder() {
        var consonantTaken = IdentityLetters.propose("clients", List.of(), Set.of("CL"));
        var letterTaken = IdentityLetters.propose("clients", List.of(), Set.of("CL", "CN", "CT", "CS"));
        var digitTaken = IdentityLetters.propose("clients", List.of(),
                Set.of("CL", "CN", "CT", "CS", "CI", "CE"));
        var free = IdentityLetters.freePairs("core", List.of(), Set.of("CR"), 3);

        assertAll("the collision order",
                () -> assertEquals("CN", consonantTaken, "The next consonant should follow a taken base"),
                () -> assertEquals("CI", letterTaken, "The next letter should follow the consonants"),
                () -> assertEquals("C2", digitTaken, "A letter and a digit should follow the letters"),
                () -> assertEquals(List.of("CE", "C2", "C3"), free, "The free pairs should keep the order"));
    }

    @Test
    @DisplayName("a zero limit offers no free alternative")
    void zeroLimitOffersNone() {
        var free = IdentityLetters.freePairs("core", List.of(), Set.of(), 0);

        assertEquals(List.of(), free, "A zero limit should offer no alternative");
    }

    @Test
    @DisplayName("the least-used colour of the active projects is proposed, ties in declaration order")
    void leastUsedColour() {
        var proposal = ProjectMarkProposal.propose("pm-mcp-core", List.of(),
                List.of(IdentityColour.INDIGO, IdentityColour.INDIGO, IdentityColour.OCEAN));
        var tie = ProjectMarkProposal.propose("pm-mcp-core", List.of(),
                List.of(IdentityColour.OCEAN, IdentityColour.OCEAN, IdentityColour.INDIGO, IdentityColour.INDIGO,
                        IdentityColour.LAGOON, IdentityColour.PINE, IdentityColour.MOSS, IdentityColour.OCHRE,
                        IdentityColour.RUST, IdentityColour.BRICK, IdentityColour.PLUM, IdentityColour.SLATE));
        var allOnce = ProjectMarkProposal.propose("pm-mcp-core", List.of(), List.of(IdentityColour.values()));

        assertAll("the least-used colour",
                () -> assertEquals(IdentityColour.LAGOON, proposal.colour(),
                        "The first unused colour should be proposed"),
                () -> assertEquals(IdentityColour.INDIGO, allOnce.colour(),
                        "A positive tie should pick the first declared colour"),
                () -> assertEquals(IdentityColour.LAGOON, tie.colour(),
                        "The least-used colour should win over the used ones"));
    }

    @Test
    @DisplayName("a taken pair is skipped and the proposal returns the first free candidate")
    void proposalSkipsTakenPairs() {
        var proposal = ProjectMarkProposal.propose("pm-mcp-core",
                List.of(new ActiveIdentity("pm-mcp-clients", "CR")), List.of());

        assertEquals("CE", proposal.letters(), "The first free candidate should be proposed");
    }

    @Test
    @DisplayName("the pure function depends only on its arguments")
    void pureFunction() {
        var first = ProjectMarkProposal.propose("pm-mcp-core", List.of(), List.of());
        var second = ProjectMarkProposal.propose("pm-mcp-core", List.of(), List.of());

        assertEquals(new ProjectMark("PM", IdentityColour.INDIGO, null), first, "The proposal is deterministic");
        assertEquals(first, second, "Two calls give the same proposal");
    }
}
