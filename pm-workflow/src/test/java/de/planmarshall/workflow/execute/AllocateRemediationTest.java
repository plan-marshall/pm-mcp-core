/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.execute;

import static de.planmarshall.workflow.engine.ReplanFixtures.AT;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.planmarshall.core.build.FailureFingerprint;
import de.planmarshall.core.store.FailureEnvelope;
import de.planmarshall.core.store.FailureEnvelope.FailureClass;
import de.planmarshall.core.store.PlanTaskCodec;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskWriter;
import de.planmarshall.core.store.RemediationCause;
import de.planmarshall.core.store.TaskGraphValidator;
import de.planmarshall.workflow.engine.RemediationAction;
import de.planmarshall.workflow.engine.RemediationChoice;
import de.planmarshall.workflow.engine.ReplanFixtures;
import de.planmarshall.workflow.envelope.EnvelopeAllocator;
import de.planmarshall.workflow.envelope.EnvelopeReturn;
import de.planmarshall.workflow.envelope.SizeTokenTable;
import de.planmarshall.workflow.execute.AllocateRemediation.Allocated;
import de.planmarshall.workflow.execute.AllocateRemediation.Input;
import de.planmarshall.workflow.execute.AllocateRemediation.Refused;
import de.planmarshall.workflow.log.WorkflowLogMessages;

/** The primitive {@code plan.allocate-remediation-tasks} ({@link AllocateRemediation}) over a real plan scope. */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Allocation of remediation tasks")
class AllocateRemediationTest {

    @TempDir
    Path base;

    private ReplanFixtures plan;

    private String summary;

    @BeforeEach
    void createPlan() {
        plan = new ReplanFixtures(base);
        summary = ExecuteTestData.text();
    }

    private static FailureEnvelope failure(int number, String kind) {
        var message = ExecuteTestData.text();
        var file = ExecuteTestData.path();
        return FailureEnvelope.builder().failureId("FL-" + number).gatherStateId("remediation-build.gather")
                .failureClass(FailureClass.BUILD).kind(kind).source("maven").file(file).line(number).message(message)
                .fingerprint(FailureFingerprint.of("build", kind, file, message)).waivable(false).recordedAt(AT)
                .build();
    }

    private Input.InputBuilder input(FailureEnvelope... failures) {
        return Input.builder().deliverableId("D1").failures(List.of(failures))
                .choice(new RemediationChoice.Accepted(RemediationAction.FIX, summary))
                .skills(List.of("skill://pm/core/SKILL.md")).commands(List.of(ExecuteTestData.text()))
                .costs(SizeTokenTable.COMPILED_DEFAULTS);
    }

    private AllocateRemediation.Result allocate(Input input) {
        var existing = plan.storedTasks();
        return plan.committed(transaction -> AllocateRemediation.allocate(plan.scope(), transaction, existing, input));
    }

    /** Completes TASK-001, the only task of the deliverable D1, in the envelope the plan ran it in. */
    private PlanTaskRecord completeTheChain() {
        var completed = plan.storedTask("TASK-001").withEnvelopeId("envelope-7").start().complete();
        plan.committed(transaction -> {
            transaction.replace(PlanTaskWriter.storePath("TASK-001"),
                    PlanTaskCodec.write(completed));
            return null;
        });
        return completed;
    }

    @Test
    @DisplayName("the failures of each kind are one task of a chain, all in one fresh envelope")
    void failuresBecomeOneChain() {
        completeTheChain();
        var compile = failure(1, FailureEnvelope.KIND_COMPILE);
        var test = failure(2, FailureEnvelope.KIND_TEST);
        var second = failure(3, FailureEnvelope.KIND_COMPILE);

        var allocated = assertInstanceOf(Allocated.class, allocate(input(compile, test, second).build()),
                "The fix tasks should be allocated");

        var first = allocated.tasks().getFirst();
        var last = allocated.tasks().getLast();
        assertAll("The allocated chain",
                () -> assertEquals(List.of("TASK-004", "TASK-005"), allocated.tasks().stream()
                        .map(PlanTaskRecord::taskId).toList(), "The ids follow the tasks of the plan"),
                () -> assertEquals("envelope-8", allocated.envelopeId(), "The envelope is a fresh one"),
                () -> assertTrue(allocated.tasks().stream().allMatch(task -> "envelope-8".equals(task.envelopeId())),
                        "Every fix task is in the fresh envelope"),
                () -> assertEquals(List.of("TASK-001"), first.dependsOn(), "The chain follows the completed tail"),
                () -> assertEquals(List.of("TASK-004"), last.dependsOn(), "The second task follows the first"),
                () -> assertEquals(Stream.of(compile.file(), second.file()).distinct().toList(), first.targetFiles(),
                        "A task targets the files of its failures"),
                () -> assertEquals(summary, first.title(), "The title is the summary of the fix"),
                () -> assertEquals(allocated.tasks(), List.of(plan.storedTask("TASK-004"),
                        plan.storedTask("TASK-005")), "The stored tasks are the returned ones"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                WorkflowLogMessages.INFO.REMEDIATION_ALLOCATED.resolveIdentifierString());
    }

    @Test
    @DisplayName("the allocator leaves the fix tasks in their envelope, and its end is the remediation's chain tail")
    void envelopeEndsAsTheRemediationsChainTail() {
        var completed = completeTheChain();
        var allocated = assertInstanceOf(Allocated.class, allocate(input(failure(1, FailureEnvelope.KIND_TEST))
                .build()), "The fix task should be allocated");
        var fix = allocated.tasks().getFirst();

        var next = EnvelopeAllocator.allocate(List.of(completed, fix), Long.MAX_VALUE, Map.of(), Set.of(fix.taskId()));
        var done = plan.storedTasks().stream()
                .map(task -> task.taskId().equals(fix.taskId()) ? task.start().complete() : task).toList();
        var end = EnvelopeReturn.EnvelopeEnd.builder().submitted(true).endedTaskId(fix.taskId()).reOfferBudget(1);

        assertAll("The remediation envelope",
                () -> assertEquals(List.of(), next.envelopes(), "The fix task is in no second envelope"),
                () -> assertFalse(next.endsPhaseLoop(), "The waiting fix keeps the loop of the phase"),
                () -> assertEquals(EnvelopeReturn.Outcome.REMEDIATION_CHAIN_TAIL,
                        EnvelopeReturn.evaluate(end.remediationTasks(true).build(), done, List.of(), Set.of()).outcome(),
                        "The marked end goes to the remediation commit"),
                () -> assertEquals(EnvelopeReturn.Outcome.CHAIN_TAIL,
                        EnvelopeReturn.evaluate(end.remediationTasks(false).build(), done, List.of(), Set.of()).outcome(),
                        "An end that lost the mark is taken for a plain one"));
    }

    @Test
    @DisplayName("a step names its failure by id and place and never carries the untrusted message")
    void stepCarriesNoMessage() {
        var failure = failure(1, FailureEnvelope.KIND_TEST);
        var unplaced = failure.toBuilder().failureId("FL-2").file(null).line(null).build();

        var allocated = assertInstanceOf(Allocated.class, allocate(input(failure, unplaced).build()),
                "The fix task should be allocated");

        assertEquals(List.of("Fix the failure FL-1 (test) at %s:1".formatted(failure.file()),
                "Fix the failure FL-2 (test)"), allocated.tasks().getFirst().steps().stream()
                .map(PlanTaskRecord.Step::description).toList(), "The steps point at the failures");
    }

    @Test
    @DisplayName("no completed task is touched and the remediation cause stays set for the commit router")
    void completedTasksAndCauseStay() {
        var completed = completeTheChain();
        plan.committed(transaction -> {
            RemediationEntry.write(plan.scope(), transaction, RemediationCause.SWEEP);
            return null;
        });
        var before = plan.file("tasks/TASK-001.json");

        allocate(input(failure(1, FailureEnvelope.KIND_TEST)).build());

        assertAll("What the allocation leaves",
                () -> assertEquals(before, plan.file("tasks/TASK-001.json"), "The completed file is unchanged"),
                () -> assertEquals(completed, plan.storedTask("TASK-001"), "The completed task is not reopened"),
                () -> assertEquals(RemediationCause.SWEEP, plan.status().remediationCause(),
                        "The cause stays set after the allocation"));
    }

    @Test
    @DisplayName("a stop inside the transaction leaves neither a task nor an envelope")
    void stoppedAllocationLeavesNothing() {
        var before = plan.storedTasks();

        AllocateRemediation.allocate(plan.scope(), plan.open(AT), before,
                input(failure(1, FailureEnvelope.KIND_TEST), failure(2, FailureEnvelope.KIND_COMPILE)).build());

        assertEquals(before, plan.storedTasks(), "The stopped allocation wrote no task");
    }

    @Test
    @DisplayName("a graph the check refuses allocates nothing")
    void refusedGraphAllocatesNothing() {
        var broken = new ArrayList<>(plan.storedTasks());
        broken.add(ReplanFixtures.task("TASK-004", "D1", List.of("TASK-099")));
        var input = input(failure(1, FailureEnvelope.KIND_TEST)).build();

        var refused = assertInstanceOf(Refused.class, plan.committed(
                        transaction -> AllocateRemediation.allocate(plan.scope(), transaction, broken, input)),
                "The unresolved dependency is refused");

        assertAll("The refused allocation",
                () -> assertEquals(TaskGraphValidator.TASK_DEPENDENCY_UNRESOLVED, refused.detail(),
                        "The refusal carries the code of the check"),
                () -> assertTrue(plan.file("tasks/TASK-005.json").isEmpty(), "No fix task was written"));
    }

    @ParameterizedTest(name = "a remedy {0} is refused")
    @EnumSource(value = RemediationAction.class, names = {"FIX", "LOOP_BACK"}, mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("a remedy that asks for no fix allocates nothing")
    void otherRemedyIsRefused(RemediationAction action) {
        var given = input(failure(1, FailureEnvelope.KIND_TEST))
                .choice(new RemediationChoice.Accepted(action, summary));

        assertThrows(IllegalArgumentException.class, given::build, "Only a fix allocates tasks");
    }

    @Test
    @DisplayName("without a gathered failure there is nothing to allocate from")
    void evidenceIsRequired() {
        var given = input();

        assertThrows(IllegalArgumentException.class, given::build, "An empty evidence is refused");
    }

    @Test
    @DisplayName("the fix takes the next number also beyond the largest int, with ASCII digits in every locale")
    void taskNumberHasNoUpperLimit() {
        var locale = Locale.getDefault();
        var stored = plan.storedTasks();
        var large = stored.getFirst().toBuilder().taskId("TASK-2147483647").build();
        var small = input(failure(1, FailureEnvelope.KIND_TEST)).build();
        try {
            // the default digits of ar-EG are no ASCII digits
            Locale.setDefault(Locale.forLanguageTag("ar-EG"));

            var next = assertInstanceOf(Allocated.class, plan.committed(transaction -> AllocateRemediation
                    .allocate(plan.scope(), transaction, stored, small)), "The fix task should be allocated");
            var beyond = assertInstanceOf(Allocated.class, plan.committed(transaction -> AllocateRemediation
                    .allocate(plan.scope(), transaction, List.of(large), small)), "The large id should be read");

            assertAll("The ids",
                    () -> assertEquals("TASK-004", next.tasks().getFirst().taskId(), "The id has ASCII digits"),
                    () -> assertEquals("TASK-2147483648", beyond.tasks().getFirst().taskId(),
                            "The number grows beyond the int range"));
        } finally {
            Locale.setDefault(locale);
        }
    }

    @Test
    @DisplayName("a deliverable without a completed chain gets a chain without a prerequisite")
    void unfinishedChainIsNoPrerequisite() {
        var allocated = assertInstanceOf(Allocated.class,
                allocate(input(failure(1, FailureEnvelope.KIND_TEST)).deliverableId("D2").build()),
                "The fix task should be allocated");

        assertFalse(allocated.tasks().getFirst().dependsOn().contains("TASK-002"),
                "An open task is no prerequisite of the fix");
    }
}
