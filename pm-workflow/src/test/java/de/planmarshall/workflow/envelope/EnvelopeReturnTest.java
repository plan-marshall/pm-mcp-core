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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskRecord.Disposition;
import de.planmarshall.core.store.PlanTaskRecord.DispositionBy;
import de.planmarshall.core.store.PlanTaskRecord.Profile;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.PlanTaskRecord.Step;
import de.planmarshall.core.store.PlanTaskRecord.StepStatus;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.workflow.envelope.EnvelopeReturn.Action;
import de.planmarshall.workflow.envelope.EnvelopeReturn.EnvelopeEnd;
import de.planmarshall.workflow.envelope.EnvelopeReturn.Evaluation;
import de.planmarshall.workflow.envelope.EnvelopeReturn.Outcome;

/**
 * The pure return evaluation {@code execute.evaluate-envelope-return}: each closed outcome, the fixed precedence for
 * the pairs that can hold together, the re-offer budget and {@code lost}/{@code hand_back}, and the matched control of
 * an envelope that completed all its tasks.
 */
@EnableGeneratorController
@DisplayName("Envelope return evaluation")
class EnvelopeReturnTest {

    private static final Instant AT = Instant.parse("2026-12-20T10:15:30Z");

    private static String text() {
        return Generators.letterStrings(5, 18).next();
    }

    private static PlanTaskRecord task(String taskId, String deliverable, Status status, List<String> dependsOn) {
        var builder = PlanTaskRecord.builder()
                .taskId(taskId)
                .deliverableId(deliverable)
                .title(text())
                .profile(Profile.IMPLEMENTATION)
                .status(status)
                .dependsOn(dependsOn)
                .derivationDependsOn(dependsOn)
                .skills(List.of())
                .targetFiles(List.of())
                .steps(List.of(Step.builder().stepNumber(1).description(text()).status(StepStatus.PENDING).build()));
        if (status == Status.INFEASIBLE) {
            builder.disposition(Disposition.builder().by(DispositionBy.WORKER).reason(text()).recordedAt(AT).build());
        } else if (status == Status.REMOVED) {
            builder.disposition(Disposition.builder().by(DispositionBy.MODEL).reason(text()).recordedAt(AT).build());
        }
        return builder.build();
    }

    private static PlanTaskRecord pending(String id, String deliverable) {
        return task(id, deliverable, Status.PENDING, List.of());
    }

    private static PlanTaskRecord completed(String id, String deliverable) {
        return task(id, deliverable, Status.COMPLETED, List.of());
    }

    private static PlanTaskRecord infeasible(String id, String deliverable) {
        return task(id, deliverable, Status.INFEASIBLE, List.of());
    }

    private static PlanTaskRecord inProgress(String id, String deliverable) {
        return task(id, deliverable, Status.IN_PROGRESS, List.of());
    }

    private static PlanTaskRecord removed(String id, String deliverable) {
        return task(id, deliverable, Status.REMOVED, List.of());
    }

    private static QuestionRecord openQuestion() {
        return QuestionRecord.builder().event(QuestionEvent.ASKED).questionId("Q-001")
                .questionClass(QuestionRecord.QuestionClass.TASK).origin(QuestionRecord.Origin.SERVER)
                .sourceEntity("envelope-1").questionSet("Q-001").revision(1)
                .decision(new QuestionRecord.Decision(text(), text(), "", List.of(),
                        QuestionRecord.Reversibility.REVERSIBLE))
                .envelope("{}").at(AT).build();
    }

    private static EnvelopeEnd submitted() {
        return EnvelopeEnd.builder().submitted(true).countedAttempts(0).reOfferBudget(2).build();
    }

    private static EnvelopeEnd submittedChainTail() {
        return EnvelopeEnd.builder().submitted(true).yieldReason(MetricsRow.YieldReason.CHAIN_TAIL)
                .endedTaskId("TASK-001").countedAttempts(0).reOfferBudget(2).build();
    }

    private static EnvelopeEnd submittedRemediation() {
        return EnvelopeEnd.builder().submitted(true).yieldReason(MetricsRow.YieldReason.CHAIN_TAIL)
                .endedTaskId("TASK-001").countedAttempts(0).reOfferBudget(2).remediationTasks(true).build();
    }

    private static Outcome outcome(Evaluation evaluation) {
        assertEquals(Action.OUTCOME, evaluation.action(), "The evaluation returns a closed outcome");
        return evaluation.outcome();
    }

    @Nested
    @DisplayName("each outcome alone")
    class EachOutcome {

        @Test
        @DisplayName("question_pending when an open question exists")
        void questionPending() {
            var tasks = List.of(pending("TASK-001", "D1"));

            var evaluation = EnvelopeReturn.evaluate(submitted(), tasks, List.of(openQuestion()), Set.of());

            assertAll("The question_pending outcome",
                    () -> assertEquals(Outcome.QUESTION_PENDING, outcome(evaluation),
                            "An open question yields question_pending"),
                    () -> assertNull(evaluation.trigger(), "No trigger is raised for a question"));
        }

        @Test
        @DisplayName("infeasible_pending raises the infeasible trigger when nothing can run")
        void infeasiblePending() {
            var tasks = List.of(infeasible("TASK-001", "D1"));

            var evaluation = EnvelopeReturn.evaluate(submitted(), tasks, List.of(), Set.of());

            assertAll("The infeasible_pending outcome",
                    () -> assertEquals(Outcome.INFEASIBLE_PENDING, outcome(evaluation),
                            "An infeasible task yields infeasible_pending alone"),
                    () -> assertEquals("infeasible", evaluation.trigger(),
                            "The infeasible trigger is raised as a value"));
        }

        @Test
        @DisplayName("chain_tail when a non-remediation chain tail finished and tasks remain")
        void chainTail() {
            var tasks = List.of(completed("TASK-001", "D1"), pending("TASK-002", "D2"));

            var evaluation = EnvelopeReturn.evaluate(submittedChainTail(), tasks, List.of(), Set.of());

            assertEquals(Outcome.CHAIN_TAIL, outcome(evaluation), "A finished chain tail yields chain_tail");
        }

        @Test
        @DisplayName("a historical chain tail does not return chain_tail for the next envelope")
        void historicalChainTailDoesNotRepeat() {
            var tasks = List.of(completed("TASK-001", "D1"), pending("TASK-002", "D2"));

            var evaluation = EnvelopeReturn.evaluate(submitted(), tasks, List.of(), Set.of());

            assertEquals(Outcome.CONTINUE, outcome(evaluation),
                    "A chain tail from an earlier envelope keeps the loop going");
        }

        @Test
        @DisplayName("remediation_chain_tail when the finished tasks are remediation tasks")
        void remediationChainTail() {
            var tasks = List.of(completed("TASK-001", "D1"), pending("TASK-002", "D2"));

            var evaluation = EnvelopeReturn.evaluate(submittedRemediation(), tasks, List.of(), Set.of());

            assertEquals(Outcome.REMEDIATION_CHAIN_TAIL, outcome(evaluation),
                    "A remediation chain tail yields remediation_chain_tail");
        }

        @Test
        @DisplayName("continue when runnable tasks remain")
        void continueOutcome() {
            var tasks = List.of(pending("TASK-001", "D1"));

            var evaluation = EnvelopeReturn.evaluate(submitted(), tasks, List.of(), Set.of());

            assertEquals(Outcome.CONTINUE, outcome(evaluation), "Runnable tasks yield continue");
        }

        @Test
        @DisplayName("continue when only an in-progress task remains after a context yield")
        void continueWithInProgressTask() {
            var tasks = List.of(inProgress("TASK-001", "D1"));
            var end = EnvelopeEnd.builder().submitted(true).yieldReason(MetricsRow.YieldReason.CONTEXT)
                    .countedAttempts(0).reOfferBudget(2).build();

            var evaluation = EnvelopeReturn.evaluate(end, tasks, List.of(), Set.of());

            assertEquals(Outcome.CONTINUE, outcome(evaluation),
                    "An in-progress task remains resumable work");
        }

        @Test
        @DisplayName("removed tasks do not block all_complete for retained work")
        void removedTaskDoesNotBlockAllComplete() {
            var tasks = List.of(completed("TASK-001", "D1"), removed("TASK-002", "D2"));

            var evaluation = EnvelopeReturn.evaluate(submitted(), tasks, List.of(), Set.of());

            assertEquals(Outcome.ALL_COMPLETE, outcome(evaluation),
                    "Removed tasks are ignored for completion");
        }

        @Test
        @DisplayName("a finished final chain tail precedes all_complete")
        void finalChainTailPrecedesAllComplete() {
            var tasks = List.of(completed("TASK-001", "D1"));

            var chain = EnvelopeReturn.evaluate(submittedChainTail(), tasks, List.of(), Set.of());
            var remediation = EnvelopeReturn.evaluate(submittedRemediation(), tasks, List.of(), Set.of());

            assertAll("The final chain-tail precedence",
                    () -> assertEquals(Outcome.CHAIN_TAIL, outcome(chain),
                            "The final chain tail commits before all_complete"),
                    () -> assertEquals(Outcome.REMEDIATION_CHAIN_TAIL, outcome(remediation),
                            "The final remediation chain tail commits before all_complete"));
        }

        @Test
        @DisplayName("all_complete as the matched control of a completed envelope")
        void allCompleteMatchedControl() {
            var tasks = List.of(completed("TASK-001", "D1"), completed("TASK-002", "D2"));

            var evaluation = EnvelopeReturn.evaluate(submitted(), tasks, List.of(), Set.of());

            assertAll("The all_complete control",
                    () -> assertEquals(Outcome.ALL_COMPLETE, outcome(evaluation),
                            "Completed tasks yield all_complete"),
                    () -> assertFalse(evaluation.handBack(), "No fallback follows all_complete"));
        }
    }

    @Nested
    @DisplayName("the precedence order")
    class Precedence {

        @Test
        @DisplayName("question_pending precedes infeasible_pending")
        void questionBeforeInfeasible() {
            var tasks = List.of(infeasible("TASK-001", "D1"));

            var evaluation = EnvelopeReturn.evaluate(submitted(), tasks, List.of(openQuestion()), Set.of());

            assertEquals(Outcome.QUESTION_PENDING, outcome(evaluation),
                    "question_pending wins over infeasible_pending");
        }

        @Test
        @DisplayName("infeasible_pending precedes chain_tail")
        void infeasibleBeforeChainTail() {
            var tasks = List.of(completed("TASK-001", "D1"), infeasible("TASK-002", "D2"));

            var evaluation = EnvelopeReturn.evaluate(submittedChainTail(), tasks, List.of(), Set.of());

            assertEquals(Outcome.INFEASIBLE_PENDING, outcome(evaluation),
                    "infeasible_pending wins over chain_tail");
        }

        @Test
        @DisplayName("chain_tail precedes continue")
        void chainTailBeforeContinue() {
            var tasks = List.of(completed("TASK-001", "D1"), pending("TASK-002", "D2"));

            var evaluation = EnvelopeReturn.evaluate(submittedChainTail(), tasks, List.of(), Set.of());

            assertEquals(Outcome.CHAIN_TAIL, outcome(evaluation), "chain_tail wins over continue");
        }

        @Test
        @DisplayName("question_pending precedes chain_tail and remediation_chain_tail")
        void questionBeforeChainTails() {
            var tasks = List.of(completed("TASK-001", "D1"), pending("TASK-002", "D2"));

            var chain = EnvelopeReturn.evaluate(submittedChainTail(), tasks, List.of(openQuestion()), Set.of());
            var remediation = EnvelopeReturn.evaluate(submittedRemediation(), tasks, List.of(openQuestion()), Set.of());

            assertAll("The question precedence over the chain tails",
                    () -> assertEquals(Outcome.QUESTION_PENDING, outcome(chain),
                            "question_pending wins over chain_tail"),
                    () -> assertEquals(Outcome.QUESTION_PENDING, outcome(remediation),
                            "question_pending wins over remediation_chain_tail"));
        }

        @Test
        @DisplayName("question_pending precedes all_complete")
        void questionBeforeAllComplete() {
            var tasks = List.of(completed("TASK-001", "D1"), completed("TASK-002", "D2"));

            var evaluation = EnvelopeReturn.evaluate(submitted(), tasks, List.of(openQuestion()), Set.of());

            assertEquals(Outcome.QUESTION_PENDING, outcome(evaluation),
                    "question_pending wins over all_complete");
        }

        @Test
        @DisplayName("infeasible_pending precedes remediation_chain_tail")
        void infeasibleBeforeRemediation() {
            var tasks = List.of(completed("TASK-001", "D1"), infeasible("TASK-002", "D2"));

            var evaluation = EnvelopeReturn.evaluate(submittedRemediation(), tasks, List.of(), Set.of());

            assertEquals(Outcome.INFEASIBLE_PENDING, outcome(evaluation),
                    "infeasible_pending wins over remediation_chain_tail");
        }

        @Test
        @DisplayName("remediation_chain_tail precedes continue")
        void remediationBeforeContinue() {
            var tasks = List.of(completed("TASK-001", "D1"), pending("TASK-002", "D2"));

            var evaluation = EnvelopeReturn.evaluate(submittedRemediation(), tasks, List.of(), Set.of());

            assertEquals(Outcome.REMEDIATION_CHAIN_TAIL, outcome(evaluation),
                    "remediation_chain_tail wins over continue");
        }

        @Test
        @DisplayName("question_pending precedes continue")
        void questionBeforeContinue() {
            var tasks = List.of(pending("TASK-001", "D1"));

            var evaluation = EnvelopeReturn.evaluate(submitted(), tasks, List.of(openQuestion()), Set.of());

            assertEquals(Outcome.QUESTION_PENDING, outcome(evaluation), "question_pending wins over continue");
        }

        @Test
        @DisplayName("every closed outcome declares its precedence in the specified order")
        void precedenceOrderFollowsTheClosedList() {
            var expected = List.of(Outcome.QUESTION_PENDING, Outcome.INFEASIBLE_PENDING, Outcome.CHAIN_TAIL,
                    Outcome.REMEDIATION_CHAIN_TAIL, Outcome.CONTINUE, Outcome.ALL_COMPLETE);
            var actual = List.of(Outcome.values());

            assertEquals(expected, actual, "The closed outcomes stay in the precedence order");
        }
    }

    @Nested
    @DisplayName("an infeasible task a re-planning has answered")
    class AnsweredInfeasible {

        @Test
        @DisplayName("holds the plan no longer: with the other tasks completed the plan is all_complete")
        void answeredTaskLetsThePlanComplete() {
            var tasks = List.of(infeasible("TASK-001", "D1"), completed("TASK-002", "D1"));

            var evaluation = EnvelopeReturn.evaluate(submitted(), tasks, List.of(), Set.of("TASK-001"));

            assertEquals(Outcome.ALL_COMPLETE, outcome(evaluation), "the answered task counts as settled");
        }

        @Test
        @DisplayName("matched control: the same tasks without the answer return infeasible_pending")
        void unansweredTaskStillHolds() {
            var tasks = List.of(infeasible("TASK-001", "D1"), completed("TASK-002", "D1"));

            var evaluation = EnvelopeReturn.evaluate(submitted(), tasks, List.of(), Set.of());

            assertEquals(Outcome.INFEASIBLE_PENDING, outcome(evaluation), "the unanswered task still holds");
        }

        @Test
        @DisplayName("a task that becomes infeasible after the answer raises infeasible_pending again")
        void laterInfeasibleTaskRaisesAgain() {
            var tasks = List.of(infeasible("TASK-001", "D1"), infeasible("TASK-002", "D1"));

            var evaluation = EnvelopeReturn.evaluate(submitted(), tasks, List.of(), Set.of("TASK-001"));

            assertEquals(Outcome.INFEASIBLE_PENDING, outcome(evaluation), "the later infeasible task holds");
        }

        @Test
        @DisplayName("an answer for a task that is not infeasible settles nothing")
        void answerOfAnotherStatusSettlesNothing() {
            var tasks = List.of(pending("TASK-001", "D1"));

            var evaluation = EnvelopeReturn.evaluate(submitted(), tasks, List.of(), Set.of("TASK-001"));

            assertEquals(Outcome.CONTINUE, outcome(evaluation), "a pending task still has work to do");
        }
    }

    @Nested
    @DisplayName("the re-offer budget, lost and hand_back")
    class ReOffer {

        @Test
        @DisplayName("re-offers within the budget and ends lost with hand_back when spent")
        void reOfferThenLostThenHandBack() {
            var tasks = List.of(infeasible("TASK-001", "D1"));
            var within = EnvelopeReturn.evaluate(
                    EnvelopeEnd.builder().submitted(false).countedAttempts(2).reOfferBudget(2).build(),
                    tasks, List.of(), Set.of());
            var spent = EnvelopeReturn.evaluate(
                    EnvelopeEnd.builder().submitted(false).countedAttempts(3).reOfferBudget(2).build(),
                    tasks, List.of(), Set.of());

            assertAll("The re-offer budget",
                    () -> assertEquals(Action.RE_OFFER, within.action(), "The budget still allows a re-offer"),
                    () -> assertFalse(within.handBack(), "A re-offer takes no fallback"),
                    () -> assertEquals(Action.LOST, spent.action(), "The spent budget closes the task lost"),
                    () -> assertTrue(spent.handBack(), "No runnable task leaves the exit hand_back"));
        }

        @Test
        @DisplayName("lost hands the plan back also while another task can run; a re-offer within the budget does not")
        void lostHandsBackBesideARunnableTask() {
            var tasks = List.of(pending("TASK-001", "D1"));

            var lost = EnvelopeReturn.evaluate(
                    EnvelopeEnd.builder().submitted(false).countedAttempts(3).reOfferBudget(2).build(),
                    tasks, List.of(), Set.of());
            var offeredAgain = EnvelopeReturn.evaluate(
                    EnvelopeEnd.builder().submitted(false).countedAttempts(2).reOfferBudget(2).build(),
                    tasks, List.of(), Set.of());

            assertAll("The lost task with a runnable task",
                    () -> assertEquals(Action.LOST, lost.action(), "The spent budget closes the task lost"),
                    () -> assertTrue(lost.handBack(), "A lost task takes the exit hand_back"),
                    () -> assertEquals(Action.RE_OFFER, offeredAgain.action(), "The budget allows the attempt again"),
                    () -> assertFalse(offeredAgain.handBack(), "A re-offer takes no fallback exit"));
        }

        @Test
        @DisplayName("the re-offer decision boundary is owned by the budget")
        void reOfferBoundary() {
            assertAll("The budget boundary",
                    () -> assertEquals(Action.RE_OFFER, EnvelopeReturn.reOfferDecision(0, 0),
                            "A budget of zero allows the first re-offer"),
                    () -> assertEquals(Action.LOST, EnvelopeReturn.reOfferDecision(1, 0),
                            "A budget of zero closes on the second counted end"));
        }
    }

    @Test
    @DisplayName("the last fix ends the remediation also beside an unfinished task of its deliverable")
    void lastFixEndsBesideAnUnfinishedTask() {
        // TASK-1000 sorts before TASK-999, so the order of the plan names the unfinished task as the last one
        var unfinished = task("TASK-999", "D1", Status.PENDING, List.of());
        var fix = task("TASK-1000", "D1", Status.COMPLETED, List.of()).withEnvelopeId("envelope-2");
        var end = EnvelopeEnd.builder().submitted(true).endedTaskId("TASK-1000").countedAttempts(0).reOfferBudget(2);

        assertAll("The end of the fix",
                () -> assertEquals(Outcome.REMEDIATION_CHAIN_TAIL, outcome(EnvelopeReturn.evaluate(
                        end.remediationTasks(true).build(), List.of(unfinished, fix), List.of(), Set.of())),
                        "The fix goes to the remediation commit"),
                () -> assertEquals(Outcome.CONTINUE, outcome(EnvelopeReturn.evaluate(
                        end.remediationTasks(false).build(), List.of(unfinished, fix), List.of(), Set.of())),
                        "A plain task is judged by the order alone"));
    }

    @Test
    @DisplayName("a fix that another one follows does not end the remediation, whichever envelope that one is in")
    void followedFixDoesNotEnd() {
        var first = task("TASK-004", "D1", Status.COMPLETED, List.of()).withEnvelopeId("envelope-2");
        var second = task("TASK-005", "D1", Status.PENDING, List.of("TASK-004"));
        var end = EnvelopeEnd.builder().submitted(true).endedTaskId("TASK-004").countedAttempts(0).reOfferBudget(2)
                .remediationTasks(true).build();

        assertAll("The end of the first fix",
                () -> assertEquals(Outcome.CONTINUE, outcome(EnvelopeReturn.evaluate(end,
                        List.of(first, second.withEnvelopeId("envelope-2")), List.of(), Set.of())),
                        "The second fix of the envelope is open"),
                () -> assertEquals(Outcome.CONTINUE, outcome(EnvelopeReturn.evaluate(end,
                        List.of(first, second.withEnvelopeId("envelope-3")), List.of(), Set.of())),
                        "The moved second fix is still open"));
    }
}
