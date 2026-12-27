/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.createStrictControl;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.function.Consumer;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AnnouncedMark;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.IdentityMarkAnnouncer;
import de.planmarshall.core.service.IdentityMarkEvent;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.EpicColour;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicIdentity;
import de.planmarshall.core.store.EpicIdentityStore;
import de.planmarshall.core.store.EpicMark;
import de.planmarshall.core.store.IdentityMarkRefusal;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.workflow.epic.EpicIdentityActs.ActRefused;
import de.planmarshall.workflow.epic.EpicIdentityActs.Applied;
import de.planmarshall.workflow.epic.EpicIdentityActs.ProjectEpic;
import de.planmarshall.workflow.epic.EpicIdentityActs.Refused;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * The epic's identity mark acts (Provenance items 2, 4 and 7): the proposal read with the tones of the project's
 * hue, the act that sets the mark at {@code start-epic.ready} and in the epic's settings, the refusal of a pair in
 * use among the active epics, and the event each accepted change announces.
 */
@DisplayName("Epic identity acts")
class EpicIdentityActsTest {

    private static final Instant AT = Instant.parse("2026-12-18T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);

    /** The mark {@code IM} in the first tone, as the event carries it. */
    private static final AnnouncedMark IM = new AnnouncedMark("IM", "tone:1", null);

    @TempDir
    Path base;

    private String projectId;
    private String epicId;
    private EpicIdentityStore store;
    private EpicHeaderStore headers;

    @BeforeEach
    void setUp() throws Exception {
        projectId = "project-one";
        epicId = "epic-one";
        var scope = JournalScope.epic(base, projectId, epicId);
        Files.createDirectories(scope.pathBase());
        var lock = LockDoubles.holdingEverything();
        LockManager locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(lock).anyTimes();
        replay(locks);
        AuditSink auditSink = createNiceMock(AuditSink.class);
        replay(auditSink);
        store = new EpicIdentityStore(scope, locks, auditSink, CLOCK);
        var ledger = base.resolve("ledger").resolve(epicId);
        Files.createDirectories(ledger);
        headers = new EpicHeaderStore(ledger, LockKey.epic(base, projectId, epicId), locks);
        headers.create(header(EpicHeader.Lifecycle.ACTIVE));
    }

    private static EpicMark mark(String letters, EpicColour colour) {
        return new EpicMark(letters, colour);
    }

    private static ProjectEpic epic(String id, String title, EpicMark mark) {
        return new ProjectEpic(header(id, title, EpicHeader.Lifecycle.ACTIVE), null, mark);
    }

    private EpicHeader header(EpicHeader.Lifecycle lifecycle) {
        return header(epicId, "Identity marks", lifecycle);
    }

    private static EpicHeader header(String id, String title, EpicHeader.Lifecycle lifecycle) {
        return EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION)
                .epicId(id)
                .title(title)
                .createdAt(AT)
                .sources(List.of())
                .workstreams(List.of())
                .parallelizationScope(2)
                .autoStart(false)
                .overlapMaxFiles(3)
                .lifecycle(lifecycle)
                .terminalReason(lifecycle == EpicHeader.Lifecycle.TERMINAL
                        ? EpicHeader.TerminalReason.COMPLETED : null)
                .build();
    }

    @Test
    @DisplayName("the proposal read names the first free tone and the title letters")
    void proposalIsARead() {
        var active = List.of(epic("epic-two", "Identity payments", mark("IP", EpicColour.TONE_1)));

        var proposed = EpicIdentityActs.propose("Identity marks", active);

        assertAll("the epic proposal read",
                () -> assertEquals("MR", proposed.letters(), "The shared word drops to MR"),
                () -> assertEquals(EpicColour.TONE_2, proposed.colour(), "The next free tone is tone two"));
    }

    @Test
    @DisplayName("setting the mark at start-epic.ready announces epic.mark_changed once")
    void setAtStartAnnouncesTheChange() {
        var requested = mark("IM", EpicColour.TONE_1);
        var control = createStrictControl();
        Consumer<EpicMark> write = control.mock(Consumer.class);
        IdentityMarkAnnouncer events = control.mock(IdentityMarkAnnouncer.class);
        write.accept(requested);
        expectLastCall();
        events.announce(IdentityMarkEvent.EPIC_MARK_CHANGED, epicId, null, IM);
        expectLastCall();
        control.replay();

        var result = EpicIdentityActs.setAtStart(epicId, "Identity marks", requested, List.of(), write, events);

        var applied = assertInstanceOf(Applied.class, result, "The free mark is applied at the start");
        assertAll("the applied mark at start",
                () -> assertEquals(requested, applied.mark(), "The requested mark is applied"),
                () -> assertNull(applied.previous(), "No previous mark exists at the start"),
                () -> assertEquals("set_identity_mark", EpicIdentityActs.ACT_NAME, "The act keeps its wire name"));
        control.verify();
    }

    @Test
    @DisplayName("a failing write at the start ends the act and announces nothing")
    void failingWriteAtStartAnnouncesNothing() {
        var requested = mark("IM", EpicColour.TONE_1);
        var failure = new IllegalStateException("disk full");
        var control = createStrictControl();
        Consumer<EpicMark> write = control.mock(Consumer.class);
        IdentityMarkAnnouncer events = control.mock(IdentityMarkAnnouncer.class);
        write.accept(requested);
        expectLastCall().andThrow(failure);
        control.replay();
        List<ProjectEpic> none = List.of();

        assertEquals(failure, assertThrows(IllegalStateException.class,
                () -> EpicIdentityActs.setAtStart(epicId, "Identity marks", requested, none, write, events),
                "The write's failure should propagate"), "The write's own failure should be thrown");
        control.verify();
    }

    @Test
    @DisplayName("the pair of an ended epic is free by either record, although the epic is handed in")
    void pairOfAnEndedEpicIsFree() {
        var held = mark("IM", EpicColour.TONE_1);
        var terminal = new ProjectEpic(header("epic-two", "Ended epic", EpicHeader.Lifecycle.TERMINAL), null, held);
        var released = new ProjectEpic(header("epic-three", "Released epic", EpicHeader.Lifecycle.ACTIVE), "released",
                held);
        var epics = List.of(terminal, released);
        store.write(new EpicIdentity(mark("I2", EpicColour.INDIGO)));
        IdentityMarkAnnouncer events = createNiceMock(IdentityMarkAnnouncer.class);
        replay(events);

        assertAll("the pair of ended epics",
                () -> assertInstanceOf(Applied.class, EpicIdentityActs.setAtStart("epic-new", "Other epic", held, epics,
                        _ -> {
                        }, events), "The start should take the freed pair"),
                () -> assertInstanceOf(Applied.class,
                        EpicIdentityActs.changeInSettings(store, headers, null, held, epics, events),
                        "The settings should take the freed pair"),
                () -> assertEquals(EpicColour.TONE_1, EpicIdentityActs.propose("Other epic", epics).colour(),
                        "The proposal should reuse the freed tone"));
    }

    @Test
    @DisplayName("setting the mark at the start refuses a pair in use among the active epics")
    void setAtStartRefusesPairInUse() {
        var requested = mark("EO", EpicColour.TONE_3);
        var active = List.of(epic("epic-two", "Epic one", mark("EO", EpicColour.TONE_2)));
        IdentityMarkAnnouncer events = createMock(IdentityMarkAnnouncer.class);
        replay(events);

        var refused = assertInstanceOf(Refused.class,
                EpicIdentityActs.setAtStart(epicId, "Identity marks", requested, active,
                        _ -> fail("a refused mark is not written"), events),
                "The pair in use should be refused at the start");

        assertAll("the start refusal",
                () -> assertEquals(IdentityMarkRefusal.REASON, refused.refusal().code(),
                        "The refusal should carry the contract reason"),
                () -> assertEquals("Epic one", refused.refusal().owner(), "The holder epic should be named"),
                () -> assertFalse(refused.refusal().freePairs().isEmpty(),
                        "Free alternatives should be carried"));
        verify(events);
    }

    @Test
    @DisplayName("changing the mark in the settings writes the record and announces the pair")
    void changeInSettingsWritesAndAnnounces() {
        var previous = mark("IM", EpicColour.TONE_1);
        store.write(new EpicIdentity(previous));
        var requested = mark("I2", EpicColour.INDIGO);
        var active = List.of(epic(epicId, "Identity marks", previous),
                epic("epic-two", "Epic two", mark("EO", EpicColour.TONE_2)));
        IdentityMarkAnnouncer events = createMock(IdentityMarkAnnouncer.class);
        events.announce(IdentityMarkEvent.EPIC_MARK_CHANGED, epicId, IM,
                new AnnouncedMark("I2", "indigo", null));
        expectLastCall();
        replay(events);

        var result = EpicIdentityActs.changeInSettings(store, headers, null, requested, active, events);

        var applied = assertInstanceOf(Applied.class, result, "The free mark is applied in the settings");
        assertAll("the applied epic mark change",
                () -> assertEquals(requested, applied.mark(), "The requested mark is applied"),
                () -> assertEquals(previous, applied.previous(), "The previous mark is carried"),
                () -> assertEquals(requested, store.read().orElseThrow().mark(),
                        "The machine-side record carries the new mark"));
        verify(events);
    }

    @Test
    @DisplayName("a used pair among the active epics is refused with free alternatives and no event")
    void usedPairRefusedWithFreeAlternatives() {
        var previous = mark("IM", EpicColour.TONE_1);
        store.write(new EpicIdentity(previous));
        var active = List.of(epic(epicId, "Identity marks", previous),
                epic("epic-two", "Epic one", mark("EO", EpicColour.TONE_2)));
        IdentityMarkAnnouncer events = createMock(IdentityMarkAnnouncer.class);
        replay(events);

        var refused = assertInstanceOf(Refused.class,
                EpicIdentityActs.changeInSettings(store, headers, null, mark("EO", EpicColour.TONE_3), active,
                        events),
                "The pair in use among the active epics is refused");

        var refusal = refused.refusal();
        assertAll("the epic pair-in-use refusal",
                () -> assertEquals(IdentityMarkRefusal.REASON, refusal.code(), "The refusal reason is the code"),
                () -> assertEquals("Epic one", refusal.owner(), "The holder epic should be named"),
                () -> assertEquals("EO", refusal.letters(), "The used pair should be named"),
                () -> assertFalse(refusal.freePairs().isEmpty(), "Free alternatives should be carried"),
                () -> assertEquals(previous, store.read().orElseThrow().mark(),
                        "A refused change leaves the stored mark"));
        verify(events);
    }

    @Test
    @DisplayName("the pair of an ended epic is free again and the ended epic keeps its stored pair")
    void endedEpicPairIsFreeAndKept() {
        var stored = mark("IM", EpicColour.TONE_1);
        store.write(new EpicIdentity(stored));
        headers.replace(header(EpicHeader.Lifecycle.TERMINAL));
        IdentityMarkAnnouncer endedEvents = createMock(IdentityMarkAnnouncer.class);
        replay(endedEvents);

        var refused = assertInstanceOf(ActRefused.class,
                EpicIdentityActs.changeInSettings(store, headers, null, mark("I2", EpicColour.INDIGO),
                        List.of(epic(epicId, "Identity marks", stored)), endedEvents),
                "An ended epic should refuse the standing settings change");

        assertAll("the ended epic keeps its stored pair",
                () -> assertEquals(EpicActGuard.ACT_NOT_AVAILABLE, refused.refusal(),
                        "The refusal should be act_not_available"),
                () -> assertEquals(stored, store.read().orElseThrow().mark(),
                        "The ended epic keeps its stored pair"));
        verify(endedEvents);

        IdentityMarkAnnouncer startEvents = createMock(IdentityMarkAnnouncer.class);
        startEvents.announce(IdentityMarkEvent.EPIC_MARK_CHANGED, "epic-new", null, IM);
        expectLastCall();
        replay(startEvents);
        var applied = assertInstanceOf(Applied.class,
                EpicIdentityActs.setAtStart("epic-new", "Other epic", mark("IM", EpicColour.TONE_1), List.of(),
                        _ -> {
                        }, startEvents),
                "The ended epic's pair is free among the active epics");

        assertEquals("IM", applied.mark().letters(), "The free pair is applied to the new epic");
        verify(startEvents);
    }

    @Test
    @DisplayName("changing only the colour keeps the epic's own pair accepted")
    void ownPairIsNotAConflict() {
        var previous = mark("IM", EpicColour.TONE_1);
        store.write(new EpicIdentity(previous));
        var active = List.of(epic(epicId, "Identity marks", previous));
        IdentityMarkAnnouncer events = createMock(IdentityMarkAnnouncer.class);
        events.announce(IdentityMarkEvent.EPIC_MARK_CHANGED, epicId, IM,
                new AnnouncedMark("IM", "ocean", null));
        expectLastCall();
        replay(events);

        var applied = assertInstanceOf(Applied.class,
                EpicIdentityActs.changeInSettings(store, headers, null, mark("IM", EpicColour.OCEAN), active,
                        events),
                "The epic's own pair is not a conflict with itself");

        assertEquals(EpicColour.OCEAN, applied.mark().colour(), "The colour change is accepted");
        verify(events);
    }
}
