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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.InternalFaultException.Reason;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.EpicQueueRow.Status;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The epic queue store reads rows without a lock and writes one row per transaction on the epic lock: a create only
 * when no row of that plan id exists, with the position assigned one past the greatest of the epic, a replace of that
 * one row, a listing that names a torn row and reports a duplicate position, and a write that fails before the rename
 * leaving the old row readable.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Epic queue store")
class EpicQueueStoreTest {

    @TempDir
    Path base;

    private String project;
    private String epicId;
    private Path ledgerDirectory;
    private LockKey epicLock;
    private RecordingLockManager locks;
    private EpicQueueStore store;

    @BeforeEach
    void createStore() throws Exception {
        project = CoreGenerators.lowerCaseWords(4, 12).next();
        epicId = "epic-" + CoreGenerators.lowerCaseWords(4, 12).next();
        ledgerDirectory = base.resolve("epics").resolve(epicId);
        Files.createDirectories(ledgerDirectory);
        epicLock = LockKey.epic(base, project, epicId);
        locks = new RecordingLockManager();
        store = new EpicQueueStore(ledgerDirectory, epicLock, locks);
    }

    private static EpicQueueRow row() {
        return CoreGenerators.epicQueueRows().next();
    }

    private static EpicQueueRow.EpicQueueRowBuilder copyOf(EpicQueueRow row) {
        return EpicQueueRow.builder()
                .formatVersion(row.formatVersion())
                .planId(row.planId())
                .ordinal(row.ordinal())
                .position(row.position())
                .workstreamId(row.workstreamId())
                .status(row.status())
                .held(row.held())
                .prerequisites(row.prerequisites())
                .declaredSurface(row.declaredSurface())
                .specSection(row.specSection())
                .doneWhen(row.doneWhen())
                .intake(row.intake())
                .followUp(row.followUp())
                .disposition(row.disposition())
                .stagedAt(row.stagedAt())
                .startedAt(row.startedAt())
                .updatedAt(row.updatedAt());
    }

    private EpicQueueRow create(EpicQueueRow template) {
        return store.create(position -> copyOf(template).position(position).build());
    }

    /** The row's path derived from the ledger layout of the specification, never from the store under test. */
    private Path fileOf(String planId) {
        return ledgerDirectory.resolve("queue").resolve(planId + ".json");
    }

    @Test
    @DisplayName("an absent row reads as empty and a created one reads back")
    void roundTripsThroughTheStore() {
        var template = row();

        var created = create(template);

        assertAll("the created row",
                () -> assertEquals(Optional.empty(), store.read("plan-" + Generators.integers(1_000, 999_999).next()),
                        "an absent row reads as empty"),
                () -> assertEquals(created, store.read(template.planId()).orElseThrow(),
                        "the created row reads back"),
                () -> assertEquals(List.of(created), store.list().rows(), "the listing holds the one row"));
    }

    @Test
    @DisplayName("create places a new row one past the greatest position of the epic's rows")
    void createAssignsThePosition() {
        var first = create(row());
        var second = create(row());
        var moved = second.withPosition(7, second.updatedAt());
        store.replace(moved);

        var third = create(row());

        assertAll("the assigned positions",
                () -> assertEquals(0, first.position(), "the first row takes position 0"),
                () -> assertEquals(1, second.position(), "the second row takes one past the first"),
                () -> assertEquals(8, third.position(), "the next row takes one past the greatest"));
    }

    @Test
    @DisplayName("create writes the position it assigned, whatever the built row states")
    void createWritesTheAssignedPosition() {
        var created = store.create(position -> copyOf(row()).position(position + 100).build());

        assertAll("the assigned position",
                () -> assertEquals(0, created.position(), "the created row carries the assigned position"),
                () -> assertEquals(0, store.read(created.planId()).orElseThrow().position(),
                        "the stored row carries the assigned position"));
    }

    @Test
    @DisplayName("update reads and writes a row under one hold of the epic lock and answers the stored row")
    void updateChangesOneRow() {
        var created = create(row());
        var before = locks.acquisitions().size();

        var updated = store.update(created.planId(), stored -> stored.withPosition(5, stored.updatedAt()));

        assertAll("the updated row",
                () -> assertEquals(before + 1, locks.acquisitions().size(), "the lock is taken once"),
                () -> assertEquals(5, updated.orElseThrow().position(), "the changed row is answered"),
                () -> assertEquals(updated, store.read(created.planId()), "the changed row is stored"),
                () -> assertEquals(Optional.empty(), store.update("plan-absent", stored -> stored),
                        "an absent row is answered as empty"));
    }

    @Test
    @DisplayName("update writes nothing for an equal row and refuses a change of the plan id")
    void updateRefusesAnotherPlanId() throws Exception {
        var created = create(row());
        var written = Files.getLastModifiedTime(fileOf(created.planId()));

        store.update(created.planId(), stored -> stored);
        var planId = created.planId();
        UnaryOperator<EpicQueueRow> renaming = stored -> copyOf(stored).planId("plan-other").build();
        assertThrows(IllegalArgumentException.class, () -> store.update(planId, renaming),
                "a change of the plan id is refused");

        assertAll("the row after two updates without a change",
                () -> assertEquals(written, Files.getLastModifiedTime(fileOf(created.planId())),
                        "the file is not written again"),
                () -> assertEquals(created, store.read(created.planId()).orElseThrow(), "the row is unchanged"));
    }

    @Test
    @DisplayName("a create past the greatest integer position is refused")
    void createRefusesAnExhaustedPosition() {
        var created = create(row());
        store.replace(created.withPosition(Integer.MAX_VALUE, created.updatedAt()));

        var refusal = assertThrows(IllegalStateException.class, () -> create(row()),
                "a create past the last position is refused");

        assertTrue(refusal.getMessage().contains("exhausted"),
                "the refusal names the exhausted positions");
    }

    @Test
    @DisplayName("a create whose callback writes another row is refused and keeps the row it created")
    void createRefusesANestedWrite() {
        var inner = row();
        var outer = row();

        var refusal = assertThrows(IllegalStateException.class,
                () -> store.create(position -> {
                    store.create(innerPosition -> copyOf(inner).position(innerPosition).build());
                    return copyOf(outer).position(position).build();
                }),
                "a create that wrote another row is refused");

        assertAll("a nested write",
                () -> assertTrue(refusal.getMessage().contains("changed while the row was built"),
                        "the refusal names the changed queue"),
                () -> assertEquals(List.of(inner.planId()),
                        store.list().rows().stream().map(EpicQueueRow::planId).toList(),
                        "the inner row is the one that stays"));
    }

    @Test
    @DisplayName("a create is refused by a row file that is a dangling symbolic link")
    void createRefusesADanglingLink() {
        var template = copyOf(row()).planId("plan-1").build();
        SymbolicLinks.createOrSkip(fileOf(template.planId()), Path.of("missing-target.json"));

        var refusal = assertThrows(IllegalStateException.class, () -> create(template),
                "a create over a dangling link is refused");

        assertTrue(refusal.getMessage().contains(fileOf(template.planId()).toString()),
                "the refusal names the link's path");
    }

    @Test
    @DisplayName("a row that states another plan_id than its file name is unreadable")
    void readRefusesAForeignPlanId() throws Exception {
        var foreign = copyOf(row()).planId("plan-2").build();
        Files.createDirectories(ledgerDirectory.resolve("queue"));
        Files.write(fileOf("plan-1"), EpicQueueRowCodec.write(foreign));

        var refusal = assertThrows(StoreRefusal.class, () -> store.read("plan-1"),
                "a row of another plan id is refused on the read");

        assertAll("a foreign plan id",
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, refusal.outcome(),
                        "the refusal names the unreadable row"),
                () -> assertEquals(List.of(fileOf("plan-1")), store.list().unreadable(),
                        "the listing names the foreign file"),
                () -> assertEquals(List.of(), store.list().rows(), "the foreign file is not a row"));
    }

    @Test
    @DisplayName("a directory and a symbolic link under a row's name are listed as unreadable beside the other rows")
    void listNamesARowPathThatIsNoFile() throws Exception {
        var readable = create(copyOf(row()).planId("plan-3").build());
        Files.createDirectory(fileOf("plan-1"));
        SymbolicLinks.createOrSkip(fileOf("plan-2"), Path.of("missing-target.json"));
        Files.createDirectory(ledgerDirectory.resolve("queue").resolve("no-row"));

        var listing = store.list();

        assertAll("the listing beside two paths that are no files",
                () -> assertEquals(List.of(fileOf("plan-1"), fileOf("plan-2")), listing.unreadable(),
                        "both row paths are named, the other entry is not"),
                () -> assertEquals(List.of(readable), listing.rows(), "the readable row stays listed"));
    }

    @Test
    @DisplayName("a second create is refused and leaves the first row byte-identical")
    void secondCreateRefused() throws Exception {
        var template = row();
        var created = create(template);
        var before = Files.readAllBytes(fileOf(template.planId()));

        var refusal = assertThrows(IllegalStateException.class, () -> create(template),
                "a second create is refused");

        assertAll("a second create",
                () -> assertTrue(refusal.getMessage().contains(fileOf(template.planId()).toString()),
                        "the refusal names the row's file"),
                () -> assertArrayEquals(before, Files.readAllBytes(fileOf(template.planId())),
                        "the first row is byte-identical"),
                () -> assertEquals(Optional.of(created), store.read(template.planId()),
                        "the first row is the one read"));
    }

    @Test
    @DisplayName("a write without the epic lock is an internal fault and writes no row")
    void writeWithoutTheLockIsAnInternalFault() {
        LockManager manager = createMock(LockManager.class);
        LockTransaction transaction = createMock(LockTransaction.class);
        expect(manager.openTransaction()).andReturn(transaction);
        transaction.acquire(epicLock);
        expect(transaction.holds(epicLock)).andReturn(false);
        transaction.close();
        replay(manager, transaction);
        var unlocked = new EpicQueueStore(ledgerDirectory, epicLock, manager);
        var template = row();

        var fault = assertThrows(InternalFaultException.class,
                () -> unlocked.create(position -> copyOf(template).position(position).build()),
                "the create without the epic lock is an internal fault");

        assertAll("a write without the epic lock",
                () -> assertEquals(Reason.STORE_LOCK_NOT_HELD, fault.reason(),
                        "the fault names the missing store lock"),
                () -> assertFalse(Files.exists(fileOf(template.planId())), "no row file was written"),
                () -> assertEquals(List.of(), store.list().rows(), "the listing holds no row"));
        verify(manager, transaction);
    }

    @Test
    @DisplayName("a write failure the test causes leaves the old row byte-identical and no temporary file")
    void crashBeforeTheRenameLeavesTheOldRow() throws Exception {
        var created = create(row());
        var before = Files.readAllBytes(fileOf(created.planId()));
        var changed = created.withStatus(Status.MERGED, created.updatedAt());
        var directory = ledgerDirectory.resolve("queue");
        Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("r-x------"));
        try {
            assumeFalse(Files.isWritable(directory), "this user writes the directory without the write permission");

            assertThrows(UncheckedIOException.class, () -> store.replace(changed),
                    "a write into a directory that cannot be written fails");
        } finally {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"));
        }

        assertAll("a failed write",
                () -> assertArrayEquals(before, Files.readAllBytes(fileOf(created.planId())),
                        "the old row is byte-identical"),
                () -> assertEquals(Optional.of(created), store.read(created.planId()),
                        "the old row is the one read"),
                () -> assertEquals(List.of(fileOf(created.planId())), rowFiles(),
                        "no temporary file is left behind"));
    }

    @Test
    @DisplayName("a replace writes that one row only")
    void replaceWritesThatOneRowOnly() throws Exception {
        var other = create(row());
        var created = create(row());
        var otherBefore = Files.readAllBytes(fileOf(other.planId()));

        store.replace(created.withStatus(Status.CANCELLED, created.updatedAt()));

        assertAll("the replaced row",
                () -> assertEquals(Status.CANCELLED,
                        store.read(created.planId()).orElseThrow().status(), "the row takes the status"),
                () -> assertArrayEquals(otherBefore, Files.readAllBytes(fileOf(other.planId())),
                        "the other row is byte-identical"));
    }

    @Test
    @DisplayName("a replace of an absent row is refused")
    void replaceRefusesAnAbsentRow() {
        var refusal = assertThrows(StoreRefusal.class, () -> store.replace(row()),
                "a replace of an absent row is refused");

        assertEquals(StoreRefusal.Outcome.ABSENT, refusal.outcome(), "the refusal names the absent row");
    }

    @Test
    @DisplayName("a replace of an unreadable row is refused")
    void replaceRefusesAnUnreadableRow() throws Exception {
        var template = row();
        create(template);
        Files.writeString(fileOf(template.planId()), "{}", StandardCharsets.UTF_8);

        var refusal = assertThrows(StoreRefusal.class, () -> store.replace(template),
                "a replace of an unreadable row is refused");

        assertEquals(StoreRefusal.Outcome.UNREADABLE, refusal.outcome(), "the refusal names the unreadable content");
    }

    @Test
    @DisplayName("a replace of a stored row of another plan id is refused and the stored row stays")
    void replaceRefusesAChangedIdentity() throws Exception {
        var template = row();
        create(template);
        var other = copyOf(template).planId("plan-" + Generators.integers(1_000, 999_999).next()).build();
        // The file of this row is replaced by another row directly, as a foreign or edited ledger would hold it; the
        // incoming row keeps the identity of the file, so only the stored-identity rule can refuse.
        Files.write(fileOf(template.planId()), EpicQueueRowCodec.write(other));

        var refusal = assertThrows(IllegalArgumentException.class, () -> store.replace(template),
                "a stored row of another plan id is refused");

        assertAll("a stored identity",
                () -> assertTrue(refusal.getMessage().contains(template.planId()),
                        "the refusal names the stored plan_id"),
                () -> assertEquals(other, EpicQueueRowCodec.read(fileOf(template.planId()),
                                Files.readAllBytes(fileOf(template.planId()))),
                        "the stored row is unchanged"));
    }

    @Test
    @DisplayName("a listing names a torn row and returns the other rows")
    void listNamesATornRow() throws Exception {
        var torn = create(row());
        var readable = create(row());
        Files.writeString(fileOf(torn.planId()), "{}", StandardCharsets.UTF_8);

        var listing = store.list();

        assertAll("the listing of a torn row",
                () -> assertEquals(List.of(readable), listing.rows(), "the readable row is returned"),
                () -> assertEquals(List.of(fileOf(torn.planId())), listing.unreadable(),
                        "the torn file is named"));
    }

    @Test
    @DisplayName("a listing reports two rows of one position and refuses neither")
    void listReportsADuplicatePosition() {
        var first = create(row());
        var second = create(row());
        var moved = second.withPosition(first.position(), second.updatedAt());
        store.replace(moved);

        var listing = store.list();

        assertAll("a duplicate position",
                () -> assertEquals(2, listing.rows().size(), "both rows are returned"),
                () -> assertEquals(List.of(first.position()), listing.duplicatePositions(),
                        "the shared position is reported"),
                () -> assertTrue(listing.rows().contains(first), "the first row is returned"),
                () -> assertTrue(listing.rows().contains(moved), "the moved row is returned"));
    }

    @Test
    @DisplayName("a listing ignores the temporary files of a write")
    void listIgnoresTemporaryFiles() throws Exception {
        var template = row();
        create(template);
        Files.writeString(ledgerDirectory.resolve("queue").resolve("plan-9999.json.tmp.0192a3b4"),
                "{}", StandardCharsets.UTF_8);

        assertEquals(List.of(template.planId()), store.list().rows().stream().map(EpicQueueRow::planId).toList(),
                "the temporary file is not a row");
    }

    @Test
    @DisplayName("an unreadable document is a refusal on the lock-free read")
    void unreadableReadRefused() throws Exception {
        var template = row();
        create(template);
        Files.writeString(fileOf(template.planId()), "{}", StandardCharsets.UTF_8);

        var refusal = assertThrows(StoreRefusal.class, () -> store.read(template.planId()),
                "the unreadable row is refused");

        assertEquals(StoreRefusal.Outcome.UNREADABLE, refusal.outcome(), "the refusal names the unreadable content");
    }

    @Test
    @DisplayName("an unreadable store file is an unchecked failure")
    void unreadableFileIsAnUncheckedFailure() throws Exception {
        var template = row();
        create(template);
        Files.delete(fileOf(template.planId()));
        Files.createDirectory(fileOf(template.planId()));

        assertThrows(UncheckedIOException.class, () -> store.read(template.planId()),
                "an unreadable file is an unchecked failure");
    }

    @Test
    @DisplayName("a listing of a directory that does not exist is empty")
    void listOfAMissingDirectoryIsEmpty() throws Exception {
        Files.delete(ledgerDirectory);

        var listing = store.list();

        assertAll("the empty listing",
                () -> assertEquals(List.of(), listing.rows(), "no row is listed at all"),
                () -> assertEquals(List.of(), listing.unreadable(), "no file is unreadable"),
                () -> assertEquals(List.of(), listing.duplicatePositions(), "no position is duplicated"));
    }

    @Test
    @DisplayName("a key that is not an epic lock is refused at construction")
    void nonEpicLockRefused() {
        var planLock = LockKey.plan(base, project, epicId);

        assertThrows(IllegalArgumentException.class, () -> new EpicQueueStore(ledgerDirectory, planLock, locks),
                "a non-epic key is refused at construction");
    }

    @Test
    @DisplayName("a plan id that is not one is refused with the member named")
    void invalidPlanIdRefused() {
        var refusal = assertThrows(IllegalArgumentException.class, () -> store.read("Plan 1"),
                "a plan id out of its grammar is refused");

        assertTrue(refusal.getMessage().contains("plan_id"), "the refusal names the plan_id");
    }

    /** The row files of the ledger's queue directory, sorted; a witness for the temporary-file check. */
    private List<Path> rowFiles() throws Exception {
        try (var entries = Files.list(ledgerDirectory.resolve("queue"))) {
            return entries.filter(Files::isRegularFile).sorted().toList();
        }
    }
}
