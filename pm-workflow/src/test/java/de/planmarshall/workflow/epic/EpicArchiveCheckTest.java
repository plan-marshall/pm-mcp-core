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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.CompletionReview;
import de.planmarshall.core.store.EpicHeader.Lifecycle;
import de.planmarshall.core.store.EpicHeader.TerminalReason;
import de.planmarshall.core.store.EpicHeader.Verdict;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicRegisterItem;
import de.planmarshall.core.store.EpicRegisterItem.Origin;
import de.planmarshall.core.store.EpicRegisterItem.OriginKind;
import de.planmarshall.core.store.EpicRegisterItem.Register;
import de.planmarshall.core.store.EpicRegisterItem.State;
import de.planmarshall.core.store.EpicRegisterItem.Trigger;
import de.planmarshall.core.store.EpicRegisterItem.TriggerKind;
import de.planmarshall.core.store.EpicRegisterStore;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.workflow.epic.EpicArchiveCheck.CompletionReviewPending;
import de.planmarshall.workflow.epic.EpicArchiveCheck.NotThrough;
import de.planmarshall.workflow.epic.EpicArchiveCheck.OpenItem;
import de.planmarshall.workflow.epic.EpicArchiveCheck.Refused;
import de.planmarshall.workflow.epic.EpicArchiveCheck.Request;
import de.planmarshall.workflow.epic.EpicArchiveCheck.Through;
import de.planmarshall.workflow.task.PlanActRefusal;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * {@link EpicArchiveCheck} is {@code epic.check-through} (Model Work § An Epic's Actions): the guard refuses an ended
 * epic, and the five conditions hold the archive in turn while kept findings and watches are listed as carried.
 */
@EnableGeneratorController
@DisplayName("Epic archive check")
class EpicArchiveCheckTest {

    private static final Instant AT = Instant.parse("2026-12-15T09:00:00Z");
    private static final String PROJECT = "project-a";

    @TempDir
    Path base;

    static Stream<EpicQueueRow.Status> runningStatuses() {
        return Arrays.stream(EpicQueueRow.Status.values())
                .filter(EpicQueueRow.Status::countsTowardParallelizationScope);
    }

    private static EpicHeader header(Lifecycle lifecycle, @Nullable CompletionReview review) {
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

    private EpicRegisterStore newRegister() throws IOException {
        var epicId = "epic-register";
        var directory = base.resolve("epics").resolve(epicId);
        Files.createDirectories(directory);
        LockManager locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
        replay(locks);
        return new EpicRegisterStore(directory, LockKey.epic(base, PROJECT, epicId), locks);
    }

    private static EpicRegisterItem open(EpicRegisterStore store, Register register) {
        return store.open(register, "A statement of the finding or watch", List.of("rule-a"),
                new Origin(OriginKind.OBSERVATION, null),
                register == Register.WATCHES ? new Trigger(TriggerKind.LANDING, null, List.of()) : null,
                AT, event -> {
                });
    }

    private static EpicRegisterItem keep(EpicRegisterStore store, EpicRegisterItem item) {
        var kept = EpicRegisterItem.builder()
                .formatVersion(item.formatVersion())
                .itemId(item.itemId())
                .register(item.register())
                .statement(item.statement())
                .rules(item.rules())
                .origin(item.origin())
                .state(State.KEPT)
                .dropReason(null)
                .trigger(item.trigger())
                .promotedTo(null)
                .openedAt(item.openedAt())
                .updatedAt(AT.plusSeconds(1))
                .build();
        store.change(kept, event -> {
        });
        return kept;
    }

    private Request passing() throws IOException {
        return Request.builder()
                .header(activeCompleted())
                .machineTerminalReason(null)
                .rows(endedRows())
                .register(newRegister())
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
        @DisplayName("refuses a terminal and a released epic with epic_ended and offers the active one")
        void refusesEndedEpics() throws Exception {
            var check = new EpicArchiveCheck();
            var register = newRegister();
            var terminal = check.check(Request.builder().header(header(Lifecycle.TERMINAL,
                    new CompletionReview(AT, Verdict.COMPLETE))).machineTerminalReason(null)
                    .rows(endedRows()).register(register).ledgerLanded(true).build());
            var released = check.check(Request.builder().header(activeCompleted())
                    .machineTerminalReason("released").rows(endedRows()).register(register)
                    .ledgerLanded(true).build());
            var active = check.check(passing());

            assertAll("the act guard",
                    () -> assertInstanceOf(Refused.class, terminal, "a terminal epic refuses the archive"),
                    () -> assertEquals(PlanActRefusal.EPIC_ENDED.wireName(), ((Refused) terminal).refusal(),
                            "the terminal refusal is epic_ended"),
                    () -> assertInstanceOf(Refused.class, released, "a released epic refuses the archive"),
                    () -> assertEquals(PlanActRefusal.EPIC_ENDED.wireName(), ((Refused) released).refusal(),
                            "the released refusal is epic_ended"),
                    () -> assertInstanceOf(Through.class, active, "an active epic passes the check"));
        }

        @Test
        @DisplayName("a released project refuses the archive with project_released before epic_ended")
        void refusesReleasedProject() throws Exception {
            var check = new EpicArchiveCheck();
            var register = newRegister();
            var active = check.check(Request.builder().header(activeCompleted()).projectReleased(true)
                    .rows(endedRows()).register(register).ledgerLanded(true).build());
            var terminal = check.check(Request.builder().header(header(Lifecycle.TERMINAL,
                    new CompletionReview(AT, Verdict.COMPLETE))).projectReleased(true)
                    .rows(endedRows()).register(register).ledgerLanded(true).build());

            assertAll("the released project guard",
                    () -> assertInstanceOf(Refused.class, active, "an active epic of a released project is refused"),
                    () -> assertEquals(PlanActRefusal.PROJECT_RELEASED.wireName(), ((Refused) active).refusal(),
                            "the active epic refusal is project_released"),
                    () -> assertInstanceOf(Refused.class, terminal, "a terminal epic of a released project is refused"),
                    () -> assertEquals(PlanActRefusal.PROJECT_RELEASED.wireName(), ((Refused) terminal).refusal(),
                            "the terminal epic refusal is project_released"));
        }
    }

    @Nested
    @DisplayName("The five conditions")
    class Conditions {

        @Test
        @DisplayName("a passing control answers through with its carried lists")
        void passingControl() throws Exception {
            var register = newRegister();
            var kept = keep(register, open(register, Register.FINDINGS));
            var watch = open(register, Register.WATCHES);
            var openWatch = keep(register, open(register, Register.WATCHES));
            var request = Request.builder().header(activeCompleted()).rows(endedRows())
                    .register(register).ledgerLanded(true).build();

            var result = assertInstanceOf(Through.class, new EpicArchiveCheck().check(request),
                    "all five conditions hold so the archive passes");

            assertAll("the carried items",
                    () -> assertEquals(List.of(kept), result.keptFindings(), "the kept finding is carried"),
                    () -> assertEquals(List.of(watch, openWatch), result.watches(),
                            "the watches are carried whatever their state"));
        }

        @ParameterizedTest(name = "running status {0} holds the archive")
        @MethodSource("de.planmarshall.workflow.epic.EpicArchiveCheckTest#runningStatuses")
        @DisplayName("a running, pausing or paused plan holds it")
        void runningPlanHolds(EpicQueueRow.Status status) throws Exception {
            var request = Request.builder().header(activeCompleted())
                    .rows(List.of(row("plan-live", status, AT))).register(newRegister())
                    .ledgerLanded(true).build();
            var result = notThrough(request);
            assertTrue(result.open().stream().anyMatch(item ->
                            EpicArchiveCheck.PLAN_RUNNING.equals(item.condition())
                                    && "plan-live".equals(item.detail())),
                    "a live plan holds the archive with plan_running for " + status.wireName());
        }

        @Test
        @DisplayName("a row not shipped or ended holds it")
        void liveRowHolds() throws Exception {
            var request = Request.builder().header(activeCompleted())
                    .rows(List.of(row("plan-staged", EpicQueueRow.Status.STAGED, AT))).register(newRegister())
                    .ledgerLanded(true).build();

            var result = notThrough(request);

            assertTrue(result.open().stream().anyMatch(item ->
                            EpicArchiveCheck.ROW_NOT_TERMINAL.equals(item.condition())
                                    && "plan-staged".equals(item.detail())),
                    "a staged row holds the archive with row_not_terminal");
        }

        @Test
        @DisplayName("an open finding holds it and is not carried")
        void openFindingHolds() throws Exception {
            var register = newRegister();
            var open = open(register, Register.FINDINGS);
            var kept = keep(register, open(register, Register.FINDINGS));
            var request = Request.builder().header(activeCompleted()).rows(endedRows())
                    .register(register).ledgerLanded(true).build();

            var result = notThrough(request);

            assertAll("the open finding",
                    () -> assertTrue(result.open().stream().anyMatch(item ->
                                    EpicArchiveCheck.OPEN_FINDING.equals(item.condition())
                                            && item.detail().equals(open.itemId())),
                            "the open finding holds the archive"),
                    () -> assertEquals(List.of(kept), result.keptFindings(),
                            "only the kept finding is carried"));
        }

        @Test
        @DisplayName("an unlanded ledger holds it")
        void unlandedLedgerHolds() throws Exception {
            var request = Request.builder().header(activeCompleted()).rows(endedRows())
                    .register(newRegister()).ledgerLanded(false).build();

            var result = notThrough(request);

            assertTrue(result.open().stream().anyMatch(item ->
                            EpicArchiveCheck.LEDGER_UNLANDED.equals(item.condition())
                                    && "ledger".equals(item.detail())),
                    "the unlanded ledger holds the archive");
        }

        @Test
        @DisplayName("a missing completion review answers completion_review_pending before not_through")
        void completionReviewPending() throws Exception {
            var register = newRegister();
            var kept = keep(register, open(register, Register.FINDINGS));
            var watch = open(register, Register.WATCHES);
            var missing = Request.builder().header(header(Lifecycle.ACTIVE, null)).rows(endedRows())
                    .register(register).ledgerLanded(true).build();
            var continued = Request.builder().header(header(Lifecycle.ACTIVE,
                    new CompletionReview(AT.plusSeconds(10), Verdict.CONTINUE))).rows(endedRows())
                    .register(register).ledgerLanded(true).build();

            var pending = assertInstanceOf(CompletionReviewPending.class, new EpicArchiveCheck().check(missing),
                    "no completion review answers its own result");
            var pendingContinue = assertInstanceOf(CompletionReviewPending.class, new EpicArchiveCheck().check(continued),
                    "a continue review is no completion either");

            assertAll("the completion review pending result",
                    () -> assertTrue(pending.open().stream().anyMatch(item ->
                                    EpicArchiveCheck.COMPLETION_REVIEW_PENDING.equals(item.condition())),
                            "the open list names the missing review"),
                    () -> assertTrue(pendingContinue.open().stream().anyMatch(item ->
                                    EpicArchiveCheck.COMPLETION_REVIEW_PENDING.equals(item.condition())),
                            "the continue review is named as pending"),
                    () -> assertEquals(List.of(kept), pending.keptFindings(), "the kept finding is carried"),
                    () -> assertEquals(List.of(watch), pending.watches(), "the watch is carried"));
        }

        @Test
        @DisplayName("a missing completion review carries what else is open with it")
        void completionReviewPendingCarriesOtherOpen() throws Exception {
            var register = newRegister();
            var open = open(register, Register.FINDINGS);
            var missingWithFinding = Request.builder().header(header(Lifecycle.ACTIVE, null)).rows(endedRows())
                    .register(register).ledgerLanded(true).build();

            var pending = assertInstanceOf(CompletionReviewPending.class,
                    new EpicArchiveCheck().check(missingWithFinding), "the missing review answers its result");

            assertAll("what else is open goes along",
                    () -> assertTrue(pending.open().stream().anyMatch(item ->
                                    EpicArchiveCheck.COMPLETION_REVIEW_PENDING.equals(item.condition())),
                            "the pending review stays listed"),
                    () -> assertTrue(pending.open().stream().anyMatch(item ->
                                    EpicArchiveCheck.OPEN_FINDING.equals(item.condition())
                                            && item.detail().equals(open.itemId())),
                            "the open finding travels beside it"));
        }

        @Test
        @DisplayName("with the review done a finding open holds it not_through")
        void completionDoneWithAnOpenFindingIsNotThrough() throws Exception {
            var register = newRegister();
            var open = open(register, Register.FINDINGS);
            var request = Request.builder().header(activeCompleted()).rows(endedRows())
                    .register(register).ledgerLanded(true).build();

            var result = notThrough(request);

            assertAll("the completion review done keeps not_through",
                    () -> assertTrue(result.open().stream().anyMatch(item ->
                                    EpicArchiveCheck.OPEN_FINDING.equals(item.condition())
                                            && item.detail().equals(open.itemId())),
                            "the open finding holds the archive"),
                    () -> assertTrue(result.open().stream().noneMatch(item ->
                                    EpicArchiveCheck.COMPLETION_REVIEW_PENDING.equals(item.condition())),
                            "no pending review is listed"));
        }

        @Test
        @DisplayName("an unreadable register line holds the archive")
        void unreadableRegisterHolds() throws Exception {
            var register = newRegister();
            open(register, Register.WATCHES);
            Files.writeString(register.store(), "{not-json}\n", StandardOpenOption.APPEND);
            var request = Request.builder().header(activeCompleted()).rows(endedRows())
                    .register(register).ledgerLanded(true).build();

            var result = notThrough(request);

            assertTrue(result.open().stream().anyMatch(item ->
                            EpicArchiveCheck.UNREADABLE_REGISTER.equals(item.condition())
                                    && "register.jsonl".equals(item.detail())),
                    "an unreadable register line holds the archive");
        }

        @Test
        @DisplayName("each open item names the condition and the thing leading to it")
        void openItemNamesWhatIsOpen() throws Exception {
            var request = Request.builder().header(activeCompleted())
                    .rows(List.of(row("plan-live", EpicQueueRow.Status.RUNNING, AT))).register(newRegister())
                    .ledgerLanded(false).build();

            var result = notThrough(request);

            assertAll("the open items",
                    () -> assertTrue(result.open().stream().map(OpenItem::condition)
                                    .toList().containsAll(List.of(EpicArchiveCheck.PLAN_RUNNING,
                                    EpicArchiveCheck.ROW_NOT_TERMINAL, EpicArchiveCheck.LEDGER_UNLANDED)),
                            "every failing condition has its item"),
                    () -> assertTrue(result.open().stream().anyMatch(item ->
                                    EpicArchiveCheck.LEDGER_UNLANDED.equals(item.condition())
                                            && "ledger".equals(item.detail())),
                            "the ledger item names the ledger"),
                    () -> assertTrue(result.open().stream().anyMatch(item ->
                                    EpicArchiveCheck.PLAN_RUNNING.equals(item.condition())
                                            && "plan-live".equals(item.detail())),
                            "the running item names the plan"));
        }
    }
}
