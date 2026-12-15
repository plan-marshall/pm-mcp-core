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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.CompletionReview;
import de.planmarshall.core.store.EpicHeader.Verdict;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.workflow.epic.EpicThrough.Action;
import de.planmarshall.workflow.epic.EpicThrough.Facts;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * {@link EpicThrough} answers whether an epic is through and what the automatic mode does then (Model Work § Epic
 * Workflow, _Next work_): the predicate of the outcome {@code through}, the completion review at automatic on and the
 * once-only report {@code epic.through}.
 */
@EnableGeneratorController
@DisplayName("Epic through")
class EpicThroughTest {

    private static final Instant AT = Instant.parse("2026-12-15T09:00:00Z");

    @TempDir
    Path base;

    private String projectId;
    private String epicId;

    @BeforeEach
    void setUp() {
        var suffix = Generators.integers(1_000, 999_999).next();
        projectId = "project-" + suffix;
        epicId = "epic-" + suffix;
    }

    private static EpicHeader header(String epicId, boolean autoStart) {
        return EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION)
                .epicId(epicId)
                .title("Epic " + epicId)
                .createdAt(AT)
                .sources(List.of())
                .workstreams(List.of())
                .parallelizationScope(2)
                .autoStart(autoStart)
                .overlapMaxFiles(1)
                .lifecycle(EpicHeader.Lifecycle.ACTIVE)
                .build();
    }

    private static EpicQueueRow row(String planId, EpicQueueRow.Status status, Instant updatedAt) {
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(planId)
                .ordinal("PLAN-" + planId)
                .position(1)
                .status(status)
                .held(null)
                .prerequisites(List.of())
                .declaredSurface(new EpicQueueRow.DeclaredSurface(List.of("f.java"), List.of()))
                .specSection("surface-check")
                .doneWhen("the row reaches its launchable end")
                .stagedAt(AT)
                .updatedAt(updatedAt)
                .build();
    }

    private static Facts facts(List<EpicQueueRow> rows, boolean pending, Set<String> unanalyzed, boolean landed) {
        return Facts.builder()
                .rows(rows)
                .messagePending(pending)
                .unanalyzedLandings(unanalyzed)
                .ledgerLanded(landed)
                .build();
    }

    private static Facts throughFacts() {
        return facts(List.of(
                row("plan-shipped", EpicQueueRow.Status.MERGED, AT),
                row("plan-ended", EpicQueueRow.Status.CANCELLED, AT)), false, Set.of(), true);
    }

    @Nested
    @DisplayName("The through predicate")
    class Predicate {

        @Test
        @DisplayName("is through when every row ended, no message is pending, every landing is analysed and the ledger landed")
        void isThroughWhenAllHold() {
            assertTrue(EpicThrough.isThrough(throughFacts()), "every condition holds so the epic is through");
        }

        @Test
        @DisplayName("each condition holds it back in turn")
        void eachConditionHoldsBack() {
            var liveRow = facts(List.of(row("plan-running", EpicQueueRow.Status.RUNNING, AT)), false,
                    Set.of(), true);
            var pending = facts(throughFacts().rows(), true, Set.of(), true);
            var unanalyzed = facts(throughFacts().rows(), false, Set.of("plan-shipped"), true);
            var unlanded = facts(throughFacts().rows(), false, Set.of(), false);

            assertAll("the four conditions",
                    () -> assertFalse(EpicThrough.isThrough(liveRow), "a live row holds the epic back"),
                    () -> assertFalse(EpicThrough.isThrough(pending), "a pending message holds it back"),
                    () -> assertFalse(EpicThrough.isThrough(unanalyzed), "an unanalyzed landing holds it back"),
                    () -> assertFalse(EpicThrough.isThrough(unlanded), "an unlanded ledger holds it back"));
        }

        @Test
        @DisplayName("a terminal closed row counts as ended")
        void terminalClosedCountsAsEnded() {
            var facts = facts(List.of(row("plan-returned", EpicQueueRow.Status.RETURNED, AT)), false,
                    Set.of(), true);

            assertTrue(EpicThrough.isThrough(facts), "a closed unshipped row is an ended row");
        }
    }

    @Nested
    @DisplayName("The mode and the report")
    class ModeAndReport {

        @Test
        @DisplayName("with automatic on the epic runs the completion review and reports epic.through once")
        void automaticOnReviewsAndReportsOnce() {
            ReportSink reports = createMock(ReportSink.class);
            expect(reports.report(eq(ReportKind.EPIC_THROUGH), anyObject(), anyObject(), anyObject(), anyObject()))
                    .andReturn(null).times(1);
            replay(reports);
            var header = header(epicId, true);
            var through = new EpicThrough(projectId, epicId, reports);

            var first = through.nextWork(header, throughFacts());
            var second = through.nextWork(header, throughFacts());

            assertAll("automatic on",
                    () -> assertEquals(Action.REVIEW_COMPLETION, first,
                            "automatic on runs the completion review"),
                    () -> assertEquals(Action.REVIEW_COMPLETION, second,
                            "the next decision stays on the review while none ran"),
                    () -> assertTrue(EpicThrough.predicate(header, throughFacts()).getAsBoolean(),
                            "the predicate selects through while automatic is on"));
            verify(reports);
        }

        @Test
        @DisplayName("with automatic off the epic is through, reports once and waits at idle")
        void automaticOffReportsOnceAndRests() {
            ReportSink reports = createMock(ReportSink.class);
            expect(reports.report(eq(ReportKind.EPIC_THROUGH), anyObject(), anyObject(), anyObject(), anyObject()))
                    .andReturn(null).times(1);
            replay(reports);
            var header = header(epicId, false);
            var through = new EpicThrough(projectId, epicId, reports);

            var first = through.nextWork(header, throughFacts());
            var second = through.nextWork(header, throughFacts());

            assertAll("automatic off",
                    () -> assertEquals(Action.IDLE, first, "automatic off rests at idle"),
                    () -> assertEquals(Action.IDLE, second, "the second decision is idle again"),
                    () -> assertFalse(EpicThrough.predicate(header, throughFacts()).getAsBoolean(),
                            "the through outcome is not selected with automatic off"));
            verify(reports);
        }

        @Test
        @DisplayName("a complete review recorded since the rows last changed ends the through outcome")
        void completeReviewEndsThrough() {
            ReportSink reports = createMock(ReportSink.class);
            replay(reports);
            var review = new CompletionReview(AT.plusSeconds(5), Verdict.COMPLETE);
            var header = header(epicId, true).withCompletionReview(review);
            var through = new EpicThrough(projectId, epicId, reports);

            assertAll("the recorded complete review",
                    () -> assertFalse(EpicThrough.predicate(header, throughFacts()).getAsBoolean(),
                            "a complete review is no second completion review"),
                    () -> assertEquals(Action.IDLE, through.nextWork(header, throughFacts()),
                            "with the review recorded the through outcome rests"),
                    () -> assertTrue(EpicThrough.completionDoneSinceThrough(header, throughFacts().rows()),
                            "the complete review is a completion since the through point"));
            verify(reports);
        }

        @Test
        @DisplayName("a continue review is no completion")
        void continueReviewIsNoCompletion() {
            var header = header(epicId, true)
                    .withCompletionReview(new CompletionReview(AT.plusSeconds(5), Verdict.CONTINUE));

            assertAll("the continue review",
                    () -> assertFalse(EpicThrough.completionDoneSinceThrough(header, throughFacts().rows()),
                            "a continue verdict is not a completion"),
                    () -> assertTrue(EpicThrough.predicate(header, throughFacts()).getAsBoolean(),
                            "the through outcome still holds after a continue review"));
        }

        @Test
        @DisplayName("the predicate handed to epic.next-work selects through in its place of the order")
        void predicateFeedsNextWork() {
            ReportSink reports = createMock(ReportSink.class);
            replay(reports);
            var header = header(epicId, true);
            var through = new EpicThrough(projectId, epicId, reports);
            var next = new EpicNextWork(projectId, epicId, reports,
                    Map.of(EpicNextWork.Outcome.THROUGH, EpicThrough.predicate(header, throughFacts())));

            var decision = next.run(EpicNextWork.RunRequest.builder()
                    .header(header).settings(new EpicSettings(2, true, 0)).rows(throughFacts().rows())
                    .duplicatePositions(List.of()).launchFacts(new EpicLaunchability.Facts(Map.of(), Map.of(),
                            Set.of(), Set.of()))
                    .declaredSurfaces(Map.of()).footprints(Map.of())
                    .at(AT).channel("cli").deviceId(null).build());

            assertAll("the predicate in next work",
                    () -> assertEquals(EpicNextWork.Outcome.THROUGH, decision.outcome(),
                            "the through predicate selects its outcome"),
                    () -> assertTrue(decision.started().isEmpty(), "no live row starts at the through point"));
            verify(reports);
        }

        @Test
        @DisplayName("the review result is recorded through the header store update")
        void recordReviewUpdatesHeader() throws IOException {
            var directory = base.resolve("epics").resolve(epicId);
            Files.createDirectories(directory);
            LockManager locks = createMock(LockManager.class);
            expect(locks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
            replay(locks);
            var store = new EpicHeaderStore(directory, LockKey.epic(base, projectId, epicId), locks);
            store.create(header(epicId, true));
            var review = new CompletionReview(AT.plusSeconds(5), Verdict.COMPLETE);

            EpicThrough.recordReview(store, review);

            assertEquals(review, store.read().orElseThrow().completionReview(),
                    "the header holds the recorded completion review");
            verify(locks);
        }
    }
}
