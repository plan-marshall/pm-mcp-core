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
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.isNull;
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


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.spi.EpicToldPort;
import de.planmarshall.core.store.EpicLinkage;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.MessageEvent;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * {@link EpicPlanFollow} is the single owner of the plan outcome and activity to row status table, and appends one
 * inbox record through the port for an orchestrated plan while a detached plan appends nothing (Model Work § The Epic
 * Is Told).
 */
@EnableGeneratorController
@DisplayName("Epic plan follow")
class EpicPlanFollowTest {

    private static final Instant AT = Instant.parse("2026-12-14T09:00:00Z");

    @TempDir
    Path base;

    private String projectId;
    private String epicId;
    private EpicQueueStore rows;

    @BeforeEach
    void setUp() throws IOException {
        var suffix = Generators.integers(1_000, 999_999).next();
        projectId = "project-" + suffix;
        epicId = "epic-" + suffix;
        var directory = base.resolve("epics").resolve(epicId);
        Files.createDirectories(directory);
        LockTransaction lock = LockDoubles.holdingEverything();
        LockManager locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(lock).anyTimes();
        replay(locks);
        rows = new EpicQueueStore(directory, LockKey.epic(base, projectId, epicId), locks);
    }

    private static String planId() {
        return "plan-" + Generators.integers(1_000, 999_999).next();
    }

    private EpicQueueRow createRow(String planId, EpicQueueRow.Status status) {
        return rows.create(position -> EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(planId)
                .ordinal("PLAN-" + planId)
                .position(position)
                .status(status)
                .prerequisites(List.of())
                .declaredSurface(new EpicQueueRow.DeclaredSurface(List.of("f.java"), List.of()))
                .specSection("surface-check")
                .doneWhen("the row follows the plan to its end")
                .stagedAt(AT)
                .updatedAt(AT)
                .build());
    }

    @Test
    @DisplayName("the completeness test derives the expected outcomes from the enum at run time")
    void completenessFromEnum() {
        for (var outcome : PlanOutcome.values()) {
            var status = EpicPlanFollow.statusFor(outcome);
            if (outcome == PlanOutcome.RELEASED) {
                assertTrue(status.isEmpty(), "released changes no queue row status");
            } else {
                assertTrue(status.isPresent(), "every outcome maps onto a row status: " + outcome.wireName());
            }
        }
    }

    @Test
    @DisplayName("every outcome maps onto its row status and released moves none")
    void outcomeMapping() {
        assertAll("the outcome table",
                () -> assertEquals(EpicQueueRow.Status.MERGED, EpicPlanFollow.statusFor(PlanOutcome.MERGED)
                        .orElseThrow(), "merged maps to merged"),
                () -> assertEquals(EpicQueueRow.Status.COMPLETED,
                        EpicPlanFollow.statusFor(PlanOutcome.NO_CHANGE).orElseThrow(),
                        "no_change maps to completed"),
                () -> assertEquals(EpicQueueRow.Status.ABANDONED,
                        EpicPlanFollow.statusFor(PlanOutcome.ABORTED).orElseThrow(),
                        "aborted maps to abandoned"),
                () -> assertEquals(EpicQueueRow.Status.ABANDONED,
                        EpicPlanFollow.statusFor(PlanOutcome.ABANDONED).orElseThrow(),
                        "abandoned maps to abandoned"),
                () -> assertEquals(EpicQueueRow.Status.CANCELLED,
                        EpicPlanFollow.statusFor(PlanOutcome.CANCELLED).orElseThrow(),
                        "cancelled maps to cancelled"),
                () -> assertEquals(EpicQueueRow.Status.RETURNED,
                        EpicPlanFollow.statusFor(PlanOutcome.RETURNED).orElseThrow(),
                        "returned maps to returned"),
                () -> assertEquals(EpicQueueRow.Status.HANDED_BACK,
                        EpicPlanFollow.statusFor(PlanOutcome.HANDED_BACK).orElseThrow(),
                        "handed back leaves the row handed_back"),
                () -> assertTrue(EpicPlanFollow.statusFor(PlanOutcome.RELEASED).isEmpty(),
                        "released moves no queue row status"));
    }

    @Test
    @DisplayName("activity maps onto the row status and a paused row counts toward the scope")
    void activityMapping() {
        assertAll("the activity table",
                () -> assertEquals(EpicQueueRow.Status.PAUSING,
                        EpicPlanFollow.statusFor(WorkflowStatus.Activity.PAUSING), "pausing maps to pausing"),
                () -> assertEquals(EpicQueueRow.Status.PAUSED,
                        EpicPlanFollow.statusFor(WorkflowStatus.Activity.PAUSED), "paused maps to paused"),
                () -> assertEquals(EpicQueueRow.Status.RUNNING,
                        EpicPlanFollow.statusFor(WorkflowStatus.Activity.RUNNING), "running maps to running"),
                () -> assertTrue(EpicQueueRow.Status.PAUSED.countsTowardParallelizationScope(),
                        "a paused row counts toward the scope"));
    }

    @Test
    @DisplayName("an orchestrated plan moves the row and appends its inbox record")
    void orchestratedAppendsAndMoves() {
        var planId = planId();
        createRow(planId, EpicQueueRow.Status.RUNNING);
        EpicToldPort port = createMock(EpicToldPort.class);
        expect(port.linkage(planId)).andReturn(EpicLinkage.State.ORCHESTRATED);
        expect(port.appendMessage(eq(AT), eq(new MessageEvent.Sender(MessageEvent.Scope.PLAN, planId)),
                eq(MessageEvent.Kind.CANCELLED), anyString(), anyString(), isNull())).andReturn(null);
        replay(port);
        var follow = new EpicPlanFollow(rows, port);

        follow.onOutcome(planId, PlanOutcome.CANCELLED, "operator moved on", "cli", null, AT);

        assertEquals(EpicQueueRow.Status.CANCELLED, rows.read(planId).orElseThrow().status(),
                "the row follows the plan's outcome");
        verify(port);
    }

    @Test
    @DisplayName("a detached plan appends nothing, the matched orchestrated control does")
    void detachedAppendsNothing() {
        var planId = planId();
        EpicToldPort detached = createMock(EpicToldPort.class);
        expect(detached.linkage(planId)).andReturn(EpicLinkage.State.DETACHED);
        replay(detached);
        var follow = new EpicPlanFollow(rows, detached);

        follow.onRevision(planId, "accepted revision", "cli", null, AT);

        verify(detached);

        EpicToldPort control = createMock(EpicToldPort.class);
        expect(control.linkage(planId)).andReturn(EpicLinkage.State.ORCHESTRATED);
        expect(control.appendMessage(eq(AT), eq(new MessageEvent.Sender(MessageEvent.Scope.PLAN, planId)),
                eq(MessageEvent.Kind.REVISED), eq("accepted revision"), anyString(), isNull())).andReturn(null);
        replay(control);
        new EpicPlanFollow(rows, control).onRevision(planId, "accepted revision", "cli", null, AT);
        verify(control);
    }

    @Test
    @DisplayName("a settings change appends the settings_changed record for an orchestrated plan")
    void settingsChangedAppends() {
        var planId = planId();
        EpicToldPort port = createMock(EpicToldPort.class);
        expect(port.linkage(planId)).andReturn(EpicLinkage.State.ORCHESTRATED);
        expect(port.appendMessage(eq(AT), eq(new MessageEvent.Sender(MessageEvent.Scope.PLAN, planId)),
                eq(MessageEvent.Kind.SETTINGS_CHANGED), eq("plan settings changed"), anyString(), isNull()))
                .andReturn(null);
        replay(port);

        new EpicPlanFollow(rows, port).onSettingsChanged(planId, "plan settings changed", "cli", null, AT);

        verify(port);
    }

    @Test
    @DisplayName("pausing, paused and a start move the row with a store, each to its own status")
    void activityMovesTheRow() {
        var planId = planId();
        createRow(planId, EpicQueueRow.Status.RUNNING);
        EpicToldPort port = createMock(EpicToldPort.class);
        expect(port.linkage(planId)).andReturn(EpicLinkage.State.ORCHESTRATED).times(3);
        expect(port.appendMessage(anyObject(), anyObject(), anyObject(), anyString(), anyString(), isNull()))
                .andReturn(null).times(3);
        replay(port);
        var follow = new EpicPlanFollow(rows, port);

        follow.onActivity(planId, WorkflowStatus.Activity.PAUSING, "cli", null, AT);
        var pausing = rows.read(planId).orElseThrow().status();
        follow.onActivity(planId, WorkflowStatus.Activity.PAUSED, "cli", null, AT);
        var paused = rows.read(planId).orElseThrow().status();
        follow.onActivity(planId, WorkflowStatus.Activity.RUNNING, "cli", null, AT);
        var running = rows.read(planId).orElseThrow().status();

        assertAll("the row through a pause and a start",
                () -> assertEquals(EpicQueueRow.Status.PAUSING, pausing, "pausing moves the row to pausing"),
                () -> assertEquals(EpicQueueRow.Status.PAUSED, paused, "paused moves the row to paused"),
                () -> assertEquals(EpicQueueRow.Status.RUNNING, running, "a start returns the row to running"));
        verify(port);
    }

    @ParameterizedTest
    @EnumSource(PlanOutcome.class)
    @DisplayName("every outcome of the table moves a running row through onOutcome with a store")
    void everyOutcomeMovesTheRow(PlanOutcome outcome) {
        var planId = planId();
        createRow(planId, EpicQueueRow.Status.RUNNING);
        EpicToldPort port = createMock(EpicToldPort.class);
        expect(port.linkage(planId)).andReturn(EpicLinkage.State.ORCHESTRATED).anyTimes();
        expect(port.appendMessage(anyObject(), anyObject(), anyObject(), anyString(), anyString(), isNull()))
                .andReturn(null).anyTimes();
        replay(port);

        new EpicPlanFollow(rows, port).onOutcome(planId, outcome, "the plan ended", "cli", null, AT);

        assertEquals(EpicPlanFollow.statusFor(outcome).orElse(EpicQueueRow.Status.RUNNING),
                rows.read(planId).orElseThrow().status(), "the row takes the status of the table");
    }

    @Test
    @DisplayName("a row that is already terminal is left unchanged by an outcome and by an activity")
    void terminalRowIsLeftUnchanged() {
        var planId = planId();
        var merged = createRow(planId, EpicQueueRow.Status.MERGED);
        EpicToldPort port = createMock(EpicToldPort.class);
        expect(port.linkage(planId)).andReturn(EpicLinkage.State.ORCHESTRATED).times(2);
        expect(port.appendMessage(anyObject(), anyObject(), anyObject(), anyString(), anyString(), isNull()))
                .andReturn(null).times(2);
        replay(port);
        var follow = new EpicPlanFollow(rows, port);

        follow.onOutcome(planId, PlanOutcome.CANCELLED, "a late cancel", "cli", null, AT.plusSeconds(60));
        var afterOutcome = rows.read(planId).orElseThrow();
        follow.onActivity(planId, WorkflowStatus.Activity.PAUSED, "cli", null, AT.plusSeconds(60));

        assertAll("the terminal row",
                () -> assertEquals(merged, afterOutcome, "an outcome leaves a terminal row unchanged"),
                () -> assertEquals(merged, rows.read(planId).orElseThrow(),
                        "an activity leaves a terminal row unchanged"));
        verify(port);
    }

    @ParameterizedTest
    @EnumSource(value = EpicLinkage.State.class, names = "ORCHESTRATED", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("a plan that is not orchestrated changes no row and appends nothing")
    void notOrchestratedChangesNoRow(EpicLinkage.State linkage) {
        var planId = planId();
        var row = createRow(planId, EpicQueueRow.Status.RUNNING);
        EpicToldPort port = createMock(EpicToldPort.class);
        expect(port.linkage(planId)).andReturn(linkage).anyTimes();
        replay(port);
        var follow = new EpicPlanFollow(rows, port);

        follow.onActivity(planId, WorkflowStatus.Activity.PAUSED, "cli", null, AT.plusSeconds(60));
        follow.onOutcome(planId, PlanOutcome.CANCELLED, "a cancel", "cli", null, AT.plusSeconds(60));

        assertEquals(row, rows.read(planId).orElseThrow(), "the row outside the epic is unchanged");
        verify(port);
    }

    @Test
    @DisplayName("a hold written just before the follow gets the epic's lock is kept")
    void concurrentHoldIsKept() {
        var planId = planId();
        var row = createRow(planId, EpicQueueRow.Status.RUNNING);
        var hold = new EpicQueueRow.Held("operator", AT);
        LockManager contended = createMock(LockManager.class);
        expect(contended.openTransaction()).andAnswer(() -> {
            rows.replace(row.withHeld(hold, AT));
            return LockDoubles.holdingEverything();
        }).once();
        expect(contended.openTransaction()).andAnswer(LockDoubles::holdingEverything).anyTimes();
        EpicToldPort port = createMock(EpicToldPort.class);
        expect(port.linkage(planId)).andReturn(EpicLinkage.State.ORCHESTRATED).anyTimes();
        expect(port.appendMessage(anyObject(), anyObject(), anyObject(), anyString(), anyString(), isNull()))
                .andReturn(null);
        replay(contended, port);
        var contendedRows = new EpicQueueStore(base.resolve("epics").resolve(epicId),
                LockKey.epic(base, projectId, epicId), contended);

        new EpicPlanFollow(contendedRows, port).onActivity(planId, WorkflowStatus.Activity.PAUSED, "cli", null, AT);

        var followed = rows.read(planId).orElseThrow();
        assertAll("the row after the two writers",
                () -> assertEquals(EpicQueueRow.Status.PAUSED, followed.status(), "the row follows the pause"),
                () -> assertEquals(hold, followed.held(), "the hold of the other writer is kept"));
        verify(port);
    }

    @Test
    @DisplayName("released changes no row and appends no record")
    void releasedChangesNothing() {
        var planId = planId();
        createRow(planId, EpicQueueRow.Status.RUNNING);
        EpicToldPort port = createMock(EpicToldPort.class);
        replay(port);
        var follow = new EpicPlanFollow(rows, port);

        follow.onOutcome(planId, PlanOutcome.RELEASED, "project released", "cli", null, AT);

        assertFalse(EpicPlanFollow.statusFor(PlanOutcome.RELEASED).isPresent(),
                "released maps to no row status");
        assertEquals(EpicQueueRow.Status.RUNNING, rows.read(planId).orElseThrow().status(),
                "the row is unchanged by released");
        verify(port);
    }
}
