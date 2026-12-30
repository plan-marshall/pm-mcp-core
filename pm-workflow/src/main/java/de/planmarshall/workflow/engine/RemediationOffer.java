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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.verify.RemediationAction;

/**
 * The server's computation of the offered remedies and the conservative fallback of a remediation unit (Workflow DSL
 * Specification § Unit Template items 4 to 9; State Catalogue § Deciding the Remedy).
 * <p>
 * {@code decide} offers each bound action whose budget is left ({@code loop_back} only in the worktree), and
 * {@code request_waiver} only while the failing gate is on the closed waivable list and at least one bound action is
 * offered beside it. One offered remedy is taken without a task; several enter {@code choose}; none ends
 * {@code exhausted}, never the operator. The conservative fallback takes the bound {@code retry} once per unit
 * instance while its budget is left and otherwise ends {@code exhausted}; a unit without {@code retry} ends
 * {@code exhausted} directly.
 * <p>
 * Every decision appends a {@link DecisionRecord} through the {@link DecisionLog} port this class declares: the
 * caller wires {@code PLAN-CL-32}'s writer, with no hard edge (edge policy G4); the tests use an EasyMock double.
 *
 * @since 0.1
 */
@UtilityClass
public class RemediationOffer {

    private static final String COUNT_TAG = "counters";

    private static final String BOUND_ACTIONS_TAG = "boundActions";

    /**
     * Where an effective ceiling comes from (Workflow DSL Specification § Call Sites &amp; Default Budgets).
     *
     * @since 0.1
     */
    public enum CeilingSource {
        /** The template's call argument. */
        CALL_ARGUMENT("call_argument"),
        /** A composition rule. */
        COMPOSITION_RULE("composition_rule"),
        /** A {@code raise} waiver id. */
        WAIVER("waiver");

        private final String wireName;

        CeilingSource(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the source */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One action's counter against its effective ceiling and the ceiling's source.
     *
     * @param used    the consumed units
     * @param ceiling the effective ceiling
     * @param source  the source of the ceiling
     * @since 0.1
     */
    public record Counter(long used, long ceiling, CeilingSource source) {

        /**
         * @throws NullPointerException     if the source is {@code null}
         * @throws IllegalArgumentException if a count is negative
         */
        public Counter {
            Objects.requireNonNull(source, "source");
            if (used < 0 || ceiling < 0) {
                throw new IllegalArgumentException("used and ceiling must be at least 0");
            }
        }

        /** @return whether the action has budget left */
        public boolean hasBudgetLeft() {
            return used < ceiling;
        }
    }

    /**
     * What {@code decide} yields.
     *
     * @param offered  the offered remedies, in the closed action order
     * @param single   the one remedy taken without a task, or {@code null} when several were offered or none
     * @since 0.1
     */
    public record Outcome(Set<RemediationAction> offered, @Nullable RemediationAction single) {

        /** @throws NullPointerException if the offered set is {@code null} */
        public Outcome {
            var ordered = new LinkedHashSet<RemediationAction>();
            for (var value : RemediationAction.values()) {
                if (Objects.requireNonNull(offered, "offered").contains(value)) {
                    ordered.add(value);
                }
            }
            offered = Collections.unmodifiableSet(ordered);
        }

        /**
         * @return whether several remedies were offered and a decision task is created
         */
        public boolean createsTask() {
            return offered.size() > 1;
        }

        /**
         * @return whether no remedy is admissible
         */
        public boolean exhausted() {
            return offered.isEmpty();
        }
    }

    /**
     * One decision point's record, appended through the {@link DecisionLog} port.
     *
     * @param point    the decision point, {@code remediation.decide}, {@code remediation.choose} or
     *                 {@code remediation.conservative}
     * @param unitId   the remediation unit
     * @param callSite the calling state
     * @param counters the counters of the bound actions against their effective ceilings
     * @param chosen   the remedy taken or accepted, or {@code null} when several were offered
     * @param reason     the task's reason on the conservative fallback or the retry reason, or {@code null}
     * @param confidence the decision confidence of a choice, 0 to 100, or {@code null} where none applies
     * @param facts      the facts snapshot of a choice, empty when none
     * @param fixBalance what the choice was told about the unit's previous fix, or {@code null} when no fix of the
     *                   class landed before and at every other decision point
     * @since 0.1
     */
    @Builder
    public record DecisionRecord(String point, String unitId, String callSite,
    Map<String, Counter> counters, @Nullable String chosen, @Nullable String reason,
    @Nullable Integer confidence, Map<String, String> facts, @Nullable FixBalanceFacts fixBalance) {

        /** @throws NullPointerException if a required component is {@code null} */
        public DecisionRecord {
            Objects.requireNonNull(point, "point");
            Objects.requireNonNull(unitId, "unitId");
            Objects.requireNonNull(callSite, "callSite");
            counters = Map.copyOf(Objects.requireNonNull(counters, COUNT_TAG));
            facts = Map.copyOf(Objects.requireNonNull(facts, "facts"));
            if (confidence != null && (confidence < 0 || confidence > 100)) {
                throw new IllegalArgumentException("confidence must be 0 to 100: " + confidence);
            }
        }
    }

    /**
     * The port through which the remediation decision records are appended.
     *
     * @since 0.1
     */
    public interface DecisionLog {

        /**
         * Appends one decision record.
         *
         * @param decisionRecord the decision record
         */
        void append(DecisionRecord decisionRecord);
    }

    /**
     * The request of one {@code decide}: the bound actions, their counters and the gate's waiver state.
     *
     * @param boundActions            the actions the call binds
     * @param counters                the counters of the actions
     * @param inWorktree              whether a {@code loop_back} is admissible
     * @param gateWaivable            whether the failing gate is on the closed waivable list
     * @param waiverPendingOrDeclined whether a waiver request of the unit instance is pending or was declined
     * @since 0.1
     */
    @Builder
    public record DecisionRequest(Set<RemediationAction> boundActions, Map<RemediationAction, Counter> counters,
    boolean inWorktree, boolean gateWaivable, boolean waiverPendingOrDeclined) {

        /** @throws NullPointerException if a collection is {@code null} */
        public DecisionRequest {
            boundActions = Set.copyOf(Objects.requireNonNull(boundActions, BOUND_ACTIONS_TAG));
            counters = Map.copyOf(Objects.requireNonNull(counters, COUNT_TAG));
        }
    }

    /**
     * What the budget check before every {@code decide} settles.
     *
     * @since 0.1
     */
    public enum BudgetCheck {
        /** At least one bound action is admissible: the unit decides. */
        BUDGET_LEFT("budget_left"),
        /** No bound action is admissible: the unit ends, and it never waits for a waiver nobody requested. */
        EXHAUSTED("exhausted");

        private final String wireName;

        BudgetCheck(String wireName) {
            this.wireName = wireName;
        }

        /** @return the outcome of {@code remediation.check-budgets} */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The conservative fallback's outcome.
     *
     * @since 0.1
     */
    public enum Conservative {
        /** Retry once while the bound retry budget is left. */
        RETRY,
        /** End exhausted. */
        EXHAUSTED
    }

    /**
     * Decides {@code remediation.check-budgets}: whether {@code decide} would have a remedy to offer. A waivable gate
     * changes nothing here, because {@code request_waiver} is never the only remedy.
     *
     * @param boundActions the actions the call binds
     * @param counters     the counters of the actions
     * @param inWorktree   whether a {@code loop_back} is admissible
     * @return {@link BudgetCheck#BUDGET_LEFT} when at least one bound action is admissible, else
     *         {@link BudgetCheck#EXHAUSTED}
     * @throws NullPointerException if a collection is {@code null}
     */
    public static BudgetCheck checkBudgets(Set<RemediationAction> boundActions,
            Map<RemediationAction, Counter> counters, boolean inWorktree) {
        return offer(boundActions, counters, inWorktree, false, false).exhausted() ? BudgetCheck.EXHAUSTED
                : BudgetCheck.BUDGET_LEFT;
    }

    /**
     * Computes the offered remedies from the call's bindings and the budgets left.
     *
     * @param boundActions           the actions the call binds
     * @param counters               the counters of the actions
     * @param inWorktree             whether a {@code loop_back} is admissible (it runs only in the worktree)
     * @param gateWaivable           whether the failing gate is on the closed waivable list
     * @param waiverPendingOrDeclined whether a waiver request of the unit instance is pending or was declined
     * @return the offered remedies and the single remedy taken without a task, when one is offered
     * @throws NullPointerException if a collection is {@code null}
     */
    public static Outcome offer(Set<RemediationAction> boundActions, Map<RemediationAction, Counter> counters,
            boolean inWorktree, boolean gateWaivable, boolean waiverPendingOrDeclined) {
        Objects.requireNonNull(boundActions, BOUND_ACTIONS_TAG);
        Objects.requireNonNull(counters, COUNT_TAG);
        var offered = new LinkedHashSet<RemediationAction>();
        for (var action : RemediationAction.values()) {
            if (isOfferable(action, boundActions, counters, inWorktree)) {
                offered.add(action);
            }
        }
        if (gateWaivable && !waiverPendingOrDeclined && !offered.isEmpty()) {
            offered.add(RemediationAction.REQUEST_WAIVER);
        }
        var single = offered.size() == 1 ? offered.iterator().next() : null;
        return new Outcome(offered, single);
    }

    private static boolean isOfferable(RemediationAction action, Set<RemediationAction> boundActions,
            Map<RemediationAction, Counter> counters, boolean inWorktree) {
        if (!boundActions.contains(action) || action == RemediationAction.REQUEST_WAIVER) {
            return false;
        }
        if (action == RemediationAction.LOOP_BACK && !inWorktree) {
            return false;
        }
        var counter = counters.get(action);
        return counter != null && counter.hasBudgetLeft();
    }

    /**
     * Runs {@code decide}: computes the offered remedies, takes one without a task or opens the decision task, and
     * appends the {@code remediation.decide} record.
     *
     * @param unitId  the remediation unit
     * @param callSite the calling state
     * @param request the decision request
     * @param log     the decision-log port
     * @return the outcome of {@code decide}
     */
    public static Outcome decide(String unitId, String callSite, DecisionRequest request, DecisionLog log) {
        Objects.requireNonNull(request, "request");
        var outcome = offer(request.boundActions(), request.counters(), request.inWorktree(), request.gateWaivable(),
                request.waiverPendingOrDeclined());
        var recordedCounters = new LinkedHashMap<String, Counter>();
        for (var entry : request.counters().entrySet()) {
            recordedCounters.put(entry.getKey().wireName(), entry.getValue());
        }
        log.append(DecisionRecord.builder()
                .point("remediation.decide")
                .unitId(unitId)
                .callSite(callSite)
                .counters(recordedCounters)
                .chosen(outcome.single() == null ? null : outcome.single().wireName())
                .reason(outcome.single() == null && !outcome.exhausted() ? "several_offered" : null)
                .confidence(null)
                .facts(Map.of())
                .build());
        return outcome;
    }

    /**
     * What an accepted model choice rested on.
     *
     * @param confidence the decision confidence, 0 to 100
     * @param facts      the facts snapshot of the decision task
     * @param fixBalance what the task was told about the unit's previous fix ({@link FixBalanceFacts#of}), or
     *                   {@code null} when no fix of the class landed before
     * @since 0.1
     */
    public record ChoiceBasis(int confidence, Map<String, String> facts, @Nullable FixBalanceFacts fixBalance) {

        /** @throws NullPointerException if the facts are {@code null} */
        public ChoiceBasis {
            facts = Map.copyOf(Objects.requireNonNull(facts, "facts"));
        }
    }

    /**
     * Appends the {@code remediation.choose} record of an accepted model choice.
     *
     * @param unitId   the remediation unit
     * @param callSite the calling state
     * @param action   the accepted action
     * @param detail   the accepted detail (reason, summary or rationale), or {@code null}
     * @param basis    the confidence and the facts the choice rested on
     * @param log      the decision-log port
     * @throws NullPointerException     if a required argument is {@code null}
     * @throws IllegalArgumentException if the confidence lies outside 0 to 100
     */
    public static void appendChoose(String unitId, String callSite, RemediationAction action,
            @Nullable String detail, ChoiceBasis basis, DecisionLog log) {
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(basis, "basis");
        Objects.requireNonNull(log, "log");
        log.append(DecisionRecord.builder()
                .point("remediation.choose")
                .unitId(unitId)
                .callSite(callSite)
                .counters(Map.of())
                .chosen(action.wireName())
                .reason(detail)
                .confidence(basis.confidence())
                .facts(basis.facts())
                .fixBalance(basis.fixBalance())
                .build());
    }

    /**
     * Runs the conservative fallback of a lost or infeasible decision or fix task: the bound {@code retry} once per
     * unit instance while its budget is left, otherwise {@code exhausted}; never the operator. Appends the
     * {@code remediation.conservative} record with the task's reason.
     *
     * @param unitId          the remediation unit
     * @param callSite        the calling state
     * @param boundActions    the actions the call binds
     * @param retryCounter    the retry counter, or {@code null} when {@code retry} is not bound
     * @param retryAlreadyTaken whether the unit instance already took the conservative retry
     * @param taskReason      the task's reason, for example {@code role_unqualified}
     * @param log             the decision-log port
     * @return the conservative outcome
     */
    public static Conservative conservative(String unitId, String callSite, Set<RemediationAction> boundActions,
            @Nullable Counter retryCounter, boolean retryAlreadyTaken, @Nullable String taskReason, DecisionLog log) {
        Objects.requireNonNull(boundActions, BOUND_ACTIONS_TAG);
        var takeRetry = !retryAlreadyTaken && boundActions.contains(RemediationAction.RETRY)
                && retryCounter != null && retryCounter.hasBudgetLeft();
        var counters = new LinkedHashMap<String, Counter>();
        if (retryCounter != null) {
            counters.put(RemediationAction.RETRY.wireName(), retryCounter);
        }
        log.append(DecisionRecord.builder()
                .point("remediation.conservative")
                .unitId(unitId)
                .callSite(callSite)
                .counters(counters)
                .chosen(takeRetry ? RemediationAction.RETRY.wireName() : "exhausted")
                .reason(taskReason)
                .confidence(null)
                .facts(Map.of())
                .build());
        return takeRetry ? Conservative.RETRY : Conservative.EXHAUSTED;
    }
}
