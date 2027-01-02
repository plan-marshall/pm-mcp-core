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

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.CleanupDecisions;
import de.planmarshall.core.store.CleanupEvent;
import de.planmarshall.core.store.CleanupEvent.Channel;
import de.planmarshall.core.store.CleanupEvent.DurationSource;
import de.planmarshall.core.store.CleanupEvent.Event;
import de.planmarshall.core.store.CleanupEvent.Item;
import de.planmarshall.core.store.CleanupEvent.ItemRef;
import de.planmarshall.core.store.CleanupEvent.Kind;
import de.planmarshall.core.store.CleanupEventCodec;
import de.planmarshall.core.store.CleanupJournal;
import de.planmarshall.core.store.CleanupJournal.JobState;
import de.planmarshall.core.store.HarnessUsage;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.JsonlStoreFile;
import de.planmarshall.core.store.Measurement;
import de.planmarshall.core.store.MetricsCodec;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ProjectStoreIdentity;
import de.planmarshall.core.store.ReportChannel;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportId;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.ServedModels;
import de.planmarshall.core.store.UsageAggregateRowStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The deletion engine of the cleanup (Timeouts &amp; Budgets § One Cleanup): an item is removed with its journal event
 * and its {@code cleanup_deleted} audit record, a failing item records {@code delete_failed} while the next is
 * processed, an item no longer due is skipped as {@code no_longer_due}, and a resume after a stop removes only the
 * remaining items.
 */
@EnableGeneratorController
@DisplayName("Cleanup engine")
class CleanupEngineTest {

    private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");

    /** When the reports of the fixtures were read: longer ago than the 30 days their items are kept. */
    private static final Instant READ_AT = NOW.minusSeconds(31L * 86_400);

    @TempDir
    Path base;

    private final List<AuditEvent> audit = new ArrayList<>();
    private FileLockManager locks;
    private Clock clock;
    private CleanupJournal journal;
    private UsageAggregateRowStore usage;

    @BeforeEach
    void setUp() {
        locks = new FileLockManager(audit::add);
        clock = Clock.fixed(NOW, ZoneOffset.UTC);
        journal = new CleanupJournal(base, clock);
        usage = new UsageAggregateRowStore(base, clock);
    }

    private CleanupEngine engine() {
        return engine(audit::add);
    }

    private CleanupEngine engine(AuditSink sink) {
        return new CleanupEngine(base, locks, sink, clock, journal,
                new ReportJournal(base, clock), usage);
    }

    private String project() {
        return "proj-" + CoreGenerators.lowerCaseWords(3, 8).next();
    }

    private JobId writeEndedJob(String project, @SuppressWarnings("SameParameterValue") Instant endedAt) {
        var store = JobRecordStore.ofProject(base, project);
        var jobId = new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next());
        var job = JobRecord.builder().jobId(jobId).execution(JobRecord.Execution.IN_PROCESS)
                .scope(new JobRecord.Scope(JobRecord.Scope.Type.WORKSPACE, null))
                .status(JobRecord.Status.ENDED).fate(JobRecord.Fate.SUCCEEDED)
                .confinement(JobRecord.Confinement.NOT_APPLICABLE).egress(JobRecord.Egress.UNENFORCED)
                .budgetKey(RuntimeGenerators.shortWords().next() + ":" + RuntimeGenerators.shortWords().next())
                .budgetSeconds(Generators.longs(1, 3600).next())
                .budgetDerivation(new JobRecord.BudgetDerivation(JobRecord.BudgetDerivation.Kind.FLOOR_DEFAULT,
                        null))
                .createdAt(endedAt.minusSeconds(60)).endedAt(endedAt).outcomeRow(1).clampedValues(List.of()).build();
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(store.lockKey(job.scope()));
            store.writeFate(transaction, job);
        }
        try {
            Files.createDirectories(store.directoryPath());
            Files.writeString(store.logPath(jobId), "log payload " + jobId.value());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return jobId;
    }

    private JobId writeMachineEndedJob(Instant endedAt) {
        var store = JobRecordStore.ofMachine(base);
        var jobId = new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next());
        var job = JobRecord.builder().jobId(jobId).execution(JobRecord.Execution.IN_PROCESS)
                .scope(new JobRecord.Scope(JobRecord.Scope.Type.MACHINE, null))
                .status(JobRecord.Status.ENDED).fate(JobRecord.Fate.SUCCEEDED)
                .confinement(JobRecord.Confinement.NOT_APPLICABLE).egress(JobRecord.Egress.UNENFORCED)
                .budgetKey(RuntimeGenerators.shortWords().next() + ":" + RuntimeGenerators.shortWords().next())
                .budgetSeconds(Generators.longs(1, 3600).next())
                .budgetDerivation(new JobRecord.BudgetDerivation(JobRecord.BudgetDerivation.Kind.FLOOR_DEFAULT,
                        null))
                .createdAt(endedAt.minusSeconds(60)).endedAt(endedAt).outcomeRow(1).clampedValues(List.of()).build();
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(store.lockKey(job.scope()));
            store.writeFate(transaction, job);
        }
        try {
            Files.createDirectories(store.directoryPath());
            Files.writeString(store.logPath(jobId), "log payload " + jobId.value());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return jobId;
    }

    private Item logItem(String project, JobId jobId) {
        return Item.builder().ref(new ItemRef(Kind.JOB_LOG, jobId.value(), project)).title(null).outcome(null)
                .endedAt(NOW.minusSeconds(86400)).sizeBytes(40).durationDays(30)
                .durationSource(DurationSource.MACHINE).build();
    }

    private Item machineLogItem(JobId jobId) {
        return Item.builder().ref(new ItemRef(Kind.JOB_LOG, jobId.value(), null)).title(null).outcome(null)
                .endedAt(NOW.minusSeconds(86400)).sizeBytes(40).durationDays(30)
                .durationSource(DurationSource.MACHINE).build();
    }

    private Item item(Kind kind, String id, String projectId, int durationDays, Instant endedAt) {
        return Item.builder().ref(new ItemRef(kind, id, projectId)).title(null).outcome(null).endedAt(endedAt)
                .sizeBytes(40).durationDays(durationDays).durationSource(DurationSource.MACHINE).build();
    }

    private ReportId writeReport(boolean read) {
        var reports = new ReportJournal(base, Clock.fixed(READ_AT, ZoneOffset.UTC));
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(reports.lockKey());
            var written = reports.append(transaction, audit::add, ReportKind.PLAN_STARTED,
                    ReportFrom.plan(project(), "plan-a"), Map.of("plan_id", "plan-a"), Map.of(), null);
            if (read) {
                reports.markRead(transaction, audit::add, List.of(written.reportId()), ReportChannel.CLI, null);
            }
            return written.reportId();
        }
    }

    private byte[] metrics(Instant recordedAt) {
        var role = CoreGenerators.lowerCaseWords(3, 8).next();
        var model = CoreGenerators.lowerCaseWords(3, 8).next();
        var harness = "harness-" + CoreGenerators.lowerCaseWords(3, 6).next();
        var jobId = "l-" + "%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
        var harnessUsage = new HarnessUsage(Measurement.measured(100), Measurement.measured(200),
                Measurement.notApplicable(), Measurement.notApplicable(), Measurement.notApplicable(),
                Measurement.measured(1), null, null);
        var row = MetricsRow.builder()
                .queueTaskId("qt-" + "%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next())).attempt(1)
                .role(role).jobId(jobId).generationId(jobId).harness(harness).harnessVersion("1.0").model(model)
                .effort("high").servedModels(ServedModels.unmeasured()).form(MetricsRow.Form.FRESH)
                .phase(MetricsRow.Phase.PHASE_5_EXECUTE).outcome(MetricsRow.Outcome.SUBMITTED)
                .causeClass(MetricsRow.CauseClass.BENIGN).spendClass(MetricsRow.SpendClass.SUBMITTED)
                .population(MetricsRow.Population.MODEL_JOB).usage(harnessUsage).durationMs(1000L)
                .durationBasis(MetricsRow.DurationBasis.PROCESS).recordedAt(recordedAt).build();
        return MetricsCodec.write(new MetricsCodec.Document(List.of(row), List.of(), List.of(), List.of()));
    }

    private CleanupEvent formAndDelete(List<Item> items) {
        CleanupEvent opened;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            opened = journal.openJob(transaction, audit::add, items);
        }
        var decisions = new CleanupDecisions(journal, clock);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            decisions.delete(transaction, audit::add, opened.jobId(), List.of(), Channel.CLI, null);
        }
        return opened;
    }

    private List<CleanupEvent> events() {
        List<JsonlStoreFile.Entry<CleanupEvent>> entries = new JsonlStoreFile(journal.file(),
                journal.lockKey()).snapshot()
                .decode(CleanupEvent.FORMAT_VERSION, line -> CleanupEventCodec.read(journal.file(), line));
        return entries.stream().filter(entry -> entry instanceof JsonlStoreFile.Accepted<CleanupEvent>)
                .map(entry -> ((JsonlStoreFile.Accepted<CleanupEvent>) entry).value()).toList();
    }

    private List<CleanupEvent> jobEvents(CleanupEvent opened) {
        return events().stream().filter(event -> event.jobId().equals(opened.jobId())).toList();
    }

    private long deletedEvents(ItemRef ref) {
        return events().stream().filter(event -> event.event() == Event.DELETED && ref.equals(event.ref())).count();
    }

    @Test
    @DisplayName("a job log is removed with its journal event and its cleanup_deleted audit record")
    void jobLogRemovedWithEventAndAudit() {
        var project = project();
        var jobId = writeEndedJob(project, NOW.minusSeconds(86400));
        var store = JobRecordStore.ofProject(base, project);
        var log = store.logPath(jobId);
        long expectedSize = "log payload ".getBytes(StandardCharsets.UTF_8).length
                + (long) jobId.value().length();
        var item = logItem(project, jobId);
        var opened = formAndDelete(List.of(item));
        var before = audit.size();

        var processed = engine().run(NOW);

        var job = journal.fold().job(opened.jobId()).orElseThrow();
        var newAudit = audit.subList(before, audit.size());
        assertAll("the deleted job log",
                () -> assertEquals(1, processed, "one item was processed"),
                () -> assertFalse(Files.exists(log), "the raw log is removed"),
                () -> assertTrue(Files.exists(store.recordPath(jobId)), "the job record stays"),
                () -> assertEquals(JobState.DONE, job.state(), "the job reaches the done state"),
                () -> assertTrue(job.terminal().contains(item.ref()), "the item carries a terminal event"),
                () -> assertEquals(1, deletedEvents(item.ref()), "the journal holds one deleted event"),
                () -> assertEquals(1, newAudit.size(), "one audit record is written"),
                () -> assertEquals("cleanup_deleted", newAudit.getFirst().event(), "the record is cleanup_deleted"),
                () -> assertEquals("store", newAudit.getFirst().category(), "the record has the store category"),
                () -> assertEquals("job_log", newAudit.getFirst().details().get("kind"), "the record names the kind"),
                () -> assertEquals(jobId.value(), newAudit.getFirst().details().get("id"),
                        "the record names the item"),
                () -> assertEquals(project, newAudit.getFirst().details().get("project_id"),
                        "the record names the project"),
                () -> assertEquals(opened.jobId().value(), newAudit.getFirst().details().get("job_id"),
                        "the record names the cleanup job"),
                () -> assertEquals("cli", newAudit.getFirst().details().get("channel"),
                        "the record names the channel"),
                () -> assertEquals(expectedSize, newAudit.getFirst().details().get("size_bytes"),
                        "the record names the deleted size"));
    }

    @Test
    @DisplayName("a machine-scope job log is removed with its journal event and audit record")
    void machineJobLogRemovedWithEventAndAudit() {
        var jobId = writeMachineEndedJob(NOW.minusSeconds(86400));
        var store = JobRecordStore.ofMachine(base);
        var log = store.logPath(jobId);
        var item = machineLogItem(jobId);
        var opened = formAndDelete(List.of(item));
        var before = audit.size();

        engine().run(NOW);

        var job = journal.fold().job(opened.jobId()).orElseThrow();
        var newAudit = audit.subList(before, audit.size());
        assertAll("the deleted machine job log",
                () -> assertFalse(Files.exists(log), "the raw machine log is removed"),
                () -> assertTrue(Files.exists(store.recordPath(jobId)), "the machine job record stays"),
                () -> assertEquals(JobState.DONE, job.state(), "the job reaches the done state"),
                () -> assertEquals(1, deletedEvents(item.ref()), "the journal holds one deleted event"),
                () -> assertEquals(1, newAudit.size(), "one audit record is written"),
                () -> assertEquals("cleanup_deleted", newAudit.getFirst().event(), "the record is cleanup_deleted"));
    }

    @Test
    @DisplayName("a read report is removed by the journaled rewrite while an unread one is skipped")
    void readReportRemovedAndUnreadReportSkipped() {
        var read = writeReport(true);
        var unread = writeReport(false);
        var readItem = item(Kind.REPORT, read.value(), null, 30, NOW.minusSeconds(86400));
        var unreadItem = item(Kind.REPORT, unread.value(), null, 30, NOW.minusSeconds(86400));
        var readJob = formAndDelete(List.of(readItem));
        engine().run(NOW);
        var unreadJob = formAndDelete(List.of(unreadItem));
        engine().run(NOW);

        var stored = new ReportJournal(base, clock).fold();
        assertAll("the report deletion",
                () -> assertEquals(JobState.DONE, journal.fold().job(readJob.jobId()).orElseThrow().state(),
                        "the read report job reaches the done state"),
                () -> assertTrue(stored.report(read).isEmpty(), "the read report is gone"),
                () -> assertTrue(stored.report(unread).isPresent(), "the unread report stays"),
                () -> assertEquals("no_longer_due", jobEvents(unreadJob).stream()
                                .filter(event -> event.event() == Event.DELETED).findFirst().orElseThrow().reason(),
                        "the unread report is skipped as no_longer_due"));
    }

    @Test
    @DisplayName("a report taken back since the check is skipped as no_longer_due, also when it was read again")
    void reportTakenBackSinceTheCheckIsSkipped() {
        var takenBack = writeReport(true);
        var readAgain = writeReport(true);
        var job = formAndDelete(List.of(item(Kind.REPORT, takenBack.value(), null, 30, READ_AT),
                item(Kind.REPORT, readAgain.value(), null, 30, READ_AT)));
        var reports = new ReportJournal(base, clock);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(reports.lockKey());
            reports.markUnread(transaction, audit::add, List.of(takenBack, readAgain), ReportChannel.CLI, null);
            reports.markRead(transaction, audit::add, List.of(readAgain), ReportChannel.CLI, null);
        }

        engine().run(NOW);

        var stored = new ReportJournal(base, clock).fold();
        assertAll("the reports taken back",
                () -> assertTrue(stored.report(takenBack).isPresent(), "the report taken back stays"),
                () -> assertTrue(stored.report(readAgain).isPresent(), "the report read again just now stays"),
                () -> assertEquals(List.of("no_longer_due", "no_longer_due"), jobEvents(job).stream()
                                .filter(event -> event.event() == Event.DELETED).map(CleanupEvent::reason).toList(),
                        "both items are skipped as no_longer_due"));
    }

    private ReportId writeReadEnd(ReportKind kind, ReportFrom from) {
        var reports = new ReportJournal(base, Clock.fixed(READ_AT, ZoneOffset.UTC));
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(reports.lockKey());
            var written = reports.append(transaction, audit::add, kind, from, Map.of(), Map.of(), null);
            reports.markRead(transaction, audit::add, List.of(written.reportId()), ReportChannel.CLI, null);
            return written.reportId();
        }
    }

    private String reasonOfTheDeletedEvent(CleanupEvent opened) {
        return jobEvents(opened).stream().filter(event -> event.event() == Event.DELETED).findFirst().orElseThrow()
                .reason();
    }

    @Test
    @DisplayName("the report of an end whose store came back before its turn is skipped as no_longer_due")
    void endReportWhoseStoreCameBackIsSkipped() throws Exception {
        var project = project();
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var epicEnded = writeReadEnd(ReportKind.EPIC_ENDED, ReportFrom.epic(project, epicId));
        var planEnded = writeReadEnd(ReportKind.PLAN_ENDED, ReportFrom.plan(project, planId));
        var opened = formAndDelete(List.of(item(Kind.REPORT, epicEnded.value(), null, 30, NOW.minusSeconds(86400)),
                item(Kind.REPORT, planEnded.value(), null, 30, NOW.minusSeconds(86400))));
        var projectRoot = base.resolve("projects").resolve(project);
        Files.writeString(Files.createDirectories(projectRoot.resolve("epics").resolve(epicId))
                .resolve("status.json"), "{}");
        Files.writeString(Files.createDirectories(projectRoot.resolve("archive").resolve(planId))
                .resolve("status.json"), "{}");

        engine().run(NOW);

        var stored = new ReportJournal(base, clock).fold();
        assertAll("the reports of the two ends",
                () -> assertEquals(JobState.DONE, journal.fold().job(opened.jobId()).orElseThrow().state(),
                        "the job reaches the done state"),
                () -> assertTrue(stored.report(epicEnded).isPresent(), "the report epic.ended stays"),
                () -> assertTrue(stored.report(planEnded).isPresent(), "the report plan.ended stays"),
                () -> assertEquals(List.of("no_longer_due", "no_longer_due"), jobEvents(opened).stream()
                                .filter(event -> event.event() == Event.DELETED).map(CleanupEvent::reason).toList(),
                        "both items are skipped as no_longer_due"),
                () -> assertTrue(audit.stream().noneMatch(event -> "cleanup_deleted".equals(event.event())),
                        "a kept report writes no deletion record"));
    }

    @Test
    @DisplayName("control: the report of an end is removed once only the tombstone of its store is left")
    void endReportBehindATombstoneIsRemoved() throws Exception {
        var project = project();
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var epicEnded = writeReadEnd(ReportKind.EPIC_ENDED, ReportFrom.epic(project, epicId));
        var opened = formAndDelete(List.of(item(Kind.REPORT, epicEnded.value(), null, 30,
                NOW.minusSeconds(86400))));
        Files.writeString(Files.createDirectories(base.resolve("projects").resolve(project).resolve("epics")
                .resolve(epicId)).resolve("deleted.json"), "{}");

        engine().run(NOW);

        assertAll("the report behind the tombstone",
                () -> assertTrue(new ReportJournal(base, clock).fold().report(epicEnded).isEmpty(),
                        "the report of the end is gone"),
                () -> assertNull(reasonOfTheDeletedEvent(opened), "the deletion carries no skip reason"));
    }

    @Test
    @DisplayName("a report with an invalid id is skipped as no_longer_due")
    void invalidReportIdIsSkipped() {
        var invalid = item(Kind.REPORT, "not-a-report-id", null, 30, NOW.minusSeconds(86400));
        var opened = formAndDelete(List.of(invalid));

        engine().run(NOW);

        assertAll("the invalid report id",
                () -> assertEquals(JobState.DONE, journal.fold().job(opened.jobId()).orElseThrow().state(),
                        "the job reaches the done state"),
                () -> assertEquals("no_longer_due", jobEvents(opened).stream()
                                .filter(event -> event.event() == Event.DELETED).findFirst().orElseThrow().reason(),
                        "the invalid id is skipped as no_longer_due"));
    }

    @Test
    @DisplayName("a log with an invalid id, a missing record or a missing file is skipped as no_longer_due")
    void jobLogWithoutEvidenceIsSkipped() {
        var invalid = item(Kind.JOB_LOG, "not-a-job-id", null, 30, NOW.minusSeconds(86400));
        var missingRecord = item(Kind.JOB_LOG,
                new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next()).value(), project(), 30,
                NOW.minusSeconds(86400));
        var project = project();
        var jobId = writeEndedJob(project, NOW.minusSeconds(86400));
        try {
            Files.delete(JobRecordStore.ofProject(base, project).logPath(jobId));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var missingLog = item(Kind.JOB_LOG, jobId.value(), project, 30, NOW.minusSeconds(86400));
        var opened = formAndDelete(List.of(invalid, missingRecord, missingLog));

        engine().run(NOW);

        var skipped = jobEvents(opened).stream().filter(event -> event.event() == Event.DELETED).toList();
        assertAll("the job logs without evidence",
                () -> assertEquals(3, skipped.size(), "one deleted event is recorded per skipped log"),
                () -> assertTrue(skipped.stream().allMatch(event -> "no_longer_due".equals(event.reason())),
                        "every skipped log carries no_longer_due"));
    }

    @Test
    @DisplayName("unenrolled project items without a due store are skipped and a failed deletion records delete_failed")
    void unenrolledProjectEdges() {
        var store = new ProjectStore(base, project());
        var identity = ProjectStoreIdentity.builder().projectId(store.projectId())
                .projectRoot(base.resolve("checkout").toAbsolutePath().toString()).displayName("Project")
                .createdAt(NOW.minusSeconds(86400)).build();
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(store.lockKey());
            store.create(transaction, identity);
        }
        var missingProjectId = item(Kind.UNENROLLED_PROJECT, project(), null, 30, NOW.minusSeconds(86400));
        var absentStore = item(Kind.UNENROLLED_PROJECT, "proj-absent", "proj-absent", 30,
                NOW.minusSeconds(86400));
        var notUnenrolled = item(Kind.UNENROLLED_PROJECT, store.projectId(), store.projectId(), 30,
                NOW.minusSeconds(86400));
        var youngStore = new ProjectStore(base, project());
        var youngIdentity = ProjectStoreIdentity.builder().projectId(youngStore.projectId())
                .projectRoot(base.resolve("checkout").toAbsolutePath().toString()).displayName("Young")
                .createdAt(NOW.minusSeconds(86400)).build();
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(youngStore.lockKey());
            youngStore.create(transaction, youngIdentity);
            youngStore.writeUnenrolledAt(transaction, NOW.minusSeconds(3600));
        }
        var young = youngStore.projectId();
        var youngItem = item(Kind.UNENROLLED_PROJECT, young, young, 30, NOW.minusSeconds(3600));
        var skippedJob = formAndDelete(List.of(missingProjectId, absentStore, notUnenrolled, youngItem));
        engine().run(NOW);

        var failingProject = project();
        var failingStore = new ProjectStore(base, failingProject);
        var failingIdentity = ProjectStoreIdentity.builder().projectId(failingProject)
                .projectRoot(base.resolve("checkout").toAbsolutePath().toString()).displayName("Project")
                .createdAt(NOW.minusSeconds(86400)).build();
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(failingStore.lockKey());
            failingStore.create(transaction, failingIdentity);
            failingStore.writeUnenrolledAt(transaction, NOW.minusSeconds(40 * 86400L));
        }
        try {
            Files.writeString(failingStore.root().resolve("file.txt"), "content");
            Files.setPosixFilePermissions(failingStore.root(), PosixFilePermissions.fromString("r-x------"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        try {
            var failingItem = item(Kind.UNENROLLED_PROJECT, failingProject, failingProject, 30,
                    NOW.minusSeconds(86400));
            var failingJob = formAndDelete(List.of(failingItem));
            engine().run(NOW);
            assertAll("the unenrolled project edges",
                    () -> assertEquals(4, jobEvents(skippedJob).stream()
                                    .filter(event -> event.event() == Event.DELETED).count(),
                            "every not-due unenrolled item is skipped"),
                    () -> assertEquals("access_denied", jobEvents(failingJob).stream()
                                    .filter(event -> event.event() == Event.DELETE_FAILED).findFirst().orElseThrow().reason(),
                            "the failed deletion names access_denied"));
        } finally {
            try {
                Files.setPosixFilePermissions(failingStore.root(), PosixFilePermissions.fromString("rwx------"));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    @Test
    @DisplayName("the public constructor builds an engine with the default stores")
    void publicConstructorBuildsEngine() {
        var engine = new CleanupEngine(base, locks, audit::add, clock);
        assertAll("the default engine",
                () -> assertEquals(0, engine.run(NOW), "an empty journal processes no item"));
    }

    @Test
    @DisplayName("a failing item records delete_failed and the next item is processed")
    void failingItemRecordsDeleteFailedAndNextIsProcessed() {
        var failingProject = project();
        var failingJob = writeEndedJob(failingProject, NOW.minusSeconds(86400));
        var secondProject = project();
        var secondJob = writeEndedJob(secondProject, NOW.minusSeconds(86400));
        var failingStore = JobRecordStore.ofProject(base, failingProject);
        var secondStore = JobRecordStore.ofProject(base, secondProject);
        var failingDir = failingStore.directoryPath();
        var original = PosixFilePermissions.fromString("rwx------");
        try {
            Files.setPosixFilePermissions(failingDir, PosixFilePermissions.fromString("r-x------"));
            var opened = formAndDelete(List.of(logItem(failingProject, failingJob), logItem(secondProject, secondJob)));

            engine().run(NOW);

            var job = journal.fold().job(opened.jobId()).orElseThrow();
            var failed = events().stream().filter(event -> event.event() == Event.DELETE_FAILED).toList();
            assertAll("the failing item",
                    () -> assertTrue(Files.exists(failingStore.logPath(failingJob)),
                            "the failing log is not removed"),
                    () -> assertFalse(Files.exists(secondStore.logPath(secondJob)), "the next log is removed"),
                    () -> assertEquals(JobState.DONE, job.state(), "the job continues to its end"),
                    () -> assertEquals(1, failed.size(), "one delete_failed event is recorded"),
                    () -> assertEquals(failingJob.value(), failed.getFirst().ref().id(), "the failure names the item"),
                    () -> assertEquals("access_denied", failed.getFirst().reason(), "the reason wire-names the cause"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            try {
                Files.setPosixFilePermissions(failingDir, original);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    @Test
    @DisplayName("a resume after a stop removes the remaining items only")
    void resumeRemovesRemainingItemsOnly() {
        var firstProject = project();
        var firstJob = writeEndedJob(firstProject, NOW.minusSeconds(86400));
        var secondProject = project();
        var secondJob = writeEndedJob(secondProject, NOW.minusSeconds(86400));
        var firstStore = JobRecordStore.ofProject(base, firstProject);
        var secondStore = JobRecordStore.ofProject(base, secondProject);
        var opened = formAndDelete(List.of(logItem(firstProject, firstJob), logItem(secondProject, secondJob)));
        AuditSink stopping = createMock(AuditSink.class);
        stopping.append(anyObject(AuditEvent.class));
        expectLastCall().andAnswer(() -> {
            var event = (AuditEvent) getCurrentArguments()[0];
            if (AuditEvent.CLEANUP_DELETED.equals(event.event())) {
                throw new AssertionError("stopped after the first item");
            }
            audit.add(event);
            return null;
        }).anyTimes();
        replay(stopping);

        var failingEngine = engine(stopping);
        assertThrows(AssertionError.class, () -> failingEngine.run(NOW), "the stop interrupts the first item");
        var firstLogAfterStop = Files.exists(firstStore.logPath(firstJob));
        var afterStop = journal.fold().job(opened.jobId()).orElseThrow();
        engine().run(NOW);
        var afterResume = journal.fold().job(opened.jobId()).orElseThrow();

        assertAll("the resumed deletion",
                () -> assertTrue(firstLogAfterStop, "the first log stays when its audit record fails first"),
                () -> assertFalse(Files.exists(firstStore.logPath(firstJob)), "the first log is removed by the resume"),
                () -> assertFalse(Files.exists(secondStore.logPath(secondJob)), "the remaining log is removed"),
                () -> assertEquals(JobState.DELETING, afterStop.state(), "the job is still deleting after the stop"),
                () -> assertEquals(JobState.DONE, afterResume.state(), "the resume completes the job"),
                () -> assertEquals(1, deletedEvents(logItem(firstProject, firstJob).ref()),
                        "the first item is deleted once"),
                () -> assertEquals(1, deletedEvents(logItem(secondProject, secondJob).ref()),
                        "the second item is deleted once"),
                () -> assertEquals(2, audit.stream()
                                .filter(event -> AuditEvent.CLEANUP_DELETED.equals(event.event())).count(),
                        "one cleanup_deleted audit record is written per deleted log"));
    }

    @Test
    @DisplayName("a project store unenrolled and still due is removed whole with its audit record")
    void unenrolledProjectStoreIsRemovedWhole() {
        var project = project();
        var store = new ProjectStore(base, project);
        var identity = ProjectStoreIdentity.builder().projectId(project)
                .projectRoot(base.resolve("checkout").toAbsolutePath().toString()).displayName("Project")
                .createdAt(NOW.minusSeconds(86400)).build();
        var unenrolledAt = NOW.minusSeconds(40 * 86400L);
        try (var transaction = locks.openTransaction()) {
            store.create(transaction, identity);
            store.writeUnenrolledAt(transaction, unenrolledAt);
            Files.writeString(store.root().resolve("some-file.txt"), "content");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var item = Item.builder().ref(new ItemRef(Kind.UNENROLLED_PROJECT, project, project)).title("Project")
                .outcome(null).endedAt(unenrolledAt).sizeBytes(123).durationDays(30)
                .durationSource(DurationSource.MACHINE).build();
        var opened = formAndDelete(List.of(item));
        var before = audit.size();

        engine().run(NOW);

        var job = journal.fold().job(opened.jobId()).orElseThrow();
        var newAudit = audit.subList(before, audit.size());
        assertAll("the unenrolled store",
                () -> assertFalse(Files.exists(store.root()), "the whole store is removed"),
                () -> assertEquals(JobState.DONE, job.state(), "the job reaches the done state"),
                () -> assertEquals(1, newAudit.size(), "one audit record is written"),
                () -> assertEquals("unenrolled_project", newAudit.getFirst().details().get("kind"),
                        "the record names the kind"),
                () -> assertEquals(project, newAudit.getFirst().details().get("project_id"),
                        "the record names the project"));
    }

    @Test
    @DisplayName("an unenrolled project keeps archived, live and epic usage rows before its store is removed")
    void unenrolledProjectStorePreservesUsageRows() {
        var project = project();
        var archivedPlan = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var livePlan = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var store = new ProjectStore(base, project);
        var identity = ProjectStoreIdentity.builder().projectId(project)
                .projectRoot(base.resolve("checkout").toAbsolutePath().toString()).displayName("Project")
                .createdAt(NOW.minusSeconds(86400)).build();
        var unenrolledAt = NOW.minusSeconds(40 * 86400L);
        try (var transaction = locks.openTransaction()) {
            store.create(transaction, identity);
            store.writeUnenrolledAt(transaction, unenrolledAt);
            var archived = store.directory(ProjectStore.Directory.ARCHIVE).resolve(archivedPlan);
            Files.createDirectories(archived);
            Files.write(archived.resolve("metrics.json"), metrics(NOW.minusSeconds(86400)));
            var live = store.directory(ProjectStore.Directory.PLANS).resolve(livePlan);
            Files.createDirectories(live);
            Files.write(live.resolve("metrics.json"), metrics(NOW.minusSeconds(86400)));
            var epic = store.directory(ProjectStore.Directory.EPICS).resolve(epicId);
            Files.createDirectories(epic);
            Files.write(epic.resolve("metrics.json"), metrics(NOW.minusSeconds(86400)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var item = Item.builder().ref(new ItemRef(Kind.UNENROLLED_PROJECT, project, project)).title("Project")
                .outcome(null).endedAt(unenrolledAt).sizeBytes(123).durationDays(30)
                .durationSource(DurationSource.MACHINE).build();
        var opened = formAndDelete(List.of(item));

        engine().run(NOW);

        var rows = usage.storedRows();
        assertAll("the preserved unenrolled usage",
                () -> assertFalse(Files.exists(store.root()), "the whole store is removed"),
                () -> assertEquals(JobState.DONE, journal.fold().job(opened.jobId()).orElseThrow().state(),
                        "the job reaches the done state"),
                () -> assertEquals(3, rows.size(), "one aggregate row is preserved per plan and epic"),
                () -> assertTrue(rows.stream().anyMatch(row -> archivedPlan.equals(row.planId())),
                        "the archived plan row is preserved"),
                () -> assertTrue(rows.stream().anyMatch(row -> livePlan.equals(row.planId())),
                        "the live plan row is preserved"),
                () -> assertTrue(rows.stream().anyMatch(row -> epicId.equals(row.epicId())),
                        "the epic row is preserved"),
                () -> assertTrue(rows.stream().allMatch(row -> Long.valueOf(100L).equals(row.tokensIn())),
                        "the preserved rows carry the token figures"));
    }

    @Test
    @DisplayName("a project enrolled again before its turn is skipped as no_longer_due")
    void noLongerDueItemIsSkipped() {
        var project = project();
        var store = new ProjectStore(base, project);
        var identity = ProjectStoreIdentity.builder().projectId(project)
                .projectRoot(base.resolve("checkout").toAbsolutePath().toString()).displayName("Project")
                .createdAt(NOW.minusSeconds(86400)).build();
        var unenrolledAt = NOW.minusSeconds(40 * 86400L);
        try (var transaction = locks.openTransaction()) {
            store.create(transaction, identity);
            store.writeUnenrolledAt(transaction, unenrolledAt);
        }
        var item = Item.builder().ref(new ItemRef(Kind.UNENROLLED_PROJECT, project, project)).title("Project")
                .outcome(null).endedAt(unenrolledAt).sizeBytes(123).durationDays(30)
                .durationSource(DurationSource.MACHINE).build();
        var opened = formAndDelete(List.of(item));
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(store.lockKey());
            store.startEnrolment(transaction, NOW);
        }
        var before = audit.size();

        engine().run(NOW);

        var job = journal.fold().job(opened.jobId()).orElseThrow();
        var skipped = events().stream().filter(event -> event.event() == Event.DELETED
                && event.ref() != null && item.ref().equals(event.ref())).toList();
        assertAll("the skipped item",
                () -> assertTrue(Files.exists(store.root()), "the store stays on disk"),
                () -> assertEquals(JobState.DONE, job.state(), "the job ends in the done state"),
                () -> assertEquals(1, skipped.size(), "one deleted event records the skip"),
                () -> assertEquals("no_longer_due", skipped.getFirst().reason(), "the reason is no_longer_due"),
                () -> assertEquals(before, audit.size(), "a skipped item writes no cleanup_deleted record"));
    }

    @Test
    @DisplayName("an open job deletes nothing")
    void openJobDeletesNothing() {
        var project = project();
        var jobId = writeEndedJob(project, NOW.minusSeconds(86400));
        var log = JobRecordStore.ofProject(base, project).logPath(jobId);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            journal.openJob(transaction, audit::add, List.of(logItem(project, jobId)));
        }

        var processed = engine().run(NOW);

        assertAll("the open job",
                () -> assertEquals(0, processed, "no item is processed for an open job"),
                () -> assertTrue(Files.exists(log), "the log stays on disk"));
    }
}
