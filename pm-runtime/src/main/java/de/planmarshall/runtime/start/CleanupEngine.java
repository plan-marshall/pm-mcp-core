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
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.CleanupEvent;
import de.planmarshall.core.store.CleanupEvent.Channel;
import de.planmarshall.core.store.CleanupEvent.Event;
import de.planmarshall.core.store.CleanupEvent.Item;
import de.planmarshall.core.store.CleanupJournal;
import de.planmarshall.core.store.CleanupJournal.JobState;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.MetricsCodec;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ReportId;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StoreSnapshot;
import de.planmarshall.core.store.UsageAggregateRow;
import de.planmarshall.core.store.UsageAggregateRowStore;

/**
 * The deletion engine of the one cleanup (Timeouts &amp; Budgets § One Cleanup; Store Schemas § Audit Log, Store
 * deletions): it deletes the checked items of a job in the state {@code deleting}, one by one, each in a transaction of
 * the item's scope under its lock, appending the item's {@code deleted} event (or {@code delete_failed} with its reason,
 * and the job continues) and, for an item actually removed, the audit record {@code cleanup_deleted} (category
 * {@code store}; kind, id, project where it has one, job id, channel and size). An item no longer due when its turn
 * comes is skipped with the {@code deleted} event carrying {@code no_longer_due}; a read report {@code epic.ended} or
 * {@code plan.ended} whose epic or plan has a store again by then is such an item ({@link EndReportProof}), because the
 * report is the proof that the end was reported. A stop or crash resumes from the
 * journal: an item that already carries a terminal outcome is never processed twice.
 * <p>
 * The item kinds are the logs of ended work ({@code job_log}: the raw logs of settled jobs in the project and machine
 * job stores, the job records and the records of a plan or epic staying), the machine stores of archived plans and
 * epics replaced by their tombstones after their usage aggregate rows, the machine store of an unenrolled project
 * ({@code unenrolled_project}, whole, {@code store.json} removed last so a cut deletion stays resumable; its plans' and
 * epics' usage aggregate rows are preserved before its store is removed), and read reports through the journaled
 * rewrite. A deletion's audit record is handed over before its journal event, and a job log's or an unenrolled
 * project store's audit record before its irreversibly removed files.
 *
 * @since 0.1
 */
public final class CleanupEngine {

    private static final String NO_LONGER_DUE = "no_longer_due";
    private static final String STORE_REFUSAL = "store_refusal";
    private static final String METRICS = "metrics.json";

    private final Path base;
    private final LockManager locks;
    private final AuditSink auditSink;
    private final Clock clock;
    private final CleanupJournal journal;
    private final ReportJournal reports;
    private final UsageAggregateRowStore usage;
    private final PlanDeletion plans;
    private final EpicDeletion epics;

    /**
     * @param base      the base directory of the runtime
     * @param locks     the lock manager of the runtime
     * @param auditSink where the deletion records are handed over
     * @param clock     the clock of the deletion events
     */
    public CleanupEngine(Path base, LockManager locks, AuditSink auditSink, Clock clock) {
        this(base, locks, auditSink, clock, new CleanupJournal(base, clock), new ReportJournal(base, clock),
                new UsageAggregateRowStore(base, clock));
    }

    /**
     * @param base      the base directory of the runtime
     * @param locks     the lock manager of the runtime
     * @param auditSink where the deletion records are handed over
     * @param clock     the clock of the deletion events
     * @param journal   the cleanup journal
     * @param reports   the report journal
     * @param usage     the usage aggregate store
     */
    CleanupEngine(Path base, LockManager locks, AuditSink auditSink, Clock clock, CleanupJournal journal,
            ReportJournal reports, UsageAggregateRowStore usage) {
        this.base = Objects.requireNonNull(base, "base").toAbsolutePath().normalize();
        this.locks = Objects.requireNonNull(locks, "locks");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.journal = Objects.requireNonNull(journal, "journal");
        this.reports = Objects.requireNonNull(reports, "reports");
        this.usage = Objects.requireNonNull(usage, "usage");
        this.plans = new PlanDeletion(this.base, this.locks, this.usage, this.auditSink, this.clock);
        this.epics = new EpicDeletion(this.base, this.locks, this.usage, this.auditSink, this.clock);
    }

    /**
     * Deletes the pending items of every job in the state {@code deleting}, in the order of the job's items. An item
     * that fails records {@code delete_failed} and the next item is processed.
     *
     * @param at the instant of the deletion attempt
     * @return how many items were processed in this call
     */
    public int run(Instant at) {
        Objects.requireNonNull(at, "at");
        var processed = 0;
        for (var job : journal.fold().jobs()) {
            if (job.state() != JobState.DELETING) {
                continue;
            }
            for (var item : job.items()) {
                if (job.unchecked().contains(item.ref()) || job.terminal().contains(item.ref())) {
                    continue;
                }
                processed++;
                deleteItem(job, item, at);
            }
        }
        return processed;
    }

    private void deleteItem(CleanupJournal.Job job, Item item, Instant at) {
        var scopeLock = scopeLock(item);
        try (var transaction = locks.openTransaction()) {
            if (scopeLock != null) {
                transaction.acquire(scopeLock);
            }
            transaction.acquire(journal.lockKey());
            var current = journal.fold(transaction);
            var currentJob = current.job(job.jobId()).orElse(null);
            if (currentJob == null || currentJob.state() != JobState.DELETING
                    || currentJob.unchecked().contains(item.ref())
                    || currentJob.terminal().contains(item.ref())) {
                return;
            }
            try {
                switch (item.ref().kind()) {
                    case JOB_LOG -> deleteJobLog(transaction, currentJob, item);
                    case UNENROLLED_PROJECT -> deleteUnenrolled(transaction, currentJob, item, at);
                    case PLAN -> apply(transaction, currentJob, item, plans.delete(transaction, currentJob, item, at));
                    case EPIC -> apply(transaction, currentJob, item, epics.delete(transaction, currentJob, item, at));
                    case REPORT -> deleteReport(transaction, currentJob, item, at);
                }
            } catch (StoreRefusal | UncheckedIOException failure) {
                recordFailed(transaction, currentJob, item, reasonOf(failure));
            }
        }
    }

    private @Nullable LockKey scopeLock(Item item) {
        return switch (item.ref().kind()) {
            case JOB_LOG -> {
                var projectId = item.ref().projectId();
                var jobId = JobId.parse(item.ref().id()).orElse(null);
                if (jobId == null) {
                    yield null;
                }
                var store = projectId == null ? JobRecordStore.ofMachine(base)
                        : JobRecordStore.ofProject(base, projectId);
                Optional<JobRecord> job;
                try {
                    job = store.read(jobId);
                } catch (StoreRefusal | UncheckedIOException _) {
                    yield store.lockKey(new JobRecord.Scope(
                            projectId == null ? JobRecord.Scope.Type.MACHINE : JobRecord.Scope.Type.WORKSPACE, null));
                }
                yield job.map(value -> store.lockKey(value.scope())).orElse(null);
            }
            case UNENROLLED_PROJECT -> {
                var projectId = item.ref().projectId();
                yield projectId == null ? null : new ProjectStore(base, projectId).lockKey();
            }
            case PLAN -> {
                var projectId = item.ref().projectId();
                if (projectId == null) {
                    yield null;
                }
                try {
                    yield new ProjectStore(base, projectId).planScope(item.ref().id()).lockKey();
                } catch (IllegalArgumentException _) {
                    yield null;
                }
            }
            case EPIC -> {
                var projectId = item.ref().projectId();
                if (projectId == null) {
                    yield null;
                }
                try {
                    yield LockKey.epic(base, projectId, item.ref().id());
                } catch (IllegalArgumentException _) {
                    yield null;
                }
            }
            case REPORT -> null;
        };
    }

    private void apply(LockTransaction transaction, CleanupJournal.Job job, Item item, DeletionResult result) {
        switch (result) {
            case DeletionResult.Deleted(long sizeBytes) -> recordDeleted(transaction, job, item, null, sizeBytes);
            case DeletionResult.NoLongerDue _ -> recordDeleted(transaction, job, item, NO_LONGER_DUE, 0);
            case DeletionResult.Failed(String reason) -> recordFailed(transaction, job, item, reason);
        }
    }

    private void deleteJobLog(LockTransaction transaction, CleanupJournal.Job job, Item item) {
        var projectId = item.ref().projectId();
        var jobId = JobId.parse(item.ref().id()).orElse(null);
        if (jobId == null) {
            recordDeleted(transaction, job, item, NO_LONGER_DUE, 0);
            return;
        }
        var store = projectId == null ? JobRecordStore.ofMachine(base)
                : JobRecordStore.ofProject(base, projectId);
        Optional<JobRecord> found;
        try {
            found = store.read(jobId);
        } catch (StoreRefusal | UncheckedIOException e) {
            recordFailed(transaction, job, item, reasonOf(e));
            return;
        }
        if (found.isEmpty() || !found.get().status().isSettled() || found.get().endedAt() == null) {
            recordDeleted(transaction, job, item, NO_LONGER_DUE, 0);
            return;
        }
        var log = store.logPath(jobId);
        if (!Files.isRegularFile(log, LinkOption.NOFOLLOW_LINKS)) {
            recordDeleted(transaction, job, item, NO_LONGER_DUE, 0);
            return;
        }
        long size;
        try {
            size = Files.size(log);
            auditDeleted(job, item, size);
            Files.delete(log);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException e) {
            recordFailed(transaction, job, item, reasonOf(e));
            return;
        }
        appendDeleted(transaction, job, item, null);
    }

    private void deleteReport(LockTransaction transaction, CleanupJournal.Job job, Item item, Instant at) {
        ReportId id;
        try {
            id = new ReportId(item.ref().id());
        } catch (IllegalArgumentException _) {
            recordDeleted(transaction, job, item, NO_LONGER_DUE, 0);
            return;
        }
        ReportJournal.Removed removed = null;
        String failure = null;
        try (var inner = locks.openTransaction()) {
            inner.acquire(reports.lockKey());
            reports.recoverRewrite(inner);
            var readableRead = reports.fold(inner).report(id).filter(report -> !report.unread());
            // since the check, the reading was taken back and repeated, which keeps the report for its full time, or the
            // store of the end came back into question: its report stays the proof of the end
            if (readableRead.filter(report -> !isDue(report, item, at)
                    || EndReportProof.stands(base, report.kind(), report.from())).isEmpty()) {
                if (readableRead.isPresent()) {
                    auditDeleted(job, item, item.sizeBytes());
                }
                try {
                    removed = reports.removeRead(inner, auditSink, job.jobId(), List.of(id));
                    // cui-rewrite:disable InvalidExceptionUsageRecipe
                } catch (RuntimeException e) {
                    failure = reasonOf(e);
                }
            }
        }
        if (failure != null) {
            recordFailed(transaction, job, item, failure);
            return;
        }
        if (removed == null || removed.reportIds().isEmpty()) {
            recordDeleted(transaction, job, item, NO_LONGER_DUE, 0);
        } else {
            appendDeleted(transaction, job, item, null);
        }
    }

    private static boolean isDue(ReportJournal.Report report, Item item, Instant at) {
        var readAt = report.readAt();
        return readAt != null && readAt.plus(item.durationDays(), ChronoUnit.DAYS).isBefore(at);
    }

    private void deleteUnenrolled(LockTransaction transaction, CleanupJournal.Job job, Item item, Instant at) {
        var projectId = item.ref().projectId();
        if (projectId == null) {
            recordDeleted(transaction, job, item, NO_LONGER_DUE, 0);
            return;
        }
        var store = new ProjectStore(base, projectId);
        var identity = store.readIdentity();
        if (!(identity instanceof ProjectStore.Present(var present)) || present.unenrolledAt() == null) {
            recordDeleted(transaction, job, item, NO_LONGER_DUE, 0);
            return;
        }
        if (!present.unenrolledAt().plus(item.durationDays(), ChronoUnit.DAYS).isBefore(at)) {
            recordDeleted(transaction, job, item, NO_LONGER_DUE, 0);
            return;
        }
        var aggregateFailure = preserveUnenrolledUsage(projectId, store);
        if (aggregateFailure != null) {
            recordFailed(transaction, job, item, aggregateFailure);
            return;
        }
        long size;
        try {
            size = size(store.root());
            auditDeleted(job, item, size);
            deleteTree(store.root());
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException e) {
            recordFailed(transaction, job, item, reasonOf(e));
            return;
        }
        appendDeleted(transaction, job, item, null);
    }

    private @Nullable String preserveUnenrolledUsage(String projectId, ProjectStore store) {
        var failure = aggregateDirectory(store, store.directory(ProjectStore.Directory.ARCHIVE), projectId, true);
        if (failure == null) {
            failure = aggregateDirectory(store, store.directory(ProjectStore.Directory.PLANS), projectId, true);
        }
        if (failure == null) {
            failure = aggregateDirectory(store, store.directory(ProjectStore.Directory.EPICS), projectId, false);
        }
        return failure;
    }

    // java:S135 and java:S3776 do not apply: one flat scan over the archived plans or epics; a non-metrics entry or
    // empty aggregate skips its entry and each unreadable input returns its refusal.
    @SuppressWarnings({"java:S135", "java:S3776"})
    private @Nullable String aggregateDirectory(ProjectStore store, Path root, String projectId, boolean plan) {
        if (Files.notExists(root, LinkOption.NOFOLLOW_LINKS)) {
            return null;
        }
        List<Path> directories;
        try (var entries = Files.list(root)) {
            directories = entries.filter(path -> Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)).sorted().toList();
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException e) {
            return ArchiveDeletion.reasonOf(e);
        }
        for (var directory : directories) {
            var id = directory.getFileName().toString();
            if (!LockKey.isIdentifier(id)) {
                continue;
            }
            var metricsFile = directory.resolve(METRICS);
            if (!Files.isRegularFile(metricsFile, LinkOption.NOFOLLOW_LINKS)) {
                continue;
            }
            var content = StoreSnapshot.read(metricsFile).content();
            if (content.isEmpty()) {
                continue;
            }
            MetricsCodec.Document document;
            try {
                document = MetricsCodec.read(metricsFile, content.get());
                // cui-rewrite:disable InvalidExceptionUsageRecipe
            } catch (StoreRefusal _) {
                return STORE_REFUSAL;
            }
            List<UsageAggregateRow> rows;
            try {
                rows = UsageAggregateRow.fromMetrics(document.taskRows(), projectId, plan ? id : null,
                        plan ? null : id, clock.instant());
                // cui-rewrite:disable InvalidExceptionUsageRecipe
            } catch (IllegalArgumentException _) {
                return STORE_REFUSAL;
            }
            if (rows.isEmpty()) {
                continue;
            }
            var failure = appendAggregate(store, rows);
            if (failure != null) {
                return failure;
            }
        }
        return null;
    }

    private @Nullable String appendAggregate(ProjectStore store, List<UsageAggregateRow> rows) {
        try (var inner = locks.openTransaction()) {
            inner.acquire(store.lockKey());
            inner.acquire(usage.lockKey());
            usage.appendMissing(inner, auditSink, rows);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException _) {
            return "usage_aggregate_failed";
        }
        return null;
    }

    private void recordDeleted(LockTransaction transaction, CleanupJournal.Job job, Item item,
            @Nullable String reason, long auditSize) {
        if (reason == null) {
            auditDeleted(job, item, auditSize);
        }
        appendDeleted(transaction, job, item, reason);
    }

    private void auditDeleted(CleanupJournal.Job job, Item item, long auditSize) {
        auditSink.append(AuditEvent.cleanupDeleted(item.ref().kind().wireName(), item.ref().id(),
                item.ref().projectId(), job.jobId().value(), channel(job), auditSize));
    }

    private void appendDeleted(LockTransaction transaction, CleanupJournal.Job job, Item item,
            @Nullable String reason) {
        journal.append(transaction, auditSink, CleanupEvent.builder()
                .formatVersion(CleanupEvent.FORMAT_VERSION)
                .event(Event.DELETED)
                .jobId(job.jobId())
                .at(clock.instant())
                .ref(item.ref())
                .reason(reason)
                .build());
    }

    private void recordFailed(LockTransaction transaction, CleanupJournal.Job job, Item item, String reason) {
        journal.append(transaction, auditSink, CleanupEvent.builder()
                .formatVersion(CleanupEvent.FORMAT_VERSION)
                .event(Event.DELETE_FAILED)
                .jobId(job.jobId())
                .at(clock.instant())
                .ref(item.ref())
                .reason(reason)
                .build());
    }

    private static String channel(CleanupJournal.Job job) {
        var channel = job.channel();
        return (channel == null ? Channel.CLI : channel).wireName();
    }

    private static String reasonOf(Exception failure) {
        if (failure instanceof StoreRefusal) {
            return STORE_REFUSAL;
        }
        if (failure instanceof UncheckedIOException unchecked && unchecked.getCause() instanceof IOException cause) {
            return reasonOf(cause);
        }
        if (failure instanceof AccessDeniedException) {
            return "access_denied";
        }
        if (failure instanceof NoSuchFileException) {
            return "not_found";
        }
        if (failure instanceof IOException) {
            return "io_failure";
        }
        return "unexpected_failure";
    }

    private static long size(Path root) throws IOException {
        if (Files.notExists(root, LinkOption.NOFOLLOW_LINKS)) {
            return 0;
        }
        try (var paths = Files.walk(root)) {
            long total = 0;
            for (var path : paths.toList()) {
                if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                    total += Files.size(path);
                }
            }
            return total;
        }
    }

    /**
     * Removes the directory tree without following a link out of it: every entry but {@code store.json} is removed
     * first (links as links, their targets untouched), then {@code store.json}, then the root directory, so a cut
     * deletion keeps the store's identity and stays resumable.
     */
    private static void deleteTree(Path root) throws IOException {
        if (Files.notExists(root, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        var identity = root.resolve(ProjectStore.IDENTITY_FILE);
        List<Path> all;
        try (var paths = Files.walk(root)) {
            all = paths.sorted(Comparator.reverseOrder()).toList();
        }
        for (var path : all) {
            if (!path.equals(root) && !path.equals(identity)) {
                Files.deleteIfExists(path);
            }
        }
        Files.deleteIfExists(identity);
        Files.deleteIfExists(root);
    }
}
