/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.envelope;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskRecord.CostSize;
import de.planmarshall.core.store.PlanTaskRecord.Profile;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.PlanTaskRecord.Step;
import de.planmarshall.core.store.PlanTaskRecord.StepStatus;
import de.planmarshall.workflow.envelope.EnvelopeAllocator.TaskPlacement;
import de.planmarshall.workflow.envelope.EnvelopeEntity.State;
import de.planmarshall.workflow.envelope.EnvelopePacker.PackedEnvelope;

/**
 * The allocation of the next envelope at {@code execute.envelope-ready}: the packer over the runnable tasks in
 * dependency order across a chain tail, a yield and a remediation task, a plan task never in two envelopes, and the
 * empty runnable set ending the phase's loop.
 */
@EnableGeneratorController
@DisplayName("Envelope allocator")
class EnvelopeAllocatorTest {

    private static final long BUDGET = 1_000_000L;

    private static String text() {
        return Generators.letterStrings(5, 18).next();
    }

    private static PlanTaskRecord task(String taskId, String deliverable, Status status, List<String> dependsOn) {
        return PlanTaskRecord.builder()
                .taskId(taskId)
                .deliverableId(deliverable)
                .title(text())
                .profile(Profile.IMPLEMENTATION)
                .status(status)
                .dependsOn(dependsOn)
                .derivationDependsOn(dependsOn)
                .costSize(CostSize.M)
                .predictedCostTokens(60_000L)
                .skills(List.of())
                .targetFiles(List.of())
                .steps(List.of(Step.builder().stepNumber(1).description(text()).status(StepStatus.PENDING).build()))
                .build();
    }

    private static PlanTaskRecord pending(String taskId, String deliverable, List<String> dependsOn) {
        return task(taskId, deliverable, Status.PENDING, dependsOn);
    }

    private static Map<String, TaskPlacement> placements(String... taskIds) {
        var builder = new HashMap<String, TaskPlacement>();
        for (var taskId : taskIds) {
            builder.put(taskId, new TaskPlacement("module-a", "implement"));
        }
        return Map.copyOf(builder);
    }

    private static List<String> targets(PackedEnvelope envelope) {
        return envelope.taskIds();
    }

    @Test
    @DisplayName("allocates one envelope per chain segment across a chain tail")
    void allocatesAcrossAChainTail() {
        var tasks = List.of(
                pending("TASK-001", "D1", List.of()),
                pending("TASK-002", "D1", List.of("TASK-001")),
                pending("TASK-003", "D2", List.of()),
                pending("TASK-004", "D2", List.of("TASK-003")));

        var allocation = EnvelopeAllocator.allocate(tasks, BUDGET, placements("TASK-001", "TASK-002", "TASK-003",
                "TASK-004"), Set.of());

        assertAll("The chain-tail split",
                () -> assertFalse(allocation.endsPhaseLoop(), "The phase loop continues with envelopes"),
                () -> assertEquals(2, allocation.envelopes().size(), "Each deliverable forms its own envelope"),
                () -> assertEquals(List.of("TASK-001", "TASK-002"), targets(allocation.envelopes().get(0)),
                        "The first envelope holds the first chain segment"),
                () -> assertEquals(List.of("TASK-003", "TASK-004"), targets(allocation.envelopes().get(1)),
                        "The second envelope follows the chain tail"),
                () -> assertEquals("envelope-1", allocation.envelopes().get(0).envelopeId(),
                        "The first envelope is numbered envelope-1"),
                () -> assertEquals("envelope-2", allocation.envelopes().get(1).envelopeId(),
                        "The second envelope is numbered envelope-2"));
    }

    @Test
    @DisplayName("allocates a remediation task into a new envelope after the chain tail")
    void allocatesRemediationAfterTheChainTail() {
        var tasks = List.of(
                pending("TASK-001", "D1", List.of()),
                pending("TASK-002", "D1", List.of("TASK-001")),
                pending("TASK-003", "D2", List.of("TASK-001")));

        var allocation = EnvelopeAllocator.allocate(tasks, BUDGET,
                placements("TASK-001", "TASK-002", "TASK-003"), Set.of("TASK-003"));

        assertAll("The remediation envelope",
                () -> assertEquals(2, allocation.envelopes().size(), "The remediation task opens a new envelope"),
                () -> assertEquals(List.of("TASK-001", "TASK-002"), targets(allocation.envelopes().get(0)),
                        "The chain tail closes the normal envelope"),
                () -> assertEquals(List.of("TASK-003"), targets(allocation.envelopes().get(1)),
                        "The remediation task sits in the envelope after the tail"),
                () -> assertEquals("envelope-2", allocation.envelopes().get(1).envelopeId(),
                        "The remediation envelope follows the chain tail envelope"));
    }

    @Test
    @DisplayName("continues numbering after the envelope a yield moved the remaining tasks to")
    void allocatesAcrossAYield() {
        var first = pending("TASK-001", "D1", List.of());
        var second = pending("TASK-002", "D1", List.of("TASK-001"));
        var yielded = EnvelopeEntity.start("envelope-1", List.of(first, second)).yieldEnvelope();
        var moved = yielded.entity().state() == State.COMPLETED;
        var movedTasks = yielded.movedTasks().stream().map(EnvelopeEntity.MovedTask::task).toList();
        var next = pending("TASK-003", "D1", List.of());

        var allocation = EnvelopeAllocator.allocate(List.of(movedTasks.get(0), movedTasks.get(1), next), BUDGET,
                placements("TASK-001", "TASK-002", "TASK-003"), Set.of());

        assertAll("The yield allocation",
                () -> assertTrue(moved, "The yield completed the entity"),
                () -> assertTrue(movedTasks.stream().allMatch(task -> "envelope-2".equals(task.envelopeId())),
                        "The yield moved the remaining tasks to envelope-2"),
                () -> assertEquals(1, allocation.envelopes().size(), "Only the new task is allocated"),
                () -> assertEquals(List.of("TASK-003"), targets(allocation.envelopes().getFirst()),
                        "The new task is allocated alone"),
                () -> assertEquals("envelope-3", allocation.envelopes().getFirst().envelopeId(),
                        "The next envelope follows the yielded one"));
    }

    @Test
    @DisplayName("puts a plan task never in two envelopes")
    void neverPlacesATaskInTwoEnvelopes() {
        var assigned = task("TASK-001", "D1", Status.COMPLETED, List.of()).withEnvelopeId("envelope-1");
        var tasks = List.of(
                assigned,
                pending("TASK-002", "D1", List.of("TASK-001")),
                pending("TASK-003", "D2", List.of("TASK-001")));

        var allocation = EnvelopeAllocator.allocate(tasks, BUDGET,
                placements("TASK-001", "TASK-002", "TASK-003"), Set.of());

        var taskIds = allocation.envelopes().stream().flatMap(envelope -> envelope.taskIds().stream()).toList();

        assertAll("The one-envelope rule",
                () -> assertTrue(allocation.envelopes().stream()
                                .noneMatch(envelope -> envelope.taskIds().contains("TASK-001")),
                        "An already assigned task is not allocated again"),
                () -> assertEquals(List.of("TASK-002", "TASK-003"), taskIds, "Every runnable task lands once"),
                () -> assertEquals(1, EnvelopeAllocator.occurrences(allocation.envelopes(), "TASK-002"),
                        "The allocated task occurs in exactly one envelope"),
                () -> assertEquals(1, EnvelopeAllocator.occurrences(allocation.envelopes(), "TASK-003"),
                        "The other task occurs in exactly one envelope"),
                () -> assertEquals("envelope-2", allocation.envelopes().getFirst().envelopeId(),
                        "The new envelope follows the existing envelope-1"));
    }

    @Test
    @DisplayName("yielded tasks already in an envelope keep the phase loop going")
    void yieldedTasksAlreadyAssignedKeepTheLoopAlive() {
        var first = pending("TASK-001", "D1", List.of());
        var second = pending("TASK-002", "D1", List.of("TASK-001"));
        var yielded = EnvelopeEntity.start("envelope-1", List.of(first, second)).yieldEnvelope();
        var moved = yielded.movedTasks().stream().map(EnvelopeEntity.MovedTask::task).toList();

        var allocation = EnvelopeAllocator.allocate(moved, BUDGET,
                placements("TASK-001", "TASK-002"), Set.of());

        assertAll("The yielded envelope continuation",
                () -> assertTrue(allocation.envelopes().isEmpty(), "No new envelope is allocated"),
                () -> assertFalse(allocation.endsPhaseLoop(),
                        "The existing next envelope keeps the phase loop going"));
    }

    @Test
    @DisplayName("an assigned in-progress task keeps the phase loop going")
    void assignedInProgressTaskKeepsTheLoopAlive() {
        var started = pending("TASK-001", "D1", List.of()).start();
        var yielded = EnvelopeEntity.start("envelope-1", List.of(started)).yieldEnvelope();
        var moved = yielded.movedTasks().stream().map(EnvelopeEntity.MovedTask::task).toList();

        var allocation = EnvelopeAllocator.allocate(moved, BUDGET, placements("TASK-001"), Set.of());

        assertAll("The in-progress continuation",
                () -> assertTrue(allocation.envelopes().isEmpty(), "The in-progress task is not allocated again"),
                () -> assertFalse(allocation.endsPhaseLoop(),
                        "The resumable in-progress task keeps the phase loop going"));
    }

    @Test
    @DisplayName("allocates a remediation task after the normal chain tail")
    void allocatesRemediationAfterNormalChainTail() {
        var first = pending("TASK-001", "D1", List.of());
        var normalTail = pending("TASK-003", "D1", List.of("TASK-001"));
        var remediation = pending("TASK-002", "D2", List.of("TASK-001"));

        var allocation = EnvelopeAllocator.allocate(List.of(first, normalTail, remediation), BUDGET,
                placements("TASK-001", "TASK-002", "TASK-003"), Set.of("TASK-002"));

        assertAll("The remediation ordering",
                () -> assertEquals(2, allocation.envelopes().size(), "The remediation task opens a second envelope"),
                () -> assertEquals(List.of("TASK-001", "TASK-003"), allocation.envelopes().get(0).taskIds(),
                        "The normal chain completes before remediation"),
                () -> assertEquals(List.of("TASK-002"), allocation.envelopes().get(1).taskIds(),
                        "The remediation task follows the normal chain tail"));
    }

    @Test
    @DisplayName("numbers the next envelopes beyond the signed integer range")
    void numbersEnvelopesBeyondSignedIntRange() {
        var assigned = task("TASK-001", "D1", Status.COMPLETED, List.of()).withEnvelopeId("envelope-2147483647");
        var tasks = List.of(
                assigned,
                pending("TASK-002", "D2", List.of()),
                pending("TASK-003", "D3", List.of()));

        var allocation = EnvelopeAllocator.allocate(tasks, BUDGET,
                placements("TASK-001", "TASK-002", "TASK-003"), Set.of());

        assertEquals(List.of("envelope-2147483648", "envelope-2147483649"),
                allocation.envelopes().stream().map(PackedEnvelope::envelopeId).toList(),
                "The next envelope numbers exceed the signed int range");
    }

    @Test
    @DisplayName("keeps an explicit zero predicted cost without re-deriving it")
    void keepsExplicitZeroPredictedCost() {
        var task = PlanTaskRecord.builder()
                .taskId("TASK-001")
                .deliverableId("D1")
                .title(text())
                .profile(Profile.IMPLEMENTATION)
                .status(Status.PENDING)
                .dependsOn(List.of())
                .derivationDependsOn(List.of())
                .costSize(CostSize.M)
                .predictedCostTokens(0L)
                .skills(List.of())
                .targetFiles(List.of())
                .steps(List.of(Step.builder().stepNumber(1).description(text()).status(StepStatus.PENDING).build()))
                .build();

        var allocation = EnvelopeAllocator.allocate(List.of(task), BUDGET, placements("TASK-001"), Set.of());

        assertEquals(0L, allocation.envelopes().getFirst().totalPredictedCostTokens(),
                "An explicit zero cost stays zero");
    }

    @Test
    @DisplayName("an empty runnable set ends the phase's loop")
    void emptyRunnableSetEndsTheLoop() {
        var tasks = List.of(task("TASK-001", "D1", Status.COMPLETED, List.of()));

        var allocation = EnvelopeAllocator.allocate(tasks, BUDGET, placements("TASK-001"), Set.of());

        assertAll("The empty allocation",
                () -> assertTrue(allocation.envelopes().isEmpty(), "No runnable task yields no envelope"),
                () -> assertTrue(allocation.endsPhaseLoop(), "An empty runnable set ends the phase loop"));
    }
}
