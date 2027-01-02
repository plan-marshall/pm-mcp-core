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

import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The one epic ledger resolver: the ledger and archived directories and the two roots inside the shared epic
 * worktree, the directory it creates for the first header of a new epic, its refusal of a path that leaves the
 * worktree, the identification of the archive by its header, and the epics-worktree lock taken after the epic lock.
 */
@EnableGeneratorController
@DisplayName("EpicLedgerResolver")
class EpicLedgerResolverTest {

    @TempDir
    Path temp;

    private String projectId;
    private String epicId;
    private Path base;
    private Path primary;
    private Path worktree;
    private Instant now;
    private RecordingLockManager locks;
    private LockKey epicLock;
    private EpicLedgerResolver resolver;

    @BeforeEach
    void createCheckout() throws IOException {
        projectId = "project-" + CoreGenerators.lowerCaseWords(4, 12).next();
        epicId = "epic-" + CoreGenerators.lowerCaseWords(4, 12).next();
        base = temp.resolve("base");
        primary = temp.resolve("primary");
        worktree = primary.resolve(".marshall/local/worktrees/_epics");
        Files.createDirectories(base);
        Files.createDirectories(worktree);
        now = Instant.parse("2026-12-18T12:00:00Z");
        locks = new RecordingLockManager();
        epicLock = LockKey.epic(base, projectId, epicId);
        resolver = new EpicLedgerResolver(worktree);
    }

    private static EpicHeader header(String epicId, Instant at) {
        return EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION)
                .epicId(epicId)
                .title(Generators.letterStrings(3, 30).next())
                .createdAt(at)
                .sources(List.of())
                .workstreams(List.of())
                .parallelizationScope(1)
                .autoStart(false)
                .overlapMaxFiles(0)
                .lifecycle(EpicHeader.Lifecycle.DECOMPOSING)
                .build();
    }

    private static void writeHeader(Path directory, String epicId, Instant at) throws IOException {
        Files.createDirectories(directory);
        Files.write(directory.resolve(EpicHeaderStore.FILE_NAME), EpicHeaderCodec.write(header(epicId, at)));
    }

    @Test
    @DisplayName("the ledger directory lies inside the shared epic worktree and only ensure creates it")
    void ledgerDirectoryInsideWorktree() throws Exception {
        var root = worktree.toRealPath();
        var expected = root.resolve(".marshall/epics").resolve(epicId);

        var resolved = resolver.ledgerDirectory(epicId);
        var createdByResolve = Files.exists(resolved);
        var ledger = resolver.ensureLedgerDirectory(epicId);

        assertAll("the ledger directory",
                () -> assertEquals(expected, resolved, "the ledger directory lies under the worktree"),
                () -> assertFalse(createdByResolve, "resolving the ledger directory creates nothing"),
                () -> assertEquals(expected, ledger, "ensure answers the same ledger directory"),
                () -> assertTrue(Files.isDirectory(ledger), "ensure creates the ledger directory"),
                () -> assertEquals(root.resolve(".marshall/epics"), resolver.activeRoot(),
                        "the active root is the worktree epics root"),
                () -> assertEquals(root.resolve(".marshall/archived-epics"), resolver.archivedRoot(),
                        "the archived root is the worktree archived root"),
                () -> assertNotEquals(ledger, primary.toRealPath().resolve(".marshall/epics").resolve(epicId),
                        "the primary checkout ledger path is never answered"));
    }

    @Test
    @DisplayName("the first header of a new epic is created through the resolver with its directory inside the worktree")
    void firstHeaderCreatedInsideWorktree() throws Exception {
        var ledger = resolver.ensureLedgerDirectory(epicId);

        new EpicHeaderStore(ledger, epicLock, locks).create(header(epicId, now));

        var expectedFile = worktree.toRealPath().resolve(".marshall/epics").resolve(epicId)
                .resolve(EpicHeaderStore.FILE_NAME);
        assertAll("the first header",
                () -> assertTrue(Files.exists(expectedFile), "the new epic header lands in the worktree"),
                () -> assertFalse(Files.exists(primary.resolve(".marshall/epics").resolve(epicId)),
                        "the primary checkout holds no ledger directory"));
    }

    @Test
    @DisplayName("the archived directory carries the UTC date suffix")
    void archivedDirectoryUsesUtcDate() throws Exception {
        var at = Instant.parse("2026-12-18T23:30:00-05:00");

        var archived = resolver.archivedDirectory(epicId, at);

        assertEquals(worktree.toRealPath().resolve(".marshall/archived-epics").resolve(epicId + "-2026-12-19"),
                archived, "the archive suffix is the UTC date");
    }

    @Test
    @DisplayName("an archived directory is identified by the epic_id of its header, never by its suffix")
    void archivedDirectoryIdentifiedByHeader() throws Exception {
        var archivedRoot = resolver.archivedRoot();
        var target = archivedRoot.resolve("any-name-2020-01-01");
        var otherEpic = "epic-" + CoreGenerators.lowerCaseWords(5, 12).next();
        writeHeader(target, epicId, now);
        writeHeader(archivedRoot.resolve(epicId + "-2026-12-18"), otherEpic, now);
        var absent = "epic-" + CoreGenerators.lowerCaseWords(6, 12).next();

        var found = resolver.existingArchivedDirectory(epicId);

        assertAll("the archived lookup",
                () -> assertEquals(Optional.of(target), found, "the header identifies the archived directory"),
                () -> assertTrue(resolver.existingArchivedDirectory(absent).isEmpty(),
                        "an epic without an archived header is absent"));
    }

    @Test
    @DisplayName("an archived header that links out of the worktree is indeterminate and never reads as no epic")
    void archivedHeaderSymlinkOutsideWorktreeRefused() throws Exception {
        var outsideHeader = primary.resolve("epic.json");
        Files.write(outsideHeader, EpicHeaderCodec.write(header(epicId, now)));
        var archivedRoot = resolver.archivedRoot();
        var target = archivedRoot.resolve("escape-2026-12-19");
        Files.createDirectories(target);
        Files.createSymbolicLink(target.resolve(EpicHeaderStore.FILE_NAME), outsideHeader);

        var lookup = resolver.lookupArchivedDirectory(epicId);
        var failure = assertThrows(IllegalStateException.class, () -> resolver.existingArchivedDirectory(epicId),
                "the escaping header is indeterminate, not absent");

        assertAll("the escaping archived header",
                () -> assertInstanceOf(EpicLedgerResolver.ArchivedDirectory.Indeterminate.class, lookup,
                        "the lookup is indeterminate"),
                () -> assertTrue(failure.getMessage().contains("unreadable"),
                        "the refusal names the unreadable header"));
    }

    @Test
    @DisplayName("an archived entry that is a symbolic link is indeterminate, never absent")
    void archivedDirectorySymlinkIsIndeterminate() throws Exception {
        var archivedRoot = resolver.archivedRoot();
        Files.createDirectories(archivedRoot);
        var real = worktree.resolve("real-archived");
        writeHeader(real, epicId, now);
        Files.createSymbolicLink(archivedRoot.resolve("linked-2026-12-19"), real);

        var lookup = resolver.lookupArchivedDirectory(epicId);

        assertAll("the symbolic-link archive entry",
                () -> assertInstanceOf(EpicLedgerResolver.ArchivedDirectory.Indeterminate.class, lookup,
                        "a symbolic-link archive entry is indeterminate"),
                () -> assertThrows(IllegalStateException.class, () -> resolver.existingArchivedDirectory(epicId),
                        "the lookup never reads as no epic"));
    }

    @Test
    @DisplayName("the resolver refuses the primary checkout and takes only the shared epic worktree")
    void primaryCheckoutIsRefused() {
        var failure = assertThrows(IllegalArgumentException.class, () -> new EpicLedgerResolver(primary),
                "the primary checkout is never a ledger worktree");
        assertTrue(failure.getMessage().contains("shared epic worktree"),
                "the refusal names the worktree rule");
    }

    @Test
    @DisplayName("a path with a parent name or an absolute name leaves the worktree and is refused")
    void parentAndAbsolutePathsRefused() {
        assertAll("the path refusals",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> resolver.confine(".marshall/epics/../archived-epics"),
                        "a parent name leaves the worktree"),
                () -> assertThrows(IllegalArgumentException.class, () -> resolver.confine("/tmp/ledger"),
                        "an absolute path leaves the worktree"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> resolver.ledgerDirectory("../" + epicId), "a bad epic id is refused"));
    }

    @Test
    @DisplayName("a symbolic link that leaves the worktree is refused and nothing is created outside")
    void symlinkOutOfWorktreeRefused() throws Exception {
        var outside = temp.resolve("outside");
        Files.createDirectories(outside);
        var epics = worktree.resolve(".marshall/epics");
        Files.createDirectories(epics);
        Files.createSymbolicLink(epics.resolve("escape"), outside);

        var refusal = assertThrows(IllegalArgumentException.class, () -> resolver.ledgerDirectory("escape"),
                "a link out of the worktree is refused");

        assertAll("the link refusal",
                () -> assertTrue(refusal.getMessage().contains("worktree"), "the refusal names the worktree rule"),
                () -> assertFalse(Files.exists(outside.resolve("escape")),
                        "nothing is created outside the worktree"));
    }

    @Test
    @DisplayName("the epics-worktree lock is taken after the epic lock and the inverse is a lock_order_violation")
    void lockOrderAcceptedAndInverseRefused() {
        var epicKey = LockKey.epic(base, projectId, epicId);
        var worktreeKey = LockKey.epicsWorktree(base, projectId);
        var accepted = LockOrder.check(Set.of(epicKey), worktreeKey);
        var inverse = LockOrder.check(Set.of(worktreeKey), epicKey);
        LockTransaction transaction = createStrictMock(LockTransaction.class);
        transaction.acquire(epicKey);
        transaction.acquire(worktreeKey);
        replay(transaction);

        EpicLedgerResolver.acquireGitLocks(transaction, base, projectId, epicId);
        verify(transaction);

        assertAll("the git lock order",
                () -> assertInstanceOf(LockOrder.Permitted.class, accepted,
                        "the epics-worktree lock follows the epic lock"),
                () -> assertInstanceOf(LockOrder.Violation.class, inverse, "the inverse order is a violation"),
                () -> assertEquals("lock_order_violation",
                        InternalFaultException.Reason.LOCK_ORDER_VIOLATION.code(),
                        "the violation code is lock_order_violation"));
    }
}
