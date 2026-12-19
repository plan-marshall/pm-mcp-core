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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.store.ArchiveTombstone;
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
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.JsonlStoreFile;
import de.planmarshall.core.store.Measurement;
import de.planmarshall.core.store.MetricsCodec;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ServedModels;
import de.planmarshall.core.store.UsageAggregate;
import de.planmarshall.core.store.UsageAggregateRowStore;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.lock.FileLockManager;

/**
 * The deletion of an archived epic's machine store (Timeouts &amp; Budgets § One Cleanup): the directory is replaced by
 * the tombstone {@code epics/<epic_id>/deleted.json}, its usage aggregate row carries {@code epic_id} and no
 * {@code plan_id}, and the figures read from the aggregate rows equal the epic's metrics aggregate across the deletion
 * and a restart.
 */
@EnableGeneratorController
@DisplayName("Epic deletion")
class EpicDeletionTest {

    private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");
    private static final Instant ENDED = NOW.minus(40, ChronoUnit.DAYS);

    @TempDir
    Path base;

    private final List<AuditEvent> audit = new ArrayList<>();
    private FileLockManager locks;
    private Clock clock;
    private CleanupJournal journal;
    private UsageAggregateRowStore usage;
    private String project;
    private String epicId;

    @BeforeEach
    void setUp() {
        locks = new FileLockManager(audit::add);
        clock = Clock.fixed(NOW, ZoneOffset.UTC);
        journal = new CleanupJournal(base, clock);
        usage = new UsageAggregateRowStore(base, clock);
        project = "proj-" + CoreGenerators.lowerCaseWords(3, 8).next();
        epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 8).next();
    }

    private Path directory() {
        return new ProjectStore(base, project).directory(ProjectStore.Directory.EPICS).resolve(epicId);
    }

    private List<MetricsRow> writeArchive() {
        var role = CoreGenerators.lowerCaseWords(3, 8).next();
        var model = CoreGenerators.lowerCaseWords(3, 8).next();
        var harness = "harness-" + CoreGenerators.lowerCaseWords(3, 6).next();
        var jobId = "l-" + "%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
        var harnessUsage = new HarnessUsage(Measurement.measured(150), Measurement.measured(250),
                Measurement.notApplicable(), Measurement.notApplicable(), Measurement.notApplicable(),
                Measurement.measured(1), null, null);
        var metrics = List.of(MetricsRow.builder()
                .queueTaskId("qt-" + "%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next())).attempt(1)
                .role(role).jobId(jobId).generationId(jobId).harness(harness).harnessVersion("1.0").model(model)
                .effort("high").servedModels(ServedModels.unmeasured()).form(MetricsRow.Form.FRESH)
                .phase(null).outcome(MetricsRow.Outcome.SUBMITTED).causeClass(MetricsRow.CauseClass.BENIGN)
                .spendClass(MetricsRow.SpendClass.SUBMITTED).population(MetricsRow.Population.MODEL_TASK)
                .usage(harnessUsage).durationMs(1000L).durationBasis(MetricsRow.DurationBasis.TASK)
                .recordedAt(ENDED).build());
        var status = WorkflowStatus.builder().scopeType(JournalScopeType.EPIC).scopeId(epicId)
                .title("Epic " + epicId).phase("epic").state("epic.archived").terminalReason("completed")
                .callStack(List.of()).policyCounters(Map.of()).waiverRequests(List.of())
                .retryCounters(RetryCounters.empty()).activeJobs(Map.of()).activeTasks(Map.of())
                .createdAt(ENDED.minusSeconds(3600)).phaseEnteredAt(ENDED).updatedAt(ENDED).retained(Map.of()).build();
        var dir = directory();
        try {
            Files.createDirectories(dir.resolve("chat"));
            Files.write(dir.resolve("status.json"), WorkflowStatusCodec.write(status));
            Files.write(dir.resolve("metrics.json"), MetricsCodec.write(new MetricsCodec.Document(metrics, List.of(),
                    List.of(), List.of())));
            Files.writeString(dir.resolve("chat").resolve("turn.json"), "{}");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return metrics;
    }

    private Item item() {
        return Item.builder().ref(new ItemRef(Kind.EPIC, epicId, project)).title("Epic " + epicId)
                .outcome("completed").endedAt(ENDED).sizeBytes(999).durationDays(30)
                .durationSource(DurationSource.MACHINE).build();
    }

    private CleanupEvent formAndDelete() {
        CleanupEvent opened;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            opened = journal.openJob(transaction, audit::add, List.of(item()));
        }
        var decisions = new CleanupDecisions(journal, clock);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            decisions.delete(transaction, audit::add, opened.jobId(), List.of(), Channel.CLI, null);
        }
        return opened;
    }

    private CleanupEngine engine() {
        return new CleanupEngine(base, locks, audit::add, clock, journal,
                new ReportJournal(base, clock), usage);
    }

    private List<CleanupEvent> events() {
        List<JsonlStoreFile.Entry<CleanupEvent>> entries = new JsonlStoreFile(journal.file(), journal.lockKey())
                .snapshot().decode(CleanupEvent.FORMAT_VERSION,
                line -> CleanupEventCodec.read(journal.file(), line));
        return entries.stream().filter(entry -> entry instanceof JsonlStoreFile.Accepted<CleanupEvent>)
                .map(entry -> ((JsonlStoreFile.Accepted<CleanupEvent>) entry).value()).toList();
    }

    private List<CleanupEvent> jobEvents(CleanupEvent opened) {
        return events().stream().filter(event -> event.jobId().equals(opened.jobId())).toList();
    }

    @Test
    @DisplayName("the epic machine store is replaced by the tombstone and the aggregate row carries epic_id")
    void epicReplacedByTombstoneWithEpicAggregateRow() {
        var metrics = writeArchive();
        var expected = UsageAggregate.of(metrics);
        var opened = formAndDelete();
        var before = audit.size();

        engine().run(NOW);

        var tombstoneFile = directory().resolve("deleted.json");
        var tombstone = ArchiveTombstone.read(tombstoneFile, readBytes(tombstoneFile));
        var stored = usage.storedRows();
        var restarted = new UsageAggregateRowStore(base, clock).storedRows();
        var newAudit = audit.subList(before, audit.size());
        assertAll("the deleted epic store",
                () -> assertEquals(JobState.DONE, journal.fold().job(opened.jobId()).orElseThrow().state(),
                        "the job reaches the done state"),
                () -> assertEquals(List.of("deleted.json"), children(directory()), "only the tombstone remains"),
                () -> assertEquals(epicId, tombstone.epicId(), "the tombstone names the epic"),
                () -> assertEquals("Epic " + epicId, tombstone.title(), "the tombstone keeps the title"),
                () -> assertEquals("completed", tombstone.terminalReason(), "the tombstone keeps the terminal reason"),
                () -> assertEquals(ENDED, tombstone.endedAt(), "the tombstone keeps when it ended"),
                () -> assertEquals(NOW, tombstone.deletedAt(), "the tombstone carries the deletion date"),
                () -> assertEquals(opened.jobId().value(), tombstone.jobId(), "the tombstone names the cleanup job"),
                () -> assertFalse(Files.exists(directory().resolve("status.json")), "the status is removed"),
                () -> assertEquals(1, stored.size(), "one usage aggregate row is written"),
                () -> assertEquals(epicId, stored.getFirst().epicId(), "the row carries epic_id"),
                () -> assertNull(stored.getFirst().planId(), "the row carries no plan_id"),
                () -> assertEquals(expected.totalTokens(), stored.getFirst().totalTokens(),
                        "the aggregate keeps the total tokens"),
                () -> assertEquals(expected.tokensIn(), stored.getFirst().tokensIn(), "the aggregate keeps the input"),
                () -> assertEquals(expected.tokensOut(), stored.getFirst().tokensOut(),
                        "the aggregate keeps the output"),
                () -> assertEquals(expected.populationCount(), stored.getFirst().tasks(),
                        "the stored task count equals the aggregate"),
                () -> assertEquals(expected.totalIsFloor(), stored.getFirst().totalIsFloor(),
                        "the stored floor marker equals the aggregate"),
                () -> assertEquals(stored, restarted, "the rows survive a restart"),
                () -> assertEquals(1, newAudit.size(), "one audit record is written"),
                () -> assertEquals("epic", newAudit.getFirst().details().get("kind"), "the record names the epic kind"),
                () -> assertEquals(epicId, newAudit.getFirst().details().get("id"), "the record names the epic"));
    }

    @Test
    @DisplayName("a cut between the aggregate and the deletion leaves the epic deletable again without new figures")
    void cutBetweenAggregateAndDeletionLeavesEpicDeletable() {
        var metrics = writeArchive();
        var expected = UsageAggregate.of(metrics);
        var dirs = directories(directory());
        try {
            for (var dir : dirs) {
                Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("r-x------"));
            }
            var first = formAndDelete();
            engine().run(NOW);

            var rowsAfterFailure = usage.storedRows();
            var failed = jobEvents(first).stream().filter(event -> event.event() == Event.DELETE_FAILED).toList();
            assertAll("the cut epic deletion",
                    () -> assertTrue(Files.exists(directory().resolve("status.json")),
                            "the epic status stays after the failed removal"),
                    () -> assertTrue(Files.exists(directory().resolve("metrics.json")),
                            "the epic metrics stay after the failed removal"),
                    () -> assertEquals(1, rowsAfterFailure.size(), "the aggregate row exists before the first file"),
                    () -> assertEquals(1, failed.size(), "one delete_failed event is recorded"),
                    () -> assertEquals("access_denied", failed.getFirst().reason(), "the reason names the cause"));
            for (var dir : dirs) {
                Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------"));
            }
            var second = formAndDelete();
            engine().run(NOW);
            var rowsAfterSecond = usage.storedRows();
            assertAll("the epic deleted again",
                    () -> assertEquals(JobState.DONE, journal.fold().job(second.jobId()).orElseThrow().state(),
                            "the second job reaches the done state"),
                    () -> assertEquals(List.of("deleted.json"), children(directory()), "only the tombstone remains"),
                    () -> assertEquals(1, rowsAfterSecond.size(), "the aggregate row is not written twice"),
                    () -> assertEquals(expected.totalTokens(), rowsAfterSecond.getFirst().totalTokens(),
                            "the figures stay equal after the second deletion"),
                    () -> assertEquals(expected.tokensIn(), rowsAfterSecond.getFirst().tokensIn(),
                            "the input figures stay equal"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    @DisplayName("missing, invalid and young epic items are skipped as no_longer_due")
    void missingInvalidAndYoungItemsAreNoLongerDue() {
        writeArchive();
        var nullProject = Item.builder().ref(new ItemRef(Kind.EPIC, epicId, null)).title("Epic " + epicId)
                .outcome("completed").endedAt(ENDED).sizeBytes(999).durationDays(30)
                .durationSource(DurationSource.MACHINE).build();
        var invalidProject = Item.builder().ref(new ItemRef(Kind.EPIC, "Bad", project)).title("Bad")
                .outcome("completed").endedAt(ENDED).sizeBytes(1).durationDays(30)
                .durationSource(DurationSource.MACHINE).build();
        var absent = Item.builder().ref(new ItemRef(Kind.EPIC, "epic-absent", project)).title("Absent")
                .outcome("completed").endedAt(ENDED).sizeBytes(1).durationDays(30)
                .durationSource(DurationSource.MACHINE).build();
        var young = Item.builder().ref(new ItemRef(Kind.EPIC, epicId, project)).title("Epic " + epicId)
                .outcome("completed").endedAt(NOW).sizeBytes(999).durationDays(30)
                .durationSource(DurationSource.MACHINE).build();
        var opened = formAndDeleteItems(List.of(nullProject, invalidProject, absent, young));

        engine().run(NOW);

        var skipped = jobEvents(opened).stream().filter(event -> event.event() == Event.DELETED).toList();
        assertAll("the skipped epic items",
                () -> assertEquals(4, skipped.size(), "one deleted event is recorded per skipped item"),
                () -> assertTrue(skipped.stream().allMatch(event -> "no_longer_due".equals(event.reason())),
                        "every skipped item carries no_longer_due"),
                () -> assertTrue(Files.exists(directory().resolve("status.json")),
                        "the epic store remains after the skips"));
    }

    @Test
    @DisplayName("an already tombstoned epic is skipped for a later job and a status-less store uses item fields")
    void alreadyTombstonedAndStatusLessEpicDeletion() {
        writeArchive();
        formAndDelete();
        engine().run(NOW);
        var second = formAndDelete();
        engine().run(NOW);

        epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 8).next();
        try {
            Files.createDirectories(directory());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var statusLess = formAndDelete();
        engine().run(NOW);

        var tombstoneFile = directory().resolve("deleted.json");
        var tombstone = ArchiveTombstone.read(tombstoneFile, readBytes(tombstoneFile));
        var skipped = jobEvents(second).stream().filter(event -> event.event() == Event.DELETED).toList();
        assertAll("the already tombstoned and status-less epic",
                () -> assertEquals(1, skipped.size(), "one deleted event records the skip"),
                () -> assertEquals("no_longer_due", skipped.getFirst().reason(), "the reason is no_longer_due"),
                () -> assertEquals("Epic " + epicId, tombstone.title(), "the title falls back to the item"),
                () -> assertEquals("completed", tombstone.terminalReason(), "the reason falls back to the item"),
                () -> assertEquals(JobState.DONE, journal.fold().job(statusLess.jobId()).orElseThrow().state(),
                        "the status-less epic reaches the done state"));
    }

    @Test
    @DisplayName("an unreadable status, metrics file or tombstone fails the epic deletion")
    void unreadableStatusMetricsAndTombstoneFailDeletion() {
        writeArchive();
        try {
            Files.writeString(directory().resolve("status.json"), "{bad");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var statusJob = formAndDelete();
        engine().run(NOW);

        epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 8).next();
        writeArchive();
        try {
            Files.writeString(directory().resolve("metrics.json"), "{bad");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var metricsJob = formAndDelete();
        engine().run(NOW);

        epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 8).next();
        try {
            Files.createDirectories(directory());
            Files.writeString(directory().resolve("deleted.json"), "{bad");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var tombstoneJob = formAndDelete();
        engine().run(NOW);

        assertAll("the unreadable epic inputs",
                () -> assertEquals("store_refusal", jobEvents(statusJob).stream()
                                .filter(event -> event.event() == Event.DELETE_FAILED).findFirst().orElseThrow().reason(),
                        "the unreadable status records store_refusal"),
                () -> assertEquals("store_refusal", jobEvents(metricsJob).stream()
                                .filter(event -> event.event() == Event.DELETE_FAILED).findFirst().orElseThrow().reason(),
                        "unreadable metrics record store_refusal"),
                () -> assertEquals("store_refusal", jobEvents(tombstoneJob).stream()
                                .filter(event -> event.event() == Event.DELETE_FAILED).findFirst().orElseThrow().reason(),
                        "the malformed tombstone records store_refusal"));
    }

    private CleanupEvent formAndDeleteItems(List<Item> items) {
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

    private static List<Path> directories(Path root) {
        try (var paths = Files.walk(root)) {
            return paths.filter(Files::isDirectory).sorted(Comparator.reverseOrder()).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] readBytes(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<String> children(Path directory) {
        try (var entries = Files.list(directory)) {
            return entries.map(path -> path.getFileName().toString()).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
