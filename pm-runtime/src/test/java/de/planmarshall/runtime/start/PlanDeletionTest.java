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
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
import de.planmarshall.core.store.CleanupEvent.DurationSource;
import de.planmarshall.core.store.CleanupEvent.Event;
import de.planmarshall.core.store.CleanupEvent.Item;
import de.planmarshall.core.store.CleanupEvent.ItemRef;
import de.planmarshall.core.store.CleanupEvent.Kind;
import de.planmarshall.core.store.CleanupEventCodec;
import de.planmarshall.core.store.CleanupJournal;
import de.planmarshall.core.store.CleanupJournal.JobState;
import de.planmarshall.core.store.Firing;
import de.planmarshall.core.store.HarnessUsage;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.JsonlStoreFile;
import de.planmarshall.core.store.LessonFrontMatter;
import de.planmarshall.core.store.LessonFrontMatter.Provenance;
import de.planmarshall.core.store.LessonFrontMatter.Remedy;
import de.planmarshall.core.store.LessonId;
import de.planmarshall.core.store.LessonStore;
import de.planmarshall.core.store.LessonSubmission;
import de.planmarshall.core.store.Measurement;
import de.planmarshall.core.store.MetricsCodec;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.PlanLocation;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.ServedModels;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.core.store.UsageAggregate;
import de.planmarshall.core.store.UsageAggregateRowStore;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.lock.FileLockManager;

/**
 * The deletion of an archived plan (Timeouts &amp; Budgets § One Cleanup): the directory is replaced by the tombstone,
 * which validates and is the marker by which the archive resolver answers deleted; the usage aggregate row is written
 * before the first file, keeps the figures equal across the deletion and a restart, and a cut between the aggregate and
 * the deletion leaves the plan deletable again; a plan with an undischarged owed item is never deleted.
 */
@EnableGeneratorController
@DisplayName("Plan deletion")
class PlanDeletionTest {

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
    private String planId;

    @BeforeEach
    void setUp() {
        locks = new FileLockManager(audit::add);
        clock = Clock.fixed(NOW, ZoneOffset.UTC);
        journal = new CleanupJournal(base, clock);
        usage = new UsageAggregateRowStore(base, clock);
        project = "proj-" + CoreGenerators.lowerCaseWords(3, 8).next();
        planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
    }

    private Path archive() {
        return new ProjectStore(base, project).directory(ProjectStore.Directory.ARCHIVE).resolve(planId);
    }

    private WorkflowStatus status(boolean undischargedOwed) {
        var owed = undischargedOwed
                ? Map.of("owed", "[{\"owed_id\":\"O-1\",\"kind\":\"capture_ref_retained\",\"what\":\"capture\","
                + "\"discharger\":\"operator\",\"incurred_by_step\":\"finalize\",\"incurred_at\":\"" + ENDED
                + "\",\"discharge_proof\":null,\"discharged_at\":null}]")
                : Map.<String, String>of();
        return WorkflowStatus.builder().scopeType(JournalScopeType.PLAN).scopeId(planId)
                .title("Plan " + planId).phase("completed").state("plan.ended").outcome(PlanOutcome.MERGED)
                .callStack(List.of()).policyCounters(Map.of()).waiverRequests(List.of())
                .retryCounters(RetryCounters.empty()).activeJobs(Map.of()).activeTasks(Map.of())
                .createdAt(ENDED.minusSeconds(3600)).phaseEnteredAt(ENDED).updatedAt(ENDED).retained(owed).build();
    }

    private List<MetricsRow> metrics() {
        var role = CoreGenerators.lowerCaseWords(3, 8).next();
        var model = CoreGenerators.lowerCaseWords(3, 8).next();
        var harness = "harness-" + CoreGenerators.lowerCaseWords(3, 6).next();
        var jobId = "l-" + "%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
        var harnessUsage = new HarnessUsage(Measurement.measured(100), Measurement.measured(200),
                Measurement.notApplicable(), Measurement.notApplicable(), Measurement.notApplicable(),
                Measurement.measured(1), null, null);
        return List.of(MetricsRow.builder()
                .queueTaskId("qt-" + "%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next())).attempt(1)
                .role(role).jobId(jobId).generationId(jobId).harness(harness).harnessVersion("1.0").model(model)
                .effort("high").servedModels(ServedModels.unmeasured()).form(MetricsRow.Form.FRESH)
                .phase(MetricsRow.Phase.PHASE_5_EXECUTE).outcome(MetricsRow.Outcome.SUBMITTED)
                .causeClass(MetricsRow.CauseClass.BENIGN).spendClass(MetricsRow.SpendClass.SUBMITTED)
                .population(MetricsRow.Population.MODEL_JOB).usage(harnessUsage).durationMs(1000L)
                .durationBasis(MetricsRow.DurationBasis.PROCESS).recordedAt(ENDED).build());
    }

    private List<MetricsRow> writeArchive(boolean undischargedOwed) {
        var metrics = metrics();
        var dir = archive();
        try {
            Files.createDirectories(dir.resolve("mcp"));
            Files.write(dir.resolve("mcp").resolve("status.json"), WorkflowStatusCodec.write(status(undischargedOwed)));
            Files.writeString(dir.resolve("request.md"), "# plan");
            Files.write(dir.resolve("metrics.json"), MetricsCodec.write(new MetricsCodec.Document(metrics, List.of(),
                    List.of(), List.of())));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return metrics;
    }

    private Item item() {
        return Item.builder().ref(new ItemRef(Kind.PLAN, planId, project)).title("Plan " + planId)
                .outcome("merged").endedAt(ENDED).sizeBytes(999).durationDays(30).durationSource(DurationSource.MACHINE)
                .build();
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

    // java:S5961 does not apply: the one deletion test asserts the five properties of the tombstone and aggregate.
    @SuppressWarnings("java:S5961")
    @Test
    @DisplayName("the archive directory is replaced by the tombstone and the usage aggregate keeps the figures")
    void planReplacedByTombstoneWithAggregateRow() {
        var metrics = writeArchive(false);
        var expected = UsageAggregate.of(metrics);
        var opened = formAndDelete();
        var before = audit.size();

        engine().run(NOW);

        var tombstoneFile = archive().resolve("deleted.json");
        var tombstone = ArchiveTombstone.read(tombstoneFile,
                assertDoesNotThrowBytes(tombstoneFile));
        var stored = usage.storedRows();
        var aggregate = new UsageAggregateRowStore(base, clock).storedRows();
        var location = new PlanLocation(new ProjectStore(base, project)).locate(planId);
        var newAudit = audit.subList(before, audit.size());
        assertAll("the deleted plan",
                () -> assertEquals(JobState.DONE, journal.fold().job(opened.jobId()).orElseThrow().state(),
                        "the job reaches the done state"),
                () -> assertEquals(List.of("deleted.json"), children(archive()), "only the tombstone remains"),
                () -> assertEquals(planId, tombstone.planId(), "the tombstone names the plan"),
                () -> assertEquals("Plan " + planId, tombstone.title(), "the tombstone keeps the title"),
                () -> assertEquals("merged", tombstone.outcome(), "the tombstone keeps the outcome"),
                () -> assertEquals(ENDED, tombstone.endedAt(), "the tombstone keeps when it ended"),
                () -> assertEquals(NOW, tombstone.deletedAt(), "the tombstone carries the deletion date"),
                () -> assertEquals(opened.jobId().value(), tombstone.jobId(), "the tombstone names the cleanup job"),
                () -> assertInstanceOf(PlanLocation.Deleted.class, location, "the resolver answers deleted"),
                () -> assertEquals(tombstoneFile, ((PlanLocation.Deleted) location).tombstone(),
                        "the resolver answers the tombstone"),
                () -> assertEquals(1, stored.size(), "one usage aggregate row is written"),
                () -> assertEquals(planId, stored.getFirst().planId(), "the row carries plan_id"),
                () -> assertNull(stored.getFirst().epicId(), "the row carries no epic_id"),
                () -> assertEquals(expected.totalTokens(), stored.getFirst().totalTokens(),
                        "the aggregate keeps the total tokens"),
                () -> assertEquals(expected.tokensIn(), stored.getFirst().tokensIn(), "the aggregate keeps the input"),
                () -> assertEquals(expected.tokensOut(), stored.getFirst().tokensOut(),
                        "the aggregate keeps the output"),
                () -> assertEquals(expected.populationCount(), stored.getFirst().tasks(),
                        "the stored task count equals the aggregate"),
                () -> assertEquals(expected.rowsUnmeasured(), stored.getFirst().tasksUnmeasured(),
                        "the unmeasured tasks are equal"),
                () -> assertEquals(expected.totalIsFloor(), stored.getFirst().totalIsFloor(),
                        "the stored floor marker equals the aggregate"),
                () -> assertEquals(stored, aggregate, "the rows survive a restart"),
                () -> assertEquals(1, newAudit.size(), "one audit record is written"),
                () -> assertEquals("cleanup_deleted", newAudit.getFirst().event(), "the record is cleanup_deleted"),
                () -> assertEquals("plan", newAudit.getFirst().details().get("kind"), "the record names the plan kind"),
                () -> assertEquals(planId, newAudit.getFirst().details().get("id"), "the record names the plan"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a cut between the aggregate and the deletion leaves the plan deletable again without new figures")
    void cutBetweenAggregateAndDeletionLeavesPlanDeletable() {
        var metrics = writeArchive(false);
        var expected = UsageAggregate.of(metrics);
        var dirs = directories(archive());
        try {
            for (var dir : dirs) {
                Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("r-x------"));
            }
            var first = formAndDelete();
            engine().run(NOW);

            var rowsAfterFailure = usage.storedRows();
            var failed = jobEvents(first).stream().filter(event -> event.event() == Event.DELETE_FAILED).toList();
            assertAll("the cut deletion",
                    () -> assertTrue(Files.exists(archive().resolve("mcp").resolve("status.json")),
                            "the plan status stays after the failed removal"),
                    () -> assertTrue(Files.exists(archive().resolve("metrics.json")),
                            "the plan metrics stay after the failed removal"),
                    () -> assertEquals(1, rowsAfterFailure.size(), "the aggregate row exists before the first file"),
                    () -> assertEquals(1, failed.size(), "one delete_failed event is recorded"),
                    () -> assertEquals("access_denied", failed.getFirst().reason(), "the reason names the cause"));
            for (var dir : dirs) {
                Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------"));
            }
            var second = formAndDelete();
            engine().run(NOW);
            var rowsAfterSecond = usage.storedRows();
            assertAll("the plan deleted again",
                    () -> assertEquals(JobState.DONE, journal.fold().job(second.jobId()).orElseThrow().state(),
                            "the second job is done"),
                    () -> assertEquals(List.of("deleted.json"), children(archive()), "only the tombstone remains"),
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
    @DisplayName("a plan with an undischarged owed item is skipped as no_longer_due and stays archived")
    void undischargedOwedPlanIsNotDeleted() {
        writeArchive(true);
        var opened = formAndDelete();

        engine().run(NOW);

        var skipped = jobEvents(opened).stream().filter(event -> event.event() == Event.DELETED).toList();
        assertAll("the owed plan",
                () -> assertTrue(Files.exists(archive().resolve("mcp").resolve("status.json")),
                        "the archived plan stays"),
                () -> assertFalse(Files.exists(archive().resolve("deleted.json")), "no tombstone is written"),
                () -> assertEquals(1, skipped.size(), "one deleted event records the skip"),
                () -> assertEquals("no_longer_due", skipped.getFirst().reason(), "the reason is no_longer_due"));
    }

    @Test
    @DisplayName("a plan a lesson is still claimed by stays archived with its record, and goes once the claim ended")
    void claimedLessonKeepsThePlan() throws Exception {
        writeArchive(false);
        var lessons = JournalScope.lessons(base, project);
        Files.createDirectories(lessons.pathBase());
        var store = new LessonStore(lessons);
        var lessonIds = new ArrayList<LessonId>();
        inLessons(lessons, write -> lessonIds.add(submitted(store, write)));
        var lessonId = lessonIds.getFirst();
        inLessons(lessons, write -> store.claim(write, lessonId, planId, NOW));
        var opened = formAndDelete();

        engine().run(NOW);
        var keptWhileClaimed = Files.exists(archive().resolve("mcp").resolve("status.json"));
        inLessons(lessons, write -> store.endClaimApplied(write, lessonId, planId, NOW));
        formAndDelete();
        engine().run(NOW);

        var skipped = jobEvents(opened).stream().filter(event -> event.event() == Event.DELETED).toList();
        assertAll("the claiming plan",
                () -> assertTrue(keptWhileClaimed, "the record of the merge stays while claimed"),
                () -> assertEquals("no_longer_due", skipped.getFirst().reason(), "the reason is no_longer_due"),
                () -> assertTrue(Files.exists(archive().resolve("deleted.json")), "a later job deletes the plan"));
    }

    /** The ends of a plan whose lessons the tombstone would decide otherwise, and one it names in full. */
    enum End {
        MERGED, CANCELLED_AFTER_THE_MERGE, HANDED_BACK_WITH_WRITTEN_FILES, HANDED_BACK_UNDECIDED
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(End.class)
    @DisplayName("an unreadable lesson holds only the plan whose tombstone would lose what it landed")
    void unreadableLesson(End end) throws Exception {
        writeArchive(false);
        var held = end != End.MERGED;
        if (held) {
            var ended = status(false).toBuilder();
            if (end == End.CANCELLED_AFTER_THE_MERGE) {
                ended.phase("aborted").outcome(PlanOutcome.CANCELLED).retained(Map.of("merge_outcome", "\"merged\""));
            } else {
                ended.outcome(PlanOutcome.HANDED_BACK).retained(Map.of("merge_outcome", "\"no_pr\""))
                        .steps(Map.of("default:land-files", StepRecord.builder().outcome(StepRecord.Outcome.DONE)
                                .workPerformed(end == End.HANDED_BACK_WITH_WRITTEN_FILES ? Boolean.TRUE : null)
                                .firings(List.of(Firing.builder().firedAt(NOW).cause(Firing.Cause.FIRST)
                                        .queueTaskIds(List.of()).outcome(Firing.Outcome.DONE).proposals(List.of())
                                        .build()))
                                .build()));
            }
            Files.write(archive().resolve("mcp").resolve("status.json"), WorkflowStatusCodec.write(ended.build()));
        }
        var lessons = JournalScope.lessons(base, project);
        Files.createDirectories(lessons.pathBase());
        var store = new LessonStore(lessons);
        var lessonIds = new ArrayList<LessonId>();
        inLessons(lessons, write -> lessonIds.add(submitted(store, write)));
        Files.writeString(lessons.resolve(LessonStore.storePath(lessonIds.getFirst())), "no lesson");
        var opened = formAndDelete();

        engine().run(NOW);

        var failures = jobEvents(opened).stream().filter(event -> event.event() == Event.DELETE_FAILED)
                .map(CleanupEvent::reason).toList();
        assertAll("the plan beside an unreadable lesson",
                () -> assertEquals(held ? List.of("store_refusal") : List.of(), failures,
                        "only the plan that landed is refused"),
                () -> assertEquals(held, Files.exists(archive().resolve("mcp").resolve("status.json")),
                        "the record of its landing stays"));
    }

    private LessonId submitted(LessonStore store, ScopeTransaction write) {
        var submission = LessonSubmission.Submission.builder().title(CoreGenerators.lowerCaseWords(3, 12).next())
                .component(CoreGenerators.lowerCaseWords(3, 12).next()).category(LessonFrontMatter.Category.BUG)
                .remedy(new Remedy(Remedy.Kind.CHECK, CoreGenerators.lowerCaseWords(10, 30).next(), null))
                .provenance(Provenance.RUN_ARTIFACT).body("# Lesson").build();
        var facts = LessonSubmission.CreatingTransition.builder().planId(planId).references(List.of())
                .writingTaskGivenUntrustedText(false).planReadThirdPartyContent(false).build();
        return assertInstanceOf(LessonSubmission.Created.class, new LessonSubmission(store, Set.of(), "1.0.0")
                .submit(write, submission, facts, clock), "the lesson is created").lessonId();
    }

    private void inLessons(JournalScope lessons, Consumer<ScopeTransaction> work) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(lessons.lockKey());
            var write = ScopeTransaction.open(transaction, lessons, audit::add, clock);
            work.accept(write);
            write.commit();
        }
    }

    @Test
    @DisplayName("missing, invalid and expired items are skipped as no_longer_due")
    void missingInvalidAndExpiredItemsAreNoLongerDue() {
        writeArchive(false);
        var nullProject = Item.builder().ref(new ItemRef(Kind.PLAN, planId, null)).title("Plan " + planId)
                .outcome("merged").endedAt(ENDED).sizeBytes(999).durationDays(30)
                .durationSource(DurationSource.MACHINE).build();
        var invalidProject = Item.builder().ref(new ItemRef(Kind.PLAN, "Bad", project)).title("Bad")
                .outcome("merged").endedAt(ENDED).sizeBytes(1).durationDays(30)
                .durationSource(DurationSource.MACHINE).build();
        var absent = Item.builder().ref(new ItemRef(Kind.PLAN, "plan-absent", project)).title("Absent")
                .outcome("merged").endedAt(ENDED).sizeBytes(1).durationDays(30)
                .durationSource(DurationSource.MACHINE).build();
        var young = Item.builder().ref(new ItemRef(Kind.PLAN, planId, project)).title("Plan " + planId)
                .outcome("merged").endedAt(NOW).sizeBytes(999).durationDays(30)
                .durationSource(DurationSource.MACHINE).build();
        var opened = formAndDeleteItems(List.of(nullProject, invalidProject, absent, young));

        engine().run(NOW);

        var skipped = jobEvents(opened).stream().filter(event -> event.event() == Event.DELETED).toList();
        assertAll("the skipped plan items",
                () -> assertEquals(4, skipped.size(), "one deleted event is recorded per skipped item"),
                () -> assertTrue(skipped.stream().allMatch(event -> "no_longer_due".equals(event.reason())),
                        "every skipped item carries no_longer_due"),
                () -> assertTrue(Files.exists(archive().resolve("mcp").resolve("status.json")),
                        "the archived plan remains after the skips"));
    }

    @Test
    @DisplayName("a later job over an already tombstoned plan skips it as no_longer_due")
    void alreadyTombstonedPlanIsSkippedForANewJob() {
        writeArchive(false);
        formAndDelete();
        engine().run(NOW);
        var second = formAndDelete();

        engine().run(NOW);

        var skipped = jobEvents(second).stream().filter(event -> event.event() == Event.DELETED).toList();
        assertAll("the already deleted plan",
                () -> assertEquals(1, skipped.size(), "one deleted event records the skip"),
                () -> assertEquals("no_longer_due", skipped.getFirst().reason(), "the reason is no_longer_due"),
                () -> assertEquals(1, usage.storedRows().size(), "the aggregate row is not written twice"));
    }

    @Test
    @DisplayName("an archive without status and metrics is deleted with the item's title and outcome")
    void archiveWithoutStatusAndMetricsUsesItemFields() {
        var dir = archive();
        try {
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("request.md"), "# plan");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var opened = formAndDelete();

        engine().run(NOW);

        var tombstoneFile = dir.resolve("deleted.json");
        var tombstone = ArchiveTombstone.read(tombstoneFile,
                assertDoesNotThrowBytes(tombstoneFile));
        assertAll("the status-less archive",
                () -> assertEquals(JobState.DONE, journal.fold().job(opened.jobId()).orElseThrow().state(),
                        "the job reaches the done state"),
                () -> assertEquals("Plan " + planId, tombstone.title(), "the title falls back to the item"),
                () -> assertEquals("merged", tombstone.outcome(), "the outcome falls back to the item"),
                () -> assertTrue(usage.storedRows().isEmpty(), "no aggregate row is written without metrics"));
    }

    @Test
    @DisplayName("an unreadable status, metrics file or tombstone fails the deletion")
    void unreadableStatusMetricsOrTombstoneFailsDeletion() {
        writeArchive(false);
        try {
            Files.writeString(archive().resolve("mcp").resolve("status.json"), "{bad");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var statusJob = formAndDelete();
        engine().run(NOW);
        assertAll("the unreadable status",
                () -> assertEquals("store_refusal",
                        jobEvents(statusJob).stream().filter(event -> event.event() == Event.DELETE_FAILED)
                                .findFirst().orElseThrow().reason(),
                        "the unreadable status records store_refusal"),
                () -> assertTrue(Files.exists(archive().resolve("mcp").resolve("status.json")),
                        "the unreadable status stays"));
    }

    @Test
    @DisplayName("unreadable metrics and a malformed existing tombstone fail as store_refusal")
    void unreadableMetricsAndTombstoneFailDeletion() {
        var metricsPlan = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        planId = metricsPlan;
        writeArchive(false);
        try {
            Files.writeString(archive().resolve("metrics.json"), "{bad");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var metricsJob = formAndDelete();
        engine().run(NOW);

        var tombstonePlan = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        planId = tombstonePlan;
        try {
            Files.createDirectories(archive());
            Files.writeString(archive().resolve("deleted.json"), "{bad");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var tombstoneJob = formAndDelete();
        engine().run(NOW);

        assertAll("the unreadable metrics and tombstone",
                () -> assertEquals("store_refusal",
                        jobEvents(metricsJob).stream().filter(event -> event.event() == Event.DELETE_FAILED)
                                .findFirst().orElseThrow().reason(),
                        "unreadable metrics record store_refusal"),
                () -> assertTrue(Files.exists(archive().resolve("deleted.json")),
                        "the malformed tombstone stays"),
                () -> assertEquals("store_refusal",
                        jobEvents(tombstoneJob).stream().filter(event -> event.event() == Event.DELETE_FAILED)
                                .findFirst().orElseThrow().reason(),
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

    private static byte[] assertDoesNotThrowBytes(Path file) {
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

    private static List<Path> directories(Path root) {
        try (var paths = Files.walk(root)) {
            return paths.filter(Files::isDirectory).sorted(Comparator.reverseOrder()).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
