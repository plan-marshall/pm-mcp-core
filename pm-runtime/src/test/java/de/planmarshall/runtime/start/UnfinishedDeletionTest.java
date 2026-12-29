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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.store.ArchiveTombstone;
import de.planmarshall.core.store.CleanupDecisions;
import de.planmarshall.core.store.CleanupEvent;
import de.planmarshall.core.store.CleanupEvent.Channel;
import de.planmarshall.core.store.CleanupEvent.ItemRef;
import de.planmarshall.core.store.CleanupEvent.Kind;
import de.planmarshall.core.store.CleanupJournal;
import de.planmarshall.core.store.JournalReportSink;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.ReportChannel;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.lock.FileLockManager;

/**
 * A deletion of an archived plan or epic that failed or stopped half way (Timeouts &amp; Budgets § One Cleanup): the
 * next job has the item again until its tombstone stands alone, and the report of its end stays as long. The check,
 * the operator's decision and the engine run as in the daemon.
 */
@EnableGeneratorController
@DisplayName("An unfinished deletion")
class UnfinishedDeletionTest {

    private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");
    private static final Instant ENDED = NOW.minus(40, ChronoUnit.DAYS);
    /** The tombstone's file name: the contract of the filesystem layout. */
    private static final String TOMBSTONE = "deleted.json";

    @TempDir
    Path base;

    private final List<AuditEvent> audit = new ArrayList<>();
    private FileLockManager locks;
    private Clock clock;
    private CleanupJournal journal;
    private String project;
    private String id;

    @BeforeEach
    void setUp() {
        locks = new FileLockManager(audit::add);
        clock = Clock.fixed(NOW, ZoneOffset.UTC);
        journal = new CleanupJournal(base, clock);
        project = "proj-" + CoreGenerators.lowerCaseWords(3, 8).next();
        id = "item-" + CoreGenerators.lowerCaseWords(3, 8).next();
    }

    /** The two scopes the cleanup replaces by a tombstone. */
    enum Archived {
        PLAN(Kind.PLAN, "archive", "mcp/status.json"), EPIC(Kind.EPIC, "epics", "status.json");

        private final Kind kind;
        private final String parent;
        private final String status;

        Archived(Kind kind, String parent, String status) {
            this.kind = kind;
            this.parent = parent;
            this.status = status;
        }
    }

    private Path directory(Archived archived) {
        return base.resolve("projects").resolve(project).resolve(archived.parent).resolve(id);
    }

    /** The archived scope with its status, a file beside it and one in a directory of its own, and its read report. */
    private void archive(Archived archived) throws IOException {
        var status = WorkflowStatus.builder().scopeId(id).callStack(List.of()).policyCounters(Map.of())
                .waiverRequests(List.of()).retryCounters(RetryCounters.empty()).activeJobs(Map.of())
                .activeTasks(Map.of()).createdAt(ENDED.minusSeconds(3600)).phaseEnteredAt(ENDED).updatedAt(ENDED)
                .retained(Map.of());
        if (archived == Archived.PLAN) {
            status.scopeType(JournalScopeType.PLAN).title("Plan " + id).phase("completed").state("plan.ended")
                    .outcome(PlanOutcome.MERGED);
        } else {
            status.scopeType(JournalScopeType.EPIC).phase("completed").state("epic.archived")
                    .terminalReason("completed");
        }
        var directory = directory(archived);
        Files.createDirectories(directory.resolve(archived.status).getParent());
        Files.write(directory.resolve(archived.status), WorkflowStatusCodec.write(status.build()));
        Files.createDirectories(locked(archived));
        Files.writeString(locked(archived).resolve("turn.json"), "{}");
        Files.writeString(directory.resolve("zz-last.json"), "{}");
        var reports = new ReportJournal(base, Clock.fixed(ENDED, ZoneOffset.UTC));
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(reports.lockKey());
            var report = archived == Archived.PLAN
                    ? reports.append(transaction, audit::add, ReportKind.PLAN_ENDED, ReportFrom.plan(project, id),
                    Map.of(), Map.of(), null)
                    : reports.append(transaction, audit::add, ReportKind.EPIC_ENDED, ReportFrom.epic(project, id),
                    Map.of(), Map.of(), null);
            reports.markRead(transaction, audit::add, List.of(report.reportId()), ReportChannel.CLI, null);
        }
    }

    private Path locked(Archived archived) {
        return directory(archived).resolve("chat");
    }

    /** Forms the next job as the daily check does and decides it; the kinds of its items, none without a job. */
    private List<Kind> nextJob() {
        var sink = new JournalReportSink(new ReportJournal(base, clock), locks, audit::add);
        var opened = new CleanupCheck(base, locks, audit::add, clock, sink).check(NOW);
        opened.ifPresent(job -> {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                new CleanupDecisions(journal, clock).delete(transaction, audit::add, job.jobId(), List.of(),
                        Channel.CLI, null);
            }
        });
        return opened.stream().flatMap(job -> job.items().stream()).map(CleanupEvent.Item::ref).map(ItemRef::kind)
                .toList();
    }

    private void delete() {
        new CleanupEngine(base, locks, audit::add, clock).run(NOW);
    }

    private ArchiveTombstone tombstone(Archived archived) throws IOException {
        var file = directory(archived).resolve(TOMBSTONE);
        return ArchiveTombstone.read(file, Files.readAllBytes(file));
    }

    private List<String> children(Archived archived) throws IOException {
        try (var entries = Files.list(directory(archived))) {
            return entries.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Archived.class)
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a deletion that fails at a child is made good by the next job, and the end report stays until then")
    void failedDeletionIsDueAgain(Archived archived) throws Exception {
        archive(archived);
        var first = nextJob();
        Files.setPosixFilePermissions(locked(archived), PosixFilePermissions.fromString("r-x------"));
        try {
            assumeFalse(Files.isWritable(locked(archived)), "a directory without write permission");
            delete();
        } finally {
            Files.setPosixFilePermissions(locked(archived), PosixFilePermissions.fromString("rwx------"));
        }
        var firstChildGone = Files.notExists(directory(archived).resolve("zz-last.json"));
        var tombstoneAfterTheFailure = Files.exists(directory(archived).resolve(TOMBSTONE));
        var second = nextJob();
        delete();
        var third = nextJob();

        assertAll(
                () -> assertEquals(List.of(archived.kind), first, "the first job has the item alone"),
                () -> assertTrue(firstChildGone, "the first deletion removed a child"),
                () -> assertFalse(tombstoneAfterTheFailure, "the failed deletion leaves no tombstone"),
                () -> assertEquals(List.of(archived.kind), second, "the next job has the item and no report"),
                () -> assertEquals(List.of(TOMBSTONE), children(archived), "only the tombstone remains"),
                () -> assertEquals(ENDED, tombstone(archived).endedAt(), "the tombstone keeps when it ended"),
                () -> assertEquals(List.of(Kind.REPORT), third, "behind the tombstone the report is due"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Archived.class)
    @DisplayName("what a stop left beside the tombstone is due again, whether the status is among it or not")
    void leftoverBesideTheTombstoneIsDueAgain(Archived archived) throws Exception {
        archive(archived);
        var written = archived == Archived.PLAN
                ? ArchiveTombstone.plan(id, "Plan " + id, "merged", ENDED, NOW, "cln-0001")
                : ArchiveTombstone.epic(id, null, "completed", ENDED, NOW, "cln-0001");
        Files.write(directory(archived).resolve(TOMBSTONE), ArchiveTombstone.write(written));
        Files.delete(directory(archived).resolve(archived.status));

        var job = nextJob();
        delete();

        assertAll(
                () -> assertEquals(List.of(archived.kind), job, "the leftover is due and the report is kept"),
                () -> assertEquals(List.of(TOMBSTONE), children(archived), "only the tombstone remains"),
                () -> assertEquals(written.outcome(), tombstone(archived).outcome(), "the outcome is the same"),
                () -> assertEquals(written.terminalReason(), tombstone(archived).terminalReason(),
                        "the terminal reason is the same"),
                () -> assertEquals(ENDED, tombstone(archived).endedAt(), "the end is the same as before"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Archived.class)
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a deletion removes the status last, behind the tombstone, so no stop leaves a store without both")
    void theStatusGoesLast(Archived archived) throws Exception {
        archive(archived);
        var parent = directory(archived).resolve(archived.status).getParent();
        nextJob();
        // the tombstone's place is taken by a directory, so its write fails after every other child went
        Files.createDirectories(directory(archived).resolve(TOMBSTONE).resolve("taken"));

        delete();

        assertAll(
                () -> assertTrue(Files.exists(directory(archived).resolve(archived.status)),
                        "the status stays without a tombstone"),
                () -> assertTrue(Files.isDirectory(parent), "the directory of the status stays"),
                () -> assertTrue(Files.notExists(locked(archived)), "the other children are gone"),
                () -> assertEquals(List.of(archived.kind), nextJob(), "the item is due again"));
    }
}
