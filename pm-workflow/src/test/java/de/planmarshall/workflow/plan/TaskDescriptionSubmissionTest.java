/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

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
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskRecord.CostSize;
import de.planmarshall.core.store.PlanTaskRecord.PredictedCostBasis;
import de.planmarshall.core.store.PlanTaskRecord.Profile;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.PlanTaskRecord.Step;
import de.planmarshall.core.store.PlanTaskRecord.StepStatus;
import de.planmarshall.core.store.PlanTaskRecord.Verification;
import de.planmarshall.core.store.TaskGraphValidator;
import de.planmarshall.core.store.TaskSnapshot;
import de.planmarshall.workflow.envelope.SizeTokenTable;
import de.planmarshall.workflow.verify.DeclarationBounds;

/**
 * The pure logic of {@code plan.order-tasks} and {@code plan.describe-tasks}
 * ({@link TaskDescriptionSubmission}): the recorded order of each method variant, the pruned other variant, the
 * accepted description submission with its stamped cost sizing, and the refusals of an out-of-order, unknown or
 * cycle-closing submission.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
@DisplayName("Task description submission and method order")
class TaskDescriptionSubmissionTest {

    private static String text() {
        return Generators.letterStrings(4, 20).next();
    }

    private static PlanTaskRecord task(String id, String deliverable, Profile profile, List<String> dependsOn) {
        return PlanTaskRecord.builder()
                .taskId(id)
                .deliverableId(deliverable)
                .title(text())
                .profile(profile)
                .status(Status.PENDING)
                .dependsOn(dependsOn)
                .derivationDependsOn(dependsOn)
                .skills(List.of("skill://pm/core/SKILL.md", "skill://java-core/SKILL.md"))
                .targetFiles(List.of("pm-core/src/main/java/" + text() + ".java"))
                .verification(Verification.builder().commands(List.of("mvn test"))
                        .criteria(List.of("the test is green")).manual(false).build())
                .steps(List.of(Step.builder().stepNumber(1).description(text()).status(StepStatus.PENDING).build()))
                .build();
    }

    private static List<PlanTaskRecord> profileTasks() {
        return List.of(
                task("TASK-001", "D1", Profile.IMPLEMENTATION, List.of()),
                task("TASK-002", "D1", Profile.MODULE_TESTING, List.of()),
                task("TASK-003", "D1", Profile.VERIFICATION, List.of()));
    }

    private static List<PlanTaskRecord> derivedTestFirst() {
        return List.of(
                task("TASK-001", "D1", Profile.MODULE_TESTING, List.of()),
                task("TASK-002", "D1", Profile.IMPLEMENTATION, List.of("TASK-001")),
                task("TASK-003", "D1", Profile.VERIFICATION, List.of("TASK-002")));
    }

    private static TaskDescriptionSubmission.Submission submission(String taskId, List<String> dependsOn) {
        return new TaskDescriptionSubmission.Submission(taskId, "The described task " + taskId,
                List.of(Step.builder().stepNumber(1).description(text()).status(StepStatus.PENDING).build()),
                List.of("pm-core/src/main/java/" + text() + ".java"), dependsOn);
    }

    @Nested
    @DisplayName("plan.order-tasks")
    class Order {

        @Test
        @DisplayName("orders testing before implementation for test-first and prunes the other variant")
        void firstOrder() {
            var order = TaskDescriptionSubmission.orderTasks(profileTasks(), DeclarationBounds.METHOD_TEST_FIRST);

            assertAll("The test-first order",
                    () -> assertEquals(List.of("TASK-002", "TASK-001", "TASK-003"), order.order(),
                            "Testing precedes implementation, verification last"),
                    () -> assertEquals(1, order.pruned().size(), "The other variant is pruned once"),
                    () -> assertEquals("plan.order-tasks/" + DeclarationBounds.METHOD_TESTS_AFTER,
                            order.pruned().getFirst().id(), "The pruned variant is named"),
                    () -> assertEquals(PruneReason.PLAN_DEFAULT, order.pruned().getFirst().reason(),
                            "The prune reason is plan_default"));
        }

        @Test
        @DisplayName("orders implementation before module testing for tests-after")
        void testsAfterOrder() {
            var order = TaskDescriptionSubmission.orderTasks(profileTasks(), DeclarationBounds.METHOD_TESTS_AFTER);

            assertAll("The tests-after order",
                    () -> assertEquals(List.of("TASK-001", "TASK-002", "TASK-003"), order.order(),
                            "Implementation precedes testing, verification last"),
                    () -> assertEquals("plan.order-tasks/" + DeclarationBounds.METHOD_TEST_FIRST,
                            order.pruned().getFirst().id(), "The test-first variant is pruned"));
        }
    }

    @Nested
    @DisplayName("plan.describe-tasks")
    class Describe {

        private final SizeTokenTable table = SizeTokenTable.COMPILED_DEFAULTS;

        @Test
        @DisplayName("accepts the submission in the recorded order and stamps the cost sizing")
        void acceptsInOrderAndStampsCost() {
            var tasks = derivedTestFirst();
            var order = TaskDescriptionSubmission.orderTasks(tasks, DeclarationBounds.METHOD_TEST_FIRST);
            var submissions = List.of(submission("TASK-001", List.of()),
                    submission("TASK-002", List.of("TASK-001")), submission("TASK-003", List.of("TASK-002")));

            var result = TaskDescriptionSubmission.describe(tasks, order, submissions, table);

            var described = assertInstanceOf(TaskDescriptionSubmission.Described.class, result,
                    "The in-order submission is accepted");
            var implementation = described.tasks().stream()
                    .filter(task -> "TASK-002".equals(task.taskId())).findFirst().orElseThrow();
            assertAll("The described task",
                    () -> assertEquals(TaskDescriptionSubmission.DESCRIBED, described.outcome(),
                            "The outcome is described"),
                    () -> assertEquals("The described task TASK-002", implementation.title(),
                            "The description is the task title"),
                    () -> assertEquals(CostSize.S, implementation.costSize(), "The cost size is stamped"),
                    () -> assertEquals(25_000L, implementation.predictedCostTokens(),
                            "The predicted tokens are the table value"),
                    () -> assertEquals(PredictedCostBasis.UNCALIBRATED, implementation.predictedCostBasis(),
                            "The basis is the table's uncalibrated basis"));
        }

        @Test
        @DisplayName("keeps the snapshot of a task that is already in progress")
        void keepsTheSnapshotOfATaskInProgress() {
            var start = TaskSnapshot.measured(List.of(),
                    Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next()));
            var derived = derivedTestFirst();
            var tasks = List.of(derived.get(0).start().withStartSnapshot(start), derived.get(1), derived.get(2));
            var order = TaskDescriptionSubmission.orderTasks(tasks, DeclarationBounds.METHOD_TEST_FIRST);
            var submissions = List.of(submission("TASK-001", List.of()),
                    submission("TASK-002", List.of("TASK-001")), submission("TASK-003", List.of("TASK-002")));

            var result = TaskDescriptionSubmission.describe(tasks, order, submissions, table);

            var described = assertInstanceOf(TaskDescriptionSubmission.Described.class, result,
                    "The submission is accepted");
            assertEquals(start, described.tasks().getFirst().snapshot().start(),
                    "The described task keeps its start snapshot");
        }

        @Test
        @DisplayName("refuses a submission out of the recorded order and an unknown task")
        void refusesOrderAndUnknownTask() {
            var tasks = derivedTestFirst();
            var order = TaskDescriptionSubmission.orderTasks(tasks, DeclarationBounds.METHOD_TEST_FIRST);
            var outOfOrder = List.of(submission("TASK-002", List.of("TASK-001")),
                    submission("TASK-001", List.of()), submission("TASK-003", List.of("TASK-002")));
            var unknown = List.of(submission("TASK-999", List.of()), submission("TASK-001", List.of()),
                    submission("TASK-002", List.of("TASK-001")));

            var orderRefused = assertInstanceOf(TaskDescriptionSubmission.Refused.class,
                    TaskDescriptionSubmission.describe(tasks, order, outOfOrder, table),
                    "An out-of-order submission is refused");
            var unknownRefused = assertInstanceOf(TaskDescriptionSubmission.Refused.class,
                    TaskDescriptionSubmission.describe(tasks, order, unknown, table),
                    "An unknown task is refused");

            assertAll("The refusals",
                    () -> assertEquals(TaskDescriptionSubmission.INVALID_LINK_ARGS, orderRefused.detail(),
                            "The order refusal is invalid_link_args"),
                    () -> assertEquals(TaskDescriptionSubmission.INVALID_LINK_ARGS, unknownRefused.detail(),
                            "The unknown task refusal is invalid_link_args"));
        }

        @Test
        @DisplayName("refuses an incomplete or duplicated task order")
        void refusesIncompleteAndDuplicatedOrder() {
            var tasks = derivedTestFirst();
            var order = TaskDescriptionSubmission.orderTasks(tasks, DeclarationBounds.METHOD_TEST_FIRST);
            var shortened = TaskDescriptionSubmission.TaskOrder.builder()
                    .boundVariant(order.boundVariant()).tasks(order.tasks())
                    .order(List.of("TASK-001")).pruned(order.pruned()).build();
            var duplicated = TaskDescriptionSubmission.TaskOrder.builder()
                    .boundVariant(order.boundVariant()).tasks(order.tasks())
                    .order(List.of("TASK-001", "TASK-001", "TASK-003")).pruned(order.pruned()).build();

            var shortRefused = assertInstanceOf(TaskDescriptionSubmission.Refused.class,
                    TaskDescriptionSubmission.describe(tasks, shortened,
                            List.of(submission("TASK-001", List.of())), table),
                    "A shortened order is refused");
            var duplicateRefused = assertInstanceOf(TaskDescriptionSubmission.Refused.class,
                    TaskDescriptionSubmission.describe(tasks, duplicated,
                            List.of(submission("TASK-001", List.of()), submission("TASK-001", List.of()),
                                    submission("TASK-003", List.of("TASK-001"))), table),
                    "A duplicated order is refused");

            assertAll("The task order refusals",
                    () -> assertEquals(TaskDescriptionSubmission.INVALID_LINK_ARGS, shortRefused.detail(),
                            "The shortened order refusal is invalid_link_args"),
                    () -> assertEquals(TaskDescriptionSubmission.INVALID_LINK_ARGS, duplicateRefused.detail(),
                            "The duplicated order refusal is invalid_link_args"));
        }

        @Test
        @DisplayName("refuses a submission that repeats a dependency")
        void refusesDuplicateDependency() {
            var tasks = derivedTestFirst();
            var order = TaskDescriptionSubmission.orderTasks(tasks, DeclarationBounds.METHOD_TEST_FIRST);
            var duplicates = List.of(submission("TASK-001", List.of()),
                    submission("TASK-002", List.of("TASK-001", "TASK-001")),
                    submission("TASK-003", List.of("TASK-002")));

            var result = TaskDescriptionSubmission.describe(tasks, order, duplicates, table);

            var refused = assertInstanceOf(TaskDescriptionSubmission.Refused.class, result,
                    "A duplicate dependency is refused");
            assertEquals(TaskDescriptionSubmission.INVALID_LINK_ARGS, refused.detail(),
                    "The refusal is invalid_link_args");
        }

        @Test
        @DisplayName("refuses a submission that reverses the method-order dependency")
        void refusesReversedMethodOrderDependency() {
            var tasks = derivedTestFirst();
            var order = TaskDescriptionSubmission.orderTasks(tasks, DeclarationBounds.METHOD_TEST_FIRST);
            var reversed = List.of(submission("TASK-001", List.of("TASK-002")), submission("TASK-002", List.of()),
                    submission("TASK-003", List.of("TASK-002")));

            var result = TaskDescriptionSubmission.describe(tasks, order, reversed, table);

            var refused = assertInstanceOf(TaskDescriptionSubmission.Refused.class, result,
                    "A reversed method-order dependency is refused");
            assertAll("The method-order dependency refusal",
                    () -> assertEquals(TaskDescriptionSubmission.INVALID_LINK_ARGS, refused.detail(),
                            "The refusal is invalid_link_args"),
                    () -> assertTrue(refused.message().contains("method-order predecessor"),
                            "The refusal names the missing predecessor"));
        }

        @Test
        @DisplayName("refuses a submission that closes a cycle in the dependency graph")
        void refusesClosingCycle() {
            var tasks = derivedTestFirst();
            var order = TaskDescriptionSubmission.orderTasks(tasks, DeclarationBounds.METHOD_TEST_FIRST);
            var cyclic = List.of(submission("TASK-001", List.of("TASK-002")),
                    submission("TASK-002", List.of("TASK-001")), submission("TASK-003", List.of("TASK-002")));

            var result = TaskDescriptionSubmission.describe(tasks, order, cyclic, table);

            var refused = assertInstanceOf(TaskDescriptionSubmission.Refused.class, result,
                    "A cycle-closing submission is refused");
            assertEquals(TaskGraphValidator.TASK_DEPENDENCY_CYCLE, refused.detail(),
                    "The refusal carries the graph cycle detail");
        }

        @Test
        @DisplayName("refuses a submission that omits a cross-deliverable derivation prerequisite")
        void refusesOmittedDerivationPrerequisite() {
            var tasks = List.of(
                    task("TASK-001", "D1", Profile.IMPLEMENTATION, List.of()),
                    task("TASK-002", "D2", Profile.IMPLEMENTATION, List.of("TASK-001")));
            var order = TaskDescriptionSubmission.orderTasks(tasks, DeclarationBounds.METHOD_TESTS_AFTER);
            var omitted = List.of(submission("TASK-001", List.of()), submission("TASK-002", List.of()));
            var kept = List.of(submission("TASK-001", List.of()),
                    submission("TASK-002", List.of("TASK-001")));

            var refusedResult = TaskDescriptionSubmission.describe(tasks, order, omitted, table);
            var acceptedResult = TaskDescriptionSubmission.describe(tasks, order, kept, table);

            var refused = assertInstanceOf(TaskDescriptionSubmission.Refused.class, refusedResult,
                    "A submission dropping the prerequisite is refused");
            assertAll("The derivation prerequisite",
                    () -> assertEquals(TaskDescriptionSubmission.INVALID_LINK_ARGS, refused.detail(),
                            "The refusal is invalid_link_args"),
                    () -> assertTrue(refused.message().contains("derivation prerequisite"),
                            "The refusal names the derivation prerequisite"),
                    () -> assertInstanceOf(TaskDescriptionSubmission.Described.class, acceptedResult,
                            "A submission keeping the prerequisite is accepted"));
        }

        @Test
        @DisplayName("accepts a submission that adds an optional cross-deliverable dependency")
        void acceptsOptionalCrossDependency() {
            var tasks = List.of(
                    task("TASK-001", "D1", Profile.IMPLEMENTATION, List.of()),
                    task("TASK-002", "D2", Profile.IMPLEMENTATION, List.of()));
            var order = TaskDescriptionSubmission.orderTasks(tasks, DeclarationBounds.METHOD_TESTS_AFTER);
            var submissions = List.of(submission("TASK-001", List.of()),
                    submission("TASK-002", List.of("TASK-001")));

            var result = TaskDescriptionSubmission.describe(tasks, order, submissions, table);

            assertInstanceOf(TaskDescriptionSubmission.Described.class, result,
                    "An optional cross-deliverable dependency is accepted");
        }

        @Test
        @DisplayName("accepts a submission that keeps the graph acyclic")
        void acceptsAcyclicControl() {
            var tasks = derivedTestFirst();
            var order = TaskDescriptionSubmission.orderTasks(tasks, DeclarationBounds.METHOD_TEST_FIRST);
            var submissions = List.of(submission("TASK-001", List.of()),
                    submission("TASK-002", List.of("TASK-001")),
                    submission("TASK-003", List.of("TASK-001", "TASK-002")));

            var result = TaskDescriptionSubmission.describe(tasks, order, submissions, table);

            assertInstanceOf(TaskDescriptionSubmission.Described.class, result, "An acyclic submission in the recorded order is accepted");
        }
    }
}
