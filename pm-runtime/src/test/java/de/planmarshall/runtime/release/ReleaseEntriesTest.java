/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.release;

import static org.easymock.EasyMock.createStrictControl;
import static org.easymock.EasyMock.expect;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.easymock.IMocksControl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.spi.EntryChatEndPort;
import de.planmarshall.core.spi.EntryChatEndPort.EndRequest;
import de.planmarshall.core.spi.EntryChatEndPort.EndResult;
import de.planmarshall.core.spi.EntryChatEndPort.Event;
import de.planmarshall.core.spi.EntryTaskEndPort;
import de.planmarshall.core.spi.ScopeEnd.Channel;
import de.planmarshall.core.spi.SetupRunEndPort;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PendingEntryRecord;
import de.planmarshall.core.store.PendingEntryRecord.Bootstrap;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.ReleaseRecord;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.test.AuditSinkDoubles;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The ends of a released project's pending entries and runs (PM-MIG-5). The three ports are strict mocks of one
 * control, so the order of their calls is checked: the chat first, then the tasks, then the deletion.
 */
@EnableGeneratorController
@DisplayName("The entries and runs of a released project")
class ReleaseEntriesTest {

    @TempDir
    Path base;

    private Clock clock;
    private String projectId;
    private ReleaseRecord act;
    private JournalScope workspace;
    private PendingEntryStore entries;
    private FileLockManager locks;
    private AuditSink audit;
    private IMocksControl ports;
    private EntryChatEndPort chats;
    private EntryTaskEndPort tasks;
    private SetupRunEndPort runs;
    private ReleaseEntries ends;

    @BeforeEach
    void createWorkspace() throws Exception {
        clock = Clock.fixed(Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next()),
                ZoneOffset.UTC);
        projectId = RuntimeGenerators.projectIds().next();
        act = new ReleaseRecord(clock.instant().minusSeconds(Generators.longs(1, 9_000).next()),
                CoreGenerators.punctuatedTexts(3, 40).next(), Channel.CLI, null, List.of());
        workspace = JournalScope.workspace(base, projectId);
        Files.createDirectories(workspace.journalFile().getParent());
        Files.createDirectories(workspace.resolve(PendingEntryStore.DIRECTORY));
        entries = new PendingEntryStore(workspace);
        audit = AuditSinkDoubles.capturing();
        locks = new FileLockManager(audit);
        ports = createStrictControl();
        chats = ports.createMock(EntryChatEndPort.class);
        tasks = ports.createMock(EntryTaskEndPort.class);
        runs = ports.createMock(SetupRunEndPort.class);
        ends = new ReleaseEntries(workspace, locks, audit, clock, chats, tasks, runs);
    }

    /** A pending entry with a document among its sources; the ids sort by the number. */
    private EntryId entry(int number) throws Exception {
        var entryId = new EntryId("ent-%016x".formatted(number));
        // Contract literals: the start state of a bootstrap and the empty JSON objects of its facts and options
        var entry = PendingEntryRecord.builder().entryId(entryId).kind(PendingEntryRecord.Kind.PLAN)
                .createdAt(clock.instant()).updatedAt(clock.instant())
                .bootstrap(Bootstrap.builder().state("start.choose").callStack(List.of()).facts("{}").options("{}")
                        .build())
                .build();
        try (var lock = locks.openTransaction()) {
            lock.acquire(workspace.lockKey());
            var transaction = ScopeTransaction.open(lock, workspace, audit, clock);
            entries.create(transaction, entry);
            transaction.commit();
        }
        Files.createDirectories(entries.sourcesDirectory(entryId));
        Files.writeString(entries.sourcesDirectory(entryId).resolve("notes.md"),
                CoreGenerators.punctuatedTexts(3, 40).next());
        return entryId;
    }

    private void expectDeletion(EntryId entryId) {
        expect(chats.end(new EndRequest(entryId, Event.RELEASE))).andAnswer(() -> {
            assertTrue(entries.read(entryId).isPresent(), "the entry should be whole when its chat ends");
            return new EndResult.Ended(1);
        });
        expect(tasks.endEntry(entryId, clock.instant())).andAnswer(() -> {
            assertTrue(entries.read(entryId).isPresent(), "the entry should be whole when its tasks end");
            return 1;
        });
        expect(chats.end(new EndRequest(entryId, Event.RELEASE))).andReturn(new EndResult.Ended(0));
        expect(tasks.endEntry(entryId, clock.instant())).andReturn(0);
    }

    /** What the release does with this class: each listed entry, then the run. */
    private List<NotEnded> endAll() {
        var left = new ArrayList<NotEnded>();
        for (var item : ends.pending()) {
            ends.endEntry(item.id()).ifPresent(left::add);
        }
        ends.endRun(projectId, act).ifPresent(left::add);
        return left;
    }

    /** The request of the release: the instant keeps a run of a later enrolment. */
    private SetupRunEndPort.EndRequest run() {
        return new SetupRunEndPort.EndRequest(projectId, act.releasedAt(), act.reason());
    }

    private void expectNoRun() {
        expect(runs.end(run())).andReturn(new SetupRunEndPort.EndResult.Ended(0));
    }

    @Test
    @DisplayName("ends each entry's chat, then its tasks, and deletes it with its sources; then ends the run")
    void deletesEveryEntry() throws Exception {
        var first = entry(1);
        var second = entry(2);
        expectDeletion(first);
        expectDeletion(second);
        expect(runs.end(run())).andReturn(new SetupRunEndPort.EndResult.Ended(1));
        ports.replay();

        var left = endAll();

        assertAll("the released entries",
                () -> assertEquals(List.of(), left, "nothing should be left to end"),
                () -> assertTrue(entries.entryIds().isEmpty(), "no entry is listed any more"),
                () -> assertFalse(Files.exists(entries.entryDirectory(first)), "the sources went with the entry"),
                () -> assertTrue(entries.read(second).isEmpty(), "the second entry is gone as well"));
        ports.verify();
    }

    @Test
    @DisplayName("keeps an entry whose chat cannot be ended whole, and deletes the others")
    void keepsAnEntryWithAnOpenChat() throws Exception {
        var kept = entry(1);
        var other = entry(2);
        var why = CoreGenerators.punctuatedTexts(3, 40).next();
        expect(chats.end(new EndRequest(kept, Event.RELEASE))).andReturn(new EndResult.Refused(why));
        expectDeletion(other);
        expectNoRun();
        ports.replay();

        var left = endAll();

        assertAll("the entry with the open chat",
                () -> assertEquals(List.of(new NotEnded("entry", kept.value(), why)), left,
                        "the kept entry is named with the reason"),
                () -> assertTrue(entries.read(kept).isPresent(), "the record of the entry stays"),
                () -> assertTrue(Files.exists(entries.sourcesDirectory(kept).resolve("notes.md")),
                        "the sources of the entry stay"),
                () -> assertTrue(entries.read(other).isEmpty(), "the other entry is deleted"));
        ports.verify();
    }

    @Test
    @DisplayName("keeps an entry when a chat opened after the first end cannot be ended under the lock")
    void keepsAnEntryWithAChatOpenedSince() throws Exception {
        var kept = entry(1);
        var why = CoreGenerators.punctuatedTexts(3, 40).next();
        expect(chats.end(new EndRequest(kept, Event.RELEASE))).andReturn(new EndResult.Ended(1));
        expect(tasks.endEntry(kept, clock.instant())).andReturn(1);
        expect(chats.end(new EndRequest(kept, Event.RELEASE))).andReturn(new EndResult.Refused(why));
        expectNoRun();
        ports.replay();

        var left = endAll();

        assertAll("the entry with the reopened chat",
                () -> assertEquals(List.of(new NotEnded("entry", kept.value(), why)), left, "the kept entry is named"),
                () -> assertTrue(entries.read(kept).isPresent(), "the record of the entry stays"));
        ports.verify();
    }

    @Test
    @DisplayName("keeps an entry whose record was edited outside a transaction")
    void keepsAnEntryThatDoesNotVerify() throws Exception {
        var edited = entry(1);
        Files.writeString(entries.store(edited), " ", StandardOpenOption.APPEND);
        expect(chats.end(new EndRequest(edited, Event.RELEASE))).andReturn(new EndResult.Ended(0));
        expect(tasks.endEntry(edited, clock.instant())).andReturn(0);
        expectNoRun();
        ports.replay();

        var left = endAll();

        assertAll("the edited entry",
                () -> assertEquals(List.of(new NotEnded("entry", edited.value(), ReleaseEntries.NOT_VERIFIED)), left,
                        "it is named as not verified"),
                () -> assertTrue(Files.exists(entries.store(edited)), "nothing of it is deleted"));
        ports.verify();
    }

    @Test
    @DisplayName("deletes the directory a stopped deletion left behind")
    void finishesAStoppedDeletion() throws Exception {
        var entryId = entry(1);
        try (var lock = locks.openTransaction()) {
            lock.acquire(workspace.lockKey());
            var transaction = ScopeTransaction.open(lock, workspace, audit, clock);
            entries.remove(transaction, entryId);
            transaction.commit();
        }
        expect(chats.end(new EndRequest(entryId, Event.RELEASE))).andReturn(new EndResult.Ended(0));
        expect(tasks.endEntry(entryId, clock.instant())).andReturn(0);
        expect(chats.end(new EndRequest(entryId, Event.RELEASE))).andReturn(new EndResult.Ended(0));
        expect(tasks.endEntry(entryId, clock.instant())).andReturn(0);
        expectNoRun();
        ports.replay();

        var left = endAll();

        assertAll("the rest of a stopped deletion",
                () -> assertEquals(List.of(), left, "nothing should be left to end"),
                () -> assertFalse(Files.exists(entries.entryDirectory(entryId)), "the directory is gone"));
        ports.verify();
    }

    @Test
    @DisplayName("withdraws a task that outlived an entry deleted before")
    void withdrawsBehindADeletion() {
        var gone = new EntryId("ent-%016x".formatted(7));
        expect(chats.end(new EndRequest(gone, Event.RELEASE))).andReturn(new EndResult.Ended(0)).times(1);
        expect(tasks.endEntry(gone, clock.instant())).andReturn(1);
        expect(chats.end(new EndRequest(gone, Event.RELEASE))).andReturn(new EndResult.Ended(0));
        expect(tasks.endEntry(gone, clock.instant())).andReturn(0);
        ports.replay();

        assertEquals(Optional.empty(), ends.endEntry(gone.value()), "an entry that is gone is not left");
        ports.verify();
    }

    @Test
    @DisplayName("names a run that fails with the failure")
    void namesARunThatFails() {
        var why = CoreGenerators.punctuatedTexts(3, 40).next();
        expect(runs.end(run())).andThrow(new IllegalStateException(why));
        ports.replay();

        assertEquals(List.of(new NotEnded("setup_run", projectId, why)), endAll(), "the run is named as left");
        ports.verify();
    }

    @Test
    @DisplayName("names a run that goes on, by the project")
    void namesARunThatGoesOn() {
        var why = CoreGenerators.punctuatedTexts(3, 40).next();
        expect(runs.end(run())).andReturn(new SetupRunEndPort.EndResult.Refused(why));
        ports.replay();

        assertEquals(List.of(new NotEnded("setup_run", projectId, why)), endAll(),
                "the run is named with the reason");
        ports.verify();
    }
}
