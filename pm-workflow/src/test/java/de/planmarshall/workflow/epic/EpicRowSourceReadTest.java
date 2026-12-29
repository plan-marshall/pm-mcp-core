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
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.EpicSpec.ClaimSectionState;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.PendingEntryRecord;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.workflow.epic.EpicLaunchability.Facts;
import de.planmarshall.workflow.epic.EpicLaunchability.LandingState;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * {@link EpicRowSourceRead} is {@code source-epic-row.read}: it reads the row of the entry's plan in its epic and
 * answers bound or one of {@code row_unknown}, {@code row_not_launchable} and {@code spec_unreadable}, creating
 * nothing on a refusal and storing the section as the {@code epic_row} source on bound.
 */
@EnableGeneratorController
@DisplayName("Epic row source read")
class EpicRowSourceReadTest {

    private static final Instant AT = Instant.parse("2026-12-14T09:00:00Z");
    private static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);
    private static final String SECTION = "## Section: the staged row";

    @TempDir
    Path base;

    private LockTransaction lock;
    private LockManager locks;
    private String projectId;
    private String epicId;
    private JournalScope workspace;
    private PendingEntryStore pending;
    private EntryId entryId;

    @BeforeEach
    void setUp() throws IOException {
        lock = LockDoubles.holdingEverything();
        locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(lock).anyTimes();
        replay(locks);
        var suffix = Generators.integers(1_000, 999_999).next();
        projectId = "project-" + suffix;
        epicId = "epic-" + suffix;
        workspace = JournalScope.workspace(base, projectId);
        Files.createDirectories(workspace.journalFile().getParent());
        Files.createDirectories(workspace.resolve(PendingEntryStore.DIRECTORY));
        pending = new PendingEntryStore(workspace);
        entryId = new EntryId("ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE - 1).next()));
        PendingEntryRecord pendingRecord = PendingEntryRecord.builder()
                .entryId(entryId)
                .kind(PendingEntryRecord.Kind.PLAN)
                .createdAt(AT)
                .updatedAt(AT)
                .bootstrap(PendingEntryRecord.Bootstrap.builder()
                        .state("start.open").callStack(List.of()).facts("{}").options("{}").build())
                .build();
        inTransaction(write -> {
            pending.create(write, pendingRecord, SourceManifest.empty());
            return null;
        });
    }

    private <T> T inTransaction(Function<ScopeTransaction, T> work) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            var write = ScopeTransaction.open(transaction, workspace, event -> {
            }, CLOCK);
            var result = work.apply(write);
            write.commit();
            return result;
        }
    }

    private EpicQueueStore queueStore(String epic) throws IOException {
        var directory = base.resolve("epics").resolve(epic);
        Files.createDirectories(directory);
        return new EpicQueueStore(directory, LockKey.epic(base, projectId, epic), locks);
    }

    private static String planId(String marker) {
        return marker + Generators.integers(1_000, 999_999).next();
    }

    private static EpicQueueRow createRow(EpicQueueStore store, String planId, List<String> prereqs,
            EpicQueueRow.@Nullable Held held) {
        return store.create(position -> EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(planId)
                .ordinal("PLAN-" + planId)
                .position(position)
                .status(EpicQueueRow.Status.STAGED)
                .held(held)
                .prerequisites(prereqs)
                .declaredSurface(new EpicQueueRow.DeclaredSurface(List.of("f.java"), List.of()))
                .specSection("surface-check")
                .doneWhen("the row is read by the start from an epic row")
                .stagedAt(AT)
                .updatedAt(AT)
                .build());
    }

    private Facts parsedFacts(String planId) {
        return Facts.builder().claimSections(Map.of(planId, ClaimSectionState.PARSED)).build();
    }

    private EpicRowSourceRead.Result read(EpicQueueStore store, String planId, Facts facts) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            var write = ScopeTransaction.open(transaction, workspace, event -> {
            }, CLOCK);
            var result = EpicRowSourceRead.read(store, planId, epicId, facts, SECTION, AT, pending, write,
                    entryId);
            if (result instanceof EpicRowSourceRead.Bound) {
                write.commit();
            }
            return result;
        }
    }

    @Test
    @DisplayName("refuses row_unknown for no row and for a row of another epic")
    void rowUnknown() throws Exception {
        var store = queueStore(epicId);
        var otherStore = queueStore("other-" + epicId);
        var planId = planId("plan-");
        createRow(otherStore, planId, List.of(), null);

        var missing = assertInstanceOf(EpicRowSourceRead.Refused.class, read(store, planId("none-"), Facts.builder()
                .build()), "a missing row is refused");
        var foreign = assertInstanceOf(EpicRowSourceRead.Refused.class, read(store, planId,
                parsedFacts(planId)), "a row of another epic is refused");

        assertAll("the row_unknown refusals",
                () -> assertEquals(EpicRowSourceRead.ROW_UNKNOWN, missing.reason(),
                        "a missing row is row_unknown"),
                () -> assertEquals(EpicRowSourceRead.ROW_UNKNOWN, foreign.reason(),
                        "a row of another epic is row_unknown"),
                () -> assertTrue(pending.readSources(entryId).orElseThrow().sources().isEmpty(),
                        "a refusal stores no source"));
    }

    @Test
    @DisplayName("refuses row_not_launchable for every negative of deliverable 2")
    void rowNotLaunchable() throws Exception {
        var store = queueStore(epicId);
        var heldId = planId("held-");
        createRow(store, heldId, List.of(), new EpicQueueRow.Held("operator", AT));
        var prereqId = planId("prereq-");
        createRow(store, prereqId, List.of(), null);
        var waitingId = planId("waiting-");
        createRow(store, waitingId, List.of(prereqId), null);
        var unrecordedId = planId("unrecorded-");
        createRow(store, unrecordedId, List.of(prereqId), null);

        var heldResult = assertInstanceOf(EpicRowSourceRead.Refused.class, read(store, heldId,
                parsedFacts(heldId)), "a held row is refused");
        var prereqResult = assertInstanceOf(EpicRowSourceRead.Refused.class, read(store, waitingId,
                parsedFacts(waitingId)), "a prerequisite not shipped is refused");
        store.replace(store.read(prereqId).orElseThrow().withStatus(EpicQueueRow.Status.MERGED, AT));
        var unrecordedResult = assertInstanceOf(EpicRowSourceRead.Refused.class, read(store, unrecordedId,
                parsedFacts(unrecordedId)), "an unrecorded landing is refused");
        var unanalysedId = planId("unanalysed-");
        createRow(store, unanalysedId, List.of(prereqId), null);
        var unanalysedFacts = Facts.builder().claimSections(Map.of(unanalysedId, ClaimSectionState.PARSED))
                .landings(Map.of(prereqId, new LandingState(true, false, true))).build();
        var unanalysedResult = assertInstanceOf(EpicRowSourceRead.Refused.class, read(store, unanalysedId,
                unanalysedFacts), "an unanalysed landing is refused");
        var pendingRecutId = planId("recut-");
        createRow(store, pendingRecutId, List.of(prereqId), null);
        var recutFacts = Facts.builder().claimSections(Map.of(pendingRecutId, ClaimSectionState.PARSED))
                .landings(Map.of(prereqId, new LandingState(true, true, false))).build();
        var recutResult = assertInstanceOf(EpicRowSourceRead.Refused.class, read(store, pendingRecutId,
                recutFacts), "a pending re-cut is refused");

        assertAll("the row_not_launchable refusals",
                () -> assertEquals(EpicRowSourceRead.ROW_NOT_LAUNCHABLE, heldResult.reason(),
                        "the held row is not launchable"),
                () -> assertEquals("operator", heldResult.detail(),
                        "the refusal names the hold the row has"),
                () -> assertEquals("prerequisite_not_shipped", prereqResult.detail(),
                        "the refusal names what the row waits for"),
                () -> assertEquals(EpicRowSourceRead.ROW_NOT_LAUNCHABLE, prereqResult.reason(),
                        "the unshipped prerequisite row is not launchable"),
                () -> assertEquals(EpicRowSourceRead.ROW_NOT_LAUNCHABLE, unrecordedResult.reason(),
                        "the unrecorded landing row is not launchable"),
                () -> assertEquals(EpicRowSourceRead.ROW_NOT_LAUNCHABLE, unanalysedResult.reason(),
                        "the unanalysed landing row is not launchable"),
                () -> assertEquals(EpicRowSourceRead.ROW_NOT_LAUNCHABLE, recutResult.reason(),
                        "the pending re-cut row is not launchable"),
                () -> assertTrue(pending.readSources(entryId).orElseThrow().sources().isEmpty(),
                        "the refusals store no source"));
    }

    @Test
    @DisplayName("refuses spec_unreadable for each parse state other than parsed")
    void specUnreadable() throws Exception {
        var store = queueStore(epicId);
        var unreadableId = planId("unreadable-");
        createRow(store, unreadableId, List.of(), null);
        var absentId = planId("absent-");
        createRow(store, absentId, List.of(), null);

        var lockCandidate = planId("locked-");
        createRow(store, lockCandidate, List.of(), null);
        var nonStaged = planId("running-");
        createRow(store, nonStaged, List.of(), null);
        store.replace(store.read(nonStaged).orElseThrow().withStatus(EpicQueueRow.Status.RUNNING, AT));
        var lockedFacts = Facts.builder().claimSections(Map.of(lockCandidate, ClaimSectionState.PARSED))
                .lockedPlanIds(Set.of(lockCandidate)).build();
        var locked = assertInstanceOf(EpicRowSourceRead.Refused.class, read(store, lockCandidate, lockedFacts),
                "a held lock is refused");
        var running = assertInstanceOf(EpicRowSourceRead.Refused.class, read(store, nonStaged,
                parsedFacts(nonStaged)), "a non-staged row is refused");

        var unreadable = assertInstanceOf(EpicRowSourceRead.Refused.class, read(store, unreadableId,
                Facts.builder().claimSections(Map.of(unreadableId, ClaimSectionState.UNREADABLE)).build()),
                "an unreadable section is refused");
        var absent = assertInstanceOf(EpicRowSourceRead.Refused.class, read(store, absentId, Facts.builder()
                .build()), "an absent section is refused");

        assertAll("the spec_unreadable refusals",
                () -> assertEquals(EpicRowSourceRead.SPEC_UNREADABLE, unreadable.reason(),
                        "the unreadable section is spec_unreadable"),
                () -> assertEquals(EpicRowSourceRead.SPEC_UNREADABLE, absent.reason(),
                        "the absent section is spec_unreadable"),
                () -> assertEquals(EpicRowSourceRead.ROW_NOT_LAUNCHABLE, locked.reason(),
                        "the held lock is not launchable"),
                () -> assertEquals(EpicRowSourceRead.ROW_NOT_LAUNCHABLE, running.reason(),
                        "the non-staged row is not launchable"),
                () -> assertTrue(pending.readSources(entryId).orElseThrow().sources().isEmpty(),
                        "the refusals store no source"));
    }

    @Test
    @DisplayName("names for each refusal the reason its row is held with, or one that holds nothing")
    void holdReasonIsOneOfTheTwoLists() throws Exception {
        var store = queueStore(epicId);
        var heldId = planId("held-");
        createRow(store, heldId, List.of(), new EpicQueueRow.Held(EpicEndedPlanReaction.PREREQUISITE_ENDED, AT));
        var waitingId = planId("waiting-");
        createRow(store, waitingId, List.of(planId("prereq-")), null);
        var unreadableId = planId("unreadable-");
        createRow(store, unreadableId, List.of(), null);

        var held = refusedRead(store, heldId, parsedFacts(heldId));
        var waiting = refusedRead(store, waitingId, parsedFacts(waitingId));
        var locked = refusedRead(store, unreadableId, Facts.builder().lockedPlanIds(Set.of(unreadableId)).build());
        var existing = refusedRead(store, unreadableId,
                Facts.builder().existingPlanIds(Set.of(unreadableId)).build());
        var unreadable = refusedRead(store, unreadableId, Facts.builder()
                .claimSections(Map.of(unreadableId, ClaimSectionState.UNREADABLE)).build());
        var unknown = refusedRead(store, planId("none-"), Facts.builder().build());

        assertAll("the reason each refusal is reported with",
                () -> assertEquals(Collections.nCopies(4, EpicRowSourceRead.ROW_NOT_LAUNCHABLE),
                        List.of(held.holdReason(), waiting.holdReason(), locked.holdReason(), existing.holdReason()),
                        "a row that waits is not launchable"),
                () -> assertEquals(EpicRowSourceRead.SPEC_UNREADABLE, unreadable.holdReason(),
                        "an unreadable section holds its row"),
                () -> assertTrue(RefusedStartHolds.REASONS.containsAll(List.of(waiting.holdReason(),
                        unreadable.holdReason())), "a row is held with either of the two"),
                () -> assertTrue(RefusedStartHolds.HOLDS_NOTHING.contains(unknown.holdReason()),
                        "a missing row is named as holding nothing"));
    }

    private EpicRowSourceRead.Refused refusedRead(EpicQueueStore store, String planId, Facts facts) {
        return assertInstanceOf(EpicRowSourceRead.Refused.class, read(store, planId, facts),
                "the read of the row is refused");
    }

    @Test
    @DisplayName("a launchable row with a parsed section is bound and stores epic-row.md of kind epic_row")
    void boundStoresSource() throws Exception {
        var store = queueStore(epicId);
        var planId = planId("plan-");
        createRow(store, planId, List.of(), null);

        var result = assertInstanceOf(EpicRowSourceRead.Bound.class, read(store, planId, parsedFacts(planId)),
                "the launchable row with a parsed section is bound");

        var sources = pending.readSources(entryId).orElseThrow();
        var source = sources.source(EpicRowSourceRead.SOURCE_ID).orElseThrow();
        var storedFile = pending.sourcesDirectory(entryId).resolve(EpicRowSourceRead.SOURCE_FILE);
        assertAll("the bound read",
                () -> assertEquals(planId, result.planId(), "the bound answer names the plan"),
                () -> assertEquals(SECTION, result.specSection(),
                        "the bound answer carries the staged section content"),
                () -> assertEquals("surface-check", result.sectionAnchor(),
                        "the bound answer names the staged section anchor"),
                () -> assertEquals(SourceManifest.Kind.EPIC_ROW, source.kind(),
                        "the source is of kind epic_row"),
                () -> assertEquals(EpicRowSourceRead.SOURCE_FILE, source.files().getFirst().path(),
                        "the source file is epic-row.md"),
                () -> assertEquals(SECTION, Files.readString(storedFile),
                        "the source file is written with the staged section"),
                () -> assertEquals(sources, result.sources(), "the answer carries the stored manifest"),
                () -> assertEquals(1, sources.sources().size(), "the manifest holds the one source"));
    }
}
