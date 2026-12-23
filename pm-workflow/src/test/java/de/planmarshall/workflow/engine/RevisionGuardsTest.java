/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import static de.planmarshall.workflow.engine.ReplanFixtures.changed;
import static de.planmarshall.workflow.engine.ReplanFixtures.judgment;
import static de.planmarshall.workflow.engine.ReplanFixtures.kept;
import static de.planmarshall.workflow.engine.ReplanFixtures.newTask;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.OutlineStore;
import de.planmarshall.core.store.OutlineStore.DeliveryStatus;
import de.planmarshall.core.store.OutlineStoreFile;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.ReplanRecord.Change;
import de.planmarshall.core.store.ReplanRecord.Reentry;
import de.planmarshall.workflow.engine.ReplanActions.Defer;
import de.planmarshall.workflow.engine.ReplanActions.FollowUpPlan;
import de.planmarshall.workflow.engine.ReplanActions.NewTask;
import de.planmarshall.workflow.engine.ReplanActions.Reintegrate;
import de.planmarshall.workflow.engine.ReplanActions.RevisedDeliverable;
import de.planmarshall.workflow.engine.ReplanActions.Revision;
import de.planmarshall.workflow.engine.ReplanActions.Split;
import de.planmarshall.workflow.engine.ReplanActions.Submit;
import de.planmarshall.workflow.engine.RevisionGuards.Passed;
import de.planmarshall.workflow.engine.RevisionGuards.Rejected;

/**
 * The guards of a revision of a running plan (PM-WF-17): the checks that are re-planning's own, and the outline
 * rules, the plan-task graph and the mechanical plan gate it calls. Each refusal has its matched control, the same
 * revision without the one fault, which passes. The check names and the code are the contract of the closing link.
 */
@EnableGeneratorController
@DisplayName("RevisionGuards")
class RevisionGuardsTest {

    @TempDir
    Path base;

    private ReplanFixtures plan;

    private OutlineRecord outline;

    @BeforeEach
    void createPlan() {
        plan = new ReplanFixtures(base);
        outline = plan.outlineStore().current().outlineRecord();
    }

    private List<RevisedDeliverable> allKeptBut(RevisedDeliverable... changed) {
        var revised = new ArrayList<RevisedDeliverable>();
        for (var deliverable : outline.deliverables()) {
            var replaced = Arrays.stream(changed)
                    .filter(candidate -> candidate.number() == deliverable.number()).findFirst();
            revised.add(replaced.orElseGet(() -> kept(outline, deliverable.number())));
        }
        Arrays.stream(changed).filter(candidate -> outline.deliverable(candidate.number()).isEmpty())
                .forEach(revised::add);
        return revised;
    }

    private Submit reintegrate(List<RevisedDeliverable> deliverables, List<NewTask> tasks) {
        return new Reintegrate(judgment(), new Revision(deliverables, tasks, null), Reentry.EXECUTE);
    }

    private Rejected rejected(Submit submit) {
        return assertInstanceOf(Rejected.class, RevisionGuards.check(plan.guards(submit)),
                "the revision is rejected by a guard");
    }

    private Passed passed(Submit submit) {
        return assertInstanceOf(Passed.class, RevisionGuards.check(plan.guards(submit)),
                "the revision passes every guard");
    }

    private RevisedDeliverable amended(int number) {
        return changed(outline, number, Change.AMENDED);
    }

    private IntentRecord intentWithout(String criterion) {
        return ReplanFixtures.intent(plan.intentStore().current().intentRecord().criteria().stream()
                .filter(candidate -> !candidate.id().equals(criterion)).toList());
    }

    @Nested
    @DisplayName("a revision that passes")
    class Passing {

        @Test
        @DisplayName("amends a deliverable and adds its task, numbered after the highest existing task")
        void amendsWithNewTask() {
            var passed = passed(reintegrate(allKeptBut(amended(3)), List.of(newTask("fix", 3, "TASK-003"))));

            assertAll(
                    () -> assertEquals(Map.of(1, Change.KEPT, 2, Change.KEPT, 3, Change.AMENDED), passed.changes(),
                            "the changes name every deliverable"),
                    () -> assertTrue(passed.moved().isEmpty(), "no deliverable is moved out"),
                    () -> assertEquals(List.of("TASK-004"), passed.created().stream().map(PlanTaskRecord::taskId)
                            .toList(), "the new task continues the numbering"),
                    () -> assertEquals(List.of("TASK-003"), passed.created().getFirst().dependsOn(),
                            "the new task keeps its dependency"),
                    () -> assertEquals("D3", passed.created().getFirst().deliverableId(),
                            "the new task names its deliverable"));
        }

        @Test
        @DisplayName("resolves the dependency of a new task on another new task by its key")
        void resolvesKeys() {
            var passed = passed(reintegrate(allKeptBut(amended(3)),
                    List.of(newTask("second", 3, "first"), newTask("first", 3))));

            assertEquals(List.of("TASK-005"), passed.created().getFirst().dependsOn(),
                    "the key resolves to the id of its task");
        }

        @Test
        @DisplayName("removes a deliverable with its tasks, the status removed, and nothing of the others")
        void removesDeliverable() {
            var passed = passed(new Defer(judgment(),
                    new Revision(allKeptBut(changed(outline, 3, Change.REMOVED)), List.of(), intentWithout("AC-3")),
                    List.of()));

            assertAll(
                    () -> assertEquals(Map.of(3, DeliveryStatus.REMOVED), passed.moved(),
                            "the deliverable is moved out as removed"),
                    () -> assertEquals(List.of("TASK-003"), passed.removed().stream().map(PlanTaskRecord::taskId)
                            .toList(), "only its task is removed"),
                    () -> assertEquals(PlanTaskRecord.Status.REMOVED, passed.removed().getFirst().status(),
                            "the task takes the status removed"),
                    () -> assertEquals(3, passed.outline().deliverables().size(),
                            "the stored outline keeps the moved deliverable"));
        }

        @Test
        @DisplayName("removes the transitive dependents of a moved deliverable's task with it")
        void removesDependents() {
            var revised = allKeptBut(changed(outline, 1, Change.REMOVED),
                    new RevisedDeliverable(2, Change.AMENDED, outline.deliverable(2).orElseThrow().title(),
                            ReplanFixtures.deliverable(2, List.of(), "AC-2")));

            var passed = passed(new Defer(judgment(), new Revision(revised, List.of(newTask("again", 2)),
                    intentWithout("AC-1")), List.of()));

            assertEquals(List.of("TASK-001", "TASK-002"), passed.removed().stream().map(PlanTaskRecord::taskId)
                    .toList(), "the dependent task is removed with it");
        }

        @Test
        @DisplayName("adds a new deliverable under a number the outline never held")
        void addsNewDeliverable() {
            var added = new RevisedDeliverable(4, Change.NEW, "Deliverable four",
                    ReplanFixtures.deliverable(4, List.of(3), "AC-3"));

            var passed = passed(reintegrate(allKeptBut(added), List.of(newTask("four", 4))));

            assertEquals(4, passed.outline().deliverables().size(), "the outline holds the new deliverable");
        }
    }

    @Nested
    @DisplayName("re-planning's own checks")
    class OwnChecks {

        @Test
        @DisplayName("refuses a corrected decision the plan's log does not hold; the held one passes")
        void correctsUnknown() {
            var unknown = new Reintegrate(judgment("D-0099"), new Revision(allKeptBut(amended(3)), List.of(), null),
                    Reentry.EXECUTE);
            var known = new Reintegrate(judgment("D-0001"), new Revision(allKeptBut(amended(3)), List.of(), null),
                    Reentry.EXECUTE);

            var rejected = rejected(unknown);

            assertAll(
                    () -> assertEquals(RevisionGuards.INVALID_LINK_ARGS, rejected.code(),
                            "the refusal is invalid_link_args"),
                    () -> assertEquals(RevisionGuards.CORRECTS_UNKNOWN, rejected.check(),
                            "the refusal names the check"),
                    () -> assertTrue(rejected.detail().contains("D-0099"), "the refusal names the decision"),
                    () -> passed(known));
        }

        @Test
        @DisplayName("refuses a new deliverable under a number the outline holds")
        void reusedNumber() {
            var reused = new RevisedDeliverable(3, Change.NEW, "Deliverable again",
                    ReplanFixtures.deliverable(3, List.of(), "AC-3"));

            assertEquals(RevisionGuards.DELIVERABLE_ID_REUSED,
                    rejected(reintegrate(List.of(kept(outline, 1), kept(outline, 2), reused), List.of())).check(),
                    "a held number is not reused");
        }

        @Test
        @DisplayName("refuses a new deliverable under the number of a deliverable removed earlier")
        void reusedNumberOfRemoved() {
            plan.committed(transaction -> new OutlineStoreFile(plan.scope()).accept(
                    transaction, new OutlineStore.Revision(2, ReplanFixtures.AT,
                            "TASK-001", new OutlineRecord(outline.summary(), outline.overview(),
                                    List.of(outline.deliverable(1).orElseThrow(),
                                            outline.deliverable(2).orElseThrow()))),
                    Map.of()));
            outline = plan.outlineStore().current().outlineRecord();
            var reused = new RevisedDeliverable(3, Change.NEW, "Deliverable again",
                    ReplanFixtures.deliverable(3, List.of(), "AC-3"));

            assertEquals(RevisionGuards.DELIVERABLE_ID_REUSED,
                    rejected(reintegrate(allKeptBut(reused), List.of())).check(),
                    "a number of the history is not reused");
        }

        @Test
        @DisplayName("refuses a deliverable the plan does not hold")
        void unknownDeliverable() {
            var unknown = new RevisedDeliverable(7, Change.AMENDED, "Deliverable seven",
                    ReplanFixtures.deliverable(7, List.of(), "AC-3"));

            assertEquals(RevisionGuards.DELIVERABLE_UNKNOWN,
                    rejected(reintegrate(allKeptBut(unknown), List.of())).check(),
                    "an unknown deliverable is refused");
        }

        @Test
        @DisplayName("refuses a revised outline that leaves an active deliverable out")
        void missingDeliverable() {
            assertEquals(RevisionGuards.DELIVERABLE_MISSING,
                    rejected(reintegrate(List.of(kept(outline, 1), amended(3)), List.of())).check(),
                    "every active deliverable is named");
        }

        @Test
        @DisplayName("refuses a kept deliverable whose title differs from the stored one")
        void keptChanged() {
            var retitled = new RevisedDeliverable(2, Change.KEPT, "Another title", null);

            assertEquals(RevisionGuards.KEPT_DELIVERABLE_CHANGED,
                    rejected(reintegrate(allKeptBut(retitled, amended(3)), List.of())).check(),
                    "a kept deliverable stays as it is");
        }

        @Test
        @DisplayName("refuses a revision that removes or defers the last remaining deliverable")
        void lastDeliverable() {
            var all = List.of(changed(outline, 1, Change.REMOVED), changed(outline, 2, Change.REMOVED),
                    changed(outline, 3, Change.DEFERRED));

            assertEquals(RevisionGuards.LAST_DELIVERABLE_REMOVED,
                    rejected(new Defer(judgment(), new Revision(all, List.of(), null),
                            List.of(new FollowUpPlan("Later", "The rest of the plan")))).check(),
                    "one deliverable remains in the plan");
        }

        @Test
        @DisplayName("refuses a new task of a kept deliverable; the same task of the amended one passes")
        void newTaskOfKeptDeliverable() {
            var rejected = rejected(reintegrate(allKeptBut(amended(3)), List.of(newTask("fix", 2))));

            assertAll(
                    () -> assertEquals(RevisionGuards.NEW_TASK_DELIVERABLE, rejected.check(),
                            "a new task belongs to an amended or new deliverable"),
                    () -> passed(reintegrate(allKeptBut(amended(3)), List.of(newTask("fix", 3)))));
        }

        @Test
        @DisplayName("refuses two new tasks under one key")
        void duplicateKey() {
            assertEquals(RevisionGuards.NEW_TASK_INVALID,
                    rejected(reintegrate(allKeptBut(amended(3)), List.of(newTask("fix", 3), newTask("fix", 3))))
                            .check(),
                    "a key names one new task");
        }
    }

    @Nested
    @DisplayName("the shape of each action")
    class Shape {

        @Test
        @DisplayName("reintegrate_in_plan defers nothing, and a re-entry at the outline carries no new task")
        void reintegrateShape() {
            var deferring = reintegrate(allKeptBut(changed(outline, 3, Change.DEFERRED)), List.of());
            var outlineWithTask = new Reintegrate(judgment(),
                    new Revision(allKeptBut(amended(3)), List.of(newTask("fix", 3)), null), Reentry.OUTLINE);

            assertAll(
                    () -> assertEquals(RevisionGuards.ACTION_SHAPE, rejected(deferring).check(),
                            "a reintegration defers no deliverable"),
                    () -> assertEquals(RevisionGuards.ACTION_SHAPE, rejected(outlineWithTask).check(),
                            "an outline re-entry carries no task"));
        }

        @Test
        @DisplayName("split_change defers at least one deliverable to exactly one follow-up plan and removes none")
        void splitShape() {
            var followUp = List.of(new FollowUpPlan("Second half", "The deliverable split off"));
            var nothingDeferred = new Split(judgment(), new Revision(allKeptBut(amended(3)), List.of(), null),
                    followUp);
            var removing = new Split(judgment(), new Revision(allKeptBut(changed(outline, 3, Change.REMOVED)),
                    List.of(), intentWithout("AC-3")), followUp);
            var deferring = new Split(judgment(), new Revision(allKeptBut(changed(outline, 3, Change.DEFERRED)),
                    List.of(), intentWithout("AC-3")), followUp);

            assertAll(
                    () -> assertEquals(RevisionGuards.ACTION_SHAPE, rejected(nothingDeferred).check(),
                            "a split defers a deliverable"),
                    () -> assertEquals(RevisionGuards.ACTION_SHAPE, rejected(removing).check(),
                            "a split removes no deliverable"),
                    () -> assertEquals(Map.of(3, DeliveryStatus.DEFERRED), passed(deferring).moved(),
                            "the split defers its deliverable"));
        }

        @Test
        @DisplayName("defer_to_follow_up_plan moves a deliverable, and a deferred one needs its follow-up plan")
        void deferShape() {
            var nothingMoved = new Defer(judgment(), new Revision(allKeptBut(amended(3)), List.of(), null),
                    List.of());
            var noFollowUp = new Defer(judgment(), new Revision(allKeptBut(changed(outline, 3, Change.DEFERRED)),
                    List.of(), intentWithout("AC-3")), List.of());
            var followUp = new FollowUpPlan(Generators.letterStrings(5, 30).next(),
                    Generators.letterStrings(5, 60).next());
            var followUpsWithoutDeferral = new Defer(judgment(),
                    new Revision(allKeptBut(changed(outline, 3, Change.REMOVED)), List.of(), intentWithout("AC-3")),
                    List.of(followUp, followUp));

            assertAll(
                    () -> assertEquals(RevisionGuards.ACTION_SHAPE, rejected(followUpsWithoutDeferral).check(),
                            "a removal alone carries no follow-up plan"),
                    () -> assertEquals(RevisionGuards.ACTION_SHAPE, rejected(nothingMoved).check(),
                            "a deferral moves a deliverable"),
                    () -> assertEquals(RevisionGuards.ACTION_SHAPE, rejected(noFollowUp).check(),
                            "a deferred deliverable has a follow-up"));
        }
    }

    @Nested
    @DisplayName("the checks it calls")
    class CalledChecks {

        @Test
        @DisplayName("refuses a revision that leaves a criterion unsatisfied, by the outline's coverage rule")
        void satisfiesCoverage() {
            var uncovered = new Defer(judgment(), new Revision(allKeptBut(changed(outline, 3, Change.REMOVED)),
                    List.of(), null), List.of());

            var rejected = rejected(uncovered);

            assertAll(
                    () -> assertEquals(RevisionGuards.INVALID_LINK_ARGS, rejected.code(),
                            "the refusal is invalid_link_args"),
                    () -> assertTrue(rejected.detail().contains("AC-3"), "the refusal names the criterion"),
                    () -> assertTrue(rejected.check().contains("satisfies") || rejected.check().contains("coverage"),
                            "the refusal names the outline's coverage rule"));
        }

        @Test
        @DisplayName("refuses a new task that depends on a task the revision removes, by the plan-task graph")
        void graphRefusesRemovedDependency() {
            var revised = allKeptBut(changed(outline, 3, Change.REMOVED), amended(2));

            var rejected = rejected(new Defer(judgment(),
                    new Revision(revised, List.of(newTask("fix", 2, "TASK-003")), intentWithout("AC-3")),
                    List.of()));

            assertTrue(rejected.check().startsWith("task_dependency"),
                    "the refusal is the graph's: " + rejected.check());
        }

        @Test
        @DisplayName("refuses new tasks whose dependencies close a cycle, by the plan-task graph")
        void graphRefusesCycle() {
            assertEquals("task_dependency_cycle",
                    rejected(reintegrate(allKeptBut(amended(3)),
                            List.of(newTask("first", 3, "second"), newTask("second", 3, "first")))).check(),
                    "a cycle of the derived graph is refused");
        }

        @Test
        @DisplayName("refuses a new task that depends on no known task, by the plan-task graph")
        void graphRefusesUnresolved() {
            assertEquals("task_dependency_unresolved",
                    rejected(reintegrate(allKeptBut(amended(3)), List.of(newTask("fix", 3, "TASK-042")))).check(),
                    "an unresolved dependency is refused");
        }

        @Test
        @DisplayName("refuses a new task without a verification command, by the mechanical plan gate")
        void gateRefusesUnverifiedTask() {
            var unverified = NewTask.builder().key("fix").title("Fix it").deliverable(3)
                    .profile(PlanTaskRecord.Profile.IMPLEMENTATION).dependsOn(List.of()).steps(List.of("Fix it"))
                    .skills(List.of()).targetFiles(List.of("module/Fix.java")).verification(null).build();

            assertEquals("qgate.verification-coverage",
                    rejected(reintegrate(allKeptBut(amended(3)), List.of(unverified))).check(),
                    "the plan gate's rule refuses it");
        }
    }

    @Nested
    @DisplayName("reviewed criteria")
    class ReviewedCriteria {

        private Submit droppingCriterion() {
            return new Defer(judgment(), new Revision(allKeptBut(changed(outline, 3, Change.REMOVED)), List.of(),
                    intentWithout("AC-3")), List.of());
        }

        private RevisionGuards.Input.InputBuilder reviewed(Submit submit) {
            return plan.guards(submit).toBuilder()
                    .reviewedCriteria(plan.intentStore().current().intentRecord().criteria());
        }

        @Test
        @DisplayName("a task's revision that removes a criterion the operator reviewed is refused")
        void taskCannotDropReviewedCriterion() {
            var rejected = assertInstanceOf(Rejected.class,
                    RevisionGuards.check(reviewed(droppingCriterion()).build()), "the revision is rejected");

            assertAll(
                    () -> assertEquals(RevisionGuards.REVIEWED_CRITERION_CHANGED, rejected.check(),
                            "the refusal names the reviewed criteria"),
                    () -> assertTrue(rejected.detail().contains("AC-3"), "the refusal names the criterion"));
        }

        @Test
        @DisplayName("a task's revision that rewords a reviewed criterion is refused")
        void taskCannotRewordReviewedCriterion() {
            var reworded = ReplanFixtures.intent(plan.intentStore().current().intentRecord().criteria().stream()
                    .map(criterion -> "AC-2".equals(criterion.id()) ? new IntentRecord.Criterion("AC-2",
                            "WHEN a plan is revised THE system SHALL do something else entirely",
                            criterion.kind(), criterion.verifiedBy()) : criterion)
                    .toList());
            var submit = new Reintegrate(judgment(), new Revision(allKeptBut(amended(3)), List.of(), reworded),
                    Reentry.EXECUTE);

            assertEquals(RevisionGuards.REVIEWED_CRITERION_CHANGED, assertInstanceOf(Rejected.class,
                            RevisionGuards.check(reviewed(submit).build()), "the revision is rejected").check(),
                    "a reworded criterion is a changed one");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"kind", "verification method"})
        @DisplayName("a task's revision that changes a reviewed criterion's kind or verification method is refused")
        void taskCannotChangeKindOrMethod(String member) {
            var changed = ReplanFixtures.intent(plan.intentStore().current().intentRecord().criteria().stream()
                    .map(criterion -> "AC-2".equals(criterion.id()) ? "kind".equals(member)
                            ? new IntentRecord.Criterion("AC-2",
                            "WHEN a plan is revised THE system SHALL CONTINUE TO keep the criterion",
                            IntentRecord.CriterionKind.UNCHANGED, criterion.verifiedBy())
                            : new IntentRecord.Criterion("AC-2", criterion.text(), criterion.kind(),
                            IntentRecord.VerifiedBy.INSPECTION)
                            : criterion)
                    .toList());
            var submit = new Reintegrate(judgment(), new Revision(allKeptBut(amended(3)), List.of(), changed),
                    Reentry.EXECUTE);

            var rejected = assertInstanceOf(Rejected.class, RevisionGuards.check(reviewed(submit).build()),
                    "the revision is rejected");

            assertAll(
                    () -> assertEquals(RevisionGuards.REVIEWED_CRITERION_CHANGED, rejected.check(),
                            "the refusal names the reviewed criteria"),
                    () -> assertTrue(rejected.detail().contains("AC-2"), "the refusal names the criterion"));
        }

        private Submit deferringCriterion() {
            return new Defer(judgment(), new Revision(allKeptBut(changed(outline, 3, Change.DEFERRED)), List.of(),
                            intentWithout("AC-3")),
                    List.of(new FollowUpPlan("The third deliverable", "What the plan defers")));
        }

        @Test
        @DisplayName("a task's revision that defers a deliverable with a reviewed criterion is refused, naming it")
        void taskCannotDeferReviewedCriterion() {
            var rejected = assertInstanceOf(Rejected.class,
                    RevisionGuards.check(reviewed(deferringCriterion()).build()), "the revision is rejected");

            assertAll(
                    () -> assertEquals(RevisionGuards.REVIEWED_CRITERION_CHANGED, rejected.check(),
                            "the refusal names the reviewed criteria"),
                    () -> assertTrue(rejected.detail().contains("AC-3"), "the refusal names the criterion"));
        }

        @Test
        @DisplayName("matched control: the same deferral passes where no outline review approved the criteria")
        void deferralPassesWithoutReview() {
            passed(deferringCriterion());
        }

        @Test
        @DisplayName("the same revision passes where no outline review approved the criteria")
        void passesWithoutReview() {
            passed(droppingCriterion());
        }

        @Test
        @DisplayName("the same revision passes when the operator accepted it")
        void passesForOperator() {
            assertInstanceOf(Passed.class,
                    RevisionGuards.check(reviewed(droppingCriterion()).operatorRevision(true).build()),
                    "the operator may change reviewed criteria");
        }

        @Test
        @DisplayName("a re-entry at the outline may change them: the outline review approves them again")
        void passesForOutlineReentry() {
            var submit = new Reintegrate(judgment(), new Revision(allKeptBut(changed(outline, 3, Change.REMOVED)),
                    List.of(), intentWithout("AC-3")), Reentry.OUTLINE);

            assertInstanceOf(Passed.class, RevisionGuards.check(reviewed(submit).build()),
                    "the outline review follows the re-entry");
        }

        @Test
        @DisplayName("a revision that keeps every reviewed criterion and adds one passes")
        void passesWhenCriteriaKept() {
            var criteria = new ArrayList<>(plan.intentStore().current().intentRecord().criteria());
            criteria.add(ReplanFixtures.criterion("AC-4"));
            var added = new RevisedDeliverable(4, Change.NEW, "Deliverable four",
                    ReplanFixtures.deliverable(4, List.of(), "AC-4"));
            var submit = new Reintegrate(judgment(), new Revision(allKeptBut(added), List.of(newTask("four", 4)),
                    ReplanFixtures.intent(criteria)), Reentry.EXECUTE);

            assertInstanceOf(Passed.class, RevisionGuards.check(reviewed(submit).build()),
                    "an added criterion changes no reviewed one");
        }
    }
}
