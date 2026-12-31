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
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.EpicArchiveLandingPort;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.Lifecycle;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.workflow.epic.EpicLaunchability.Facts;
import de.planmarshall.workflow.epic.EpicNextWork.NextPlanRequest;
import de.planmarshall.workflow.epic.EpicNextWork.Outcome;
import de.planmarshall.workflow.epic.EpicNextWork.RunRequest;
import de.planmarshall.workflow.task.PlanActRefusal;

/**
 * {@link EpicNextWork} selects the closed outcome list in its fixed order, owns the operator-request queue, settings
 * changes and idle, starts rows under the epic's settings, answers next plan per row, refuses on an ended epic and
 * honours the archive flag (Model Work § Epic Workflow).
 */
@EnableGeneratorController
@DisplayName("Epic next work")
class EpicNextWorkTest {

    private static final Instant AT = Instant.parse("2026-12-14T09:00:00Z");
    private static final String PROJECT = "project-a";

    private static String id(String marker) {
        return marker + Generators.integers(1_000, 999_999).next();
    }

    private static EpicQueueRow staged(String planId, int position) {
        return row(planId, position, EpicQueueRow.Status.STAGED, null);
    }

    private static EpicQueueRow row(String planId, int position, EpicQueueRow.Status status,
            EpicQueueRow.@Nullable Held held) {
        return rowOn(planId, position, status, held, planId + ".java");
    }

    private static EpicQueueRow stagedOn(String planId, int position, String path) {
        return rowOn(planId, position, EpicQueueRow.Status.STAGED, null, path);
    }

    private static EpicQueueRow rowOn(String planId, int position, EpicQueueRow.Status status,
            EpicQueueRow.@Nullable Held held, String path) {
        return relying(planId, position, status, held, path, List.of());
    }

    private static EpicQueueRow relying(String planId, int position, EpicQueueRow.Status status,
            EpicQueueRow.@Nullable Held held, String path, List<String> prerequisites) {
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(planId)
                .ordinal("PLAN-" + planId)
                .position(position)
                .status(status)
                .held(held)
                .prerequisites(prerequisites)
                .declaredSurface(new EpicQueueRow.DeclaredSurface(List.of(path), List.of()))
                .specSection("surface-check")
                .doneWhen("the row reaches its launchable end")
                .stagedAt(AT)
                .updatedAt(AT)
                .build();
    }

    private static EpicHeader header(String epicId, Lifecycle lifecycle, Instant archivedAt) {
        return EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION)
                .epicId(epicId)
                .title("Epic " + epicId)
                .createdAt(AT)
                .sources(List.of())
                .workstreams(List.of())
                .parallelizationScope(2)
                .autoStart(true)
                .overlapMaxFiles(1)
                .lifecycle(lifecycle)
                .terminalReason(lifecycle == Lifecycle.TERMINAL
                        ? EpicHeader.TerminalReason.COMPLETED : null)
                .archivedAt(archivedAt)
                .build();
    }

    private static Facts facts() {
        return new Facts(Map.of(), Map.of(), Set.of(), Set.of());
    }

    private static RunRequest runRequest(EpicHeader header, EpicSettings settings, List<EpicQueueRow> rows) {
        return RunRequest.builder()
                .header(header).settings(settings).rows(rows).duplicatePositions(List.of())
                .launchFacts(facts()).declaredSurfaces(Map.of()).footprints(Map.of())
                .at(AT).channel("cli").deviceId(null).build();
    }

    private static NextPlanRequest nextPlanRequest(EpicHeader header, String terminalReason, EpicSettings settings,
            List<EpicQueueRow> rows, boolean confirmed) {
        return nextPlanRequest(header, terminalReason, settings, rows, confirmed, false);
    }

    private static NextPlanRequest nextPlanRequest(EpicHeader header, String terminalReason, EpicSettings settings,
            List<EpicQueueRow> rows, boolean confirmed, boolean projectReleased) {
        return NextPlanRequest.builder()
                .header(header).machineTerminalReason(terminalReason).settings(settings).rows(rows)
                .duplicatePositions(List.of()).launchFacts(facts()).declaredSurfaces(Map.of())
                .footprints(Map.of()).confirmedOverScope(confirmed).projectReleased(projectReleased)
                .at(AT).channel("cli").deviceId(null).build();
    }

    @Nested
    @DisplayName("Outcome order")
    class Order {

        @Test
        @DisplayName("the outcome order is pinned against the excerpt of Model Work")
        void pinnedOrder() {
            var expected = List.of("reconciled", "decomposition_pending", "decompose_requested",
                    "review_requested", "archive_requested", "settings_changed", "rows_impacted",
                    "message_pending", "landing_unanalyzed", "watch_fired", "ledger_unlanded", "through",
                    "archive_uncommitted", "archive_landed", "cancel_landed", "idle");

            assertEquals(expected, EpicNextWork.outcomeOrder().stream().map(Outcome::wireName).toList(),
                    "the closed outcome list has the fixed order");
        }

        @Test
        @DisplayName("each handed-in predicate selects its outcome in its place")
        void eachPredicateSelects() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var header = header(epicId, Lifecycle.ACTIVE, null);
            for (var outcome : Outcome.values()) {
                if (EpicNextWork.isOperatorRequest(outcome) || outcome == Outcome.IDLE
                        || outcome == Outcome.SETTINGS_CHANGED || outcome == Outcome.RECONCILED) {
                    continue;
                }
                var predicates = new EnumMap<Outcome, BooleanSupplier>(Outcome.class);
                for (var candidate : Outcome.values()) {
                    if (!EpicNextWork.isOperatorRequest(candidate) && candidate != Outcome.IDLE
                            && candidate != Outcome.SETTINGS_CHANGED) {
                        // reconciled is owned by the pass's result: its predicate is set and must never select
                        var selected = candidate == outcome || candidate == Outcome.RECONCILED;
                        predicates.put(candidate, () -> selected);
                    }
                }
                var next = new EpicNextWork(PROJECT, epicId, sink, predicates);
                var decision = next.run(runRequest(header, new EpicSettings(2, true, 0), List.of()));
                assertEquals(outcome, decision.outcome(), "the predicate selects its outcome in place");
            }
            verify(sink);
        }

        @Test
        @DisplayName("reconciled selects for a pass that wrote a row or a landing fact and not for one that wrote none")
        void reconciledSelectsOnlyForAWritingPass() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var header = header(epicId, Lifecycle.ACTIVE, null);
            var settings = new EpicSettings(2, true, 0);
            var planId = id("plan-");
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of(Outcome.MESSAGE_PENDING, () -> true));

            var wroteRow = next.run(runRequest(header, settings, List.of()).toBuilder()
                    .reconciliation(EpicReconciliation.Result.builder().rowsWritten(List.of(planId)).build()).build());
            var wroteLanding = next.run(runRequest(header, settings, List.of()).toBuilder()
                    .reconciliation(EpicReconciliation.Result.builder().unlandedShipped(List.of(planId))
                            .landingsWritten(List.of(planId)).build())
                    .build());
            var wroteNothing = next.run(runRequest(header, settings, List.of()).toBuilder()
                    .reconciliation(EpicReconciliation.Result.builder().unlandedShipped(List.of(planId)).build()).build());
            next.request(Outcome.REVIEW_REQUESTED);
            var requestFirst = next.run(runRequest(header, settings, List.of()).toBuilder()
                    .reconciliation(EpicReconciliation.Result.builder().rowsWritten(List.of(planId)).build()).build());
            var owed = next.run(runRequest(header, settings, List.of()));
            var afterOwed = next.run(runRequest(header, settings, List.of()));

            assertAll("the outcome reconciled",
                    () -> assertEquals(Outcome.RECONCILED, wroteRow.outcome(), "a written row selects reconciled"),
                    () -> assertEquals(Outcome.RECONCILED, wroteLanding.outcome(),
                            "a written landing fact selects reconciled"),
                    () -> assertEquals(Outcome.MESSAGE_PENDING, wroteNothing.outcome(),
                            "a pass that wrote neither selects the next outcome"),
                    () -> assertEquals(Outcome.REVIEW_REQUESTED, requestFirst.outcome(),
                            "an operator request is taken before reconciled"),
                    () -> assertEquals(Outcome.RECONCILED, owed.outcome(),
                            "the preceded reconciled is selected by the next run"),
                    () -> assertEquals(Outcome.MESSAGE_PENDING, afterOwed.outcome(),
                            "the owed reconciled is selected once"));
            verify(sink);
        }

        @Test
        @DisplayName("pending operator requests are taken first, in the order received")
        void operatorRequestsFirst() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var header = header(epicId, Lifecycle.ACTIVE, null);
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of());
            next.request(Outcome.DECOMPOSE_REQUESTED);
            next.request(Outcome.REVIEW_REQUESTED);

            var first = next.run(runRequest(header, new EpicSettings(2, true, 0), List.of()));
            var second = next.run(runRequest(header, new EpicSettings(2, true, 0), List.of()));
            var third = next.run(runRequest(header, new EpicSettings(2, true, 0), List.of()));

            assertAll("the request queue",
                    () -> assertEquals(Outcome.DECOMPOSE_REQUESTED, first.outcome(),
                            "the first request is taken first"),
                    () -> assertEquals(Outcome.REVIEW_REQUESTED, second.outcome(),
                            "the second request follows in order"),
                    () -> assertEquals(Outcome.IDLE, third.outcome(),
                            "with the queue empty idle is selected"));
            verify(sink);
        }

        @Test
        @DisplayName("the fixed order wins when two handed-in predicates both hold")
        void precedenceByOutcomeOrder() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var header = header(epicId, Lifecycle.ACTIVE, null);
            var next = new EpicNextWork(PROJECT, epicId, sink,
                    Map.of(Outcome.WATCH_FIRED, () -> true, Outcome.MESSAGE_PENDING, () -> true));

            var decision = next.run(runRequest(header, new EpicSettings(2, true, 0), List.of()));

            assertEquals(Outcome.MESSAGE_PENDING, decision.outcome(),
                    "the earlier outcome in the closed order wins");
            verify(sink);
        }

        @Test
        @DisplayName("with the archive flag set only archive outcomes and idle are served")
        void archiveOutcomesServedWhileArchiving() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var header = header(epicId, Lifecycle.TERMINAL, AT);
            var next = new EpicNextWork(PROJECT, epicId, sink,
                    Map.of(Outcome.ARCHIVE_LANDED, () -> true, Outcome.MESSAGE_PENDING, () -> true));

            var decision = next.run(runRequest(header, new EpicSettings(2, true, 0),
                    List.of(staged(id("a-plan-"), 1))));

            assertAll("the archive outcomes",
                    () -> assertEquals(Outcome.ARCHIVE_LANDED, decision.outcome(),
                            "archive_landed is still served while archiving"),
                    () -> assertTrue(decision.started().isEmpty(), "no row starts with the archive flag set"));
            verify(sink);
        }

        @Test
        @DisplayName("the archive outcomes select in the pinned order while archiving")
        void archiveOutcomesInPinnedOrder() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var header = header(epicId, Lifecycle.TERMINAL, AT);
            var firstNext = new EpicNextWork(PROJECT, epicId, sink, Map.of(
                    Outcome.ARCHIVE_UNCOMMITTED, () -> true, Outcome.LEDGER_UNLANDED, () -> true,
                    Outcome.ARCHIVE_LANDED, () -> true, Outcome.CANCEL_LANDED, () -> true));
            var secondNext = new EpicNextWork(PROJECT, epicId, sink, Map.of(
                    Outcome.ARCHIVE_UNCOMMITTED, () -> false, Outcome.LEDGER_UNLANDED, () -> true,
                    Outcome.ARCHIVE_LANDED, () -> true, Outcome.CANCEL_LANDED, () -> true));
            var thirdNext = new EpicNextWork(PROJECT, epicId, sink, Map.of(
                    Outcome.ARCHIVE_UNCOMMITTED, () -> false, Outcome.LEDGER_UNLANDED, () -> false,
                    Outcome.ARCHIVE_LANDED, () -> true, Outcome.CANCEL_LANDED, () -> true));

            var first = firstNext.run(runRequest(header, new EpicSettings(2, true, 0), List.of()));
            var second = secondNext.run(runRequest(header, new EpicSettings(2, true, 0), List.of()));
            var third = thirdNext.run(runRequest(header, new EpicSettings(2, true, 0), List.of()));

            assertAll("the archive outcome order",
                    () -> assertEquals(Outcome.ARCHIVE_UNCOMMITTED, first.outcome(),
                            "archive_uncommitted comes first while archiving"),
                    () -> assertEquals(Outcome.LEDGER_UNLANDED, second.outcome(),
                            "ledger_unlanded follows archive_uncommitted"),
                    () -> assertEquals(Outcome.ARCHIVE_LANDED, third.outcome(),
                            "archive_landed follows ledger_unlanded"));
            verify(sink);
        }

        @Test
        @DisplayName("archive_landed selects only for completed and cancel_landed only for cancelled")
        void landedOutcomeSelectsByTerminalReason() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var completed = header(epicId, Lifecycle.TERMINAL, AT);
            var cancelled = EpicHeader.builder()
                    .formatVersion(completed.formatVersion()).epicId(completed.epicId()).title(completed.title())
                    .createdAt(completed.createdAt()).sources(completed.sources())
                    .workstreams(completed.workstreams()).parallelizationScope(completed.parallelizationScope())
                    .autoStart(completed.autoStart()).overlapMaxFiles(completed.overlapMaxFiles())
                    .lifecycle(Lifecycle.TERMINAL).terminalReason(EpicHeader.TerminalReason.CANCELLED)
                    .archivedAt(AT).build();
            var both = Map.<Outcome, BooleanSupplier>of(
                    Outcome.ARCHIVE_LANDED, () -> true, Outcome.CANCEL_LANDED, () -> true);

            var completedDecision = new EpicNextWork(PROJECT, epicId, sink, both)
                    .run(runRequest(completed, new EpicSettings(2, true, 0), List.of()));
            var cancelledDecision = new EpicNextWork(PROJECT, epicId, sink, both)
                    .run(runRequest(cancelled, new EpicSettings(2, true, 0), List.of()));

            assertAll("the terminal reason chooses the landed outcome",
                    () -> assertEquals(Outcome.ARCHIVE_LANDED, completedDecision.outcome(),
                            "a completed archive selects archive_landed"),
                    () -> assertEquals(Outcome.CANCEL_LANDED, cancelledDecision.outcome(),
                            "a cancelled archive selects cancel_landed"),
                    () -> assertEquals("epic.archived",
                            EpicNextWork.terminalState(completed, Outcome.ARCHIVE_LANDED).orElseThrow(),
                            "archive_landed reaches epic.archived"),
                    () -> assertEquals("epic.aborted",
                            EpicNextWork.terminalState(cancelled, Outcome.CANCEL_LANDED).orElseThrow(),
                            "cancel_landed reaches epic.aborted"),
                    () -> assertTrue(EpicNextWork.terminalState(cancelled, Outcome.ARCHIVE_LANDED).isEmpty(),
                            "a mismatched reason reaches no terminal state"));
            verify(sink);
        }

        @Test
        @DisplayName("a stepped-out commit and a failing landing keep the epic non-terminal and resume")
        void uncommittedAndUnlandedKeepNonTerminal() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var header = header(epicId, Lifecycle.TERMINAL, AT);
            var steppedOut = new EpicNextWork(PROJECT, epicId, sink,
                    EpicArchiveLedger.archivePredicates(header,
                            new EpicArchiveLandingPort.ArchiveLanding(true, false)));
            var unlanded = new EpicNextWork(PROJECT, epicId, sink,
                    EpicArchiveLedger.archivePredicates(header,
                            new EpicArchiveLandingPort.ArchiveLanding(false, false)));
            var landed = new EpicNextWork(PROJECT, epicId, sink,
                    EpicArchiveLedger.archivePredicates(header,
                            new EpicArchiveLandingPort.ArchiveLanding(false, true)));

            var first = steppedOut.run(runRequest(header, new EpicSettings(2, true, 0), List.of()));
            var second = unlanded.run(runRequest(header, new EpicSettings(2, true, 0), List.of()));
            var resumed = landed.run(runRequest(header, new EpicSettings(2, true, 0), List.of()));

            assertAll("the non-terminal states and the resume",
                    () -> assertEquals(Outcome.ARCHIVE_UNCOMMITTED, first.outcome(),
                            "a commit that stepped out waits as archive_uncommitted"),
                    () -> assertEquals(Outcome.LEDGER_UNLANDED, second.outcome(),
                            "a failing landing waits as ledger_unlanded"),
                    () -> assertTrue(EpicNextWork.terminalState(header, first.outcome()).isEmpty(),
                            "the stepped-out commit stays non-terminal"),
                    () -> assertTrue(EpicNextWork.terminalState(header, second.outcome()).isEmpty(),
                            "the failed landing stays non-terminal"),
                    () -> assertEquals(Outcome.ARCHIVE_LANDED, resumed.outcome(),
                            "the next landed outcome resumes to archive_landed"),
                    () -> assertEquals("epic.archived",
                            EpicNextWork.terminalState(header, resumed.outcome()).orElseThrow(),
                            "the resumed landed archive reaches epic.archived"));
            verify(sink);
        }

        @Test
        @DisplayName("the decision reports no end: the landed archive is reported by the settle that writes it")
        void decisionReportsNoEnd() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var header = header(epicId, Lifecycle.TERMINAL, AT);
            var next = new EpicNextWork(PROJECT, epicId, sink,
                    Map.of(Outcome.ARCHIVE_LANDED, () -> true));

            var first = next.run(runRequest(header, new EpicSettings(2, true, 0), List.of()));
            var second = next.run(runRequest(header, new EpicSettings(2, true, 0), List.of()));

            assertAll("the decision of a landed archive",
                    () -> assertEquals(Outcome.ARCHIVE_LANDED, first.outcome(),
                            "the landed archive selects archive_landed"),
                    () -> assertEquals(Outcome.ARCHIVE_LANDED, second.outcome(),
                            "the second run selects the same outcome"),
                    () -> assertTrue(EpicNextWork.terminalState(header, first.outcome()).isPresent(),
                            "the landed archive reaches its terminal state"));
            verify(sink);
        }

        @Test
        @DisplayName("a settings change holds once and then falls back to idle")
        void settingsChangedOnce() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var header = header(epicId, Lifecycle.ACTIVE, null);
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of());
            next.settingsChanged();

            var first = next.run(runRequest(header, new EpicSettings(2, true, 0), List.of()));
            var second = next.run(runRequest(header, new EpicSettings(2, true, 0), List.of()));

            assertAll("the settings change",
                    () -> assertEquals(Outcome.SETTINGS_CHANGED, first.outcome(),
                            "settings_changed is selected once"),
                    () -> assertEquals(Outcome.IDLE, second.outcome(),
                            "the next run falls back to idle"));
            verify(sink);
        }
    }

    @Nested
    @DisplayName("Starting rows")
    class Starting {

        @Test
        @DisplayName("automatic on starts every admitted row up to the limit, never twice")
        void automaticOnStartsUpToLimit() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var header = header(epicId, Lifecycle.ACTIVE, null);
            var rows = List.of(staged(id("a-plan-"), 1), staged(id("b-plan-"), 2), staged(id("c-plan-"), 3));
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of());

            var first = next.run(runRequest(header, new EpicSettings(2, true, 5), rows));
            var second = next.run(runRequest(header, new EpicSettings(2, true, 5), rows));

            assertAll("the automatic start",
                    () -> assertEquals(2, first.started().size(), "two rows are admitted by the scope"),
                    () -> assertTrue(second.started().isEmpty(), "no row starts twice on the next run"));
            verify(sink);
        }

        @Test
        @DisplayName("after a restart a row whose plan exists is not started again")
        void restartDoesNotStartTwice() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var header = header(epicId, Lifecycle.ACTIVE, null);
            var rows = List.of(row(id("a-plan-"), 1, EpicQueueRow.Status.RUNNING, null),
                    row(id("b-plan-"), 2, EpicQueueRow.Status.RUNNING, null),
                    staged(id("c-plan-"), 3));
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of());

            var decision = next.run(runRequest(header, new EpicSettings(2, true, 5), rows));

            assertTrue(decision.started().isEmpty(), "the full scope starts nothing after a restart");
            verify(sink);
        }

        @Test
        @DisplayName("automatic off starts nothing and reports each newly launchable row once")
        void automaticOffReportsOnce() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            expect(sink.report(eq(ReportKind.EPIC_LAUNCHABLE), anyObject(), anyObject(), anyObject(), anyObject()))
                    .andReturn(null).times(2);
            replay(sink);
            var header = header(epicId, Lifecycle.ACTIVE, null);
            var rows = List.of(staged(id("a-plan-"), 1), staged(id("b-plan-"), 2));
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of());

            var first = next.run(runRequest(header, new EpicSettings(2, false, 0), rows));
            var second = next.run(runRequest(header, new EpicSettings(2, false, 0), rows));

            assertAll("the automatic-off reporting",
                    () -> assertTrue(first.started().isEmpty(), "automatic off starts nothing at all"),
                    () -> assertEquals(2, first.launchableReported().size(), "both rows are reported once"),
                    () -> assertTrue(second.launchableReported().isEmpty(),
                            "the rows are not reported again on the next run"));
            verify(sink);
        }

        @Test
        @DisplayName("a row that starts to wait for an overlap reports epic.waits_overlap once")
        void overlapReportedOnce() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            expect(sink.report(eq(ReportKind.EPIC_WAITS_OVERLAP), anyObject(), anyObject(), anyObject(), anyObject()))
                    .andReturn(null).times(1);
            replay(sink);
            var header = header(epicId, Lifecycle.ACTIVE, null);
            var running = row(id("run-plan-"), 0, EpicQueueRow.Status.RUNNING, null);
            var candidate = staged(id("cand-plan-"), 1);
            var surfaces = Map.of(running.planId(), Set.of("f.java"), candidate.planId(), Set.of("f.java"));
            var footprints = Map.of(running.planId(),
                    EpicAdmission.Footprint.resolved(Set.of("f.java")));
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of());
            var request = RunRequest.builder().header(header).settings(new EpicSettings(2, true, 0))
                    .rows(List.of(running, candidate)).duplicatePositions(List.of())
                    .launchFacts(facts()).declaredSurfaces(surfaces).footprints(footprints)
                    .at(AT).channel("cli").deviceId(null).build();

            var first = next.run(request);
            var second = next.run(request);

            assertAll("the overlap report",
                    () -> assertEquals(1, first.overlapReported().size(), "the wait is reported on the first run"),
                    () -> assertTrue(second.overlapReported().isEmpty(),
                            "a row still waiting is reported no more"));
            verify(sink);
        }

        @Test
        @DisplayName("automatic on admits the first of two rows on the same files and the second waits overlap")
        void automaticOnAdmitsOneOfTwoOverlappingRows() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            expect(sink.report(eq(ReportKind.EPIC_WAITS_OVERLAP), anyObject(), anyObject(), anyObject(), anyObject()))
                    .andReturn(null).times(1);
            replay(sink);
            var header = header(epicId, Lifecycle.ACTIVE, null);
            var shared = id("shared-") + ".java";
            var first = stagedOn(id("a-plan-"), 1, shared);
            var second = stagedOn(id("b-plan-"), 2, shared);
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of());

            var decision = next.run(runRequest(header, new EpicSettings(2, true, 0), List.of(first, second)));

            assertAll("the two overlapping rows in automatic mode",
                    () -> assertEquals(List.of(first.planId()),
                            decision.started().stream().map(EpicAdmission.Admitted::planId).toList(),
                            "only the first row is started"),
                    () -> assertEquals(List.of(new EpicAdmission.Waiting(second.planId(),
                                    EpicLaunchability.WaitReason.OVERLAP, first.planId(), "overlap_over_limit")),
                            decision.waiting(), "the second waits overlap naming the first"));
            verify(sink);
        }

        @Test
        @DisplayName("automatic off admits the first of two rows on the same files and the second waits overlap")
        void automaticOffAdmitsOneOfTwoOverlappingRows() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            expect(sink.report(eq(ReportKind.EPIC_LAUNCHABLE), anyObject(), anyObject(), anyObject(), anyObject()))
                    .andReturn(null).times(2);
            expect(sink.report(eq(ReportKind.EPIC_WAITS_OVERLAP), anyObject(), anyObject(), anyObject(), anyObject()))
                    .andReturn(null).times(1);
            replay(sink);
            var header = header(epicId, Lifecycle.ACTIVE, null);
            var shared = id("shared-") + ".java";
            var first = stagedOn(id("a-plan-"), 1, shared);
            var second = stagedOn(id("b-plan-"), 2, shared);
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of());

            var decision = next.run(runRequest(header, new EpicSettings(2, false, 0), List.of(first, second)));

            assertAll("the two overlapping rows with automatic off",
                    () -> assertTrue(decision.started().isEmpty(), "automatic off starts nothing at all"),
                    () -> assertEquals(List.of(new EpicAdmission.Waiting(second.planId(),
                                    EpicLaunchability.WaitReason.OVERLAP, first.planId(), "overlap_over_limit")),
                            decision.waiting(), "the second waits overlap naming the first"));
            verify(sink);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"seen held by a run", "lifted by the pass of the run"})
        @DisplayName("automatic off reports a row launchable again whose hold was lifted")
        void aLiftedHoldIsReportedLaunchableAgain(String way) {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            expect(sink.report(eq(ReportKind.EPIC_LAUNCHABLE), anyObject(), anyObject(), anyObject(), anyObject()))
                    .andReturn(null).times(3);
            replay(sink);
            var header = header(epicId, Lifecycle.ACTIVE, null);
            var settings = new EpicSettings(2, false, 0);
            var row = staged(id("a-plan-"), 1);
            var other = staged(id("b-plan-"), 2);
            var hold = new EpicQueueRow.Held("config_invalid", AT);
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of());
            var first = next.run(runRequest(header, settings, List.of(row, other)));

            var lifting = runRequest(header, settings, List.of(row, other)).toBuilder();
            if ("seen held by a run".equals(way)) {
                next.run(runRequest(header, settings, List.of(row.withHeld(hold, AT), other)));
            } else {
                lifting.reconciliation(
                        EpicReconciliation.Result.builder().holdsLifted(List.of(row.planId())).build());
            }
            var again = next.run(lifting.build());
            var afterwards = next.run(runRequest(header, settings, List.of(row, other)));

            assertAll("the report of a row whose hold was lifted",
                    () -> assertEquals(List.of(row.planId(), other.planId()), first.launchableReported(),
                            "both rows are reported at first"),
                    () -> assertEquals(List.of(row.planId()), again.launchableReported(),
                            "only the row that was held is told again"),
                    () -> assertEquals(List.of(), afterwards.launchableReported(), "it is told once more only"));
            verify(sink);
        }

        @Test
        @DisplayName("a row whose start the caller reports failed is offered again and holds no slot")
        void failedStartGivesTheSlotBack() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var header = header(epicId, Lifecycle.ACTIVE, null);
            var settings = new EpicSettings(1, true, 0);
            var shared = id("shared-") + ".java";
            var failing = stagedOn(id("a-plan-"), 1, shared);
            var other = stagedOn(id("b-plan-"), 2, shared);
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of());
            var first = next.run(runRequest(header, settings, List.of(failing)));

            next.startFailed(failing.planId());
            var offeredAgain = next.run(runRequest(header, settings, List.of(failing)));
            next.startFailed(failing.planId());
            var heldNow = failing.withHeld(new EpicQueueRow.Held("operator", AT), AT);
            var otherStarts = next.run(runRequest(header, settings, List.of(heldNow, other)));

            assertAll("the failed start",
                    () -> assertEquals(List.of(failing.planId()),
                            first.started().stream().map(EpicAdmission.Admitted::planId).toList(),
                            "the row is started by the first run"),
                    () -> assertEquals(List.of(failing.planId()),
                            offeredAgain.started().stream().map(EpicAdmission.Admitted::planId).toList(),
                            "the failed row is offered again"),
                    () -> assertEquals(List.of(other.planId()),
                            otherStarts.started().stream().map(EpicAdmission.Admitted::planId).toList(),
                            "the failed row holds no scope or overlap"));
            verify(sink);
        }

        @Test
        @DisplayName("a new instance repeats the reports and loses the requests and the pending settings change")
        void restartRepeatsReportsAndLosesRequests() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            expect(sink.report(eq(ReportKind.EPIC_LAUNCHABLE), anyObject(), anyObject(), anyObject(), anyObject()))
                    .andReturn(null).times(2);
            replay(sink);
            var header = header(epicId, Lifecycle.ACTIVE, null);
            var settings = new EpicSettings(2, false, 0);
            var rows = List.of(staged(id("a-plan-"), 1));
            var beforeRestart = new EpicNextWork(PROJECT, epicId, sink, Map.of());
            var reportedFirst = beforeRestart.run(runRequest(header, settings, rows));
            beforeRestart.request(Outcome.REVIEW_REQUESTED);
            beforeRestart.settingsChanged();

            var afterRestart = new EpicNextWork(PROJECT, epicId, sink, Map.of());
            var decision = afterRestart.run(runRequest(header, settings, rows));

            assertAll("a restart of the decision",
                    () -> assertEquals(1, reportedFirst.launchableReported().size(),
                            "the row is reported before the restart"),
                    () -> assertEquals(reportedFirst.launchableReported(), decision.launchableReported(),
                            "the new instance reports the row again"),
                    () -> assertEquals(Outcome.IDLE, decision.outcome(),
                            "the request and the settings change are lost"));
            verify(sink);
        }

        @Test
        @DisplayName("the epic with its archive flag set starts nothing and serves nothing")
        void archiveFlagStartsNothing() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var header = header(epicId, Lifecycle.TERMINAL, AT);
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of());

            var decision = next.run(runRequest(header, new EpicSettings(2, true, 0),
                    List.of(staged(id("a-plan-"), 1))));

            assertAll("the archive flag",
                    () -> assertTrue(decision.archiveFlagSet(), "the archive flag stops the run"),
                    () -> assertTrue(decision.started().isEmpty(), "nothing starts with the archive flag set"),
                    () -> assertEquals(Outcome.IDLE, decision.outcome(), "the run selects idle"));
            verify(sink);
        }
    }

    @Nested
    @DisplayName("Next plan")
    class Next {

        @Test
        @DisplayName("with no launchable row answers why per row")
        void answersPerRow() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var header = header(epicId, Lifecycle.ACTIVE, null);
            var rows = List.of(row(id("a-plan-"), 1, EpicQueueRow.Status.STAGED, new EpicQueueRow.Held("operator", AT)),
                    row(id("b-plan-"), 2, EpicQueueRow.Status.STAGED, new EpicQueueRow.Held("operator", AT)));
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of());

            var result = assertInstanceOf(EpicNextWork.NoLaunchable.class,
                    next.nextPlan(nextPlanRequest(header, null, new EpicSettings(2, true, 0), rows, false)),
                    "no launchable row is answered");

            assertEquals(2, result.waiting().size(), "each row carries its own answer");
            verify(sink);
        }

        @Test
        @DisplayName("is refused on a terminal and a released epic and offered on an active one")
        void refusedOnEndedEpic() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var terminal = header(epicId, Lifecycle.TERMINAL, null);
            var active = header(epicId, Lifecycle.ACTIVE, null);
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of());

            var onTerminal = assertInstanceOf(EpicNextWork.Refused.class,
                    next.nextPlan(nextPlanRequest(terminal, null, new EpicSettings(2, true, 0), List.of(), false)),
                    "a terminal epic refuses next plan");
            var onReleased = assertInstanceOf(EpicNextWork.Refused.class,
                    next.nextPlan(nextPlanRequest(active, "released", new EpicSettings(2, true, 0), List.of(),
                            false)),
                    "a released epic refuses next plan");
            var onActive = next.nextPlan(nextPlanRequest(active, null, new EpicSettings(2, true, 0), List.of(),
                    false));

            assertAll("the guard",
                    () -> assertEquals(PlanActRefusal.EPIC_ENDED.wireName(), onTerminal.refusal(),
                            "the terminal refusal is epic_ended"),
                    () -> assertEquals(PlanActRefusal.EPIC_ENDED.wireName(), onReleased.refusal(),
                            "the released refusal is epic_ended"),
                    () -> assertInstanceOf(EpicNextWork.NoLaunchable.class, onActive,
                            "an active epic offers next plan"));
            verify(sink);
        }

        @Test
        @DisplayName("with the released project handed in it refuses project_released before epic_ended")
        void projectReleasedGoesFirst() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var terminal = header(epicId, Lifecycle.TERMINAL, null);
            var active = header(epicId, Lifecycle.ACTIVE, null);
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of());

            var onTerminal = assertInstanceOf(EpicNextWork.Refused.class,
                    next.nextPlan(nextPlanRequest(terminal, null, new EpicSettings(2, true, 0), List.of(), false,
                            true)), "a terminal epic of a released project refuses next plan");
            var onActive = assertInstanceOf(EpicNextWork.Refused.class,
                    next.nextPlan(nextPlanRequest(active, null, new EpicSettings(2, true, 0), List.of(), false,
                            true)), "an active epic of a released project refuses next plan");

            assertAll("the released project refusal",
                    () -> assertEquals(PlanActRefusal.PROJECT_RELEASED.wireName(), onTerminal.refusal(),
                            "the terminal epic answers project_released"),
                    () -> assertEquals(PlanActRefusal.PROJECT_RELEASED.wireName(), onActive.refusal(),
                            "the active epic answers project_released"));
            verify(sink);
        }

        @Test
        @DisplayName("a next plan with only the archive flag set stays act_not_available")
        void archiveFlagStaysActNotAvailable() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var archivedFlag = header(epicId, Lifecycle.ACTIVE, AT);
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of());

            var refused = assertInstanceOf(EpicNextWork.Refused.class,
                    next.nextPlan(nextPlanRequest(archivedFlag, null, new EpicSettings(2, true, 0), List.of(),
                            false)), "an epic with only the archive flag set refuses next plan");

            assertEquals(PlanActRefusal.ACT_NOT_AVAILABLE.wireName(), refused.refusal(),
                    "the refusal stays act_not_available");
            verify(sink);
        }

        @Test
        @DisplayName("starts the first of two rows on the same files and answers overlap for the second")
        void nextPlanAdmitsOneOfTwoOverlappingRows() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var header = header(epicId, Lifecycle.ACTIVE, null);
            var settings = new EpicSettings(2, false, 0);
            var shared = id("shared-") + ".java";
            var first = stagedOn(id("a-plan-"), 1, shared);
            var second = stagedOn(id("b-plan-"), 2, shared);
            var rows = List.of(first, second);
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of());

            var started = assertInstanceOf(EpicNextWork.Started.class,
                    next.nextPlan(nextPlanRequest(header, null, settings, rows, false)),
                    "the first next plan starts a row");
            var waiting = assertInstanceOf(EpicNextWork.NoLaunchable.class,
                    next.nextPlan(nextPlanRequest(header, null, settings, rows, false)),
                    "the second next plan starts nothing");

            assertAll("next plan over two overlapping rows",
                    () -> assertEquals(first.planId(), started.planId(), "the first row is started"),
                    () -> assertTrue(waiting.waiting().contains(new EpicAdmission.Waiting(second.planId(),
                                    EpicLaunchability.WaitReason.OVERLAP, first.planId(), "overlap_over_limit")),
                            "the second waits overlap naming the first"));
            verify(sink);
        }

        @Test
        @DisplayName("at a full scope next plan starts the follow-up a running source waits for, unconfirmed")
        void nextPlanStartsTheFollowUpOfARunningSource() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var header = header(epicId, Lifecycle.ACTIVE, null);
            var settings = new EpicSettings(1, false, 0);
            var followUp = staged(id("follow-"), 9);
            var sourceId = id("source-");
            var source = relying(sourceId, 0, EpicQueueRow.Status.RUNNING, null, sourceId + ".java",
                    List.of(followUp.planId()));
            var other = staged(id("other-"), 1);
            var rows = List.of(source, other, followUp);
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of());

            var started = assertInstanceOf(EpicNextWork.Started.class,
                    next.nextPlan(nextPlanRequest(header, null, settings, rows, false)),
                    "next plan starts a row without a confirmation");
            var afterwards = next.nextPlan(nextPlanRequest(header, null, settings, rows, false));

            assertAll("next plan beside a waiting source",
                    () -> assertEquals(followUp.planId(), started.planId(), "the follow-up is started"),
                    () -> assertFalse(started.overScope(), "the start is no over-scope start"),
                    () -> assertEquals(other.planId(), assertInstanceOf(EpicNextWork.NeedsConfirmation.class,
                                    afterwards, "the other row needs a confirmation").planId(),
                            "the other row is the over-scope candidate"));
            verify(sink);
        }

        @Test
        @DisplayName("over a full scope next plan asks for the follow-up a running source waits for, not the row ahead")
        void nextPlanAsksForTheFollowUpOverAFullScope() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var header = header(epicId, Lifecycle.ACTIVE, null);
            var settings = new EpicSettings(1, false, 0);
            var followUp = staged(id("follow-"), 9);
            var sourceId = id("source-");
            var source = relying(sourceId, 0, EpicQueueRow.Status.RUNNING, null, sourceId + ".java",
                    List.of(followUp.planId()));
            var busyId = id("busy-");
            var busy = relying(busyId, 2, EpicQueueRow.Status.RUNNING, null, busyId + ".java", List.of());
            var other = staged(id("other-"), 1);
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of());

            var answer = next.nextPlan(nextPlanRequest(header, null, settings, List.of(source, busy, other, followUp),
                    false));

            assertEquals(followUp.planId(), assertInstanceOf(EpicNextWork.NeedsConfirmation.class, answer,
                    "a full scope needs a confirmation").planId(), "the follow-up is asked for first");
            verify(sink);
        }

        @Test
        @DisplayName("a failed next-plan start is offered again by the next call")
        void failedNextPlanStartIsOfferedAgain() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var header = header(epicId, Lifecycle.ACTIVE, null);
            var settings = new EpicSettings(1, false, 0);
            var rows = List.of(staged(id("a-plan-"), 1));
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of());
            var first = assertInstanceOf(EpicNextWork.Started.class,
                    next.nextPlan(nextPlanRequest(header, null, settings, rows, false)),
                    "the first next plan starts the row");

            next.startFailed(first.planId());
            var again = next.nextPlan(nextPlanRequest(header, null, settings, rows, false));

            assertEquals(first.planId(),
                    assertInstanceOf(EpicNextWork.Started.class, again, "the row is started again").planId(),
                    "the failed row is offered again");
            verify(sink);
        }

        @Test
        @DisplayName("at a full scope it starts the next row once on confirmation with the scope unchanged")
        void overScopeStartOnConfirmation() {
            var epicId = id("epic-");
            ReportSink sink = createMock(ReportSink.class);
            replay(sink);
            var header = header(epicId, Lifecycle.ACTIVE, null);
            var settings = new EpicSettings(1, true, 5);
            var running = row(id("run-plan-"), 0, EpicQueueRow.Status.RUNNING, null);
            var candidate = staged(id("cand-plan-"), 1);
            var held = row(id("held-plan-"), 2, EpicQueueRow.Status.STAGED, new EpicQueueRow.Held("operator", AT));
            var rows = List.of(running, candidate, held);
            var next = new EpicNextWork(PROJECT, epicId, sink, Map.of());

            var beforeConfirmation = assertInstanceOf(EpicNextWork.NeedsConfirmation.class,
                    next.nextPlan(nextPlanRequest(header, null, settings, rows, false)),
                    "the full scope asks for confirmation");
            var started = assertInstanceOf(EpicNextWork.Started.class,
                    next.nextPlan(nextPlanRequest(header, null, settings, rows, true)),
                    "the confirmed start carries out");
            var again = assertInstanceOf(EpicNextWork.NoLaunchable.class,
                    next.nextPlan(nextPlanRequest(header, null, settings, rows, true)),
                    "the over-scope start happens once");
            var automaticAfter = next.run(runRequest(header, new EpicSettings(1, true, 5), rows));
            var later = staged(id("later-plan-"), 3);
            var afterStart = next.nextPlan(nextPlanRequest(header, null, settings,
                    List.of(running, candidate, held, later), false));

            assertAll("the over-scope start",
                    () -> assertEquals(candidate.planId(), beforeConfirmation.planId(),
                            "the confirmation names the next launchable row"),
                    () -> assertEquals(candidate.planId(), started.planId(), "the confirmed row starts"),
                    () -> assertTrue(started.overScope(), "the start is named over-scope"),
                    () -> assertEquals(Boolean.TRUE, started.audit().details().get("over_scope_start"),
                            "the audit record names the over-scope start"),
                    () -> assertEquals(new EpicNextWork.NeedsConfirmation(later.planId()), afterStart,
                            "the scope stays unchanged by next plan"),
                    () -> assertFalse(again.waiting().stream().anyMatch(w -> w.planId().equals(held.planId())
                                    && w.reason() != EpicLaunchability.WaitReason.HELD),
                            "the held row is still held"),
                    () -> assertTrue(automaticAfter.started().isEmpty(),
                            "the extra plan counts toward the scope"));
            verify(sink);
        }
    }
}
