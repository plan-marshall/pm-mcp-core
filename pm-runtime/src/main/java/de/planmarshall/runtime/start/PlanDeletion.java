/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.ArchiveTombstone;
import de.planmarshall.core.store.AtomicStoreFile;
import de.planmarshall.core.store.CleanupEvent;
import de.planmarshall.core.store.CleanupJournal;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LessonClaimEnd;
import de.planmarshall.core.store.LessonStore;
import de.planmarshall.core.store.MetricsCodec;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StoreSnapshot;
import de.planmarshall.core.store.UsageAggregateRow;
import de.planmarshall.core.store.UsageAggregateRowStore;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;

/**
 * The deletion of an archived plan (Timeouts &amp; Budgets § One Cleanup; Filesystem Layout § Plan &amp; Epic
 * Archives): before its first file is removed, what its metrics rows used is added to the machine's usage aggregate,
 * then its archived directory {@code archive/<plan_id>/} is replaced by the tombstone {@code archive/<plan_id>/deleted.json}
 * ({@code plan_id}, title, outcome, when it ended, {@code deleted_at}, {@code job_id}), so the directory holds only the
 * tombstone, the id stays taken and the report detail resolves to its deletion with the date.
 * <p>
 * The aggregate rows are written before the first file and not written again when rows of the plan are already stored,
 * so a stop between the aggregate and the deletion leaves the plan deletable again without changing the figures. An
 * archived plan with an undischarged owed item is never selected and is refused {@code no_longer_due} when its turn
 * comes, and so is a plan a lesson is still claimed by, until the recovery ended the claim by the plan's record. A plan
 * whose record says more about its lessons than its outcome does (it landed before it ended otherwise, or it is open
 * whether its files were written) also stays while a lesson of the project cannot be read, because that lesson may be its
 * own and the tombstone names the outcome alone.
 *
 * @since 0.1
 */
public final class PlanDeletion {

    private static final String TOMBSTONE = "deleted.json";
    private static final String METRICS = "metrics.json";
    private static final String STORE_REFUSAL = "store_refusal";

    private final Path base;
    private final LockManager locks;
    private final UsageAggregateRowStore usage;
    private final AuditSink auditSink;
    private final Clock clock;

    /**
     * @param base      the base directory of the runtime
     * @param locks     the lock manager of the runtime
     * @param usage     the usage aggregate store
     * @param auditSink where the record of a journal tail repair of the aggregate is handed over
     * @param clock     the clock of the tombstone and the aggregate rows
     */
    public PlanDeletion(Path base, LockManager locks, UsageAggregateRowStore usage, AuditSink auditSink,
            Clock clock) {
        this.base = Objects.requireNonNull(base, "base").toAbsolutePath().normalize();
        this.locks = Objects.requireNonNull(locks, "locks");
        this.usage = Objects.requireNonNull(usage, "usage");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Deletes the archived plan of the item, in the caller's transaction, which holds the plan lock and the cleanup
     * journal's leaf key.
     *
     * @param transaction the transaction of the deletion
     * @param job         the cleanup job the item belongs to
     * @param item        the plan item
     * @param at          the instant of the deletion attempt
     * @return what happened to the plan
     */
    // java:S3776 does not apply: the deletion is the specification's sequence of preconditions and one result each.
    @SuppressWarnings("java:S3776")
    DeletionResult delete(LockTransaction transaction, CleanupJournal.Job job,
            CleanupEvent.Item item, Instant at) {
        var projectId = item.ref().projectId();
        if (projectId == null) {
            return new DeletionResult.NoLongerDue();
        }
        var planId = item.ref().id();
        ProjectStore store;
        try {
            store = new ProjectStore(base, projectId);
        } catch (IllegalArgumentException _) {
            return new DeletionResult.NoLongerDue();
        }
        var archive = store.directory(ProjectStore.Directory.ARCHIVE).resolve(planId);
        if (Files.notExists(archive, LinkOption.NOFOLLOW_LINKS)
                || !Files.isDirectory(archive, LinkOption.NOFOLLOW_LINKS)) {
            return new DeletionResult.NoLongerDue();
        }
        try {
            if (ArchiveDeletion.holdsOnlyTombstone(archive)) {
                return alreadyDeleted(archive, job);
            }
        } catch (IOException e) {
            return new DeletionResult.Failed(ArchiveDeletion.reasonOf(e));
        }
        var statusFile = archive.resolve("mcp").resolve("status.json");
        var status = readStatus(statusFile);
        if (status.state() == StatusState.UNREADABLE) {
            return new DeletionResult.Failed(STORE_REFUSAL);
        }
        if (status.status() != null) {
            var present = status.status();
            if (!isEnded(present) || ArchiveDeletion.hasUndischargedOwed(present)) {
                return new DeletionResult.NoLongerDue();
            }
        }
        if (!item.endedAt().plus(item.durationDays(), ChronoUnit.DAYS).isBefore(at)) {
            return new DeletionResult.NoLongerDue();
        }
        try {
            // How the plan ended decides about its lessons, and the tombstone does not keep a landing before that end
            var lessons = new LessonStore(JournalScope.lessons(base, projectId));
            if (!lessons.claimedBy(planId).isEmpty()) {
                return new DeletionResult.NoLongerDue();
            }
            // Only here would the tombstone say less than the status, so only here an unreadable lesson holds the plan
            if (status.status() != null && LessonClaimEnd.saysMoreThanItsOutcome(status.status())
                    && !lessons.claims().unreadable().isEmpty()) {
                return new DeletionResult.Failed(STORE_REFUSAL);
            }
        } catch (StoreRefusal | UncheckedIOException _) {
            return new DeletionResult.Failed(STORE_REFUSAL);
        }
        var title = status.status() != null ? status.status().title() : item.title();
        var outcome = status.status() != null && status.status().outcome() != null
                ? status.status().outcome().wireName() : item.outcome();
        var endedAt = status.status() != null ? status.status().updatedAt() : item.endedAt();
        if (outcome == null) {
            return new DeletionResult.NoLongerDue();
        }
        var aggregateFailure = writeAggregate(projectId, planId, archive);
        if (aggregateFailure != null) {
            return aggregateFailure;
        }
        var size = ArchiveDeletion.sizeOf(archive, TOMBSTONE);
        try {
            var tombstone = ArchiveTombstone.write(ArchiveTombstone.plan(planId, title, outcome, endedAt,
                    clock.instant(), job.jobId().value()));
            var file = new AtomicStoreFile(archive.resolve(TOMBSTONE), store.planScope(planId).lockKey());
            ArchiveDeletion.replaceByTombstone(archive, statusFile, () -> file.write(transaction, tombstone));
        } catch (IOException e) {
            return new DeletionResult.Failed(ArchiveDeletion.reasonOf(e));
        } catch (IllegalArgumentException _) {
            return new DeletionResult.Failed("unexpected_failure");
        }
        return new DeletionResult.Deleted(size);
    }

    private static DeletionResult alreadyDeleted(Path archive, CleanupJournal.Job job) {
        var tombstoneFile = archive.resolve(TOMBSTONE);
        var content = StoreSnapshot.read(tombstoneFile).content();
        if (content.isEmpty()) {
            return new DeletionResult.NoLongerDue();
        }
        try {
            var tombstone = ArchiveTombstone.read(tombstoneFile, content.get());
            return tombstone.jobId().equals(job.jobId().value()) ? new DeletionResult.Deleted(0)
                    : new DeletionResult.NoLongerDue();
        } catch (StoreRefusal _) {
            return new DeletionResult.Failed(STORE_REFUSAL);
        }
    }

    private @Nullable DeletionResult writeAggregate(String projectId, String planId, Path archive) {
        var metricsFile = archive.resolve(METRICS);
        var content = StoreSnapshot.read(metricsFile).content();
        if (content.isEmpty()) {
            return null;
        }
        MetricsCodec.Document document;
        try {
            document = MetricsCodec.read(metricsFile, content.get());
        } catch (StoreRefusal _) {
            return new DeletionResult.Failed(STORE_REFUSAL);
        }
        var rows = UsageAggregateRow.fromMetrics(document.taskRows(), projectId, planId,
                null, clock.instant());
        if (rows.isEmpty()) {
            return null;
        }
        try (var inner = locks.openTransaction()) {
            inner.acquire(new ProjectStore(base, projectId).planScope(planId).lockKey());
            inner.acquire(usage.lockKey());
            usage.appendMissing(inner, auditSink, rows);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException _) {
            return new DeletionResult.Failed("usage_aggregate_failed");
        }
        return null;
    }

    private static boolean isEnded(WorkflowStatus status) {
        return WorkflowStatus.TERMINAL_PHASES.contains(status.phase()) && status.outcome() != null;
    }

    private enum StatusState {
        ABSENT, PRESENT, UNREADABLE
    }

    private record StatusRead(StatusState state, @Nullable WorkflowStatus status) {
    }

    private static StatusRead readStatus(Path file) {
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
            return new StatusRead(StatusState.ABSENT, null);
        }
        var content = StoreSnapshot.read(file).content();
        if (content.isEmpty()) {
            return new StatusRead(StatusState.ABSENT, null);
        }
        try {
            return new StatusRead(StatusState.PRESENT, WorkflowStatusCodec.read(file, content.get()));
        } catch (StoreRefusal _) {
            return new StatusRead(StatusState.UNREADABLE, null);
        }
    }
}
