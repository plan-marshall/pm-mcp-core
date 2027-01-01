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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PlanLocation;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StoreSnapshot;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;

/**
 * Ended work of a project (Runtime &amp; Interaction Model § Ended Work): the plans and epics that ended, newest first
 * by a stable cursor, each with its outcome, its end instant and its completion address. A plan or epic the cleanup
 * deleted (its tombstone {@code deleted.json}) is left out of every page and the cursor skips it. Nothing is written
 * and nothing is stored; the list is derived on read.
 * <p>
 * Ended plans are read from the archive through {@link PlanLocation} and their archived status; ended epics from the
 * epic scope's status ({@code terminal_reason}) and the epic header's {@code archived_at}, which the caller reads. An
 * epic the release of its project ended, or an integrity abort, has no {@code archived_at}: its ledger is not touched,
 * so its end instant is the one its machine status turned terminal at.
 *
 * @since 0.1
 */
public final class EndedWork {

    /**
     * One ended plan read from the archive.
     *
     * @param planId  the plan id
     * @param outcome the plan outcome's wire name
     * @param endedAt when the plan ended
     * @param deleted whether the cleanup deleted it (a tombstone marks the archive entry)
     * @since 0.1
     */
    @Builder
    public record PlanEnd(String planId, String outcome, Instant endedAt, boolean deleted) {

        /** @throws NullPointerException if a component is {@code null} */
        public PlanEnd {
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(outcome, "outcome");
            Objects.requireNonNull(endedAt, "endedAt");
        }
    }

    /**
     * One ended epic read from its status and header.
     *
     * @param epicId         the epic id
     * @param terminalReason the epic's terminal reason; {@code null} while it has none
     * @param endedAt        when the epic ended: the header's {@code archived_at}, or where the header has none the
     *                       instant its machine status turned terminal; {@code null} while it has not ended
     * @param deleted        whether the cleanup deleted it (its tombstone)
     * @since 0.1
     */
    @Builder
    public record EpicEnd(String epicId, @Nullable String terminalReason, @Nullable Instant endedAt,
    boolean deleted) {

        /** @throws NullPointerException if the epic id is {@code null} */
        public EpicEnd {
            Objects.requireNonNull(epicId, "epicId");
        }
    }

    /**
     * One ended item of the list.
     *
     * @param kind              {@code plan} or {@code epic}
     * @param id                the plan or epic id
     * @param outcome           the plan outcome or the epic terminal reason
     * @param endedAt           when the item ended
     * @param completionAddress the address of its completion detail
     * @since 0.1
     */
    @Builder
    public record Item(String kind, String id, String outcome, Instant endedAt, String completionAddress) {
    }

    /**
     * The key of the last delivered item: its end instant, kind and id, the sort key of the list.
     *
     * @param endedAt when the item ended
     * @param kind    {@code plan} or {@code epic}
     * @param id      the plan or epic id
     * @since 0.1
     */
    public record Cursor(Instant endedAt, String kind, String id) {

        /** @throws NullPointerException if a component is {@code null} */
        public Cursor {
            Objects.requireNonNull(endedAt, "endedAt");
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(id, "id");
        }

        /**
         * @param item an ended item
         * @return the cursor key of that item
         */
        public static Cursor of(Item item) {
            return new Cursor(item.endedAt(), item.kind(), item.id());
        }
    }

    /**
     * One page of ended work.
     *
     * @param entries    the ended items of the page, newest first
     * @param nextCursor the cursor of the last delivered item; the input cursor when the page is empty, and
     *                   {@code null} only when the input cursor and the returned page are both empty
     * @param complete   whether the page reaches the end of the list
     * @since 0.1
     */
    public record Page(List<Item> entries, @Nullable Cursor nextCursor, boolean complete) {

        /** Copies the entries. */
        public Page {
            entries = List.copyOf(Objects.requireNonNull(entries, "entries"));
        }
    }

    private EndedWork() {
    }

    /**
     * Derives the ended list, newest first by end instant and then by kind and id, leaving every tombstoned plan and
     * epic out.
     *
     * @param plans the ended plans read from the archive
     * @param epics the ended epics read from their status and header
     * @return the items newest first
     * @throws NullPointerException if a list or entry is {@code null}
     */
    public static List<Item> items(List<PlanEnd> plans, List<EpicEnd> epics) {
        Objects.requireNonNull(plans, "plans");
        Objects.requireNonNull(epics, "epics");
        var items = new ArrayList<Item>();
        for (var plan : plans) {
            Objects.requireNonNull(plan, "plans[]");
            if (plan.deleted()) {
                continue;
            }
            items.add(new Item("plan", plan.planId(), plan.outcome(), plan.endedAt(),
                    "/api/v1/plans/" + plan.planId() + "/completion"));
        }
        for (var epic : epics) {
            Objects.requireNonNull(epic, "epics[]");
            if (epic.deleted() || epic.terminalReason() == null || epic.endedAt() == null) {
                continue;
            }
            items.add(new Item("epic", epic.epicId(), epic.terminalReason(), epic.endedAt(),
                    "/api/v1/epics/" + epic.epicId() + "/completion"));
        }
        items.sort(Comparator.comparing(Item::endedAt).reversed()
                .thenComparing(Item::kind)
                .thenComparing(Item::id));
        return List.copyOf(items);
    }

    /**
     * Answers one page of the ended items after the cursor key of the last delivered item: an end instant, kind and
     * id. Items sorted before the cursor are already delivered; a tombstoned item is absent from the list and shifts no
     * delivered key, so an item ending between pages is not repeated and a tombstone appearing between pages skips
     * nothing.
     *
     * @param items  the ended items, newest first
     * @param cursor the cursor of the last delivered item; {@code null} for the first page
     * @param limit  the largest number of items a page holds, at least 1
     * @return the page
     * @throws IllegalArgumentException if the limit is below 1
     */
    public static Page page(List<Item> items, @Nullable Cursor cursor, int limit) {
        Objects.requireNonNull(items, "items");
        if (limit < 1) {
            throw new IllegalArgumentException("The page limit is at least 1: " + limit);
        }
        var after = cursor == null ? items : items.stream().filter(item -> afterCursor(item, cursor)).toList();
        var page = after.stream().limit(limit).toList();
        var next = page.isEmpty() ? cursor : Cursor.of(page.getLast());
        return new Page(page, next, page.size() == after.size());
    }

    private static boolean afterCursor(Item item, Cursor cursor) {
        var byEnd = item.endedAt().compareTo(cursor.endedAt());
        if (byEnd != 0) {
            return byEnd < 0;
        }
        var byKind = item.kind().compareTo(cursor.kind());
        if (byKind != 0) {
            return byKind > 0;
        }
        return item.id().compareTo(cursor.id()) > 0;
    }

    /**
     * Reads the project's ended plans from the archive: every archive entry is located through {@link PlanLocation};
     * an archived plan's status yields its outcome and end instant, a deleted one is flagged as deleted.
     *
     * @param base      the runtime base directory
     * @param projectId the project id
     * @return the ended plans
     * @throws UncheckedIOException if the archive directory cannot be listed
     */
    public static List<PlanEnd> archivedPlans(Path base, String projectId) {
        var store = new ProjectStore(base, projectId);
        var archive = store.directory(ProjectStore.Directory.ARCHIVE);
        if (!Files.exists(archive)) {
            return List.of();
        }
        List<String> ids;
        try (Stream<Path> entries = Files.list(archive)) {
            ids = entries.filter(Files::isDirectory).map(path -> path.getFileName().toString()).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException("The archive directory cannot be listed: " + archive, e);
        }
        var location = new PlanLocation(store);
        var ended = new ArrayList<PlanEnd>();
        for (var id : ids) {
            switch (location.locate(id)) {
                case PlanLocation.Deleted(_) -> ended.add(new PlanEnd(id, "deleted", Instant.EPOCH, true));
                case PlanLocation.Archived(Path directory) -> readArchived(directory, id).ifPresent(ended::add);
                case PlanLocation.Unreadable(var refusal) -> throw new UncheckedIOException(
                        new IOException("The plan location cannot be read: " + id, refusal));
                case PlanLocation.Fault(_, _) -> throw new UncheckedIOException(
                        new IOException("The plan exists both live and archived: " + id));
                case PlanLocation.Live(_) -> {
                    // a live plan is no entry of the archive list
                }
                case PlanLocation.Absent(), PlanLocation.EpicLive _, PlanLocation.EpicArchived _,
                        PlanLocation.EpicDeleted _, PlanLocation.EpicUnreadable _ -> {
                    // an absent plan is no entry of the archive list; an epic-owned id is no plan either
                }
            }
        }
        return List.copyOf(ended);
    }

    private static Optional<PlanEnd> readArchived(Path directory, String planId) {
        var statusFile = directory.resolve("mcp").resolve("status.json");
        if (!Files.isRegularFile(statusFile)) {
            return Optional.empty();
        }
        try {
            var content = StoreSnapshot.read(statusFile).content();
            if (content.isEmpty()) {
                return Optional.empty();
            }
            var status = WorkflowStatusCodec.read(statusFile, content.get());
            if (status.outcome() == null) {
                return Optional.empty();
            }
            return Optional.of(new PlanEnd(planId, status.outcome().wireName(), status.updatedAt(), false));
        } catch (StoreRefusal | UncheckedIOException | IllegalArgumentException e) {
            throw new UncheckedIOException(new IOException("The archived status cannot be read: " + statusFile, e));
        }
    }

    /**
     * Reads the project's ended epics from their status ({@code terminal_reason}) and the header's {@code archived_at}.
     * Where the header has none, as for a released epic and one aborted for a breach, the end instant is read from the
     * status itself: the instant it entered its terminal state.
     *
     * @param base       the runtime base directory
     * @param projectId  the project id
     * @param archivedAt looks up the epic header's {@code archived_at} for an epic id; empty where the header has
     *                   none
     * @return the ended epics, each with its end instant
     */
    public static List<EpicEnd> endedEpics(Path base, String projectId,
            Function<String, Optional<Instant>> archivedAt) {
        Objects.requireNonNull(archivedAt, "archivedAt");
        var store = new ProjectStore(base, projectId);
        var epics = store.directory(ProjectStore.Directory.EPICS);
        if (!Files.exists(epics)) {
            return List.of();
        }
        List<String> ids;
        try (Stream<Path> entries = Files.list(epics)) {
            ids = entries.filter(Files::isDirectory).map(path -> path.getFileName().toString()).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException("The epics directory cannot be listed: " + epics, e);
        }
        var ended = new ArrayList<EpicEnd>();
        for (var id : ids) {
            var tombstone = epics.resolve(id).resolve("deleted.json");
            if (Files.exists(tombstone)) {
                ended.add(new EpicEnd(id, null, null, true));
                continue;
            }
            Optional<WorkflowStatus> status;
            try {
                status = new WorkflowStatusStore(JournalScope.epic(base, projectId, id)).read();
            } catch (StoreRefusal | UncheckedIOException | IllegalArgumentException e) {
                throw new UncheckedIOException(new IOException("The epic status cannot be read: " + id, e));
            }
            if (status.isPresent() && status.get().terminalReason() != null) {
                var terminal = status.get();
                ended.add(new EpicEnd(id, terminal.terminalReason(),
                        archivedAt.apply(id).orElseGet(terminal::phaseEnteredAt), false));
            }
        }
        return List.copyOf(ended);
    }
}
