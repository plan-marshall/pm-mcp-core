/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.entry;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.spi.PendingEntryReader.EntryRead;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PendingEntryRecord;
import de.planmarshall.core.store.PendingEntryRecord.Kind;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.runtime.entry.PendingEntryIndex.Absent;
import de.planmarshall.runtime.entry.PendingEntryIndex.Ambiguous;
import de.planmarshall.runtime.entry.PendingEntryIndex.Found;
import de.planmarshall.runtime.entry.PendingEntryIndex.Listed;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.test.AuditSinkDoubles;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;
import de.planmarshall.runtime.web.ScopeEvent;

/**
 * The entry addressed like a plan or an epic (Runtime Model § Events per Scope; State Catalogue § Starting from the
 * Clients), on the workspaces of two enrolled projects under one test base: an entry is created under its project with
 * its kind, is listed under that project alone, is addressed at the top level by its id, and an id of another project's
 * entry does not resolve under a project. The kinds and the scope kind {@code entry} are the wire contract; the
 * projects, the entry ids and the instant are generated.
 */
@EnableGeneratorController
@DisplayName("Pending entry index")
class PendingEntryIndexTest {

    @TempDir
    Path base;

    private Clock clock;
    private String projectA;
    private String projectB;
    private EntryId entryId;
    private final AuditSink auditSink = AuditSinkDoubles.capturing();

    private FileLockManager lockManager;
    private PendingEntryIndex index;

    @BeforeEach
    void createProjects() throws IOException {
        clock = Clock.fixed(Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next()),
                ZoneOffset.UTC);
        projectA = RuntimeGenerators.projectIds().next();
        do {
            projectB = RuntimeGenerators.projectIds().next();
        } while (projectB.equals(projectA));
        entryId = entryId();
        lockManager = new FileLockManager(auditSink);
        for (var projectId : List.of(projectA, projectB)) {
            var workspace = JournalScope.workspace(base, projectId);
            Files.createDirectories(workspace.journalFile().getParent());
            Files.createDirectories(workspace.resolve(PendingEntryStore.DIRECTORY));
        }
        index = new PendingEntryIndex(base, () -> List.of(projectA, projectB));
    }

    private static EntryId entryId() {
        return new EntryId("ent-" + Generators.strings("0123456789abcdef", 16, 16).next());
    }

    private static PendingEntryRecord entry(EntryId id, Kind kind) {
        // Contract literals: the start state of a bootstrap and the empty JSON objects of its facts and options
        return PendingEntryRecord.builder().entryId(id).kind(kind).createdAt(Instant.EPOCH)
                .updatedAt(Instant.EPOCH)
                .bootstrap(PendingEntryRecord.Bootstrap.builder().state("start.sources").callStack(List.of())
                        .facts("{}").options("{}").build())
                .build();
    }

    /** Creates an entry through the pending entry store of the project's workspace, in a committed transaction. */
    private PendingEntryStore create(String projectId, EntryId id, Kind kind) {
        var workspace = JournalScope.workspace(base, projectId);
        var store = new PendingEntryStore(workspace);
        try (var lock = lockManager.openTransaction()) {
            lock.acquire(workspace.lockKey());
            var transaction = ScopeTransaction.open(lock, workspace, auditSink, clock);
            store.create(transaction, entry(id, kind));
            transaction.commit();
        }
        return store;
    }

    @ParameterizedTest(name = "an entry of the kind {0}")
    @EnumSource(Kind.class)
    @DisplayName("an entry is listed under its project with its kind, and under no other project")
    void listedUnderItsProjectAlone(Kind kind) {
        create(projectA, entryId, kind);

        assertAll(
                () -> assertEquals(List.of(new Listed(entryId, new EntryRead.Live(kind.wireName()))),
                        index.entries(projectA), "the project lists its entry with its kind"),
                () -> assertEquals(List.of(), index.entries(projectB),
                        "another project does not list the entry"));
    }

    @ParameterizedTest(name = "an entry of the kind {0}")
    @EnumSource(Kind.class)
    @DisplayName("an entry is found at the top level by its id, with its project and its kind")
    void locatedAtTheTopLevel(Kind kind) {
        create(projectA, entryId, kind);

        assertEquals(new Found(projectA, entryId, new EntryRead.Live(kind.wireName())), index.locate(entryId),
                "the top level names the project that holds it");
    }

    @ParameterizedTest(name = "an entry of the kind {0}")
    @EnumSource(Kind.class)
    @DisplayName("an id of another project's entry does not resolve under a project; it resolves under its own")
    void resolvesUnderItsOwnProjectAlone(Kind kind) {
        create(projectA, entryId, kind);

        assertAll(
                () -> assertEquals(new EntryRead.Deleted(), index.resolve(projectB, entryId),
                        "another project's entry does not resolve"),
                () -> assertEquals(new EntryRead.Live(kind.wireName()), index.resolve(projectA, entryId),
                        "the entry resolves live under its project"));
    }

    @Test
    @DisplayName("the kinds an entry is created with are the wire names plan and epic")
    void kindsAreTheWireNames() {
        var epic = entryId();
        create(projectA, entryId, Kind.PLAN);
        create(projectA, epic, Kind.EPIC);

        assertAll(
                () -> assertEquals(new EntryRead.Live("plan"), index.resolve(projectA, entryId),
                        "a plan entry is addressed with the kind plan"),
                () -> assertEquals(new EntryRead.Live("epic"), index.resolve(projectA, epic),
                        "an epic entry is addressed with the kind epic"),
                () -> assertEquals(Stream.of(entryId, epic).sorted(Comparator.comparing(EntryId::value))
                                .toList(), index.entries(projectA).stream().map(Listed::entryId).toList(),
                        "the listing is in the order of the entry ids"));
    }

    @Test
    @DisplayName("the events of a found entry are at its own address: the kind entry, its id, its project")
    void eventScopeIsTheEntrysOwnAddress() {
        create(projectA, entryId, Kind.PLAN);

        var found = assertInstanceOf(Found.class, index.locate(entryId), "the entry of project A should be found");

        assertEquals(new ScopeEvent.Scope("entry", entryId.value(), projectA), found.eventScope(),
                "the event scope is the entry's own address");
    }

    @Test
    @DisplayName("an id no enrolled project holds is absent")
    void unknownIdIsAbsent() {
        create(projectA, entryId, Kind.PLAN);

        assertEquals(new Absent(), index.locate(entryId()), "an unknown id is absent at the top level");
    }

    @Test
    @DisplayName("an id two projects hold is ambiguous, with the projects in the order of their ids")
    void sameIdInTwoProjectsIsAmbiguous() {
        create(projectB, entryId, Kind.EPIC);
        create(projectA, entryId, Kind.PLAN);

        assertEquals(new Ambiguous(Stream.of(projectA, projectB).sorted().toList()), index.locate(entryId),
                "an id of two projects is never resolved to one");
    }

    @Test
    @DisplayName("an entry of a project that is not enrolled is not located, though its project lists it")
    void unenrolledProjectIsNotLocated() {
        create(projectA, entryId, Kind.PLAN);

        assertAll(
                () -> assertEquals(new Absent(),
                        new PendingEntryIndex(base, () -> List.of(projectB)).locate(entryId),
                        "an unenrolled project's entry is not located"),
                () -> assertEquals(new Found(projectA, entryId, new EntryRead.Live("plan")), index.locate(entryId),
                        "the same entry is found once enrolled"));
    }

    @Test
    @DisplayName("an entry whose record does not parse is listed and found unreadable, never dropped")
    void unreadableRecord() throws Exception {
        var store = create(projectA, entryId, Kind.PLAN);
        // Fixture: a torn record, cut off inside its first member
        Files.writeString(store.store(entryId), "{\"format_version\":1,");

        var listed = index.entries(projectA);
        var located = assertInstanceOf(Found.class, index.locate(entryId), "an unreadable entry is still found");

        assertAll(
                () -> assertEquals(List.of(entryId), listed.stream().map(Listed::entryId).toList(),
                        "the unreadable entry is still listed"),
                () -> assertInstanceOf(EntryRead.Unreadable.class, listed.getFirst().read(),
                        "the listed entry reads unreadable"),
                () -> assertInstanceOf(EntryRead.Unreadable.class, located.read(),
                        "the found entry reads unreadable"),
                () -> assertEquals(projectA, located.projectId(), "the unreadable entry keeps its project"),
                () -> assertTrue(index.entries(projectB).isEmpty(), "the other project lists nothing"));
    }
}
