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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatus.PolicyCounter;

/**
 * The accounting of loop-backs and remediation budgets in the status of a plan (PM-WF-7: every budget is persisted and
 * never reset; a spent budget ends in the outcome {@value #EXHAUSTED}, never in another loop-back).
 * <p>
 * Three counts are kept, each only ever raised:
 * <ul>
 * <li>{@code loop_back_iteration}, advanced by every loop-back begun: a loop-back of a remediation policy's
 * {@code fix} and a {@code loop_back_outline}. It labels the iterations and bounds nothing.</li>
 * <li>{@code outline_loop_backs}, the {@code loop_back_outline} transitions taken, bounded by the outline loop-back
 * budget: the compiled {@value #OUTLINE_LOOP_BACK_BUDGET}, or the value a raise waiver composed into the plan
 * instance.</li>
 * <li>{@code policy_counters}, per remediation policy class the retries and fixes charged, bounded by the budgets the
 * plan instance binds for that class. Re-entering the policy's unit reads the same counter again.</li>
 * </ul>
 * Beside them, {@code outline_review_revisions} counts the {@code revise} answers of the outline review of a light
 * plan, charged by {@code outline.route-review} on every path against its budget: the default of the {@code fix}
 * budget of {@code qgate-findings} ({@value #OUTLINE_REVIEW_REVISIONS_DEFAULT}), hard cap
 * {@value #OUTLINE_REVIEW_REVISIONS_HARD_CAP}, never reset. A charge returns the status with the count raised
 * ({@link Charge.Granted}), or, when the budget is spent, the outcome {@value #EXHAUSTED} (or, for the outline
 * review, {@value #RETURNED}) with the status unchanged ({@link Charge.Exhausted}). The accounting is kept for plan
 * scopes only, as the status store admits.
 *
 * @since 0.1
 */
@UtilityClass
public final class LoopBackBudget {

    /** The compiled budget of {@code loop_back_outline} transitions per plan. */
    public static final long OUTLINE_LOOP_BACK_BUDGET = 1;

    /** The default budget of the outline review revisions of a light plan: the {@code fix} budget of qgate-findings. */
    public static final long OUTLINE_REVIEW_REVISIONS_DEFAULT = 3;

    /** The hard cap of the outline review revisions budget of a light plan. */
    public static final long OUTLINE_REVIEW_REVISIONS_HARD_CAP = 5;

    /** The outcome a spent budget yields instead of the loop-back. */
    public static final String EXHAUSTED = "exhausted";

    /** The fallback a spent outline review revisions budget takes. */
    public static final String RETURNED = "returned";

    /**
     * What a charge against a budget yields.
     *
     * @since 0.1
     */
    public sealed interface Charge permits Charge.Granted, Charge.Exhausted {

        /**
         * The budget had room: the charge is counted.
         *
         * @param status the status with the count raised
         * @since 0.1
         */
        record Granted(WorkflowStatus status) implements Charge {

            /** @throws NullPointerException if the status is {@code null} */
            public Granted {
                Objects.requireNonNull(status, "status");
            }
        }

        /**
         * The budget is spent: the outcome it yields is taken instead, and nothing is counted.
         *
         * @param used    the charges counted against the budget
         * @param budget  the budget
         * @param outcome the outcome a spent budget yields: {@value LoopBackBudget#EXHAUSTED} for a loop-back, or
         *                {@value LoopBackBudget#RETURNED} for the outline review revisions
         * @since 0.1
         */
        public record Exhausted(long used, long budget, String outcome) implements Charge {

            /**
             * The exhaustion of a loop-back budget, which yields {@value LoopBackBudget#EXHAUSTED}.
             *
             * @param used   the charges counted against the budget
             * @param budget the budget
             */
            public Exhausted(long used, long budget) {
                this(used, budget, EXHAUSTED);
            }

            /**
             * @throws NullPointerException     if the outcome is {@code null}
             * @throws IllegalArgumentException if the outcome is neither {@code exhausted} nor {@code returned}
             */
            public Exhausted {
                Objects.requireNonNull(outcome, "outcome");
                if (!EXHAUSTED.equals(outcome) && !RETURNED.equals(outcome)) {
                    throw new IllegalArgumentException("unknown exhaustion outcome '%s'".formatted(outcome));
                }
            }
        }
    }

    /**
     * Charges a {@code loop_back_outline} against the compiled outline loop-back budget.
     *
     * @param status the status of a plan
     * @return the granted loop-back, or the exhaustion
     * @throws IllegalArgumentException if the status is not that of a plan
     */
    public static Charge outlineLoopBack(WorkflowStatus status) {
        return outlineLoopBack(status, OUTLINE_LOOP_BACK_BUDGET);
    }

    /**
     * Charges a {@code revise} answer of the outline review of a light plan against its default budget,
     * {@value #OUTLINE_REVIEW_REVISIONS_DEFAULT}.
     *
     * @param status the status of a plan
     * @return the granted charge, or the exhaustion whose outcome is {@value #RETURNED}
     * @throws IllegalArgumentException if the status is not that of a plan
     */
    public static Charge outlineReviewRevision(WorkflowStatus status) {
        return outlineReviewRevision(status, OUTLINE_REVIEW_REVISIONS_DEFAULT);
    }

    /**
     * Charges a {@code revise} answer of the outline review of a light plan against the budget the plan instance
     * binds (the default {@value #OUTLINE_REVIEW_REVISIONS_DEFAULT}, hard cap
     * {@value #OUTLINE_REVIEW_REVISIONS_HARD_CAP}). A granted charge raises {@code outline_review_revisions} by one;
     * the count is never reset.
     *
     * @param status the status of a plan
     * @param budget the effective budget: the default or the raised one of the plan instance
     * @return the granted charge, or the exhaustion whose outcome is {@value #RETURNED}
     * @throws IllegalArgumentException if the status is not that of a plan, or the budget is negative or above the
     *                                  hard cap {@value #OUTLINE_REVIEW_REVISIONS_HARD_CAP}
     */
    public static Charge outlineReviewRevision(WorkflowStatus status, long budget) {
        requirePlan(status);
        requireBudget(budget);
        if (budget > OUTLINE_REVIEW_REVISIONS_HARD_CAP) {
            throw new IllegalArgumentException("the outline review revisions budget is at most %d: %d"
                    .formatted(OUTLINE_REVIEW_REVISIONS_HARD_CAP, budget));
        }
        if (status.outlineReviewRevisions() >= budget) {
            return new Charge.Exhausted(status.outlineReviewRevisions(), budget, RETURNED);
        }
        return new Charge.Granted(status.toBuilder()
                .outlineReviewRevisions(status.outlineReviewRevisions() + 1)
                .build());
    }

    /**
     * Charges a {@code loop_back_outline} against an outline loop-back budget. A granted loop-back raises
     * {@code outline_loop_backs} and {@code loop_back_iteration} by one.
     *
     * @param status the status of a plan
     * @param budget the effective budget: the compiled one, or the raised one of the plan instance
     * @return the granted loop-back, or the exhaustion
     * @throws IllegalArgumentException if the status is not that of a plan, or the budget is negative
     */
    public static Charge outlineLoopBack(WorkflowStatus status, long budget) {
        requirePlan(status);
        requireBudget(budget);
        if (status.outlineLoopBacks() >= budget) {
            return new Charge.Exhausted(status.outlineLoopBacks(), budget);
        }
        return new Charge.Granted(status.toBuilder()
                .outlineLoopBacks(status.outlineLoopBacks() + 1)
                .loopBackIteration(status.loopBackIteration() + 1)
                .build());
    }

    /**
     * Charges the loop-back of a remediation policy's {@code fix} against the class's fix budget. A granted loop-back
     * raises the class's {@code fix_used} and {@code loop_back_iteration} by one.
     *
     * @param status      the status of a plan
     * @param policyClass the remediation policy class, for example {@code ci-failure}
     * @param fixBudget   the fix budget the plan instance binds for the class
     * @return the granted loop-back, or the exhaustion
     * @throws IllegalArgumentException if the status is not that of a plan, the class is not a remediation policy
     *                                  class, or the budget is negative
     */
    public static Charge policyLoopBack(WorkflowStatus status, String policyClass, long fixBudget) {
        return policyLoopBack(status, policyClass, fixBudget, List.of(), Map.of());
    }

    /**
     * Charges the loop-back of a remediation policy's {@code fix} against the class's fix budget and appends the
     * round record of the charged fix with its findings and their reproducing tests. The charge comes before the fix,
     * so the record has no commit yet; {@link #attachFixCommit} writes it.
     *
     * @param status      the status of a plan
     * @param policyClass the remediation policy class
     * @param fixBudget   the fix budget the plan instance binds for the class
     * @param findings    the ids of the findings the round's fix task carried; may be empty
     * @param tests       the failing test that reproduced each of them, by the finding's id; may be empty
     * @return the granted loop-back, or the exhaustion
     * @throws NullPointerException     if the findings, the tests or an element is {@code null}
     * @throws IllegalArgumentException if the status is not that of a plan, the class is not a remediation policy
     *                                  class, the budget is negative, a finding id or a test is blank, or a test names
     *                                  a finding that is not carried; also when the budget is spent
     */
    public static Charge policyLoopBack(WorkflowStatus status, String policyClass, long fixBudget,
            List<String> findings, Map<String, String> tests) {
        requirePlan(status);
        requireBudget(fixBudget);
        var counter = counterOf(status, policyClass);
        var round = nextRound(counter, findings, tests);
        if (fixSpent(counter) >= fixBudget) {
            return new Charge.Exhausted(counter.fixUsed(), fixBudget);
        }
        var charged = chargeFix(counter, round);
        return new Charge.Granted(status.toBuilder()
                .policyCounters(withCounter(status, policyClass, charged))
                .loopBackIteration(status.loopBackIteration() + 1)
                .build());
    }

    private static WorkflowStatus.RoundRecord nextRound(WorkflowStatus.PolicyCounter counter, List<String> findings,
            Map<String, String> tests) {
        return new WorkflowStatus.RoundRecord(counter.fixUsed() + 1, findings, tests, null);
    }

    private static WorkflowStatus.PolicyCounter chargeFix(WorkflowStatus.PolicyCounter counter,
            WorkflowStatus.RoundRecord round) {
        var rounds = new ArrayList<>(counter.rounds());
        rounds.add(round);
        return withRounds(counter, round.round(), rounds);
    }

    private static WorkflowStatus.PolicyCounter withRounds(WorkflowStatus.PolicyCounter counter, long fixUsed,
            List<WorkflowStatus.RoundRecord> rounds) {
        return WorkflowStatus.PolicyCounter.builder().retryUsed(counter.retryUsed()).fixUsed(fixUsed)
                .renewedFrom(counter.renewedFrom()).lastRetry(counter.lastRetry()).rounds(rounds).build();
    }

    /**
     * Writes the commit of a round's fix into its round record, once the commit exists. The record takes the commit
     * once: the same commit again changes nothing, so a repeated state is harmless.
     *
     * @param status    the status of a plan
     * @param round     the class and round of the fix
     * @param fixCommit the fix commit, a full object name
     * @return the status with the commit in the round's record; the status itself when no policy counter holds the
     *         round, as for a self-review or a loop-back iteration, or the record names this commit already
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the status is not that of a plan, or the commit is no full object name
     * @throws IllegalStateException    if the record names another commit
     */
    public static WorkflowStatus attachFixCommit(WorkflowStatus status, RemediationRound round, String fixCommit) {
        requirePlan(status);
        Objects.requireNonNull(round, "round");
        Objects.requireNonNull(fixCommit, "fixCommit");
        var policyClass = round.remediationClass().wireName();
        var counter = status.policyCounters().get(policyClass);
        var open = counter == null ? null : counter.rounds().stream()
                .filter(candidate -> candidate.round() == round.round()).findFirst().orElse(null);
        if (open == null || fixCommit.equals(open.fixCommit())) {
            return status;
        }
        if (open.fixCommit() != null) {
            throw new IllegalStateException("The round %d of %s names the fix commit %s already, not %s"
                    .formatted(round.round(), policyClass, open.fixCommit(), fixCommit));
        }
        var attached = open.toBuilder().fixCommit(fixCommit).build();
        var rounds = counter.rounds().stream().map(candidate -> candidate == open ? attached : candidate).toList();
        return status.toBuilder().policyCounters(withCounter(status, policyClass,
                withRounds(counter, counter.fixUsed(), rounds))).build();
    }

    /** The outcome of one fix attempt charged to the fix budget. */
    public enum FixAttempt {
        /** The fix task submitted a change; its commit comes later. */
        FIXED,
        /** The fix task submitted no change; still charged, so it consumes its attempt. */
        NO_CHANGE,
        /** The artifact was unchanged; refused {@code fix_unchanged} and not charged. */
        REFUSED_UNCHANGED
    }

    /**
     * Charges one fix attempt against the class's fix budget: a fix that changes nothing ({@link
     * FixAttempt#NO_CHANGE}) is charged as well, and a refused unchanged artifact ({@link
     * FixAttempt#REFUSED_UNCHANGED}) is not charged and leaves the status unchanged.
     *
     * @param status      the status of a plan
     * @param policyClass the remediation policy class
     * @param fixBudget   the fix budget the plan instance binds for the class
     * @param attempt     the fix attempt's outcome
     * @return the granted charge (the unchanged status for a refused unchanged artifact), or the exhaustion
     * @throws NullPointerException     if the attempt is {@code null}
     * @throws IllegalArgumentException if the status is not that of a plan, the class is not a remediation policy
     *                                  class, or the budget is negative
     */
    public static Charge policyFix(WorkflowStatus status, String policyClass, long fixBudget, FixAttempt attempt) {
        return policyFix(status, policyClass, fixBudget, attempt, List.of(), Map.of());
    }

    /**
     * Charges one fix attempt and appends the round record of the charged fix with its findings and their reproducing
     * tests, still without a commit ({@link #attachFixCommit}); a refused unchanged artifact appends none and leaves
     * the status unchanged.
     *
     * @param status      the status of a plan
     * @param policyClass the remediation policy class
     * @param fixBudget   the fix budget the plan instance binds for the class
     * @param attempt     the fix attempt's outcome
     * @param findings    the ids of the findings the round's fix task carried; may be empty
     * @param tests       the failing test that reproduced each of them, by the finding's id; may be empty
     * @return the granted charge (the unchanged status for a refused unchanged artifact), or the exhaustion
     * @throws NullPointerException     if the attempt, the findings, the tests or an element is {@code null}
     * @throws IllegalArgumentException if the status is not that of a plan, the class is not a remediation policy
     *                                  class, the budget is negative, a finding id or a test is blank, or a test names
     *                                  a finding that is not carried; also when nothing is charged
     */
    public static Charge policyFix(WorkflowStatus status, String policyClass, long fixBudget, FixAttempt attempt,
            List<String> findings, Map<String, String> tests) {
        Objects.requireNonNull(attempt, "attempt");
        requirePlan(status);
        requireBudget(fixBudget);
        var counter = counterOf(status, policyClass);
        var round = nextRound(counter, findings, tests);
        if (attempt == FixAttempt.REFUSED_UNCHANGED) {
            return new Charge.Granted(status);
        }
        if (fixSpent(counter) >= fixBudget) {
            return new Charge.Exhausted(counter.fixUsed(), fixBudget);
        }
        return new Charge.Granted(status.toBuilder()
                .policyCounters(withCounter(status, policyClass, chargeFix(counter, round)))
                .build());
    }

    /**
     * Renews one remediation policy class at a re-planning that re-enters execution: records the current counts as
     * {@code renewed_from} and keeps the per-round records unchanged (append-only).
     *
     * @param status      the status of a plan
     * @param policyClass the remediation policy class
     * @param replanId    the re-planning identifier, {@code ^RP-[0-9]+$}
     * @return the status with the counter renewed
     * @throws NullPointerException     if the re-planning id is {@code null}
     * @throws IllegalArgumentException if the status is not that of a plan, the class is not a remediation policy
     *                                  class, or the re-planning id has another shape
     */
    public static WorkflowStatus renew(WorkflowStatus status, String policyClass, String replanId) {
        requirePlan(status);
        var counter = counterOf(status, policyClass);
        var renewed = WorkflowStatus.PolicyCounter.builder().retryUsed(counter.retryUsed())
                .fixUsed(counter.fixUsed())
                .renewedFrom(new WorkflowStatus.Renewal(counter.retryUsed(), counter.fixUsed(), replanId))
                .lastRetry(counter.lastRetry()).rounds(counter.rounds()).build();
        return status.toBuilder().policyCounters(withCounter(status, policyClass, renewed)).build();
    }

    /** The fixes charged against the effective ceiling: the ones since the last renewal, all before any. */
    private static long fixSpent(WorkflowStatus.PolicyCounter counter) {
        var renewal = counter.renewedFrom();
        return renewal == null ? counter.fixUsed() : counter.fixUsed() - renewal.fixUsed();
    }

    /** The retries charged against the effective ceiling: the ones since the last renewal, all before any. */
    private static long retrySpent(WorkflowStatus.PolicyCounter counter) {
        var renewal = counter.renewedFrom();
        return renewal == null ? counter.retryUsed() : counter.retryUsed() - renewal.retryUsed();
    }

    /**
     * Renews the retry and fix budgets of every remediation policy the plan has spent on, once for a re-planning that
     * re-entered Phase 5 (PM-WF-17): each counter continues and its effective ceiling is counted from its value now. A
     * policy the same re-planning renewed already keeps that renewal, so a repeated call renews nothing twice.
     *
     * @param status   the plan's status
     * @param replanId the re-planning that re-entered
     * @return the status with every policy counter renewed from its present value
     * @throws IllegalArgumentException if the status is no plan's
     */
    public static WorkflowStatus renewAll(WorkflowStatus status, String replanId) {
        requirePlan(status);
        Objects.requireNonNull(replanId, "replanId");
        var renewed = status;
        for (var entry : status.policyCounters().entrySet()) {
            var renewal = entry.getValue().renewedFrom();
            if (renewal == null || !replanId.equals(renewal.replanId())) {
                renewed = renew(renewed, entry.getKey(), replanId);
            }
        }
        return renewed;
    }

    /**
     * Charges a retry of a remediation policy against the class's retry budget. A retry is no loop-back: it raises the
     * class's {@code retry_used} and leaves {@code loop_back_iteration} as it is.
     *
     * @param status      the status of a plan
     * @param policyClass the remediation policy class, for example {@code review-findings}
     * @param retryBudget the retry budget the plan instance binds for the class
     * @return the granted retry, or the exhaustion
     * @throws IllegalArgumentException if the status is not that of a plan, the class is not a remediation policy
     *                                  class, or the budget is negative
     */
    public static Charge policyRetry(WorkflowStatus status, String policyClass, long retryBudget) {
        requirePlan(status);
        requireBudget(retryBudget);
        var counter = counterOf(status, policyClass);
        if (retrySpent(counter) >= retryBudget) {
            return new Charge.Exhausted(counter.retryUsed(), retryBudget);
        }
        var charged = WorkflowStatus.PolicyCounter.builder().retryUsed(counter.retryUsed() + 1)
                .fixUsed(counter.fixUsed()).renewedFrom(counter.renewedFrom()).lastRetry(counter.lastRetry())
                .rounds(counter.rounds()).build();
        return new Charge.Granted(status.toBuilder()
                .policyCounters(withCounter(status, policyClass, charged))
                .build());
    }

    private static PolicyCounter counterOf(WorkflowStatus status, String policyClass) {
        Objects.requireNonNull(policyClass, "policyClass");
        if (!WorkflowStatus.POLICY_CLASSES.contains(policyClass)) {
            throw new IllegalArgumentException("'%s' is no remediation policy class".formatted(policyClass));
        }
        var counter = status.policyCounters().get(policyClass);
        return counter != null ? counter
                : WorkflowStatus.PolicyCounter.builder().retryUsed(0).fixUsed(0).rounds(List.of()).build();
    }

    private static LinkedHashMap<String, PolicyCounter> withCounter(WorkflowStatus status, String policyClass,
            PolicyCounter counter) {
        var counters = new LinkedHashMap<>(status.policyCounters());
        counters.put(policyClass, counter);
        return counters;
    }

    private static void requirePlan(WorkflowStatus status) {
        Objects.requireNonNull(status, "status");
        if (status.scopeType() != JournalScopeType.PLAN) {
            throw new IllegalArgumentException("loop-backs and remediation budgets are kept for plan scopes only, not "
                    + "for the %s scope".formatted(status.scopeType().wireName()));
        }
    }

    private static void requireBudget(long budget) {
        if (budget < 0) {
            throw new IllegalArgumentException("a budget is at least 0: " + budget);
        }
    }
}
