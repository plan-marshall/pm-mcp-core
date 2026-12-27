/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * Ended work: the plans and epics that ended, newest first by stable cursor; a tombstoned plan or epic is left out of
 * every page and the cursor skips it; nothing is written and the list is the same after a restart.
 */
@EnableGeneratorController
@DisplayName("Ended work")
class EndedWorkTest {

    private static final Instant T0 = Instant.parse("2026-10-29T08:00:00Z");

    private static String newPlanId() {
        return "plan-" + WorkflowGenerators.identifiers(4, 12).next().toLowerCase(Locale.ROOT);
    }

    private static List<String> newPlanIds(int count) {
        var ids = new LinkedHashSet<String>();
        while (ids.size() < count) {
            ids.add(newPlanId());
        }
        return List.copyOf(ids);
    }

    private static String newEpicId() {
        return "epic-" + WorkflowGenerators.identifiers(4, 12).next().toLowerCase(Locale.ROOT);
    }

    private static EndedWork.PlanEnd plan(String id, String outcome, Instant endedAt) {
        return new EndedWork.PlanEnd(id, outcome, endedAt, false);
    }

    private static EndedWork.EpicEnd epic(String id, String terminalReason, Instant archivedAt) {
        return new EndedWork.EpicEnd(id, terminalReason, archivedAt, false);
    }

    @Test
    @DisplayName("plans and epics are listed newest first with outcome, end instant and completion address")
    void endedPlansAndEpicsAreListedNewestFirst() {
        var plans = List.of(plan("plan-old", "merged", T0), plan("plan-new", "no_change", T0.plusSeconds(60)));
        var epics = List.of(epic("epic-new", "completed", T0.plusSeconds(120)),
                epic("epic-not-ended", null, null));

        var items = EndedWork.items(plans, epics);

        assertAll(
                () -> assertEquals(List.of("epic-new", "plan-new", "plan-old"),
                        items.stream().map(EndedWork.Item::id).toList(), "the ended work is newest first"),
                () -> assertEquals("completed", items.getFirst().outcome(), "the epic carries its terminal reason"),
                () -> assertEquals(T0.plusSeconds(120), items.getFirst().endedAt(),
                        "the epic carries its archived at instant"),
                () -> assertEquals("/api/v1/plans/plan-new/completion", items.get(1).completionAddress(),
                        "the plan names its completion address"),
                () -> assertFalse(items.stream().anyMatch(item -> "epic-not-ended".equals(item.id())),
                        "an epic without terminal reason and archive is not listed"));
    }

    @Test
    @DisplayName("pages in order with a stable cursor and the same list after a restart")
    void pagesInOrderWithStableCursor() {
        var plans = new ArrayList<EndedWork.PlanEnd>();
        for (var i = 0; i < 5; i++) {
            plans.add(plan("plan-" + i, "merged", T0.plusSeconds(i)));
        }
        var items = EndedWork.items(plans, List.of());

        var first = EndedWork.page(items, null, 2);
        var second = EndedWork.page(items, first.nextCursor(), 2);
        var third = EndedWork.page(items, second.nextCursor(), 2);

        assertAll(
                () -> assertEquals(2, first.entries().size(), "the first page holds two ended plans"),
                () -> assertFalse(first.complete(), "the first page does not reach the end"),
                () -> assertEquals(2, second.entries().size(), "the second page holds two ended plans"),
                () -> assertEquals(1, third.entries().size(), "the third page holds the last ended plan"),
                () -> assertTrue(third.complete(), "the third page reaches the end"),
                () -> assertEquals(items, EndedWork.items(plans, List.of()), "the list is the same after a restart"));
    }

    @Test
    @DisplayName("an item that ends between two pages is not repeated before the cursor key")
    void itemEndingBetweenPagesIsNotRepeated() {
        var ids = newPlanIds(4);
        var firstId = ids.get(0);
        var secondId = ids.get(1);
        var thirdId = ids.get(2);
        var insertedId = ids.get(3);
        var items = EndedWork.items(List.of(plan(firstId, "merged", T0.plusSeconds(10)),
                plan(secondId, "merged", T0.plusSeconds(20)),
                plan(thirdId, "merged", T0.plusSeconds(30))), List.of());
        var first = EndedWork.page(items, null, 2);
        var inserted = new ArrayList<EndedWork.PlanEnd>();
        inserted.add(plan(insertedId, "merged", T0.plusSeconds(40)));
        inserted.add(plan(firstId, "merged", T0.plusSeconds(10)));
        inserted.add(plan(secondId, "merged", T0.plusSeconds(20)));
        inserted.add(plan(thirdId, "merged", T0.plusSeconds(30)));
        var changed = EndedWork.items(inserted, List.of());

        var second = EndedWork.page(changed, first.nextCursor(), 2);

        assertAll("the cursor key does not repeat an item after an insertion at the front",
                () -> assertEquals(List.of(thirdId, secondId), first.entries().stream()
                        .map(EndedWork.Item::id).toList(), "the first page is newest first"),
                () -> assertEquals(List.of(firstId), second.entries().stream().map(EndedWork.Item::id).toList(),
                        "the second page continues after the cursor key"));
    }

    @Test
    @DisplayName("a tombstone appearing between pages skips no entry after the cursor key")
    void tombstoneBetweenPagesSkipsNothing() {
        var ids = newPlanIds(4);
        var firstId = ids.get(0);
        var secondId = ids.get(1);
        var thirdId = ids.get(2);
        var fourthId = ids.get(3);
        var items = EndedWork.items(List.of(plan(firstId, "merged", T0.plusSeconds(10)),
                plan(secondId, "merged", T0.plusSeconds(20)),
                plan(thirdId, "merged", T0.plusSeconds(30)),
                plan(fourthId, "merged", T0.plusSeconds(40))), List.of());
        var first = EndedWork.page(items, null, 2);
        var withTombstone = EndedWork.items(List.of(
                plan(firstId, "merged", T0.plusSeconds(10)),
                plan(secondId, "merged", T0.plusSeconds(20)),
                plan(thirdId, "merged", T0.plusSeconds(30)),
                new EndedWork.PlanEnd(fourthId, "merged", T0.plusSeconds(40), true)), List.of());

        var second = EndedWork.page(withTombstone, first.nextCursor(), 2);

        assertAll("a tombstone before the cursor key skips no later entry",
                () -> assertEquals(List.of(fourthId, thirdId), first.entries().stream()
                        .map(EndedWork.Item::id).toList(), "the first page is newest first"),
                () -> assertEquals(List.of(secondId, firstId), second.entries().stream()
                                .map(EndedWork.Item::id).toList(),
                        "the second page returns the remaining ended plans"));
    }

    @Test
    @DisplayName("a tombstoned plan and epic are absent from every page and the cursor skips them")
    void tombstonedItemsAreAbsent() {
        var ids = newPlanIds(3);
        var firstId = ids.get(0);
        var secondId = ids.get(1);
        var deletedPlanId = ids.get(2);
        var epicId = newEpicId();
        var deletedEpicId = newEpicId();
        var plans = List.of(plan(firstId, "merged", T0.plusSeconds(10)),
                new EndedWork.PlanEnd(deletedPlanId, "merged", T0.plusSeconds(20), true),
                plan(secondId, "merged", T0.plusSeconds(30)));
        var epics = List.of(epic(epicId, "completed", T0.plusSeconds(40)),
                new EndedWork.EpicEnd(deletedEpicId, "completed", T0.plusSeconds(50), true));

        var items = EndedWork.items(plans, epics);

        assertAll("a tombstoned plan and epic are absent from the list",
                () -> assertEquals(List.of(epicId, secondId, firstId),
                        items.stream().map(EndedWork.Item::id).toList(),
                        "a tombstoned plan and epic are absent from the list"),
                () -> assertEquals(new EndedWork.Cursor(T0.plusSeconds(10), "plan", firstId),
                        EndedWork.page(items, null, 10).nextCursor(),
                        "the cursor is the key of the last delivered item"));
    }

    @Test
    @DisplayName("reads archived plans and ended epics from the stores and skips tombstones")
    void readsArchiveAndEpicsFromStores(@TempDir Path base) throws Exception {
        var projectId = "project-fixture";
        var store = new ProjectStore(base, projectId);
        var archive = store.directory(ProjectStore.Directory.ARCHIVE);
        var archivedPlan = archive.resolve("plan-archived").resolve("mcp").resolve("status.json");
        Files.createDirectories(archivedPlan.getParent());
        Files.write(archivedPlan, WorkflowStatusCodec.write(WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN).scopeId("plan-archived").phase("completed").state("plan.ended")
                .outcome(PlanOutcome.MERGED).callStack(List.of()).policyCounters(Map.of())
                .waiverRequests(List.of()).retryCounters(RetryCounters.empty()).activeJobs(Map.of())
                .activeTasks(Map.of()).createdAt(T0).phaseEnteredAt(T0).updatedAt(T0.plusSeconds(5))
                .retained(Map.of()).build()));
        var deletedPlan = archive.resolve("plan-deleted");
        Files.createDirectories(deletedPlan);
        Files.writeString(deletedPlan.resolve("deleted.json"), "{}");

        var epicStatus = JournalScope.epic(base, projectId, "epic-ended").resolve("status.json");
        Files.createDirectories(epicStatus.getParent());
        Files.write(epicStatus, WorkflowStatusCodec.write(WorkflowStatus.builder()
                .scopeType(JournalScopeType.EPIC).scopeId("epic-ended").phase("epic").state("epic.archived")
                .terminalReason("completed").callStack(List.of()).policyCounters(Map.of())
                .waiverRequests(List.of()).retryCounters(RetryCounters.empty()).activeJobs(Map.of())
                .activeTasks(Map.of()).createdAt(T0).phaseEnteredAt(T0).updatedAt(T0)
                .retained(Map.of()).build()));
        var epicDeleted = JournalScope.epic(base, projectId, "epic-deleted").pathBase();
        Files.createDirectories(epicDeleted);
        Files.writeString(epicDeleted.resolve("deleted.json"), "{}");
        var epicOpen = JournalScope.epic(base, projectId, "epic-open").resolve("status.json");
        Files.createDirectories(epicOpen.getParent());
        Files.write(epicOpen, WorkflowStatusCodec.write(WorkflowStatus.builder()
                .scopeType(JournalScopeType.EPIC).scopeId("epic-open").phase("epic").state("epic.running")
                .callStack(List.of()).policyCounters(Map.of()).waiverRequests(List.of())
                .retryCounters(RetryCounters.empty()).activeJobs(Map.of()).activeTasks(Map.of())
                .createdAt(T0).phaseEnteredAt(T0).updatedAt(T0).retained(Map.of()).build()));

        var plans = EndedWork.archivedPlans(base, projectId);
        var epics = EndedWork.endedEpics(base, projectId,
                id -> "epic-ended".equals(id) ? Optional.of(T0.plusSeconds(20)) : Optional.empty());
        var items = EndedWork.items(plans, epics);

        assertAll(
                () -> assertEquals(2, plans.size(), "both the archived and the deleted plan are read"),
                () -> assertTrue(plans.stream().anyMatch(plan -> "plan-deleted".equals(plan.planId()) && plan.deleted()),
                        "the deleted archive entry is flagged as deleted"),
                () -> assertEquals("merged", plans.stream().filter(plan -> !plan.deleted()).findFirst()
                        .orElseThrow().outcome(), "the archived plan carries its outcome"),
                () -> assertEquals(2, epics.size(), "both the ended and the deleted epic are read"),
                () -> assertEquals(List.of("epic-ended", "plan-archived"),
                        items.stream().map(EndedWork.Item::id).toList(),
                        "the tombstones and the open epic stay out of the list"));
    }

    private static void writeEpicStatus(Path base, String projectId, String epicId, String terminalReason,
            Instant endedAt) throws IOException {
        var file = JournalScope.epic(base, projectId, epicId).resolve("status.json");
        Files.createDirectories(file.getParent());
        Files.write(file, WorkflowStatusCodec.write(WorkflowStatus.builder()
                .scopeType(JournalScopeType.EPIC).scopeId(epicId).phase("aborted").state("epic.aborted")
                .terminalReason(terminalReason).callStack(List.of()).policyCounters(Map.of())
                .waiverRequests(List.of()).retryCounters(RetryCounters.empty()).activeJobs(Map.of())
                .activeTasks(Map.of()).createdAt(T0).phaseEnteredAt(endedAt).updatedAt(endedAt)
                .retained(Map.of()).build()));
    }

    @Test
    @DisplayName("a released epic and one aborted for a breach are listed with the outcome and instant of their status")
    void epicsEndedWithoutAnArchiveAreListed(@TempDir Path base) throws Exception {
        var projectId = "project-" + WorkflowGenerators.identifiers(4, 12).next().toLowerCase(Locale.ROOT);
        var releasedAt = T0.plusSeconds(Generators.integers(100, 1_000).next());
        var abortedAt = releasedAt.plusSeconds(Generators.integers(1, 1_000).next());
        var archivedAt = abortedAt.plusSeconds(Generators.integers(1, 1_000).next());
        // the terminal reasons are the contract: what a release, an integrity abort and an archive write
        writeEpicStatus(base, projectId, "epic-released", "released", releasedAt);
        writeEpicStatus(base, projectId, "epic-aborted", "cancelled", abortedAt);
        writeEpicStatus(base, projectId, "epic-archived", "completed", T0);

        // only the archived epic has archived_at in its header; a release and an abort leave the ledger alone
        var items = EndedWork.items(List.of(), EndedWork.endedEpics(base, projectId,
                id -> "epic-archived".equals(id) ? Optional.of(archivedAt) : Optional.empty()));

        assertAll(
                () -> assertEquals(List.of("epic-archived", "epic-aborted", "epic-released"),
                        items.stream().map(EndedWork.Item::id).toList(), "every ended epic is listed, newest first"),
                () -> assertEquals(List.of("completed", "cancelled", "released"),
                        items.stream().map(EndedWork.Item::outcome).toList(), "each carries its outcome"),
                () -> assertEquals(List.of(archivedAt, abortedAt, releasedAt),
                        items.stream().map(EndedWork.Item::endedAt).toList(),
                        "control: an archived epic ends at archived_at"));
    }

    @Test
    @DisplayName("an invalid epic directory name is wrapped as a read failure")
    void invalidEpicDirectoryNameIsWrapped(@TempDir Path base) throws Exception {
        var projectId = "project-" + WorkflowGenerators.identifiers(4, 12).next()
                .toLowerCase(Locale.ROOT);
        var store = new ProjectStore(base, projectId);
        Files.createDirectories(store.directory(ProjectStore.Directory.EPICS).resolve("bad name"));

        var failure = assertThrows(UncheckedIOException.class,
                () -> EndedWork.endedEpics(base, projectId, id -> Optional.empty()),
                "The invalid epic directory is a read failure");

        assertTrue(failure.getMessage().contains("bad name"),
                "The read failure names the invalid epic directory");
    }

    @Test
    @DisplayName("deriving ended work writes no file")
    void derivingWritesNoFile(@TempDir Path base) throws Exception {
        var before = Files.list(base).map(path -> path.getFileName().toString()).sorted().toList();

        EndedWork.items(List.of(plan("plan-a", "merged", T0)), List.of(epic("epic-a", "completed", T0)));
        EndedWork.page(EndedWork.items(List.of(plan("plan-a", "merged", T0)), List.of()), null, 10);

        assertEquals(before, Files.list(base).map(path -> path.getFileName().toString()).sorted().toList(),
                "deriving ended work writes no file to the store");
    }
}
