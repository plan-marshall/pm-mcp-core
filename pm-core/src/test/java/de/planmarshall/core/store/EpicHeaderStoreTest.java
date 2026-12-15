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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.InternalFaultException.Reason;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.EpicHeader.TerminalReason;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The epic header store reads {@code epic.json} without a lock and writes it under the epic lock: a create only when the
 * document is absent, a replace only when it exists and parses, a crash between the temporary file and the rename
 * leaving the old header readable.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds its value under test in the assertion, by design
@DisplayName("Epic header store")
class EpicHeaderStoreTest {

    private static final Instant AT = Instant.parse("2026-12-10T09:00:00Z");
    private static final String TEMPORARY_SUFFIX = "0192a3b4-c5d6-7e8f-9a0b-1c2d3e4f5a6b";

    @TempDir
    Path base;

    private String project;
    private String epicId;
    private Path ledgerDirectory;
    private LockKey epicLock;
    private RecordingLockManager locks;
    private EpicHeaderStore store;

    @BeforeEach
    void createStore() throws IOException {
        project = CoreGenerators.lowerCaseWords(4, 12).next();
        epicId = "epic-" + CoreGenerators.lowerCaseWords(4, 12).next();
        ledgerDirectory = base.resolve("epics").resolve(epicId);
        Files.createDirectories(ledgerDirectory);
        epicLock = LockKey.epic(base, project, epicId);
        locks = new RecordingLockManager();
        store = new EpicHeaderStore(ledgerDirectory, epicLock, locks);
    }

    private EpicHeader header() {
        var generated = CoreGenerators.epicHeaders().next();
        return new EpicHeader(generated.formatVersion(), epicId, generated.title(), generated.createdAt(),
                generated.sources(), generated.intent(), generated.workstreams(),
                generated.parallelizationScope(), generated.autoStart(), generated.overlapMaxFiles(),
                generated.lifecycle(), generated.terminalReason(), generated.archivedAt(),
                generated.completionReview());
    }

    @Test
    @DisplayName("an absent header reads as empty and a created one reads back")
    void roundTripsThroughTheStore() {
        var header = header();
        assertEquals(Optional.empty(), store.read(), "an absent header reads as empty");

        store.create(header);

        assertEquals(Optional.of(header), store.read(), "the created header reads back");
    }

    @Test
    @DisplayName("a second create is refused and leaves the first header byte-identical")
    void secondCreateRefused() throws Exception {
        var first = header();
        store.create(first);
        var before = Files.readAllBytes(store.store());

        var second = first.terminated(TerminalReason.COMPLETED, AT);
        var refusal = assertThrows(IllegalStateException.class, () -> store.create(second),
                "a second create is refused");

        assertAll("a second create",
                () -> assertTrue(refusal.getMessage().contains(store.store().toString()),
                        "the refusal names the store"),
                () -> assertArrayEquals(before, Files.readAllBytes(store.store()),
                        "the first header is byte-identical"),
                () -> assertEquals(Optional.of(first), store.read(), "the first header is the one read"));
    }

    @Test
    @DisplayName("a replace writes the header it is given")
    void replaceWrites() {
        var header = header();
        store.create(header);
        var terminal = header.terminated(TerminalReason.CANCELLED, AT);

        store.replace(terminal);

        assertEquals(Optional.of(terminal), store.read(), "the replaced header reads back");
    }

    @Test
    @DisplayName("a replace of an absent header is refused")
    void replaceRefusesAnAbsentHeader() {
        var refusal = assertThrows(StoreRefusal.class, () -> store.replace(header()),
                "a replace of an absent header is refused");

        assertEquals(StoreRefusal.Outcome.ABSENT, refusal.outcome(), "the refusal names the absent document");
    }

    @Test
    @DisplayName("a replace of an unreadable header is refused")
    void replaceRefusesAnUnreadableHeader() throws Exception {
        Files.writeString(store.store(), "{}", StandardCharsets.UTF_8);

        var refusal = assertThrows(StoreRefusal.class, () -> store.replace(header()),
                "a replace of an unreadable header is refused");

        assertEquals(StoreRefusal.Outcome.UNREADABLE, refusal.outcome(), "the refusal names the unreadable content");
    }

    @Test
    @DisplayName("a replace of a changed epic_id is refused and the stored identity stays")
    void replaceRefusesAChangedIdentity() {
        var header = header();
        store.create(header);
        var other = new EpicHeader(header.formatVersion(), "epic-" + CoreGenerators.lowerCaseWords(4, 12).next(),
                header.title(), header.createdAt(), header.sources(), header.intent(), header.workstreams(),
                header.parallelizationScope(), header.autoStart(), header.overlapMaxFiles(), header.lifecycle(),
                header.terminalReason(), header.archivedAt(), header.completionReview());

        var refusal = assertThrows(IllegalArgumentException.class, () -> store.replace(other),
                "a changed epic_id is refused");

        assertAll("a changed identity",
                () -> assertTrue(refusal.getMessage().contains(header.epicId()),
                        "the refusal names the stored epic_id"),
                () -> assertEquals(Optional.of(header), store.read(), "the stored header is unchanged"));
    }

    @Test
    @DisplayName("a write without the epic lock is an internal fault and writes nothing")
    void writeWithoutTheLockIsAnInternalFault() {
        LockManager manager = createMock(LockManager.class);
        LockTransaction transaction = createMock(LockTransaction.class);
        expect(manager.openTransaction()).andReturn(transaction);
        transaction.acquire(epicLock);
        expect(transaction.holds(epicLock)).andReturn(false);
        transaction.close();
        replay(manager, transaction);
        var unlocked = new EpicHeaderStore(ledgerDirectory, epicLock, manager);

        var fault = assertThrows(InternalFaultException.class, () -> unlocked.create(header()),
                "the create without the epic lock is an internal fault");

        assertAll("a write without the epic lock",
                () -> assertEquals(Reason.STORE_LOCK_NOT_HELD, fault.reason(),
                        "the fault names the missing store lock"),
                () -> assertFalse(Files.exists(store.store()), "the store was never written"));
        verify(manager, transaction);
    }

    @Test
    @DisplayName("a header of another epic is refused and writes nothing")
    void refusesAHeaderOfAnotherEpic() {
        var generated = header();
        var other = new EpicHeader(generated.formatVersion(), "epic-" + CoreGenerators.lowerCaseWords(4, 12).next(),
                generated.title(), generated.createdAt(), generated.sources(), generated.intent(),
                generated.workstreams(), generated.parallelizationScope(), generated.autoStart(),
                generated.overlapMaxFiles(), generated.lifecycle(), generated.terminalReason(),
                generated.archivedAt(), generated.completionReview());

        var create = assertThrows(IllegalArgumentException.class, () -> store.create(other),
                "a create of another epic's header is refused");
        store.create(header());
        var replace = assertThrows(IllegalArgumentException.class, () -> store.replace(other),
                "a replace of another epic's header is refused");

        assertAll("another epic's header",
                () -> assertTrue(create.getMessage().contains(epicId), "the refusal names the lock's epic_id"),
                () -> assertTrue(replace.getMessage().contains(epicId), "the refusal names the lock's epic_id"),
                () -> assertEquals(1, store.read().stream().count(), "one header is stored"));
    }

    @Test
    @DisplayName("a stored header of another epic is refused by the stored-identity rule")
    void replaceRefusesAStoredHeaderOfAnotherEpic() throws Exception {
        var header = header();
        store.create(header);
        var other = new EpicHeader(header.formatVersion(), "epic-" + CoreGenerators.lowerCaseWords(4, 12).next(),
                header.title(), header.createdAt(), header.sources(), header.intent(), header.workstreams(),
                header.parallelizationScope(), header.autoStart(), header.overlapMaxFiles(), header.lifecycle(),
                header.terminalReason(), header.archivedAt(), header.completionReview());
        // The document is replaced directly, as an edited or foreign ledger would hold it; the incoming header keeps
        // the epic lock's identity, so only the stored-identity rule can refuse.
        Files.write(store.store(), EpicHeaderCodec.write(other));

        var refusal = assertThrows(IllegalArgumentException.class, () -> store.replace(header()),
                "a stored header of another epic is refused");

        assertAll("a stored identity",
                () -> assertTrue(refusal.getMessage().contains(header.epicId()),
                        "the refusal names the stored epic_id"),
                () -> assertEquals(Optional.of(other), store.read(), "the stored header is unchanged"));
    }

    @Test
    @DisplayName("a key that is not an epic lock is refused at construction")
    void nonEpicLockRefused() {
        var planLock = LockKey.plan(base, project, epicId);

        assertThrows(IllegalArgumentException.class,
                () -> new EpicHeaderStore(ledgerDirectory, planLock, locks),
                "a non-epic key is refused at construction");
    }

    @Test
    @DisplayName("a crash between the temporary file and the rename leaves the old header readable")
    void crashBeforeTheRenameLeavesTheOldHeader() throws Exception {
        var header = header();
        store.create(header);
        var before = Files.readAllBytes(store.store());
        var stopped = store.store().resolveSibling(store.store().getFileName() + TransactionId.STAGED_TMP
                + TEMPORARY_SUFFIX);
        Files.writeString(stopped, new String(EpicHeaderCodec.write(header().terminated(
                TerminalReason.COMPLETED, AT)), StandardCharsets.UTF_8), StandardCharsets.UTF_8);

        assertAll("a stopped write",
                () -> assertEquals(Optional.of(header), store.read(), "the old header is the one read"),
                () -> assertArrayEquals(before, Files.readAllBytes(store.store()),
                        "the old header is byte-identical"));
    }

    @Test
    @DisplayName("an unreadable document is a refusal on the lock-free read")
    void unreadableReadRefused() throws Exception {
        Files.writeString(store.store(), "{}", StandardCharsets.UTF_8);

        var refusal = assertThrows(StoreRefusal.class, store::read, "the unreadable header is refused");

        assertEquals(StoreRefusal.Outcome.UNREADABLE, refusal.outcome(), "the refusal names the unreadable content");
    }

    @Test
    @DisplayName("an unreadable store file is an unchecked failure")
    void unreadableFileIsAnUncheckedFailure() throws Exception {
        Files.createDirectory(store.store());

        assertThrows(UncheckedIOException.class, store::read, "an unreadable file is an unchecked failure");
    }

    @Test
    @DisplayName("an update reads, changes and writes the header in one transaction")
    void updateIsOneTransaction() {
        store.create(header());
        locks.reset();

        var updated = store.update(header -> header.withSettings(header.parallelizationScope() + 1,
                !header.autoStart(), header.overlapMaxFiles()));

        assertAll("the update",
                () -> assertEquals(1, locks.transactions(), "the update opens exactly one transaction"),
                () -> assertEquals(List.of(epicLock), locks.acquisitions(),
                        "the one transaction acquires the epic key"),
                () -> assertEquals(Optional.of(updated), store.read(), "the changed header is the stored one"));
    }

    @Test
    @DisplayName("two writers interleaving their changes keep both changes")
    void interleavedUpdatesKeepBothChanges() {
        var concurrent = new EpicHeaderStore(ledgerDirectory, epicLock, new SerializingLockManager());
        concurrent.create(header());
        var failure = new AtomicReference<RuntimeException>();

        for (var round = 1; round <= 50; round++) {
            var before = concurrent.read().orElseThrow().parallelizationScope();
            var barrier = new CyclicBarrier(2);
            var roundIntent = CoreGenerators.epicIntents().next();
            var roundWorkstreams = List.of(CoreGenerators.epicHeaders().next().workstreams().getFirst());
            var settings = Thread.ofPlatform().start(() -> {
                try {
                    await(barrier);
                    concurrent.update(header -> header.withSettings(header.parallelizationScope() + 1,
                            !header.autoStart(), header.overlapMaxFiles()));
                } catch (RuntimeException e) {
                    failure.compareAndSet(null, e);
                }
            });
            var decomposition = Thread.ofPlatform().start(() -> {
                try {
                    await(barrier);
                    concurrent.update(header -> header.withDecomposition(roundIntent, roundWorkstreams,
                            EpicHeader.Lifecycle.ACTIVE));
                } catch (RuntimeException e) {
                    failure.compareAndSet(null, e);
                }
            });
            join(settings);
            join(decomposition);
            var stored = concurrent.read().orElseThrow();
            var expected = before + 1;
            var roundNumber = round;

            assertAll("both changes, round " + roundNumber,
                    () -> assertNull(failure.get(), "neither writer failed"),
                    () -> assertEquals(expected, stored.parallelizationScope(),
                            "the settings change is kept beside the decomposition"),
                    () -> assertEquals(roundIntent, stored.intent(), "this round's decomposition is kept"),
                    () -> assertEquals(roundWorkstreams, stored.workstreams(), "this round's workstreams are kept"));
        }
    }

    @Test
    @DisplayName("an update of an absent header is refused")
    void updateRefusesAnAbsentHeader() {
        var refusal = assertThrows(StoreRefusal.class, () -> store.update(header -> header),
                "an update of an absent header is refused");

        assertEquals(StoreRefusal.Outcome.ABSENT, refusal.outcome(), "the refusal names the absent document");
    }

    @Test
    @DisplayName("an update to a header of another epic is refused and the stored header stays")
    void updateRefusesAChangedIdentity() {
        var header = header();
        store.create(header);
        var other = new EpicHeader(header.formatVersion(), "epic-" + CoreGenerators.lowerCaseWords(4, 12).next(),
                header.title(), header.createdAt(), header.sources(), header.intent(), header.workstreams(),
                header.parallelizationScope(), header.autoStart(), header.overlapMaxFiles(), header.lifecycle(),
                header.terminalReason(), header.archivedAt(), header.completionReview());

        var refusal = assertThrows(IllegalArgumentException.class, () -> store.update(current -> other),
                "an update to another epic's header is refused");

        assertAll("a changed identity",
                () -> assertTrue(refusal.getMessage().contains(epicId), "the refusal names the lock's epic_id"),
                () -> assertEquals(Optional.of(header), store.read(), "the stored header is unchanged"));
    }

    @Test
    @DisplayName("an update whose callback writes the header again is refused and keeps the inner write")
    void updateRefusesANestedWrite() {
        var header = header();
        store.create(header);
        var inner = header.terminated(TerminalReason.COMPLETED, AT);

        var refusal = assertThrows(IllegalStateException.class,
                () -> store.update(current -> {
                    store.update(ignored -> inner);
                    return current.withSettings(current.parallelizationScope() + 1, current.autoStart(),
                            current.overlapMaxFiles());
                }),
                "an update that wrote the header again is refused");

        assertAll("a nested write",
                () -> assertTrue(refusal.getMessage().contains(store.store().toString()),
                        "the refusal names the store"),
                () -> assertEquals(Optional.of(inner), store.read(),
                        "the inner write is the one that stays"));
    }

    @Test
    @DisplayName("a failed header write leaves the old header byte-identical and no temporary file")
    void failedWriteLeavesTheOldHeader() throws Exception {
        var header = header();
        store.create(header);
        var headerFile = ledgerDirectory.resolve("epic.json");
        var before = Files.readAllBytes(headerFile);
        Files.setPosixFilePermissions(ledgerDirectory, PosixFilePermissions.fromString("r-x------"));
        try {
            assumeFalse(Files.isWritable(ledgerDirectory),
                    "this user writes the directory without the write permission");

            assertAll("a write into a directory that cannot be written",
                    () -> assertThrows(UncheckedIOException.class,
                            () -> store.replace(header.terminated(TerminalReason.COMPLETED, AT)),
                            "a replace into the directory fails"),
                    () -> assertThrows(UncheckedIOException.class,
                            () -> store.update(current -> current.terminated(TerminalReason.COMPLETED, AT)),
                            "an update into the directory fails"));
        } finally {
            Files.setPosixFilePermissions(ledgerDirectory, PosixFilePermissions.fromString("rwx------"));
        }

        assertAll("a failed write",
                () -> assertArrayEquals(before, Files.readAllBytes(headerFile),
                        "the old header is byte-identical"),
                () -> assertEquals(Optional.of(header), store.read(), "the old header is the one read"),
                () -> assertEquals(List.of("epic.json"), directoryEntries(), "no temporary file is left behind"));
    }

    private static void await(CyclicBarrier barrier) {
        try {
            barrier.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (BrokenBarrierException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void join(Thread thread) {
        try {
            thread.join(10_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
        assertFalse(thread.isAlive(), "the writer thread ended before the join");
    }

    /** The entries of the ledger directory, sorted; a witness for the temporary-file check. */
    private List<String> directoryEntries() throws IOException {
        try (var entries = Files.list(ledgerDirectory)) {
            return entries.map(entry -> entry.getFileName().toString()).sorted().toList();
        }
    }
}
