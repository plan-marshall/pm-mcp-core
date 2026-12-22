/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.util.List;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.RetryCounters.RetryRule;

/**
 * The routing of a merge refusal and the choice of the merge dispatch (Phase Workflows § Merge Path item 6; State
 * Catalogue § {@code finalize.merge-refused}, § {@code finalize.merge-dispatch}; Timeouts § Server-Rule Retry Budget).
 * <p>
 * {@link #route(Input, FindingsWritePort)} routes every value of {@link MergeRefusalClass} to its state. The first
 * {@code checks_pending} refusal at a head is free and enters the evidence wait with the lease released; a repeat after
 * the wait ended {@code all_green} charges {@code merge_refused_re_enter}, and a repeat whose budget is spent hands the
 * plan back with the gap {@code cause: provider_refused} naming the checks the provider called pending. A
 * {@code checks_failed} whose red check carried only a non-blocking finding makes that finding blocking through the
 * port and enters {@code finalize.remediate-barrier-ci}. {@link #dispatch} chooses {@code ci.enqueue} when the
 * observation reports {@code merge_queue_required: true} or the last dispatch was refused {@code queue_required},
 * otherwise {@code ci.merge}. The server-rule retry budget is {@value #SERVER_RULE_RETRY_BUDGET}.
 *
 * @since 0.1
 */
@UtilityClass
public class MergeRefusalRouting {

    /** The state the refusal routing runs in. */
    public static final String STATE_ID = "finalize.merge-refused";

    /** The state the dispatch runs in. */
    public static final String DISPATCH_STATE_ID = "finalize.merge-dispatch";

    /** The compiled server-rule retry budget: 2 retries. */
    public static final long SERVER_RULE_RETRY_BUDGET = 2;

    /** The re-entry target of a refusal. */
    public static final String MERGE_GATE = "finalize.merge-gate";

    /** The evidence wait of a checks-pending refusal. */
    public static final String MERGE_EVIDENCE_WAIT = "finalize.merge-evidence-wait";

    /** The CI remediation called by a checks-failed refusal with a now-blocking finding. */
    public static final String REMEDIATE_BARRIER_CI = "finalize.remediate-barrier-ci";

    /** The one fallback state. */
    public static final String HAND_BACK = "finalize.hand-back";

    /** The selector after a merged pull request. */
    public static final String NEXT_STEP = "finalize.next-step";

    /** The returned end of a plan without a commit beyond the base. */
    public static final String RETURNED_END = "returned";

    /** The gap cause of a non-waivable provider refusal and a spent retry budget. */
    public static final String PROVIDER_REFUSED_CAUSE = "provider_refused";

    /** The gap cause of a closed pull request. */
    public static final String PR_CLOSED_CAUSE = "pr_closed";

    /** The gap cause of a pull request merged without the plan's head. */
    public static final String PR_MERGED_CAUSE = "pr_merged";

    /** The gap cause of a spent retry budget. */
    public static final String EXHAUSTED_CAUSE = "exhausted";

    /** The closed dispatch choices of a merge act. */
    public enum Dispatch {
        /** Direct safe-merge. */
        MERGE("ci.merge"),
        /** Merge-queue enqueue. */
        ENQUEUE("ci.enqueue");

        private final String wireName;

        Dispatch(String wireName) {
            this.wireName = wireName;
        }

        /** @return the operation id of the dispatch */
        public String wireName() {
            return wireName;
        }
    }

    /** The closed outcomes of the refusal routing. */
    public enum Outcome {
        /** The refusal re-enters the merge gate within the retry budget. */
        RE_ENTER("re_enter"),
        /** A first checks-pending refusal enters the evidence wait without charging a budget. */
        EVIDENCE_WAIT("checks_pending"),
        /** The pull request was closed after the plan began. */
        PR_CLOSED(PR_CLOSED_CAUSE),
        /** The pull request merged without the plan's head. */
        PR_MERGED_UNLANDED("pr_merged_unlanded"),
        /** The pull request merged with the plan's head. */
        PR_MERGED(PR_MERGED_CAUSE),
        /** A red check carried only a non-blocking finding, now blocking. */
        CI_FAILED("ci_failed"),
        /** A non-waivable refusal of the provider's protection rules. */
        PROVIDER_REFUSED(PROVIDER_REFUSED_CAUSE),
        /** The server-rule retry budget is spent. */
        RETRY_SPENT("retry_spent"),
        /** The plan has no commit beyond the base and ends returned. */
        RETURNED(RETURNED_END);

        private final String wireName;

        Outcome(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the outcome */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The inputs of the refusal routing.
     *
     * @param refusalClass                the closed refusal class
     * @param headSha                     the plan's {@code HEAD}
     * @param firstChecksPendingAtHead    whether this is the first {@code checks_pending} refusal at this head
     * @param allGreenSincePending        whether the evidence wait ended {@code all_green} for this head since the
     *                                    first refusal
     * @param reEnterAttempts             the attempts already counted against {@code merge_refused_re_enter}
     * @param nonBlockingFindingId        the non-blocking finding of a red check; {@code null} unless the red check
     *                                    carried only a non-blocking finding
     * @param mergedHeadSha               the head the pull request merged with; {@code null} unless {@code merged}
     * @param pendingCheckNames           the checks the provider called pending; empty when none
     * @since 0.1
     */
    @Builder
    public record Input(MergeRefusalClass refusalClass, String headSha, boolean firstChecksPendingAtHead,
    boolean allGreenSincePending, long reEnterAttempts, @Nullable String nonBlockingFindingId,
    @Nullable String mergedHeadSha, List<String> pendingCheckNames) {

        /**
         * @throws NullPointerException     if a required component is null
         * @throws IllegalArgumentException if the attempts are negative
         */
        public Input {
            Objects.requireNonNull(refusalClass, "refusalClass");
            Objects.requireNonNull(headSha, "headSha");
            pendingCheckNames = List.copyOf(Objects.requireNonNull(pendingCheckNames, "pendingCheckNames"));
            if (reEnterAttempts < 0) {
                throw new IllegalArgumentException("reEnterAttempts must be at least 0: " + reEnterAttempts);
            }
        }
    }

    /**
     * The routing decision.
     *
     * @param outcome          the closed routing outcome
     * @param targetState      the state the engine routes to
     * @param chargedRule      the retry rule the decision charges; empty when none
     * @param gapCause         the gap cause of a hand-back; {@code null} unless the decision hands back
     * @param gapDetail        extra gap detail; {@code null} when none
     * @param blockingFindingId the finding made blocking through the port; {@code null} unless one was made
     * @since 0.1
     */
    @Builder
    public record Decision(Outcome outcome, String targetState, @Nullable RetryRule chargedRule,
    @Nullable String gapCause, @Nullable String gapDetail, @Nullable String blockingFindingId) {

        /**
         * @throws NullPointerException if the outcome or target state is {@code null}
         */
        public Decision {
            Objects.requireNonNull(outcome, "outcome");
            Objects.requireNonNull(targetState, "targetState");
        }

        /** @return the retry rule charged, if any */
        public Optional<RetryRule> charged() {
            return Optional.ofNullable(chargedRule);
        }

        /** @return the gap cause of a hand-back, if any */
        public Optional<String> gap() {
            return Optional.ofNullable(gapCause);
        }
    }

    /**
     * Chooses the merge dispatch from the observation and the last refusal.
     *
     * @param observation  the observed pull request
     * @param lastRefusal  the class of the last refusal; {@code null} when none or not a refusal
     * @return the dispatch choice
     */
    public static Dispatch dispatch(PullRequestObservation observation, @Nullable MergeRefusalClass lastRefusal) {
        Objects.requireNonNull(observation, "observation");
        if (Boolean.TRUE.equals(observation.mergeQueueRequired()) || lastRefusal == MergeRefusalClass.QUEUE_REQUIRED) {
            return Dispatch.ENQUEUE;
        }
        return Dispatch.MERGE;
    }

    /**
     * Routes one merge refusal.
     *
     * @param input the refusal inputs
     * @param findingsWrite the findings-write port, called only when a non-blocking finding is made blocking
     * @return the routing decision
     */
    public static Decision route(Input input, FindingsWritePort findingsWrite) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(findingsWrite, "findingsWrite");
        return switch (input.refusalClass()) {
            case BEHIND, CONFLICT, QUEUE_REQUIRED -> reEnter(input, null);
            case CHECKS_PENDING -> checksPending(input);
            case CHECKS_FAILED -> checksFailed(input, findingsWrite);
            case CLOSED -> new Decision(Outcome.PR_CLOSED, HAND_BACK, null, PR_CLOSED_CAUSE, null, null);
            case MERGED -> merged(input);
            case REVIEW_REQUIRED, BLOCKED, DRAFT, METHOD_NOT_ALLOWED, UNKNOWN -> new Decision(
                    Outcome.PROVIDER_REFUSED, HAND_BACK, null, PROVIDER_REFUSED_CAUSE,
                    input.refusalClass().wireName(), null);
        };
    }

    /**
     * Routes a moved head at dispatch: the head moved since the barrier evaluated it, so the gate is re-entered within
     * the budget of {@code merge_head_moved}, and a spent budget hands the plan back.
     *
     * @param headMovedAttempts the attempts already counted against {@code merge_head_moved}
     * @return the decision
     */
    public static Decision headMoved(long headMovedAttempts) {
        if (headMovedAttempts < 0) {
            throw new IllegalArgumentException("headMovedAttempts must be at least 0: " + headMovedAttempts);
        }
        if (headMovedAttempts >= SERVER_RULE_RETRY_BUDGET) {
            return new Decision(Outcome.RETRY_SPENT, HAND_BACK, null, EXHAUSTED_CAUSE, "budget: server_rule_retry",
                    null);
        }
        return new Decision(Outcome.RE_ENTER, MERGE_GATE, RetryRule.MERGE_HEAD_MOVED, null, null, null);
    }

    /**
     * @return the decision of a plan without any commit beyond the base, which ends {@code returned}
     */
    public static Decision returned() {
        return new Decision(Outcome.RETURNED, RETURNED_END, null, null, null, null);
    }

    private static Decision checksPending(Input input) {
        if (input.firstChecksPendingAtHead()) {
            return new Decision(Outcome.EVIDENCE_WAIT, MERGE_EVIDENCE_WAIT, null, null, null, null);
        }
        if (input.allGreenSincePending()) {
            if (input.reEnterAttempts() >= SERVER_RULE_RETRY_BUDGET) {
                var pending = input.pendingCheckNames().isEmpty() ? "checks the provider called pending"
                        : "pending checks: " + String.join(", ", input.pendingCheckNames());
                return new Decision(Outcome.RETRY_SPENT, HAND_BACK, null, PROVIDER_REFUSED_CAUSE,
                        pending + "; every observed check was complete", null);
            }
            return new Decision(Outcome.RE_ENTER, MERGE_GATE, RetryRule.MERGE_REFUSED_RE_ENTER, null, null, null);
        }
        return new Decision(Outcome.EVIDENCE_WAIT, MERGE_EVIDENCE_WAIT, null, null, null, null);
    }

    private static Decision checksFailed(Input input, FindingsWritePort findingsWrite) {
        if (input.nonBlockingFindingId() != null) {
            findingsWrite.markBlocking(input.nonBlockingFindingId());
            return new Decision(Outcome.CI_FAILED, REMEDIATE_BARRIER_CI, null, null, null,
                    input.nonBlockingFindingId());
        }
        return reEnter(input, null);
    }

    private static Decision merged(Input input) {
        if (input.mergedHeadSha() != null && input.mergedHeadSha().equals(input.headSha())) {
            return new Decision(Outcome.PR_MERGED, NEXT_STEP, null, null, null, null);
        }
        return new Decision(Outcome.PR_MERGED_UNLANDED, HAND_BACK, null, PR_MERGED_CAUSE, null, null);
    }

    private static Decision reEnter(Input input, @Nullable String detail) {
        if (input.reEnterAttempts() >= SERVER_RULE_RETRY_BUDGET) {
            return new Decision(Outcome.RETRY_SPENT, HAND_BACK, null, PROVIDER_REFUSED_CAUSE, detail, null);
        }
        return new Decision(Outcome.RE_ENTER, MERGE_GATE, RetryRule.MERGE_REFUSED_RE_ENTER, null, detail, null);
    }
}
