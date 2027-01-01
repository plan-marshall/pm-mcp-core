/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.store.DecompositionDraft;
import de.planmarshall.core.store.DecompositionDraft.Row;
import de.planmarshall.core.store.DecompositionDraft.Run;
import de.planmarshall.core.store.DecompositionDraftCodec;
import de.planmarshall.core.store.DecompositionDraftStore;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.Lifecycle;
import de.planmarshall.core.store.EpicHeader.Workstream;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicInbox;
import de.planmarshall.core.store.EpicIntent;
import de.planmarshall.core.store.EpicIntent.SourceClaim;
import de.planmarshall.core.store.EpicLinkage;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueRow.DeclaredSurface;
import de.planmarshall.core.store.EpicQueueRow.Status;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.EpicSpec;
import de.planmarshall.core.store.FollowUpRecord;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LandingRecord;
import de.planmarshall.core.store.LandingStore;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.MessageEvent;
import de.planmarshall.core.store.MessageLog;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ReferencesRecord.UnplannedChange;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.epic.EpicEndedPlanReaction.FollowUpStaging;
import de.planmarshall.workflow.epic.EpicEndedPlanReaction.Landed;
import de.planmarshall.workflow.epic.EpicEndedPlanReaction.NotOrchestrated;
import de.planmarshall.workflow.epic.EpicEndedPlanReaction.Overlap;
import de.planmarshall.workflow.epic.EpicEndedPlanReaction.Proposal;
import de.planmarshall.workflow.epic.EpicEndedPlanReaction.Recorded;
import de.planmarshall.workflow.epic.EpicEndedPlanReaction.Staged;
import de.planmarshall.workflow.epic.EpicNextWork.Outcome;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * {@link EpicEndedPlanReaction} records a landing with the overlap facts of its analysis, sends the analysis' proposal
 * through the return evaluation in both automatic modes, holds the dependants of a plan that ended without landing,
 * stages the follow-up of a re-plan as a row, and owns three predicates of {@code epic.next-work} (Model Work § An
 * Epic Runs by Itself, <i>An ended plan</i>; watch PM-WATCH-DISP-37, first half).
 * <p>
 * The paths, the reason and refusal codes, the follow-up ids and the claim section are the contract of the stores and
 * the staging check; the ids are generated.
 */
@EnableGeneratorController
@DisplayName("Epic reaction on an ended plan")
class EpicEndedPlanReactionTest {

    private static final Instant AT = Instant.parse("2026-12-24T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);
    private static final String FILE_A = "pm-core/src/main/java/de/planmarshall/core/store/EpicIntent.java";
    private static final String FILE_B = "pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicAct.java";
    private static final String FILE_C = "pm-core/src/main/java/de/planmarshall/core/store/EpicHeader.java";
    private static final String FILE_D = "pm-core/src/main/java/de/planmarshall/core/store/EpicSpec.java";
    private static final String FILE_E = "pm-core/src/main/java/de/planmarshall/core/store/EpicInbox.java";
    private static final String SECTION = "### Claim Labels\n\n- OBSERVED: the claim is stated";
    private static final String UNREADABLE_SECTION = "### Claim Labels\n\nprose where a list belongs";
    private static final String DONE_WHEN = "the follow-up is merged";

    @TempDir
    Path base;

    private String suffix;
    private String projectId;
    private String epicId;
    private Path ledgerDirectory;
    private JournalScope scope;
    private LockKey epicLock;
    private LockManager locks;
    private AuditSink audit;
    private EpicQueueStore queue;
    private LandingStore landings;
    private DecompositionDraftStore drafts;
    private WorkspaceView view;
    private String planA;
    private String planB;
    private String planC;

    @BeforeEach
    void setUp() throws IOException {
        suffix = "%d".formatted(Generators.integers(1_000, 999_999).next());
        projectId = "project-" + suffix;
        epicId = "epic-" + suffix;
        ledgerDirectory = base.resolve("ledger").resolve(epicId);
        Files.createDirectories(ledgerDirectory);
        epicLock = LockKey.epic(base, projectId, epicId);
        scope = JournalScope.epic(base, projectId, epicId);
        Files.createDirectories(scope.pathBase());
        locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andAnswer(LockDoubles::holdingEverything).anyTimes();
        replay(locks);
        audit = createNiceMock(AuditSink.class);
        replay(audit);
        queue = new EpicQueueStore(ledgerDirectory, epicLock, locks);
        landings = new LandingStore(ledgerDirectory, epicLock, locks);
        drafts = new DecompositionDraftStore(scope, locks, audit, CLOCK);
        view = new WorkspaceView(Set.of(FILE_A, FILE_B, FILE_C, FILE_D, FILE_E),
                Map.of("pm-core", "pm-core", "pm-workflow", "pm-workflow"), Set.of(".marshall/local"));
        planA = "plan-a-" + suffix;
        planB = "plan-b-" + suffix;
        planC = "plan-c-" + suffix;
        var sections = new LinkedHashMap<String, String>();
        sections.put(planA, SECTION);
        sections.put(planB, SECTION);
        sections.put(planC, SECTION);
        EpicSpec.write(ledgerDirectory.resolve("spec.md"), sections);
        var header = EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION).epicId(epicId).title("Epic " + epicId).createdAt(AT)
                .sources(List.of())
                .intent(new EpicIntent("the destination of the epic under test",
                        List.of(Generators.letterStrings(10, 40).next(), Generators.letterStrings(10, 40).next(),
                                Generators.letterStrings(10, 40).next()),
                        List.of("a non-goal"), List.of(),
                        List.of(new SourceClaim("a source claim", "a non-goal", null))))
                .workstreams(List.of(new Workstream("ws-one", "Workstream one", 1)))
                .parallelizationScope(4).autoStart(true).overlapMaxFiles(0).lifecycle(Lifecycle.ACTIVE)
                .terminalReason(null).archivedAt(null).completionReview(null).build();
        new EpicHeaderStore(ledgerDirectory, epicLock, locks).create(header);
    }

    private EpicQueueRow stage(String planId, Status status, List<String> prerequisites, String path) {
        return queue.create(position -> EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION).planId(planId).ordinal("PLAN-" + planId)
                .position(position).workstreamId("ws-one").status(status).prerequisites(prerequisites)
                .declaredSurface(new DeclaredSurface(List.of(path), List.of())).specSection(planId)
                .doneWhen(DONE_WHEN).stagedAt(AT).updatedAt(AT).build());
    }

    private EpicQueueRow committed(String planId) {
        return queue.read(planId).orElseThrow();
    }

    private ReportSink reports(int recutReports) {
        ReportSink sink = createMock(ReportSink.class);
        if (recutReports > 0) {
            expect(sink.report(eq(ReportKind.EPIC_RECUT_APPLIED), eq(ReportFrom.epic(projectId, epicId)),
                    anyObject(Map.class), anyObject(Map.class), anyObject())).andReturn(null).times(recutReports);
        }
        replay(sink);
        return sink;
    }

    private EpicEndedPlanReaction reaction(ReportSink sink) {
        return new EpicEndedPlanReaction(ledgerDirectory, scope, locks, audit,
                new RecutEvaluation(ledgerDirectory, scope, locks, sink, projectId, CLOCK), drafts);
    }

    private EpicEndedPlanReaction reaction() {
        return reaction(reports(0));
    }

    private void automaticMode(boolean automatic) {
        new EpicHeaderStore(ledgerDirectory, epicLock, locks)
                .update(header -> header.withSettings(header.parallelizationScope(), automatic,
                        header.overlapMaxFiles()));
    }

    private static UnplannedChange unplanned(String path) {
        return UnplannedChange.builder().path(path).provenance(ReferencesRecord.Provenance.FINALIZE)
                .phase(ReferencesRecord.Phase.PHASE_6_FINALIZE).recordedAt(AT).build();
    }

    private Landed landed(String planId, EpicLinkage.State linkage, String... unplannedPaths) {
        return Landed.builder().linkage(linkage)
                .landing(new LandingRecord(LandingRecord.FORMAT_VERSION, planId,
                        CoreGenerators.landingEnvelopes(planId).next()))
                .unplannedChanges(List.of(unplannedPaths).stream().map(EpicEndedPlanReactionTest::unplanned).toList())
                .view(view).build();
    }

    @Nested
    @DisplayName("A landed plan")
    class LandedPlan {

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("is recorded with its unplanned changes and the unordered overlap, naming plans and paths")
        void unorderedOverlapIsNamed(boolean automatic) {
            automaticMode(automatic);
            stage(planA, Status.MERGED, List.of(), FILE_A);
            stage(planB, Status.STAGED, List.of(), FILE_B);
            stage(planC, Status.RUNNING, List.of(), FILE_C);

            var result = reaction().landed(landed(planA, EpicLinkage.State.ORCHESTRATED, FILE_B, FILE_C, FILE_D));

            var recorded = assertInstanceOf(Recorded.class, result, "the landing is recorded");
            assertAll("the facts of the landing analysis",
                    () -> assertTrue(recorded.newlyRecorded(), "this call appended the landing"),
                    () -> assertTrue(landings.contains(planA), "the landing record is in the store"),
                    () -> assertEquals(List.of(FILE_B, FILE_C, FILE_D),
                            recorded.facts().unplannedChanges().stream().map(UnplannedChange::path).toList(),
                            "the unplanned changes are carried"),
                    () -> assertEquals(List.of(new Overlap(planB, Set.of(FILE_B)),
                                    new Overlap(planC, Set.of(FILE_C))), recorded.facts().overlaps(),
                            "each overlap names its plan and paths"),
                    () -> assertEquals(2, recorded.facts().overlaps().size(), "the overlap count is two"));
        }

        @Test
        @DisplayName("has no overlap with a row ordered with it, a terminal row, or without unplanned changes")
        void orderedOverlapIsNone() {
            stage(planA, Status.MERGED, List.of(), FILE_A);
            stage(planB, Status.STAGED, List.of(planA), FILE_B);
            stage(planC, Status.ABANDONED, List.of(), FILE_C);
            var planned = "planned-" + suffix;
            stage(planned, Status.MERGED, List.of(), FILE_D);

            var ordered = reaction().landed(landed(planA, EpicLinkage.State.ORCHESTRATED, FILE_B, FILE_C));
            var withoutUnplanned = reaction().landed(landed(planned, EpicLinkage.State.ORCHESTRATED));

            assertAll("the landings without an unordered overlap",
                    () -> assertEquals(List.of(), assertInstanceOf(Recorded.class, ordered,
                                    "the ordered landing is recorded").facts().overlaps(),
                            "an ordered or terminal row is no overlap"),
                    () -> assertEquals(List.of(), assertInstanceOf(Recorded.class, withoutUnplanned,
                                    "the planned landing is recorded").facts().overlaps(),
                            "no unplanned change is no overlap"));
        }

        @Test
        @DisplayName("names a row whose surface cannot be resolved as unevaluated and never as disjoint")
        void unresolvableSurfaceIsUnevaluated() {
            stage(planA, Status.MERGED, List.of(), FILE_A);
            stage(planB, Status.STAGED, List.of(), ".marshall/local/ignored.txt");

            var result = reaction().landed(landed(planA, EpicLinkage.State.ORCHESTRATED, FILE_D));

            assertEquals(List.of(planB), assertInstanceOf(Recorded.class, result, "the landing is recorded").facts()
                    .unevaluated(), "the unresolvable row is unevaluated");
        }

        @Test
        @DisplayName("is recorded once: a repeated call answers the same facts without a second record")
        void repeatedLandingIsNotAppendedTwice() {
            stage(planA, Status.MERGED, List.of(), FILE_A);
            stage(planB, Status.STAGED, List.of(), FILE_B);
            var request = landed(planA, EpicLinkage.State.ORCHESTRATED, FILE_B);
            var first = assertInstanceOf(Recorded.class, reaction().landed(request), "the landing is recorded");

            var second = assertInstanceOf(Recorded.class, reaction().landed(request), "the repeat is answered");

            assertAll("the repeated landing",
                    () -> assertFalse(second.newlyRecorded(), "the repeat appended nothing"),
                    () -> assertEquals(first.facts(), second.facts(), "the facts are the same"),
                    () -> assertEquals(1, landings.list().records().size(), "the store holds one record"));
        }

        @Test
        @DisplayName("is owed a reaction while a live unheld row relies on it, read from the queue alone")
        void endOwedAReactionIsReadFromTheQueue() {
            stage(planA, Status.ABANDONED, List.of(), FILE_A);
            stage(planB, Status.STAGED, List.of(planA), FILE_B);
            stage(planC, Status.MERGED, List.of(), FILE_C);
            var reaction = reaction();

            var owed = reaction.endsOwedAReaction();
            reaction.endedWithoutLanding(planA, EpicLinkage.State.ORCHESTRATED, AT);

            assertAll("the reaction that is owed",
                    () -> assertEquals(List.of(planA), owed, "the ended plan with a dependant is owed"),
                    () -> assertEquals(List.of(), reaction.endsOwedAReaction(),
                            "nothing is owed once the dependant is held"));
        }

        @Test
        @DisplayName("of an orchestrated plan without a row in the epic is refused and not recorded")
        void landingWithoutARowIsRefused() {
            stage(planB, Status.STAGED, List.of(), FILE_B);
            var request = landed(planA, EpicLinkage.State.ORCHESTRATED, FILE_B);
            var reaction = reaction();

            assertThrows(IllegalArgumentException.class, () -> reaction.landed(request),
                    "a landing without a row is refused");

            assertFalse(landings.contains(planA), "no landing record is written");
        }

        @ParameterizedTest
        @EnumSource(value = EpicLinkage.State.class, names = "ORCHESTRATED", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("of a plan that is not orchestrated writes nothing")
        void notOrchestratedWritesNothing(EpicLinkage.State linkage) {
            stage(planA, Status.MERGED, List.of(), FILE_A);

            var result = reaction().landed(landed(planA, linkage, FILE_B));

            assertAll("the landing of a plan outside the epic",
                    () -> assertEquals(new NotOrchestrated(linkage), result, "the answer names the linkage"),
                    () -> assertFalse(landings.contains(planA), "no landing record is written"));
        }
    }

    @Nested
    @DisplayName("A proposal of the landing analysis")
    class AnalysisProposal {

        private Row rowOf(EpicQueueRow row) {
            return Row.builder().planId(row.planId()).replaces(row.planId()).workstreamId(row.workstreamId())
                    .prerequisites(row.prerequisites()).declaredSurface(row.declaredSurface())
                    .specSection(row.specSection()).doneWhen(row.doneWhen()).editedByOperator(false).build();
        }

        private DecompositionDraft proposal(List<Row> rows, List<String> dropped) {
            return DecompositionDraft.builder().formatVersion(DecompositionDraft.FORMAT_VERSION).revision(1L)
                    .run(Run.RECUT)
                    .instruction(null).intent(null).rows(rows).sections(Map.of()).workstreams(List.of())
                    .dropped(dropped).operatorDropped(List.of()).updatedAt(AT).build();
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("that only re-orders staged rows is applied through the return evaluation in both modes")
        void reorderIsApplied(boolean automatic) {
            automaticMode(automatic);
            stage(planA, Status.STAGED, List.of(), FILE_A);
            stage(planB, Status.STAGED, List.of(), FILE_B);
            var sink = reports(1);
            var reorder = proposal(List.of(rowOf(committed(planB)), rowOf(committed(planA))), List.of());

            var result = reaction(sink).proposal(reorder, view);

            assertAll("the applied proposal",
                    () -> assertInstanceOf(RecutEvaluation.Applied.class, result.outcome(),
                            "the return evaluation applied it"),
                    () -> assertFalse(result.waitsForReview(), "an applied proposal does not wait"),
                    () -> assertEquals(0, committed(planB).position(), "the rows are re-ordered"),
                    () -> assertTrue(drafts.read().isEmpty(), "no decomposition draft is written"));
            verify(sink);
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("that only amends a staged row's surface and prerequisites is applied in both modes")
        void amendmentIsApplied(boolean automatic) {
            automaticMode(automatic);
            stage(planA, Status.STAGED, List.of(), FILE_A);
            stage(planB, Status.STAGED, List.of(), FILE_B);
            var sink = reports(1);
            var amended = Row.builder().planId(planA).replaces(planA).workstreamId("ws-one")
                    .prerequisites(List.of(planB)).declaredSurface(new DeclaredSurface(List.of(FILE_D), List.of()))
                    .specSection(planA).doneWhen(DONE_WHEN).editedByOperator(false).build();

            var result = reaction(sink).proposal(proposal(List.of(amended), List.of()), view);

            assertAll("the applied amendment",
                    () -> assertEquals(new RecutEvaluation.Applied(1, 0), result.outcome(),
                            "the return evaluation amended one row"),
                    () -> assertEquals(List.of(planB), committed(planA).prerequisites(),
                            "the prerequisites are amended"),
                    () -> assertEquals(List.of(FILE_D), committed(planA).declaredSurface().paths(),
                            "the declared surface is amended"));
            verify(sink);
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("that drops a plan waits for the review as the decomposition draft in both modes")
        void dropWaitsForTheReview(boolean automatic) {
            automaticMode(automatic);
            stage(planA, Status.STAGED, List.of(), FILE_A);
            stage(planB, Status.STAGED, List.of(), FILE_B);
            var sink = reports(0);
            var drop = proposal(List.of(rowOf(committed(planA))), List.of(planB));

            var result = reaction(sink).proposal(drop, view);
            var again = reaction(sink).proposal(drop, view);

            assertAll("the proposal that waits",
                    () -> assertInstanceOf(RecutEvaluation.Review.class, result.outcome(),
                            "the return evaluation routes it to the review"),
                    () -> assertTrue(result.waitsForReview(), "the proposal waits in the draft store"),
                    () -> assertEquals(drop, drafts.read().orElseThrow(), "the draft is the proposal"),
                    () -> assertTrue(again.waitsForReview(), "a repeat finds its own draft waiting"),
                    () -> assertEquals(Status.STAGED, committed(planB).status(), "no queue row is changed"));
            verify(sink);
        }

        @Test
        @DisplayName("that is repeated after a restart with another revision and instant still finds its own proposal")
        void repeatedProposalIsRecognisedByContent() {
            stage(planA, Status.STAGED, List.of(), FILE_A);
            stage(planB, Status.STAGED, List.of(), FILE_B);
            var drop = proposal(List.of(rowOf(committed(planA))), List.of(planB));
            var first = reaction().proposal(drop, view);
            var sameContent = DecompositionDraft.builder()
                    .formatVersion(drop.formatVersion()).revision(drop.revision() + 5L).run(drop.run())
                    .instruction(drop.instruction()).intent(drop.intent()).rows(drop.rows())
                    .sections(drop.sections()).workstreams(drop.workstreams()).dropped(drop.dropped())
                    .operatorDropped(drop.operatorDropped()).updatedAt(drop.updatedAt().plusSeconds(7)).build();

            var second = reaction().proposal(sameContent, view);

            assertAll("the repeated proposal",
                    () -> assertTrue(first.waitsForReview(), "the first proposal waits in the draft store"),
                    () -> assertTrue(second.waitsForReview(), "the restarted proposal is recognised by content"));
        }

        @Test
        @DisplayName("that needs the review is not saved over another open draft")
        void openDraftIsKept() {
            stage(planA, Status.STAGED, List.of(), FILE_A);
            stage(planB, Status.STAGED, List.of(), FILE_B);
            var open = proposal(List.of(rowOf(committed(planB))), List.of(planA));
            drafts.write(open, 0L);
            var drop = proposal(List.of(rowOf(committed(planA))), List.of(planB));

            var result = reaction().proposal(drop, view);

            assertAll("the proposal beside an open draft",
                    () -> assertFalse(result.waitsForReview(), "the proposal is not saved"),
                    () -> assertEquals(open, drafts.read().orElseThrow(), "the open draft is kept"));
        }

        @Test
        @DisplayName("that finds a journaled open draft recovers it before reading")
        void recoveredJournalIsAnOpenDraft() throws Exception {
            stage(planA, Status.STAGED, List.of(), FILE_A);
            stage(planB, Status.STAGED, List.of(), FILE_B);
            var open = proposal(List.of(rowOf(committed(planB))), List.of(planA));
            writePendingCreation(open);
            var drop = proposal(List.of(rowOf(committed(planA))), List.of(planB));

            var result = reaction().proposal(drop, view);

            assertAll("the journaled open draft",
                    () -> assertFalse(result.waitsForReview(), "the proposal is not saved over the recovered draft"),
                    () -> assertEquals(open, drafts.read().orElseThrow(), "the recovered draft is kept"),
                    () -> assertFalse(Files.exists(scope.journalFile()), "the pending journal is recovered"));
        }

        private void writePendingCreation(DecompositionDraft pending) {
            var hook = (ScopeTransaction.StepHook) (step, target) -> {
                if (step == ScopeTransaction.Step.JOURNAL) {
                    throw new IllegalStateException("stop after journal");
                }
            };
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(epicLock);
                var write = ScopeTransaction.open(transaction, scope, audit, CLOCK, hook);
                write.create(DecompositionDraftStore.FILE_NAME, DecompositionDraftCodec.write(pending));
                assertThrows(IllegalStateException.class, write::commit, "the write stops after the journal");
            }
            assertTrue(Files.exists(scope.journalFile()), "the pending journal remains after the stop");
        }
    }

    @Nested
    @DisplayName("A plan that ended without landing")
    class EndedWithoutLanding {

        @Test
        @DisplayName("holds its dependants prerequisite_ended, leaves other rows alone and its record pending")
        void dependantsAreHeld() {
            stage(planA, Status.ABANDONED, List.of(), FILE_A);
            stage(planB, Status.STAGED, List.of(planA), FILE_B);
            stage(planC, Status.STAGED, List.of(planB), FILE_C);
            var independent = "independent-" + suffix;
            var untouched = stage(independent, Status.STAGED, List.of(), FILE_D);
            var done = "done-" + suffix;
            var terminal = stage(done, Status.MERGED, List.of(planA), FILE_E);
            var inbox = new EpicInbox(ledgerDirectory, epicLock, locks);
            var message = inbox.appendMessage(audit, AT, new MessageEvent.Sender(MessageEvent.Scope.PLAN, planA),
                    MessageEvent.Kind.BLOCKER_REPORT, "the plan ended without landing", null, null);

            var held = reaction().endedWithoutLanding(planA, EpicLinkage.State.ORCHESTRATED, AT);

            assertAll("the rows after the end without landing",
                    () -> assertEquals(List.of(planB, planC), held, "direct and transitive dependants are held"),
                    () -> assertEquals(new EpicQueueRow.Held(EpicEndedPlanReaction.PREREQUISITE_ENDED, AT),
                            committed(planB).held(), "the dependant is held with the reason"),
                    () -> assertEquals(new EpicQueueRow.Held(EpicEndedPlanReaction.PREREQUISITE_ENDED, AT),
                            committed(planC).held(), "the transitive dependant is held"),
                    () -> assertEquals(untouched, committed(independent), "an independent row is untouched"),
                    () -> assertEquals(terminal, committed(done), "a terminal dependant is untouched"),
                    () -> assertEquals(MessageLog.MessageState.PENDING,
                            inbox.fold().message(message.messageId()).orElseThrow().state(),
                            "the inbox record stays pending"));
        }

        @Test
        @DisplayName("keeps the hold a dependant already has, and a repeated call holds nothing more")
        void existingHoldIsKept() {
            stage(planA, Status.CANCELLED, List.of(), FILE_A);
            var operatorHold = new EpicQueueRow.Held("operator", AT.minusSeconds(60));
            var heldRow = stage(planB, Status.STAGED, List.of(planA), FILE_B);
            queue.replace(heldRow.withHeld(operatorHold, AT.minusSeconds(60)));
            stage(planC, Status.STAGED, List.of(planA), FILE_C);

            var first = reaction().endedWithoutLanding(planA, EpicLinkage.State.ORCHESTRATED, AT);
            var second = reaction().endedWithoutLanding(planA, EpicLinkage.State.ORCHESTRATED, AT.plusSeconds(5));

            assertAll("the holds after two calls",
                    () -> assertEquals(List.of(planC), first, "only the unheld dependant is held"),
                    () -> assertEquals(operatorHold, committed(planB).held(), "the earlier hold is kept"),
                    () -> assertEquals(List.of(), second, "the repeat holds nothing more"));
        }

        @ParameterizedTest
        @EnumSource(value = Status.class, names = {"MERGED", "COMPLETED"})
        @DisplayName("and whose row has shipped since holds nothing when the reaction comes late")
        void lateReactionHoldsNothing(Status shipped) {
            stage(planA, shipped, List.of(), FILE_A);
            var dependant = stage(planB, Status.STAGED, List.of(planA), FILE_B);

            var held = reaction().endedWithoutLanding(planA, EpicLinkage.State.ORCHESTRATED, AT);

            assertAll("the late reaction",
                    () -> assertEquals(List.of(), held, "no row is named held"),
                    () -> assertEquals(dependant, committed(planB), "the dependant is unchanged"));
        }

        @Test
        @DisplayName("and was the follow-up of a running source holds neither the source nor who waits for the source")
        void runningSourceIsNotHeld() {
            stage(planA, Status.CANCELLED, List.of(), FILE_A);
            var source = stage(planB, Status.RUNNING, List.of(planA), FILE_B);
            var behind = stage(planC, Status.STAGED, List.of(planB), FILE_C);
            var reaction = reaction();

            var held = reaction.endedWithoutLanding(planA, EpicLinkage.State.ORCHESTRATED, AT);

            assertAll("the end of a prerequisite follow-up",
                    () -> assertEquals(List.of(), held, "no row is named held"),
                    () -> assertEquals(source, committed(planB), "the running source is unchanged"),
                    () -> assertEquals(behind, committed(planC), "the row behind the source is unchanged"),
                    () -> assertEquals(List.of(), reaction.endsOwedAReaction(), "no reaction is owed for it"));
        }

        @ParameterizedTest
        @EnumSource(value = EpicLinkage.State.class, names = "ORCHESTRATED", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("and is not orchestrated holds no row")
        void notOrchestratedHoldsNothing(EpicLinkage.State linkage) {
            stage(planA, Status.ABANDONED, List.of(), FILE_A);
            var dependant = stage(planB, Status.STAGED, List.of(planA), FILE_B);

            var held = reaction().endedWithoutLanding(planA, linkage, AT);

            assertAll("the epic of a plan outside it",
                    () -> assertEquals(List.of(), held, "no row is named held"),
                    () -> assertEquals(dependant, committed(planB), "the dependant is unchanged"));
        }
    }

    @Nested
    @DisplayName("The follow-up of a re-plan")
    class FollowUps {

        private FollowUpRecord followUp(FollowUpRecord.Kind kind) {
            return FollowUpRecord.builder().followUpId("FU-1").replanId("RP-1").kind(kind)
                    .title("The follow-up of the plan").scope("what the re-plan moved out of the plan")
                    .deliverables(List.of(new FollowUpRecord.MovedDeliverable("D2", "The moved deliverable")))
                    .splitRef(kind == FollowUpRecord.Kind.SPLIT ? "refs/plan-marshall/split/" + planA + "/FU-1" : null)
                    .recordedAt(AT).build();
        }

        private FollowUpStaging.FollowUpStagingBuilder staging(FollowUpRecord.Kind kind, String path) {
            return FollowUpStaging.builder().linkage(EpicLinkage.State.ORCHESTRATED).sourcePlanId(planA)
                    .followUp(followUp(kind)).planId("follow-" + suffix)
                    .declaredSurface(new DeclaredSurface(List.of(path), List.of())).sectionText(SECTION)
                    .doneWhen(DONE_WHEN).view(view).at(AT);
        }

        @ParameterizedTest
        @EnumSource(FollowUpRecord.Kind.class)
        @DisplayName("of each kind is staged as one row with follow_up and the next position")
        void stagedAsOneRow(FollowUpRecord.Kind kind) {
            stage(planA, Status.RUNNING, List.of(), FILE_A);
            stage(planB, Status.STAGED, List.of(), FILE_B);
            var request = staging(kind, FILE_D).build();

            var result = reaction().stageFollowUp(request);

            var staged = assertInstanceOf(Staged.class, result, "the follow-up is staged").row();
            var expectedPrerequisites = kind == FollowUpRecord.Kind.PREREQUISITE ? List.<String>of() : List.of(planA);
            assertAll("the staged follow-up row",
                    () -> assertEquals(3, queue.list().rows().size(), "the follow-up is one more row"),
                    () -> assertEquals(staged, committed(request.planId()), "the answered row is the stored row"),
                    () -> assertEquals(2, staged.position(), "the row takes the next position"),
                    () -> assertEquals(Status.STAGED, staged.status(), "the follow-up row is staged"),
                    () -> assertEquals(planA, staged.followUp().sourcePlanId(), "follow_up names the source plan"),
                    () -> assertEquals("FU-1", staged.followUp().followUpId(), "follow_up names the record"),
                    () -> assertEquals(kind.name(), staged.followUp().kind().name(), "follow_up keeps the kind"),
                    () -> assertEquals(request.followUp().splitRef(), staged.followUp().splitRef(),
                            "follow_up keeps the split ref"),
                    () -> assertEquals(expectedPrerequisites, staged.prerequisites(),
                            "the ordering follows the kind"),
                    () -> assertEquals(SECTION, EpicSpec.read(ledgerDirectory.resolve("spec.md"))
                            .get(request.planId()), "the section is staged with the row"));
        }

        @Test
        @DisplayName("is staged once: a repeated call answers the row and writes nothing")
        void repeatedStagingWritesNothing() {
            stage(planA, Status.RUNNING, List.of(), FILE_A);
            var request = staging(FollowUpRecord.Kind.DEFERRED, FILE_D).build();
            var first = assertInstanceOf(Staged.class, reaction().stageFollowUp(request),
                    "the follow-up row is staged");

            var second = assertInstanceOf(Staged.class, reaction().stageFollowUp(request), "the repeat is answered");

            assertAll("the repeated staging",
                    () -> assertFalse(first.alreadyStaged(), "the first call wrote the row"),
                    () -> assertTrue(second.alreadyStaged(), "the repeat found the row"),
                    () -> assertEquals(first.row(), second.row(), "the answered row is the same"),
                    () -> assertEquals(2, queue.list().rows().size(), "no second row is written"));
        }

        @Test
        @DisplayName("that overlaps an unordered live row is refused surface_overlap and stays a proposal")
        void overlappingFollowUpStaysAProposal() {
            stage(planA, Status.RUNNING, List.of(), FILE_A);
            stage(planB, Status.STAGED, List.of(), FILE_B);
            var request = staging(FollowUpRecord.Kind.PREREQUISITE, FILE_B).build();

            var result = reaction().stageFollowUp(request);

            assertAll("the refused follow-up",
                    () -> assertEquals(new Proposal(EpicStagingCheck.SURFACE_OVERLAP, List.of(planB),
                            Set.of(FILE_B)), result, "the refusal names the plan and the path"),
                    () -> assertTrue(queue.read(request.planId()).isEmpty(), "no queue row is written"),
                    () -> assertNull(EpicSpec.read(ledgerDirectory.resolve("spec.md")).get(request.planId()),
                            "no section is written"));
        }

        @Test
        @DisplayName("of the kind prerequisite on its source's surface is staged, and its source gains it")
        void prerequisiteFollowUpIsOrderedBeforeItsSource() {
            stage(planA, Status.RUNNING, List.of(), FILE_A);
            var request = staging(FollowUpRecord.Kind.PREREQUISITE, FILE_A).build();

            var result = reaction().stageFollowUp(request);

            var row = assertInstanceOf(Staged.class, result, "the ordered follow-up is staged").row();
            assertAll("the follow-up its source waits for",
                    () -> assertEquals(List.of(), row.prerequisites(), "the new row waits for nothing"),
                    () -> assertEquals(List.of(request.planId()), committed(planA).prerequisites(),
                            "the source's row names the follow-up"),
                    () -> assertEquals(Status.RUNNING, committed(planA).status(), "the source keeps running"));
        }

        @Test
        @DisplayName("of the kind prerequisite whose edge an interrupted staging left out gets it by the repeated call")
        void interruptedEdgeIsCompleted() {
            var source = stage(planA, Status.RUNNING, List.of(), FILE_A);
            var request = staging(FollowUpRecord.Kind.PREREQUISITE, FILE_D).build();
            reaction().stageFollowUp(request);
            queue.replace(source);

            var repeated = reaction().stageFollowUp(request);
            var afterRepeat = committed(planA);
            reaction().stageFollowUp(request);

            assertAll("the staging after a stop between its writes",
                    () -> assertTrue(assertInstanceOf(Staged.class, repeated, "the repeat is answered")
                            .alreadyStaged(), "the repeat finds the row"),
                    () -> assertEquals(2, queue.list().rows().size(), "the follow-up is one row"),
                    () -> assertEquals(List.of(request.planId()), afterRepeat.prerequisites(), "it is one edge after the repeat"),
                    () -> assertEquals(afterRepeat, committed(planA), "a third call writes nothing"));
        }

        @Test
        @DisplayName("of the kind prerequisite that relies on its source by now gets no edge: prerequisite_cycle")
        void interruptedEdgeClosesNoCycle() {
            var source = stage(planA, Status.RUNNING, List.of(), FILE_A);
            var request = staging(FollowUpRecord.Kind.PREREQUISITE, FILE_D).build();
            reaction().stageFollowUp(request);
            queue.replace(source);
            queue.update(request.planId(), row -> row.withStaging(List.of(planA), row.declaredSurface(), AT));

            var repeated = reaction().stageFollowUp(request);

            assertAll("the repeated staging after a re-cut",
                    () -> assertEquals(new Proposal("prerequisite_cycle", List.of(planA, request.planId()), Set.of()),
                            repeated, "the refusal names both plans"),
                    () -> assertEquals(source, committed(planA), "the source's row is unchanged"));
        }

        @Test
        @DisplayName("whose section an interrupted staging wrote without its row is completed by the repeated call")
        void sectionOfAnInterruptedStagingIsCompleted() {
            stage(planA, Status.RUNNING, List.of(), FILE_A);
            var request = staging(FollowUpRecord.Kind.DEFERRED, FILE_D).build();
            EpicSpec.writeSection(ledgerDirectory.resolve("spec.md"), request.planId(), request.sectionText());

            var result = reaction().stageFollowUp(request);

            assertFalse(assertInstanceOf(Staged.class, result, "the repeated staging writes the row")
                    .alreadyStaged(), "the row is created by this call");
        }

        @Test
        @DisplayName("whose anchor a section of the specification already has stays a proposal, section_in_use")
        void sectionInUseStaysAProposal() {
            stage(planA, Status.RUNNING, List.of(), FILE_A);
            var request = staging(FollowUpRecord.Kind.DEFERRED, FILE_D).planId(planC)
                    .sectionText(SECTION + "\n- OBSERVED: a second claim of the follow-up").build();

            var result = reaction().stageFollowUp(request);

            assertAll("the follow-up whose section exists",
                    () -> assertEquals(new Proposal(EpicEndedPlanReaction.SECTION_IN_USE, List.of(planC), Set.of()),
                            result, "the refusal names the plan id"),
                    () -> assertEquals(SECTION, EpicSpec.read(ledgerDirectory.resolve("spec.md")).get(planC),
                            "the existing section is not overwritten"));
        }

        @Test
        @DisplayName("without a derivable surface, a known source, a free id or a readable section stays a proposal")
        void uncheckableFollowUpStaysAProposal() {
            stage(planA, Status.RUNNING, List.of(), FILE_A);
            stage(planB, Status.STAGED, List.of(), FILE_B);
            var kind = FollowUpRecord.Kind.DEFERRED;
            var longId = "follow-" + "x".repeat(EpicQueueRow.ORDINAL_MAX_LENGTH);

            var noSurface = reaction().stageFollowUp(staging(kind, FILE_D).declaredSurface(null).build());
            var unknownSource = reaction().stageFollowUp(staging(kind, FILE_D).sourcePlanId(planC).build());
            var idInUse = reaction().stageFollowUp(staging(kind, FILE_D).planId(planB).build());
            var unreadable = reaction().stageFollowUp(staging(kind, FILE_D).sectionText(UNREADABLE_SECTION).build());
            var tooLong = reaction().stageFollowUp(staging(kind, FILE_D).planId(longId).build());

            assertAll("the follow-ups that fail a check",
                    () -> assertEquals(EpicEndedPlanReaction.SURFACE_MISSING,
                            assertInstanceOf(Proposal.class, noSurface, "no surface is a proposal").refusal(),
                            "a missing surface is named"),
                    () -> assertEquals(EpicEndedPlanReaction.SOURCE_ROW_UNKNOWN,
                            assertInstanceOf(Proposal.class, unknownSource, "no source is a proposal").refusal(),
                            "an unknown source row is named"),
                    () -> assertEquals(EpicEndedPlanReaction.PLAN_ID_IN_USE,
                            assertInstanceOf(Proposal.class, idInUse, "a used id is a proposal").refusal(),
                            "a plan id in use is named"),
                    () -> assertEquals(EpicEndedPlanReaction.CLAIM_SECTION_UNREADABLE,
                            assertInstanceOf(Proposal.class, unreadable, "bad claims are a proposal").refusal(),
                            "an unreadable claim section is named"),
                    () -> assertEquals(EpicEndedPlanReaction.ORDINAL_TOO_LONG,
                            assertInstanceOf(Proposal.class, tooLong, "a long id is a proposal").refusal(),
                            "an over-long ordinal is named"),
                    () -> assertEquals(2, queue.list().rows().size(), "no queue row is written"));
        }

        @Test
        @DisplayName("of a detached plan writes nothing with orchestrated control")
        void detachedWritesNothing() {
            stage(planA, Status.RUNNING, List.of(), FILE_A);
            var detached = staging(FollowUpRecord.Kind.SPLIT, FILE_D).linkage(EpicLinkage.State.DETACHED).build();
            var orchestrated = staging(FollowUpRecord.Kind.SPLIT, FILE_D).build();

            var result = reaction().stageFollowUp(detached);
            var rowsAfterDetached = queue.list().rows().size();
            var control = reaction().stageFollowUp(orchestrated);

            assertAll("the detached follow-up and its control",
                    () -> assertEquals(new NotOrchestrated(EpicLinkage.State.DETACHED), result,
                            "the detached answer names the linkage"),
                    () -> assertEquals(1, rowsAfterDetached, "the detached follow-up wrote no row"),
                    () -> assertInstanceOf(Staged.class, control, "the orchestrated control is staged"));
        }
    }

    @Nested
    @DisplayName("The predicates of next work")
    class Predicates {

        private Outcome select(Map<String, EpicLaunchability.LandingState> states, MessageLog.Fold fold) {
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var next = new EpicNextWork(projectId, epicId, sink,
                    EpicEndedPlanReaction.predicates(() -> states, () -> fold));
            var header = new EpicHeaderStore(ledgerDirectory, epicLock, locks).read().orElseThrow();
            var request = EpicNextWork.RunRequest.builder().header(header)
                    .settings(new EpicSettings(header.parallelizationScope(), header.autoStart(),
                            header.overlapMaxFiles()))
                    .rows(List.of()).duplicatePositions(List.of())
                    .launchFacts(new EpicLaunchability.Facts(states, Map.of(), Set.of(), Set.of()))
                    .declaredSurfaces(Map.of()).footprints(Map.of()).at(AT).channel("test").build();
            return next.run(request).outcome();
        }

        private MessageLog.Fold foldWith(boolean pendingMessage) {
            var inbox = new EpicInbox(ledgerDirectory, epicLock, locks);
            if (pendingMessage) {
                inbox.appendMessage(audit, AT, new MessageEvent.Sender(MessageEvent.Scope.PLAN, planA),
                        MessageEvent.Kind.BLOCKER_REPORT, "a message for the epic", null, null);
            }
            return inbox.fold();
        }

        @Test
        @DisplayName("select landing_unanalyzed, rows_impacted and message_pending in their place")
        void selectInPlace() {
            var unanalysed = Map.of(planA, new EpicLaunchability.LandingState(true, false, false));
            var unapplied = Map.of(planA, new EpicLaunchability.LandingState(true, true, false));
            var settled = Map.of(planA, new EpicLaunchability.LandingState(true, true, true));
            var pending = foldWith(true);

            assertAll("the outcomes in their closed order",
                    () -> assertEquals(Outcome.ROWS_IMPACTED, select(unapplied, pending),
                            "rows_impacted is selected first"),
                    () -> assertEquals(Outcome.MESSAGE_PENDING, select(unanalysed, pending),
                            "message_pending precedes the landing"),
                    () -> assertEquals(Outcome.MESSAGE_PENDING, select(settled, pending),
                            "a pending message selects its outcome"));
        }

        @Test
        @DisplayName("select landing_unanalyzed for a recorded landing without analysis and no pending message")
        void landingUnanalyzedIsSelected() {
            var unanalysed = Map.of(planA, new EpicLaunchability.LandingState(true, false, false));

            assertEquals(Outcome.LANDING_UNANALYZED, select(unanalysed, foldWith(false)),
                    "landing_unanalyzed is selected");
        }

        @Test
        @DisplayName("select none of the three without their fact")
        void notSelectedWithoutTheFact() {
            var settled = Map.of(planA, new EpicLaunchability.LandingState(true, true, true),
                    planB, new EpicLaunchability.LandingState(false, false, false));

            assertEquals(Outcome.IDLE, select(settled, foldWith(false)), "no fact selects none of the three");
        }
    }
}
