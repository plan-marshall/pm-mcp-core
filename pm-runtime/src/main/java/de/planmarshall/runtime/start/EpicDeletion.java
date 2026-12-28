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
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.MetricsCodec;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StoreSnapshot;
import de.planmarshall.core.store.UsageAggregateRow;
import de.planmarshall.core.store.UsageAggregateRowStore;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;

/**
 * The deletion of an archived epic's machine store (Timeouts &amp; Budgets § One Cleanup; Filesystem Layout § Plan &amp;
 * Epic Archives): before its first file is removed, what its metrics rows used is added to the machine's usage aggregate
 * with an {@code epic_id} row, then {@code epics/<epic_id>/} is replaced by the tombstone {@code epics/<epic_id>/deleted.json}
 * ({@code epic_id}, title, terminal reason, when it ended, {@code deleted_at}, {@code job_id}).
 * <p>
 * The aggregate rows are written before the first file and not written again when rows of the epic are already stored,
 * so a stop between the aggregate and the deletion leaves the epic deletable again without changing the figures. The
 * status is removed last, behind the tombstone, so a deletion that failed or stopped is due again.
 *
 * @since 0.1
 */
public final class EpicDeletion {

    private static final String TOMBSTONE = "deleted.json";
    private static final String METRICS = "metrics.json";
    private static final String STATUS = "status.json";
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
    public EpicDeletion(Path base, LockManager locks, UsageAggregateRowStore usage, AuditSink auditSink, Clock clock) {
        this.base = Objects.requireNonNull(base, "base").toAbsolutePath().normalize();
        this.locks = Objects.requireNonNull(locks, "locks");
        this.usage = Objects.requireNonNull(usage, "usage");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Deletes the archived epic's machine store in the caller's transaction, which holds the epic lock and the cleanup
     * journal's leaf key.
     *
     * @param transaction the transaction of the deletion
     * @param job         the cleanup job the item belongs to
     * @param item        the epic item
     * @param at          the instant of the deletion attempt
     * @return what happened to the epic's store
     */
    // java:S3776 does not apply: the deletion is the specification's sequence of preconditions and one result each.
    @SuppressWarnings("java:S3776")
    DeletionResult delete(LockTransaction transaction, CleanupJournal.Job job,
            CleanupEvent.Item item, Instant at) {
        var projectId = item.ref().projectId();
        if (projectId == null) {
            return new DeletionResult.NoLongerDue();
        }
        var epicId = item.ref().id();
        ProjectStore store;
        LockKey epicLock;
        try {
            store = new ProjectStore(base, projectId);
            epicLock = LockKey.epic(base, projectId, epicId);
        } catch (IllegalArgumentException _) {
            return new DeletionResult.NoLongerDue();
        }
        var directory = store.directory(ProjectStore.Directory.EPICS).resolve(epicId);
        if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)
                || !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            return new DeletionResult.NoLongerDue();
        }
        try {
            if (ArchiveDeletion.holdsOnlyTombstone(directory)) {
                return alreadyDeleted(directory, job);
            }
        } catch (IOException e) {
            return new DeletionResult.Failed(ArchiveDeletion.reasonOf(e));
        }
        var statusRead = readStatus(directory.resolve(STATUS));
        if (statusRead.state() == StatusState.UNREADABLE) {
            return new DeletionResult.Failed(STORE_REFUSAL);
        }
        var status = statusRead.status();
        if (status != null && status.terminalReason() == null) {
            return new DeletionResult.NoLongerDue();
        }
        if (!item.endedAt().plus(item.durationDays(), ChronoUnit.DAYS).isBefore(at)) {
            return new DeletionResult.NoLongerDue();
        }
        var title = item.title();
        var reason = status != null ? status.terminalReason() : item.outcome();
        var endedAt = status != null ? status.updatedAt() : item.endedAt();
        if (reason == null) {
            return new DeletionResult.NoLongerDue();
        }
        var aggregateFailure = writeAggregate(transaction, projectId, epicId, directory);
        if (aggregateFailure != null) {
            return aggregateFailure;
        }
        var size = ArchiveDeletion.sizeOf(directory, TOMBSTONE);
        try {
            var tombstone = ArchiveTombstone.write(ArchiveTombstone.epic(epicId, title, reason, endedAt,
                    clock.instant(), job.jobId().value()));
            var file = new AtomicStoreFile(directory.resolve(TOMBSTONE), epicLock);
            ArchiveDeletion.replaceByTombstone(directory, directory.resolve(STATUS),
                    () -> file.write(transaction, tombstone));
        } catch (IOException e) {
            return new DeletionResult.Failed(ArchiveDeletion.reasonOf(e));
        } catch (IllegalArgumentException _) {
            return new DeletionResult.Failed("unexpected_failure");
        }
        return new DeletionResult.Deleted(size);
    }

    private static DeletionResult alreadyDeleted(Path directory, CleanupJournal.Job job) {
        var tombstoneFile = directory.resolve(TOMBSTONE);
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

    private @Nullable DeletionResult writeAggregate(LockTransaction transaction, String projectId, String epicId,
            Path directory) {
        var metricsFile = directory.resolve(METRICS);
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
        var rows = UsageAggregateRow.fromMetrics(document.taskRows(), projectId, null,
                epicId, clock.instant());
        if (rows.isEmpty()) {
            return null;
        }
        try (var inner = locks.openTransaction()) {
            inner.acquire(LockKey.epic(base, projectId, epicId));
            inner.acquire(usage.lockKey());
            usage.appendMissing(inner, auditSink, rows);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException _) {
            return new DeletionResult.Failed("usage_aggregate_failed");
        }
        return null;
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
