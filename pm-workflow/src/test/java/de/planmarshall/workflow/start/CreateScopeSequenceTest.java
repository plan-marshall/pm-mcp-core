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
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.stream.Stream;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.CaptureRefPort;
import de.planmarshall.core.spi.PlanLocationPort;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LessonFrontMatter;
import de.planmarshall.core.store.LessonResolution;
import de.planmarshall.core.store.PlanOverridesStore;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ReferencesStore;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.log.WorkflowLogMessages;
import de.planmarshall.workflow.primitive.StartGate;
import de.planmarshall.workflow.setup.MachineOnboarding;
import de.planmarshall.workflow.start.CreateScopeFixture.FullStart;
import de.planmarshall.workflow.start.CreateScopeFixture.Stopped;
import de.planmarshall.workflow.start.CreateScopeSequence.Created;
import de.planmarshall.workflow.start.CreateScopeSequence.Refused;

/**
 * The write order of {@code start.create-scope} (Store Schemas § Writes Outside the Scope; PM-WATCH-STORE-44): the
 * end state of an uninterrupted creation with every optional write, the base branch and the initial references of the
 * new scope, the one {@code plan.started} report after the order, a lesson claimed elsewhere, the window before the
 * entry's deletion, and the refusals. The ids, the instants and the texts are generated; the file names, the source
 * kinds and the report arguments are contracts.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Create-scope sequence")
class CreateScopeSequenceTest {

    @TempDir
    Path directory;

    private CreateScopeFixture fixture;
    private ReportSink reports;

    @BeforeEach
    void createStores() throws IOException {
        fixture = new CreateScopeFixture(directory);
        reports = createNiceMock(ReportSink.class);
        replay(reports);
    }

    private CreateScopeSequence sequence(Map<String, List<String>> refs) {
        return new CreateScopeSequence(fixture.stores(CreateScopeFixture.refsIn(refs), reports));
    }

    @Nested
    @DisplayName("an uninterrupted creation with local changes, an epic row and a lesson")
    class Uninterrupted {

        private FullStart start;
        private Map<String, List<String>> refs;
        private CreateScopeSequence.Outcome outcome;

        @BeforeEach
        void run() throws IOException {
            start = new FullStart(fixture);
            refs = new HashMap<>();
            outcome = sequence(refs).run(start.request);
        }

        @Test
        @DisplayName("answers the created plan without a lesson refusal")
        void created() {
            var created = assertInstanceOf(Created.class, outcome, "The creation should answer a created plan");

            assertAll(
                    () -> assertNull(created.lessonRefusal(), "A claimed lesson should leave no refusal"),
                    () -> assertFalse(created.entryKept(), "An unchanged entry should not be kept"),
                    () -> assertEquals(2, created.moved().sources(), "Both sources should be carried"),
                    () -> assertEquals(2, created.moved().sourceFiles(), "Both source files should be carried"));
        }

        @Test
        @DisplayName("leaves sources/, request.md and the staged status mcp/status.json in the plan scope")
        void planScope() {
            var plan = fixture.planDirectory(start.planId);

            assertAll(
                    () -> assertTrue(Files.isRegularFile(plan.resolve("sources/sources.json")),
                            "The plan should hold its source manifest"),
                    () -> assertEquals(fixture.description, Files.readString(plan.resolve("sources")
                                    .resolve(CreateScopeFixture.DESCRIPTION_FILE), UTF_8),
                            "The description should be moved in"),
                    () -> assertTrue(Files.isRegularFile(plan.resolve("sources")
                                    .resolve("lesson-" + start.lessonId.value() + ".md")),
                            "The lesson source should be moved in"),
                    () -> assertTrue(Files.readString(plan.resolve("request.md"), UTF_8)
                            .contains(fixture.description), "The request should carry the description"),
                    () -> assertTrue(Files.isRegularFile(plan.resolve("mcp/status.json")),
                            "The plan's record should make it live"),
                    () -> assertEquals(Optional.of(start.status), new WorkflowStatusStore(
                            JournalScope.plan(fixture.base, fixture.projectId, start.planId)).read(),
                            "The staged status should be the plan's record"));
        }

        @Test
        @DisplayName("writes the capture ref once at the recorded snapshot_sha")
        void captureRef() {
            assertEquals(Map.of(start.planId, List.of(start.snapshotSha)), refs,
                    "The capture ref should be written once");
        }

        @Test
        @DisplayName("sets the epic row running with the plan's creation instant as started_at")
        void epicRow() {
            var row = fixture.queue(start.epicId).read(start.planId).orElseThrow();

            assertAll(
                    () -> assertEquals(EpicQueueRow.Status.RUNNING, row.status(), "The row should be running"),
                    () -> assertEquals(start.createdAt, row.startedAt(),
                            "The row should start at the plan's creation"),
                    () -> assertEquals(fixture.startedRow(start.unstarted, start.createdAt), row,
                            "Every other member of the row should be kept"));
        }

        @Test
        @DisplayName("claims the lesson for the plan at the plan's creation instant")
        void lessonClaim() {
            assertEquals(Optional.of(new LessonFrontMatter.Claim(start.planId, start.createdAt)),
                    fixture.claimOf(start.lessonId), "The lesson should be claimed by the plan");
        }

        @Test
        @DisplayName("deletes the entry's record and its directory")
        void entryDeleted() {
            assertAll(
                    () -> assertEquals(Optional.empty(), fixture.entries.read(start.entryId),
                            "The entry's record should be gone"),
                    () -> assertFalse(Files.exists(fixture.entryDirectory(start.entryId)),
                            "The entry's directory should be deleted"));
        }
    }

    @Nested
    @DisplayName("the new scope")
    class NewScope {

        @Test
        @DisplayName("carries the base branch of a pr start in overrides.json")
        void baseBranchOfPullRequest() throws Exception {
            var planId = fixture.planId();
            var branch = "release/" + CoreGenerators.lowerCaseWords(3, 12).next();
            var status = fixture.status(planId, fixture.createdAt(), CreateScopeFixture.RUNNING_PHASE, null);
            var request = fixture.request(fixture.newEntry(null), status, null)
                    .pullRequestBaseBranch(branch).build();

            sequence(new HashMap<>()).run(request);

            assertEquals(branch, new PlanOverridesStore(JournalScope.plan(fixture.base, fixture.projectId, planId))
                    .read().baseBranch(), "The base branch should be the plan's override");
        }

        @Test
        @DisplayName("writes no overrides.json for a start that is no pr start")
        void noBaseBranchOtherwise() throws Exception {
            var planId = fixture.planId();
            var status = fixture.status(planId, fixture.createdAt(), CreateScopeFixture.RUNNING_PHASE, null);
            var request = fixture.request(fixture.newEntry(null), status, null).build();

            sequence(new HashMap<>()).run(request);

            assertAll(
                    () -> assertTrue(Files.isRegularFile(fixture.planDirectory(planId).resolve("mcp/status.json")),
                            "The plan should be created"),
                    () -> assertFalse(Files.exists(fixture.planDirectory(planId).resolve("overrides.json")),
                            "No overrides should be written"));
        }

        @Test
        @DisplayName("holds references.json with the captured changes as the record keeps them")
        void initialReferences() throws Exception {
            var start = new FullStart(fixture);

            sequence(new HashMap<>()).run(start.request);

            assertEquals(Optional.of(ReferencesRecord.initial(start.captured, List.of())),
                    new ReferencesStore(JournalScope.plan(fixture.base, fixture.projectId, start.planId)).snapshot(),
                    "The references should hold the capture");
        }

        @Test
        @DisplayName("declares the paths of the commits ahead with the captured ones")
        void commitsAhead() throws Exception {
            var start = new FullStart(fixture);
            var ahead = CoreGenerators.lowerCaseWords(3, 12).next() + "/Ahead.java";
            var request = fixture.request(start.entryId, start.status, start.captured).epicId(start.epicId)
                    .lessonId(start.lessonId).commitsAheadPaths(List.of(ahead)).build();

            sequence(new HashMap<>()).run(request);

            assertTrue(new ReferencesStore(JournalScope.plan(fixture.base, fixture.projectId, start.planId)).snapshot()
                    .orElseThrow().declaredFiles().contains(ahead), "The path of the commit ahead is declared");
        }

        @Test
        @DisplayName("leaves no references.json when the transaction of the scope is refused")
        void noReferencesWithoutThePlan() throws Exception {
            var start = new FullStart(fixture);
            var status = fixture.planDirectory(start.planId).resolve("request.md");
            Files.createDirectories(status.getParent());
            Files.writeString(status, "");
            var sequence = sequence(new HashMap<>());

            assertThrows(IllegalStateException.class, () -> sequence.run(start.request),
                    "A store that exists should refuse the creation");

            assertFalse(Files.exists(fixture.planDirectory(start.planId).resolve(ReferencesStore.STORE_PATH)),
                    "No references should exist without the plan");
        }

        @Test
        @DisplayName("keeps an entry whose nested transcript gained a turn after the move")
        void nestedTurnKeepsTheEntry() throws Exception {
            var start = new FullStart(fixture);
            var turn = fixture.entries.chatDirectory(start.entryId).resolve("turns/0002.json");
            var stores = fixture.stores(CreateScopeFixture.refsIn(new HashMap<>()), reports);

            var outcome = new CreateScopeSequence(stores, step -> {
                if (step == 0) {
                    write(turn);
                }
            }).run(start.request);

            assertAll(
                    () -> assertTrue(assertInstanceOf(Created.class, outcome, "The plan should be created")
                            .entryKept(), "The entry should be kept"),
                    () -> assertTrue(Files.exists(turn), "The added turn should still be there"));
        }

        private static void write(Path file) {
            try {
                Files.createDirectories(file.getParent());
                Files.writeString(file, "{}");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    @Nested
    @DisplayName("the plan.started report")
    class Report {

        @Test
        @DisplayName("is written once after the order ended, from the plan, with plan_id and epic_id as arguments")
        void onceAfterTheOrder() throws Exception {
            var start = new FullStart(fixture);
            var orderEnded = new AtomicBoolean();
            ReportSink sink = createMock(ReportSink.class);
            // plan_id and epic_id are the argument names of the report's subject and body.
            expect(sink.report(eq(ReportKind.PLAN_STARTED), eq(ReportFrom.plan(fixture.projectId, start.planId)),
                    eq(Map.of("plan_id", start.planId)), eq(Map.of("epic_id", start.epicId)), anyObject()))
                    .andAnswer(() -> {
                        orderEnded.set(!Files.exists(fixture.entryDirectory(start.entryId))
                                && fixture.claimOf(start.lessonId).isPresent());
                        return null;
                    }).once();
            replay(sink);
            var sequence = new CreateScopeSequence(fixture.stores(CreateScopeFixture.refsIn(new HashMap<>()),
                    sink));

            sequence.run(start.request);

            verify(sink);
            assertTrue(orderEnded.get(), "The report should follow the last write");
        }

        @Test
        @DisplayName("names no epic in its body for a plan of no epic")
        void withoutEpic() throws Exception {
            var planId = fixture.planId();
            var status = fixture.status(planId, fixture.createdAt(), CreateScopeFixture.RUNNING_PHASE, null);
            ReportSink sink = createMock(ReportSink.class);
            expect(sink.report(eq(ReportKind.PLAN_STARTED), eq(ReportFrom.plan(fixture.projectId, planId)),
                    eq(Map.of("plan_id", planId)), eq(Map.of()), anyObject())).andReturn(null).once();
            replay(sink);
            var sequence = new CreateScopeSequence(fixture.stores(CreateScopeFixture.refsIn(new HashMap<>()),
                    sink));

            var outcome = sequence.run(fixture.request(fixture.newEntry(null), status, null).build());

            verify(sink);
            assertInstanceOf(Created.class, outcome, "The plan of no epic should be created");
        }

        private static Stream<Arguments> refusedRechecks() {
            // One changed fact per reason, which are the contract; StartGateTest holds the decision of every reason.
            return Stream.of(
                    refusal(StartGate.MACHINE_NOT_ONBOARDED, facts -> facts.onboarding(MachineOnboarding.builder()
                            .firstRunCompleted(false).state("onboard.harnesses").pendingSteps(List.of("harnesses"))
                            .completedSteps(Set.of("language")).build())),
                    refusal(StartGate.PROJECT_NOT_READY, facts -> facts.project(StartGate.ProjectFacts.builder()
                            .enrolled(true).setupComplete(false).integrations(List.of()).build())),
                    refusal(StartGate.CONFIG_DIRTY, facts -> facts.config(configured(StartGate.ConfigState.DIRTY))),
                    refusal(StartGate.CONFIG_INVALID,
                            facts -> facts.config(configured(StartGate.ConfigState.INVALID))),
                    refusal(StartGate.PLAN_ID_TAKEN, facts -> facts.planLocation(
                            _ -> PlanLocationPort.Location.DELETED)),
                    refusal(StartGate.LIFECYCLE_CLOSED,
                            facts -> facts.lifecycle(StartGate.LifecycleState.LIFECYCLE_CLOSED)),
                    refusal(StartGate.ROW_NOT_LAUNCHABLE,
                            facts -> facts.fromEpicRow(true).epicRowLaunchable(false)),
                    refusal(StartGate.LESSON_UNAVAILABLE, facts -> facts.lessonRefusal("claimed")),
                    refusal(StartGate.HEAD_NOT_WRITABLE,
                            facts -> facts.prHeadRefusal(StartGate.HEAD_NOT_WRITABLE)),
                    refusal(StartGate.NO_LOCAL_CHANGES,
                            facts -> facts.fromLocalChanges(true).localChangesEmpty(true)),
                    refusal(StartGate.LANDING_NOT_COMMITTING,
                            facts -> facts.fromLocalChanges(true).landing("landing.files")));
        }

        private static Arguments refusal(String reason, Consumer<StartGate.RecheckInput.RecheckInputBuilder> changed) {
            return Arguments.of(reason, changed);
        }

        private static StartGate.ConfigFacts configured(StartGate.ConfigState state) {
            return StartGate.ConfigFacts.of(state, ".marshall/config/project.json");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("refusedRechecks")
        @DisplayName("is not written after a refused re-check, which writes nothing and calls no port")
        void noneAfterRefusal(String reason, Consumer<StartGate.RecheckInput.RecheckInputBuilder> changed)
                throws Exception {
            var start = new FullStart(fixture);
            var facts = fixture.recheck(start.planId);
            changed.accept(facts);
            var closed = facts.build();
            var request = fixture.request(start.entryId, start.status, start.captured).epicId(start.epicId)
                    .lessonId(start.lessonId).recheck(closed).build();
            CaptureRefPort captureRefs = createMock(CaptureRefPort.class);
            ReportSink sink = createMock(ReportSink.class);
            replay(captureRefs, sink);
            var before = CreateScopeFixture.snapshot(fixture.base);

            var outcome = new CreateScopeSequence(fixture.stores(captureRefs, sink)).run(request);

            verify(captureRefs, sink);
            var refused = assertInstanceOf(Refused.class, outcome, "The creation should be refused");
            assertAll(
                    () -> assertEquals(reason, refused.refusal().reason(),
                            "The refusal should be the re-check's"),
                    () -> assertFalse(Files.exists(fixture.planDirectory(start.planId).resolve("mcp/status.json")),
                            "No plan record should be written"),
                    () -> assertFalse(Files.exists(fixture.planDirectory(start.planId)),
                            "No plan directory should be created"),
                    () -> assertEquals(before, CreateScopeFixture.snapshot(fixture.base),
                            "No file should change after a refusal"),
                    () -> assertTrue(fixture.entries.read(start.entryId).isPresent(),
                            "The entry should stay as it is"));
        }

        @Test
        @DisplayName("is not written when the order is stopped after its last write")
        void noneWhenStopped() throws Exception {
            var start = new FullStart(fixture);
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            // Step 4 is the entry's deletion, the last of the five writes of a start with every optional write.
            var sequence = fixture.stoppedAfter(fixture.stores(CreateScopeFixture.refsIn(new HashMap<>()),
                    sink), 4);

            assertThrows(Stopped.class, () -> sequence.run(start.request), "The order should stop at its end");

            verify(sink);
            assertEquals(Optional.empty(), fixture.entries.read(start.entryId),
                    "The last write should have been made");
        }
    }

    @Nested
    @DisplayName("a lesson claimed elsewhere")
    class LessonClaimedElsewhere {

        @Test
        @DisplayName("is not taken: the plan is created, the refusal claimed is recorded and logged")
        void notTaken() throws Exception {
            var start = new FullStart(fixture);
            var otherPlan = fixture.planId();
            var otherAt = fixture.createdAt();
            fixture.claim(start.lessonId, otherPlan, otherAt);

            var outcome = sequence(new HashMap<>()).run(start.request);

            var created = assertInstanceOf(Created.class, outcome, "The plan should still be created");
            var refusal = created.lessonRefusal();
            assertNotNull(refusal, "The refused claim should be recorded");
            assertAll(
                    () -> assertEquals(LessonResolution.Refusal.CLAIMED, refusal.refusal(),
                            "The refusal should be claimed"),
                    () -> assertEquals(otherPlan, refusal.claimingPlan(),
                            "The refusal should name the other plan"),
                    () -> assertEquals(Optional.of(new LessonFrontMatter.Claim(otherPlan, otherAt)),
                            fixture.claimOf(start.lessonId), "The other plan's claim should be kept"),
                    () -> assertTrue(Files.isRegularFile(fixture.planDirectory(start.planId)
                            .resolve("mcp/status.json")), "The plan should be live"),
                    () -> assertEquals(Optional.empty(), fixture.entries.read(start.entryId),
                            "The entry should be deleted all the same"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    WorkflowLogMessages.WARN.LESSON_CLAIM_REFUSED.resolveIdentifierString());
        }

        @Test
        @DisplayName("matched control: a claimed lesson logs no refused claim")
        void claimedLogsNothing() throws Exception {
            var start = new FullStart(fixture);

            sequence(new HashMap<>()).run(start.request);

            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN,
                    WorkflowLogMessages.WARN.LESSON_CLAIM_REFUSED.resolveIdentifierString());
        }
    }

    @Nested
    @DisplayName("the window before the entry's deletion")
    class BeforeEntryDeletion {

        @Test
        @DisplayName("leaves the entry whole, and a repeated creation is refused by the creates of the new scope;"
                + " the recovery of this window is owed to the assembly (ADR core-store/086)")
        void entryLeftWholeAndRepeatRefused() throws Exception {
            var start = new FullStart(fixture);
            var refs = new HashMap<String, List<String>>();
            var entry = fixture.entryDirectory(start.entryId);
            var whole = CreateScopeFixture.snapshot(entry);
            // Step 3 is the lesson claim, the write before the entry's deletion.
            var stopped = fixture.stoppedAfter(fixture.stores(CreateScopeFixture.refsIn(refs), reports),
                    3);
            assertThrows(Stopped.class, () -> stopped.run(start.request), "The order should stop in the window");
            var afterStop = CreateScopeFixture.snapshot(entry);
            var repeated = sequence(refs);

            assertThrows(IllegalStateException.class, () -> repeated.run(start.request),
                    "A repeated creation should be refused");

            assertAll(
                    () -> assertFalse(whole.isEmpty(), "The entry should hold its stores before the run"),
                    () -> assertEquals(whole, afterStop, "The stop should leave the entry whole"),
                    () -> assertEquals(whole, CreateScopeFixture.snapshot(entry),
                            "The refused repeat should leave the entry whole"),
                    () -> assertTrue(fixture.entries.read(start.entryId).isPresent(),
                            "The entry's record should still be there"),
                    () -> assertEquals(Map.of(start.planId, List.of(start.snapshotSha)), refs,
                            "The capture ref should not be written again"),
                    () -> assertEquals(Optional.of(new LessonFrontMatter.Claim(start.planId, start.createdAt)),
                            fixture.claimOf(start.lessonId), "The lesson should stay claimed by the plan"));
        }
    }

    @Nested
    @DisplayName("a plan that ended after its scope was committed")
    class PlanEndedAfterItsScope {

        @Test
        @DisplayName("keeps the epic row unstarted, the lesson unclaimed and the capture ref absent, as its end left them")
        void rowAndLessonLeft() throws Exception {
            var start = new FullStart(fixture);
            var plan = JournalScope.plan(fixture.base, fixture.projectId, start.planId);
            var refs = new HashMap<String, List<String>>();
            // Step 0 is the new scope: the plan is live from there and may end before the row is written.
            var sequence = new CreateScopeSequence(fixture.stores(CreateScopeFixture.refsIn(refs), reports), step -> {
                if (step == 0) {
                    try (var lock = fixture.locks.openTransaction()) {
                        lock.acquire(plan.lockKey());
                        var write = ScopeTransaction.open(lock, plan, fixture.audit, fixture.clock);
                        new WorkflowStatusStore(plan).update(write, _ -> fixture.status(start.planId,
                                start.createdAt, CreateScopeFixture.COMPLETED_PHASE, start.epicId));
                        write.commit();
                    }
                }
            });

            var outcome = sequence.run(start.request);

            assertAll(
                    () -> assertInstanceOf(Created.class, outcome, "The plan should still be created"),
                    () -> assertTrue(refs.isEmpty(), "The ended plan should get no capture ref"),
                    () -> assertEquals(Optional.of(start.unstarted), fixture.queue(start.epicId).read(start.planId),
                            "The row of the ended plan should stay unstarted"),
                    () -> assertEquals(Optional.empty(), fixture.claimOf(start.lessonId),
                            "The lesson of the ended plan stays unclaimed"));
        }
    }

    @Nested
    @DisplayName("an entry written again after its stores moved into the plan")
    class EntryChangedAfterTheMove {

        @Test
        @DisplayName("is kept whole with what it gained, logged ENTRY_CHANGED_KEPT and answered as kept;"
                + " plan.started is still reported")
        void keptAndLogged() throws Exception {
            var start = new FullStart(fixture);
            var gained = fixture.createLesson();
            ReportSink sink = createMock(ReportSink.class);
            // plan_id and epic_id are the argument names of the report's subject and body.
            expect(sink.report(eq(ReportKind.PLAN_STARTED), eq(ReportFrom.plan(fixture.projectId, start.planId)),
                    eq(Map.of("plan_id", start.planId)), eq(Map.of("epic_id", start.epicId)), anyObject()))
                    .andReturn(null).once();
            replay(sink);
            var entry = fixture.entryDirectory(start.entryId);
            var afterTheWrite = new HashMap<String, String>();
            // Step 0 is the new scope: the workspace lock is free from there until the entry's deletion.
            var sequence = new CreateScopeSequence(fixture.stores(CreateScopeFixture.refsIn(new HashMap<>()),
                    sink), step -> {
                if (step == 0) {
                    fixture.addLessonSource(start.entryId, gained);
                    afterTheWrite.putAll(snapshotOf(entry));
                }
            });

            var outcome = sequence.run(start.request);

            verify(sink);
            var created = assertInstanceOf(Created.class, outcome, "The plan should still be created");
            assertAll(
                    () -> assertTrue(created.entryKept(), "The outcome should name the kept entry"),
                    () -> assertEquals(2, created.moved().sources(), "The plan holds the entry as it was moved"),
                    () -> assertTrue(fixture.entries.read(start.entryId).isPresent(),
                            "The entry's record should still be there"),
                    () -> assertFalse(afterTheWrite.isEmpty(), "The entry should hold its stores after the write"),
                    () -> assertEquals(afterTheWrite, CreateScopeFixture.snapshot(entry),
                            "The entry should be kept whole with its gain"),
                    () -> assertEquals(3, fixture.entries.readSources(start.entryId).orElseThrow().sources().size(),
                            "The gained source should stay in the entry"),
                    () -> assertTrue(Files.isRegularFile(fixture.planDirectory(start.planId)
                            .resolve("mcp/status.json")), "The plan should be live"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    WorkflowLogMessages.WARN.ENTRY_CHANGED_KEPT.resolveIdentifierString());
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, start.entryId.value());
        }

        @Test
        @DisplayName("that gained a turn of its transcript below chat/ is kept with it, logged ENTRY_CHANGED_KEPT"
                + " and answered as kept")
        void keptForATranscriptTurn() throws Exception {
            var start = new FullStart(fixture);
            var turn = Generators.letterStrings(10, 80).next();
            ReportSink sink = createMock(ReportSink.class);
            // plan_id and epic_id are the argument names of the report's subject and body.
            expect(sink.report(eq(ReportKind.PLAN_STARTED), eq(ReportFrom.plan(fixture.projectId, start.planId)),
                    eq(Map.of("plan_id", start.planId)), eq(Map.of("epic_id", start.epicId)), anyObject()))
                    .andReturn(null).once();
            replay(sink);
            // The transcript directory chat/ of the entry is the contract; the file's name is generated
            var transcript = fixture.entries.chatDirectory(start.entryId)
                    .resolve(Generators.letterStrings(5, 12).next() + ".jsonl");
            // Step 0 is the new scope: the workspace lock is free from there until the entry's deletion.
            var sequence = new CreateScopeSequence(fixture.stores(CreateScopeFixture.refsIn(new HashMap<>()),
                    sink), step -> {
                if (step == 0) {
                    writeTurn(transcript, turn);
                }
            });

            var outcome = sequence.run(start.request);

            verify(sink);
            var created = assertInstanceOf(Created.class, outcome, "The plan should still be created");
            assertAll(
                    () -> assertTrue(created.entryKept(), "The outcome should name the kept entry"),
                    () -> assertTrue(fixture.entries.read(start.entryId).isPresent(),
                            "The entry's record should still be there"),
                    () -> assertEquals(turn, Files.readString(transcript, UTF_8),
                            "The gained turn should stay in the transcript"),
                    () -> assertTrue(Files.isRegularFile(fixture.planDirectory(start.planId)
                            .resolve("mcp/status.json")), "The plan should be live"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    WorkflowLogMessages.WARN.ENTRY_CHANGED_KEPT.resolveIdentifierString());
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, start.entryId.value());
        }

        @Test
        @DisplayName("matched control: an entry nothing wrote again is deleted and logs no kept entry")
        void unchangedLogsNothing() throws Exception {
            var start = new FullStart(fixture);

            var outcome = sequence(new HashMap<>()).run(start.request);

            assertFalse(assertInstanceOf(Created.class, outcome, "The plan should be created").entryKept(),
                    "An unchanged entry should not be kept");
            assertFalse(Files.exists(fixture.entryDirectory(start.entryId)),
                    "The unchanged entry should be deleted");
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN,
                    WorkflowLogMessages.WARN.ENTRY_CHANGED_KEPT.resolveIdentifierString());
        }

        private static void writeTurn(Path transcript, String turn) {
            try {
                Files.createDirectories(transcript.getParent());
                Files.writeString(transcript, turn, UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        private static Map<String, String> snapshotOf(Path entry) {
            try {
                return CreateScopeFixture.snapshot(entry);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    @Nested
    @DisplayName("a creation that cannot start")
    class CannotStart {

        @Test
        @DisplayName("refuses an entry that does not exist")
        void missingEntry() {
            var planId = fixture.planId();
            var status = fixture.status(planId, fixture.createdAt(), CreateScopeFixture.RUNNING_PHASE, null);
            var neverCreated = new EntryId("ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()));
            var request = fixture.request(neverCreated, status, null).build();
            var sequence = sequence(new HashMap<>());

            assertThrows(IllegalArgumentException.class, () -> sequence.run(request),
                    "A missing entry should be refused");

            assertFalse(Files.exists(fixture.planDirectory(planId).resolve("mcp/status.json")),
                    "No plan should be made live");
        }

        @Test
        @DisplayName("refuses an epic that holds no queue row of the plan before the first write and any port call")
        void epicWithoutRow() throws Exception {
            var planId = fixture.planId();
            var epicId = fixture.epicId();
            var status = fixture.status(planId, fixture.createdAt(), CreateScopeFixture.RUNNING_PHASE, epicId);
            var entryId = fixture.newEntry(epicId);
            var request = fixture.request(entryId, status, null).epicId(epicId).build();
            CaptureRefPort captureRefs = createMock(CaptureRefPort.class);
            ReportSink sink = createMock(ReportSink.class);
            replay(captureRefs, sink);
            var entry = CreateScopeFixture.snapshot(fixture.entryDirectory(entryId));
            var sequence = new CreateScopeSequence(fixture.stores(captureRefs, sink));

            assertThrows(IllegalStateException.class, () -> sequence.run(request),
                    "An epic without the row should be refused");

            verify(captureRefs, sink);
            assertAll(
                    () -> assertEquals(Optional.empty(), fixture.queue(epicId).read(planId),
                            "No row should be created"),
                    () -> assertFalse(Files.exists(fixture.planDirectory(planId).resolve("mcp/status.json")),
                            "No plan should be made live"),
                    () -> assertFalse(entry.isEmpty(), "The entry should hold its stores before the run"),
                    () -> assertEquals(entry, CreateScopeFixture.snapshot(fixture.entryDirectory(entryId)),
                            "The refusal should leave the entry whole"),
                    () -> assertTrue(fixture.entries.read(entryId).isPresent(),
                            "The entry's record should still be there"));
        }
    }
}
