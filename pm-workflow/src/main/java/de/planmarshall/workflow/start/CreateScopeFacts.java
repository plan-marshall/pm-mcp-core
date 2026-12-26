/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.start;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.CrossScopeReconciler.Reconciliation;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LessonId;
import de.planmarshall.core.store.MailboxDelivery;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ReferencesStore;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.SourceManifestCodec;
import de.planmarshall.core.store.TransactionId;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;

/**
 * What the sequence and the reconcilers of {@code start.create-scope} share: the live plans of a project with the
 * facts the later writes are derived from, the start of an epic queue row, and the audit record of a reconciliation
 * whose derived store is no journaled store.
 *
 * @since 0.1
 */
@UtilityClass
class CreateScopeFacts {

    /** The name of the capture-ref reconciliation in its audit record. */
    static final String CAPTURE_REF = "start.create-scope.capture-ref";

    /** The name of the epic-row reconciliation in its audit record. */
    static final String EPIC_ROW = "start.create-scope.epic-row";

    /** The name of the lesson-claim reconciliation in its audit record. */
    static final String LESSON_CLAIM = "start.create-scope.lesson-claim";

    /** The name of the reconciliation of the moved documents in its audit record. */
    static final String MOVED_DOCUMENTS = "start.create-scope.moved-documents";

    private static final String LESSON_PREFIX = "lesson-";
    private static final String LESSON_SUFFIX = ".md";

    /**
     * One live plan, read under its lock.
     *
     * @param planId      the plan
     * @param terminal    whether the plan's phase is terminal; its ref, row and claim are then not reconciled
     * @param createdAt   the plan's creation instant
     * @param epicId      {@code origin.epic_id} of the plan; {@code null} for a plan of no epic
     */
    @Builder
    record LivePlan(String planId, boolean terminal, Instant createdAt, @Nullable String epicId) {
    }

    /**
     * Reads the live plans of a project, each under its plan lock: a plan is live when its {@code mcp/status.json}
     * exists, and every other directory of {@code plans/} is not listed. Only the plan's record is read: the facts
     * one reconciler alone derives from ({@link #snapshotSha}, {@link #lessonOf}) are read by that reconciler, so a
     * store one of them cannot read stops no other.
     *
     * @param base        the base directory of the runtime
     * @param projectId   the project
     * @param lockManager the lock manager
     * @return the live plans in the order of their ids
     * @throws UncheckedIOException if the plans cannot be listed
     */
    static List<LivePlan> livePlans(Path base, String projectId, LockManager lockManager) {
        var plans = new ProjectStore(base, projectId).directory(ProjectStore.Directory.PLANS);
        if (!Files.isDirectory(plans, LinkOption.NOFOLLOW_LINKS)) {
            return List.of();
        }
        List<String> names;
        try (var children = Files.list(plans)) {
            names = children.filter(child -> Files.isDirectory(child, LinkOption.NOFOLLOW_LINKS))
                    .map(child -> child.getFileName().toString()).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException("The plans of project '%s' cannot be listed".formatted(projectId), e);
        }
        var live = new ArrayList<LivePlan>();
        for (var name : names) {
            scope(base, projectId, name).flatMap(scope -> read(scope, lockManager)).ifPresent(live::add);
        }
        return List.copyOf(live);
    }

    private static Optional<JournalScope> scope(Path base, String projectId, String name) {
        try {
            return Optional.of(JournalScope.plan(base, projectId, name));
        } catch (IllegalArgumentException _) {
            // A directory of plans/ whose name is no plan id is no plan
            return Optional.empty();
        }
    }

    private static Optional<LivePlan> read(JournalScope scope, LockManager lockManager) {
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(scope.lockKey());
            return new WorkflowStatusStore(scope).read().map(status -> livePlan(scope, status));
        }
    }

    private static LivePlan livePlan(JournalScope scope, WorkflowStatus status) {
        return LivePlan.builder().planId(scope.scopeId())
                .terminal(WorkflowStatus.TERMINAL_PHASES.contains(status.phase())).createdAt(status.createdAt())
                .epicId(MailboxDelivery.originEpicId(status).orElse(null)).build();
    }

    /**
     * Whether a plan is live and not terminal now. The caller holds the plan lock, so the answer holds for the write
     * it guards.
     *
     * @param scope the plan's scope
     * @return {@code true} if the plan's record exists and its phase is not terminal
     */
    static boolean running(JournalScope scope) {
        return new WorkflowStatusStore(scope).read()
                .filter(status -> !WorkflowStatus.TERMINAL_PHASES.contains(status.phase())).isPresent();
    }

    /**
     * {@code captured_changes.snapshot_sha} of a plan from local changes, read from its {@code references.json}. The
     * caller holds the plan lock.
     *
     * @param scope the plan's scope
     * @return the SHA, or empty for a plan without captured changes
     */
    static Optional<String> snapshotSha(JournalScope scope) {
        return new ReferencesStore(scope).snapshot()
                .flatMap(references -> Optional.ofNullable(references.capturedChanges()))
                .map(ReferencesRecord.CapturedChanges::snapshotSha);
    }

    /**
     * The lesson a plan was created from, read from the plan's source manifest: the file {@code lesson-<lesson_id>.md}
     * of its lesson source carries the id. The caller holds the plan lock.
     *
     * @param scope the plan's scope
     * @return the lesson, or empty for a plan no lesson started
     */
    static Optional<LessonId> lessonOf(JournalScope scope) {
        var file = scope.resolve("sources/" + SourceManifestCodec.FILE_NAME);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        byte[] document;
        try {
            document = Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UncheckedIOException("The source manifest of plan '%s' cannot be read".formatted(scope.scopeId()),
                    e);
        }
        return SourceManifestCodec.read(file, document).sources().stream()
                .filter(source -> source.kind() == SourceManifest.Kind.LESSON)
                .flatMap(source -> source.files().stream())
                .map(SourceManifest.SourceFile::path)
                .filter(path -> path.startsWith(LESSON_PREFIX) && path.endsWith(LESSON_SUFFIX))
                .map(path -> path.substring(LESSON_PREFIX.length(), path.length() - LESSON_SUFFIX.length()))
                .flatMap(id -> LessonId.parse(id).stream())
                .findFirst();
    }

    /**
     * The row of a plan as started: {@code running}, with the plan's creation instant as {@code started_at} and as the
     * instant of the update, so the sequence and the reconciler write the same row.
     *
     * @param row       the unstarted row
     * @param createdAt the plan's creation instant
     * @return the started row
     */
    static EpicQueueRow started(EpicQueueRow row, Instant createdAt) {
        return new EpicQueueRow(row.formatVersion(), row.planId(), row.ordinal(), row.position(), row.workstreamId(),
                EpicQueueRow.Status.RUNNING, row.held(), row.prerequisites(), row.declaredSurface(),
                row.specSection(), row.doneWhen(), row.intake(), row.followUp(), row.disposition(), row.origin(),
                row.promotedFrom(), row.stagedAt(), createdAt, createdAt);
    }

    /**
     * Starts the row of a plan where it is unstarted ({@code started_at: null}); a row that is started, and a row
     * that does not exist, is left as it is. The caller holds the epic lock.
     *
     * @param store     the queue store of the epic
     * @param planId    the plan
     * @param createdAt the plan's creation instant
     * @param before    run before the write, once it is decided: the reconciler appends its audit record here
     * @return whether the row was started by this call
     */
    static boolean startRow(EpicQueueStore store, String planId, Instant createdAt, Runnable before) {
        var row = store.read(planId);
        if (row.isEmpty() || row.get().startedAt() != null) {
            return false;
        }
        before.run();
        store.replace(started(row.get(), createdAt));
        return true;
    }

    /**
     * Appends the audit record of a reconciliation whose derived store is no journaled store (a git ref, a row of the
     * git-tracked ledger), before the write, so a write that happened has its record: a stop between the two leaves a
     * record without its write, which the next recovery applies and records again. The completion of moved documents
     * decides under its own checks and is recorded after it.
     *
     * @param auditSink      the audit sink
     * @param clock          the clock the record id is drawn from
     * @param reconciliation the reconciliation about to be applied
     */
    static void appendRecord(AuditSink auditSink, Clock clock, Reconciliation reconciliation) {
        Objects.requireNonNull(auditSink, "auditSink").append(AuditEvent.crossScopeReconciled(reconciliation.name(),
                reconciliation.store(), TransactionId.generate(clock).value()));
    }
}
