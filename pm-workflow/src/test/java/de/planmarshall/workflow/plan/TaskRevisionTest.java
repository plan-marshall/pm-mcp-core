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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;


import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.FindingStatus;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.ResolveState;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.findings.TransmitOutcome;
import de.planmarshall.core.spi.VerificationDerivation;
import de.planmarshall.core.spi.VerificationDerivation.Derived;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskRecord.Profile;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.PlanTaskRecord.Step;
import de.planmarshall.core.store.PlanTaskRecord.StepStatus;
import de.planmarshall.core.store.PlanTaskRecord.Verification;
import de.planmarshall.workflow.envelope.SizeTokenTable;

/**
 * The pure logic of {@code plan.revise-tasks} ({@link TaskRevision}): the targeted revision offered only for a task
 * carrying a blocking finding, never adding or deleting a task, the {@code fix_unchanged} refusal of an unchanged
 * revalidation and the loop-back budget.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
@DisplayName("Task revision")
class TaskRevisionTest {

    private static PlanTaskRecord task(String id, String deliverable, List<String> dependsOn) {
        return task(id, deliverable, Profile.IMPLEMENTATION, dependsOn, dependsOn);
    }

    private static PlanTaskRecord task(String id, String deliverable, Profile profile, List<String> dependsOn) {
        return task(id, deliverable, profile, dependsOn, dependsOn);
    }

    private static PlanTaskRecord task(String id, String deliverable, Profile profile, List<String> dependsOn,
            List<String> derivationDependsOn) {
        return PlanTaskRecord.builder()
                .taskId(id)
                .deliverableId(deliverable)
                .title(Generators.letterStrings(4, 20).next())
                .profile(profile)
                .status(Status.PENDING)
                .dependsOn(dependsOn)
                .derivationDependsOn(derivationDependsOn)
                .skills(List.of("skill://pm/core/SKILL.md"))
                .targetFiles(List.of("pm-core/src/main/java/A.java"))
                .verification(Verification.builder().commands(List.of("mvn test"))
                        .criteria(List.of("the test is green")).manual(false).build())
                .steps(List.of(Step.builder().stepNumber(1).description(Generators.letterStrings(4, 20).next())
                        .status(StepStatus.PENDING).build()))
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

    private static Finding finding(boolean blocking, Resolution resolution) {
        return Finding.builder()
                .formatVersion(Finding.FORMAT_VERSION)
                .findingId("F-1")
                .source(FindingSourceKind.SELF_REVIEW)
                .severity(Severity.MAJOR)
                .raisedAtHead("a".repeat(40))
                .blocking(blocking)
                .status(FindingStatus.OPEN)
                .resolution(resolution)
                .summary("The finding of the task")
                .transmitOutcome(TransmitOutcome.PENDING)
                .resolveState(ResolveState.NOT_APPLICABLE)
                .createdAt(Instant.parse("2026-12-21T00:00:00Z"))
                .build();
    }

    private static TaskRevision.Revision revision(String taskId) {
        return new TaskRevision.Revision(taskId, "The revised description",
                List.of(Step.builder().stepNumber(1).description(Generators.letterStrings(4, 20).next())
                        .status(StepStatus.PENDING).build()),
                List.of("pm-core/src/main/java/B.java"), List.of());
    }

    @Nested
    @DisplayName("revise")
    class Revise {

        private final List<PlanTaskRecord> tasks = List.of(task("TASK-001", "D1", List.of()),
                task("TASK-002", "D1", List.of("TASK-001")));

        @Test
        @DisplayName("offers and applies the revision only for a task with a blocking finding")
        void revisesOnlyWithBlockingFinding() {
            var result = TaskRevision.revise(tasks, revision("TASK-001"),
                    List.of(finding(true, Resolution.PENDING)), SizeTokenTable.COMPILED_DEFAULTS, derivation());

            var done = assertInstanceOf(TaskRevision.Done.class, result, "The revision is accepted");
            var revised = done.tasks().getFirst();
            assertAll("The revision",
                    () -> assertEquals("revised", done.outcome(), "The outcome is revised"),
                    () -> assertEquals(2, done.tasks().size(), "The task set keeps its size"),
                    () -> assertEquals("The revised description", revised.title(),
                            "The task carries the new description"),
                    () -> assertEquals(List.of("pm-core/src/main/java/B.java"), revised.targetFiles(),
                            "The task carries the new target files"));
        }

        @Test
        @DisplayName("refuses a task without a blocking finding")
        void refusesWithoutBlockingFinding() {
            var result = TaskRevision.revise(tasks, revision("TASK-001"),
                    List.of(finding(false, Resolution.PENDING)), SizeTokenTable.COMPILED_DEFAULTS, derivation());

            var refused = assertInstanceOf(TaskRevision.Refused.class, result,
                    "A task without a blocking finding is refused");
            assertEquals(TaskRevision.REVISE_NOT_OFFERED, refused.detail(),
                    "The refusal is revise_not_offered");
        }

        @Test
        @DisplayName("refuses a revision that would add a task")
        void refusesAddingTask() {
            var result = TaskRevision.revise(tasks, revision("TASK-003"),
                    List.of(finding(true, Resolution.PENDING)), SizeTokenTable.COMPILED_DEFAULTS, derivation());

            var refused = assertInstanceOf(TaskRevision.Refused.class, result,
                    "A revision naming a new task is refused");
            assertEquals(TaskRevision.INVALID_LINK_ARGS, refused.detail(),
                    "The refusal is invalid_link_args");
        }

        @Test
        @DisplayName("refuses a revision that omits its method-order dependency")
        void refusesMissingMethodOrderDependency() {
            var missing = new TaskRevision.Revision("TASK-002", "The revised module test",
                    List.of(Step.builder().stepNumber(1).description("step").status(StepStatus.PENDING).build()),
                    List.of("pm-core/src/main/java/B.java"), List.of());

            var result = TaskRevision.revise(tasks, missing, List.of(finding(true, Resolution.PENDING)),
                    SizeTokenTable.COMPILED_DEFAULTS, derivation());

            var refused = assertInstanceOf(TaskRevision.Refused.class, result,
                    "A revision omitting its predecessor is refused");
            assertAll("The method-order dependency refusal",
                    () -> assertEquals(TaskRevision.INVALID_LINK_ARGS, refused.detail(),
                            "The refusal is invalid_link_args"),
                    () -> assertTrue(refused.message().contains("method-order predecessor"),
                            "The refusal names the missing predecessor"));
        }

        @Test
        @DisplayName("removes an optional dependency while preserving the required derivation predecessor")
        void removesOptionalDependency() {
            var chain = List.of(
                    task("TASK-001", "D1", Profile.MODULE_TESTING, List.of()),
                    task("TASK-002", "D1", Profile.IMPLEMENTATION, List.of("TASK-001")),
                    task("TASK-003", "D1", Profile.VERIFICATION, List.of("TASK-001", "TASK-002"),
                            List.of("TASK-002")));
            var revision = new TaskRevision.Revision("TASK-003", "The revised verification task",
                    List.of(Step.builder().stepNumber(1).description("step").status(StepStatus.PENDING).build()),
                    List.of("pm-core/src/main/java/B.java"), List.of("TASK-002"));

            var result = TaskRevision.revise(chain, revision, List.of(finding(true, Resolution.PENDING)),
                    SizeTokenTable.COMPILED_DEFAULTS, derivation());

            var done = assertInstanceOf(TaskRevision.Done.class, result,
                    "A revision dropping only the optional dependency is accepted");
            var revised = done.tasks().stream().filter(task -> "TASK-003".equals(task.taskId()))
                    .findFirst().orElseThrow();
            assertEquals(List.of("TASK-002"), revised.dependsOn(),
                    "The required predecessor stays, optional removed");
        }

        @Test
        @DisplayName("ignores a removed task when checking the required predecessor")
        void ignoresRemovedPredecessor() {
            var removed = task("TASK-002", "D2", List.of("TASK-001")).removed(
                    PlanTaskRecord.Disposition.builder().by(PlanTaskRecord.DispositionBy.OUTLINE_GATE)
                            .reason("the deliverable was dropped")
                            .recordedAt(Instant.parse("2026-12-21T00:00:00Z")).build());
            var chain = List.of(
                    task("TASK-001", "D1", List.of()),
                    removed,
                    task("TASK-003", "D2", Profile.IMPLEMENTATION, List.of("TASK-001"), List.of("TASK-001")));
            var revision = new TaskRevision.Revision("TASK-003", "The revised head",
                    List.of(Step.builder().stepNumber(1).description("step").status(StepStatus.PENDING).build()),
                    List.of("pm-core/src/main/java/B.java"), List.of("TASK-001"));

            var result = TaskRevision.revise(chain, revision, List.of(finding(true, Resolution.PENDING)),
                    SizeTokenTable.COMPILED_DEFAULTS, derivation());

            var done = assertInstanceOf(TaskRevision.Done.class, result,
                    "A removed task is not a required predecessor");
            var revised = done.tasks().stream().filter(task -> "TASK-003".equals(task.taskId()))
                    .findFirst().orElseThrow();
            assertEquals(List.of("TASK-001"), revised.dependsOn(),
                    "The revision keeps only its approved prerequisite");
        }

        @Test
        @DisplayName("keeps a prerequisite on the first nonterminal task after completed history")
        void keepsPrerequisiteAfterCompletedHistory() {
            var completed = task("TASK-002", "D2", Profile.IMPLEMENTATION, List.of()).start().complete();
            var chain = List.of(
                    task("TASK-001", "D1", List.of()),
                    completed,
                    task("TASK-003", "D2", Profile.VERIFICATION, List.of("TASK-002", "TASK-001"),
                            List.of("TASK-002", "TASK-001")));
            var revision = new TaskRevision.Revision("TASK-003", "The revised verification",
                    List.of(Step.builder().stepNumber(1).description("step").status(StepStatus.PENDING).build()),
                    List.of("pm-core/src/main/java/B.java"), List.of("TASK-002"));

            var result = TaskRevision.revise(chain, revision, List.of(finding(true, Resolution.PENDING)),
                    SizeTokenTable.COMPILED_DEFAULTS, derivation());

            var refused = assertInstanceOf(TaskRevision.Refused.class, result,
                    "Dropping the approved prerequisite is refused");
            assertAll("The prerequisite refusal",
                    () -> assertEquals(TaskRevision.INVALID_LINK_ARGS, refused.detail(),
                            "The refusal is invalid_link_args"),
                    () -> assertTrue(refused.message().contains("derivation prerequisite"),
                            "The refusal names the derivation prerequisite"));
        }

        @Test
        @DisplayName("lets a revision remove an optional cross-deliverable dependency")
        void removesOptionalCrossDependency() {
            var chain = List.of(
                    task("TASK-001", "D1", List.of()),
                    task("TASK-002", "D2", Profile.IMPLEMENTATION, List.of("TASK-001"), List.of()));
            var revision = new TaskRevision.Revision("TASK-002", "The revised dependent",
                    List.of(Step.builder().stepNumber(1).description("step").status(StepStatus.PENDING).build()),
                    List.of("pm-core/src/main/java/B.java"), List.of());

            var result = TaskRevision.revise(chain, revision, List.of(finding(true, Resolution.PENDING)),
                    SizeTokenTable.COMPILED_DEFAULTS, derivation());

            var done = assertInstanceOf(TaskRevision.Done.class, result,
                    "A task-owned cross dependency may be removed");
            var revised = done.tasks().stream().filter(task -> "TASK-002".equals(task.taskId()))
                    .findFirst().orElseThrow();
            assertEquals(List.of(), revised.dependsOn(), "The optional cross dependency is removed");
        }

        @Test
        @DisplayName("refuses a revision that repeats a dependency")
        void refusesDuplicateDependency() {
            var repeated = new TaskRevision.Revision("TASK-001", "The repeated revision",
                    List.of(Step.builder().stepNumber(1).description("step").status(StepStatus.PENDING).build()),
                    List.of("pm-core/src/main/java/B.java"), List.of("TASK-002", "TASK-002"));

            var result = TaskRevision.revise(tasks, repeated, List.of(finding(true, Resolution.PENDING)),
                    SizeTokenTable.COMPILED_DEFAULTS, derivation());

            var refused = assertInstanceOf(TaskRevision.Refused.class, result,
                    "A repeated dependency is refused");
            assertEquals(TaskRevision.INVALID_LINK_ARGS, refused.detail(),
                    "The refusal is invalid_link_args");
        }

        @Test
        @DisplayName("refuses a revision closing a cycle")
        void refusesCycle() {
            var cyclic = new TaskRevision.Revision("TASK-001", "The cyclic revision",
                    List.of(Step.builder().stepNumber(1).description("step").status(StepStatus.PENDING).build()),
                    List.of("pm-core/src/main/java/B.java"), List.of("TASK-002"));

            var result = TaskRevision.revise(tasks, cyclic, List.of(finding(true, Resolution.PENDING)),
                    SizeTokenTable.COMPILED_DEFAULTS, derivation());

            var refused = assertInstanceOf(TaskRevision.Refused.class, result,
                    "A revision closing a cycle is refused");
            assertEquals("task_dependency_cycle", refused.detail(), "The refusal names the cycle");
        }
    }

    @Nested
    @DisplayName("revalidate and loop_back_outline")
    class ClosingSubmits {

        @Test
        @DisplayName("refuses revalidate with fix_unchanged when no task changed and accepts a change")
        void revalidateCurrency() {
            var unchanged = assertInstanceOf(TaskRevision.Refused.class, TaskRevision.revalidate(false),
                    "An unchanged revalidate is refused");
            var changed = assertInstanceOf(TaskRevision.Done.class, TaskRevision.revalidate(true),
                    "A changed revalidate is accepted");

            assertAll("The revalidate outcomes",
                    () -> assertEquals(TaskRevision.FIX_UNCHANGED, unchanged.detail(),
                            "The detail is fix_unchanged"),
                    () -> assertEquals("revalidated", changed.outcome(), "The outcome is revalidated"));
        }

        @Test
        @DisplayName("refuses the loop-back over its budget and accepts it within the budget")
        void loopBackBudget() {
            var within = TaskRevision.loopBackOutline("The outline needs a rework", 0,
                    TaskRevision.LOOP_BACK_BUDGET);
            var over = TaskRevision.loopBackOutline("The outline needs a rework", 1,
                    TaskRevision.LOOP_BACK_BUDGET);
            var badReason = TaskRevision.loopBackOutline("", 0, TaskRevision.LOOP_BACK_BUDGET);

            assertAll("The loop-back outcomes",
                    () -> assertEquals(TaskRevision.LOOP_BACK_OUTLINE,
                            assertInstanceOf(TaskRevision.Done.class, within, "Within the budget is accepted")
                                    .outcome(), "The outcome is loop_back_outline"),
                    () -> assertEquals(TaskRevision.LOOP_BACK_BUDGET_EXHAUSTED,
                            assertInstanceOf(TaskRevision.Refused.class, over, "Over the budget is refused")
                                    .detail(), "The refusal names the exhausted budget"),
                    () -> assertEquals(TaskRevision.INVALID_LINK_ARGS,
                            assertInstanceOf(TaskRevision.Refused.class, badReason, "An empty reason is refused")
                                    .detail(), "The refusal is invalid_link_args"));
        }

        @Test
        @DisplayName("accepts a 2000-character reason and refuses a longer one")
        void loopBackReasonBounds() {
            var accepted = TaskRevision.loopBackOutline("a".repeat(2000), 0, TaskRevision.LOOP_BACK_BUDGET);
            var refused = TaskRevision.loopBackOutline("a".repeat(2001), 0, TaskRevision.LOOP_BACK_BUDGET);

            assertAll("The reason bounds",
                    () -> assertInstanceOf(TaskRevision.Done.class, accepted, "2000 characters are accepted"),
                    () -> assertInstanceOf(TaskRevision.Refused.class, refused, "2001 characters are refused"));
        }
    }

    @Nested
    @DisplayName("second derive-verification of a revision")
    class Rederivation {

        private final List<PlanTaskRecord> tasks = List.of(task("TASK-001", "D1", List.of()));

        @Test
        @DisplayName("derives again over the paths before the revision plus the revised target files")
        void derivesOverOldAndRevisedPaths() {
            VerificationDerivation port = createMock(VerificationDerivation.class);
            expect(port.derive(List.of("pm-core/src/main/java/A.java", "pm-core/src/main/java/B.java")))
                    .andReturn(new Derived(List.of("mvn -pl pm-core verify"), List.of("doc/unclaimed.txt")))
                    .once();
            replay(port);

            var result = TaskRevision.revise(tasks, revision("TASK-001"),
                    List.of(finding(true, Resolution.PENDING)), SizeTokenTable.COMPILED_DEFAULTS, port);

            verify(port);
            var done = assertInstanceOf(TaskRevision.Done.class, result, "The revision is accepted");
            assertAll("The re-derived revision",
                    () -> assertEquals(List.of("mvn -pl pm-core verify", "mvn test"),
                            done.tasks().getFirst().verification().commands(),
                            "The revised scope adds its command"),
                    () -> assertEquals(List.of("doc/unclaimed.txt"), done.unverified(),
                            "The unverified path is carried"));
        }

        @Test
        @DisplayName("gives a verification task without a verification the derived commands, and none when none derive")
        void rederivesTaskWithoutVerification() {
            var bare = PlanTaskRecord.builder().taskId("TASK-001").deliverableId("D1")
                    .title(Generators.letterStrings(4, 20).next()).profile(Profile.VERIFICATION)
                    .status(Status.PENDING).dependsOn(List.of()).derivationDependsOn(List.of())
                    .skills(List.of("skill://pm/core/SKILL.md"))
                    .targetFiles(List.of("pm-core/src/main/java/A.java"))
                    .steps(List.of(Step.builder().stepNumber(1).description(Generators.letterStrings(4, 20).next())
                            .status(StepStatus.PENDING).build()))
                    .build();
            var findings = List.of(finding(true, Resolution.PENDING));

            var derived = assertInstanceOf(TaskRevision.Done.class, TaskRevision.revise(List.of(bare),
                            revision("TASK-001"), findings, SizeTokenTable.COMPILED_DEFAULTS, derivation()),
                    "The revision with a derived command is accepted");
            var underived = assertInstanceOf(TaskRevision.Done.class, TaskRevision.revise(List.of(bare),
                            revision("TASK-001"), findings, SizeTokenTable.COMPILED_DEFAULTS,
                            derivation(List.of(), List.of("pm-core/src/main/java/B.java"))),
                    "The revision without a derived command is accepted");

            assertAll("The task without a verification",
                    () -> assertEquals(List.of("mvn test"), derived.tasks().getFirst().verification().commands(),
                            "The derived command becomes the verification"),
                    () -> assertNull(underived.tasks().getFirst().verification(),
                            "No verification is invented without a command"),
                    () -> assertEquals(List.of("pm-core/src/main/java/B.java"), underived.unverified(),
                            "The unverified path is still carried"));
        }

        @Test
        @DisplayName("refuses precondition_unmet when the build map refuses the derivation")
        void refusesOnBuildMapRefusal() {
            VerificationDerivation refusing = createMock(VerificationDerivation.class);
            expect(refusing.derive(EasyMock.anyObject())).andReturn(
                    new VerificationDerivation.Refused(VerificationDerivation.Refused.BUILD_MAP_UNSEEDED)).once();
            replay(refusing);

            var result = TaskRevision.revise(tasks, revision("TASK-001"),
                    List.of(finding(true, Resolution.PENDING)), SizeTokenTable.COMPILED_DEFAULTS, refusing);

            var refused = assertInstanceOf(TaskRevision.Refused.class, result, "The revision is refused");
            assertEquals("precondition_unmet", refused.detail(), "The detail is precondition_unmet");
        }

        @Test
        @DisplayName("refuses verification_criterion_missing for a revised task without a criterion")
        void refusesRevisionWithoutCriterion() {
            var bare = PlanTaskRecord.builder().taskId("TASK-001").deliverableId("D1")
                    .title(Generators.letterStrings(4, 20).next()).profile(Profile.MODULE_TESTING)
                    .status(Status.PENDING).dependsOn(List.of()).derivationDependsOn(List.of())
                    .skills(List.of("skill://pm/core/SKILL.md"))
                    .targetFiles(List.of("pm-core/src/test/java/ATest.java"))
                    .verification(Verification.builder().commands(List.of("mvn test")).criteria(List.of())
                            .manual(false).build())
                    .steps(List.of(Step.builder().stepNumber(1).description(Generators.letterStrings(4, 20).next())
                            .status(StepStatus.PENDING).build()))
                    .build();

            var result = TaskRevision.revise(List.of(bare), revision("TASK-001"),
                    List.of(finding(true, Resolution.PENDING)), SizeTokenTable.COMPILED_DEFAULTS, derivation());

            var refused = assertInstanceOf(TaskRevision.Refused.class, result, "The revision is refused");
            assertEquals("verification_criterion_missing", refused.detail(),
                    "The detail is verification_criterion_missing");
        }
    }
}
