/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import lombok.Builder;
import org.easymock.Capture;
import org.easymock.CaptureType;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.log.CoreLogMessages;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.LessonFrontMatter.Retired.Verdict;
import de.planmarshall.core.store.LessonFrontMatter.Status;
import de.planmarshall.core.store.LessonResolution.Refusal;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The end of a lesson's claim at its plan's end (Store Schemas § A Claimed Lesson Ends with the Landing): retired where
 * the plan landed its changes, released on every other end, and left alone where another plan claimed it since.
 * <p>
 * The outcomes and phases are the wire names of the status schema, the lesson ids those of the fixed clock's hour.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("End of a lesson claim")
class LessonClaimEndTest {

    private static final Instant NOW = Instant.parse("2026-11-02T09:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final LessonId LESSON = new LessonId("2026-11-02-09-001");
    private static final LessonId SECOND = new LessonId("2026-11-02-09-002");

    @TempDir
    Path base;

    private String project;
    private String plan;
    private String otherPlan;
    private JournalScope lessons;
    private LessonStore store;
    private RecordingLockManager locks;
    private Capture<AuditEvent> audited;
    private AuditSink audit;
    private LessonClaimEnd claimEnd;

    @BeforeEach
    void createStore() throws IOException {
        project = "project-" + CoreGenerators.lowerCaseWords(3, 10).next();
        plan = "plan-a-" + CoreGenerators.lowerCaseWords(3, 10).next();
        otherPlan = "plan-b-" + CoreGenerators.lowerCaseWords(3, 10).next();
        lessons = JournalScope.lessons(base, project);
        Files.createDirectories(lessons.pathBase());
        store = new LessonStore(lessons);
        locks = new RecordingLockManager();
        audited = newCapture(CaptureType.ALL);
        audit = AuditSinkDoubles.capturing(audited);
        claimEnd = new LessonClaimEnd(base, project, locks, audit, CLOCK);
    }

    private void inTransaction(JournalScope scope, Consumer<ScopeTransaction> work) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            work.accept(write);
            write.commit();
        }
    }

    private void claimed(LessonId lessonId, String byPlan) {
        inTransaction(lessons, write -> store.create(write, lessonId, LessonFixtures.newLesson().build(), CLOCK));
        inTransaction(lessons, write -> store.claim(write, lessonId, byPlan, NOW));
    }

    private LessonFrontMatter frontMatter(LessonId lessonId) {
        return assertInstanceOf(LessonResolution.Found.class, store.get(lessonId), "the lesson should be readable")
                .lesson().frontMatter();
    }

    private byte[] bytes(LessonId lessonId) throws IOException {
        return Files.readAllBytes(lessons.resolve(LessonStore.storePath(lessonId)));
    }

    private void assertRetiredBy(String planId, LessonId lessonId) {
        var frontMatter = frontMatter(lessonId);
        var retired = frontMatter.retired();
        assertNotNull(retired, "the lesson should carry its retirement");
        assertAll("retired by the plan that landed",
                () -> assertEquals(Status.RETIRED, frontMatter.status(), "the lesson should be retired"),
                () -> assertNull(frontMatter.claim(), "the claim should be cleared"),
                () -> assertEquals(Verdict.APPLIED, retired.verdict(), "the verdict should be applied"),
                () -> assertEquals(planId, retired.by(), "the retirement should name the plan"));
    }

    private void assertReleased(LessonId lessonId) {
        var frontMatter = frontMatter(lessonId);
        assertAll("released and active",
                () -> assertEquals(Status.ACTIVE, frontMatter.status(), "the lesson should stay active"),
                () -> assertNull(frontMatter.claim(), "the claim should be released"),
                () -> assertNull(frontMatter.retired(), "a released lesson has no retirement"));
    }

    @Nested
    @DisplayName("by the act of the plan")
    class ByTheAct {

        @Test
        @DisplayName("retires every lesson of a plan that landed: the merge, the push, the write of the files")
        void landingRetires() {
            claimed(LESSON, plan);
            claimed(SECOND, plan);

            var outcomes = claimEnd.landed(plan);

            assertEquals(2, outcomes.size(), "both claimed lessons should be reported");
            assertRetiredBy(plan, LESSON);
            assertRetiredBy(plan, SECOND);
        }

        @Test
        @DisplayName("retires the lesson of a plan that ended merged, by pull request or by push")
        void mergedRetires() {
            claimed(LESSON, plan);

            claimEnd.ended(plan, "merged");

            assertRetiredBy(plan, LESSON);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = PlanOutcome.class, names = "MERGED", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("releases the lesson on every other end, which stays active")
        void everyOtherEndReleases(PlanOutcome outcome) {
            claimed(LESSON, plan);

            var outcomes = claimEnd.ended(plan, outcome.wireName());

            assertInstanceOf(LessonResolution.Released.class, outcomes.getFirst(), "the end should report a release");
            assertReleased(LESSON);
        }

        @Test
        @DisplayName("keeps the retirement of written files when the plan then ends handed_back")
        void filesLandingSurvivesTheHandBack() {
            claimed(LESSON, plan);
            claimEnd.landed(plan);

            var outcomes = claimEnd.ended(plan, "handed_back");

            assertTrue(outcomes.isEmpty(), "no claim should be left to release");
            assertRetiredBy(plan, LESSON);
        }

        @Test
        @DisplayName("refuses an outcome the status schema does not name and changes nothing")
        void refusesUnknownOutcome() {
            claimed(LESSON, plan);

            assertThrows(IllegalArgumentException.class, () -> claimEnd.ended(plan, "landed"),
                    "an undeclared outcome should be refused");

            assertNotNull(frontMatter(LESSON).claim(), "the claim should be left in place");
        }
    }

    @Nested
    @DisplayName("called again, or for a lesson of another plan")
    class Idempotence {

        @Test
        @DisplayName("a repeated landing writes nothing and reports the retirement")
        void repeatedLanding() throws Exception {
            claimed(LESSON, plan);
            claimEnd.landed(plan);
            var before = bytes(LESSON);

            var outcomes = claimEnd.landed(plan, List.of(LESSON));

            assertInstanceOf(LessonResolution.Retired.class, outcomes.getFirst(), "the retirement should be reported");
            assertArrayEquals(before, bytes(LESSON), "the lesson file should be unchanged");
        }

        @Test
        @DisplayName("a repeated release writes nothing and reports the lesson unclaimed")
        void repeatedRelease() throws Exception {
            claimed(LESSON, plan);
            claimEnd.ended(plan, "cancelled");
            var before = bytes(LESSON);

            var outcomes = claimEnd.ended(plan, "cancelled", List.of(LESSON));

            assertEquals(Refusal.UNCLAIMED, assertInstanceOf(LessonResolution.Unavailable.class, outcomes.getFirst(),
                    "the repeat should change nothing").refusal(), "the state should be reported");
            assertArrayEquals(before, bytes(LESSON), "the lesson file should be unchanged");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"merged", "cancelled"})
        @DisplayName("a lesson another plan claimed since is left as it is and names that plan")
        void otherPlansClaimIsLeft(String outcome) throws Exception {
            claimed(LESSON, plan);
            claimEnd.ended(plan, "handed_back");
            inTransaction(lessons, write -> store.claim(write, LESSON, otherPlan, NOW));
            var before = bytes(LESSON);

            var outcomes = claimEnd.ended(plan, outcome, List.of(LESSON));

            assertEquals(otherPlan, assertInstanceOf(LessonResolution.Unavailable.class, outcomes.getFirst(),
                    "the end should change nothing").claimingPlan(), "the claiming plan should be named");
            assertArrayEquals(before, bytes(LESSON), "the lesson file should be unchanged");
        }

        @Test
        @DisplayName("a plan that claims no lesson opens no transaction")
        void noClaimNoTransaction() {
            locks.reset();

            assertTrue(claimEnd.ended(plan, "cancelled").isEmpty(), "nothing should be reported");
            assertEquals(0, locks.transactions(), "no transaction should be opened");
        }
    }

    @Nested
    @DisplayName("in the recovery")
    class Recovery {

        private void writeStatus(String phase, @Nullable String outcome, Map<String, String> retained) {
            write(status(phase, outcome == null ? null : PlanOutcome.of(outcome).orElseThrow(), retained));
        }

        private void write(WorkflowStatus status) {
            var scope = JournalScope.plan(base, project, plan);
            try {
                Files.createDirectories(scope.pathBase().resolve("mcp"));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            inTransaction(scope, write -> new WorkflowStatusStore(scope).write(write, status));
        }

        private WorkflowStatus status(String phase, @Nullable PlanOutcome outcome,
                Map<String, String> retained) {
            return WorkflowStatus.builder().scopeType(JournalScopeType.PLAN).scopeId(plan).phase(phase)
                    .state("finalize.done").callStack(List.of()).policyCounters(Map.of()).waiverRequests(List.of())
                    .retryCounters(RetryCounters.empty()).activeJobs(Map.of()).activeTasks(Map.of())
                    .outcome(outcome)
                    .createdAt(NOW).phaseEnteredAt(NOW).updatedAt(NOW).retained(retained).build();
        }

        /**
         * One end of a plan as its status records it.
         *
         * @param name          what the record says
         * @param outcome       the outcome of the plan
         * @param mergeOutcome  the outcome of the landing, as it is retained; {@code null} without one
         * @param step          the record of the step that writes the files; {@code null} without one
         * @param workPerformed whether that step performed its work; {@code null} where it was not recorded
         * @param gap           the gap the plan recorded; {@code null} without one
         */
        @Builder
        record End(String name, PlanOutcome outcome, @Nullable String mergeOutcome, StepRecord.@Nullable Outcome step,
        @Nullable Boolean workPerformed, GapRecord.@Nullable Cause gap) {

            @Override
            public String toString() {
                return name;
            }
        }

        static final List<End> WRITTEN = List.of(
                End.builder().name("the files were written").outcome(PlanOutcome.HANDED_BACK)
                        .mergeOutcome("\"no_pr\"").step(StepRecord.Outcome.DONE).workPerformed(true).build(),
                End.builder().name("cancelled after the files were written").outcome(PlanOutcome.CANCELLED)
                        .mergeOutcome("\"no_pr\"").step(StepRecord.Outcome.DONE).workPerformed(true).build());

        static final List<End> NOT_WRITTEN = List.of(
                End.builder().name("another landing without a pull request").outcome(PlanOutcome.HANDED_BACK)
                        .mergeOutcome("\"no_pr\"").build(),
                End.builder().name("a plan that ended on a local branch").outcome(PlanOutcome.HANDED_BACK)
                        .mergeOutcome("\"no_pr\"").gap(GapRecord.Cause.LOCAL_ONLY).build(),
                End.builder().name("a file did not apply").outcome(PlanOutcome.HANDED_BACK)
                        .mergeOutcome("\"no_pr\"").step(StepRecord.Outcome.DONE).workPerformed(false)
                        .gap(GapRecord.Cause.FILES_NOT_APPLICABLE).build(),
                End.builder().name("a file did not apply, the work not recorded").outcome(PlanOutcome.HANDED_BACK)
                        .mergeOutcome("\"no_pr\"").step(StepRecord.Outcome.DONE)
                        .gap(GapRecord.Cause.FILES_NOT_APPLICABLE).build(),
                End.builder().name("the step did no work").outcome(PlanOutcome.HANDED_BACK)
                        .mergeOutcome("\"no_pr\"").step(StepRecord.Outcome.DONE).workPerformed(false).build(),
                End.builder().name("the step was skipped").outcome(PlanOutcome.HANDED_BACK)
                        .mergeOutcome("\"no_pr\"").step(StepRecord.Outcome.SKIPPED).build(),
                End.builder().name("a pull request left to the operator").outcome(PlanOutcome.HANDED_BACK)
                        .mergeOutcome("\"awaiting_human_merge\"").gap(GapRecord.Cause.MERGE_BY_OPERATOR).build(),
                End.builder().name("a file did not apply, on a local branch").outcome(PlanOutcome.HANDED_BACK)
                        .mergeOutcome("\"local_only\"").step(StepRecord.Outcome.DONE)
                        .gap(GapRecord.Cause.FILES_NOT_APPLICABLE).build(),
                End.builder().name("a pull request after the step began").outcome(PlanOutcome.HANDED_BACK)
                        .mergeOutcome("\"handed_back\"").step(StepRecord.Outcome.RUNNING).build(),
                End.builder().name("cancelled before the landing").outcome(PlanOutcome.CANCELLED).build(),
                End.builder().name("cancelled after a step without work").outcome(PlanOutcome.CANCELLED)
                        .step(StepRecord.Outcome.DONE).workPerformed(false).build());

        static final List<End> UNDECIDED = List.of(
                End.builder().name("the work of the step is not recorded").outcome(PlanOutcome.HANDED_BACK)
                        .mergeOutcome("\"no_pr\"").step(StepRecord.Outcome.DONE).build(),
                End.builder().name("the step never ended").outcome(PlanOutcome.HANDED_BACK)
                        .mergeOutcome("\"no_pr\"").step(StepRecord.Outcome.RUNNING).build(),
                End.builder().name("the step failed").outcome(PlanOutcome.HANDED_BACK).mergeOutcome("\"no_pr\"")
                        .step(StepRecord.Outcome.FAILED).build(),
                End.builder().name("cancelled while the step ran").outcome(PlanOutcome.CANCELLED)
                        .step(StepRecord.Outcome.RUNNING).build(),
                End.builder().name("cancelled after the step ended").outcome(PlanOutcome.CANCELLED)
                        .mergeOutcome("\"no_pr\"").step(StepRecord.Outcome.DONE).build(),
                End.builder().name("cancelled with an explicit null").outcome(PlanOutcome.CANCELLED)
                        .mergeOutcome("null").step(StepRecord.Outcome.RUNNING).build(),
                End.builder().name("the step failed, on a local branch").outcome(PlanOutcome.HANDED_BACK)
                        .mergeOutcome("\"local_only\"").step(StepRecord.Outcome.FAILED)
                        .gap(GapRecord.Cause.LOCAL_ONLY).build());

        /** Writes the status of a plan that ended this way, whose landing step stopped before it ended the claim. */
        private void writeEnd(End end) {
            var steps = new LinkedHashMap<String, StepRecord>();
            if (end.step() != null) {
                var ended = end.step() != StepRecord.Outcome.RUNNING;
                steps.put("default:land-files", StepRecord.builder().outcome(end.step())
                        .workPerformed(end.workPerformed()).skipReason(end.step() == StepRecord.Outcome.SKIPPED
                        ? "plan_default" : null)
                        .firings(List.of(Firing.builder().firedAt(NOW).cause(Firing.Cause.FIRST)
                                .queueTaskIds(List.of()).outcome(Firing.Outcome.valueOf(
                                ended ? end.step().name() : "RUNNING"))
                                .proposals(List.of()).build()))
                        .build());
            }
            var gaps = end.gap() == null ? List.<GapRecord>of()
                    : List.of(GapRecord.builder().cause(end.gap()).phase("phase-6-finalize")
                    .stateId("finalize.land-files").recordedAt(NOW).build());
            var phase = end.outcome() == PlanOutcome.CANCELLED ? "aborted" : "completed";
            var retained = end.mergeOutcome() == null ? Map.<String, String>of()
                    : Map.of("merge_outcome", end.mergeOutcome());
            write(status(phase, end.outcome(), retained).toBuilder().steps(steps).gaps(gaps).build());
        }

        @ParameterizedTest(name = "{0}")
        @FieldSource("WRITTEN")
        @DisplayName("retires the lesson of a plan whose record says that its files were written")
        void writtenFiles(End end) {
            claimed(LESSON, plan);
            writeEnd(end);
            archive();

            assertEquals(1, reconcile().size(), "the claim should be reconciled");

            assertRetiredBy(plan, LESSON);
        }

        @ParameterizedTest(name = "{0}")
        @FieldSource("WRITTEN")
        @DisplayName("the plan's own end retires as well when the record says that its files were written")
        void endedAfterTheFiles(End end) {
            claimed(LESSON, plan);
            writeEnd(end);
            archive();

            claimEnd.ended(plan, end.outcome().wireName());

            assertRetiredBy(plan, LESSON);
        }

        @ParameterizedTest(name = "{0}")
        @FieldSource("NOT_WRITTEN")
        @DisplayName("matched control: releases the lesson of a plan that wrote no files")
        void noWrittenFiles(End end) {
            claimed(LESSON, plan);
            writeEnd(end);
            archive();

            assertEquals(1, reconcile().size(), "the claim should be reconciled");

            assertReleased(LESSON);
        }

        @ParameterizedTest(name = "{0}")
        @FieldSource("UNDECIDED")
        @DisplayName("keeps the claims where the record does not say whether the files were written, logged once")
        void undecided(End end) {
            claimed(LESSON, plan);
            claimed(SECOND, plan);
            writeEnd(end);
            archive();

            assertAll("both claims stay",
                    () -> assertTrue(reconcile().isEmpty(), "nothing should be reconciled"),
                    () -> assertTrue(claimEnd.ended(plan, end.outcome().wireName()).isEmpty(),
                            "the end should end no claim"),
                    () -> assertTrue(reconcile().isEmpty(), "a second recovery should do no more"),
                    () -> assertNotNull(frontMatter(LESSON).claim(), "the first lesson should stay claimed"),
                    () -> assertNotNull(frontMatter(SECOND).claim(), "the second lesson should stay claimed"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    CoreLogMessages.WARN.LESSON_CLAIMS_UNDECIDED.resolveIdentifierString());
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, plan);
        }

        private void archive() {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(JournalScope.plan(base, project, plan).lockKey());
                assertInstanceOf(PlanArchive.Archived.class,
                        PlanArchive.archive(transaction, new ProjectStore(base, project), plan),
                        "the ended plan should be archived");
            }
        }

        private List<CrossScopeReconciler.Reconciliation> reconcile() {
            audited.reset();
            return claimEnd.reconcile(locks, audit);
        }

        @Test
        @DisplayName("retires the lesson of an archived merged plan with one audit record, and only once")
        void archivedMergedPlan() {
            claimed(LESSON, plan);
            writeStatus("completed", "merged", Map.of());
            archive();

            var applied = reconcile();
            var events = audited.getValues().stream().map(AuditEvent::event).toList();

            assertRetiredBy(plan, LESSON);
            assertAll("one reconciliation",
                    () -> assertEquals(List.of(new CrossScopeReconciler.Reconciliation("plan.end.lesson-claim",
                            LessonStore.storePath(LESSON))), applied, "the reconciliation should be reported"),
                    () -> assertEquals(List.of(AuditEvent.CROSS_SCOPE_RECONCILED), events,
                            "one record should be audited"),
                    () -> assertTrue(reconcile().isEmpty(), "a second run should find nothing"));
        }

        @Test
        @DisplayName("releases the lesson of a live plan whose terminal status names another outcome")
        void liveEndedPlan() {
            claimed(LESSON, plan);
            writeStatus("aborted", "cancelled", Map.of());

            assertEquals(1, reconcile().size(), "the claim should be reconciled");

            assertReleased(LESSON);
        }

        @Test
        @DisplayName("retires the lesson of a plan that was cancelled after its pull request was merged")
        void cancelledAfterItsMerge() {
            claimed(LESSON, plan);
            writeStatus("aborted", "cancelled", Map.of("merge_outcome", "\"merged\""));

            reconcile();

            assertRetiredBy(plan, LESSON);
        }

        @Test
        @DisplayName("the plan's own end retires as well when the record says that the plan was merged")
        void endedCancelledAfterItsMerge() {
            claimed(LESSON, plan);
            writeStatus("aborted", "cancelled", Map.of("merge_outcome", "\"merged\""));
            archive();

            claimEnd.ended(plan, "cancelled");

            assertRetiredBy(plan, LESSON);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"merged", "returned"})
        @DisplayName("reads the outcome of a plan the cleanup deleted from its tombstone")
        void deletedPlan(String outcome) throws Exception {
            claimed(LESSON, plan);
            var directory = new ProjectStore(base, project).directory(ProjectStore.Directory.ARCHIVE).resolve(plan);
            Files.createDirectories(directory);
            Files.write(directory.resolve("deleted.json"),
                    ArchiveTombstone.write(ArchiveTombstone.plan(plan, null, outcome, NOW, NOW, "cln-0001")));

            reconcile();

            if ("merged".equals(outcome)) {
                assertRetiredBy(plan, LESSON);
            } else {
                assertReleased(LESSON);
            }
        }

        @Test
        @DisplayName("releases the lesson of a plan that is nowhere any more")
        void vanishedPlan() {
            claimed(LESSON, plan);

            reconcile();

            assertReleased(LESSON);
        }

        @Test
        @DisplayName("leaves the claim of a running plan and of one whose status cannot be read")
        void runningAndUnreadablePlans() throws Exception {
            claimed(LESSON, plan);
            writeStatus("phase-5-execute", null, Map.of());
            claimed(SECOND, otherPlan);
            var unreadable = JournalScope.plan(base, project, otherPlan).resolve("mcp/status.json");
            Files.createDirectories(unreadable.getParent());
            Files.writeString(unreadable, "{");

            assertAll("no claim is ended",
                    () -> assertTrue(reconcile().isEmpty(), "nothing should be reconciled"),
                    () -> assertNotNull(frontMatter(LESSON).claim(), "the running plan should keep its claim"),
                    () -> assertNotNull(frontMatter(SECOND).claim(), "an unreadable plan should keep its claim"));
        }

        @Test
        @DisplayName("leaves the claim of a plan whose tombstone cannot be read")
        void unreadableTombstone() throws Exception {
            claimed(LESSON, plan);
            var directory = new ProjectStore(base, project).directory(ProjectStore.Directory.ARCHIVE).resolve(plan);
            Files.createDirectories(directory);
            Files.writeString(directory.resolve("deleted.json"), "{");

            assertTrue(reconcile().isEmpty(), "nothing should be reconciled");
            assertNotNull(frontMatter(LESSON).claim(), "the claim should be left in place");
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a tombstone that cannot be opened keeps its claim and holds up no other one")
        void closedTombstone() throws Exception {
            claimed(LESSON, plan);
            claimed(SECOND, otherPlan);
            var directory = new ProjectStore(base, project).directory(ProjectStore.Directory.ARCHIVE).resolve(plan);
            Files.createDirectories(directory);
            var tombstone = Files.write(directory.resolve("deleted.json"),
                    ArchiveTombstone.write(ArchiveTombstone.plan(plan, null, "merged", NOW, NOW, "cln-0001")));
            Files.setPosixFilePermissions(tombstone, Set.of());
            assumeFalse(Files.isReadable(tombstone), "a superuser reads every file");

            var applied = reconcile();

            assertEquals(1, applied.size(), "the other claim should be ended");
            assertNotNull(frontMatter(LESSON).claim(), "the claim should be left in place");
            assertReleased(SECOND);
        }
    }
}
