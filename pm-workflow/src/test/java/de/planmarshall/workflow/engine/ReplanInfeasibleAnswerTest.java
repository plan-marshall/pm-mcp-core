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

import static de.planmarshall.workflow.engine.ReplanFixtures.AT;
import static de.planmarshall.workflow.engine.ReplanFixtures.EXECUTE;
import static de.planmarshall.workflow.engine.ReplanFixtures.PLAN;
import static de.planmarshall.workflow.engine.ReplanFixtures.PROJECT;
import static de.planmarshall.workflow.engine.ReplanFixtures.changed;
import static de.planmarshall.workflow.engine.ReplanFixtures.judgment;
import static de.planmarshall.workflow.engine.ReplanFixtures.kept;
import static de.planmarshall.workflow.engine.ReplanFixtures.newTask;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;


import org.easymock.EasyMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.VerificationDerivation;
import de.planmarshall.core.spi.WorktreeGitRead;
import de.planmarshall.core.spi.validation.TaskDerivation;
import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.ReplanRecord.Change;
import de.planmarshall.core.store.ReplanRecord.DecidedBy;
import de.planmarshall.core.store.ReplanRecord.Prerequisite.WaitOutcome;
import de.planmarshall.core.store.ReplanRecord.Reentry;
import de.planmarshall.core.store.ReplanTrigger;
import de.planmarshall.core.store.TaskGraphValidator;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.engine.ReplanActions.Defer;
import de.planmarshall.workflow.engine.ReplanActions.FollowUpPlan;
import de.planmarshall.workflow.engine.ReplanActions.Reintegrate;
import de.planmarshall.workflow.engine.ReplanActions.RevisedDeliverable;
import de.planmarshall.workflow.engine.ReplanActions.Revision;
import de.planmarshall.workflow.engine.ReplanActions.Submit;
import de.planmarshall.workflow.engine.ReplanActions.Wait;
import de.planmarshall.workflow.engine.ReplanApply.Accepted;
import de.planmarshall.workflow.engine.ReplanApply.ApplyInput;
import de.planmarshall.workflow.engine.ReplanApply.Refused;
import de.planmarshall.workflow.engine.ReplanApply.Revised;
import de.planmarshall.workflow.engine.ReplanApply.SubmitInput;
import de.planmarshall.workflow.envelope.EnvelopeReturn;
import de.planmarshall.workflow.envelope.EnvelopeReturn.EnvelopeEnd;
import de.planmarshall.workflow.execute.ExitBarrier;
import de.planmarshall.workflow.execute.FreshnessVerdictSource;

/**
 * What answers an infeasible plan task (PM-WF-17): a revision under the trigger {@code infeasible} is taken only when
 * it does something about every task the trigger names, a wait for a prerequisite answers nothing and its trigger is
 * judged once more, and a re-entry at the outline settles the task with the tasks the outline phase writes. The
 * check {@code infeasible_task_unanswered}, the outcomes and the state ids are the contract of the specification.
 */
@EnableGeneratorController
@DisplayName("the answer to an infeasible plan task")
class ReplanInfeasibleAnswerTest {

    // The check is the contract of the refusal.
    private static final String UNANSWERED = "infeasible_task_unanswered";

    // The fixture's task without a dependent, and the one TASK-002 depends on.
    private static final String ALONE = "TASK-003";

    private static final String DEPENDED_ON = "TASK-001";

    @TempDir
    Path base;

    private ReplanFixtures plan;

    private OutlineRecord outline;

    private String queueTaskId;

    @BeforeEach
    void createPlan() {
        plan = new ReplanFixtures(base);
        outline = plan.outlineStore().current().outlineRecord();
        queueTaskId = CoreGenerators.replanRecords().next(DecidedBy.TASK).queueTaskId();
    }

    private List<RevisedDeliverable> allKeptBut(RevisedDeliverable... changed) {
        var revised = new ArrayList<RevisedDeliverable>();
        for (var deliverable : outline.deliverables()) {
            revised.add(Arrays.stream(changed).filter(candidate -> candidate.number() == deliverable.number())
                    .findFirst().orElseGet(() -> kept(outline, deliverable.number())));
        }
        return revised;
    }

    private IntentRecord intentWithout(String criterion) {
        return ReplanFixtures.intent(plan.intentStore().current().intentRecord().criteria().stream()
                .filter(candidate -> !candidate.id().equals(criterion)).toList());
    }

    private SubmitInput.SubmitInputBuilder submitInput(Submit submit) {
        return SubmitInput.builder().planId(PLAN).phase(EXECUTE).queueTaskId(queueTaskId)
                .guards(submit.revised().isPresent() ? plan.guards(submit) : null).submit(submit)
                .knownDecisions(Set.of()).runningPlans(List.of()).declarations(ReplanFixtures.declarations())
                .committedWork(true).at(AT).intentContext(plan.context());
    }

    private ReplanApply.Taken submit(SubmitInput input) {
        return plan.committed(
                transaction -> ReplanApply.submit(plan.scope(), transaction, input, ReplanFixtures.nicePorts()));
    }

    /** Raises the trigger over the task, lets the submit be accepted and applied, and records the unit's exit. */
    private Revised answered(String infeasible, Submit submit) {
        plan.pendingInfeasible(infeasible);
        var replan = assertInstanceOf(Accepted.class, submit(submitInput(submit).build()),
                "the submit is accepted").replan();
        var input = ApplyInput.builder().projectId(PROJECT).planId(PLAN).phase(EXECUTE).guards(plan.guards(submit))
                .replanId(replan.replanId()).taskId(infeasible).intentContext(plan.context()).build();
        var revised = assertInstanceOf(Revised.class, plan.committed(
                        transaction -> ReplanApply.apply(plan.scope(), transaction, input, ReplanFixtures.nicePorts())),
                "the revision is applied");
        plan.committed(transaction -> ReplanUnit.terminal(plan.scope(), transaction, replan.replanId(),
                revised.exit()));
        return revised;
    }

    /** The outcome of the envelope return once every task that can run has run. */
    private EnvelopeReturn.Outcome atTheEnd() {
        var tasks = new ArrayList<>(plan.storedTasks());
        for (var runnable = PlanTaskRecord.runnableTasks(tasks); !runnable.isEmpty();
             runnable = PlanTaskRecord.runnableTasks(tasks)) {
            var next = runnable.getFirst();
            tasks.replaceAll(task -> task.taskId().equals(next.taskId()) ? task.start().complete() : task);
        }
        var end = EnvelopeEnd.builder().submitted(true).countedAttempts(0).reOfferBudget(2).build();
        return EnvelopeReturn.evaluate(end, tasks, List.of(), plan.settledInfeasible()).outcome();
    }

    private ReplanTriggers.Evaluation observedAgain(String... infeasible) {
        return ReplanTriggers.evaluate(plan.status(),
                new ReplanTriggers.Checkpoint("execute.exit-barrier", EXECUTE, AT), new ReplanTriggers.Observed(
                        new ReplanTriggers.Infeasible(ReplanTriggers.INFEASIBLE_PENDING, List.of(infeasible),
                                plan.settledInfeasible()), null, null),
                ReplanFixtures.declarations());
    }

    /** The revisions that do something about the infeasible task {@value #ALONE} of the third deliverable. */
    enum Answer {
        REPLACED, AMENDED, DEFERRED, REMOVED
    }

    private Submit answering(Answer answer) {
        return switch (answer) {
            case REPLACED -> new Reintegrate(judgment(),
                    new Revision(allKeptBut(changed(outline, 3, Change.AMENDED)),
                            List.of(newTask("again", 3).toBuilder().replaces(ALONE).build()), null),
                    Reentry.EXECUTE);
            case AMENDED -> new Reintegrate(judgment(),
                    new Revision(allKeptBut(ReplanFixtures.amended(outline, 3)), List.of(), null), Reentry.EXECUTE);
            case DEFERRED -> new Defer(judgment(),
                    new Revision(allKeptBut(changed(outline, 3, Change.DEFERRED)), List.of(), intentWithout("AC-3")),
                    List.of(new FollowUpPlan(Generators.letterStrings(5, 20).next(),
                            Generators.letterStrings(5, 20).next())));
            case REMOVED -> new Defer(judgment(),
                    new Revision(allKeptBut(changed(outline, 3, Change.REMOVED)), List.of(), intentWithout("AC-3")),
                    List.of());
        };
    }

    @Nested
    @DisplayName("a revision under the trigger infeasible")
    class Guard {

        private Refused refused(Submit submit) {
            plan.infeasible(ALONE);
            plan.pendingInfeasible(ALONE);
            return assertInstanceOf(Refused.class, submit(submitInput(submit).build()), "the submit is refused");
        }

        private void assertNamesTheTask(Refused refused) {
            assertAll(
                    () -> assertEquals(RevisionGuards.INVALID_LINK_ARGS, refused.code(),
                            "the refusal is invalid_link_args"),
                    () -> assertEquals(UNANSWERED, refused.check(), "the check names the unanswered task"),
                    () -> assertTrue(refused.detail().contains(ALONE), "the refusal names the infeasible task"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no record is written for it"));
        }

        @Test
        @DisplayName("that only defers an unrelated deliverable is refused, naming the infeasible task")
        void unrelatedDeferralRefused() {
            var submit = new Defer(judgment(),
                    new Revision(allKeptBut(changed(outline, 2, Change.DEFERRED)), List.of(), intentWithout("AC-2")),
                    List.of(new FollowUpPlan(Generators.letterStrings(5, 20).next(),
                            Generators.letterStrings(5, 20).next())));

            assertNamesTheTask(refused(submit));
        }

        @Test
        @DisplayName("that amends the task's deliverable to what it is already is refused, naming the infeasible task")
        void identicalAmendmentRefused() {
            var submit = new Reintegrate(judgment(),
                    new Revision(allKeptBut(changed(outline, 3, Change.AMENDED)), List.of(), null), Reentry.EXECUTE);

            assertNamesTheTask(refused(submit));
        }

        @Test
        @DisplayName("that amends only the title beside the fields, which no store keeps, is refused, naming the task")
        void titleOnlyAmendmentRefused() {
            var known = outline.deliverable(3).orElseThrow();
            var titleOnly = new RevisedDeliverable(3, Change.AMENDED, Generators.letterStrings(5, 20).next(), known);
            var submit = new Reintegrate(judgment(), new Revision(allKeptBut(titleOnly), List.of(), null),
                    Reentry.EXECUTE);

            assertNamesTheTask(refused(submit));
        }

        @Test
        @DisplayName("that only adds a task to an unrelated deliverable is refused, naming the infeasible task")
        void unrelatedTaskRefused() {
            var submit = new Reintegrate(judgment(),
                    new Revision(allKeptBut(changed(outline, 1, Change.AMENDED)), List.of(newTask("more", 1)), null),
                    Reentry.EXECUTE);

            assertNamesTheTask(refused(submit));
        }

        @Test
        @DisplayName("that answers one of two infeasible tasks is refused, naming only the one left out")
        void namesOnlyTheTaskLeftOut() {
            plan.infeasible(DEPENDED_ON);
            plan.infeasible(ALONE);
            plan.pendingInfeasible(DEPENDED_ON, ALONE);
            var submit = new Reintegrate(judgment(),
                    new Revision(allKeptBut(changed(outline, 1, Change.AMENDED)),
                            List.of(newTask("again", 1).toBuilder().replaces(DEPENDED_ON).build()), null),
                    Reentry.EXECUTE);

            var refused = assertInstanceOf(Refused.class, submit(submitInput(submit).build()),
                    "the submit is refused");

            assertAll(() -> assertEquals(UNANSWERED, refused.check(), "the check names the unanswered task"),
                    () -> assertTrue(refused.detail().contains(ALONE), "the refusal names the task left out"),
                    () -> assertFalse(refused.detail().contains(DEPENDED_ON),
                            "the answered task is not named"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Answer.class)
        @DisplayName("is taken when it replaces the task or amends, defers or removes its deliverable")
        void answeredRevisionIsTakenAndThePlanEnds(Answer answer) {
            plan.infeasible(ALONE);

            answered(ALONE, answering(answer));

            assertAll(
                    () -> assertEquals(Set.of(ALONE), plan.settledInfeasible(),
                            "the infeasible task is answered"),
                    () -> assertEquals(EnvelopeReturn.Outcome.ALL_COMPLETE, atTheEnd(),
                            "the plan ends all_complete"),
                    () -> assertTrue(observedAgain(ALONE).trigger().isEmpty(),
                            "the answered task raises no trigger again"));
        }

        @Test
        @DisplayName("is not asked of a revision under another trigger: an unrelated deferral is taken")
        void anotherTriggerIsNotHeld() {
            plan.infeasible(ALONE);
            plan.pending(ReplanTrigger.Kind.MERGE_CONFLICT);
            var submit = new Defer(judgment(),
                    new Revision(allKeptBut(changed(outline, 2, Change.DEFERRED)), List.of(), intentWithout("AC-2")),
                    List.of(new FollowUpPlan(Generators.letterStrings(5, 20).next(),
                            Generators.letterStrings(5, 20).next())));

            assertInstanceOf(Accepted.class, submit(submitInput(submit).build()),
                    "the guard holds only its own trigger");
        }
    }

    @Nested
    @DisplayName("an infeasible task whose deliverable an earlier revision took out of the plan")
    class DroppedDeliverable {

        private Submit dropping(Change change) {
            var followUps = change == Change.DEFERRED ? List.of(new FollowUpPlan(Generators.letterStrings(5, 20).next(),
                    Generators.letterStrings(5, 20).next())) : List.<FollowUpPlan>of();
            return new Defer(judgment(),
                    new Revision(allKeptBut(changed(outline, 3, change)), List.of(), intentWithout("AC-3")), followUps);
        }

        /** The revision of a re-planning of another trigger, which names no infeasible task. */
        private void droppedUnderAnotherTrigger(Change change) {
            plan.infeasible(ALONE);
            plan.pending(ReplanTrigger.Kind.MERGE_CONFLICT);
            var submit = dropping(change);
            var replan = assertInstanceOf(Accepted.class, submit(submitInput(submit).build()),
                    "the submit is accepted").replan();
            var input = ApplyInput.builder().projectId(PROJECT).planId(PLAN).phase(EXECUTE)
                    .guards(plan.guards(submit)).replanId(replan.replanId()).taskId(ALONE)
                    .intentContext(plan.context()).build();
            var revised = assertInstanceOf(Revised.class, plan.committed(transaction -> ReplanApply.apply(
                    plan.scope(), transaction, input, ReplanFixtures.nicePorts())), "the revision is applied");
            plan.committed(transaction -> ReplanUnit.terminal(plan.scope(), transaction, replan.replanId(),
                    revised.exit()));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = Change.class, names = {"DEFERRED", "REMOVED"})
        @DisplayName("is settled: it raises no trigger and the plan can complete")
        void isSettled(Change change) {
            droppedUnderAnotherTrigger(change);

            assertAll(
                    () -> assertEquals(PlanTaskRecord.Status.INFEASIBLE, plan.storedTask(ALONE).status(),
                            "the task keeps its status and evidence"),
                    () -> assertTrue(observedAgain(ALONE).trigger().isEmpty(), "the task raises no trigger"),
                    () -> assertEquals(EnvelopeReturn.Outcome.ALL_COMPLETE, atTheEnd(),
                            "the plan ends all_complete"));
        }

        @Test
        @DisplayName("needs no answer of a revision whose trigger still names it")
        void isNoLongerOwedAnAnswer() {
            droppedUnderAnotherTrigger(Change.REMOVED);
            plan.pendingInfeasible(ALONE);
            var submit = new Reintegrate(judgment(),
                    new Revision(List.of(ReplanFixtures.amended(outline, 1), kept(outline, 2)), List.of(), null),
                    Reentry.EXECUTE);

            assertInstanceOf(Accepted.class, submit(submitInput(submit).build()),
                    "the dropped deliverable is not asked for again");
        }
    }

    @Nested
    @DisplayName("a wait for a prerequisite")
    class WaitForPrerequisite {

        private ReplanRecord waitedAndLanded() {
            plan.infeasible(ALONE);
            plan.pendingInfeasible(ALONE);
            // The reference is the fixture's pull request, open in the repository.
            var replan = assertInstanceOf(Accepted.class,
                    submit(submitInput(new Wait(judgment(), "pull_request:42", List.of()))
                            .openPullRequests(Set.of(42)).build()),
                    "the wait is accepted").replan();
            plan.committed(transaction -> ReplanApply.endWait(plan.scope(), transaction, replan.replanId(),
                    WaitOutcome.LANDED, EXECUTE, ReplanFixtures.declarations(), AT, ReplanFixtures.nicePorts()));
            return plan.committed(transaction -> ReplanUnit.terminal(plan.scope(), transaction, replan.replanId(),
                    ReplanUnit.Exit.DONE));
        }

        @Test
        @DisplayName("answers nothing: the landed plan does not reach all_complete and is judged once more")
        void landedPrerequisiteIsJudgedAgain() {
            var waited = waitedAndLanded();

            var raised = observedAgain(ALONE);

            assertAll(
                    () -> assertTrue(plan.settledInfeasible().isEmpty(),
                            "the wait answers no infeasible task"),
                    () -> assertEquals(EnvelopeReturn.Outcome.INFEASIBLE_PENDING, atTheEnd(),
                            "the plan does not end all_complete"),
                    () -> assertEquals(ALONE, raised.trigger().orElseThrow().evidenceKey(),
                            "the trigger is raised for the task again"),
                    () -> assertTrue(waited.charged(), "the wait is charged to the budget"));
        }

        /** The exit barrier over a clean tree with fresh evidence, once every task that can run has run. */
        private ExitBarrier.Result barrier() {
            var tasks = new ArrayList<>(plan.storedTasks());
            for (var runnable = PlanTaskRecord.runnableTasks(tasks); !runnable.isEmpty();
                 runnable = PlanTaskRecord.runnableTasks(tasks)) {
                var next = runnable.getFirst();
                tasks.replaceAll(task -> task.taskId().equals(next.taskId()) ? task.start().complete() : task);
            }
            var sha = Generators.strings("0123456789abcdef", 64, 64).next();
            WorktreeGitRead git = EasyMock.createMock(WorktreeGitRead.class);
            EasyMock.expect(git.statusPorcelain()).andReturn(WorktreeGitRead.Result.of(""));
            FreshnessVerdictSource freshness = EasyMock.createMock(FreshnessVerdictSource.class);
            EasyMock.expect(freshness.verdict(sha)).andReturn(
                    new FreshnessVerdictSource.Freshness(FreshnessVerdictSource.State.FRESH, List.of()));
            EasyMock.replay(git, freshness);
            return ExitBarrier.evaluate(ExitBarrier.Input.builder().tasks(tasks)
                    .settledInfeasible(plan.settledInfeasible()).sweepWorktreeSha(sha)
                    .worktreeSha(sha).build(), git, freshness);
        }

        @Test
        @DisplayName("keeps the exit barrier from passing with no pending task left, until the task is answered")
        void exitBarrierRefusesUntilAnswered() {
            waitedAndLanded();
            var refused = barrier();

            answered(ALONE, answering(Answer.AMENDED));
            var passed = barrier();

            assertAll(
                    () -> assertEquals(ExitBarrier.Route.NONE_RUNNABLE, refused.route(),
                            "the unanswered task routes none_runnable"),
                    () -> assertEquals(0, refused.counts().get(PlanTaskRecord.Status.PENDING),
                            "no pending task is left at the barrier"),
                    () -> assertEquals(List.of(ALONE), refused.tasks(), "the unanswered task is named"),
                    () -> assertEquals(ExitBarrier.Route.PASS, passed.route(),
                            "the barrier passes after the answer"));
        }

        @Test
        @DisplayName("is followed by a second judgment that answers the task, charged like the first")
        void secondJudgmentAnswers() {
            waitedAndLanded();

            answered(ALONE, answering(Answer.AMENDED));

            assertAll(
                    () -> assertEquals(2, plan.status().chargedReplans(), "both judgments are charged"),
                    () -> assertEquals(EnvelopeReturn.Outcome.ALL_COMPLETE, atTheEnd(),
                            "the plan ends all_complete"),
                    () -> assertTrue(observedAgain(ALONE).trigger().isEmpty(),
                            "the answered task raises no trigger again"));
        }
    }

    @Nested
    @DisplayName("a re-entry at the outline")
    class OutlineReentry {

        private Submit reentry(int amended) {
            return new Reintegrate(judgment(),
                    new Revision(allKeptBut(ReplanFixtures.amended(outline, amended)), List.of(), null),
                    Reentry.OUTLINE);
        }

        /** The derivation of the plan phase after the loop-back, over the outline the outline phase kept. */
        private void reauthored() {
            TaskDerivation.SkillResolution skills = createNiceMock(TaskDerivation.SkillResolution.class);
            expect(skills.resolve(anyObject(), anyObject())).andStubReturn(List.of("skill://pm/core/SKILL.md"));
            VerificationDerivation verification = createNiceMock(VerificationDerivation.class);
            // The command is the fixture's: the derivation only asks that a path derives one.
            expect(verification.derive(anyObject()))
                    .andStubReturn(new VerificationDerivation.Derived(List.of("verify fixture")));
            replay(skills, verification);
            var derived = plan.committed(transaction -> TaskDerivation.deriveAfterLoopBack(transaction,
                    plan.storedTasks(),
                    new TaskDerivation.LoopBack(outline, plan.status().infeasibleAnswers(), AT),
                    TaskDerivation.MethodVariant.TESTS_AFTER, skills, verification));
            assertInstanceOf(TaskDerivation.Applied.class, derived, "the re-authored tasks are written");
        }

        @Test
        @DisplayName("is refused when a pending task waits for the infeasible one by an edge of its own")
        void refusedWithATaskOwnedEdge() {
            plan.infeasible(DEPENDED_ON);
            // TASK-002 is the fixture's dependent of the infeasible task; the id is the contract of the fixture plan
            plan.ownsItsDependencies("TASK-002");
            plan.pendingInfeasible(DEPENDED_ON);

            var refused = assertInstanceOf(Refused.class, submit(submitInput(reentry(1)).build()),
                    "the re-entry is refused before the budget");

            assertAll(
                    () -> assertEquals(TaskGraphValidator.TASK_DEPENDENCY_UNRESOLVED, refused.check(),
                            "the check names the unresolved dependency"),
                    () -> assertTrue(refused.detail().contains("TASK-002"), "the refusal names the dependent task"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no record is written for it"));
        }

        @Test
        @DisplayName("is refused when it drops the deliverable and a kept task waits for its task by an edge of its own")
        void refusedWithATaskOwnedEdgeToADroppedDeliverable() {
            plan.infeasible(ALONE);
            // TASK-002 is a task of a deliverable the revision keeps; the id is the contract of the fixture plan
            plan.ownsADependencyOn("TASK-002", ALONE);
            plan.pendingInfeasible(ALONE);
            var dropping = new Reintegrate(judgment(),
                    new Revision(allKeptBut(changed(outline, 3, Change.REMOVED)), List.of(), intentWithout("AC-3")),
                    Reentry.OUTLINE);

            var refused = assertInstanceOf(Refused.class, submit(submitInput(dropping).build()),
                    "the re-entry is refused before the budget");

            assertAll(
                    () -> assertEquals(TaskGraphValidator.TASK_DEPENDENCY_UNRESOLVED, refused.check(),
                            "the check names the unresolved dependency"),
                    () -> assertTrue(refused.detail().contains("TASK-002"), "the refusal names the dependent task"));
        }

        @Test
        @DisplayName("is taken although a pending task waits for the infeasible one")
        void takenWithADependent() {
            plan.infeasible(DEPENDED_ON);

            var revised = answered(DEPENDED_ON, reentry(1));

            assertEquals(ReplanUnit.Exit.REAUTHOR, revised.exit(), "the unit exits reauthor");
        }

        @Test
        @DisplayName("ends once the re-authored tasks are done: the dependent waits for the successor")
        void reauthoredPlanEnds() {
            plan.infeasible(DEPENDED_ON);
            var before = plan.storedTask(DEPENDED_ON);
            answered(DEPENDED_ON, reentry(1));

            reauthored();

            // the ids are the contract of the fixture plan: TASK-002 depends on the infeasible task, and the
            // derivation numbers the successor after the three tasks the plan holds
            var successor = plan.storedTask("TASK-004");
            assertAll(
                    () -> assertEquals(before, plan.storedTask(DEPENDED_ON),
                            "the infeasible task keeps status and evidence"),
                    () -> assertEquals("D1", successor.deliverableId(), "the successor is of the deliverable"),
                    () -> assertEquals(List.of("TASK-004"), plan.storedTask("TASK-002").dependsOn(),
                            "the dependent waits for the successor"),
                    () -> assertEquals(EnvelopeReturn.Outcome.ALL_COMPLETE, atTheEnd(),
                            "the plan ends all_complete"),
                    () -> assertTrue(observedAgain(DEPENDED_ON).trigger().isEmpty(),
                            "the settled task raises no trigger again"));
        }

        @Test
        @DisplayName("that wrote no successor answers nothing: the trigger is raised again")
        void withoutASuccessorIsRaisedAgain() {
            plan.infeasible(ALONE);
            answered(ALONE, reentry(3));

            var before = observedAgain(ALONE);
            reauthored();

            assertAll(
                    () -> assertEquals(ALONE, before.trigger().orElseThrow().evidenceKey(),
                            "without a successor the task is not answered"),
                    () -> assertEquals(ALONE, plan.storedTask("TASK-004").replaces(),
                            "the derivation writes the successor"),
                    () -> assertTrue(observedAgain(ALONE).trigger().isEmpty(), "the successor answers the task"));
        }

        @Test
        @DisplayName("under another trigger is refused while a pending task waits for an unanswered infeasible one")
        void otherCauseRefusedWithAWaitingTask() {
            plan.infeasible(DEPENDED_ON);
            plan.pending(ReplanTrigger.Kind.MERGE_CONFLICT);

            var refused = assertInstanceOf(Refused.class, submit(submitInput(reentry(1)).build()),
                    "the re-entry is refused before the budget");

            assertAll(
                    () -> assertEquals(TaskGraphValidator.TASK_DEPENDENCY_UNRESOLVED, refused.check(),
                            "the check names the unresolved dependency"),
                    () -> assertTrue(refused.detail().contains("TASK-002") && refused.detail().contains(DEPENDED_ON),
                            "the refusal names both tasks"));
        }

        @Test
        @DisplayName("under another trigger leaves an unanswered infeasible task in place, and its trigger is raised")
        void otherCauseKeepsTheTaskOpen() {
            plan.infeasible(ALONE);
            plan.pending(ReplanTrigger.Kind.MERGE_CONFLICT);
            assertInstanceOf(Accepted.class, submit(submitInput(reentry(1)).build()), "the re-entry is taken");
            plan.update(status -> status.withReplanPending(null));

            reauthored();

            assertAll(
                    () -> assertEquals(3, plan.storedTasks().size(), "no task is derived for the infeasible one"),
                    () -> assertEquals(ALONE, observedAgain(ALONE).trigger().orElseThrow().evidenceKey(),
                            "the unanswered task raises its trigger"));
        }

        @Test
        @DisplayName("is followed by its own trigger for a task that becomes infeasible afterwards")
        void laterInfeasibleRaisesItsOwnTrigger() {
            plan.infeasible(DEPENDED_ON);
            answered(DEPENDED_ON, reentry(1));
            reauthored();
            plan.infeasible(ALONE);

            var raised = observedAgain(DEPENDED_ON, ALONE);

            assertEquals(ALONE, raised.trigger().orElseThrow().evidenceKey(),
                    "the later task alone is the evidence");
        }

        @Test
        @DisplayName("that keeps the deliverable of the infeasible task as it stands is refused")
        void keptDeliverableRefused() {
            plan.infeasible(ALONE);
            plan.pendingInfeasible(ALONE);

            var refused = assertInstanceOf(Refused.class, submit(submitInput(reentry(1)).build()),
                    "the submit is refused");

            assertEquals(UNANSWERED, refused.check(), "the check names the unanswered task");
        }
    }
}
