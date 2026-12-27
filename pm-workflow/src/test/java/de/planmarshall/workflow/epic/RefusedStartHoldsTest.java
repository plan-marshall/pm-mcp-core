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
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.workflow.epic.EpicNextWork.RunRequest;
import de.planmarshall.workflow.epic.EpicReconciliation.Pass;
import de.planmarshall.workflow.primitive.StartGate;
import de.planmarshall.workflow.task.TestLocks;

@EnableGeneratorController
@DisplayName("The hold of a row whose start was refused")
class RefusedStartHoldsTest {

    // a fixed instant, only ever compared with itself and its offsets; the section, the done-when text and the
    // channel "cli" below are fixture values of the row and pass grammar
    private static final Instant AT = Instant.parse("2026-12-27T09:00:00Z");
    private static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);

    @TempDir
    Path base;

    private String projectId;
    private String epicId;
    private String planId;
    private EpicQueueStore queue;
    private RefusedStartHolds holds;
    private EpicReconciliation reconciliation;
    private EpicNextWork nextWork;
    private ReportSink reports;

    @BeforeEach
    void setUp() throws IOException {
        var suffix = Generators.integers(1_000, 999_999).next();
        projectId = "project-" + suffix;
        epicId = "epic-" + suffix;
        planId = "plan-" + suffix;
        var ledgerDirectory = base.resolve("ledger").resolve(epicId);
        Files.createDirectories(ledgerDirectory);
        var locks = new TestLocks();
        var epicScope = JournalScope.epic(base, projectId, epicId);
        var lessonScope = JournalScope.lessons(base, projectId);
        Files.createDirectories(lessonScope.pathBase());
        queue = new EpicQueueStore(ledgerDirectory, epicScope.lockKey(), locks);
        holds = new RefusedStartHolds(ledgerDirectory, epicScope, locks);
        AuditSink audit = createMock(AuditSink.class);
        replay(audit);
        reconciliation = new EpicReconciliation(ledgerDirectory, epicScope, lessonScope, locks, audit, CLOCK);
        reports = createMock(ReportSink.class);
        replay(reports);
        nextWork = new EpicNextWork(projectId, epicId, reports, Map.of());
    }

    private EpicQueueRow createRow(String rowPlanId, EpicQueueRow.Status status) {
        return queue.create(position -> EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION).planId(rowPlanId).ordinal("PLAN-" + rowPlanId)
                .position(position).status(status).prerequisites(List.of())
                .declaredSurface(new EpicQueueRow.DeclaredSurface(List.of(rowPlanId + ".java"), List.of()))
                .specSection("surface-check").doneWhen("the row is started by the epic")
                .stagedAt(AT.minusSeconds(60)).updatedAt(AT.minusSeconds(60)).build());
    }

    private EpicQueueRow stored(String rowPlanId) {
        return queue.read(rowPlanId).orElseThrow();
    }

    private EpicReconciliation.Result pass(RefusedStartHolds.StartCheck check, Instant at) {
        return reconciliation.run(Pass.builder().landingFacts(_ -> Optional.empty()).handedBack(Map.of())
                .endedPlans(Map.of()).activities(Map.of()).at(at).startCheck(check).build());
    }

    private List<String> runAndNameTheStarted() {
        var header = EpicHeader.builder().formatVersion(EpicHeader.FORMAT_VERSION).epicId(epicId)
                .title("Epic " + epicId).createdAt(AT).sources(List.of()).workstreams(List.of())
                .parallelizationScope(2).autoStart(true).overlapMaxFiles(1).lifecycle(EpicHeader.Lifecycle.ACTIVE)
                .build();
        var decision = nextWork.run(RunRequest.builder().header(header).settings(new EpicSettings(2, true, 1))
                .rows(queue.list().rows()).duplicatePositions(List.of())
                .launchFacts(EpicLaunchability.Facts.builder().build()).declaredSurfaces(Map.of())
                .footprints(Map.of()).at(AT).channel("cli").build());
        return decision.started().stream().map(EpicAdmission.Admitted::planId).toList();
    }

    @Nested
    @DisplayName("The report of a refused start")
    class Report {

        // The reasons are the contract of the start gate and of the row read.
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"config_invalid", "plan_id_taken", "machine_not_onboarded", "project_not_ready",
                "row_not_launchable", "spec_unreadable"})
        @DisplayName("holds the row with the refusal's reason, and the next run does not start it")
        void refusedStartIsHeldWithItsReason(String reason) {
            createRow(planId, EpicQueueRow.Status.STAGED);
            var first = runAndNameTheStarted();

            var held = nextWork.startRefused(planId, reason, AT, holds);
            var next = runAndNameTheStarted();

            assertAll("the refused start",
                    () -> assertEquals(List.of(planId), first, "the row is started by the first run"),
                    () -> assertEquals(Optional.of(new EpicQueueRow.Held(reason, AT)), held,
                            "the report answers the hold it wrote"),
                    () -> assertEquals(new EpicQueueRow.Held(reason, AT), stored(planId).held(),
                            "the row is held with the gate's reason"),
                    () -> assertEquals(List.of(), next, "a held row is not started again"));
            verify(reports);
        }

        @Test
        @DisplayName("writes nothing for a start refused while the project is being released; the row is offered again")
        void releaseRefusalIsNotHeld() {
            var row = createRow(planId, EpicQueueRow.Status.STAGED);
            runAndNameTheStarted();

            var held = nextWork.startRefused(planId, StartGate.LIFECYCLE_CLOSED, AT, holds);

            assertAll("the refusal of a release",
                    () -> assertEquals(Optional.empty(), held, "no hold is written for a release"),
                    () -> assertEquals(row, stored(planId), "the row is not written at all"),
                    () -> assertEquals(List.of(planId), runAndNameTheStarted(), "the row is offered again"));
        }

        @Test
        @DisplayName("control: a start that failed without a refusal is offered again and not held")
        void failedStartIsOfferedAgain() {
            var row = createRow(planId, EpicQueueRow.Status.STAGED);
            runAndNameTheStarted();

            nextWork.startFailed(planId);

            assertAll("the failed start",
                    () -> assertEquals(row, stored(planId), "a failed start writes no hold"),
                    () -> assertEquals(List.of(planId), runAndNameTheStarted(), "the row is offered again"));
        }

        @Test
        @DisplayName("writes nothing for a reason that is no refusal of a start")
        void unknownReasonIsNotHeld() {
            var row = createRow(planId, EpicQueueRow.Status.STAGED);

            var held = holds.refused(planId, "reason_" + Generators.letterStrings(4, 8).next().toLowerCase(), AT);

            assertAll("a reason outside the list",
                    () -> assertEquals(Optional.empty(), held, "no hold is answered for the reason"),
                    () -> assertEquals(row, stored(planId), "the row is left as it is"));
        }

        @Test
        @DisplayName("keeps the hold a row has already, and holds no row that is missing")
        void heldRowKeepsItsHold() {
            var operator = new EpicQueueRow.Held(EpicEndedPlanReaction.PREREQUISITE_ENDED, AT.minusSeconds(30));
            var row = createRow(planId, EpicQueueRow.Status.STAGED).withHeld(operator, AT.minusSeconds(30));
            queue.replace(row);

            var held = holds.refused(planId, StartGate.CONFIG_INVALID, AT);
            var missing = holds.refused("missing-" + planId, StartGate.CONFIG_INVALID, AT);

            assertAll("a row that is held already",
                    () -> assertEquals(Optional.empty(), held, "the second hold is not written"),
                    () -> assertEquals(row, stored(planId), "the first hold is kept unchanged"),
                    () -> assertEquals(Optional.empty(), missing, "a missing row is not held"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = EpicQueueRow.Status.class, names = {"RUNNING", "MERGED", "CANCELLED"})
        @DisplayName("holds no row that is staged no longer")
        void startedRowIsNotHeld(EpicQueueRow.Status status) {
            var row = createRow(planId, status);

            var held = holds.refused(planId, StartGate.CONFIG_INVALID, AT);

            assertAll("a row that is not staged",
                    () -> assertEquals(Optional.empty(), held, "no hold is written for the row"),
                    () -> assertEquals(row, stored(planId), "the row stays as it was"));
        }

        @Test
        @DisplayName("names every reason of the start gate but the one of a release")
        void reasonsFollowTheStartGate() {
            var ofTheGate = new HashSet<String>();
            Arrays.stream(StartGate.class.getDeclaredFields())
                    .filter(field -> Modifier.isStatic(field.getModifiers()) && field.getType() == String.class)
                    .forEach(field -> ofTheGate.add(constant(field)));
            ofTheGate.remove(StartGate.LIFECYCLE_CLOSED);
            ofTheGate.addAll(Set.of(EpicRowSourceRead.ROW_UNKNOWN, EpicRowSourceRead.ROW_NOT_LAUNCHABLE,
                    EpicRowSourceRead.SPEC_UNREADABLE));

            assertAll("the reasons a row is held with",
                    () -> assertEquals(ofTheGate, RefusedStartHolds.REASONS, "the list is the start gate's own"),
                    () -> assertEquals(StartGate.LIFECYCLE_CLOSED, RefusedStartHolds.LIFECYCLE_CLOSED,
                            "the release's reason is the gate's"),
                    () -> assertFalse(RefusedStartHolds.REASONS.contains(EpicEndedPlanReaction.PREREQUISITE_ENDED),
                            "an ended prerequisite is no refused start"));
        }

        private static String constant(java.lang.reflect.Field field) {
            try {
                return (String) field.get(null);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    @Nested
    @DisplayName("The re-check of a run")
    class Recheck {

        @Test
        @DisplayName("neither starts nor writes the row while its reason holds, and lifts and starts it once it is gone")
        void heldWhileRefusedAndStartedAfterwards() {
            createRow(planId, EpicQueueRow.Status.STAGED);
            runAndNameTheStarted();
            nextWork.startRefused(planId, StartGate.CONFIG_INVALID, AT, holds);
            var heldRow = stored(planId);

            var standing = pass(_ -> Optional.of(StartGate.CONFIG_INVALID), AT.plusSeconds(10));
            var rowWhileRefused = stored(planId);
            var startedWhileRefused = runAndNameTheStarted();
            var gone = pass(_ -> Optional.empty(), AT.plusSeconds(20));
            var startedAfterwards = runAndNameTheStarted();

            assertAll("the hold of a refused start over two runs",
                    () -> assertEquals(heldRow, rowWhileRefused, "the row is not written while refused"),
                    () -> assertEquals(List.of(), standing.holdsLifted(), "no hold is lifted while refused"),
                    () -> assertFalse(standing.reconciled(), "a standing hold is no write of the pass"),
                    () -> assertEquals(List.of(), startedWhileRefused, "the row is not started while refused"),
                    () -> assertEquals(List.of(planId), gone.holdsLifted(), "the pass names the lifted hold"),
                    () -> assertNull(stored(planId).held(), "the hold ends with its reason"),
                    () -> assertEquals(AT.plusSeconds(20), stored(planId).updatedAt(), "the lift carries the instant of its pass"),
                    () -> assertEquals(List.of(planId), startedAfterwards, "the same run starts the row"));
        }

        @Test
        @DisplayName("asks about the row without its hold, so a held row does not answer its own hold")
        void theCheckSeesTheRowWithoutItsHold() {
            createRow(planId, EpicQueueRow.Status.STAGED);
            holds.refused(planId, StartGate.CONFIG_INVALID, AT);
            var heldRow = stored(planId);
            var other = "other-" + planId;
            createRow(other, EpicQueueRow.Status.STAGED);
            holds.refused(other, EpicRowSourceRead.ROW_NOT_LAUNCHABLE, AT);
            // the launchability of a row: a held row is never launchable, whatever lies behind its hold
            RefusedStartHolds.StartCheck asLaunchabilityAnswers = row -> {
                if (row.held() != null) {
                    return Optional.of(EpicRowSourceRead.ROW_NOT_LAUNCHABLE);
                }
                return row.planId().equals(planId) ? Optional.of(StartGate.CONFIG_INVALID) : Optional.empty();
            };

            var result = pass(asLaunchabilityAnswers, AT.plusSeconds(10));

            assertAll("the check over the row without its hold",
                    () -> assertEquals(heldRow, stored(planId), "the still refused row is not written"),
                    () -> assertEquals(List.of(other), result.holdsLifted(), "only the launchable row is lifted"),
                    () -> assertNull(stored(other).held(), "the hold of the launchable row ended"));
        }

        @Test
        @DisplayName("takes the start back also when the hold cannot be written, so the row is offered again")
        void aFailedHoldWriteStillTakesTheStartBack() throws IOException {
            createRow(planId, EpicQueueRow.Status.STAGED);
            var file = base.resolve("ledger").resolve(epicId).resolve("queue").resolve(planId + ".json");
            var row = Files.readAllBytes(file);
            runAndNameTheStarted();
            // not a row document: the strict reader refuses it
            Files.writeString(file, "{ no row");

            assertThrows(StoreRefusal.class, () -> nextWork.startRefused(planId, StartGate.CONFIG_INVALID, AT, holds),
                    "the unreadable row refuses the hold");
            Files.write(file, row);

            assertEquals(List.of(planId), runAndNameTheStarted(), "the row counts as running no longer");
        }

        @Test
        @DisplayName("lifts a hold whose start is refused for another reason by now, so the new reason is recorded")
        void anotherRefusalLiftsTheHold() {
            createRow(planId, EpicQueueRow.Status.STAGED);
            holds.refused(planId, StartGate.CONFIG_INVALID, AT);

            var result = pass(_ -> Optional.of(StartGate.PROJECT_NOT_READY), AT.plusSeconds(10));

            assertEquals(List.of(planId), result.holdsLifted(), "the old reason holds no longer");
        }

        @Test
        @DisplayName("control: a row held for an ended prerequisite is neither asked about nor touched")
        void prerequisiteHoldIsNotTouched() {
            var ended = "ended-" + planId;
            createRow(ended, EpicQueueRow.Status.CANCELLED);
            var dependant = createRow(planId, EpicQueueRow.Status.STAGED)
                    .withStaging(List.of(ended),
                            new EpicQueueRow.DeclaredSurface(List.of(planId + ".java"), List.of()),
                            AT.minusSeconds(60))
                    .withHeld(new EpicQueueRow.Held(EpicEndedPlanReaction.PREREQUISITE_ENDED, AT.minusSeconds(30)),
                            AT.minusSeconds(30));
            queue.replace(dependant);
            RefusedStartHolds.StartCheck check = createMock(RefusedStartHolds.StartCheck.class);
            replay(check);

            var result = pass(check, AT.plusSeconds(10));

            verify(check);
            assertAll("the hold of an ended prerequisite",
                    () -> assertEquals(dependant, stored(planId), "the dependant's row is unchanged"),
                    () -> assertEquals(List.of(), result.holdsLifted(), "no hold is named as lifted"),
                    () -> assertFalse(holds.retry(planId, AT.plusSeconds(20)), "retry lifts no such hold"));
        }

        @Test
        @DisplayName("lifts nothing when the caller asked nothing")
        void noCheckLeavesTheHold() {
            createRow(planId, EpicQueueRow.Status.STAGED);
            holds.refused(planId, StartGate.PLAN_ID_TAKEN, AT);
            var heldRow = stored(planId);

            var result = pass(null, AT.plusSeconds(10));

            assertAll("a pass without a check",
                    () -> assertEquals(heldRow, stored(planId), "the held row is unchanged"),
                    () -> assertEquals(List.of(), result.holdsLifted(), "the pass lifts no hold"));
        }
    }

    @Nested
    @DisplayName("The operator's act retry")
    class Retry {

        @Test
        @DisplayName("lifts the hold of a refused start, and the next run starts the row")
        void retryLiftsTheHold() {
            createRow(planId, EpicQueueRow.Status.STAGED);
            holds.refused(planId, StartGate.CONFIG_INVALID, AT);

            var lifted = holds.retry(planId, AT.plusSeconds(5));
            var again = holds.retry(planId, AT.plusSeconds(6));

            assertAll("the act retry",
                    () -> assertTrue(lifted, "the first retry lifts the hold"),
                    () -> assertFalse(again, "a second retry finds no hold"),
                    () -> assertNull(stored(planId).held(), "the row is held no longer"),
                    () -> assertTrue(RefusedStartHolds.REASONS.contains(StartGate.CONFIG_INVALID),
                            "the reason was one of a refused start"),
                    () -> assertEquals(List.of(planId), runAndNameTheStarted(), "the next run starts the row"),
                    () -> assertFalse(holds.retry("missing-" + planId, AT), "a missing row has no hold"));
        }
    }
}
