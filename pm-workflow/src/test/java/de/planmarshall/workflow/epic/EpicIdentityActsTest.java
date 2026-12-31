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

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.createStrictControl;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.getCurrentArgument;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AnnouncedMark;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.IdentityMarkAnnouncer;
import de.planmarshall.core.service.IdentityMarkEvent;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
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
import de.planmarshall.workflow.task.PlanActRefusal;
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
                        EpicIdentityActs.changeInSettings(store, headers, null, false, held, epics, events),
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

        var result = EpicIdentityActs.changeInSettings(store, headers, null, false, requested, active, events);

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
                EpicIdentityActs.changeInSettings(store, headers, null, false, mark("EO", EpicColour.TONE_3), active,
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
                EpicIdentityActs.changeInSettings(store, headers, null, false, mark("I2", EpicColour.INDIGO),
                        List.of(epic(epicId, "Identity marks", stored)), endedEvents),
                "An ended epic should refuse the standing settings change");

        assertAll("the ended epic keeps its stored pair",
                () -> assertEquals(PlanActRefusal.EPIC_ENDED.wireName(), refused.refusal(),
                        "The refusal should be epic_ended"),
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
    @DisplayName("a released project refuses the settings mark with project_released")
    void projectReleasedRefuses() {
        var stored = mark("IM", EpicColour.TONE_1);
        store.write(new EpicIdentity(stored));
        IdentityMarkAnnouncer events = createMock(IdentityMarkAnnouncer.class);
        replay(events);

        var refused = assertInstanceOf(ActRefused.class,
                EpicIdentityActs.changeInSettings(store, headers, null, true, mark("I2", EpicColour.INDIGO),
                        List.of(epic(epicId, "Identity marks", stored)), events),
                "A released project should refuse the settings mark");

        assertAll("the released project refusal",
                () -> assertEquals(PlanActRefusal.PROJECT_RELEASED.wireName(), refused.refusal(),
                        "The refusal should be project_released"),
                () -> assertEquals(stored, store.read().orElseThrow().mark(),
                        "The stored mark should stay untouched"));
        verify(events);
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
                EpicIdentityActs.changeInSettings(store, headers, null, false, mark("IM", EpicColour.OCEAN), active,
                        events),
                "The epic's own pair is not a conflict with itself");

        assertEquals(EpicColour.OCEAN, applied.mark().colour(), "The colour change is accepted");
        verify(events);
    }

    @Nested
    @DisplayName("The creation of an epic keeps its letters from the check to the ledger")
    class Creation {

        private final Map<LockKey, ReentrantLock> mutexes = new ConcurrentHashMap<>();
        private final List<String> steps = new CopyOnWriteArrayList<>();
        private LockManager locks;
        private LockKey projectLock;
        private AuditSink auditSink;
        private Path ledgerRoot;

        /** The locks exclude for real: one {@link ReentrantLock} per key, held until the transaction closes. */
        @BeforeEach
        void locks() {
            projectLock = LockKey.workspace(base, projectId);
            ledgerRoot = base.resolve("ledger");
            locks = createMock(LockManager.class);
            expect(locks.openTransaction()).andAnswer(this::transaction).anyTimes();
            auditSink = createNiceMock(AuditSink.class);
            replay(locks, auditSink);
        }

        private LockTransaction transaction() {
            var own = new ArrayList<ReentrantLock>();
            LockTransaction transaction = createMock(LockTransaction.class);
            transaction.acquire(anyObject(LockKey.class));
            expectLastCall().andAnswer(() -> {
                var mutex = mutexOf((LockKey) getCurrentArgument(0));
                mutex.lock();
                own.add(mutex);
                return null;
            }).anyTimes();
            expect(transaction.holds(anyObject(LockKey.class)))
                    .andAnswer(() -> mutexOf((LockKey) getCurrentArgument(0)).isHeldByCurrentThread()).anyTimes();
            transaction.close();
            expectLastCall().andAnswer(() -> {
                own.forEach(ReentrantLock::unlock);
                own.clear();
                return null;
            }).anyTimes();
            replay(transaction);
            return transaction;
        }

        private ReentrantLock mutexOf(LockKey key) {
            return mutexes.computeIfAbsent(key, _ -> new ReentrantLock());
        }

        private EpicIdentityStore storeOf(String id) {
            return new EpicIdentityStore(JournalScope.epic(base, projectId, id), locks, auditSink, CLOCK);
        }

        private EpicHeaderStore headersOf(String id) {
            return new EpicHeaderStore(ledgerRoot.resolve(id), LockKey.epic(base, projectId, id), locks);
        }

        private Path machineDirectoryOf(String id) {
            return JournalScope.epic(base, projectId, id).pathBase();
        }

        /** The epics as the creation sees them: those with a ledger header, each with the mark of its record. */
        private List<ProjectEpic> listed() {
            steps.add("read under the lock: " + mutexOf(projectLock).isHeldByCurrentThread());
            try (var directories = Files.list(ledgerRoot)) {
                return directories.map(directory -> directory.getFileName().toString()).sorted()
                        .flatMap(id -> headersOf(id).read().stream())
                        .map(header -> new ProjectEpic(header, null,
                                storeOf(header.epicId()).read().map(EpicIdentity::mark).orElse(null)))
                        .toList();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        /** The ledger write of a creation: the header of the epic, created when the ledger has none of it. */
        private void writeLedger(String id, String title) {
            steps.add("ledger of " + id + " before its record: " + Files.notExists(storeOf(id).store()));
            try {
                Files.createDirectories(ledgerRoot.resolve(id));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            if (headersOf(id).read().isEmpty()) {
                headersOf(id).create(header(id, title, EpicHeader.Lifecycle.ACTIVE));
            }
        }

        private EpicIdentityActs.Result create(String id, String title, EpicMark requested) {
            return EpicIdentityActs.writeAtCreation(locks, projectLock, storeOf(id),
                    new EpicIdentityActs.Created(id, title), requested, this::listed, () -> writeLedger(id, title));
        }

        @Test
        @DisplayName("two overlapping creations with the same letters give one epic and one refusal")
        void twoOverlappingCreationsGiveOneEpicAndOneRefusal() throws Exception {
            var letters = mark("IM", EpicColour.TONE_1);
            var second = new AtomicReference<Future<EpicIdentityActs.Result>>();
            EpicIdentityActs.Result first;
            EpicIdentityActs.Result other;
            try (var pool = Executors.newSingleThreadExecutor()) {
                first = EpicIdentityActs.writeAtCreation(locks, projectLock, storeOf("epic-first"),
                        new EpicIdentityActs.Created("epic-first", "Identity marks"), letters, this::listed, () -> {
                            second.set(pool.submit(
                                    () -> create("epic-second", "Identity marks", mark("IM", EpicColour.TONE_2))));
                            awaitQueuedOrDone(second.get());
                            writeLedger("epic-first", "Identity marks");
                        });
                other = second.get().get(30, TimeUnit.SECONDS);
            }
            var refused = other;

            assertAll(
                    () -> assertEquals(new Applied(letters, null), first, "the first creation takes the letters"),
                    () -> assertInstanceOf(Refused.class, refused, "the second creation is refused"),
                    () -> assertEquals("Identity marks", ((Refused) refused).refusal().owner(),
                            "the refusal names the holder of the pair"),
                    () -> assertTrue(Files.notExists(ledgerRoot.resolve("epic-second")),
                            "a refused creation leaves no ledger"),
                    () -> assertTrue(Files.notExists(machineDirectoryOf("epic-second")),
                            "a refused creation leaves no machine directory"),
                    () -> assertEquals(Optional.of(new EpicIdentity(letters)), storeOf("epic-first").read(),
                            "the first epic keeps its mark"),
                    () -> assertEquals(List.of("read under the lock: true",
                                    "ledger of epic-first before its record: true", "read under the lock: true"), steps,
                            "each reads under the lock, the ledger comes first"));
        }

        /** Waits until the other creation waits for the workspace lock, or has ended without waiting for it. */
        private void awaitQueuedOrDone(Future<EpicIdentityActs.Result> other) {
            var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
            while (!other.isDone() && !mutexOf(projectLock).hasQueuedThreads() && System.nanoTime() < deadline) {
                Thread.onSpinWait();
            }
        }

        @Test
        @DisplayName("a creation that stops behind the ledger leaves a listed ledger and no machine directory")
        void aCreationThatStopsBehindTheLedgerLeavesALedgerAndNoMachineDirectory() {
            var letters = mark("IM", EpicColour.TONE_1);
            var firstStore = storeOf("epic-first");
            var created = new EpicIdentityActs.Created("epic-first", "Identity marks");
            Runnable stoppingLedger = () -> {
                writeLedger("epic-first", "Identity marks");
                throw new UncheckedIOException(new IOException("the creation stops behind the ledger"));
            };

            assertThrows(UncheckedIOException.class, () -> EpicIdentityActs.writeAtCreation(locks, projectLock,
                            firstStore, created, letters, this::listed, stoppingLedger),
                    "the stop of the ledger step ends the creation");

            assertAll(
                    () -> assertTrue(listed().stream().anyMatch(epic -> "epic-first".equals(epic.header().epicId())
                            && epic.mark() == null), "the reader lists the ledger without a mark"),
                    () -> assertTrue(Files.notExists(machineDirectoryOf("epic-first")),
                            "a half creation leaves no machine directory"),
                    () -> assertFalse(mutexOf(projectLock).isLocked(), "the workspace lock is released"));
        }

        @Test
        @DisplayName("a refusal comes before the first write: the ledger step is not run")
        void aRefusalComesBeforeTheFirstWrite() {
            create("epic-first", "Identity marks", mark("IM", EpicColour.TONE_1));
            steps.clear();

            var second = create("epic-second", "Identity marks", mark("IM", EpicColour.TONE_2));

            assertAll(
                    () -> assertInstanceOf(Refused.class, second, "the second creation is refused"),
                    () -> assertEquals(List.of("read under the lock: true"), steps,
                            "a refused creation runs no ledger step"),
                    () -> assertTrue(storeOf("epic-second").read().isEmpty(), "a refused creation writes no record"));
        }

        @Test
        @DisplayName("control: a creation with other letters passes beside the first")
        void aCreationWithOtherLettersPasses() {
            create("epic-first", "Identity marks", mark("IM", EpicColour.TONE_1));
            var other = mark("IP", EpicColour.TONE_2);

            var second = create("epic-second", "Identity payments", other);

            assertAll(
                    () -> assertEquals(new Applied(other, null), second,
                            "other letters pass the check of the creation"),
                    () -> assertTrue(headersOf("epic-second").read().isPresent(), "the creation writes the ledger"),
                    () -> assertEquals(Optional.of(new EpicIdentity(other)), storeOf("epic-second").read(),
                            "the creation writes the record"));
        }

        @Test
        @DisplayName("control: a repeated creation is no conflict with its own ledger and record")
        void aRepeatedCreationKeepsItsOwnPair() {
            var letters = mark("IM", EpicColour.TONE_1);
            create("epic-first", "Identity marks", letters);

            var repeated = create("epic-first", "Identity marks", letters);

            assertEquals(new Applied(letters, null), repeated, "the epic's own pair is no conflict");
        }

        @Test
        @DisplayName("refuses a lock that is not the workspace lock of the project")
        void anotherLockIsRefused() {
            var epicLock = LockKey.epic(base, projectId, "epic-first");
            var firstStore = storeOf("epic-first");
            var created = new EpicIdentityActs.Created("epic-first", "Identity marks");
            var letters = mark("IM", EpicColour.TONE_1);

            assertThrows(IllegalArgumentException.class, () -> EpicIdentityActs.writeAtCreation(locks, epicLock,
                            firstStore, created, letters, List::of, () -> steps.add("ledger")),
                    "an epic lock is not one lock of the project");
            assertTrue(steps.isEmpty(), "a refused lock runs no ledger step");
        }
    }
}
