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
import static org.easymock.EasyMock.expectLastCall;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.store.DecompositionDraft;
import de.planmarshall.core.store.DecompositionDraft.Row;
import de.planmarshall.core.store.DecompositionDraft.Run;
import de.planmarshall.core.store.DecompositionDraftStore;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.Lifecycle;
import de.planmarshall.core.store.EpicHeader.Workstream;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicIntent;
import de.planmarshall.core.store.EpicIntent.SourceClaim;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueRow.DeclaredSurface;
import de.planmarshall.core.store.EpicQueueRow.Status;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.EpicSpec;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.workflow.epic.RecutEvaluation.Applied;
import de.planmarshall.workflow.epic.RecutEvaluation.Review;
import de.planmarshall.workflow.epic.RecutEvaluation.RowWriteCrash;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * {@link RecutEvaluation} applies a re-cut that only re-orders staged rows or amends their declared surface or
 * prerequisites once the staging and cycle checks pass, reports {@code epic.recut_applied} once after the applying
 * writes, and routes anything that adds, drops or re-scopes a plan to the review without a report. The applied re-order
 * is crash-resumable row by row.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds its value under test in the assertion, by design
@DisplayName("Recut evaluation")
class RecutEvaluationTest {

    private static final Instant AT = Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
    private static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);
    private static final String FILE_A = "pm-core/src/main/java/de/planmarshall/core/store/EpicIntent.java";
    private static final String FILE_B = "pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicAct.java";
    private static final String FILE_C = "pm-core/src/main/java/de/planmarshall/core/store/EpicHeader.java";
    private static final String FILE_D = "pm-core/src/main/java/de/planmarshall/core/store/EpicSpec.java";
    private static final String PARSED = "### Claim Labels\n\n- OBSERVED: the claim is stated";
    private static final String RESCOPED = "### Claim Labels\n\n- OBSERVED: the claim is rescoped";
    private static final String DESTINATION = Generators.letterStrings(20, 60).next();
    private static final String NON_GOAL = Generators.letterStrings(5, 30).next();
    private static final List<String> DONE_WHEN = List.of(Generators.letterStrings(10, 40).next(),
            Generators.letterStrings(10, 40).next(), Generators.letterStrings(10, 40).next());
    private static final String SOURCE_CLAIM_TEXT = Generators.letterStrings(10, 50).next();
    private static final String ROW_DONE_WHEN = Generators.letterStrings(10, 50).next();
    private static final String WORKSTREAM_TITLE = Generators.letterStrings(5, 30).next();

    @TempDir
    Path base;

    private String suffix;
    private String projectId;
    private String epicId;
    private Path ledgerDirectory;
    private JournalScope scope;
    private LockKey epicLock;
    private LockManager locks;
    private AuditSink auditSink;
    private EpicQueueStore queue;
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
        expect(locks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
        replay(locks);
        auditSink = createNiceMock(AuditSink.class);
        replay(auditSink);
        queue = new EpicQueueStore(ledgerDirectory, epicLock, locks);
        drafts = new DecompositionDraftStore(scope, locks, auditSink, CLOCK);
        view = new WorkspaceView(Set.of(FILE_A, FILE_B, FILE_C, FILE_D),
                Map.of("pm-core", "pm-core", "pm-workflow", "pm-workflow"), Set.of(".marshall/local"));
        planA = "plan-a-" + suffix;
        planB = "plan-b-" + suffix;
        planC = "plan-c-" + suffix;
        var sections = new LinkedHashMap<String, String>();
        sections.put(planA, PARSED);
        sections.put(planB, PARSED);
        sections.put(planC, PARSED);
        EpicSpec.write(ledgerDirectory.resolve("spec.md"), sections);
        queue.create(position -> committedRow(planA, position, List.of(), FILE_A));
        queue.create(position -> committedRow(planB, position, List.of(), FILE_B));
        queue.create(position -> committedRow(planC, position, List.of(), FILE_C));
        var header = EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION).epicId(epicId).title("Epic " + epicId).createdAt(AT)
                .sources(List.of()).intent(intent()).workstreams(List.of(
                new Workstream("ws-one", WORKSTREAM_TITLE, 1)))
                .parallelizationScope(4).autoStart(true).overlapMaxFiles(0).lifecycle(Lifecycle.ACTIVE)
                .terminalReason(null).archivedAt(null).completionReview(null).build();
        new EpicHeaderStore(ledgerDirectory, epicLock, locks).create(header);
    }

    private static EpicIntent intent() {
        return new EpicIntent(DESTINATION, DONE_WHEN, List.of(NON_GOAL), List.of(),
                List.of(new SourceClaim(SOURCE_CLAIM_TEXT, NON_GOAL, null)));
    }

    private EpicQueueRow committedRow(String planId, int position, List<String> prerequisites, String path) {
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION).planId(planId).ordinal("PLAN-" + planId)
                .position(position).workstreamId("ws-one").status(Status.STAGED).prerequisites(prerequisites)
                .declaredSurface(new DeclaredSurface(List.of(path), List.of())).specSection(planId)
                .doneWhen(ROW_DONE_WHEN).stagedAt(AT).updatedAt(AT).build();
    }

    private Row row(EpicQueueRow committedRow) {
        return Row.builder().planId(committedRow.planId()).replaces(committedRow.planId())
                .workstreamId(committedRow.workstreamId()).prerequisites(committedRow.prerequisites())
                .declaredSurface(committedRow.declaredSurface()).specSection(committedRow.specSection())
                .doneWhen(committedRow.doneWhen()).editedByOperator(false).build();
    }

    private EpicQueueRow committed(String planId) {
        return queue.read(planId).orElseThrow();
    }

    private DecompositionDraft proposal(List<Row> rows, Map<String, String> sections, List<String> dropped) {
        return DecompositionDraft.builder()
                .formatVersion(DecompositionDraft.FORMAT_VERSION).run(Run.RECUT).instruction(null)
                .intent(null).rows(rows).sections(sections).workstreams(List.of()).dropped(dropped)
                .operatorDropped(List.of()).updatedAt(AT).build();
    }

    private ReportSink reportOnce() {
        ReportSink reports = createMock(ReportSink.class);
        expect(reports.report(eq(ReportKind.EPIC_RECUT_APPLIED), eq(ReportFrom.epic(projectId, epicId)),
                anyObject(Map.class), anyObject(Map.class), anyObject())).andReturn(null);
        expectLastCall().once();
        replay(reports);
        return reports;
    }

    private ReportSink reportNone() {
        ReportSink reports = createMock(ReportSink.class);
        replay(reports);
        return reports;
    }

    private RecutEvaluation evaluation(ReportSink reports) {
        return new RecutEvaluation(ledgerDirectory, scope, locks, reports, projectId, CLOCK);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("a recut that only re-orders staged rows is applied without the review and reported once")
    void reorderApplied(boolean automatic) {
        if (!automatic) {
            new EpicHeaderStore(ledgerDirectory, epicLock, locks)
                    .update(header -> header.withSettings(header.parallelizationScope(), false,
                            header.overlapMaxFiles()));
        }
        var reports = reportOnce();
        var proposal = proposal(List.of(row(committed(planB)), row(committed(planA)), row(committed(planC))),
                Map.of(), List.of());

        var outcome = evaluation(reports).evaluate(proposal, view);

        assertInstanceOf(Applied.class, outcome, "the reorder is applied");
        assertAll("the applied reorder",
                () -> assertEquals(0, committed(planB).position(), "the first row takes position zero"),
                () -> assertEquals(1, committed(planA).position(), "the second row takes position one"),
                () -> assertEquals(2, committed(planC).position(), "the third row keeps position two"),
                () -> assertTrue(queue.list().duplicatePositions().isEmpty(), "no duplicate positions remain"));
        verify(reports);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("a recut that only amends a surface or prerequisites is applied and reported once")
    void amendApplied(boolean automatic) {
        if (!automatic) {
            new EpicHeaderStore(ledgerDirectory, epicLock, locks)
                    .update(header -> header.withSettings(header.parallelizationScope(), false,
                            header.overlapMaxFiles()));
        }
        var reports = reportOnce();
        var amended = Row.builder().planId(planA).replaces(planA).workstreamId("ws-one")
                .prerequisites(List.of(planB)).declaredSurface(new DeclaredSurface(List.of(FILE_D), List.of()))
                .specSection(planA).doneWhen(committed(planA).doneWhen()).editedByOperator(false).build();
        var proposal = proposal(List.of(amended), Map.of(), List.of());

        var outcome = evaluation(reports).evaluate(proposal, view);

        assertInstanceOf(Applied.class, outcome, "the amendment is applied");
        assertAll("the applied amendment",
                () -> assertEquals(List.of(planB), committed(planA).prerequisites(),
                        "the prerequisites are amended"),
                () -> assertEquals(List.of(FILE_D), committed(planA).declaredSurface().paths(),
                        "the surface is amended"));
        verify(reports);
    }

    @Test
    @DisplayName("a recut that takes away the edge to an ended plan lifts the hold prerequisite_ended with it")
    void amendmentLiftsTheHold() {
        var ended = "ended-" + suffix;
        queue.create(position -> committedRow(ended, position, List.of(), FILE_D).withStatus(Status.CANCELLED, AT));
        var held = new EpicQueueRow.Held(EpicEndedPlanReaction.PREREQUISITE_ENDED, AT);
        queue.replace(committed(planA).withStaging(List.of(ended), committed(planA).declaredSurface(), AT)
                .withHeld(held, AT));
        queue.replace(committed(planB).withStaging(List.of(ended), committed(planB).declaredSurface(), AT)
                .withHeld(held, AT));
        var amended = Row.builder().planId(planA).replaces(planA).workstreamId("ws-one").prerequisites(List.of())
                .declaredSurface(committed(planA).declaredSurface()).specSection(planA)
                .doneWhen(committed(planA).doneWhen()).editedByOperator(false).build();

        var outcome = evaluation(reportOnce()).evaluate(proposal(List.of(amended), Map.of(), List.of()), view);

        assertInstanceOf(Applied.class, outcome, "the amendment is applied");
        assertAll("the rows held for the cancelled plan",
                () -> assertNull(committed(planA).held(), "the hold ends with its reason"),
                () -> assertEquals(held, committed(planB).held(), "a row that keeps the edge stays held"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("a recut that adds, drops or re-scopes waits for the review and reports none")
    void addDropRescopeWaitForReview(boolean automatic) {
        var header = new EpicHeaderStore(ledgerDirectory, epicLock, locks).read().orElseThrow();
        new EpicHeaderStore(ledgerDirectory, epicLock, locks)
                .update(current -> current.withSettings(current.parallelizationScope(), automatic,
                        current.overlapMaxFiles()));
        var added = Row.builder().planId("plan-new-" + suffix).replaces(null).workstreamId("ws-one")
                .prerequisites(List.of()).declaredSurface(new DeclaredSurface(List.of(FILE_D), List.of()))
                .specSection("plan-new-" + suffix).doneWhen(Generators.letterStrings(10, 50).next())
                .editedByOperator(false).build();
        var adds = proposal(List.of(added), Map.of("plan-new-" + suffix, PARSED), List.of());
        var drops = proposal(List.of(), Map.of(), List.of(planA));
        var rescoped = proposal(List.of(row(committed(planA))), Map.of(planA, RESCOPED), List.of());
        var withIntent = DecompositionDraft.builder().formatVersion(DecompositionDraft.FORMAT_VERSION)
                .run(Run.RECUT).instruction(null).intent(intent()).rows(List.of(row(committed(planA))))
                .sections(Map.of()).workstreams(List.of()).dropped(List.of()).operatorDropped(List.of())
                .updatedAt(AT).build();
        var withWorkstream = DecompositionDraft.builder().formatVersion(DecompositionDraft.FORMAT_VERSION)
                .run(Run.RECUT).instruction(null).intent(null).rows(List.of(row(committed(planA))))
                .sections(Map.of()).workstreams(List.of(
                new Workstream("ws-new", Generators.letterStrings(5, 30).next(), 2)))
                .dropped(List.of()).operatorDropped(List.of()).updatedAt(AT).build();

        var reports = reportNone();
        var evaluation = evaluation(reports);
        assertAll("the review outcomes",
                () -> assertInstanceOf(Review.class, evaluation.evaluate(adds, view),
                        "adding a plan waits for the review"),
                () -> assertInstanceOf(Review.class, evaluation.evaluate(drops, view),
                        "dropping a plan waits for the review"),
                () -> assertInstanceOf(Review.class, evaluation.evaluate(rescoped, view),
                        "re-scoping a plan waits for the review"),
                () -> assertInstanceOf(Review.class, evaluation.evaluate(withIntent, view),
                        "changing the intent waits for the review"),
                () -> assertInstanceOf(Review.class, evaluation.evaluate(withWorkstream, view),
                        "adding a workstream waits for the review"),
                () -> assertEquals(FILE_A, committed(planA).declaredSurface().paths().getFirst(),
                        "the ledger is untouched by the review outcomes"));
        verify(reports);
        assertEquals(header.parallelizationScope(), new EpicHeaderStore(ledgerDirectory, epicLock, locks)
                .read().orElseThrow().parallelizationScope(), "the settings are untouched");
    }

    @Test
    @DisplayName("a changed section for a row not in the rows routes to the review with no report")
    void sectionRescopeWithoutRowWaitsForReview() {
        var reports = reportNone();
        var proposal = proposal(List.of(row(committed(planA))), Map.of(planC, RESCOPED), List.of());

        var outcome = evaluation(reports).evaluate(proposal, view);

        assertAll("the section rescope outcome",
                () -> assertInstanceOf(Review.class, outcome, "a changed section routes to review"),
                () -> assertEquals(PARSED, EpicSpec.read(ledgerDirectory.resolve("spec.md")).get(planC),
                        "the section is left untouched"));
        verify(reports);
    }

    @Test
    @DisplayName("an interrupted reorder leaves duplicate positions readable and resumes to the agreed order")
    void reorderCrashResume() {
        var reports = reportOnce();
        var proposal = proposal(List.of(row(committed(planB)), row(committed(planA)), row(committed(planC))),
                Map.of(), List.of());
        var crashing = new RecutEvaluation(ledgerDirectory, scope, locks, reports, projectId,
                CLOCK, (index, planId) -> {
                    if (index == 0) {
                        throw new RowWriteCrash(index, planId);
                    }
                });

        assertThrows(RowWriteCrash.class, () -> crashing.evaluate(proposal, view), "the reorder crashes midway");

        var afterCrash = queue.list();
        assertAll("the crash window",
                () -> assertEquals(3, afterCrash.rows().size(), "the rows stay readable during the crash window"),
                () -> assertFalse(afterCrash.duplicatePositions().isEmpty(), "the shared position is reported"),
                () -> assertEquals(0, committed(planB).position(), "the first row was rewritten before the crash"));

        var resumed = evaluation(reports).evaluate(proposal, view);

        assertInstanceOf(Applied.class, resumed, "the resumed reorder completes");
        assertAll("the resumed order",
                () -> assertTrue(queue.list().duplicatePositions().isEmpty(), "no duplicate position remains"),
                () -> assertEquals(0, committed(planB).position(), "planB takes the first position"),
                () -> assertEquals(1, committed(planA).position(), "planA takes the second position"),
                () -> assertEquals(2, committed(planC).position(), "planC takes the third position"));
        verify(reports);
    }

    @Test
    @DisplayName("a lexical-tie crash duplicate position is repaired on resume")
    void reorderCrashDuplicatePositionRepairedOnResume() {
        queue.replace(committed(planB).withPosition(0, AT));
        queue.replace(committed(planA).withPosition(1, AT));
        var reports = reportOnce();
        var proposal = proposal(List.of(row(committed(planA)), row(committed(planB))), Map.of(), List.of());
        var crashing = new RecutEvaluation(ledgerDirectory, scope, locks, reports, projectId, CLOCK,
                (index, planId) -> {
                    if (index == 0) {
                        throw new RowWriteCrash(index, planId);
                    }
                });

        assertThrows(RowWriteCrash.class, () -> crashing.evaluate(proposal, view), "the reorder crashes midway");

        assertFalse(queue.list().duplicatePositions().isEmpty(), "the crash leaves a duplicate position");

        var resumed = evaluation(reports).evaluate(proposal, view);

        assertInstanceOf(Applied.class, resumed, "the resumed reorder repairs the position");
        assertAll("the repaired order",
                () -> assertTrue(queue.list().duplicatePositions().isEmpty(), "no duplicate position remains"),
                () -> assertEquals(0, committed(planA).position(), "planA takes the first position"),
                () -> assertEquals(1, committed(planB).position(), "planB takes the second position"));
        verify(reports);
    }

    @Test
    @DisplayName("a recut whose amended surface overlaps another row is refused and reports none")
    void recutCheckRefusal() {
        var reports = reportNone();
        var amended = Row.builder().planId(planA).replaces(planA).workstreamId("ws-one")
                .prerequisites(List.of()).declaredSurface(new DeclaredSurface(List.of(FILE_B), List.of()))
                .specSection(planA).doneWhen(committed(planA).doneWhen()).editedByOperator(false).build();
        var proposal = proposal(List.of(amended), Map.of(), List.of());

        var outcome = evaluation(reports).evaluate(proposal, view);

        assertAll("the recut refusal",
                () -> assertInstanceOf(RecutEvaluation.Refused.class, outcome, "the overlap refuses the recut"),
                () -> assertEquals(List.of(FILE_A), committed(planA).declaredSurface().paths(),
                        "the surface is left as it was"));
        verify(reports);
    }

    @Test
    @DisplayName("an already applied proposal evaluated again changes nothing and is reported once")
    void appliedProposalIsReportedOnce() {
        var reports = reportOnce();
        var proposal = proposal(List.of(row(committed(planB)), row(committed(planA)), row(committed(planC))),
                Map.of(), List.of());
        var evaluation = evaluation(reports);
        evaluation.evaluate(proposal, view);
        var positions = List.of(committed(planA).position(), committed(planB).position(),
                committed(planC).position());

        var again = evaluation.evaluate(proposal, view);

        assertAll("the second evaluation of the applied proposal",
                () -> assertEquals(new Applied(0, 0), again, "the second evaluation applies nothing"),
                () -> assertEquals(positions, List.of(committed(planA).position(), committed(planB).position(),
                        committed(planC).position()), "the positions stay as applied"));
        verify(reports);
    }

    @Test
    @DisplayName("a crash behind the last write does not report the proposal a second time")
    void crashAfterReportIsNotReportedAgain() {
        var reports = reportOnce();
        var proposal = proposal(List.of(row(committed(planB)), row(committed(planA)), row(committed(planC))),
                Map.of(), List.of());
        var crashed = new RecutEvaluation(ledgerDirectory, scope, locks, reports, projectId, CLOCK,
                (index, planId) -> {
                    if (index == 1) {
                        throw new RowWriteCrash(index, planId);
                    }
                });
        assertThrows(RowWriteCrash.class, () -> crashed.evaluate(proposal, view),
                "the first evaluation crashes behind its last write");

        var resumed = evaluation(reports).evaluate(proposal, view);

        assertEquals(new Applied(0, 0), resumed, "the resumed evaluation applies nothing");
        verify(reports);
    }

    @Test
    @DisplayName("a crash between the report and the last write reports again on resume: at least once")
    void crashBeforeTheLastWriteReportsAgain() {
        ReportSink reports = createMock(ReportSink.class);
        expect(reports.report(eq(ReportKind.EPIC_RECUT_APPLIED), eq(ReportFrom.epic(projectId, epicId)),
                anyObject(Map.class), anyObject(Map.class), anyObject()))
                .andThrow(new IllegalStateException("crash after the report was handed over"))
                .andReturn(null);
        replay(reports);
        var proposal = proposal(List.of(row(committed(planB)), row(committed(planA)), row(committed(planC))),
                Map.of(), List.of());
        var crashed = evaluation(reports);
        assertThrows(IllegalStateException.class, () -> crashed.evaluate(proposal, view),
                "the first evaluation crashes at its report");
        var positionAfterCrash = committed(planA).position();

        var resumed = evaluation(reports).evaluate(proposal, view);

        assertAll("the resumed evaluation",
                () -> assertEquals(0, positionAfterCrash, "the last row was not written before the crash"),
                () -> assertEquals(new Applied(0, 1), resumed, "the resume writes the row that was left"),
                () -> assertEquals(1, committed(planA).position(), "the order is the proposed one"));
        verify(reports);
    }

    @Test
    @DisplayName("decomposition pending holds for a draft awaiting review or a pending recut proposal only")
    void decompositionPending() {
        var draft = proposal(List.of(), Map.of(), List.of());
        assertAll("the pending predicate",
                () -> assertTrue(RecutEvaluation.decompositionPending(draft, false),
                        "an open draft is pending"),
                () -> assertTrue(RecutEvaluation.decompositionPending(null, true),
                        "a pending recut proposal is pending"),
                () -> assertFalse(RecutEvaluation.decompositionPending(null, false),
                        "neither is not pending"));
        assertFalse(RecutEvaluation.decompositionPendingPredicate(drafts, () -> false).getAsBoolean(),
                "an empty store with no recut proposal is not pending");
        drafts.write(draft, 0L);
        assertTrue(RecutEvaluation.decompositionPendingPredicate(drafts, () -> false).getAsBoolean(),
                "a stored draft is pending");
    }
}
