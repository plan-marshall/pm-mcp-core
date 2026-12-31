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
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AnnouncedMark;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.IdentityMarkAnnouncer;
import de.planmarshall.core.service.IdentityMarkEvent;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.spi.EpicSettingsSource;
import de.planmarshall.core.store.EpicColour;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.Lifecycle;
import de.planmarshall.core.store.EpicHeader.TerminalReason;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicIdentity;
import de.planmarshall.core.store.EpicIdentityStore;
import de.planmarshall.core.store.EpicMark;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.workflow.task.PlanActRefusal;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * {@link EpicSettings} resolves and validates an epic's three settings, and {@link EpicSettingsActs} writes them as
 * audited header writes through the one read-modify-write (Model Work § Epic Workflow; PM-WF-23).
 */
@EnableGeneratorController
@DisplayName("Epic settings and acts")
class EpicSettingsActsTest {

    private static final Instant AT = Instant.parse("2026-12-14T09:00:00Z");

    @TempDir
    Path base;

    private String epicId;
    private String projectId;
    private EpicHeaderStore store;

    @BeforeEach
    void setUp() throws IOException {
        var suffix = Generators.integers(1_000, 999_999).next();
        epicId = "epic-" + suffix;
        projectId = "project-" + suffix;
        var directory = base.resolve("epics").resolve(epicId);
        Files.createDirectories(directory);
        LockTransaction lock = LockDoubles.holdingEverything();
        LockManager locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(lock).anyTimes();
        replay(locks);
        store = new EpicHeaderStore(directory, LockKey.epic(base, projectId, epicId), locks);
    }

    private EpicHeader header(int scope, boolean autoStart, int overlapMaxFiles, Lifecycle lifecycle) {
        return header(epicId, "Epic " + epicId, scope, autoStart, overlapMaxFiles, lifecycle);
    }

    private static EpicHeader header(String id, String title, int scope, boolean autoStart, int overlapMaxFiles,
            Lifecycle lifecycle) {
        return EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION)
                .epicId(id)
                .title(title)
                .createdAt(AT)
                .sources(List.of())
                .workstreams(List.of())
                .parallelizationScope(scope)
                .autoStart(autoStart)
                .overlapMaxFiles(overlapMaxFiles)
                .lifecycle(lifecycle)
                .terminalReason(lifecycle == Lifecycle.TERMINAL ? TerminalReason.COMPLETED : null)
                .build();
    }

    @Nested
    @DisplayName("Settings resolution")
    class Resolution {

        @Test
        @DisplayName("takes the three values from the source port")
        void takesValuesFromSource() {
            EpicSettingsSource source = createMock(EpicSettingsSource.class);
            expect(source.values()).andReturn(new EpicSettingsSource.Values(4, true, 7));
            replay(source);

            var settings = EpicSettings.resolve(source);

            assertAll("the resolved settings",
                    () -> assertEquals(4, settings.parallelizationScope(), "the scope comes from the source"),
                    () -> assertTrue(settings.autoStart(), "the toggle comes from the source"),
                    () -> assertEquals(7, settings.overlapMaxFiles(), "the overlap comes from the source"));
            verify(source);
        }

        @Test
        @DisplayName("resolves the machine defaults through the port when none is set")
        void resolvesDefaultsThroughPort() {
            EpicSettingsSource source = createMock(EpicSettingsSource.class);
            expect(source.values()).andReturn(new EpicSettingsSource.Values(1, true, 0));
            replay(source);

            var settings = EpicSettings.resolve(source);

            assertAll("the machine defaults",
                    () -> assertEquals(1, settings.parallelizationScope(), "the default scope is one"),
                    () -> assertTrue(settings.autoStart(), "the default toggle is on"),
                    () -> assertEquals(0, settings.overlapMaxFiles(), "the default overlap is zero"));
            verify(source);
        }

        @Test
        @DisplayName("refuses a value outside the bounds EffectiveConfigKeys declares")
        void refusesOutOfBoundValues() {
            assertAll("the bounds",
                    () -> assertThrows(IllegalArgumentException.class, () -> new EpicSettings(0, true, 0),
                            "a scope below one is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new EpicSettings(1, true, 21),
                            "an overlap above twenty is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new EpicSettings(1, true, -1),
                            "a negative overlap is refused"));
        }
    }

    @Nested
    @DisplayName("Settings acts")
    class Acts {

        @Test
        @DisplayName("the toggle is an audited header write leaving every other member unchanged")
        void toggleLeavesOtherMembers() {
            var original = header(2, false, 3, Lifecycle.ACTIVE);
            store.create(original);
            var acts = new EpicSettingsActs(store, null, false);

            var result = assertInstanceOf(EpicSettingsActs.Applied.class,
                    acts.toggleAuto("cli", null, AT), "the toggle is applied by an active epic");

            assertAll("the toggled header",
                    () -> assertTrue(result.header().autoStart(), "the toggle is switched on"),
                    () -> assertEquals(original.withSettings(2, true, 3), result.header(),
                            "every other header member stays unchanged"),
                    () -> assertEquals(EpicSettingsActs.OPERATOR_ACTION, result.operatorAction(),
                            "the act yields the operator_action event"),
                    () -> assertEquals(EpicSettingsActs.AUDIT_EVENT, result.audit().event(),
                            "the act carries its audit record"),
                    () -> assertEquals(result.header(), store.read().orElseThrow(),
                            "the stored header is the new one"));
        }

        @Test
        @DisplayName("two acts in a row do not lose one another")
        void twoActsInARow() {
            store.create(header(2, false, 3, Lifecycle.ACTIVE));
            var acts = new EpicSettingsActs(store, null, false);

            acts.toggleAuto("cli", null, AT);
            acts.changeOverlapMaxFiles(8, "cli", null, AT);
            var raised = assertInstanceOf(EpicSettingsActs.Applied.class,
                    acts.raiseScope("cli", null, AT), "the raise is applied");

            assertAll("both writes are kept",
                    () -> assertEquals(3, raised.header().parallelizationScope(), "the scope was raised by one"),
                    () -> assertTrue(raised.header().autoStart(), "the toggle survived the later act"),
                    () -> assertEquals(8, raised.header().overlapMaxFiles(), "the overlap change survived"),
                    () -> assertEquals(3, store.read().orElseThrow().parallelizationScope(),
                            "the stored header holds the raised scope"));
        }

        @Test
        @DisplayName("an ended epic refuses every settings act without writing")
        void endedEpicRefuses() {
            var terminal = header(2, false, 3, Lifecycle.TERMINAL);
            store.create(terminal);
            var acts = new EpicSettingsActs(store, null, false);

            var toggle = assertInstanceOf(EpicSettingsActs.Refused.class,
                    acts.toggleAuto("cli", null, AT), "the toggle is refused on an ended epic");
            var change = assertInstanceOf(EpicSettingsActs.Refused.class,
                    acts.changeOverlapMaxFiles(5, "cli", null, AT), "the change is refused on an ended epic");
            var scope = assertInstanceOf(EpicSettingsActs.Refused.class,
                    acts.changeScope(4, "cli", null, AT), "the scope is refused on an ended epic");

            assertAll("the refusals",
                    () -> assertEquals(PlanActRefusal.EPIC_ENDED.wireName(), toggle.refusal(),
                            "the toggle refuses act_not_available"),
                    () -> assertEquals(PlanActRefusal.EPIC_ENDED.wireName(), change.refusal(),
                            "the change refuses act_not_available"),
                    () -> assertEquals(PlanActRefusal.EPIC_ENDED.wireName(), scope.refusal(),
                            "the scope refuses act_not_available"),
                    () -> assertEquals(terminal, store.read().orElseThrow(),
                            "the stored header stays unchanged"));
        }

        @Test
        @DisplayName("the identity mark act writes the record and announces the old and new pair")
        void identityMarkActWritesAndAnnounces() throws Exception {
            var header = header(2, false, 3, Lifecycle.ACTIVE);
            store.create(header);
            var identity = identityStore();
            var previous = new EpicMark("IM", EpicColour.TONE_1);
            identity.write(new EpicIdentity(previous));
            var requested = new EpicMark("I2", EpicColour.INDIGO);
            IdentityMarkAnnouncer events = createMock(IdentityMarkAnnouncer.class);
            events.announce(IdentityMarkEvent.EPIC_MARK_CHANGED, epicId,
                    new AnnouncedMark("IM", "tone:1", null), new AnnouncedMark("I2", "indigo", null));
            expectLastCall();
            replay(events);

            var applied = assertInstanceOf(EpicIdentityActs.Applied.class,
                    new EpicSettingsActs(store, null, false).setIdentityMark(identity, requested,
                            List.of(new EpicIdentityActs.ProjectEpic(header, null, previous)), events),
                    "The active epic's mark should be applied");

            assertAll("the applied identity mark",
                    () -> assertEquals(requested, applied.mark(), "The requested mark should be applied"),
                    () -> assertEquals(previous, applied.previous(), "The old mark should be kept"),
                    () -> assertEquals(requested, identity.read().orElseThrow().mark(),
                            "The machine-side record should carry the new mark"));
            verify(events);
        }

        @Test
        @DisplayName("the identity mark act refuses a pair in use among the active epics")
        void identityMarkActRefusesUsedPair() throws Exception {
            var header = header(2, false, 3, Lifecycle.ACTIVE);
            store.create(header);
            var identity = identityStore();
            var previous = new EpicMark("IM", EpicColour.TONE_1);
            identity.write(new EpicIdentity(previous));
            IdentityMarkAnnouncer events = createMock(IdentityMarkAnnouncer.class);
            replay(events);
            var other = header("epic-other", "Epic other", 2, false, 3, Lifecycle.ACTIVE);
            var active = List.of(new EpicIdentityActs.ProjectEpic(header, null, previous),
                    new EpicIdentityActs.ProjectEpic(other, null, new EpicMark("EO", EpicColour.TONE_2)));

            var refused = assertInstanceOf(EpicIdentityActs.Refused.class,
                    new EpicSettingsActs(store, null, false).setIdentityMark(identity,
                            new EpicMark("EO", EpicColour.TONE_3), active, events),
                    "The pair in use should be refused");

            assertAll("the refused identity mark",
                    () -> assertEquals("Epic other", refused.refusal().owner(),
                            "The holder epic should be named"),
                    () -> assertEquals("EO", refused.refusal().letters(), "The used pair should be named"),
                    () -> assertEquals(previous, identity.read().orElseThrow().mark(),
                            "A refused change should leave the stored mark"));
            verify(events);
        }

        @Test
        @DisplayName("an ended epic refuses the identity mark act and keeps its stored pair")
        void endedEpicRefusesIdentityMarkAct() throws Exception {
            var terminal = header(2, false, 3, Lifecycle.TERMINAL);
            store.create(terminal);
            var identity = identityStore();
            var stored = new EpicMark("IM", EpicColour.TONE_1);
            identity.write(new EpicIdentity(stored));
            IdentityMarkAnnouncer events = createMock(IdentityMarkAnnouncer.class);
            replay(events);

            var refused = assertInstanceOf(EpicIdentityActs.ActRefused.class,
                    new EpicSettingsActs(store, null, false).setIdentityMark(identity,
                            new EpicMark("I2", EpicColour.INDIGO),
                            List.of(new EpicIdentityActs.ProjectEpic(terminal, null, stored)), events),
                    "An ended epic should refuse the mark act");

            assertAll("the ended epic keeps its stored pair",
                    () -> assertEquals(PlanActRefusal.EPIC_ENDED.wireName(), refused.refusal(),
                            "The refusal should be act_not_available"),
                    () -> assertEquals(stored, identity.read().orElseThrow().mark(),
                            "The stored mark should stay untouched"));
            verify(events);
        }

        @Test
        @DisplayName("a released epic, its header still active, refuses the identity mark act")
        void releasedEpicRefusesIdentityMarkAct() throws Exception {
            var active = header(2, false, 3, Lifecycle.ACTIVE);
            store.create(active);
            var identity = identityStore();
            var stored = new EpicMark("IM", EpicColour.TONE_1);
            identity.write(new EpicIdentity(stored));
            IdentityMarkAnnouncer events = createMock(IdentityMarkAnnouncer.class);
            replay(events);

            var refused = assertInstanceOf(EpicIdentityActs.ActRefused.class,
                    new EpicSettingsActs(store, "released", false).setIdentityMark(identity,
                            new EpicMark("I2", EpicColour.INDIGO),
                            List.of(new EpicIdentityActs.ProjectEpic(active, "released", stored)), events),
                    "A released epic should refuse the mark act");

            assertEquals(PlanActRefusal.EPIC_ENDED.wireName(), refused.refusal(),
                    "The refusal should be act_not_available");
            assertEquals(stored, identity.read().orElseThrow().mark(),
                    "The released epic keeps its stored mark");
            verify(events);
        }

        private EpicIdentityStore identityStore() throws IOException {
            var scope = JournalScope.epic(base, projectId, epicId);
            Files.createDirectories(scope.pathBase());
            LockTransaction lock = LockDoubles.holdingEverything();
            LockManager locks = createMock(LockManager.class);
            expect(locks.openTransaction()).andReturn(lock).anyTimes();
            replay(locks);
            AuditSink auditSink = createNiceMock(AuditSink.class);
            replay(auditSink);
            return new EpicIdentityStore(scope, locks, auditSink, Clock.fixed(AT, ZoneOffset.UTC));
        }

        @Test
        @DisplayName("an out-of-bound settings value is refused without writing")
        void outOfBoundValuesRefused() {
            var original = header(2, false, 3, Lifecycle.ACTIVE);
            store.create(original);
            var acts = new EpicSettingsActs(store, null, false);

            var overlap = assertInstanceOf(EpicSettingsActs.Refused.class,
                    acts.changeOverlapMaxFiles(21, "cli", null, AT), "an overlap above twenty is refused");
            var scope = assertInstanceOf(EpicSettingsActs.Refused.class,
                    acts.changeScope(0, "cli", null, AT), "a scope below one is refused");

            assertAll("the bound refusals",
                    () -> assertEquals(EpicSettingsActs.VALUE_OUT_OF_BOUNDS, overlap.refusal(),
                            "the overlap refusal names its bound"),
                    () -> assertEquals(EpicSettingsActs.VALUE_OUT_OF_BOUNDS, scope.refusal(),
                            "the scope refusal names its bound"),
                    () -> assertEquals(original, store.read().orElseThrow(),
                            "an out-of-bound act leaves the header unchanged"));
        }

        @Test
        @DisplayName("a released epic, its header still active, refuses the acts too")
        void releasedEpicRefuses() {
            var active = header(2, false, 3, Lifecycle.ACTIVE);
            store.create(active);
            var acts = new EpicSettingsActs(store, "released", false);

            var result = assertInstanceOf(EpicSettingsActs.Refused.class,
                    acts.toggleAuto("cli", null, AT), "a released epic refuses the toggle");

            assertEquals(PlanActRefusal.EPIC_ENDED.wireName(), result.refusal(),
                    "a released epic refuses with epic_ended");
            assertEquals(active, store.read().orElseThrow(), "the stored header stays unchanged");
        }

        @Test
        @DisplayName("a released project refuses settings acts with project_released before epic_ended")
        void projectReleasedRefuses() {
            var terminal = header(2, false, 3, Lifecycle.TERMINAL);
            store.create(terminal);
            var acts = new EpicSettingsActs(store, null, true);

            var result = assertInstanceOf(EpicSettingsActs.Refused.class,
                    acts.toggleAuto("cli", null, AT), "a released project refuses the toggle");

            assertEquals(PlanActRefusal.PROJECT_RELEASED.wireName(), result.refusal(),
                    "the refusal is project_released");
        }
    }
}
