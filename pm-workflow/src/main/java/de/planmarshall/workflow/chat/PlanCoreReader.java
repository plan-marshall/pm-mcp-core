/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.OutlineStore;
import de.planmarshall.core.store.OutlineStoreFile;
import de.planmarshall.core.store.PlanLocation;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.PlanTaskCodec;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskWriter;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.ReferencesStore;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.StoreSnapshot;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.chat.ChatContextSummary.Knows;

/**
 * Reads the core of a plan, running, pausing or paused, and of an ended plan from the plan's stores (State Catalogue,
 * the table of the pushed core: a plan; ended work).
 * <p>
 * Left out, because no store of the plan holds it: the holds beside the open decisions, the pull request's number and
 * state, and {@code since_last_turn}, which a turn's offer carries and not the core; of ended work the phases with
 * their durations.
 *
 * @since 0.1
 */
final class PlanCoreReader {

    /** The plan's description below its directory (Filesystem Layout). */
    static final String REQUEST = "request.md";

    private static final Pattern TASK_FILE = Pattern.compile("TASK-\\d{3,}\\.json");
    private static final String PLAN_URI = "pm://plan/%s";
    private static final String STATE = "/state";

    private final ChatCore.Stores stores;

    PlanCoreReader(ChatCore.Stores stores) {
        this.stores = stores;
    }

    /**
     * @param planId the plan
     * @return the reading of the plan; one line if the store holds no status of it
     */
    ChatCoreReading plan(String planId) {
        if (!ChatCore.Stores.isScopeId(planId)) {
            return missing(planId);
        }
        var scope = stores.planScope(planId);
        var status = new WorkflowStatusStore(scope).read();
        if (status.isEmpty()) {
            return missing(planId);
        }
        var uri = PLAN_URI.formatted(planId);
        var draft = ChatCoreReading.draft().line("Plan " + planId).member("Title", status.get().title());
        ChatCoreReading.start(scope.resolve(REQUEST)).ifPresent(
                description -> draft.text("Description", description, uri + "/request").knows(Knows.description()));
        state(status.get(), draft);
        deliverables(scope, uri, draft);
        var tasks = tasks(scope);
        draft.list("Tasks", uri + STATE, tasks.stream().map(task -> "%s [%s] %s".formatted(task.taskId(),
                task.status().wireName(), ChatCoreReading.oneLine(task.title()))).toList())
                .knows(Knows.tasks(tasks.size()));
        draft.list("Open decisions", uri + STATE, DecisionCoreReader.openQuestions(new QuestionLog(scope).read()));
        new ReferencesStore(scope).snapshot().ifPresent(references -> draft.line(
                "Footprint: %d declared files, %d realized files".formatted(references.declaredFiles().size(),
                        references.realizedFiles().size())));
        return draft.line("Read by URI: the outline %s/outline, a task %s/task/{task_id}, the narrative %s/history"
                .formatted(uri, uri, uri)).build();
    }

    /**
     * Adds the phase, the current state and the instance version of a plan, with what the role knows by them.
     *
     * @param status the plan's status
     * @param draft  the reading under construction
     */
    static void state(WorkflowStatus status, ChatCoreReading.Draft draft) {
        draft.member("Phase", status.phase()).member("Current state", status.state()).knows(Knows.phase(status.phase()));
        status.instanceVersionInForce().ifPresent(
                version -> draft.member("Instance version", version).knows(Knows.version(version)));
    }

    /**
     * @param planId the ended plan
     * @return the reading of the plan's archived record; one line if the plan did not end or its record is gone
     */
    ChatCoreReading ended(String planId) {
        if (!ChatCore.Stores.isScopeId(planId)) {
            return missing(planId);
        }
        return switch (new PlanLocation(stores.project()).locate(planId)) {
            case PlanLocation.Archived(var directory) -> ended(planId, directory);
            case PlanLocation.Live(var directory) -> ended(planId, directory);
            case PlanLocation.Deleted(_) -> ChatCoreReading.missing(
                    "The ended plan %s was deleted: its record is gone.".formatted(planId));
            case PlanLocation.Absent(), PlanLocation.EpicLive _, PlanLocation.EpicArchived _,
                    PlanLocation.EpicDeleted _ -> missing(planId);
            case PlanLocation.Unreadable(_), PlanLocation.Fault(_, _), PlanLocation.EpicUnreadable _ ->
                    ChatCoreReading.missing(
                            "The record of the ended plan %s cannot be read from the store.".formatted(planId));
        };
    }

    private ChatCoreReading ended(String planId, Path directory) {
        var scope = rebased(stores.planScope(planId), directory);
        var read = new WorkflowStatusStore(scope).read();
        var ending = read.map(WorkflowStatus::outcome).map(PlanOutcome::wireName);
        if (read.isEmpty() || ending.isEmpty()) {
            return ChatCoreReading.missing("The plan %s has not ended: it has no outcome in the store."
                    .formatted(planId));
        }
        var status = read.get();
        var outcome = ending.get();
        var uri = "pm://archive/%s/record".formatted(planId);
        return ChatCoreReading.draft().line("Ended plan " + planId).member("Title", status.title())
                .member("Outcome", outcome).member("Reason", status.terminalReason())
                .member("Created", status.createdAt()).member("Ended", status.updatedAt())
                .list("Decisions", uri, new DecisionLog(scope).read().records().stream()
                        .map(DecisionRecord::decisionId).distinct().toList())
                .list("Re-planning records", uri, status.replans().stream().map(ReplanRecord::replanId).toList())
                .line("Read by URI: the archived record " + uri).knows(Knows.archived(outcome)).build();
    }

    private static ChatCoreReading missing(String planId) {
        return ChatCoreReading.missing("The plan %s has no status in the store.".formatted(planId));
    }

    private static void deliverables(JournalScope scope, String uri, ChatCoreReading.Draft draft) {
        new OutlineStoreFile(scope).snapshot().ifPresent(outline -> draft.list("Deliverables", uri + "/outline",
                outline.current().outlineRecord().deliverables().stream()
                        .map(deliverable -> "D%d [%s] %s".formatted(deliverable.number(),
                                outline.status(deliverable.number()).map(OutlineStore.DeliveryStatus::wireName).orElse("unknown"),
                                ChatCoreReading.oneLine(deliverable.title())))
                        .toList()));
    }

    private static List<PlanTaskRecord> tasks(JournalScope scope) {
        var directory = scope.resolve(PlanTaskWriter.TASKS_DIRECTORY);
        List<Path> files;
        try (var entries = Files.list(directory)) {
            files = entries.filter(file -> Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
                    .filter(file -> TASK_FILE.matcher(file.getFileName().toString()).matches())
                    .sorted(Comparator.comparing((Path file) -> file.getFileName().toString().length())
                            .thenComparing(Comparator.naturalOrder()))
                    .toList();
        } catch (NoSuchFileException _) {
            return List.of();
        } catch (IOException e) {
            throw new UncheckedIOException("The tasks of the plan cannot be listed: " + directory, e);
        }
        var tasks = new ArrayList<PlanTaskRecord>();
        for (var file : files) {
            StoreSnapshot.read(file).content().ifPresent(document -> tasks.add(PlanTaskCodec.read(file, document)));
        }
        return tasks;
    }

    private static JournalScope rebased(JournalScope live, Path directory) {
        var base = live.pathBase();
        return JournalScope.builder().type(live.type()).scopeId(live.scopeId()).pathBase(directory)
                .journalFile(directory.resolve(base.relativize(live.journalFile())))
                .sidecarFile(directory.resolve(base.relativize(live.sidecarFile())))
                .ownedDirectories(List.of(directory)).lockKey(live.lockKey()).build();
    }
}
