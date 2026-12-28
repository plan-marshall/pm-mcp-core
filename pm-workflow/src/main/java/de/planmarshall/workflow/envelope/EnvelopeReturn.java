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

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.QuestionRecord;

/**
 * The pure return evaluation {@code execute.evaluate-envelope-return} of the envelope task (Model Work § Return
 * Evaluation; Phase Workflows § Task Envelope Execution, item 1).
 * <p>
 * The evaluation reads the envelope's recorded end, the persisted plan-task statuses and the open questions, and
 * answers one closed {@link Outcome} in the fixed precedence {@code question_pending}, {@code infeasible_pending},
 * {@code chain_tail}, {@code remediation_chain_tail}, {@code continue}, {@code all_complete}. It reads no store, no
 * queue and no clock. A task that ended without its required submits is re-offered within the compiled re-offer budget
 * and closes {@code lost} once the budget is spent; the exit {@code hand_back} follows every {@code lost}, also while
 * another plan task could run, because the specification names no condition for it.
 * {@code infeasible_pending} carries the {@code infeasible} trigger as a value for {@code PLAN-CL-43}. An infeasible
 * task that a re-planning has answered, or whose deliverable is no active one any more, is settled: it is handed in by
 * its id, raises the outcome no more, and counts
 * as ended for {@code all_complete}, so a re-planned plan can finish. A task whose re-planning only waited for a
 * prerequisite is not among them: it answers {@code infeasible_pending} again once nothing else can run.
 *
 * @since 0.1
 */
@UtilityClass
public class EnvelopeReturn {

    /** The closed outcome set of the return evaluation, in the evaluation's precedence order. */
    public enum Outcome {
        /** An open task question waits for an answer. */
        QUESTION_PENDING("question_pending"),
        /** A deliverable is infeasible and no runnable plan task remains. */
        INFEASIBLE_PENDING("infeasible_pending"),
        /** A deliverable's chain tail finished and the plan continues. */
        CHAIN_TAIL("chain_tail"),
        /** A remediation chain tail finished. */
        REMEDIATION_CHAIN_TAIL("remediation_chain_tail"),
        /** Runnable plan tasks remain. */
        CONTINUE("continue"),
        /** Every plan task is completed. */
        ALL_COMPLETE("all_complete");

        private final String wireName;

        Outcome(String wireName) {
            this.wireName = wireName;
        }

        /** @return the outcome's name in the representation */
        public String wireName() {
            return wireName;
        }

        /** @return the order of the outcome in the evaluation's precedence, zero first */
        public int precedence() {
            return ordinal();
        }
    }

    /** What the evaluation asks the caller to do with a task that ended without its submits. */
    public enum Action {
        /** A measured outcome of the closed set is returned. */
        OUTCOME,
        /** The envelope task is offered again within the re-offer budget. */
        RE_OFFER,
        /** The re-offer budget is spent and the task closes lost. */
        LOST
    }

    /**
     * The envelope's recorded end.
     *
     * @param submitted      whether the task recorded its required submits
     * @param yieldReason    the exit taken, or {@code null} when the task completed normally
     * @param endedTaskId    the plan task that ended in this envelope, or {@code null} when unknown
     * @param countedAttempts the counted attempt ends, this one included
     * @param reOfferBudget  the compiled re-offer budget of the state,
     *                       {@link de.planmarshall.workflow.task.WaitRequest#RE_OFFER_BUDGET}
     * @param remediationTasks whether the finished plan tasks are remediation tasks
     * @since 0.1
     */
    @Builder
    public record EnvelopeEnd(boolean submitted, MetricsRow.@Nullable YieldReason yieldReason,
    @Nullable String endedTaskId, int countedAttempts, int reOfferBudget, boolean remediationTasks) {

        /**
         * @param submitted       whether the required submits were recorded
         * @param yieldReason     the exit taken
         * @param endedTaskId     the plan task that ended in this envelope
         * @param countedAttempts the counted attempt ends
         * @param reOfferBudget   the re-offer budget
         * @param remediationTasks whether the finished tasks are remediation tasks
         * @throws IllegalArgumentException if a count is negative
         */
        public EnvelopeEnd {
            if (countedAttempts < 0) {
                throw new IllegalArgumentException("The counted attempts must not be negative: " + countedAttempts);
            }
            if (reOfferBudget < 0) {
                throw new IllegalArgumentException("The re-offer budget must not be negative: " + reOfferBudget);
            }
        }
    }

    /**
     * The evaluation result.
     *
     * @param action          what the caller does: an outcome, a re-offer or lost
     * @param outcome         the closed outcome when the action is {@link Action#OUTCOME}
     * @param trigger         the trigger value for {@code PLAN-CL-43}, {@code infeasible} for an infeasible pending
     *                        deliverable, otherwise {@code null}
     * @param handBack        whether the Phase 5 fallback exit {@code hand_back} follows: {@code true} for every
     *                        {@link Action#LOST} and for nothing else
     * @since 0.1
     */
    @Builder
    public record Evaluation(Action action, @Nullable Outcome outcome, @Nullable String trigger, boolean handBack) {

        /**
         * @param action   the action
         * @param outcome  the closed outcome
         * @param trigger  the trigger value
         * @param handBack whether the fallback follows
         * @throws NullPointerException     if the action is {@code null}
         * @throws IllegalArgumentException if the action and outcome disagree
         */
        public Evaluation {
            Objects.requireNonNull(action, "action");
            if ((action == Action.OUTCOME) != (outcome != null)) {
                throw new IllegalArgumentException("An outcome is present exactly when the action is OUTCOME");
            }
        }
    }

    /**
     * Evaluates the envelope return.
     *
     * @param end           the envelope's recorded end
     * @param tasks         the plan-task records
     * @param openQuestions the open question records, empty when none is open
     * @param settledInfeasible the ids of the settled infeasible plan tasks
     *                      ({@link de.planmarshall.core.store.InfeasibleAnswers#settled}): such a task neither raises
     *                      {@code infeasible_pending} again nor keeps the plan from being complete
     * @return the evaluation
     * @throws NullPointerException     if an argument or a task is {@code null}
     * @throws IllegalArgumentException if the task graph is corrupt
     */
    public static Evaluation evaluate(EnvelopeEnd end, List<PlanTaskRecord> tasks,
            List<QuestionRecord> openQuestions, Set<String> settledInfeasible) {
        Objects.requireNonNull(end, "end");
        Objects.requireNonNull(tasks, "tasks");
        Objects.requireNonNull(openQuestions, "openQuestions");
        Objects.requireNonNull(settledInfeasible, "settledInfeasible");
        var ordered = PlanTaskRecord.topologicalOrder(tasks);
        var runnable = PlanTaskRecord.runnableTasks(ordered);
        var inProgress = ordered.stream().filter(task -> task.status() == Status.IN_PROGRESS).toList();
        var hasWork = !runnable.isEmpty() || !inProgress.isEmpty();
        if (!end.submitted()) {
            return notSubmitted(end);
        }
        var allComplete = ordered.stream().allMatch(task -> settled(task, settledInfeasible));
        var infeasible = ordered.stream()
                .anyMatch(task -> task.status() == Status.INFEASIBLE && !settledInfeasible(task, settledInfeasible));
        var chainTails = chainTails(ordered);
        var chainTailFinished = chainTailFinished(end, ordered, chainTails);
        var finished = ordered.stream().filter(task -> task.status() == Status.COMPLETED).toList();
        if (!openQuestions.isEmpty()) {
            return outcome(Outcome.QUESTION_PENDING, null);
        }
        if (infeasible && !hasWork) {
            return outcome(Outcome.INFEASIBLE_PENDING, "infeasible");
        }
        if (chainTailFinished && !end.remediationTasks()) {
            return outcome(Outcome.CHAIN_TAIL, null);
        }
        if (chainTailFinished && end.remediationTasks() && !finished.isEmpty()) {
            return outcome(Outcome.REMEDIATION_CHAIN_TAIL, null);
        }
        if (!allComplete && hasWork) {
            return outcome(Outcome.CONTINUE, null);
        }
        if (allComplete) {
            return outcome(Outcome.ALL_COMPLETE, null);
        }
        return Evaluation.builder().action(Action.LOST).handBack(true).build();
    }

    private static Evaluation notSubmitted(EnvelopeEnd end) {
        if (end.countedAttempts() > end.reOfferBudget()) {
            return Evaluation.builder().action(Action.LOST).handBack(true).build();
        }
        return Evaluation.builder().action(Action.RE_OFFER).handBack(false).build();
    }

    private static boolean settled(PlanTaskRecord task, Set<String> settledInfeasible) {
        return task.status() == Status.COMPLETED || task.status() == Status.REMOVED
                || settledInfeasible(task, settledInfeasible);
    }

    private static boolean settledInfeasible(PlanTaskRecord task, Set<String> settledInfeasible) {
        return task.status() == Status.INFEASIBLE && settledInfeasible.contains(task.taskId());
    }

    private static boolean chainTailFinished(EnvelopeEnd end, List<PlanTaskRecord> ordered,
            Set<String> chainTails) {
        if (end.remediationTasks() && ordered.stream().filter(task -> task.taskId().equals(end.endedTaskId()))
                .anyMatch(task -> endsItsFixes(task, ordered))) {
            return true;
        }
        if (end.endedTaskId() != null && chainTails.contains(end.endedTaskId())) {
            return ordered.stream()
                    .anyMatch(task -> task.taskId().equals(end.endedTaskId())
                            && task.status() == Status.COMPLETED);
        }
        return end.yieldReason() == MetricsRow.YieldReason.CHAIN_TAIL
                && ordered.stream().anyMatch(task -> chainTails.contains(task.taskId())
                && task.status() == Status.COMPLETED);
    }

    /**
     * Whether a completed fix task is the last of its remediation. The order of the plan does not say it: an unfinished
     * task of the same deliverable, which no fix may depend on, can stand behind the fix. So the fixes have ended when
     * no unfinished task follows this one in its chain or shares its envelope.
     */
    private static boolean endsItsFixes(PlanTaskRecord fix, List<PlanTaskRecord> ordered) {
        var envelopeId = fix.envelopeId();
        return fix.status() == Status.COMPLETED && ordered.stream()
                .filter(task -> task.status() != Status.COMPLETED && task.status() != Status.REMOVED)
                .noneMatch(task -> task.dependsOn().contains(fix.taskId())
                        && task.deliverableId().equals(fix.deliverableId())
                        || envelopeId != null && envelopeId.equals(task.envelopeId()));
    }

    /**
     * Applies the re-offer budget to an attempt that ended without its required submits.
     *
     * @param countedAttempts the counted attempt ends, this one included
     * @param reOfferBudget   the compiled re-offer budget
     * @return {@link Action#RE_OFFER} while the budget allows another attempt, else {@link Action#LOST}
     */
    public static Action reOfferDecision(int countedAttempts, int reOfferBudget) {
        if (countedAttempts < 0 || reOfferBudget < 0) {
            throw new IllegalArgumentException("The counts must not be negative");
        }
        return countedAttempts > reOfferBudget ? Action.LOST : Action.RE_OFFER;
    }

    /**
     * @param tasks the plan tasks in dependency order
     * @return the ids of the chain-tail tasks (the last task of each deliverable)
     */
    public static Set<String> chainTails(List<PlanTaskRecord> tasks) {
        var last = new LinkedHashMap<String, String>();
        for (var task : tasks) {
            last.put(task.deliverableId(), task.taskId());
        }
        return new HashSet<>(last.values());
    }

    private static Evaluation outcome(Outcome outcome, @Nullable String trigger) {
        return Evaluation.builder().action(Action.OUTCOME).outcome(outcome).trigger(trigger).handBack(false).build();
    }

    /**
     * @param evaluation an evaluation
     * @return the outcome when the evaluation returned one
     */
    public static Optional<Outcome> outcomeOf(Evaluation evaluation) {
        Objects.requireNonNull(evaluation, "evaluation");
        return Optional.ofNullable(evaluation.outcome());
    }

    /**
     * @param evaluation an evaluation
     * @return the trigger value when one was raised
     */
    public static Optional<String> triggerOf(Evaluation evaluation) {
        Objects.requireNonNull(evaluation, "evaluation");
        return Optional.ofNullable(evaluation.trigger());
    }
}
