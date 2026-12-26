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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.store.AuditCodec;
import de.planmarshall.core.store.AuditRecord;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ProjectStoreIdentity;
import de.planmarshall.core.store.TransactionId;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The residue steps of the filesystem (Store Schemas § Evidence-Based Removal Sweeps; Timeouts &amp; Budgets §
 * Retention): the daemon store directory of a digest that is no longer the project's, the job-private directory of an
 * ended job, a disposable temporary file and a rotated audit file older than its retention are each removed once past
 * their rule with one audit record; a directory of the current digest, a young rotated file and a file whose checkpoint
 * cannot be read stay. A removal never follows a link: the link is unlinked and its target is untouched.
 */
@EnableGeneratorController
@DisplayName("Filesystem residue sweep")
class FilesystemResidueSweepTest {

    private static final Instant NOW = Instant.parse("2026-12-14T12:00:00Z");
    private static final int AUDIT_RETAIN_DAYS = 365;

    @TempDir
    Path base;

    private final List<AuditEvent> events = new ArrayList<>();
    private String projectId;
    private FileLockManager locks;

    @BeforeEach
    void create() {
        projectId = CoreGenerators.lowerCaseWords(3, 12).next();
        locks = new FileLockManager(events::add);
    }

    private FilesystemResidueSweep sweep(SweepStep.Name name, Set<String> currentDigests) {
        return new FilesystemResidueSweep(name, base, events::add, Clock.fixed(NOW, ZoneOffset.UTC),
                AUDIT_RETAIN_DAYS, () -> currentDigests, FilesystemResidueSweep.DaemonProcesses.NONE);
    }

    private Path daemon(String digest) throws IOException {
        return Files.createDirectories(base.resolve("projects").resolve(projectId).resolve("daemons").resolve(digest));
    }

    private static String digest(char fill) {
        return String.valueOf(fill).repeat(16);
    }

    private Path projectStore() {
        var store = new ProjectStore(base, projectId);
        var root = base.resolve("checkout");
        try (var transaction = locks.openTransaction()) {
            store.create(transaction, ProjectStoreIdentity.builder().projectId(projectId)
                    .projectRoot(root.toString()).displayName("project")
                    .createdAt(Instant.parse("2026-01-01T00:00:00Z")).build());
        }
        return root;
    }

    /** Writes the record of a job of the machine that ended, or that still runs. */
    private JobRecord machineJob(JobRecord.Status status) {
        var job = JobRecord.builder().jobId(JobId.random(JobId.Kind.BUILD)).execution(JobRecord.Execution.IN_PROCESS)
                .scope(new JobRecord.Scope(JobRecord.Scope.Type.MACHINE, null)).status(status)
                .confinement(JobRecord.Confinement.NOT_APPLICABLE).egress(JobRecord.Egress.UNENFORCED)
                .budgetKey("build:maven").budgetSeconds(60)
                .budgetDerivation(new JobRecord.BudgetDerivation(JobRecord.BudgetDerivation.Kind.FLOOR_DEFAULT, null))
                .createdAt(NOW.minusSeconds(60)).clampedValues(List.of());
        if (status == JobRecord.Status.ENDED) {
            job.fate(JobRecord.Fate.SUCCEEDED).endedAt(NOW.minusSeconds(30)).outcomeRow(1);
        }
        var written = job.build();
        var store = JobRecordStore.ofMachine(base);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(store.lockKey(written.scope()));
            if (status == JobRecord.Status.ENDED) {
                store.writeFate(transaction, written);
            } else {
                store.writeAhead(transaction, written);
            }
        }
        return written;
    }

    /** The report of a pass that removed nothing: one of the four codes of Store Schemas § Removal Sweeps. */
    @Nested
    @DisplayName("a pass that removed nothing")
    class EmptyPopulations {

        private String report(SweepStep.Name name, Set<String> currentDigests) {
            return assertInstanceOf(RecoveryStep.Outcome.Done.class, sweep(name, currentDigests).run(projectId, NOW),
                    "a pass without a removal is done").report();
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = SweepStep.Name.class, names = {"FILESYSTEM_RESIDUE", "ROTATED_AUDIT_FILES"})
        @DisplayName("reports root_absent where no directory of the step exists")
        void rootAbsent(SweepStep.Name name) {
            assertEquals("root_absent", report(name, Set.of()), "the absent root is named by its code");
        }

        @Test
        @DisplayName("reports nothing_listed where the directory holds nothing of the step")
        void nothingListed() throws Exception {
            Files.createDirectories(base.resolve("projects").resolve(projectId).resolve("daemons"));
            Files.createDirectories(base.resolve("logs"));

            assertAll("the empty directories",
                    () -> assertEquals("nothing_listed", report(SweepStep.Name.FILESYSTEM_RESIDUE, Set.of()),
                            "an empty daemon directory lists nothing"),
                    () -> assertEquals("nothing_listed", report(SweepStep.Name.ROTATED_AUDIT_FILES, Set.of()),
                            "a log directory without a rotated file too"));
        }

        @Test
        @DisplayName("reports all_kept where every item listed is still in use")
        void allKept() throws Exception {
            daemon(digest('b'));

            assertEquals("all_kept", report(SweepStep.Name.FILESYSTEM_RESIDUE, Set.of(digest('b'))),
                    "the current daemon store is kept");
        }

        @Test
        @DisplayName("names the items it kept without evidence beside all_kept")
        void allKeptNamesTheSkipped() throws Exception {
            var stray = "stray-" + CoreGenerators.lowerCaseWords(3, 12).next();
            daemon(stray);

            var report = report(SweepStep.Name.FILESYSTEM_RESIDUE, Set.of());

            assertAll("the kept item",
                    () -> assertTrue(report.startsWith("all_kept"), "the population is named by its code"),
                    () -> assertTrue(report.contains(stray + " (not a write-set digest)"),
                            "the item without evidence is named"));
        }

        @Test
        @DisplayName("reports root_unreadable where the job records cannot be read and nothing else is listed")
        void rootUnreadable() throws Exception {
            var store = JobRecordStore.ofProject(base, projectId);
            Files.createDirectories(store.directoryPath());
            Files.writeString(store.recordPath(new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next())), "{");

            var report = report(SweepStep.Name.FILESYSTEM_RESIDUE, Set.of());

            assertAll("the unreadable store",
                    () -> assertTrue(report.startsWith("root_unreadable"), "the unreadable root is named by its code"),
                    () -> assertTrue(report.contains("job records StoreRefusal"), "the unreadable store is named"));
        }

        @Test
        @DisplayName("reports all_kept where the only job directory belongs to a running job")
        void runningJobIsListed() throws Exception {
            var job = machineJob(JobRecord.Status.RUNNING);
            Files.createDirectories(base.resolve("run").resolve("jobs").resolve(job.jobId().value()));

            assertEquals("all_kept", report(SweepStep.Name.FILESYSTEM_RESIDUE, Set.of()),
                    "the directory of a running job is an item that stays");
        }

        @Test
        @DisplayName("reports root_unreadable where a file lies in the place of the job records")
        void fileInPlaceOfTheRecords() throws Exception {
            var records = JobRecordStore.ofMachine(base).directoryPath();
            Files.createDirectories(records.getParent());
            Files.writeString(records, CoreGenerators.lowerCaseWords(3, 12).next());

            var report = report(SweepStep.Name.FILESYSTEM_RESIDUE, Set.of());

            assertTrue(report.startsWith("root_unreadable"), "a root that is no directory is not absent");
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("names a job directory that is a link beside all_kept and leaves its target")
        void linkedJobDirectory(@TempDir Path elsewhere) throws Exception {
            var job = machineJob(JobRecord.Status.ENDED).jobId().value();
            var jobs = Files.createDirectories(base.resolve("run").resolve("jobs"));
            var link = Files.createSymbolicLink(jobs.resolve(job), elsewhere);

            var report = report(SweepStep.Name.FILESYSTEM_RESIDUE, Set.of());

            assertAll("the linked job directory",
                    () -> assertTrue(report.startsWith("all_kept"), "the link is an item that stays"),
                    () -> assertTrue(report.contains(job), "the report names the job of the link"),
                    () -> assertTrue(Files.isSymbolicLink(link), "the link itself is not removed"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("reads no job records through a link, so no job directory is removed on their evidence")
        void linkedJobRecords() throws Exception {
            var job = machineJob(JobRecord.Status.ENDED);
            var directory = Files.createDirectories(base.resolve("run").resolve("jobs").resolve(job.jobId().value()));
            var records = JobRecordStore.ofMachine(base).directoryPath();
            var moved = Files.move(records, base.resolve("moved-records"));
            Files.createSymbolicLink(records, moved);

            var report = report(SweepStep.Name.FILESYSTEM_RESIDUE, Set.of());

            assertAll("the linked job records",
                    () -> assertTrue(report.startsWith("root_unreadable"), "the linked store is not read"),
                    () -> assertTrue(Files.exists(directory), "no directory is removed on its evidence"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("reports root_unreadable where the log directory is a link, which no sweep follows")
        void linkedRoot(@TempDir Path elsewhere) throws Exception {
            Files.createSymbolicLink(base.resolve("logs"), elsewhere);

            var report = report(SweepStep.Name.ROTATED_AUDIT_FILES, Set.of());

            assertAll("the linked log directory",
                    () -> assertTrue(report.startsWith("root_unreadable"), "a linked root is not read"),
                    () -> assertTrue(report.contains("symbolic link"), "the reason of the refusal is named"));
        }
    }

    @Nested
    @DisplayName("daemon store directories")
    class DaemonStores {

        @Test
        @DisplayName("removes the digest no longer the project's and keeps the current one")
        void removesOldDigest() throws Exception {
            var old = daemon(digest('a'));
            var current = daemon(digest('b'));
            Files.writeString(old.resolve("mvnd.txt"), "x");

            var outcome = sweep(SweepStep.Name.FILESYSTEM_RESIDUE, Set.of(digest('b'))).run(projectId, NOW);

            var done = assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the step should be done");
            assertAll(
                    () -> assertFalse(Files.exists(old), "the old digest directory is removed"),
                    () -> assertTrue(Files.exists(current), "the current digest directory stays"),
                    () -> assertTrue(done.report().contains("removed 1"), "the step reports its count"),
                    () -> assertTrue(events.stream().anyMatch(event -> AuditEvent.TECHNICAL_RESIDUE_REMOVED
                            .equals(event.event())), "one removal record is written"));
        }

        @Test
        @DisplayName("lists the digest no longer the project's without removing it")
        void listsTheOldDigest() throws Exception {
            var old = daemon(digest('a'));

            var candidates = sweep(SweepStep.Name.FILESYSTEM_RESIDUE, Set.of(digest('b'))).list(projectId, NOW);

            assertAll(
                    () -> assertTrue(candidates.stream().anyMatch(candidate -> candidate.id().equals(digest('a'))),
                            "the old digest is listed"),
                    () -> assertTrue(Files.exists(old), "a listing removes nothing"));
        }
    }

    @Nested
    @DisplayName("job-private directories")
    class JobDirectories {

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("keeps a job directory when the cleanup root is a symbolic link")
        void keepsALinkedCleanupRoot() throws Exception {
            var outside = Files.createDirectories(base.resolve("outside"));
            Files.createDirectories(base);
            Files.createSymbolicLink(base.resolve("run"), outside);
            var jobId = JobId.random(JobId.Kind.BUILD);
            var target = Files.createDirectories(outside.resolve("jobs").resolve(jobId.value()));
            var job = JobRecord.builder().jobId(jobId).execution(JobRecord.Execution.IN_PROCESS)
                    .scope(new JobRecord.Scope(JobRecord.Scope.Type.MACHINE, null))
                    .status(JobRecord.Status.ENDED).fate(JobRecord.Fate.SUCCEEDED)
                    .confinement(JobRecord.Confinement.NOT_APPLICABLE).egress(JobRecord.Egress.UNENFORCED)
                    .budgetKey("build:maven").budgetSeconds(60)
                    .budgetDerivation(new JobRecord.BudgetDerivation(JobRecord.BudgetDerivation.Kind.FLOOR_DEFAULT,
                            null))
                    .createdAt(NOW.minusSeconds(60)).endedAt(NOW.minusSeconds(30)).outcomeRow(1)
                    .clampedValues(List.of()).build();
            var store = JobRecordStore.ofMachine(base);
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(store.lockKey(job.scope()));
                store.writeFate(transaction, job);
            }

            var outcome = assertInstanceOf(RecoveryStep.Outcome.Done.class,
                    sweep(SweepStep.Name.FILESYSTEM_RESIDUE, Set.of()).run(projectId, NOW),
                    "the filesystem step should be done");

            assertAll(
                    () -> assertTrue(Files.exists(target), "the linked root's target is untouched"),
                    () -> assertTrue(outcome.report().contains("symbolic link"),
                            "the linked cleanup root is reported as kept"));
        }

        @Test
        @DisplayName("removes the directory of an ended job")
        void removesEndedJobDirectory() throws Exception {
            var jobId = JobId.random(JobId.Kind.BUILD);
            var job = JobRecord.builder().jobId(jobId).execution(JobRecord.Execution.IN_PROCESS)
                    .scope(new JobRecord.Scope(JobRecord.Scope.Type.MACHINE, null))
                    .status(JobRecord.Status.ENDED).fate(JobRecord.Fate.SUCCEEDED)
                    .confinement(JobRecord.Confinement.NOT_APPLICABLE).egress(JobRecord.Egress.UNENFORCED)
                    .budgetKey("build:maven").budgetSeconds(60)
                    .budgetDerivation(new JobRecord.BudgetDerivation(JobRecord.BudgetDerivation.Kind.FLOOR_DEFAULT,
                            null))
                    .createdAt(NOW.minusSeconds(60)).endedAt(NOW.minusSeconds(30)).outcomeRow(1)
                    .clampedValues(List.of()).build();
            var store = JobRecordStore.ofMachine(base);
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(store.lockKey(job.scope()));
                store.writeFate(transaction, job);
            }
            var directory = Files.createDirectories(base.resolve("run/jobs").resolve(jobId.value()));
            Files.writeString(directory.resolve("prompt.md"), "x");
            var listed = sweep(SweepStep.Name.FILESYSTEM_RESIDUE, Set.of()).list(projectId, NOW);

            sweep(SweepStep.Name.FILESYSTEM_RESIDUE, Set.of()).run(projectId, NOW);

            assertAll(
                    () -> assertTrue(listed.stream().anyMatch(candidate -> candidate.id().equals(jobId.value())),
                            "the ended job's directory is listed"),
                    () -> assertFalse(Files.exists(directory), "the ended job's directory is removed"));
        }

        @Test
        @DisplayName("an unreadable job record is skipped evidence and does not block a selected daemon store")
        void unreadableJobRecordDoesNotBlockDaemonRemoval() throws Exception {
            var old = daemon(digest('a'));
            var store = JobRecordStore.ofMachine(base);
            Files.createDirectories(store.directoryPath());
            var badId = new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next());
            Files.writeString(store.recordPath(badId), "{not json");
            var listed = sweep(SweepStep.Name.FILESYSTEM_RESIDUE, Set.of(digest('b'))).list(projectId, NOW);

            var outcome = sweep(SweepStep.Name.FILESYSTEM_RESIDUE, Set.of(digest('b'))).run(projectId, NOW);

            var done = assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the step should be done");
            assertAll("the unreadable job record",
                    () -> assertTrue(listed.stream().anyMatch(candidate -> candidate.id().equals(digest('a'))),
                            "the daemon store is still listed"),
                    () -> assertFalse(Files.exists(old), "the daemon store is removed despite the bad job record"),
                    () -> assertTrue(done.report().contains("job records StoreRefusal"),
                            "the unreadable job store is reported as skipped"));
        }
    }

    @Nested
    @DisplayName("temporary files")
    class TemporaryFiles {

        @Test
        @DisplayName("removes a disposable temporary file and leaves a link's target untouched")
        void removesTemporaryAndDoesNotFollowLinks() throws Exception {
            var root = projectStore();
            var temp = Files.createDirectories(root.resolve(".marshall/local/temp"));
            var target = Files.writeString(base.resolve("target.txt"), "target");
            var file = Files.createDirectories(temp.resolve("nested"));
            Files.createSymbolicLink(file.resolve("link"), target);
            Files.writeString(temp.resolve("file.txt"), "x");

            sweep(SweepStep.Name.FILESYSTEM_RESIDUE, Set.of()).run(projectId, NOW);

            assertAll(
                    () -> assertFalse(Files.exists(temp.resolve("file.txt")), "the temporary file is removed"),
                    () -> assertFalse(Files.exists(file.resolve("link")), "the link is unlinked"),
                    () -> assertEquals("target", Files.readString(target), "the link's target is untouched"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("keeps a temporary file below a symbolic-linked parent and leaves its target untouched")
        void keepsALinkedParent() throws Exception {
            var root = projectStore();
            Files.createDirectories(root);
            var outside = Files.createDirectories(base.resolve("outside"));
            var target = Files.writeString(Files.createDirectories(outside.resolve("local/temp")).resolve("file.txt"),
                    "target");
            Files.createSymbolicLink(root.resolve(".marshall"), outside);

            var outcome = assertInstanceOf(RecoveryStep.Outcome.Done.class,
                    sweep(SweepStep.Name.FILESYSTEM_RESIDUE, Set.of()).run(projectId, NOW),
                    "the filesystem step should be done");

            assertAll(
                    () -> assertTrue(Files.exists(target), "the linked target is untouched"),
                    () -> assertTrue(outcome.report().contains("symbolic link"),
                            "the linked path is reported as kept"));
        }

        @Test
        @DisplayName("lists a disposable temporary file without removing it")
        void listsTheTemporaryFile() throws Exception {
            var root = projectStore();
            var temp = Files.createDirectories(root.resolve(".marshall/local/temp"));
            var file = Files.writeString(temp.resolve("file.txt"), "x");

            var candidates = sweep(SweepStep.Name.FILESYSTEM_RESIDUE, Set.of()).list(projectId, NOW);

            assertAll(
                    () -> assertTrue(candidates.stream().anyMatch(candidate -> "file.txt".equals(candidate.id())),
                            "the temporary file is listed"),
                    () -> assertTrue(Files.exists(file), "a listing removes nothing"));
        }
    }

    @Nested
    @DisplayName("rotated audit files")
    class RotatedAuditFiles {

        private Path rotated(Instant checkpointAt, String name) throws IOException {
            var logs = Files.createDirectories(base.resolve("logs"));
            var checkpointRecord = AuditRecord.builder()
                    .eventId(TransactionId.generate(Clock.fixed(checkpointAt, ZoneOffset.UTC))
                            .value())
                    .prevHash(AuditCodec.GENESIS_HASH)
                    .timestamp(checkpointAt).category(AuditRecord.Category.SECURITY)
                    .event(AuditRecord.EVENT_CHECKPOINT).scopeType(AuditRecord.Scope.MACHINE).actor("tester")
                    .outcome(AuditRecord.Outcome.SUCCEEDED).details(Map.of()).build();
            var file = logs.resolve(name);
            var recordBytes = AuditCodec.writeRecord(checkpointRecord);
            var withNewline = Arrays.copyOf(recordBytes, recordBytes.length + 1);
            withNewline[recordBytes.length] = '\n';
            Files.write(file, withNewline);
            return file;
        }

        @Test
        @DisplayName("removes an old rotated file as a whole and keeps a young one")
        void removesOldFile() throws Exception {
            var old = rotated(NOW.minus(AUDIT_RETAIN_DAYS + 1, ChronoUnit.DAYS),
                    "audit-old.jsonl");
            var young = rotated(NOW.minus(1, ChronoUnit.DAYS), "audit-young.jsonl");

            var outcome = sweep(SweepStep.Name.ROTATED_AUDIT_FILES, Set.of()).run(projectId, NOW);

            var done = assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the step should be done");
            assertAll(
                    () -> assertFalse(Files.exists(old), "the old rotated file is removed"),
                    () -> assertTrue(Files.exists(young), "the young rotated file is kept"),
                    () -> assertTrue(done.report().contains("removed 1"), "the step reports its count"));
        }

        @Test
        @DisplayName("excludes audit-index.jsonl by name and leaves the index byte-identical")
        void excludesTheAuditIndexByName() throws Exception {
            var logs = Files.createDirectories(base.resolve("logs"));
            var indexBytes = "{\"not\":\"an audit record\"}\n".getBytes(StandardCharsets.UTF_8);
            var index = Files.write(logs.resolve("audit-index.jsonl"), indexBytes);
            var old = rotated(NOW.minus(AUDIT_RETAIN_DAYS + 1, ChronoUnit.DAYS), "audit-old.jsonl");
            var listed = sweep(SweepStep.Name.ROTATED_AUDIT_FILES, Set.of()).list(projectId, NOW);

            var outcome = sweep(SweepStep.Name.ROTATED_AUDIT_FILES, Set.of()).run(projectId, NOW);

            var done = assertInstanceOf(RecoveryStep.Outcome.Done.class, outcome, "the step should be done");
            assertAll("the audit index",
                    () -> assertTrue(Arrays.equals(indexBytes, Files.readAllBytes(index)),
                            "the audit index stays byte-identical"),
                    () -> assertFalse(Files.exists(old), "the rotated file is still removed"),
                    () -> assertFalse(listed.stream().anyMatch(candidate -> "audit-index.jsonl".equals(candidate.id())),
                            "the audit index is never listed"),
                    () -> assertFalse(done.report().contains("audit-index.jsonl"),
                            "the audit index is not reported as skipped or kept"));
        }

        @Test
        @DisplayName("lists the old rotated file without removing it")
        void listsTheOldFile() throws Exception {
            var old = rotated(NOW.minus(AUDIT_RETAIN_DAYS + 1, ChronoUnit.DAYS),
                    "audit-old.jsonl");

            var candidates = sweep(SweepStep.Name.ROTATED_AUDIT_FILES, Set.of()).list(projectId, NOW);

            assertAll(
                    () -> assertTrue(candidates.stream().anyMatch(candidate -> "audit-old.jsonl".equals(candidate.id())),
                            "the old rotated file is listed"),
                    () -> assertTrue(Files.exists(old), "a listing removes nothing"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("keeps a symbolic-linked rotated file and reads nothing through it")
        void keepsALinkedFile() throws Exception {
            var outside = Files.createDirectories(base.resolve("outside"));
            var checkpointRecord = AuditRecord.builder()
                    .eventId(TransactionId
                            .generate(Clock.fixed(NOW.minus(AUDIT_RETAIN_DAYS + 1, ChronoUnit.DAYS),
                                    ZoneOffset.UTC))
                            .value())
                    .prevHash(AuditCodec.GENESIS_HASH)
                    .timestamp(NOW.minus(AUDIT_RETAIN_DAYS + 1, ChronoUnit.DAYS))
                    .category(AuditRecord.Category.SECURITY)
                    .event(AuditRecord.EVENT_CHECKPOINT).scopeType(AuditRecord.Scope.MACHINE).actor("tester")
                    .outcome(AuditRecord.Outcome.SUCCEEDED).details(Map.of()).build();
            var recordBytes = AuditCodec.writeRecord(checkpointRecord);
            var withNewline = Arrays.copyOf(recordBytes, recordBytes.length + 1);
            withNewline[recordBytes.length] = '\n';
            var target = Files.write(outside.resolve("audit-outside.jsonl"), withNewline);
            var logs = Files.createDirectories(base.resolve("logs"));
            var link = logs.resolve("audit-link.jsonl");
            Files.createSymbolicLink(link, target);

            var outcome = assertInstanceOf(RecoveryStep.Outcome.Done.class,
                    sweep(SweepStep.Name.ROTATED_AUDIT_FILES, Set.of()).run(projectId, NOW),
                    "the audit step should be done");

            assertAll(
                    () -> assertTrue(Files.exists(outside, LinkOption.NOFOLLOW_LINKS),
                            "the linked target is untouched"),
                    () -> assertTrue(Files.isSymbolicLink(link), "the link itself is kept"),
                    () -> assertTrue(outcome.report().contains("symbolic link"),
                            "the linked file is reported as kept"));
        }

        @Test
        @DisplayName("a zero retention keeps every rotated file")
        void zeroKeepsEverything() throws Exception {
            var old = rotated(NOW.minus(AUDIT_RETAIN_DAYS + 1, ChronoUnit.DAYS),
                    "audit-old.jsonl");
            var sweep = new FilesystemResidueSweep(SweepStep.Name.ROTATED_AUDIT_FILES, base, events::add,
                    Clock.fixed(NOW, ZoneOffset.UTC), 0, Set::of, FilesystemResidueSweep.DaemonProcesses.NONE);

            var outcome = assertInstanceOf(RecoveryStep.Outcome.Done.class, sweep.run(projectId, NOW),
                    "the step should be done");

            assertAll("the zero retention",
                    () -> assertTrue(Files.exists(old), "a zero retention keeps every rotated file"),
                    () -> assertEquals("all_kept", outcome.report(), "the kept files are reported by the code"));
        }

        @Test
        @DisplayName("a file whose checkpoint cannot be read is skipped and counted")
        void unreadableCheckpoint() throws Exception {
            var logs = Files.createDirectories(base.resolve("logs"));
            var file = Files.writeString(logs.resolve("audit-broken.jsonl"), "{not json}\n");

            var outcome = assertInstanceOf(RecoveryStep.Outcome.Done.class,
                    sweep(SweepStep.Name.ROTATED_AUDIT_FILES, Set.of()).run(projectId, NOW), "the step should be done");

            assertAll(
                    () -> assertTrue(Files.exists(file), "an unreadable checkpoint's file is kept"),
                    () -> assertTrue(outcome.report().contains("skipped no evidence"),
                            "the skipped file is counted"));
        }
    }
}
