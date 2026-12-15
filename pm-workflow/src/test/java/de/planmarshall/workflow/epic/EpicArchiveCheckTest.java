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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.CompletionReview;
import de.planmarshall.core.store.EpicHeader.Lifecycle;
import de.planmarshall.core.store.EpicHeader.TerminalReason;
import de.planmarshall.core.store.EpicHeader.Verdict;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicRegisterItem;
import de.planmarshall.workflow.epic.EpicArchiveCheck.NotThrough;
import de.planmarshall.workflow.epic.EpicArchiveCheck.OpenItem;
import de.planmarshall.workflow.epic.EpicArchiveCheck.Refused;
import de.planmarshall.workflow.epic.EpicArchiveCheck.Request;
import de.planmarshall.workflow.epic.EpicArchiveCheck.Through;
import org.jspecify.annotations.Nullable;

/**
 * {@link EpicArchiveCheck} is {@code epic.check-through} (Model Work § An Epic's Actions): the guard refuses an ended
 * epic, and the five conditions hold the archive in turn while kept findings and watches are listed as carried.
 */
@EnableGeneratorController
@DisplayName("Epic archive check")
class EpicArchiveCheckTest {

    private static final Instant AT = Instant.parse("2026-12-15T09:00:00Z");

    private static EpicHeader header(Lifecycle lifecycle, CompletionReview review) {
        var epicId = "epic-" + Generators.integers(1000, 9999).next();
        return EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION)
                .epicId(epicId)
                .title("Epic " + epicId)
                .createdAt(AT)
                .sources(List.of())
                .workstreams(List.of())
                .parallelizationScope(2)
                .autoStart(false)
                .overlapMaxFiles(1)
                .lifecycle(lifecycle)
                .terminalReason(lifecycle == Lifecycle.TERMINAL ? TerminalReason.COMPLETED : null)
                .completionReview(review)
                .build();
    }

    private static EpicHeader activeCompleted() {
        return header(Lifecycle.ACTIVE, new CompletionReview(AT.plusSeconds(10), Verdict.COMPLETE));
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

    private static List<EpicQueueRow> endedRows() {
        return List.of(
                row("plan-shipped", EpicQueueRow.Status.MERGED, AT),
                row("plan-ended", EpicQueueRow.Status.CANCELLED, AT));
    }

    private static EpicRegisterItem finding(String itemId, EpicRegisterItem.Register register,
            EpicRegisterItem.State state, @Nullable String dropReason) {
        return EpicRegisterItem.builder()
                .formatVersion(EpicRegisterItem.FORMAT_VERSION)
                .itemId(itemId)
                .register(register)
                .statement("A statement of the finding or watch")
                .rules(List.of("rule-a"))
                .origin(new EpicRegisterItem.Origin(EpicRegisterItem.OriginKind.OBSERVATION, null))
                .state(state)
                .dropReason(dropReason)
                .trigger(register == EpicRegisterItem.Register.WATCHES
                        ? new EpicRegisterItem.Trigger(EpicRegisterItem.TriggerKind.LANDING, null, List.of())
                        : null)
                .promotedTo(null)
                .openedAt(AT)
                .updatedAt(AT)
                .build();
    }

    private static Request passing() {
        return Request.builder()
                .header(activeCompleted())
                .machineTerminalReason(null)
                .rows(endedRows())
                .registers(List.of())
                .ledgerLanded(true)
                .build();
    }

    private static NotThrough notThrough(Request request) {
        var result = new EpicArchiveCheck().check(request);
        return assertInstanceOf(NotThrough.class, result, "the archive check answers not through");
    }

    @Nested
    @DisplayName("The guard")
    class Guard {

        @Test
        @DisplayName("refuses a terminal and a released epic and offers the active one")
        void refusesEndedEpics() {
            var check = new EpicArchiveCheck();
            var terminal = check.check(Request.builder().header(header(Lifecycle.TERMINAL,
                    new CompletionReview(AT, Verdict.COMPLETE))).machineTerminalReason(null)
                    .rows(endedRows()).registers(List.of()).ledgerLanded(true).build());
            var released = check.check(Request.builder().header(activeCompleted())
                    .machineTerminalReason("released").rows(endedRows()).registers(List.of())
                    .ledgerLanded(true).build());
            var active = check.check(passing());

            assertAll("the act guard",
                    () -> assertInstanceOf(Refused.class, terminal, "a terminal epic refuses the archive"),
                    () -> assertEquals(EpicActGuard.ACT_NOT_AVAILABLE, ((Refused) terminal).refusal(),
                            "the terminal refusal is act_not_available"),
                    () -> assertInstanceOf(Refused.class, released, "a released epic refuses the archive"),
                    () -> assertEquals(EpicActGuard.ACT_NOT_AVAILABLE, ((Refused) released).refusal(),
                            "the released refusal is act_not_available"),
                    () -> assertInstanceOf(Through.class, active, "an active epic passes the check"));
        }
    }

    @Nested
    @DisplayName("The five conditions")
    class Conditions {

        @Test
        @DisplayName("a passing control answers through with its carried lists")
        void passingControl() {
            var kept = finding("EI-1", EpicRegisterItem.Register.FINDINGS, EpicRegisterItem.State.KEPT, null);
            var watch = finding("EI-2", EpicRegisterItem.Register.WATCHES, EpicRegisterItem.State.KEPT, null);
            var request = Request.builder().header(activeCompleted()).rows(endedRows())
                    .registers(List.of(kept, watch)).ledgerLanded(true).build();

            var result = assertInstanceOf(Through.class, new EpicArchiveCheck().check(request),
                    "all five conditions hold so the archive passes");

            assertAll("the carried items",
                    () -> assertEquals(List.of(kept), result.keptFindings(), "the kept finding is carried"),
                    () -> assertEquals(List.of(watch), result.watches(), "the watch is carried"));
        }

        @Test
        @DisplayName("a running, pausing or paused plan holds it")
        void runningPlanHolds() {
            for (var status : List.of(EpicQueueRow.Status.RUNNING, EpicQueueRow.Status.PAUSING,
                    EpicQueueRow.Status.PAUSED)) {
                var request = Request.builder().header(activeCompleted())
                        .rows(List.of(row("plan-live", status, AT))).registers(List.of())
                        .ledgerLanded(true).build();
                var result = notThrough(request);
                assertTrue(result.open().stream().anyMatch(item ->
                                item.condition().equals(EpicArchiveCheck.PLAN_RUNNING)),
                        "a live plan holds the archive with plan_running for " + status.wireName());
            }
        }

        @Test
        @DisplayName("a row not shipped or ended holds it")
        void liveRowHolds() {
            var request = Request.builder().header(activeCompleted())
                    .rows(List.of(row("plan-staged", EpicQueueRow.Status.STAGED, AT))).registers(List.of())
                    .ledgerLanded(true).build();

            var result = notThrough(request);

            assertTrue(result.open().stream().anyMatch(item ->
                            item.condition().equals(EpicArchiveCheck.ROW_NOT_TERMINAL)
                                    && item.detail().equals("plan-staged")),
                    "a staged row holds the archive with row_not_terminal");
        }

        @Test
        @DisplayName("an open finding holds it and is not carried")
        void openFindingHolds() {
            var open = finding("EI-3", EpicRegisterItem.Register.FINDINGS, EpicRegisterItem.State.OPEN, null);
            var kept = finding("EI-4", EpicRegisterItem.Register.FINDINGS, EpicRegisterItem.State.KEPT, null);
            var request = Request.builder().header(activeCompleted()).rows(endedRows())
                    .registers(List.of(open, kept)).ledgerLanded(true).build();

            var result = notThrough(request);

            assertAll("the open finding",
                    () -> assertTrue(result.open().stream().anyMatch(item ->
                                    item.condition().equals(EpicArchiveCheck.OPEN_FINDING)
                                            && item.detail().equals("EI-3")),
                            "the open finding holds the archive"),
                    () -> assertEquals(List.of(kept), result.keptFindings(),
                            "only the kept finding is carried"));
        }

        @Test
        @DisplayName("an unlanded ledger holds it")
        void unlandedLedgerHolds() {
            var request = Request.builder().header(activeCompleted()).rows(endedRows())
                    .registers(List.of()).ledgerLanded(false).build();

            var result = notThrough(request);

            assertTrue(result.open().stream().anyMatch(item ->
                            item.condition().equals(EpicArchiveCheck.LEDGER_UNLANDED)),
                    "the unlanded ledger holds the archive");
        }

        @Test
        @DisplayName("a missing completion review or a continue verdict holds it")
        void completionReviewHolds() {
            var missing = Request.builder().header(header(Lifecycle.ACTIVE, null)).rows(endedRows())
                    .registers(List.of()).ledgerLanded(true).build();
            var continued = Request.builder().header(header(Lifecycle.ACTIVE,
                    new CompletionReview(AT.plusSeconds(10), Verdict.CONTINUE))).rows(endedRows())
                    .registers(List.of()).ledgerLanded(true).build();

            assertAll("the completion review condition",
                    () -> assertTrue(notThrough(missing).open().stream().anyMatch(item ->
                                    item.condition().equals(EpicArchiveCheck.COMPLETION_REVIEW_PENDING)),
                            "no completion review holds the archive"),
                    () -> assertTrue(notThrough(continued).open().stream().anyMatch(item ->
                                    item.condition().equals(EpicArchiveCheck.COMPLETION_REVIEW_PENDING)),
                            "a continue review is no completion"));
        }

        @Test
        @DisplayName("each open item names the condition and the thing leading to it")
        void openItemNamesWhatIsOpen() {
            var request = Request.builder().header(activeCompleted())
                    .rows(List.of(row("plan-live", EpicQueueRow.Status.RUNNING, AT))).registers(List.of())
                    .ledgerLanded(false).build();

            var result = notThrough(request);

            assertAll("the open items",
                    () -> assertTrue(result.open().stream().map(OpenItem::condition)
                                    .toList().containsAll(List.of(EpicArchiveCheck.PLAN_RUNNING,
                                            EpicArchiveCheck.ROW_NOT_TERMINAL, EpicArchiveCheck.LEDGER_UNLANDED)),
                            "every failing condition has its item"),
                    () -> assertTrue(result.open().stream().anyMatch(item ->
                                    item.condition().equals(EpicArchiveCheck.LEDGER_UNLANDED)),
                            "the ledger item is present"));
        }
    }
}
