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

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.QueuedRevision;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.ast.LandingSteps;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.ast.StepCompletion;
import de.planmarshall.workflow.ast.StepCompletionStatus;
import de.planmarshall.workflow.finalize.PhaseExitCompleteness;

/**
 * The window in which a plan takes a revision from a chat (PM-WF-24; Phase Workflows § Revision from a Chat; State
 * Catalogue § A Proposal's States): the plan runs in Phase 5, or in finalize before the merge and before a hand-back.
 * <p>
 * Two ways out are judged by a lasting fact of the status and not by the state the plan stands in, because the plan
 * goes on in finalize behind each of them, through the post-run band: the landing by the record of its landing step,
 * {@code done}, and the hand-back and the return by the member {@code post_run_only}. The engine sets it where the
 * exit to the hand-back is taken: at the terminal of a phase, or of a unit the phase called, whose exit leads there, at
 * the state that calls the hand-back, and at {@code finalize.hand-back} itself; and where a post-run-only instance
 * version takes force ({@link #left}). So the window is closed in every state a plan passes afterwards, also after a
 * restart, and also where a pause holds the plan before the hand-back: {@code after_task} at the terminal, {@code
 * after_phase} at the call. A returned plan never enters {@code finalize.hand-back}: a plan returned at its adoption
 * composes its post-run-only version at {@code finalize.next-step}, for which the composition port is told the state
 * left and its outcome ({@link de.planmarshall.workflow.plan.InstanceComposition.Entry}). Where that composition is
 * refused, the plan stands there with a condition and its window open until the next advance composes the version.
 * <p>
 * A step is completed on the way into the hand-back only where its firing has ended before, which is behind {@code
 * finalize.merge-gate}: the specification has a step whose firing is open there recorded {@code failed} by the entry
 * of {@code finalize.hand-back}, and the verifier refuses a {@code completes} clause for it (Workflow DSL, Rule 9). The
 * engine writes no such record: it is the caller's, in the transaction of the advance.
 * <p>
 * A plan that leaves the window lets its queued revision lapse. The engine clears {@code queued_revision} in the status
 * write of the transition that leaves it, because no task boundary needs to come after it: the merge step is completed,
 * the hand-back is entered, the phase is another one, or the plan ends. A revision that is not cleared would wait in the
 * status for a boundary that never applies it, and refuse every later accept.
 *
 * @since 0.1
 */
@UtilityClass
public class RevisionWindow {

    /** The state every plan enters that ends without its merge. */
    static final String HAND_BACK = "finalize.hand-back";

    private static final Set<String> PHASES = Set.of(Phase.EXECUTE.wireName(), Phase.FINALIZE.wireName());

    /**
     * @param status the status of a plan
     * @return whether a revision of the plan may be proposed, accepted and applied
     * @throws NullPointerException if the status is {@code null}
     */
    public static boolean contains(WorkflowStatus status) {
        Objects.requireNonNull(status, "status");
        return PHASES.contains(status.phase()) && !HAND_BACK.equals(status.state()) && !status.postRunOnly()
                && LandingSteps.ALL.stream().map(status.steps()::get)
                .noneMatch(step -> step != null && step.outcome() == StepRecord.Outcome.DONE);
    }

    /**
     * The revision an advance of the plan let lapse, for the caller that tells the chats: the status before queued it,
     * the status after queues none, and no re-planning record names it. The status after is not asked where it
     * stands: one advance can pass the hand-back and go on to a state a running plan stands in too. A revision refused at its boundary leaves the same
     * two statuses: the caller tells the result of the boundary first, and a chat takes no second outcome.
     *
     * @param before the status before the advance
     * @param after  the status the advance wrote
     * @return the lapsed revision; empty when none was queued, or it was applied at its boundary
     * @throws NullPointerException if a status is {@code null}
     */
    public static Optional<QueuedRevision> lapsed(WorkflowStatus before, WorkflowStatus after) {
        Objects.requireNonNull(before, "before");
        Objects.requireNonNull(after, "after");
        return before.queued().filter(revision -> after.queued().isEmpty()
                && !applied(after, revision.chatId(), revision.turnId()));
    }

    /**
     * @param status the status of a plan
     * @param chatId the chat a revision was accepted in
     * @param turnId the turn of the accepted proposal
     * @return whether a re-planning record of the plan says that this revision was applied
     * @throws NullPointerException if an argument is {@code null}
     */
    public static boolean applied(WorkflowStatus status, String chatId, String turnId) {
        Objects.requireNonNull(chatId, "chatId");
        Objects.requireNonNull(turnId, "turnId");
        return status.replans().stream().map(ReplanRecord::chat).filter(Objects::nonNull)
                .anyMatch(chat -> chat.chatId().value().equals(chatId) && chat.turnId().value().equals(turnId));
    }

    /**
     * The status behind a transition: one that lands the plan's work records its landing step {@code done} and lets a
     * queued revision lapse, in the same write, so the status alone tells from then on that the window is closed.
     * <p>
     * The record of the hand-over {@code default:land-files} also says whether the plan's files were written
     * ({@code work_performed}), which the end of a claimed lesson reads after a crash: the transition that completes
     * the step and goes on wrote them (State Catalogue § {@code finalize.land-files}, the exit {@code written}), and
     * one that completes it and enters {@code finalize.hand-back} wrote nothing.
     * The record of {@code default:branch-cleanup} says nothing about its work. A verified unit never completes a step
     * of an open firing on a transition into {@code finalize.hand-back} (Rule 9 of the verifier), and the State
     * Catalogue gives {@code not_applicable} no such clause, so there the second form does not occur: the step keeps no
     * {@code done} record, and the gap {@code files_not_applicable} tells that nothing was written.
     *
     * @param status     the status the transition is taken in
     * @param transition the transition
     * @param at         the instant of the transition
     * @return the status behind the transition; unchanged where it does not land the work
     */
    static WorkflowStatus passed(WorkflowStatus status, OutcomeTransition transition, Instant at) {
        var landing = transition.completions().stream().filter(completion -> LandingSteps.ALL
                .contains(completion.stepId()) && completion.status() == StepCompletionStatus.DONE)
                .map(StepCompletion::stepId).toList();
        if (landing.isEmpty()) {
            return status;
        }
        var steps = new LinkedHashMap<>(status.steps());
        var wrote = !HAND_BACK.equals(transition.targetStateId());
        landing.forEach(step -> steps.put(step, PhaseExitCompleteness.landed(steps.get(step), at,
                status.loopBackIteration(), LandingSteps.LAND_FILES.equals(step) ? wrote : null)));
        return lapse(status.toBuilder().steps(steps).build());
    }

    /**
     * The status of a plan that left its run for the post-run band without landing: it says so from here on
     * ({@code post_run_only}), and a queued revision lapses in the same write.
     *
     * @param status the status of the plan
     * @return the status that says it; the same status where it says so already and queues nothing
     */
    static WorkflowStatus left(WorkflowStatus status) {
        return lapse(status.postRunOnly() ? status : status.withPostRunOnly(true));
    }

    /** @return the status as it is within the window or with nothing queued, else without its queued revision */
    static WorkflowStatus keptOrLapsed(WorkflowStatus status) {
        return contains(status) ? status : lapse(status);
    }

    /** @return the status without a queued revision */
    static WorkflowStatus lapse(WorkflowStatus status) {
        return status.queued().isEmpty() ? status : status.withQueuedRevision(null);
    }
}
