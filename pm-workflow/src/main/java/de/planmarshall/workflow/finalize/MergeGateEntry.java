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

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.TransmitOutcome;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.workflow.finalize.PhaseExitCompleteness.CurrencyContext;
import de.planmarshall.workflow.finalize.PhaseExitCompleteness.PositionResult;

/**
 * The gate entry of the merge path, the adoption of a pull request and the merged case of {@code finalize.open-pr}
 * (Phase Workflows § Merge Path item 1; State Catalogue § {@code finalize.merge-gate}, § {@code finalize.adopt-pr}, §
 * {@code finalize.open-pr}).
 * <p>
 * {@link #evaluate} builds the full closed outcome list of the gate entry: it observes every plan's recorded pull
 * request through the {@link PullRequestObservation} value, follows a retargeted base as {@code finalize.adopt-pr}
 * does, re-attempts the transmission of every finding whose {@code transmit_outcome} is {@code not_sent},
 * {@code partial} or {@code sent_unresolved} through the {@link TransmissionRetryPort}, runs Phase-Exit Completeness
 * through the one shared evaluator ({@link PhaseExitCompleteness#shared()}), ends {@code local_only} without a push remote
 * and {@code terminus_review_owed} from the supplied value, and routes the sanity re-check outcome. An observation
 * that cannot be made decides neither terminal state and proceeds.
 * <p>
 * {@link #adopt} decides the adoption of a retargeted pull request and writes nothing itself: it hands the observed
 * base and the observed base head to the {@link AdoptionWritePort}, whose adapter writes the base as the plan's
 * {@code base_branch}, re-stamps {@code main_sha} and runs the append of the decision-log record naming both bases
 * (through the {@link DecisionLogPort}) in one transaction. {@link #evaluate} follows a retargeted base through the
 * same port. An unchanged base calls neither port, so the plan's overrides stay as they are, and a re-entry that reads the
 * adopted base as the plan's base logs no second retarget.
 * {@link #openPrRoute} routes a pull request observed merged at {@code finalize.open-pr} to
 * {@code finalize.merge-gate}.
 *
 * @since 0.1
 */
@UtilityClass
public class MergeGateEntry {

    /** The state of the gate entry. */
    public static final String STATE_ID = "finalize.merge-gate";

    /** The fallback state. */
    public static final String HAND_BACK = "finalize.hand-back";

    /** The selector. */
    public static final String NEXT_STEP = "finalize.next-step";

    /** The sanity re-check state. */
    public static final String SANITY_RECHECK = "finalize.sanity-recheck";

    /** The merge-lease state entered when the sanity re-check passed. */
    public static final String MERGE_LEASE = "finalize.merge-lease";

    /** The review chain terminus state. */
    public static final String SELF_REVIEW = "finalize.self-review";

    /** The gap cause of a closed pull request. */
    public static final String PR_CLOSED_CAUSE = "pr_closed";

    /** The gap cause of a pull request merged without the plan's head. */
    public static final String PR_MERGED_CAUSE = "pr_merged";

    /** The gap cause of a local-only plan without a push remote. */
    public static final String LOCAL_ONLY_CAUSE = "local_only";

    private static final String PLAN_ID = "planId";
    private static final String OBSERVATION = "observation";
    private static final String STEPPED_OUT = "stepped_out";
    private static final String ADOPTION_WRITE = "adoptionWrite";
    private static final String DECISION_LOG = "decisionLog";

    /** The closed outcomes of the gate entry. */
    public enum Outcome {
        /** The observed pull request is closed: hand back with {@code pr_closed}. */
        PR_CLOSED(PR_CLOSED_CAUSE),
        /** The observed pull request merged the plan's head. */
        PR_MERGED(PR_MERGED_CAUSE),
        /** The observed pull request merged without the plan's head. */
        PR_MERGED_UNLANDED("pr_merged_unlanded"),
        /** The sanity check must run before the landing. */
        SANITY_REQUIRED("ready"),
        /** The sanity re-check passed and requests the lease. */
        SANITY_PASSED("passed"),
        /** The sanity re-check committed and moved the head. */
        SANITY_PASSED_COMMITTED("passed_committed"),
        /** The sanity re-check stepped out. */
        SANITY_STEPPED_OUT(STEPPED_OUT),
        /** A lower-order step is unmet. */
        INCOMPLETE("incomplete"),
        /** The project has no push remote. */
        LOCAL_ONLY(LOCAL_ONLY_CAUSE),
        /** A consumed review-evidence waiver covers a head no bot reviewed. */
        TERMINUS_REVIEW_OWED("terminus_review_owed");

        private final String wireName;

        Outcome(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the outcome */
        public String wireName() {
            return wireName;
        }
    }

    /** The closed outcomes of the sanity re-check, entering as a value. */
    public enum SanityOutcome {
        /** The sanity check passed. */
        PASSED("passed"),
        /** The sanity check committed and moved the head. */
        PASSED_COMMITTED("passed_committed"),
        /** The sanity check stepped out. */
        STEPPED_OUT(MergeGateEntry.STEPPED_OUT);

        private final String wireName;

        SanityOutcome(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the outcome */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One finding whose transmission may be re-attempted.
     *
     * @param findingId       the finding id
     * @param transmitOutcome the finding's current transmit outcome
     * @since 0.1
     */
    public record FindingTransmission(String findingId, TransmitOutcome transmitOutcome) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public FindingTransmission {
            Objects.requireNonNull(findingId, "findingId");
            Objects.requireNonNull(transmitOutcome, "transmitOutcome");
        }
    }

    /**
     * The inputs of the gate entry.
     *
     * @param planId               the plan id
     * @param planBaseBranch       the plan's base branch
     * @param headSha              the plan's {@code HEAD}
     * @param observation          the observed pull request
     * @param findings             the findings whose transmission may be re-attempted
     * @param hasPushRemote        whether the project has a push remote
     * @param terminusReviewOwed   whether a consumed review-evidence waiver covers a head no bot reviewed
     * @param targetOrder          the order being entered by Phase-Exit Completeness
     * @param steps                the plan instance's step descriptors
     * @param records              the persisted step records by step id
     * @param currencyContext      the currency values of the completeness check
     * @param sanityOutcome        the sanity re-check outcome; {@code null} when it has not run
     * @param observedBaseMainSha  the base head the observation read; {@code null} when not read, which a
     *                             retargeted base refuses ({@code IllegalArgumentException} from {@code evaluate})
     * @since 0.1
     */
    @Builder
    public record Input(String planId, String planBaseBranch, String headSha,
    PullRequestObservation observation, List<FindingTransmission> findings, boolean hasPushRemote,
    boolean terminusReviewOwed, int targetOrder, Collection<FinalizeStepDescriptor> steps,
    Map<String, StepRecord> records, CurrencyContext currencyContext, @Nullable SanityOutcome sanityOutcome,
    @Nullable String observedBaseMainSha) {

        /**
         * @throws NullPointerException if a required component is null
         */
        public Input {
            Objects.requireNonNull(planId, PLAN_ID);
            Objects.requireNonNull(planBaseBranch, "planBaseBranch");
            Objects.requireNonNull(headSha, "headSha");
            Objects.requireNonNull(observation, OBSERVATION);
            findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
            Objects.requireNonNull(steps, "steps");
            Objects.requireNonNull(records, "records");
            Objects.requireNonNull(currencyContext, "currencyContext");
        }
    }

    /**
     * A base retarget the gate entry followed or the adoption applied.
     *
     * @param planId        the plan
     * @param oldBaseBranch the base before the retarget
     * @param newBaseBranch the observed base
     * @param mainSha       the stamped {@code main_sha}; {@code null} when not read
     * @since 0.1
     */
    @Builder
    public record Retarget(String planId, String oldBaseBranch, String newBaseBranch, @Nullable String mainSha) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Retarget {
            Objects.requireNonNull(planId, PLAN_ID);
            Objects.requireNonNull(oldBaseBranch, "oldBaseBranch");
            Objects.requireNonNull(newBaseBranch, "newBaseBranch");
        }
    }

    /**
     * The gate-entry decision.
     *
     * @param outcome             the closed outcome
     * @param targetState         the state the engine routes to
     * @param retarget            the base retarget, {@code null} when the base did not change
     * @param retransmittedFindings the findings whose transmission was re-attempted
     * @param missingSteps        the missing lower-order steps of {@code incomplete}; empty otherwise
     * @param gapCause            the gap cause of a hand-back; {@code null} otherwise
     * @param gapDetail           extra gap detail; {@code null} when none
     * @since 0.1
     */
    @Builder
    public record Decision(Outcome outcome, String targetState, @Nullable Retarget retarget,
    List<String> retransmittedFindings, List<String> missingSteps, @Nullable String gapCause,
    @Nullable String gapDetail) {

        /**
         * @throws NullPointerException if a required component is null
         */
        public Decision {
            Objects.requireNonNull(outcome, "outcome");
            Objects.requireNonNull(targetState, "targetState");
            retransmittedFindings = List.copyOf(Objects.requireNonNull(retransmittedFindings,
                    "retransmittedFindings"));
            missingSteps = List.copyOf(Objects.requireNonNull(missingSteps, "missingSteps"));
        }
    }

    /**
     * Evaluates the gate entry.
     *
     * @param input         the gate-entry inputs
     * @param retryPort     the transmission re-attempt port
     * @param adoptionWrite the port onto the adoption's transaction, called only when the pull request was retargeted
     * @param decisionLog   the decision-log port, called only inside that transaction
     * @return the gate-entry decision
     */
    public static Decision evaluate(Input input, TransmissionRetryPort retryPort, AdoptionWritePort adoptionWrite,
            DecisionLogPort decisionLog) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(retryPort, "retryPort");
        Objects.requireNonNull(adoptionWrite, ADOPTION_WRITE);
        Objects.requireNonNull(decisionLog, DECISION_LOG);
        var observation = input.observation();
        if (observation.state() == PullRequestObservation.State.CLOSED) {
            return handBack(Outcome.PR_CLOSED, HAND_BACK, PR_CLOSED_CAUSE, null, null, List.of());
        }
        if (observation.state() == PullRequestObservation.State.MERGED) {
            var mergedHead = observation.mergedHeadSha() != null ? observation.mergedHeadSha()
                    : observation.headSha();
            if (input.headSha().equals(mergedHead)) {
                return new Decision(Outcome.PR_MERGED, NEXT_STEP, null, List.of(), List.of(), null, null);
            }
            return handBack(Outcome.PR_MERGED_UNLANDED, HAND_BACK, PR_MERGED_CAUSE, null, null, List.of());
        }
        Retarget retarget = null;
        if (observation.retargetedFrom(input.planBaseBranch())) {
            var newBase = Objects.requireNonNull(observation.baseBranch(), "observed base branch");
            var baseHead = requireBaseHead(input.observedBaseMainSha());
            retarget = new Retarget(input.planId(), input.planBaseBranch(), newBase, baseHead);
            writeAdoption(new DecisionLogPort.BaseRetarget(input.planId(), input.planBaseBranch(), newBase,
                    baseHead), adoptionWrite, decisionLog);
        }
        var retransmitted = new ArrayList<String>();
        for (var finding : input.findings()) {
            if (retryable(finding.transmitOutcome())) {
                retryPort.retry(finding.findingId(), finding.transmitOutcome());
                retransmitted.add(finding.findingId());
            }
        }
        var retransmittedCopy = List.copyOf(retransmitted);
        if (!input.hasPushRemote()) {
            return new Decision(Outcome.LOCAL_ONLY, HAND_BACK, retarget, retransmittedCopy, List.of(),
                    LOCAL_ONLY_CAUSE, null);
        }
        if (input.terminusReviewOwed()) {
            return new Decision(Outcome.TERMINUS_REVIEW_OWED, SELF_REVIEW, retarget, retransmittedCopy, List.of(),
                    null, null);
        }
        PositionResult position = PhaseExitCompleteness.shared().evaluatePosition(input.targetOrder(), input.steps(),
                input.records(), input.currencyContext());
        if (!position.complete()) {
            return new Decision(Outcome.INCOMPLETE, NEXT_STEP, retarget, retransmittedCopy, position.missingSteps(),
                    null, null);
        }
        if (input.sanityOutcome() == null) {
            return new Decision(Outcome.SANITY_REQUIRED, SANITY_RECHECK, retarget, retransmittedCopy, List.of(),
                    null, null);
        }
        return switch (input.sanityOutcome()) {
            case PASSED -> new Decision(Outcome.SANITY_PASSED, MERGE_LEASE, retarget, retransmittedCopy, List.of(),
                    null, null);
            case PASSED_COMMITTED -> new Decision(Outcome.SANITY_PASSED_COMMITTED, NEXT_STEP, retarget,
                    retransmittedCopy, List.of(), null, null);
            case STEPPED_OUT -> new Decision(Outcome.SANITY_STEPPED_OUT, HAND_BACK, retarget, retransmittedCopy,
                    List.of(), STEPPED_OUT, null);
        };
    }

    /**
     * The adoption of a pull request: for a retargeted base the adoption's transaction is run through the
     * {@link AdoptionWritePort}, which writes the observed base as the plan's base, re-stamps {@code main_sha} from the
     * observed base head and runs the append of the decision-log record naming both bases; an unchanged base calls no
     * port and stamps nothing.
     *
     * @param planId          the plan
     * @param planBaseBranch  the plan's base branch
     * @param observation     the observed pull request
     * @param observedBaseHead the observed base branch's head; {@code null} when not read, which is allowed only
     *                        for an unchanged base
     * @param adoptionWrite   the port onto the adoption's transaction
     * @param decisionLog     the decision-log port, called only inside that transaction
     * @return the adoption result
     * @throws IllegalArgumentException if the base is retargeted and its head was not read
     */
    public static Adoption adopt(String planId, String planBaseBranch, PullRequestObservation observation,
            @Nullable String observedBaseHead, AdoptionWritePort adoptionWrite, DecisionLogPort decisionLog) {
        Objects.requireNonNull(planId, PLAN_ID);
        Objects.requireNonNull(planBaseBranch, "planBaseBranch");
        Objects.requireNonNull(observation, OBSERVATION);
        Objects.requireNonNull(adoptionWrite, ADOPTION_WRITE);
        Objects.requireNonNull(decisionLog, DECISION_LOG);
        if (!observation.retargetedFrom(planBaseBranch)) {
            return new Adoption(false, planBaseBranch, planBaseBranch, null, observation.headSha());
        }
        var newBase = Objects.requireNonNull(observation.baseBranch(), "observed base branch");
        var baseHead = requireBaseHead(observedBaseHead);
        writeAdoption(new DecisionLogPort.BaseRetarget(planId, planBaseBranch, newBase, baseHead),
                adoptionWrite, decisionLog);
        return new Adoption(true, planBaseBranch, newBase, baseHead, observation.headSha());
    }

    /**
     * A retargeted base is adopted only with its observed head: the base and {@code main_sha} change together, so
     * a retarget whose base head was not read is refused before any port is called.
     */
    private static String requireBaseHead(@Nullable String observedBaseHead) {
        if (observedBaseHead == null) {
            throw new IllegalArgumentException(
                    "a retargeted base is adopted only with its observed base head; the base head was not read");
        }
        return observedBaseHead;
    }

    private static void writeAdoption(DecisionLogPort.BaseRetarget retarget, AdoptionWritePort adoptionWrite,
            DecisionLogPort decisionLog) {
        adoptionWrite.adopt(retarget, () -> decisionLog.appendBaseRetarget(retarget));
    }

    /**
     * The result of the adoption of a pull request.
     *
     * @param retargeted      whether the base changed
     * @param oldBaseBranch   the base before the adoption
     * @param baseBranch      the plan's base branch after the adoption
     * @param mainSha         the {@code main_sha} the adoption stamped; {@code null} when the base is unchanged
     * @param headSha         the pull request's observed head commit; {@code null} when unavailable
     * @since 0.1
     */
    @Builder
    public record Adoption(boolean retargeted, String oldBaseBranch, String baseBranch,
    @Nullable String mainSha, @Nullable String headSha) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Adoption {
            Objects.requireNonNull(oldBaseBranch, "oldBaseBranch");
            Objects.requireNonNull(baseBranch, "baseBranch");
        }
    }

    /**
     * Routes {@code finalize.open-pr} observing a pull request.
     *
     * @param observation the observed pull request
     * @return {@code finalize.merge-gate} when the pull request is merged, otherwise {@code finalize.next-step}
     */
    public static String openPrRoute(PullRequestObservation observation) {
        Objects.requireNonNull(observation, OBSERVATION);
        return observation.state() == PullRequestObservation.State.MERGED ? STATE_ID : NEXT_STEP;
    }

    private static boolean retryable(TransmitOutcome outcome) {
        return outcome == TransmitOutcome.NOT_SENT || outcome == TransmitOutcome.PARTIAL
                || outcome == TransmitOutcome.SENT_UNRESOLVED;
    }

    private static Decision handBack(Outcome outcome, String targetState, String cause, @Nullable String detail,
            @Nullable Retarget retarget, List<String> retransmitted) {
        return new Decision(outcome, targetState, retarget, retransmitted, List.of(), cause, detail);
    }
}
