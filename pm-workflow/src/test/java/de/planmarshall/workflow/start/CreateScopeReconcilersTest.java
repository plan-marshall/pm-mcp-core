/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.start;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.CaptureRefPort;
import de.planmarshall.core.spi.EpicLedgerResolverPort;
import de.planmarshall.core.spi.ReferencesCreatePort;
import de.planmarshall.core.store.CrossScopeReconciler.Reconciliation;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.Lesson;
import de.planmarshall.core.store.LessonFrontMatter;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.log.WorkflowLogMessages;
import de.planmarshall.workflow.start.CreateScopeFixture.FullStart;
import de.planmarshall.workflow.start.CreateScopeFixture.Stopped;

/**
 * The recovery of {@code start.create-scope} (Store Schemas § Writes Outside the Scope; PM-WATCH-STORE-44): a creation
 * stopped after any of its writes is completed by the startup reconciliation to the end state of an uninterrupted
 * creation, each derived write applied exactly once with one {@code cross_scope_reconciled} record, and each of the
 * three reconcilers leaves alone what it must not touch. The ids, the instants and the texts are generated; the step
 * indexes are the fixed order of the writes, and the phase values and directory names are contracts.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Create-scope reconcilers")
class CreateScopeReconcilersTest {

    @TempDir
    Path directory;

    private CreateScopeFixture fixture;
    private ReferencesCreatePort references;
    private ReportSink reports;

    @BeforeEach
    void createStores() throws IOException {
        fixture = new CreateScopeFixture(directory);
        references = createNiceMock(ReferencesCreatePort.class);
        reports = createNiceMock(ReportSink.class);
        replay(references, reports);
    }

    /**
     * Writes the scope of a new plan and stops before every later write.
     *
     * @return the status of the plan, which names it and its creation instant
     */
    private WorkflowStatus createPlan(String phase, @Nullable String epicId, @Nullable Lesson lesson,
            ReferencesRecord.@Nullable CapturedChanges captured) throws IOException {
        var status = fixture.status(fixture.planId(), fixture.createdAt(), phase, epicId);
        var entryId = fixture.newEntry(epicId);
        if (lesson != null) {
            fixture.addLessonSource(entryId, lesson);
        }
        fixture.createScopeOnly(fixture.request(entryId, status, captured).build());
        return status;
    }

    private static void copyTree(Path from, Path to) throws IOException {
        try (Stream<Path> walk = Files.walk(from)) {
            for (var source : walk.toList()) {
                var target = to.resolve(from.relativize(source).toString());
                if (Files.isDirectory(source)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(source, target);
                }
            }
        }
    }

    @Nested
    @DisplayName("a creation stopped after one of its writes")
    class StoppedCreation {

        /** The writes after the scope, in their order: the capture ref, the epic row, the lesson claim. */
        private List<Reconciliation> derivedWrites(FullStart start) {
            return List.of(CreateScopeFixture.captureRef(start.planId),
                    CreateScopeFixture.epicRow(start.epicId, start.planId),
                    CreateScopeFixture.lessonClaim(start.lessonId));
        }

        // The step indexes are the order of the writes: 0 the scope, 1 the capture ref, 2 the row, 3 the claim.
        @ParameterizedTest(name = "stopped after step {0}")
        @ValueSource(ints = {0, 1, 2, 3})
        @DisplayName("is completed by the restart to the end state of an uninterrupted creation, each write once")
        void completedByRestart(int stopAfter) throws Exception {
            var start = new FullStart(fixture);
            var refs = new HashMap<String, List<String>>();
            var port = CreateScopeFixture.refsIn(refs);
            var sequence = fixture.stoppedAfter(fixture.stores(port, references, reports), stopAfter);
            assertThrows(Stopped.class, () -> sequence.run(start.request), "The creation should stop at the step");
            var expected = derivedWrites(start).subList(stopAfter, 3);

            var applied = fixture.restart(port, start.planId);

            assertAll(
                    () -> assertEquals(expected, applied, "The restart should apply the missing writes"),
                    () -> assertEquals(expected, fixture.reconciledRecords(),
                            "Each reconciliation should have one record"),
                    () -> assertEquals(Map.of(start.planId, List.of(start.snapshotSha)), refs,
                            "The capture ref should be written once"),
                    () -> assertEquals(Optional.of(fixture.startedRow(start.unstarted, start.createdAt)),
                            fixture.queue(start.epicId).read(start.planId),
                            "The row should be the uninterrupted run's"),
                    () -> assertEquals(Optional.of(new LessonFrontMatter.Claim(start.planId, start.createdAt)),
                            fixture.claimOf(start.lessonId), "The lesson should be claimed by the plan"),
                    () -> assertEquals(List.of(start.lessonId), fixture.lessonStore.claimedBy(start.planId).stream()
                            .map(found -> found.lessonId()).toList(), "The plan should hold one claim"),
                    () -> assertEquals(List.of(start.planId), planDirectories(),
                            "The restart should leave exactly one plan"));
        }

        @Test
        @DisplayName("a second reconciliation in a row applies nothing, writes nothing and records nothing more")
        void secondReconciliation() throws Exception {
            var start = new FullStart(fixture);
            var refs = new HashMap<String, List<String>>();
            var port = CreateScopeFixture.refsIn(refs);
            fixture.createScopeOnly(start.request);
            var first = fixture.restart(port, start.planId);
            var completed = CreateScopeFixture.snapshot(fixture.base);
            var records = fixture.auditEvents.getValues().size();

            var second = fixture.restart(port, start.planId);

            assertAll(
                    () -> assertEquals(derivedWrites(start), first, "The first restart should apply all three"),
                    () -> assertEquals(List.of(), second, "A second restart should apply nothing"),
                    () -> assertEquals(completed, CreateScopeFixture.snapshot(fixture.base),
                            "A second restart should change no file"),
                    () -> assertEquals(Map.of(start.planId, List.of(start.snapshotSha)), refs,
                            "A second restart should write no ref"),
                    () -> assertEquals(records, fixture.auditEvents.getValues().size(),
                            "A second restart should record nothing"));
        }

        @Test
        @DisplayName("matched control: a reconciliation after an uninterrupted creation changes and records nothing")
        void consistentStore() throws Exception {
            var start = new FullStart(fixture);
            var refs = new HashMap<String, List<String>>();
            var port = CreateScopeFixture.refsIn(refs);
            new CreateScopeSequence(fixture.stores(port, references, reports)).run(start.request);
            var before = CreateScopeFixture.snapshot(fixture.base);

            var applied = fixture.restart(port, start.planId);

            assertAll(
                    () -> assertEquals(List.of(), applied, "A consistent store should need no write"),
                    () -> assertEquals(before, CreateScopeFixture.snapshot(fixture.base),
                            "A consistent store should stay as it is"),
                    () -> assertEquals(Map.of(start.planId, List.of(start.snapshotSha)), refs,
                            "The capture ref should not be written again"),
                    () -> assertEquals(List.of(), fixture.reconciledRecords(),
                            "No reconciliation should be recorded"));
        }

        private List<String> planDirectories() throws IOException {
            try (Stream<Path> plans = Files.list(fixture.plansDirectory())) {
                return plans.map(plan -> plan.getFileName().toString()).toList();
            }
        }
    }

    @Nested
    @DisplayName("the capture-ref reconciler")
    class CaptureRef {

        /** The plans whose capture ref the reconciler does not write. */
        enum NotRestored {
            TERMINAL_PLAN, PLAN_WITHOUT_CAPTURED_CHANGES, REF_EXISTS
        }

        private CaptureRefReconciler reconciler(CaptureRefPort port) {
            return new CaptureRefReconciler(fixture.base, fixture.projectId, port, fixture.clock);
        }

        @Test
        @DisplayName("restores the missing ref of a non-terminal local_changes plan at its snapshot_sha")
        void restoresMissingRef() throws Exception {
            var snapshotSha = CreateScopeFixture.sha();
            var planId = createPlan(CreateScopeFixture.RUNNING_PHASE, null, null, fixture.captured(snapshotSha))
                    .scopeId();
            CaptureRefPort port = createMock(CaptureRefPort.class);
            expect(port.exists(planId)).andReturn(false).once();
            port.write(planId, snapshotSha);
            expectLastCall().once();
            replay(port);

            var applied = reconciler(port).reconcile(fixture.locks, fixture.audit);

            verify(port);
            assertAll(
                    () -> assertEquals(List.of(CreateScopeFixture.captureRef(planId)), applied,
                            "The ref's reconciliation should be applied"),
                    () -> assertEquals(List.of(CreateScopeFixture.captureRef(planId)), fixture.reconciledRecords(),
                            "The reconciliation should have one record"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(NotRestored.class)
        @DisplayName("writes no ref for a terminal plan, a plan without captured changes and a ref that exists")
        void writesNoRef(NotRestored variant) throws Exception {
            var phase = variant == NotRestored.TERMINAL_PLAN ? CreateScopeFixture.COMPLETED_PHASE
                    : CreateScopeFixture.RUNNING_PHASE;
            var captured = variant == NotRestored.PLAN_WITHOUT_CAPTURED_CHANGES ? null
                    : fixture.captured(CreateScopeFixture.sha());
            var planId = createPlan(phase, null, null, captured).scopeId();
            CaptureRefPort port = createMock(CaptureRefPort.class);
            if (variant == NotRestored.REF_EXISTS) {
                expect(port.exists(planId)).andReturn(true).once();
            }
            replay(port);

            var applied = reconciler(port).reconcile(fixture.locks, fixture.audit);

            verify(port);
            assertAll(
                    () -> assertEquals(List.of(), applied, "No reconciliation should be applied"),
                    () -> assertEquals(List.of(), fixture.reconciledRecords(),
                            "No reconciliation should be recorded"));
        }
    }

    @Nested
    @DisplayName("the epic-row reconciler")
    class EpicRow {

        /** The rows the reconciler leaves as they are. */
        enum LeftAlone {
            STARTED_ROW, ROW_OF_TERMINAL_PLAN, PLAN_WITHOUT_ORIGIN_EPIC, EPIC_WITHOUT_ROW
        }

        private EpicRowStartedReconciler reconciler() {
            return new EpicRowStartedReconciler(fixture.base, fixture.projectId, fixture.ledgers, fixture.clock);
        }

        @Test
        @DisplayName("sets the unstarted row of a non-terminal plan running with the plan's creation instant")
        void startsUnstartedRow() throws Exception {
            var epicId = fixture.epicId();
            var status = createPlan(CreateScopeFixture.RUNNING_PHASE, epicId, null, null);
            var planId = status.scopeId();
            var unstarted = fixture.queue(epicId).create(_ -> fixture.row(planId).build());

            var applied = reconciler().reconcile(fixture.locks, fixture.audit);

            assertAll(
                    () -> assertEquals(List.of(CreateScopeFixture.epicRow(epicId, planId)), applied,
                            "The row's reconciliation should be applied"),
                    () -> assertEquals(Optional.of(fixture.startedRow(unstarted, status.createdAt())),
                            fixture.queue(epicId).read(planId), "The row should start at the plan's creation"),
                    () -> assertEquals(List.of(CreateScopeFixture.epicRow(epicId, planId)),
                            fixture.reconciledRecords(), "The reconciliation should have one record"));
        }

        @Test
        @DisplayName("leaves the row of a plan that became terminal after the live plans were read")
        void leavesRowOfAPlanThatEndedMeanwhile() throws Exception {
            var epicId = fixture.epicId();
            var status = createPlan(CreateScopeFixture.RUNNING_PHASE, epicId, null, null);
            var planId = status.scopeId();
            var unstarted = fixture.queue(epicId).create(_ -> fixture.row(planId).build());
            // The resolver is asked between the read of the live plans and the write: the plan ends there
            EpicLedgerResolverPort ledgers = createMock(EpicLedgerResolverPort.class);
            expect(ledgers.ledgerDirectory(epicId)).andAnswer(() -> {
                end(planId, status, epicId);
                return fixture.ledgers.ledgerDirectory(epicId);
            });
            replay(ledgers);

            var applied = new EpicRowStartedReconciler(fixture.base, fixture.projectId, ledgers, fixture.clock)
                    .reconcile(fixture.locks, fixture.audit);

            verify(ledgers);
            assertAll(
                    () -> assertEquals(List.of(), applied, "No reconciliation should be applied"),
                    () -> assertEquals(Optional.of(unstarted), fixture.queue(epicId).read(planId),
                            "The row of the ended plan should stay unstarted"),
                    () -> assertEquals(List.of(), fixture.reconciledRecords(),
                            "No reconciliation should be recorded"));
        }

        private void end(String planId, WorkflowStatus status, String epicId) {
            var plan = JournalScope.plan(fixture.base, fixture.projectId, planId);
            try (var lock = fixture.locks.openTransaction()) {
                lock.acquire(plan.lockKey());
                var write = ScopeTransaction.open(lock, plan, fixture.audit, fixture.clock);
                new WorkflowStatusStore(plan).update(write, _ -> fixture.status(planId, status.createdAt(),
                        CreateScopeFixture.COMPLETED_PHASE, epicId));
                write.commit();
            }
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(LeftAlone.class)
        @DisplayName("leaves a started row whatever its status, a terminal plan's row, a plan of no epic and an"
                + " epic without the row")
        void leavesRowAlone(LeftAlone variant) throws Exception {
            var epicId = fixture.epicId();
            var phase = variant == LeftAlone.ROW_OF_TERMINAL_PLAN ? CreateScopeFixture.COMPLETED_PHASE
                    : CreateScopeFixture.RUNNING_PHASE;
            var origin = variant == LeftAlone.PLAN_WITHOUT_ORIGIN_EPIC ? null : epicId;
            var planId = createPlan(phase, origin, null, null).scopeId();
            var rowOwner = variant == LeftAlone.EPIC_WITHOUT_ROW ? fixture.planId() : planId;
            var row = variant == LeftAlone.STARTED_ROW
                    ? fixture.row(rowOwner).status(EpicQueueRow.Status.PAUSED).startedAt(fixture.createdAt())
                    : fixture.row(rowOwner);
            fixture.queue(epicId).create(_ -> row.build());
            var before = CreateScopeFixture.snapshot(fixture.ledgerRoot());

            var applied = reconciler().reconcile(fixture.locks, fixture.audit);

            assertAll(
                    () -> assertEquals(List.of(), applied, "No reconciliation should be applied"),
                    () -> assertTrue(Files.isRegularFile(fixture.rowFile(epicId, rowOwner)),
                            "The row should lie in the epic's queue"),
                    () -> assertEquals(before, CreateScopeFixture.snapshot(fixture.ledgerRoot()),
                            "The ledger should be byte-identical"),
                    () -> assertEquals(variant != LeftAlone.EPIC_WITHOUT_ROW,
                            Files.exists(fixture.rowFile(epicId, planId)), "No row should be created for the plan"),
                    () -> assertEquals(List.of(), fixture.reconciledRecords(),
                            "No reconciliation should be recorded"));
        }
    }

    @Nested
    @DisplayName("the lesson-claim reconciler")
    class LessonClaim {

        /** The lessons the reconciler leaves as they are without a warning. */
        enum Untouched {
            CLAIMED_BY_THIS_PLAN, LESSON_OF_TERMINAL_PLAN, PLAN_WITHOUT_LESSON_SOURCE
        }

        private LessonClaimReconciler reconciler() {
            return new LessonClaimReconciler(fixture.base, fixture.projectId, fixture.clock);
        }

        @Test
        @DisplayName("claims the unclaimed lesson of a non-terminal plan at the plan's creation instant")
        void claimsUnclaimedLesson() throws Exception {
            var lesson = fixture.createLesson();
            var lessonId = lesson.frontMatter().lessonId();
            var status = createPlan(CreateScopeFixture.RUNNING_PHASE, null, lesson, null);

            var applied = reconciler().reconcile(fixture.locks, fixture.audit);

            assertAll(
                    () -> assertEquals(List.of(CreateScopeFixture.lessonClaim(lessonId)), applied,
                            "The claim's reconciliation should be applied"),
                    () -> assertEquals(Optional.of(new LessonFrontMatter.Claim(status.scopeId(),
                                    status.createdAt())), fixture.claimOf(lessonId),
                            "The lesson should be claimed by the plan"),
                    () -> assertEquals(List.of(CreateScopeFixture.lessonClaim(lessonId)),
                            fixture.reconciledRecords(), "The reconciliation should have one record"));
        }

        @Test
        @DisplayName("leaves a lesson another plan claimed, applies nothing and logs the claim it left")
        void leavesLessonOfAnotherPlan() throws Exception {
            var lesson = fixture.createLesson();
            var lessonId = lesson.frontMatter().lessonId();
            var otherPlan = fixture.planId();
            var otherAt = fixture.createdAt();
            createPlan(CreateScopeFixture.RUNNING_PHASE, null, lesson, null);
            fixture.claim(lessonId, otherPlan, otherAt);

            var applied = reconciler().reconcile(fixture.locks, fixture.audit);

            assertAll(
                    () -> assertEquals(List.of(), applied, "No reconciliation should be applied"),
                    () -> assertEquals(Optional.of(new LessonFrontMatter.Claim(otherPlan, otherAt)),
                            fixture.claimOf(lessonId), "The other plan's claim should be kept"),
                    () -> assertEquals(List.of(), fixture.reconciledRecords(),
                            "No reconciliation should be recorded"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    WorkflowLogMessages.WARN.LESSON_CLAIM_LEFT.resolveIdentifierString());
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Untouched.class)
        @DisplayName("applies nothing and warns of nothing for its own claim, a terminal plan and a plan of no lesson")
        void appliesNothing(Untouched variant) throws Exception {
            var lesson = fixture.createLesson();
            var lessonId = lesson.frontMatter().lessonId();
            var phase = variant == Untouched.LESSON_OF_TERMINAL_PLAN ? CreateScopeFixture.COMPLETED_PHASE
                    : CreateScopeFixture.RUNNING_PHASE;
            var status = createPlan(phase, null, variant == Untouched.PLAN_WITHOUT_LESSON_SOURCE ? null : lesson,
                    null);
            if (variant == Untouched.CLAIMED_BY_THIS_PLAN) {
                fixture.claim(lessonId, status.scopeId(), status.createdAt());
            }
            var expectedClaim = variant == Untouched.CLAIMED_BY_THIS_PLAN
                    ? Optional.of(new LessonFrontMatter.Claim(status.scopeId(), status.createdAt()))
                    : Optional.<LessonFrontMatter.Claim>empty();
            var before = CreateScopeFixture.snapshot(fixture.lessonsDirectory());

            var applied = reconciler().reconcile(fixture.locks, fixture.audit);

            assertAll(
                    () -> assertEquals(List.of(), applied, "No reconciliation should be applied"),
                    () -> assertEquals(expectedClaim, fixture.claimOf(lessonId),
                            "The lesson's claim should be as before"),
                    () -> assertFalse(before.isEmpty(), "The lesson store should hold the lesson"),
                    () -> assertEquals(before, CreateScopeFixture.snapshot(fixture.lessonsDirectory()),
                            "The lesson store should be byte-identical"),
                    () -> assertEquals(List.of(), fixture.reconciledRecords(),
                            "No reconciliation should be recorded"));
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN,
                    WorkflowLogMessages.WARN.LESSON_CLAIM_LEFT.resolveIdentifierString());
        }
    }

    @Nested
    @DisplayName("a plan whose source manifest is torn")
    class TornSourceManifest {

        private String tornPlan;

        @BeforeEach
        void tearManifest() throws IOException {
            tornPlan = createPlan(CreateScopeFixture.RUNNING_PHASE, null, null, null).scopeId();
            // sources/sources.json is the layout's name of the manifest; generated letters are no JSON document.
            Files.write(fixture.planDirectory(tornPlan).resolve("sources/sources.json"),
                    Generators.letterStrings(10, 40).next().getBytes(UTF_8));
        }

        @Test
        @DisplayName("stops neither the capture ref nor the epic row of another plan from being reconciled")
        void otherReconcilersStillReconcile() throws Exception {
            var epicId = fixture.epicId();
            var snapshotSha = CreateScopeFixture.sha();
            var status = createPlan(CreateScopeFixture.RUNNING_PHASE, epicId, null, fixture.captured(snapshotSha));
            var planId = status.scopeId();
            var unstarted = fixture.queue(epicId).create(_ -> fixture.row(planId).build());
            var refs = new HashMap<String, List<String>>();
            var captureRefs = new CaptureRefReconciler(fixture.base, fixture.projectId,
                    CreateScopeFixture.refsIn(refs), fixture.clock);
            var epicRows = new EpicRowStartedReconciler(fixture.base, fixture.projectId, fixture.ledgers,
                    fixture.clock);

            var refApplied = captureRefs.reconcile(fixture.locks, fixture.audit);
            var rowApplied = epicRows.reconcile(fixture.locks, fixture.audit);

            assertAll(
                    () -> assertEquals(List.of(CreateScopeFixture.captureRef(planId)), refApplied,
                            "The ref's reconciliation should be applied"),
                    () -> assertEquals(Map.of(planId, List.of(snapshotSha)), refs,
                            "The capture ref should be written once"),
                    () -> assertEquals(List.of(CreateScopeFixture.epicRow(epicId, planId)), rowApplied,
                            "The row's reconciliation should be applied"),
                    () -> assertEquals(Optional.of(fixture.startedRow(unstarted, status.createdAt())),
                            fixture.queue(epicId).read(planId), "The row should start at the plan's creation"));
        }

        @Test
        @DisplayName("is refused by the lesson-claim reconciler, the only one that reads the manifest")
        void lessonClaimReconcilerRefuses() {
            var reconciler = new LessonClaimReconciler(fixture.base, fixture.projectId, fixture.clock);

            assertThrows(StoreRefusal.class, () -> reconciler.reconcile(fixture.locks, fixture.audit),
                    "A torn manifest should refuse the lesson claim");
        }
    }

    @Nested
    @DisplayName("the enumeration of the live plans")
    class LivePlans {

        @Test
        @DisplayName("ignores a directory of plans/ without mcp/status.json and one whose name is no plan id")
        void ignoresWhatIsNoLivePlan() throws Exception {
            var live = new FullStart(fixture);
            fixture.createScopeOnly(live.request);
            var notLive = fixture.planId();
            copyTree(fixture.planDirectory(live.planId), fixture.planDirectory(notLive));
            Files.delete(fixture.planDirectory(notLive).resolve("mcp/status.json"));
            // An upper-case name with an underscore is outside the grammar of a plan id.
            copyTree(fixture.planDirectory(live.planId), fixture.plansDirectory().resolve("NOT_A_PLAN"));
            var refs = new HashMap<String, List<String>>();
            var expected = List.of(CreateScopeFixture.captureRef(live.planId),
                    CreateScopeFixture.epicRow(live.epicId, live.planId),
                    CreateScopeFixture.lessonClaim(live.lessonId));

            var applied = fixture.restart(CreateScopeFixture.refsIn(refs), live.planId);

            assertAll(
                    () -> assertEquals(expected, applied, "Only the live plan should be reconciled"),
                    () -> assertEquals(Map.of(live.planId, List.of(live.snapshotSha)), refs,
                            "Only the live plan should get its ref"),
                    () -> assertEquals(expected, fixture.reconciledRecords(),
                            "Only the live plan should be recorded"));
        }
    }
}
