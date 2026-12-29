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

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.NeedsOperatorSource;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.store.CleanupEvent;
import de.planmarshall.core.store.CleanupEvent.DurationSource;
import de.planmarshall.core.store.CleanupEvent.Item;
import de.planmarshall.core.store.CleanupEvent.ItemRef;
import de.planmarshall.core.store.CleanupJournal;
import de.planmarshall.core.store.CleanupJournal.JobState;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ProjectStoreIdentity;
import de.planmarshall.core.store.ReportEvent;
import de.planmarshall.core.store.ReportEventCodec;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StoreSnapshot;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.runtime.config.CleanupDuration;
import de.planmarshall.runtime.config.CleanupSettings;

/**
 * The due check of the one cleanup and the job formation (Timeouts &amp; Budgets § One Cleanup; Runtime Lifecycle §
 * Periodic Sweep): a sweep step after the residue steps that, in the first pass after the start and the first pass of
 * each new UTC day, computes the work history that is due and — when there are due items not yet in a job and no job is
 * open or postponed — forms one job fixed from then on, appends its {@code job} event and writes one report
 * {@code system.cleanup_due} from the machine with the counts per kind and the cleanup job as its detail.
 * <p>
 * An item is due when its end (an archived plan's or epic's last status write, a report's reading, a job's end, a
 * project's unenrolment) is older than its duration, taken from {@link CleanupSettings} (the project's own value for
 * plans, epics and project job logs; the machine's for machine job logs, reports and unenrolled projects);
 * {@code never} is never due. Never due are
 * live work, a pending entry, an unread report, a read report {@code epic.ended} or {@code plan.ended} whose epic or
 * plan still has the store its end can be repeated from ({@link EndReportProof}), an archived plan with an undischarged
 * owed item, a kept item and an item of an open, postponed or deleting job. Items that become due while a job is open
 * or postponed wait for the next job. A plan or epic whose deletion failed or stopped is due again until its tombstone
 * stands alone.
 * A remind whose {@code remind_at} has passed reopens as a new job of the same items with a new report.
 * <p>
 * An open job is offered to the {@code needs_operator} summary as the kind {@code cleanup_due} through
 * {@link NeedsOperatorSource}; a decided job contributes none.
 *
 * @since 0.1
 */
public final class CleanupCheck implements SweepStep, NeedsOperatorSource {

    private static final JsonFactory JSON = new JsonFactory();
    private static final String PROJECTS = "projects";
    private static final String MACHINE_CONFIG = "machine-config.json";
    private static final String LOCAL_CONFIG = "local-config.json";
    private static final String CLEANUP = "cleanup";
    private static final String CLEANUP_DETAIL = "/api/v1/system/cleanup";
    private static final Kind OWNED_KIND = Kind.CLEANUP_DUE;
    private static final List<String> CLEANUP_DURATION_KEYS = List.of("plans_after_days", "epics_after_days",
            "logs_after_days", "reports_after_days", "unenrolled_after_days");

    private final Path base;
    private final LockManager locks;
    private final AuditSink auditSink;
    private final CleanupJournal journal;
    private final ReportJournal reports;
    private final ReportSink reportSink;
    private final Settings settings;
    private final Object gate = new Object();
    private @Nullable LocalDate lastCheckedDay;

    /**
     * The cleanup settings the check reads: the resolved values of the machine's {@code machine-config.json} and the
     * project's {@code local-config.json}. A kind of the machine alone (a report, an unenrolled project) reads
     * {@link #machine()}.
     *
     * @since 0.1
     */
    public interface Settings {

        /**
         * @param projectId the project
         * @return the settings of that project, resolved over the machine's
         */
        CleanupSettings forProject(String projectId);

        /**
         * @return the machine's settings without a project's overrides
         */
        CleanupSettings machine();
    }

    /**
     * @param base       the base directory of the runtime
     * @param locks      the lock manager of the runtime
     * @param auditSink  where the record of a journal tail repair is handed over
     * @param clock      the clock of the journal events and of the report
     * @param reportSink where the {@code system.cleanup_due} report is handed over
     */
    public CleanupCheck(Path base, LockManager locks, AuditSink auditSink, Clock clock, ReportSink reportSink) {
        this(base, locks, auditSink, clock, reportSink, new CleanupJournal(base, clock), new ReportJournal(base, clock),
                new FileSettings(base));
    }

    /**
     * @param base       the base directory of the runtime
     * @param locks      the lock manager of the runtime
     * @param auditSink  where the record of a journal tail repair is handed over
     * @param clock      the clock of the journal events
     * @param reportSink where the {@code system.cleanup_due} report is handed over
     * @param journal    the cleanup journal the job is appended to
     * @param reports    the report journal whose read reports are candidates
     * @param settings   the settings the durations and their sources are read from
     */
    // java:S107 does not apply: the constructor takes the runtime seams one by one, as the sweep steps do.
    @SuppressWarnings("java:S107")
    CleanupCheck(Path base, LockManager locks, AuditSink auditSink, Clock clock, ReportSink reportSink,
            CleanupJournal journal, ReportJournal reports, Settings settings) {
        this.base = Objects.requireNonNull(base, "base").toAbsolutePath().normalize();
        this.locks = Objects.requireNonNull(locks, "locks");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        Objects.requireNonNull(clock, "clock");
        this.reportSink = Objects.requireNonNull(reportSink, "reportSink");
        this.journal = Objects.requireNonNull(journal, "journal");
        this.reports = Objects.requireNonNull(reports, "reports");
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    @Override
    public Name name() {
        return Name.CLEANUP_CHECK;
    }

    @Override
    public RecoveryStep.Outcome run(String projectId, Instant at) {
        Objects.requireNonNull(at, "at");
        var day = at.atZone(ZoneOffset.UTC).toLocalDate();
        synchronized (gate) {
            if (day.equals(lastCheckedDay)) {
                return new RecoveryStep.Outcome.Done("cleanup check: none");
            }
        }
        var opened = check(at);
        synchronized (gate) {
            lastCheckedDay = day;
        }
        return new RecoveryStep.Outcome.Done(opened
                .map(event -> "cleanup check: job %s opened with %d items"
                        .formatted(event.jobId().value(), event.items().size()))
                .orElse("cleanup check: none"));
    }

    /**
     * Computes the due items and forms a job where the rules say so; does not advance the daily gate.
     *
     * @param at the instant of the pass
     * @return the {@code job} event as appended; empty when no job was formed
     */
    Optional<CleanupEvent> check(Instant at) {
        Objects.requireNonNull(at, "at");
        CleanupEvent opened;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            var fold = journal.fold(transaction);
            if (fold.failingLine() != null) {
                throw new IllegalStateException("The cleanup journal holds a line that cannot be read: "
                        + fold.failingLine());
            }
            if (fold.jobs().stream().anyMatch(job -> blocksFormation(job, at))) {
                return Optional.empty();
            }
            var reopened = reopenedItems(fold, at);
            var items = reopened != null ? reopened : dueItems(at, fold);
            if (items.isEmpty()) {
                return Optional.empty();
            }
            opened = journal.openJob(transaction, auditSink, items);
        }
        writeReport(opened);
        return Optional.of(opened);
    }

    private static @Nullable List<Item> reopenedItems(CleanupJournal.Fold fold, Instant at) {
        var jobs = fold.jobs();
        CleanupJournal.Job expired = null;
        for (var index = 0; index < jobs.size(); index++) {
            var job = jobs.get(index);
            if (job.state() == JobState.POSTPONED && job.remindAt() != null && !job.remindAt().isAfter(at)
                    && !alreadyReopened(jobs, index, job)) {
                expired = job;
            }
        }
        if (expired == null) {
            return null;
        }
        var allowed = new LinkedHashSet<>(
                fold.populationInput(expired.items().stream().map(Item::ref).toList()));
        return expired.items().stream().filter(item -> allowed.contains(item.ref())).toList();
    }

    /**
     * A postponed job whose items were already reopened as a later job is retired: it must not be selected again, or
     * it would shadow every newly due item for ever. A later job overlaps it when it carries at least one of its item
     * references.
     */
    private static boolean alreadyReopened(List<CleanupJournal.Job> jobs, int index, CleanupJournal.Job postponed) {
        var refs = postponed.items().stream().map(Item::ref).collect(Collectors.toSet());
        if (refs.isEmpty()) {
            return false;
        }
        for (var later : jobs.subList(index + 1, jobs.size())) {
            for (var item : later.items()) {
                if (refs.contains(item.ref())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean blocksFormation(CleanupJournal.Job job, Instant at) {
        return switch (job.state()) {
            case OPEN, DELETING -> true;
            case POSTPONED -> job.remindAt() == null || job.remindAt().isAfter(at);
            case DONE -> false;
        };
    }

    private void writeReport(CleanupEvent opened) {
        var args = new LinkedHashMap<String, String>();
        args.put("job_id", opened.jobId().value());
        var counts = new LinkedHashMap<CleanupEvent.Kind, Integer>();
        for (var item : opened.items()) {
            counts.merge(item.ref().kind(), 1, Integer::sum);
        }
        counts.forEach((kind, count) -> args.put(kind.wireName(), Integer.toString(count)));
        args.put("total", Integer.toString(opened.items().size()));
        reportSink.report(ReportKind.SYSTEM_CLEANUP_DUE, ReportFrom.machine(), Map.copyOf(args), Map.copyOf(args),
                CLEANUP_DETAIL);
    }

    private List<Item> dueItems(Instant at, CleanupJournal.Fold fold) {
        var candidates = new ArrayList<Due>();
        var projects = projectStores();
        var machine = settings.machine();
        for (var project : projects) {
            var identity = project.readIdentity();
            if (identity instanceof ProjectStore.Present(var present) && present.unenrolledAt() != null) {
                addUnenrolled(candidates, project, present, machine);
                continue;
            }
            var projectSettings = settings.forProject(project.projectId());
            addArchivedPlans(candidates, project, projectSettings);
            addArchivedEpics(candidates, project, projectSettings);
            addJobLogs(candidates, project, projectSettings);
        }
        addMachineJobLogs(candidates, machine);
        addReadReports(candidates, machine);
        var byRef = new LinkedHashMap<ItemRef, Item>();
        for (var due : candidates) {
            due.item(at).ifPresent(item -> byRef.putIfAbsent(item.ref(), item));
        }
        var allowed = new LinkedHashSet<>(fold.populationInput(List.copyOf(byRef.keySet())));
        return allowed.stream().map(byRef::get).filter(Objects::nonNull).toList();
    }

    private List<ProjectStore> projectStores() {
        var root = base.resolve(PROJECTS);
        if (Files.notExists(root, LinkOption.NOFOLLOW_LINKS)) {
            return List.of();
        }
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            return List.of();
        }
        try (var entries = Files.list(root)) {
            return entries.filter(path -> LockKey.isIdentifier(path.getFileName().toString()))
                    .filter(path -> Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)).sorted()
                    .map(path -> new ProjectStore(base, path.getFileName().toString())).toList();
        } catch (IOException e) {
            throw new UncheckedIOException("The project stores cannot be listed: " + root, e);
        }
    }

    private void addArchivedPlans(List<Due> out, ProjectStore project, CleanupSettings projectSettings) {
        var archive = project.directory(ProjectStore.Directory.ARCHIVE);
        for (var directory : projectDirectories(archive)) {
            var planId = directory.getFileName().toString();
            endedPlan(directory).ifPresent(end -> out.add(new Due(CleanupItemKind.PLAN,
                    new ItemRef(CleanupEvent.Kind.PLAN, planId, project.projectId()), end.title(), end.outcome(),
                    end.at(), size(directory), projectSettings.plansAfterDays())));
        }
    }

    private void addArchivedEpics(List<Due> out, ProjectStore project, CleanupSettings projectSettings) {
        var epics = project.directory(ProjectStore.Directory.EPICS);
        for (var directory : projectDirectories(epics)) {
            var epicId = directory.getFileName().toString();
            endedEpic(directory).ifPresent(end -> out.add(new Due(CleanupItemKind.EPIC,
                    new ItemRef(CleanupEvent.Kind.EPIC, epicId, project.projectId()), end.title(), end.outcome(),
                    end.at(), size(directory), projectSettings.epicsAfterDays())));
        }
    }

    /** How an archived plan or epic ended, from its status or from the tombstone of a deletion that stopped. */
    private record End(@Nullable String title, @Nullable String outcome, Instant at) {
    }

    /**
     * The end of an archived plan that is still to be deleted; empty behind a tombstone that stands alone, for a status
     * that cannot be read or has not ended, and while an owed item is undischarged.
     */
    private static Optional<End> endedPlan(Path directory) {
        var unfinished = ArchiveDeletion.unfinished(directory)
                .map(tombstone -> new End(tombstone.title(), tombstone.outcome(), tombstone.endedAt()));
        if (unfinished.isPresent()) {
            return unfinished;
        }
        var status = readStatus(directory.resolve("mcp").resolve("status.json"));
        return status == null || !isEndedPlan(status) || hasUndischargedOwed(status) ? Optional.empty()
                : Optional.of(new End(status.title(), outcome(status), status.updatedAt()));
    }

    /**
     * The end of an archived epic whose machine store is still to be deleted; empty behind a tombstone that stands
     * alone, for a live epic and for a store without a readable status, as one that holds the epic's mark alone.
     */
    private static Optional<End> endedEpic(Path directory) {
        var unfinished = ArchiveDeletion.unfinished(directory)
                .map(tombstone -> new End(tombstone.title(), tombstone.terminalReason(), tombstone.endedAt()));
        if (unfinished.isPresent()) {
            return unfinished;
        }
        var status = readStatus(directory.resolve("status.json"));
        return status == null || status.terminalReason() == null ? Optional.empty()
                : Optional.of(new End(null, status.terminalReason(), status.updatedAt()));
    }

    // java:S135 does not apply: one flat scan over the project's job records; an unreadable, unsettled or log-less
    // record skips its entry.
    @SuppressWarnings("java:S135")
    private void addJobLogs(List<Due> out, ProjectStore project, CleanupSettings projectSettings) {
        var store = JobRecordStore.ofProject(base, project.projectId());
        for (var id : store.jobIds()) {
            Optional<JobRecord> read;
            try {
                read = store.read(id);
            } catch (StoreRefusal | UncheckedIOException _) {
                continue;
            }
            if (read.isEmpty()) {
                continue;
            }
            var job = read.get();
            if (!job.status().isSettled() || job.endedAt() == null) {
                continue;
            }
            var log = store.logPath(id);
            if (!Files.isRegularFile(log, LinkOption.NOFOLLOW_LINKS)) {
                continue;
            }
            out.add(new Due(CleanupItemKind.JOB_LOG, new ItemRef(CleanupEvent.Kind.JOB_LOG, id.value(),
                    project.projectId()), null, null, job.endedAt(), fileSize(log), projectSettings.logsAfterDays()));
        }
    }

    // java:S135 does not apply: one flat scan over the machine's job records; an unreadable, unsettled or log-less
    // record skips its entry.
    @SuppressWarnings("java:S135")
    private void addMachineJobLogs(List<Due> out, CleanupSettings machine) {
        var store = JobRecordStore.ofMachine(base);
        List<JobId> ids;
        try {
            ids = List.copyOf(store.jobIds());
        } catch (StoreRefusal | UncheckedIOException _) {
            return;
        }
        for (var id : ids) {
            Optional<JobRecord> read;
            try {
                read = store.read(id);
            } catch (StoreRefusal | UncheckedIOException _) {
                continue;
            }
            if (read.isEmpty()) {
                continue;
            }
            var job = read.get();
            if (!job.status().isSettled() || job.endedAt() == null) {
                continue;
            }
            var log = store.logPath(id);
            if (!Files.isRegularFile(log, LinkOption.NOFOLLOW_LINKS)) {
                continue;
            }
            out.add(new Due(CleanupItemKind.JOB_LOG, new ItemRef(CleanupEvent.Kind.JOB_LOG, id.value(), null),
                    null, null, job.endedAt(), fileSize(log), machine.logsAfterDays()));
        }
    }

    private void addUnenrolled(List<Due> out, ProjectStore project, ProjectStoreIdentity identity,
            CleanupSettings machine) {
        out.add(new Due(CleanupItemKind.UNENROLLED_PROJECT, new ItemRef(CleanupEvent.Kind.UNENROLLED_PROJECT,
                        project.projectId(), project.projectId()), identity.displayName(), null, identity.unenrolledAt(),
                size(project.root()), machine.unenrolledAfterDays()));
    }

    private void addReadReports(List<Due> out, CleanupSettings machine) {
        var fold = reports.fold();
        if (fold.state() == ReportJournal.State.UNREADABLE) {
            throw new IllegalStateException("The report journal holds a line that cannot be read: "
                    + fold.failingLine());
        }
        for (var report : fold.reports()) {
            // unread reports are never due: only the read ones are candidates; and the report of an end is the proof
            // that it was reported, as long as the end can be repeated
            if (report.unread() || report.readAt() == null
                    || EndReportProof.stands(base, report.kind(), report.from())) {
                continue;
            }
            out.add(new Due(CleanupItemKind.REPORT, new ItemRef(CleanupEvent.Kind.REPORT,
                            report.reportId().value(), null), null, null, report.readAt(), reportSize(report),
                    machine.reportsAfterDays()));
        }
    }

    private static long reportSize(ReportJournal.Report report) {
        var event = ReportEvent.builder().formatVersion(ReportEvent.FORMAT_VERSION).event(ReportEvent.Event.REPORT)
                .at(report.createdAt()).reportId(report.reportId()).kind(report.kind()).from(report.from())
                .subject(report.subject()).body(report.body()).createdAt(report.createdAt()).sentAt(report.sentAt())
                .detail(report.detail()).build();
        return ReportEventCodec.write(event).length + 1L;
    }

    private static List<Path> projectDirectories(Path root) {
        if (Files.notExists(root, LinkOption.NOFOLLOW_LINKS)
                || !Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            return List.of();
        }
        try (var entries = Files.list(root)) {
            return entries.filter(path -> LockKey.isIdentifier(path.getFileName().toString()))
                    .filter(path -> Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException("The entries cannot be listed: " + root, e);
        }
    }

    private static @Nullable WorkflowStatus readStatus(Path file) {
        var content = StoreSnapshot.read(file).content();
        if (content.isEmpty()) {
            return null;
        }
        try {
            return WorkflowStatusCodec.read(file, content.get());
        } catch (StoreRefusal _) {
            return null;
        }
    }

    private static boolean isEndedPlan(WorkflowStatus status) {
        return WorkflowStatus.TERMINAL_PHASES.contains(status.phase()) && status.outcome() != null;
    }

    private static @Nullable String outcome(WorkflowStatus status) {
        return status.outcome() == null ? null : status.outcome().wireName();
    }

    /**
     * Whether the archived plan's status names an owed item that is not discharged. The {@code owed} member is retained
     * raw in the status, as its schema declares it; an item whose {@code discharged_at} is absent or {@code null} is
     * undischarged.
     */
    private static boolean hasUndischargedOwed(WorkflowStatus status) {
        var owed = status.retained().get("owed");
        if (owed == null) {
            return false;
        }
        try (var parser = JSON.createParser(owed)) {
            if (parser.nextToken() != JsonToken.START_ARRAY) {
                return false;
            }
            while (parser.nextToken() == JsonToken.START_OBJECT) {
                boolean discharged = false;
                while (parser.nextToken() == JsonToken.FIELD_NAME) {
                    var field = parser.currentName();
                    var token = parser.nextToken();
                    if ("discharged_at".equals(field)) {
                        discharged = token != JsonToken.VALUE_NULL;
                    } else {
                        parser.skipChildren();
                    }
                }
                if (!discharged) {
                    return true;
                }
            }
            return false;
        } catch (IOException e) {
            throw new UncheckedIOException("The owed member of the archived status cannot be read", e);
        }
    }

    private static long size(Path root) {
        if (Files.notExists(root, LinkOption.NOFOLLOW_LINKS)) {
            return 0;
        }
        var total = new long[1];
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    if (attributes.isRegularFile()) {
                        total[0] += attributes.size();
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException failure) {
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException("The size cannot be measured: " + root, e);
        }
        return total[0];
    }

    private static long fileSize(Path file) {
        try {
            return Files.size(file);
        } catch (IOException e) {
            throw new UncheckedIOException("The file size cannot be read: " + file, e);
        }
    }

    @Override
    public List<Kind> ownedKinds() {
        return List.of(OWNED_KIND);
    }

    @Override
    public List<Entry> contributions() {
        var open = journal.fold().jobs().stream().filter(job -> job.state() == JobState.OPEN).toList();
        if (open.isEmpty()) {
            return List.of();
        }
        return List.of(Entry.builder().kind(OWNED_KIND).count(open.size()).address(CLEANUP_DETAIL)
                .since(NeedsOperatorSource.oldest(open.stream().map(CleanupJournal.Job::openedAt).toList()).orElse(null))
                .build());
    }

    /** One due candidate with the setting its duration and source come from. */
    @Builder
    private record Due(CleanupItemKind kind, ItemRef ref, @Nullable String title, @Nullable String outcome,
    Instant endedAt, long sizeBytes, CleanupSettings.Setting<CleanupDuration> duration) {

        /** @throws NullPointerException if a required component is {@code null} */
        private Due {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(ref, "ref");
            Objects.requireNonNull(endedAt, "endedAt");
            Objects.requireNonNull(duration, "duration");
        }

        Optional<Item> item(Instant at) {
            if (duration.value().days() == null) {
                return Optional.empty();
            }
            var days = duration.value().days();
            if (!endedAt.plus(days, ChronoUnit.DAYS).isBefore(at)) {
                return Optional.empty();
            }
            return Optional.of(Item.builder().ref(ref).title(title).outcome(outcome).endedAt(endedAt)
                    .sizeBytes(sizeBytes).durationDays(days).durationSource(source(duration.source())).build());
        }

        private static DurationSource source(CleanupSettings.Source source) {
            return switch (source) {
                case PROJECT -> DurationSource.PROJECT;
                case MACHINE -> DurationSource.MACHINE;
                case DEFAULT -> DurationSource.COMPILED_DEFAULT;
            };
        }
    }

    /** The production settings: the machine's {@code machine-config.json} and each project's {@code local-config.json}. */
    private static final class FileSettings implements Settings {

        private final Path base;

        private FileSettings(Path base) {
            this.base = base;
        }

        @Override
        public CleanupSettings forProject(String projectId) {
            var machine = readCleanup(base.resolve(MACHINE_CONFIG));
            var project = readCleanup(LockKey.projectStore(base, projectId).resolve(LOCAL_CONFIG));
            return CleanupSettings.resolve(machine, project, Map.of(), Map.of());
        }

        @Override
        public CleanupSettings machine() {
            return CleanupSettings.resolve(readCleanup(base.resolve(MACHINE_CONFIG)), Map.of(), Map.of(), Map.of());
        }

        /**
         * Reads the {@code cleanup} object of a configuration document into the raw map {@link CleanupSettings#resolve}
         * takes; an absent file or a document without a {@code cleanup} object is empty.
         */
        // java:S3776 does not apply: one flat parser pass maps the cleanup object's scalar members to the resolver map.
        @SuppressWarnings("java:S3776")
        private static Map<String, Object> readCleanup(Path file) {
            var content = StoreSnapshot.read(file).content();
            if (content.isEmpty()) {
                return Map.of();
            }
            try (JsonParser parser = JSON.createParser(content.get())) {
                if (parser.nextToken() != JsonToken.START_OBJECT) {
                    throw new IllegalStateException("The configuration root is not an object: " + file);
                }
                while (parser.nextToken() == JsonToken.FIELD_NAME) {
                    var name = parser.currentName();
                    var token = parser.nextToken();
                    if (!CLEANUP.equals(name)) {
                        parser.skipChildren();
                        continue;
                    }
                    if (token != JsonToken.START_OBJECT) {
                        return Map.of();
                    }
                    var values = new LinkedHashMap<String, Object>();
                    while (parser.nextToken() == JsonToken.FIELD_NAME) {
                        var key = parser.currentName();
                        var valueToken = parser.nextToken();
                        switch (valueToken) {
                            case VALUE_NUMBER_INT -> values.put(key, parser.getLongValue());
                            case VALUE_STRING -> values.put(key, parser.getText());
                            case VALUE_TRUE -> values.put(key, Boolean.TRUE);
                            case VALUE_FALSE -> values.put(key, Boolean.FALSE);
                            default -> {
                                parser.skipChildren();
                                if (CLEANUP_DURATION_KEYS.contains(key)) {
                                    values.put(key, "invalid");
                                }
                            }
                        }
                    }
                    return values;
                }
                return Map.of();
            } catch (IOException e) {
                throw new UncheckedIOException("The configuration cannot be read: " + file, e);
            }
        }
    }
}
