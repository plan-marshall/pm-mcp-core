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

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.EpicColour;
import de.planmarshall.core.store.EpicMark;
import de.planmarshall.core.store.IdentityMarkRefusal;

/**
 * The proposal of an epic's identity mark (Provenance item 4): the first of six tones no active epic of the project
 * uses, repeating from the seventh active epic, and letters over the epic's title and the active epics of the project.
 */
@DisplayName("Epic mark proposal")
class EpicMarkProposalTest {

    @Test
    @DisplayName("proposes the first of six tones no active epic uses and repeats from the seventh")
    void toneProgression() {
        var first = EpicMarkProposal.propose("Epic one", List.of(), List.of()).colour();
        var second = EpicMarkProposal.propose("Epic two", List.of(),
                List.of(EpicColour.TONE_1)).colour();
        var sixth = EpicMarkProposal.propose("Epic six", List.of(),
                List.of(EpicColour.TONE_1, EpicColour.TONE_2, EpicColour.TONE_3, EpicColour.TONE_4,
                        EpicColour.TONE_5)).colour();
        var seventh = EpicMarkProposal.propose("Epic seven", List.of(),
                List.of(EpicColour.TONE_1, EpicColour.TONE_2, EpicColour.TONE_3, EpicColour.TONE_4,
                        EpicColour.TONE_5, EpicColour.TONE_6)).colour();

        assertAll("the tone progression",
                () -> assertEquals(EpicColour.TONE_1, first, "The first tone should be proposed first"),
                () -> assertEquals(EpicColour.TONE_2, second, "The next free tone should follow"),
                () -> assertEquals(EpicColour.TONE_6, sixth, "The sixth free tone should be tone six"),
                () -> assertEquals(EpicColour.TONE_1, seventh, "The seventh active epic repeats tone one"));
    }

    @Test
    @DisplayName("ignores the hue colours of active epics when it picks a tone")
    void hueColoursAreNotTones() {
        var proposal = EpicMarkProposal.propose("Epic one", List.of(),
                List.of(EpicColour.INDIGO, EpicColour.RUST, EpicColour.SLATE));

        assertEquals(EpicColour.TONE_1, proposal.colour(), "A hue should leave the tones untouched");
    }

    @Test
    @DisplayName("proposes letters over the title and the active epics of the project")
    void lettersOverTitleAndActiveEpics() {
        var dropped = EpicMarkProposal.propose("Identity marks",
                List.of(new ActiveIdentity("Identity payments", "IP")), List.of());
        var initials = EpicMarkProposal.propose("Epic one", List.of(), List.of());

        assertAll("the epic letters proposal",
                () -> assertEquals("MR", dropped.letters(),
                        "Dropping the shared leading word should give MR"),
                () -> assertEquals("EO", initials.letters(), "Two words should give their initials"));
    }

    @Test
    @DisplayName("skips a taken pair by the same collision order as the project proposal")
    void skipsTakenPair() {
        var proposal = EpicMarkProposal.propose("Epic one",
                List.of(new ActiveIdentity("Epic other", "ON")), List.of());

        assertEquals("OE", proposal.letters(), "The collision order should move to OE");
    }

    @Test
    @DisplayName("a used pair among the active epics of the project is refused with free alternatives")
    void refusalAmongActiveEpics() {
        var active = List.of(new ActiveIdentity("Epic one", "EO"));

        var refusal = IdentityMarkRules.pairInUse("Epic two", "EO", active).orElseThrow();

        assertAll("the epic pair-in-use refusal",
                () -> assertEquals(IdentityMarkRefusal.REASON, refusal.reason(),
                        "The refusal should carry the contract reason"),
                () -> assertEquals("Epic one", refusal.owner(), "The holder epic should be named"),
                () -> assertEquals("EO", refusal.letters(), "The taken pair should be named"),
                () -> assertEquals(Optional.empty(), IdentityMarkRules.pairInUse("Epic two", "EN", active),
                        "A free epic pair should have no refusal"));
    }

    @Test
    @DisplayName("a hue colour on an epic takes no tone and keeps the proposal's letters")
    void hueColourDoesNotChangeLetters() {
        var proposal = EpicMarkProposal.propose("Epic one", List.of(),
                List.of(EpicColour.INDIGO, EpicColour.RUST, EpicColour.SLATE));

        assertEquals(new EpicMark("EO", EpicColour.TONE_1), proposal, "Hues should leave the tone at one");
    }
}
