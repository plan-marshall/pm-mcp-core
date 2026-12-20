/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.setup;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.IdentityMarkAnnouncer;
import de.planmarshall.core.service.IdentityMarkEvent;
import de.planmarshall.core.store.IdentityColour;
import de.planmarshall.core.store.IdentityGlyph;
import de.planmarshall.core.store.IdentityMarkRefusal;
import de.planmarshall.core.store.ProjectMark;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.setup.ProjectMarkActs.ActiveProject;
import de.planmarshall.workflow.setup.ProjectMarkActs.Applied;
import de.planmarshall.workflow.setup.ProjectMarkActs.Refused;

/**
 * The project's identity mark acts (Provenance items 4 to 7): the proposal read, the act that sets the mark at
 * {@code project.identity}, in the project's settings and on the restore of an archived project, and the one event
 * each accepted change announces.
 */
@EnableGeneratorController
@DisplayName("Project mark acts")
class ProjectMarkActsTest {

    private static final String FIRST_LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final String SECOND_LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";

    private static ProjectMark mark(String letters, IdentityColour colour, @Nullable IdentityGlyph glyph) {
        return new ProjectMark(letters, colour, glyph);
    }

    private static String projectId() {
        return CoreGenerators.lowerCaseWords(3, 12).next();
    }

    private static String otherProjectId(String taken) {
        var other = projectId();
        while (other.equals(taken)) {
            other = projectId();
        }
        return other;
    }

    private static String letters() {
        return Generators.strings(FIRST_LETTERS, 1, 1).next() + Generators.strings(SECOND_LETTERS, 1, 1).next();
    }

    private static String otherLetters(String taken) {
        var other = letters();
        while (other.equals(taken)) {
            other = letters();
        }
        return other;
    }

    private static IdentityColour colour() {
        return Generators.enumValues(IdentityColour.class).next();
    }

    private static IdentityGlyph glyph() {
        return Generators.enumValues(IdentityGlyph.class).next();
    }

    @Test
    @DisplayName("the proposal is a read and returns the letters and least-used colour")
    void proposalIsARead() {
        var active = List.of(new ActiveProject("pm-mcp-clients", mark("CL", IdentityColour.OCEAN, null)));

        var proposed = ProjectMarkActs.propose("pm-mcp-core", active);

        assertAll("the proposal read",
                () -> assertEquals("CR", proposed.letters(), "The shared prefix drops to CR"),
                () -> assertEquals(IdentityColour.INDIGO, proposed.colour(), "The least-used colour is indigo"),
                () -> assertNull(proposed.glyph(), "The proposal names no glyph"));
    }

    @Test
    @DisplayName("setting the mark at project.identity announces project.mark_changed once")
    void setAtIdentityAnnouncesTheChange() {
        var requested = mark("AB", IdentityColour.PLUM, IdentityGlyph.BELL);
        var active = List.of(new ActiveProject("other-project", mark("ZZ", IdentityColour.OCEAN, null)));
        IdentityMarkAnnouncer events = createMock(IdentityMarkAnnouncer.class);
        events.announce(IdentityMarkEvent.PROJECT_MARK_CHANGED, "pm-mcp-core", null, "AB");
        expectLastCall();
        replay(events);

        var result = ProjectMarkActs.setAtIdentity("pm-mcp-core", requested, active, events);

        var applied = assertInstanceOf(Applied.class, result, "The free mark is applied");
        assertAll("the applied mark at identity",
                () -> assertEquals(requested, applied.mark(), "The requested mark is applied"),
                () -> assertNull(applied.previous(), "No previous mark exists at identity"),
                () -> assertEquals("set_identity_mark", ProjectMarkActs.ACT_NAME, "The act keeps its wire name"));
        verify(events);
    }

    @Test
    @DisplayName("changing the mark in the settings announces the old and new pair once")
    void changeInSettingsAnnouncesOldAndNewPair() {
        var project = projectId();
        var previousLetters = letters();
        var requestedLetters = otherLetters(previousLetters);
        var previous = mark(previousLetters, colour(), null);
        var requested = mark(requestedLetters, colour(), glyph());
        var active = List.of(new ActiveProject(project, previous),
                new ActiveProject(otherProjectId(project),
                        mark(otherLetters(requestedLetters), colour(), null)));
        IdentityMarkAnnouncer events = createMock(IdentityMarkAnnouncer.class);
        events.announce(IdentityMarkEvent.PROJECT_MARK_CHANGED, project, previousLetters, requestedLetters);
        expectLastCall();
        replay(events);

        var applied = assertInstanceOf(Applied.class,
                ProjectMarkActs.changeInSettings(project, requested, active, events),
                "The free mark should be applied in the settings");

        assertAll("the settings change",
                () -> assertEquals(requested, applied.mark(), "The requested mark is applied"),
                () -> assertEquals(previous, applied.previous(), "The previous mark is carried"));
        verify(events);
    }

    @Test
    @DisplayName("a used pair is refused with the free alternatives and announces no event")
    void usedPairRefusedWithFreeAlternatives() {
        var active = List.of(new ActiveProject("pm-mcp-core", mark("CR", IdentityColour.INDIGO, null)));
        IdentityMarkAnnouncer events = createMock(IdentityMarkAnnouncer.class);
        replay(events);

        var refused = assertInstanceOf(Refused.class,
                ProjectMarkActs.setAtIdentity("pm-mcp-clients", mark("CR", IdentityColour.OCEAN, null), active,
                        events),
                "The pair in use should be refused");

        var refusal = refused.refusal();
        assertAll("the refusal carries the free alternatives",
                () -> assertEquals(IdentityMarkRefusal.REASON, refusal.code(), "The refusal reason is the code"),
                () -> assertEquals("pm-mcp-core", refusal.owner(), "The holder should be named"),
                () -> assertEquals("CR", refusal.letters(), "The used pair should be named"),
                () -> assertFalse(refusal.freePairs().isEmpty(), "Free alternatives should be carried"),
                () -> assertFalse(refusal.freePairs().contains("CR"), "The used pair is no alternative"),
                () -> assertEquals("pm-mcp-core uses CR. Free pairs: CL, CN, CT.", refusal.message(),
                        "The refusal sentence follows the example"));
        verify(events);
    }

    @Test
    @DisplayName("a refused settings change keeps the old mark and announces nothing")
    void refusedSettingsChangeLeavesOldMark() {
        var project = projectId();
        var holder = otherProjectId(project);
        var used = letters();
        var previous = mark(otherLetters(used), colour(), null);
        var active = List.of(new ActiveProject(project, previous),
                new ActiveProject(holder, mark(used, colour(), null)));
        IdentityMarkAnnouncer events = createMock(IdentityMarkAnnouncer.class);
        replay(events);

        var refused = assertInstanceOf(Refused.class,
                ProjectMarkActs.changeInSettings(project, mark(used, colour(), null), active, events),
                "Another project's pair should be refused in the settings");

        assertAll("the refused settings change",
                () -> assertEquals(holder, refused.refusal().owner(), "The holder should be named"),
                () -> assertEquals(used, refused.refusal().letters(), "The used pair should be named"));
        verify(events);
    }

    @Test
    @DisplayName("the restore of an archived project is refused with the same refusal")
    void restoreUsesTheSameRefusal() {
        var used = letters();
        var target = projectId();
        var active = List.of(new ActiveProject(projectId(), mark(used, colour(), null)));
        var requested = mark(used, colour(), null);
        IdentityMarkAnnouncer identityEvents = createMock(IdentityMarkAnnouncer.class);
        replay(identityEvents);
        IdentityMarkAnnouncer restoreEvents = createMock(IdentityMarkAnnouncer.class);
        replay(restoreEvents);

        var atIdentity = assertInstanceOf(Refused.class,
                ProjectMarkActs.setAtIdentity(target, requested, active, identityEvents),
                "The identity act should refuse the used pair");
        var restored = assertInstanceOf(Refused.class,
                ProjectMarkActs.restoreArchived(target, requested, active, restoreEvents),
                "The restore act should refuse the used pair");

        assertEquals(atIdentity.refusal(), restored.refusal(), "The restore uses the same refusal");
        verify(identityEvents);
        verify(restoreEvents);
    }

    @Test
    @DisplayName("the pair of an archived project is free again and its restore is accepted")
    void archivedPairIsFreeAgain() {
        var project = projectId();
        var requestedLetters = letters();
        var requested = mark(requestedLetters, colour(), null);
        IdentityMarkAnnouncer events = createMock(IdentityMarkAnnouncer.class);
        events.announce(IdentityMarkEvent.PROJECT_MARK_CHANGED, project, null, requestedLetters);
        expectLastCall();
        replay(events);

        var applied = assertInstanceOf(Applied.class,
                ProjectMarkActs.restoreArchived(project, requested, List.of(), events),
                "An archived project's pair should be free");

        assertEquals(requested, applied.mark(), "The restored mark should be accepted");
        verify(events);
    }

    @Test
    @DisplayName("two projects with the same colour and glyph but different letters are accepted")
    void sameColourAndGlyphDifferentLettersAccepted() {
        var active = List.of(new ActiveProject("pm-mcp-core",
                mark("CR", IdentityColour.INDIGO, IdentityGlyph.STAR)));
        var requested = mark("CL", IdentityColour.INDIGO, IdentityGlyph.STAR);
        IdentityMarkAnnouncer events = createMock(IdentityMarkAnnouncer.class);
        events.announce(IdentityMarkEvent.PROJECT_MARK_CHANGED, "pm-mcp-clients", null, "CL");
        expectLastCall();
        replay(events);

        var applied = assertInstanceOf(Applied.class,
                ProjectMarkActs.setAtIdentity("pm-mcp-clients", requested, active, events),
                "Only the letters must be unique");

        assertSame(IdentityColour.INDIGO, applied.mark().colour(), "The shared colour is accepted");
        assertEquals(IdentityGlyph.STAR, applied.mark().glyph(), "The shared glyph is accepted");
        verify(events);
    }

    @Test
    @DisplayName("a settings change without the active project is refused")
    void changeInSettingsNeedsTheProject() {
        var project = projectId();
        var active = List.of(new ActiveProject(otherProjectId(project), mark(letters(), colour(), null)));
        IdentityMarkAnnouncer events = createMock(IdentityMarkAnnouncer.class);
        replay(events);

        var requested = mark(letters(), colour(), null);
        var thrown = assertThrows(IllegalArgumentException.class,
                () -> ProjectMarkActs.changeInSettings(project, requested, active, events),
                "A missing active project should be refused");

        assertTrue(thrown.getMessage().contains("not among the active projects"),
                "The refusal should name the missing active project");
        verify(events);
    }

    @Test
    @DisplayName("a restore with a stored previous mark announces the old and new pair")
    void restoreWithPreviousAnnouncesOldAndNewPair() {
        var project = projectId();
        var previousLetters = letters();
        var requestedLetters = otherLetters(previousLetters);
        var previous = mark(previousLetters, colour(), null);
        var requested = mark(requestedLetters, colour(), null);
        IdentityMarkAnnouncer events = createMock(IdentityMarkAnnouncer.class);
        events.announce(IdentityMarkEvent.PROJECT_MARK_CHANGED, project, previousLetters, requestedLetters);
        expectLastCall();
        replay(events);

        var applied = assertInstanceOf(Applied.class,
                ProjectMarkActs.restoreArchived(project, requested, previous, List.of(), events),
                "The stored previous mark should be carried on restore");

        assertAll("the restored mark carries its previous pair",
                () -> assertEquals(requested, applied.mark(), "The requested mark should be applied"),
                () -> assertEquals(previous, applied.previous(), "The stored previous mark should be kept"));
        verify(events);
    }
}
