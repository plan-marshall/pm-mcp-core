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

import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.NeedsOperatorSource;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.store.CleanupDecisions;
import de.planmarshall.core.store.CleanupEvent;
import de.planmarshall.core.store.CleanupEvent.Channel;
import de.planmarshall.core.store.CleanupEvent.DurationSource;
import de.planmarshall.core.store.CleanupEvent.Kind;
import de.planmarshall.core.store.CleanupJournal;
import de.planmarshall.core.store.CleanupJournal.JobState;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.JournalReportSink;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ProjectStoreIdentity;
import de.planmarshall.core.store.ReportChannel;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportId;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.config.CleanupDuration;
import de.planmarshall.runtime.config.CleanupSettings;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The cleanup's due check and job formation (PM-ARCH-10, Timeouts &amp; Budgets § One Cleanup): the first pass after
 * the start and the first pass of each UTC day compute the due work history and form one job with one
 * {@code system.cleanup_due} report; the never-due list, the kept list, the postponed job's reopening after its
 * reminder, the project's duration over the machine's and the {@code cleanup_due} contribution of the needs-operator
 * summary.
 */
@EnableGeneratorController
@DisplayName("Cleanup check")
class CleanupCheckTest {

    private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");
    private static final Instant OLD = NOW.minus(40, ChronoUnit.DAYS);

    @TempDir
    Path base;

    private final List<AuditEvent> audit = new ArrayList<>();
    private FileLockManager locks;
    private String project;
    private Clock clock;
    private CleanupJournal journal;
    private ReportJournal reports;
    private ReportSink reportSink;

    @BeforeEach
    void setUp() {
        locks = new FileLockManager(audit::add);
        clock = Clock.fixed(NOW, ZoneOffset.UTC);
        project = "proj-" + CoreGenerators.lowerCaseWords(3, 8).next();
        journal = new CleanupJournal(base, clock);
        reports = new ReportJournal(base, clock);
        reportSink = new JournalReportSink(reports, locks, audit::add);
    }

    private CleanupCheck check(int plansDays, int reportsDays) {
        return check(fixed(settings(plansDays, 30, 30, reportsDays, 30)));
    }

    private CleanupCheck check(CleanupCheck.Settings settings) {
        return new CleanupCheck(base, locks, audit::add, clock, reportSink, journal, reports, settings);
    }

    private static CleanupSettings settings(int plansDays, int epicsDays, int logsDays, int reportsDays,
            int unenrolledDays) {
        return CleanupSettings.builder()
                .plansAfterDays(setting(CleanupDuration.ofDays(plansDays)))
                .epicsAfterDays(setting(CleanupDuration.ofDays(epicsDays)))
                .logsAfterDays(setting(CleanupDuration.ofDays(logsDays)))
                .reportsAfterDays(setting(CleanupDuration.ofDays(reportsDays)))
                .unenrolledAfterDays(setting(CleanupDuration.ofDays(unenrolledDays)))
                .remindAfterDays(new CleanupSettings.Setting<>(3, CleanupSettings.Source.DEFAULT))
                .taskRecordsDays(new CleanupSettings.Setting<>(5, CleanupSettings.Source.DEFAULT))
                .retiredLessonBodiesDays(new CleanupSettings.Setting<>(0, CleanupSettings.Source.DEFAULT))
                .archConstraintQuietDays(new CleanupSettings.Setting<>(90, CleanupSettings.Source.DEFAULT))
                .workspaceRowsDays(new CleanupSettings.Setting<>(90, CleanupSettings.Source.DEFAULT)).build();
    }

    private static CleanupSettings.Setting<CleanupDuration> setting(CleanupDuration duration) {
        return new CleanupSettings.Setting<>(duration, CleanupSettings.Source.MACHINE);
    }

    private static CleanupCheck.Settings fixed(CleanupSettings settings) {
        return splitSettings(settings, settings);
    }

    private static CleanupCheck.Settings splitSettings(CleanupSettings project, CleanupSettings machine) {
        CleanupCheck.Settings mock = createNiceMock(CleanupCheck.Settings.class);
        expect(mock.forProject(anyString())).andReturn(project).anyTimes();
        expect(mock.machine()).andReturn(machine).anyTimes();
        replay(mock);
        return mock;
    }

    private void writeLivePlan(String planId, Instant updatedAt) {
        var status = WorkflowStatus.builder().scopeType(JournalScopeType.PLAN).scopeId(planId)
                .title("Plan " + planId).phase("phase-5-execute").state("execute.implement")
                .callStack(List.of()).policyCounters(Map.of()).waiverRequests(List.of())
                .retryCounters(RetryCounters.empty()).activeJobs(Map.of()).activeTasks(Map.of())
                .createdAt(updatedAt.minusSeconds(3600)).phaseEnteredAt(updatedAt).updatedAt(updatedAt).retained(Map.of())
                .build();
        var file = base.resolve("projects").resolve(project).resolve("plans").resolve(planId).resolve("mcp")
                .resolve("status.json");
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, WorkflowStatusCodec.write(status));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void writeArchivedPlan(String planId, Instant endedAt, boolean undischargedOwed) {
        var owed = undischargedOwed
                ? "[{\"owed_id\":\"O-1\",\"kind\":\"capture_ref_retained\",\"what\":\"capture\","
                + "\"discharger\":\"operator\",\"incurred_by_step\":\"finalize\",\"incurred_at\":\""
                + endedAt + "\",\"discharge_proof\":null,\"discharged_at\":null}]"
                : null;
        var status = WorkflowStatus.builder().scopeType(JournalScopeType.PLAN).scopeId(planId)
                .title("Plan " + planId).phase("completed").state("plan.ended").outcome(PlanOutcome.MERGED)
                .callStack(List.of()).policyCounters(Map.of()).waiverRequests(List.of())
                .retryCounters(RetryCounters.empty()).activeJobs(Map.of()).activeTasks(Map.of())
                .createdAt(endedAt.minusSeconds(3600)).phaseEnteredAt(endedAt).updatedAt(endedAt)
                .retained(owed == null ? Map.of() : Map.of("owed", owed)).build();
        var file = base.resolve("projects").resolve(project).resolve("archive").resolve(planId).resolve("mcp")
                .resolve("status.json");
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, WorkflowStatusCodec.write(status));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void writeArchivedEpic(String epicId, Instant endedAt) {
        var status = WorkflowStatus.builder().scopeType(JournalScopeType.EPIC).scopeId(epicId)
                .phase("epic").state("epic.archived").terminalReason("completed")
                .callStack(List.of()).policyCounters(Map.of()).waiverRequests(List.of())
                .retryCounters(RetryCounters.empty()).activeJobs(Map.of()).activeTasks(Map.of())
                .createdAt(endedAt.minusSeconds(3600)).phaseEnteredAt(endedAt).updatedAt(endedAt)
                .retained(Map.of()).build();
        var file = base.resolve("projects").resolve(project).resolve("epics").resolve(epicId).resolve("status.json");
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, WorkflowStatusCodec.write(status));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void writeJobLog(JobId jobId, Instant endedAt) {
        var store = JobRecordStore.ofProject(base, project);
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
            Files.writeString(store.logPath(jobId), "log " + jobId.value());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void writeMachineJobLog(JobId jobId, Instant endedAt) {
        var store = JobRecordStore.ofMachine(base);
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
            Files.writeString(store.logPath(jobId), "machine log " + jobId.value());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private ReportId writeReport(Instant at, boolean read) {
        var oldClock = Clock.fixed(at, ZoneOffset.UTC);
        var oldJournal = new ReportJournal(base, oldClock);
        ReportId id;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(oldJournal.lockKey());
            var written = oldJournal.append(transaction, audit::add, ReportKind.PLAN_STARTED,
                    ReportFrom.plan(project, "plan-" + CoreGenerators.lowerCaseWords(3, 8).next()),
                    Map.of("plan_id", "a-plan"), Map.of(), null);
            id = written.reportId();
            if (read) {
                oldJournal.markRead(transaction, audit::add, List.of(id), ReportChannel.CLI, null);
            }
        }
        return id;
    }

    /** Takes the read of a report back at an instant. */
    private void takeBack(ReportId id, Instant at) {
        var journalThen = new ReportJournal(base, Clock.fixed(at, ZoneOffset.UTC));
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journalThen.lockKey());
            journalThen.markUnread(transaction, audit::add, List.of(id), ReportChannel.CLI, null);
        }
    }

    private ReportId writeReadReport(ReportKind kind, ReportFrom from) {
        var oldJournal = new ReportJournal(base, Clock.fixed(OLD, ZoneOffset.UTC));
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(oldJournal.lockKey());
            var written = oldJournal.append(transaction, audit::add, kind, from, Map.of(), Map.of(), null);
            oldJournal.markRead(transaction, audit::add, List.of(written.reportId()), ReportChannel.CLI, null);
            return written.reportId();
        }
    }

    private Path projectDirectory(String name) {
        return base.resolve("projects").resolve(project).resolve(name);
    }

    /** Replaces the store by its tombstone, as the cleanup of the epic or of the archived plan leaves it. */
    private static void replaceByTombstone(Path directory) throws IOException {
        try (var walk = Files.walk(directory)) {
            for (var path : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
        Files.createDirectories(directory);
        Files.writeString(directory.resolve("deleted.json"), "{}");
    }

    private List<String> dueReportIds() {
        return jobs().stream().flatMap(job -> job.items().stream()).map(CleanupEvent.Item::ref)
                .filter(ref -> ref.kind() == Kind.REPORT).map(CleanupEvent.ItemRef::id).toList();
    }

    @Test
    @DisplayName("a report taken back is never due, however long ago it was read")
    void aReportTakenBackIsNeverDue() {
        var left = writeReport(OLD, true);
        var takenBack = writeReport(OLD, true);
        takeBack(takenBack, OLD);

        check(30, 30).check(NOW);

        assertEquals(List.of(left.value()), dueReportIds(), "only the report still read is due");
    }

    @Nested
    @DisplayName("The report of an end is the proof that the end was reported")
    class EndReports {

        @Test
        @DisplayName("a read epic.ended is not due while epics/<epic_id>/ stands and due behind its tombstone")
        void epicEndedIsDueOnlyBehindTheTombstone() throws Exception {
            var epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 8).next();
            writeArchivedEpic(epicId, NOW);
            var report = writeReadReport(ReportKind.EPIC_ENDED, ReportFrom.epic(project, epicId));

            check(30, 30).check(NOW);
            var whileTheStoreStands = dueReportIds();
            replaceByTombstone(projectDirectory("epics").resolve(epicId));
            check(30, 30).check(NOW);

            assertAll(
                    () -> assertEquals(List.of(), whileTheStoreStands, "the report stays while the store stands"),
                    () -> assertEquals(List.of(report.value()), dueReportIds(),
                            "the report is due behind the tombstone"));
        }

        @Test
        @DisplayName("a read plan.ended is not due while the live store or the archive entry of the plan stands")
        void planEndedIsDueOnlyWithoutLiveStoreAndArchiveEntry() throws Exception {
            var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
            var report = writeReadReport(ReportKind.PLAN_ENDED, ReportFrom.plan(project, planId));
            writeLivePlan(planId, NOW);

            check(30, 30).check(NOW);
            var withTheLiveStore = dueReportIds();
            Files.move(projectDirectory("plans").resolve(planId), Files.createDirectories(
                    projectDirectory("archive")).resolve(planId));
            check(30, 30).check(NOW);
            var withTheArchiveEntry = dueReportIds();
            replaceByTombstone(projectDirectory("archive").resolve(planId));
            check(30, 30).check(NOW);

            assertAll(
                    () -> assertEquals(List.of(), withTheLiveStore, "the live store keeps the report"),
                    () -> assertEquals(List.of(), withTheArchiveEntry, "the archive entry keeps the report"),
                    () -> assertEquals(List.of(report.value()), dueReportIds(),
                            "the report is due behind the tombstone"));
        }

        @Test
        @DisplayName("a store that cannot be listed keeps the report: a file stands where the directory belongs")
        void aStoreThatCannotBeReadKeepsTheReport() throws Exception {
            var epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 8).next();
            var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
            writeReadReport(ReportKind.EPIC_ENDED, ReportFrom.epic(project, epicId));
            writeReadReport(ReportKind.PLAN_ENDED, ReportFrom.plan(project, planId));
            Files.writeString(Files.createDirectories(projectDirectory("epics")).resolve(epicId), "no directory");
            Files.writeString(Files.createDirectories(projectDirectory("archive")).resolve(planId), "no directory");

            check(30, 30).check(NOW);

            assertEquals(List.of(), dueReportIds(), "an unreadable store keeps the report of its end");
        }

        @Test
        @DisplayName("control: a read report of another kind is due beside a standing store, an unread end never")
        void anotherKindIsDueAndAnUnreadEndNever() {
            var epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 8).next();
            writeArchivedEpic(epicId, NOW);
            var through = writeReadReport(ReportKind.EPIC_THROUGH, ReportFrom.epic(project, epicId));
            var machine = writeReadReport(ReportKind.EPIC_ENDED, ReportFrom.machine());
            var oldJournal = new ReportJournal(base, Clock.fixed(OLD, ZoneOffset.UTC));
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(oldJournal.lockKey());
                // "epic-gone" names an epic no store was ever written for: the control of an end without a store.
                oldJournal.append(transaction, audit::add, ReportKind.EPIC_ENDED,
                        ReportFrom.epic(project, "epic-gone"), Map.of(), Map.of(), null);
            }

            check(30, 30).check(NOW);

            assertEquals(List.of(through.value(), machine.value()), dueReportIds(),
                    "another kind and an end without an epic are due");
        }
    }

    private CleanupJournal.Job onlyJob() {
        var jobs = journal.fold().jobs();
        assertEquals(1, jobs.size(), "exactly one cleanup job is formed");
        return jobs.getFirst();
    }

    private List<CleanupJournal.Job> jobs() {
        return journal.fold().jobs();
    }

    @Test
    @DisplayName("a due archived plan forms one job with one cleanup_due report once per day")
    void dueArchivedPlanFormsOneJobAndOneReportPerDay() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        writeArchivedPlan(planId, OLD, false);
        var check = check(30, 30);

        var first = check.run(project, NOW);
        var second = check.run(project, NOW.plusSeconds(3600));

        var job = onlyJob();
        var reportFold = reports.fold();
        assertAll("the due plan job",
                () -> assertInstanceOf(RecoveryStep.Outcome.Done.class, first, "the check step is done"),
                () -> assertEquals(JobState.OPEN, job.state(), "the job is open after the check"),
                () -> assertEquals(1, job.items().size(), "one item is in the job"),
                () -> assertEquals(Kind.PLAN, job.items().getFirst().ref().kind(), "the item is the plan"),
                () -> assertEquals(planId, job.items().getFirst().ref().id(), "the item names the plan"),
                () -> assertEquals(30, job.items().getFirst().durationDays(), "the duration is thirty days"),
                () -> assertEquals(DurationSource.MACHINE, job.items().getFirst().durationSource(),
                        "the duration came from the machine"),
                () -> assertEquals(1, reportFold.reports().size(), "one report is written per job"),
                () -> assertEquals(ReportKind.SYSTEM_CLEANUP_DUE, reportFold.reports().getFirst().kind(),
                        "the report is system.cleanup_due"),
                () -> assertEquals(ReportFrom.machine(), reportFold.reports().getFirst().from(),
                        "the report comes from the machine"),
                () -> assertEquals("1", reportFold.reports().getFirst().subject().args().get("plan"),
                        "the report carries the count per kind"),
                () -> assertEquals(job.jobId().value(),
                        reportFold.reports().getFirst().subject().args().get("job_id"),
                        "the report names the job"),
                () -> assertEquals("/api/v1/system/cleanup", reportFold.reports().getFirst().detail(),
                        "the report's detail is the cleanup job"),
                () -> assertNotNull(second, "the second run of the day succeeds"));
    }

    @Test
    @DisplayName("a never duration, an owed plan, a live plan and an unread report never form")
    void neverDueItemsStayOutOfTheJob() {
        var owedPlan = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        writeArchivedPlan(owedPlan, OLD, true);
        writeReport(OLD, false);
        writeLivePlan("plan-" + CoreGenerators.lowerCaseWords(3, 8).next(), OLD);
        var pending = base.resolve("projects").resolve(project).resolve("pending").resolve("ent-0123456789abcdef");
        try {
            Files.createDirectories(pending);
            Files.writeString(pending.resolve("entry.toml"), "requested_at = \"" + OLD + "\"\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var check = check(fixed(settings(30, 30, 30, 30, 30)));

        var outcome = check.run(project, NOW);

        assertAll("the never-due items",
                () -> assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the check step is done"),
                () -> assertTrue(jobs().isEmpty(), "no job is formed for never-due items"),
                () -> assertEquals(1, reports.fold().reports().size(), "the unread report is not the report of a job"));
    }

    @Test
    @DisplayName("a never configured plan duration keeps its kind out of the job")
    void neverDurationKeepsItsKindOut() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        writeArchivedPlan(planId, OLD, false);
        var neverCheck = new CleanupCheck(base, locks, audit::add, clock, reportSink, journal, reports,
                fixed(CleanupSettings.builder()
                        .plansAfterDays(new CleanupSettings.Setting<>(CleanupDuration.never(),
                                CleanupSettings.Source.MACHINE))
                        .epicsAfterDays(setting(CleanupDuration.ofDays(30)))
                        .logsAfterDays(setting(CleanupDuration.ofDays(30)))
                        .reportsAfterDays(setting(CleanupDuration.ofDays(30)))
                        .unenrolledAfterDays(setting(CleanupDuration.ofDays(30)))
                        .remindAfterDays(new CleanupSettings.Setting<>(3, CleanupSettings.Source.DEFAULT))
                        .taskRecordsDays(new CleanupSettings.Setting<>(5, CleanupSettings.Source.DEFAULT))
                        .retiredLessonBodiesDays(new CleanupSettings.Setting<>(0, CleanupSettings.Source.DEFAULT))
                        .archConstraintQuietDays(new CleanupSettings.Setting<>(90, CleanupSettings.Source.DEFAULT))
                        .workspaceRowsDays(new CleanupSettings.Setting<>(90, CleanupSettings.Source.DEFAULT))
                        .build()));

        neverCheck.run(project, NOW);

        assertTrue(jobs().isEmpty(), "a never duration forms no job");
    }

    @Test
    @DisplayName("several due items form one job and exactly one report")
    void severalDueItemsFormOneJobAndOneReport() {
        writeArchivedPlan("plan-" + CoreGenerators.lowerCaseWords(3, 8).next(), OLD, false);
        writeArchivedPlan("plan-" + CoreGenerators.lowerCaseWords(3, 8).next(), OLD, false);
        writeArchivedEpic("epic-" + CoreGenerators.lowerCaseWords(3, 8).next(), OLD);
        var check = check(30, 30);

        check.run(project, NOW);

        assertAll("the several due items",
                () -> assertEquals(1, jobs().size(), "one job is formed for all due items"),
                () -> assertEquals(3, onlyJob().items().size(), "all three due items are in the job"),
                () -> assertEquals(1, reports.fold().reports().size(), "one report is written for the job"));
    }

    @Test
    @DisplayName("an item younger than its duration is not due and forms no job")
    void youngItemIsNotDue() {
        writeArchivedPlan("plan-" + CoreGenerators.lowerCaseWords(3, 8).next(), NOW.minus(10, ChronoUnit.DAYS),
                false);

        check(30, 30).run(project, NOW);

        assertAll("the young plan",
                () -> assertTrue(jobs().isEmpty(), "no job is formed for a young item"),
                () -> assertTrue(reports.fold().reports().isEmpty(), "no report is written for a young item"));
    }

    @Test
    @DisplayName("an ended machine-scope job's log is due with no project id")
    void machineJobLogIsDue() {
        var jobId = new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next());
        writeMachineJobLog(jobId, OLD);

        check(30, 30).run(project, NOW);

        var job = onlyJob();
        assertAll("the machine job log",
                () -> assertEquals(1, job.items().size(), "the machine job log is the one item"),
                () -> assertEquals(Kind.JOB_LOG, job.items().getFirst().ref().kind(), "the item is a job log"),
                () -> assertEquals(jobId.value(), job.items().getFirst().ref().id(), "the item names the job"),
                () -> assertNull(job.items().getFirst().ref().projectId(), "the item has no project"));
    }

    @Test
    @DisplayName("a machine job log reads the machine duration not a project override")
    void machineJobLogIgnoresProjectDurationOverride() {
        writeLivePlan("plan-" + CoreGenerators.lowerCaseWords(3, 8).next(), OLD);
        var jobId = new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next());
        writeMachineJobLog(jobId, OLD);
        var machineSettings = settings(30, 30, 30, 30, 30);
        var projectSettings = settings(30, 30, 1000, 30, 30);

        check(splitSettings(projectSettings, machineSettings)).run(project, NOW);

        var job = onlyJob();
        assertAll("the machine job log duration",
                () -> assertEquals(1, job.items().size(), "the machine job log is due by the machine duration"),
                () -> assertEquals(Kind.JOB_LOG, job.items().getFirst().ref().kind(), "the item is a job log"),
                () -> assertEquals(jobId.value(), job.items().getFirst().ref().id(), "the item names the job"));
    }

    @Test
    @DisplayName("a kept item never forms again after the job is ignored")
    void keptItemNeverFormsAgain() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        writeArchivedPlan(planId, OLD, false);
        var check = check(30, 30);
        check.run(project, NOW);
        var job = onlyJob();
        var decisions = new CleanupDecisions(journal, clock);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            decisions.ignore(transaction, audit::add, job.jobId(), Channel.CLI, null);
        }

        check.run(project, NOW.plus(1, ChronoUnit.DAYS));
        var contributions = check.contributions();

        assertAll("the kept item",
                () -> assertEquals(1, jobs().size(), "no second job forms for the kept item"),
                () -> assertTrue(contributions.isEmpty(), "a decided job contributes no cleanup_due"));
    }

    @Test
    @DisplayName("a postponed job reopens after its reminder with a new report")
    void postponedJobReopensAfterRemindAt() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        writeArchivedPlan(planId, OLD, false);
        var check = check(30, 30);
        check.run(project, NOW);
        var job = onlyJob();
        var remindAt = NOW.plus(3, ChronoUnit.DAYS);
        var decisions = new CleanupDecisions(journal, clock);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            decisions.remind(transaction, audit::add, job.jobId(), remindAt, Channel.CLI, null);
        }
        writeArchivedPlan("plan-" + CoreGenerators.lowerCaseWords(3, 8).next(), OLD, false);

        check.run(project, NOW.plus(1, ChronoUnit.DAYS));
        var beforeReminder = jobs();
        check.run(project, remindAt.plusSeconds(1));
        var afterReminder = jobs();

        assertAll("the postponed job",
                () -> assertEquals(1, beforeReminder.size(), "no job opens before the reminder"),
                () -> assertEquals(2, afterReminder.size(), "a new job opens after the reminder"),
                () -> assertEquals(job.items(), afterReminder.get(1).items(), "the new job has the same items"),
                () -> assertEquals(2, reports.fold().reports().size(), "the new job writes a new report"));
    }

    @Test
    @DisplayName("a reopened postponed job is retired and a new due item forms its own job")
    void reopenedPostponedJobIsRetired() {
        var firstPlan = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        writeArchivedPlan(firstPlan, OLD, false);
        var check = check(30, 30);
        check.run(project, NOW);
        var firstJob = onlyJob();
        var remindAt = NOW.plus(1, ChronoUnit.DAYS);
        var decisions = new CleanupDecisions(journal, clock);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            decisions.remind(transaction, audit::add, firstJob.jobId(), remindAt, Channel.CLI, null);
        }
        check.run(project, remindAt.plusSeconds(1));
        var reopened = jobs().get(1);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            decisions.ignore(transaction, audit::add, reopened.jobId(), Channel.CLI, null);
        }
        var secondPlan = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        writeArchivedPlan(secondPlan, OLD, false);
        var reportsBefore = reports.fold().reports().size();

        check.run(project, remindAt.plus(2, ChronoUnit.DAYS));

        var allJobs = jobs();
        var third = allJobs.getLast();
        var firstRefs = firstJob.items().stream().map(CleanupEvent.Item::ref).toList();
        var thirdRefs = third.items().stream().map(CleanupEvent.Item::ref).toList();
        assertAll("the reopened postponed job is retired",
                () -> assertEquals(3, allJobs.size(), "three checks form three jobs in total"),
                () -> assertEquals(1, third.items().size(), "the third job holds only the new due item"),
                () -> assertEquals(secondPlan, third.items().getFirst().ref().id(),
                        "the third job names the new due plan"),
                () -> assertTrue(thirdRefs.stream().noneMatch(firstRefs::contains),
                        "the third job re-offers none of the reopened items"),
                () -> assertEquals(reportsBefore + 1, reports.fold().reports().size(),
                        "the third check writes one new cleanup due report"));
    }

    @Test
    @DisplayName("an open job contributes one cleanup_due item and a decided job none")
    void openJobContributesCleanupDue() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        writeArchivedPlan(planId, OLD, false);
        var check = check(30, 30);

        check.run(project, NOW);
        var open = check.contributions();
        var job = onlyJob();
        var decisions = new CleanupDecisions(journal, clock);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            decisions.ignore(transaction, audit::add, job.jobId(), Channel.CLI, null);
        }
        var decided = check.contributions();

        assertAll("the needs-operator contributions",
                () -> assertEquals(1, open.size(), "one kind is contributed for an open job"),
                () -> assertEquals(NeedsOperatorSource.Kind.CLEANUP_DUE, open.getFirst().kind(),
                        "the kind is cleanup_due"),
                () -> assertEquals(1, open.getFirst().count(), "one open job is counted"),
                () -> assertEquals(NOW, open.getFirst().since(), "the entry waits since the job was opened"),
                () -> assertEquals("/api/v1/system/cleanup", open.getFirst().address(),
                        "the address is the cleanup endpoint"),
                () -> assertTrue(decided.isEmpty(), "a decided job contributes nothing"));
    }

    @Test
    @DisplayName("an item that becomes due while a job is open waits for the next job")
    void dueItemsWaitWhileAJobIsOpen() {
        var first = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var second = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        writeArchivedPlan(first, OLD, false);
        var check = check(30, 30);
        check.run(project, NOW);
        writeArchivedPlan(second, OLD, false);

        check.run(project, NOW.plus(1, ChronoUnit.DAYS));
        var stillOne = jobs();
        var job = onlyJob();
        var decisions = new CleanupDecisions(journal, clock);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            decisions.ignore(transaction, audit::add, job.jobId(), Channel.CLI, null);
        }
        check.run(project, NOW.plus(2, ChronoUnit.DAYS));

        assertAll("the waiting item",
                () -> assertEquals(1, stillOne.size(), "no job forms while one is open"),
                () -> assertEquals(2, jobs().size(), "the next check forms a new job"),
                () -> assertEquals(second, jobs().get(1).items().getFirst().ref().id(),
                        "the new job holds the newly due item"));
    }

    @Test
    @DisplayName("read reports and ended job logs are due only when past their durations")
    void readReportsAndJobLogsAreDue() {
        var readId = writeReport(OLD, true);
        var unreadId = writeReport(OLD, false);
        var jobId = new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next());
        writeJobLog(jobId, OLD);
        var check = check(30, 30);

        check.run(project, NOW);

        var job = onlyJob();
        var refs = job.items().stream().map(CleanupEvent.Item::ref).toList();
        assertAll("the reports and logs",
                () -> assertEquals(2, job.items().size(), "the read report and the job log are due"),
                () -> assertTrue(refs.stream().anyMatch(ref -> ref.kind() == Kind.REPORT
                        && readId.value().equals(ref.id())), "the read report is due"),
                () -> assertTrue(refs.stream().noneMatch(ref -> ref.kind() == Kind.REPORT
                        && unreadId.value().equals(ref.id())), "the unread report is never due"),
                () -> assertTrue(refs.stream().anyMatch(ref -> ref.kind() == Kind.JOB_LOG
                        && jobId.value().equals(ref.id())), "the ended job's log is due"));
    }

    @Test
    @DisplayName("an archived epic's machine store is due when its last write is older than its duration")
    void archivedEpicIsDue() {
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 8).next();
        writeArchivedEpic(epicId, OLD);
        var check = check(30, 30);

        check.run(project, NOW);

        var job = onlyJob();
        assertAll("the archived epic",
                () -> assertEquals(Kind.EPIC, job.items().getFirst().ref().kind(), "the item is the epic"),
                () -> assertEquals(epicId, job.items().getFirst().ref().id(), "the item names the epic"),
                () -> assertEquals("completed", job.items().getFirst().outcome(), "the epic's reason is carried"));
    }

    @Test
    @DisplayName("an unenrolled project's store is due whole after its unenrolment age")
    void unenrolledProjectStoreIsDue() {
        var store = new ProjectStore(base, project);
        var identity = ProjectStoreIdentity.builder().projectId(project)
                .projectRoot(base.resolve("checkout").toAbsolutePath().toString())
                .displayName("Project " + project)
                .createdAt(OLD.minusSeconds(3600)).build();
        try (var transaction = locks.openTransaction()) {
            store.create(transaction, identity);
            store.writeUnenrolledAt(transaction, OLD);
        }
        var check = check(30, 30);

        check.run(project, NOW);

        var job = onlyJob();
        assertAll("the unenrolled store",
                () -> assertEquals(Kind.UNENROLLED_PROJECT, job.items().getFirst().ref().kind(),
                        "the item is the unenrolled project"),
                () -> assertEquals(project, job.items().getFirst().ref().id(), "the item names the project"),
                () -> assertEquals("Project " + project, job.items().getFirst().title(), "the title is the name"));
    }

    @Test
    @DisplayName("an empty store forms no job and writes no report")
    void emptyStoreFormsNoJob() {
        var outcome = check(30, 30).run(project, NOW);

        assertAll("the empty store",
                () -> assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the check step is done"),
                () -> assertTrue(jobs().isEmpty(), "no job is formed in an empty store"),
                () -> assertTrue(reports.fold().reports().isEmpty(), "no report is written in an empty store"));
    }

    @Test
    @DisplayName("a tombstoned, status-less or unreadable archive entry is never due")
    void tombstonedAndUnreadableArchivesStayOut() {
        var tombstoned = base.resolve("projects").resolve(project).resolve("archive").resolve("plan-old");
        var statusless = base.resolve("projects").resolve(project).resolve("epics").resolve("epic-old");
        var unreadable = base.resolve("projects").resolve(project).resolve("archive").resolve("plan-bad");
        try {
            Files.createDirectories(tombstoned);
            Files.writeString(tombstoned.resolve("deleted.json"), "{}");
            Files.createDirectories(statusless);
            Files.createDirectories(unreadable.resolve("mcp"));
            Files.writeString(unreadable.resolve("mcp").resolve("status.json"), "{bad");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        check(30, 30).run(project, NOW);

        assertTrue(jobs().isEmpty(), "none of the invalid archive entries is due");
    }

    @Test
    @DisplayName("an unreadable, unsettled or log-less job record is skipped")
    void unreadableUnsettledAndLoglessJobsAreSkipped() {
        var store = JobRecordStore.ofProject(base, project);
        var unreadableId = new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next());
        var loglessId = new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next());
        writeJobLog(loglessId, OLD);
        try {
            Files.delete(store.logPath(loglessId));
            Files.writeString(store.recordPath(unreadableId), "{bad");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var machine = JobRecordStore.ofMachine(base);
        var machineBad = new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next());
        writeMachineJobLog(machineBad, OLD);
        try {
            Files.delete(machine.logPath(machineBad));
            Files.writeString(machine.recordPath(machineBad), "{bad");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        check(30, 30).run(project, NOW);

        assertTrue(jobs().isEmpty(), "no due job log is formed from invalid records");
    }

    @Test
    @DisplayName("an unreadable report journal is a fault of the check")
    void unreadableReportJournalIsAFault() {
        try {
            Files.createDirectories(reports.file().getParent());
            Files.writeString(reports.file(), "{bad\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        var faultyCheck = check(30, 30);

        assertThrows(IllegalStateException.class, () -> faultyCheck.run(project, NOW),
                "an unreadable report journal fails the check");
    }

    @Test
    @DisplayName("absent settings report the compiled default duration source")
    void defaultSettingsSource() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        writeArchivedPlan(planId, OLD, false);

        new CleanupCheck(base, locks, audit::add, clock, reportSink).run(project, NOW);

        var job = onlyJob();
        assertAll("the default settings",
                () -> assertEquals(30, job.items().getFirst().durationDays(), "the compiled default duration applies"),
                () -> assertEquals(DurationSource.COMPILED_DEFAULT, job.items().getFirst().durationSource(),
                        "the source is the compiled default"));
    }

    @Test
    @DisplayName("unknown cleanup members are ignored while the known duration is read")
    void unknownCleanupMembersAreIgnored() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        writeArchivedPlan(planId, OLD, false);
        var machine = base.resolve("machine-config.json");
        try {
            Files.writeString(machine, "{\"format_version\":1,\"revision\":1,\"cleanup\":{"
                    + "\"plans_after_days\":30,\"flag\":true,\"other\":false,\"nested\":{\"x\":1}}}");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        new CleanupCheck(base, locks, audit::add, clock, reportSink).run(project, NOW);

        var job = onlyJob();
        assertAll("the configured duration",
                () -> assertEquals(30, job.items().getFirst().durationDays(), "the configured duration is read"),
                () -> assertEquals(DurationSource.MACHINE, job.items().getFirst().durationSource(),
                        "the source is the machine configuration"));
    }

    @Test
    @DisplayName("a known cleanup duration with a non-integer value is refused")
    void invalidKnownCleanupDurationIsRefused() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        writeArchivedPlan(planId, OLD, false);
        var machine = base.resolve("machine-config.json");
        try {
            Files.writeString(machine, "{\"format_version\":1,\"revision\":1,\"cleanup\":{\"plans_after_days\":7.5}}");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var check = new CleanupCheck(base, locks, audit::add, clock, reportSink);

        assertThrows(IllegalArgumentException.class, () -> check.run(project, NOW),
                "a non-integer known cleanup duration is refused");
    }

    @Test
    @DisplayName("a configuration root that is no object fails the check")
    void unreadableConfigurationRootFails() {
        try {
            Files.writeString(base.resolve("machine-config.json"), "[]");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        var faultyCheck = new CleanupCheck(base, locks, audit::add, clock,
                (kind, from, subject, body, detail) -> null);

        assertThrows(IllegalStateException.class, () -> faultyCheck.run(project, NOW),
                "a non-object configuration root is refused");
    }

    @Test
    @DisplayName("a project's own duration wins over the machine's and a machine never keeps its kind")
    void projectDurationWinsOverMachine() {
        writeArchivedPlan("plan-" + CoreGenerators.lowerCaseWords(3, 8).next(),
                NOW.minus(10, ChronoUnit.DAYS), false);
        var machine = base.resolve("machine-config.json");
        var local = base.resolve("projects").resolve(project).resolve("local-config.json");
        try {
            Files.writeString(machine, "{\"format_version\":1,\"revision\":1,\"cleanup\":{"
                    + "\"plans_after_days\":30,\"logs_after_days\":\"never\"}}");
            Files.createDirectories(local.getParent());
            Files.writeString(local, "{\"cleanup\":{\"plans_after_days\":7}}");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var check = new CleanupCheck(base, locks, audit::add, clock,
                (kind, from, subject, body, detail) -> null);

        check.run(project, NOW);

        var job = onlyJob();
        assertAll("the project's duration",
                () -> assertEquals(1, job.items().size(), "the plan is due by the project's seven days"),
                () -> assertEquals(7, job.items().getFirst().durationDays(), "the project's duration is used"),
                () -> assertEquals(DurationSource.PROJECT, job.items().getFirst().durationSource(),
                        "the source names the project"));
    }
}
