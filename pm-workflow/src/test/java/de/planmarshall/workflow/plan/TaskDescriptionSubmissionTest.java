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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.VerificationDerivation;
import de.planmarshall.core.spi.VerificationDerivation.Derived;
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
import de.planmarshall.core.store.TaskSubmit;
import de.planmarshall.workflow.envelope.EnvelopeBudget;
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

    private static VerificationDerivation derivation(List<String> commands, List<String> unverified) {
        VerificationDerivation mock = createMock(VerificationDerivation.class);
        expect(mock.derive(EasyMock.anyObject())).andReturn(new Derived(commands, unverified)).anyTimes();
        replay(mock);
        return mock;
    }

    private static VerificationDerivation derivation() {
        return derivation(List.of("mvn test"), List.of());
    }

    private static TaskDescriptionSubmission.Packing packing() {
        return TaskDescriptionSubmission.Packing.builder()
                .role("execute-implementer")
                .tools(Set.of("pm.files.write"))
                .moduleByDeliverable(Map.of("D1", "pm-core", "D2", "pm-core", "D3", "pm-workflow"))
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

            var result = TaskDescriptionSubmission.describe(tasks, order, submissions, table, derivation(), packing());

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
        @DisplayName("keeps the snapshot and the held submit of a task that is already in progress")
        void keepsTheSnapshotOfATaskInProgress() {
            var start = TaskSnapshot.measured(List.of(),
                    Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next()));
            var derived = derivedTestFirst();
            // The digest is the contract of a held submit: 64 hexadecimal characters.
            var held = TaskSubmit.builder().end(start).worktreeSha("a".repeat(64)).ownCalls(List.of())
                    .submittedAt(start.takenAt()).build();
            var tasks = List.of(derived.get(0).start().withStartSnapshot(start).withSubmit(held), derived.get(1),
                    derived.get(2));
            var order = TaskDescriptionSubmission.orderTasks(tasks, DeclarationBounds.METHOD_TEST_FIRST);
            var submissions = List.of(submission("TASK-001", List.of()),
                    submission("TASK-002", List.of("TASK-001")), submission("TASK-003", List.of("TASK-002")));

            var result = TaskDescriptionSubmission.describe(tasks, order, submissions, table, derivation(), packing());

            var described = assertInstanceOf(TaskDescriptionSubmission.Described.class, result,
                    "The submission is accepted");
            assertAll("The described task in progress",
                    () -> assertEquals(start, described.tasks().getFirst().snapshot().start(),
                            "The described task keeps its start snapshot"),
                    () -> assertEquals(Optional.of(held), described.tasks().getFirst().heldSubmit(),
                            "The described task keeps its held submit"));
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
                    TaskDescriptionSubmission.describe(tasks, order, outOfOrder, table, derivation(), packing()),
                    "An out-of-order submission is refused");
            var unknownRefused = assertInstanceOf(TaskDescriptionSubmission.Refused.class,
                    TaskDescriptionSubmission.describe(tasks, order, unknown, table, derivation(), packing()),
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
                            List.of(submission("TASK-001", List.of())), table, derivation(), packing()),
                    "A shortened order is refused");
            var duplicateRefused = assertInstanceOf(TaskDescriptionSubmission.Refused.class,
                    TaskDescriptionSubmission.describe(tasks, duplicated,
                            List.of(submission("TASK-001", List.of()), submission("TASK-001", List.of()),
                                    submission("TASK-003", List.of("TASK-001"))), table, derivation(), packing()),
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

            var result = TaskDescriptionSubmission.describe(tasks, order, duplicates, table, derivation(), packing());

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

            var result = TaskDescriptionSubmission.describe(tasks, order, reversed, table, derivation(), packing());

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

            var result = TaskDescriptionSubmission.describe(tasks, order, cyclic, table, derivation(), packing());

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

            var refusedResult = TaskDescriptionSubmission.describe(tasks, order, omitted, table, derivation(), packing());
            var acceptedResult = TaskDescriptionSubmission.describe(tasks, order, kept, table, derivation(), packing());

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

            var result = TaskDescriptionSubmission.describe(tasks, order, submissions, table, derivation(), packing());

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

            var result = TaskDescriptionSubmission.describe(tasks, order, submissions, table, derivation(), packing());

            assertInstanceOf(TaskDescriptionSubmission.Described.class, result, "An acyclic submission in the recorded order is accepted");
        }
    }

    @Nested
    @DisplayName("second derive-verification and envelope packing")
    class VerifyAndPack {

        private final SizeTokenTable table = SizeTokenTable.COMPILED_DEFAULTS;

        private TaskDescriptionSubmission.Result describe(VerificationDerivation port,
                TaskDescriptionSubmission.Packing packing) {
            var tasks = derivedTestFirst();
            var order = TaskDescriptionSubmission.orderTasks(tasks, DeclarationBounds.METHOD_TEST_FIRST);
            var submissions = List.of(submission("TASK-001", List.of()),
                    submission("TASK-002", List.of("TASK-001")), submission("TASK-003", List.of("TASK-002")));
            return TaskDescriptionSubmission.describe(tasks, order, submissions, table, port, packing);
        }

        @Test
        @DisplayName("derives again over the declared paths plus the submitted target files")
        void derivesOverDeclaredAndSubmittedPaths() {
            var declared = task("TASK-001", "D1", Profile.IMPLEMENTATION, List.of());
            var submitted = submission("TASK-001", List.of());
            var paths = new ArrayList<>(declared.targetFiles());
            paths.addAll(submitted.targetFiles());
            VerificationDerivation port = createMock(VerificationDerivation.class);
            expect(port.derive(paths)).andReturn(new Derived(List.of("mvn -pl pm-core verify"), List.of())).once();
            replay(port);
            var order = TaskDescriptionSubmission.orderTasks(List.of(declared),
                    DeclarationBounds.METHOD_TEST_FIRST);

            var result = TaskDescriptionSubmission.describe(List.of(declared), order, List.of(submitted), table,
                    port, packing());

            verify(port);
            var described = assertInstanceOf(TaskDescriptionSubmission.Described.class, result,
                    "The submission is accepted");
            assertEquals(List.of("mvn -pl pm-core verify", "mvn test"),
                    described.tasks().getFirst().verification().commands(),
                    "The new command leads, the declared one stays");
        }

        @Test
        @DisplayName("reports the target files the second derivation returns unverified")
        void reportsUnverifiedTargets() {
            var result = describe(derivation(List.of("mvn test"), List.of("doc/unclaimed.txt")), packing());

            var described = assertInstanceOf(TaskDescriptionSubmission.Described.class, result,
                    "A partly verified submission is accepted");
            assertAll("The unverified targets",
                    () -> assertEquals(3, described.unverified().size(), "Every task names its unverified paths"),
                    () -> assertEquals(List.of("doc/unclaimed.txt"), described.unverified().getFirst().paths(),
                            "The unverified path is carried, not dropped"));
        }

        @Test
        @DisplayName("refuses precondition_unmet when the build map refuses the derivation")
        void refusesOnBuildMapRefusal() {
            VerificationDerivation refusing = createMock(VerificationDerivation.class);
            expect(refusing.derive(EasyMock.anyObject())).andReturn(
                    new VerificationDerivation.Refused(VerificationDerivation.Refused.BUILD_MAP_INVALID)).anyTimes();
            replay(refusing);

            var refused = assertInstanceOf(TaskDescriptionSubmission.Refused.class, describe(refusing, packing()),
                    "A refusing build map refuses the submission");

            assertAll("The build map refusal",
                    () -> assertEquals("precondition_unmet", refused.detail(), "The detail is precondition_unmet"),
                    () -> assertTrue(refused.message().contains(VerificationDerivation.Refused.BUILD_MAP_INVALID),
                            "The message names the build map refusal"));
        }

        @Test
        @DisplayName("refuses verification_criterion_missing for an implementing task without a criterion")
        void refusesTaskWithoutCriterion() {
            var bare = PlanTaskRecord.builder().taskId("TASK-001").deliverableId("D1").title(text())
                    .profile(Profile.IMPLEMENTATION).status(Status.PENDING).dependsOn(List.of())
                    .derivationDependsOn(List.of()).skills(List.of("skill://pm/core/SKILL.md"))
                    .targetFiles(List.of("pm-core/src/main/java/" + text() + ".java"))
                    .verification(Verification.builder().commands(List.of("mvn test")).criteria(List.of())
                            .manual(false).build())
                    .steps(List.of(Step.builder().stepNumber(1).description(text()).status(StepStatus.PENDING)
                            .build()))
                    .build();
            var order = TaskDescriptionSubmission.orderTasks(List.of(bare), DeclarationBounds.METHOD_TEST_FIRST);

            var result = TaskDescriptionSubmission.describe(List.of(bare), order,
                    List.of(submission("TASK-001", List.of())), table, derivation(), packing());

            var refused = assertInstanceOf(TaskDescriptionSubmission.Refused.class, result,
                    "A task without a criterion is refused");
            assertEquals("verification_criterion_missing", refused.detail(),
                    "The detail is verification_criterion_missing");
        }

        @Test
        @DisplayName("packs the tasks into envelopes and stamps each task with its envelope id")
        void packsAndStamps() {
            var described = assertInstanceOf(TaskDescriptionSubmission.Described.class,
                    describe(derivation(), packing()), "The submission is accepted");

            var packedIds = described.envelopes().stream().flatMap(envelope -> envelope.taskIds().stream()).toList();
            assertAll("The packing",
                    () -> assertFalse(described.envelopes().isEmpty(), "The tasks are packed into envelopes"),
                    () -> assertEquals(List.of("TASK-001", "TASK-002", "TASK-003"), packedIds,
                            "Every task is packed once in dependency order"),
                    () -> assertTrue(described.tasks().stream().allMatch(task -> task.envelopeId() != null),
                            "Every task carries its envelope id"),
                    () -> assertEquals(described.envelopes().getFirst().envelopeId(),
                            described.tasks().getFirst().envelopeId(), "The first task is in the first envelope"));
        }

        @Test
        @DisplayName("splits the envelopes when the operator budget holds one task only")
        void operatorBudgetSplitsTheEnvelopes() {
            var tight = TaskDescriptionSubmission.Packing.builder().envelopeBudgetTokens(25_000L)
                    .roleContextBudgetTokens(400_000L).role("execute-implementer").tools(Set.of("pm.files.write"))
                    .moduleByDeliverable(Map.of("D1", "pm-core")).build();

            var wide = assertInstanceOf(TaskDescriptionSubmission.Described.class,
                    describe(derivation(), packing()), "The wide budget is accepted");
            var split = assertInstanceOf(TaskDescriptionSubmission.Described.class,
                    describe(derivation(), tight), "The tight budget is accepted");

            assertAll("The operator budget",
                    () -> assertEquals(EnvelopeBudget.Source.OPERATOR, split.budget().source(),
                            "The operator value wins over the role"),
                    () -> assertEquals(25_000L, split.budget().tokens(), "The budget is the operator value"),
                    () -> assertTrue(split.envelopes().size() > wide.envelopes().size(),
                            "A tighter budget opens more envelopes"));
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(nullValues = "-", value = {
                "ROLE, -, 200000, 150000, 200000",
                "PROFILE, -, -, 150000, 150000",
                "COMPILED, -, -, -, 400000"})
        @DisplayName("resolves the budget by precedence: operator, role, harness, compiled fallback")
        void budgetPrecedence(EnvelopeBudget.Source source, Long operator, Long role, Long harness, long expected) {
            var packing = TaskDescriptionSubmission.Packing.builder().envelopeBudgetTokens(operator)
                    .roleContextBudgetTokens(role).harnessFallbackTokens(harness).role("execute-implementer")
                    .tools(Set.of("pm.files.write")).moduleByDeliverable(Map.of("D1", "pm-core")).build();

            var described = assertInstanceOf(TaskDescriptionSubmission.Described.class,
                    describe(derivation(), packing), "The submission is accepted");

            assertAll("The resolved budget",
                    () -> assertEquals(source, described.budget().source(), "The source follows the precedence"),
                    () -> assertEquals(expected, described.budget().tokens(), "The budget is the source's value"));
        }

        @Test
        @DisplayName("caps a fallback at the long-context threshold of the role's model")
        void fallbackIsCappedAtTheThreshold() {
            var packing = TaskDescriptionSubmission.Packing.builder().longContextThresholdTokens(200_000L)
                    .role("execute-implementer").tools(Set.of("pm.files.write"))
                    .moduleByDeliverable(Map.of("D1", "pm-core")).build();

            var described = assertInstanceOf(TaskDescriptionSubmission.Described.class,
                    describe(derivation(), packing), "The submission is accepted");

            assertAll("The threshold",
                    () -> assertEquals(200_000L, described.budget().tokens(), "The fallback is capped"),
                    () -> assertTrue(described.budget().capped(), "The resolution names the cap"));
        }

        @Test
        @DisplayName("refuses a packing that names no module for a deliverable")
        void refusesPackingWithoutModule() {
            var packing = TaskDescriptionSubmission.Packing.builder().role("execute-implementer")
                    .tools(Set.of()).moduleByDeliverable(Map.of()).build();
            var port = derivation();

            assertThrows(IllegalArgumentException.class, () -> describe(port, packing),
                    "A deliverable without a module is refused");
        }
    }
}
