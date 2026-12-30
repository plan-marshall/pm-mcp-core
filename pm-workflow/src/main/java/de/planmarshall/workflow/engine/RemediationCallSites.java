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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.engine.RemediationOffer.CeilingSource;
import de.planmarshall.workflow.verify.RemediationAction;

/**
 * The call sites of the remediation policy units, their default budgets, the effective ceiling with its source, the
 * one-at-a-time order of the finalize wait region and the exhausted unit's exit (Workflow DSL Specification § Call
 * Sites &amp; Default Budgets; Timeouts &amp; Budgets Specification § Remediation Budgets).
 * <p>
 * The effective ceiling is the value of the template's call argument, a composition rule or a {@code raise} waiver id,
 * capped by the compiled hard limits of the retry and fix budget ({@value #HARD_LIMIT}). The one-at-a-time order of the
 * wait region is CI, analysis, then review findings. A {@code land} plan's composition rule binds
 * {@code actions=[retry]} and {@code fix_budget=0}; that rule is shipped in {@code composition-rules.json}
 * ({@code land-lane}) and is not built here, but the call sites and the exhaustion exit it reaches are described here.
 *
 * @since 0.1
 */
@UtilityClass
public class RemediationCallSites {

    /** The compiled hard limit of the retry and fix budget (`INV-REM-5`). */
    public static final int HARD_LIMIT = 5;

    /** The compiled hard limit of the retry budget. */
    public static final int RETRY_HARD_LIMIT = HARD_LIMIT;

    /** The compiled hard limit of the fix budget. */
    public static final int FIX_HARD_LIMIT = HARD_LIMIT;

    /** The fixed one-at-a-time order of the finalize wait region. */
    public static final List<String> WAIT_REGION_ORDER = List.of("ci-failure", "analysis", "review-findings");

    /**
     * Where an exhausted remediation unit leaves its call state.
     *
     * @param state   the fallback state id
     * @param trigger the re-planning trigger, or {@code null} when the exit carries none
     * @since 0.1
     */
    public record ExhaustedExit(String state, @Nullable String trigger) {

        /** @throws NullPointerException if the state is {@code null} */
        public ExhaustedExit {
            Objects.requireNonNull(state, "state");
        }
    }

    /** Phases 1-4 return to the plan unit. */
    public static final ExhaustedExit PLAN_RETURN = new ExhaustedExit("plan.return", null);

    /** Phase 5 outside the land lane takes the execute re-planning state. */
    public static final ExhaustedExit EXECUTE_REPLAN = new ExhaustedExit("execute.replan", "ceiling");

    /** Phase 6 before the merge takes the finalize re-planning state. */
    public static final ExhaustedExit FINALIZE_REPLAN = new ExhaustedExit("finalize.replan", "ceiling");

    /** The land lane hands the plan back. */
    public static final ExhaustedExit LAND_HANDED_BACK = new ExhaustedExit("land.handed-back", null);

    /** The re-planning unit's conflict call state hands back. */
    public static final ExhaustedExit REPLAN_HAND_BACK = new ExhaustedExit("replan.hand-back", null);

    private static final String UNIT_QGATE = "remediation.qgate-findings";
    private static final String UNIT_BUILD = "remediation.build-failure";
    private static final String UNIT_REVIEW = "remediation.review-findings";
    private static final String UNIT_MERGE = "remediation.merge-conflict";

    /**
     * One call state of a remediation unit and its default budget.
     *
     * @param callSite           the call state id
     * @param unit               the remediation unit called
     * @param defaultRetryBudget the default retry budget the call state binds
     * @param defaultFixBudget   the default fix budget the call state binds
     * @param actions            the actions the call state binds
     * @param exhaustedExit      where an exhausted unit leaves the call state
     * @since 0.1
     */
    @Builder
    public record CallSite(String callSite, String unit, int defaultRetryBudget, int defaultFixBudget,
    Set<RemediationAction> actions, ExhaustedExit exhaustedExit) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if a budget is negative or the action set contains a non-bindable action
         */
        public CallSite {
            Objects.requireNonNull(callSite, "callSite");
            Objects.requireNonNull(unit, "unit");
            actions = Set.copyOf(Objects.requireNonNull(actions, "actions"));
            Objects.requireNonNull(exhaustedExit, "exhaustedExit");
            if (defaultRetryBudget < 0 || defaultFixBudget < 0) {
                throw new IllegalArgumentException("a default budget must be at least 0");
            }
            if (!RemediationAction.BINDABLE.containsAll(actions.stream().map(RemediationAction::wireName).toList())) {
                throw new IllegalArgumentException("a call binds only the bindable actions");
            }
        }
    }

    /**
     * A {@code raise} waiver of a remediation budget parameter.
     *
     * @param waiverId the waiver id
     * @param ceiling  the new absolute ceiling
     * @since 0.1
     */
    public record RaiseWaiver(String waiverId, int ceiling) {

        /**
         * @throws NullPointerException     if the waiver id is {@code null}
         * @throws IllegalArgumentException if the waiver id is blank or the ceiling is negative
         */
        public RaiseWaiver {
            Objects.requireNonNull(waiverId, "waiverId");
            if (waiverId.isBlank() || ceiling < 0) {
                throw new IllegalArgumentException("waiverId must not be blank and ceiling at least 0");
            }
        }
    }

    /**
     * The effective ceiling of one budget and the source it came from.
     *
     * @param value    the effective ceiling, capped at the compiled hard limit
     * @param source   the source of the ceiling
     * @param waiverId the {@code raise} waiver id when the source is {@link CeilingSource#WAIVER}, else {@code null}
     * @since 0.1
     */
    public record EffectiveCeiling(int value, CeilingSource source, @Nullable String waiverId) {

        /** @throws NullPointerException if the source is {@code null} */
        public EffectiveCeiling {
            Objects.requireNonNull(source, "source");
        }
    }

    private static final List<CallSite> SITES = List.of(
            site("refine.remediate-qgate", UNIT_QGATE, 0, 3, Set.of(RemediationAction.FIX), PLAN_RETURN),
            site("outline.remediate-qgate", UNIT_QGATE, 0, 3, Set.of(RemediationAction.FIX), PLAN_RETURN),
            site("plan.remediate-qgate", UNIT_QGATE, 0, 3, Set.of(RemediationAction.FIX), PLAN_RETURN),
            site("execute.remediate-build", UNIT_BUILD, 1, 3,
                    Set.of(RemediationAction.RETRY, RemediationAction.FIX), EXECUTE_REPLAN),
            site("land.remediate-build", UNIT_BUILD, 1, 3,
                    Set.of(RemediationAction.RETRY, RemediationAction.FIX), LAND_HANDED_BACK),
            site("finalize.remediate-build", UNIT_BUILD, 1, 3,
                    Set.of(RemediationAction.RETRY, RemediationAction.FIX), FINALIZE_REPLAN),
            site("finalize.remediate-ci", "remediation.ci-failure", 2, 3,
                    Set.of(RemediationAction.RETRY, RemediationAction.FIX, RemediationAction.LOOP_BACK),
                    FINALIZE_REPLAN),
            site("finalize.remediate-barrier-ci", "remediation.ci-failure", 2, 3,
                    Set.of(RemediationAction.RETRY, RemediationAction.FIX), FINALIZE_REPLAN),
            site("finalize.remediate-analysis", "remediation.analysis", 1, 3,
                    Set.of(RemediationAction.RETRY, RemediationAction.FIX), FINALIZE_REPLAN),
            site("finalize.remediate-review", UNIT_REVIEW, 1, 3,
                    Set.of(RemediationAction.RETRY, RemediationAction.FIX, RemediationAction.LOOP_BACK),
                    FINALIZE_REPLAN),
            site("finalize.remediate-barrier", UNIT_REVIEW, 1, 3,
                    Set.of(RemediationAction.RETRY, RemediationAction.FIX, RemediationAction.LOOP_BACK),
                    FINALIZE_REPLAN),
            site("finalize.remediate-self-review", UNIT_REVIEW, 0, 3, Set.of(RemediationAction.LOOP_BACK),
                    FINALIZE_REPLAN),
            site("finalize.remediate-security-audit", UNIT_REVIEW, 0, 3, Set.of(RemediationAction.LOOP_BACK),
                    FINALIZE_REPLAN),
            site("finalize.remediate-sync-conflict", UNIT_MERGE, 0, 2, Set.of(RemediationAction.FIX),
                    FINALIZE_REPLAN),
            site("finalize.remediate-merge-conflict", UNIT_MERGE, 0, 2, Set.of(RemediationAction.FIX),
                    FINALIZE_REPLAN),
            site("replan.resolve-conflict", UNIT_MERGE, 0, 2, Set.of(RemediationAction.FIX), REPLAN_HAND_BACK));

    private static final Map<String, CallSite> BY_ID = byId();

    private static Map<String, CallSite> byId() {
        var map = new LinkedHashMap<String, CallSite>();
        SITES.forEach(site -> {
            if (RemediationAction.admittedBy(site.unit())
                    .filter(admitted -> admitted.containsAll(site.actions())).isEmpty()) {
                throw new IllegalStateException("the call site '%s' binds actions its class '%s' does not admit"
                        .formatted(site.callSite(), site.unit()));
            }
            map.put(site.callSite(), site);
        });
        return Map.copyOf(map);
    }

    private static CallSite site(String callSite, String unit, int retryBudget, int fixBudget,
            Set<RemediationAction> actions, ExhaustedExit exit) {
        return CallSite.builder().callSite(callSite).unit(unit).defaultRetryBudget(retryBudget)
                .defaultFixBudget(fixBudget).actions(actions).exhaustedExit(exit).build();
    }

    /**
     * @return every call state of the specification's Call Sites &amp; Default Budgets table, in table order
     */
    public static List<CallSite> callSites() {
        return SITES;
    }

    /**
     * @param callSite the call state id
     * @return the call state's defaults, or empty when no call state has that id
     */
    public static Optional<CallSite> callSite(String callSite) {
        return Optional.ofNullable(BY_ID.get(callSite));
    }

    /**
     * Resolves the effective ceiling of a budget from the template's call argument, a composition rule binding or a
     * {@code raise} waiver, capped by the compiled hard limit.
     *
     * @param templateArgument     the template's call argument
     * @param compositionRuleValue the composition rule's binding of the argument, or {@code null} when no rule binds it
     * @param waiver               the {@code raise} waiver of the argument, or {@code null} when none is set
     * @param hardLimit            the compiled hard limit of the budget
     * @return the effective ceiling with its source
     * @throws IllegalArgumentException if a value is negative
     */
    public static EffectiveCeiling effectiveCeiling(int templateArgument, @Nullable Integer compositionRuleValue,
            @Nullable RaiseWaiver waiver, int hardLimit) {
        if (hardLimit < 0 || templateArgument < 0 || compositionRuleValue != null && compositionRuleValue < 0) {
            throw new IllegalArgumentException("a budget must be at least 0");
        }
        if (waiver != null) {
            return new EffectiveCeiling(Math.min(waiver.ceiling(), hardLimit), CeilingSource.WAIVER,
                    waiver.waiverId());
        }
        if (compositionRuleValue != null) {
            return new EffectiveCeiling(Math.min(compositionRuleValue, hardLimit), CeilingSource.COMPOSITION_RULE,
                    null);
        }
        return new EffectiveCeiling(Math.min(templateArgument, hardLimit), CeilingSource.CALL_ARGUMENT, null);
    }

    /**
     * Resolves the effective ceiling of the retry budget, capped by {@value #RETRY_HARD_LIMIT}.
     *
     * @param templateArgument     the template's call argument
     * @param compositionRuleValue the composition rule's binding, or {@code null}
     * @param waiver               the {@code raise} waiver, or {@code null}
     * @return the effective retry ceiling with its source
     */
    public static EffectiveCeiling effectiveRetryCeiling(int templateArgument,
            @Nullable Integer compositionRuleValue, @Nullable RaiseWaiver waiver) {
        return effectiveCeiling(templateArgument, compositionRuleValue, waiver, RETRY_HARD_LIMIT);
    }

    /**
     * Resolves the effective ceiling of the fix budget, capped by {@value #FIX_HARD_LIMIT}.
     *
     * @param templateArgument     the template's call argument
     * @param compositionRuleValue the composition rule's binding, or {@code null}
     * @param waiver               the {@code raise} waiver, or {@code null}
     * @return the effective fix ceiling with its source
     */
    public static EffectiveCeiling effectiveFixCeiling(int templateArgument,
            @Nullable Integer compositionRuleValue, @Nullable RaiseWaiver waiver) {
        return effectiveCeiling(templateArgument, compositionRuleValue, waiver, FIX_HARD_LIMIT);
    }

    /**
     * @return the fixed one-at-a-time order of the wait region: CI, analysis, review findings
     */
    public static List<String> waitRegionOrder() {
        return WAIT_REGION_ORDER;
    }

    /**
     * @param failingClasses the remediation classes currently failing in the wait region
     * @return the class to take first in the fixed order, or empty when none fails
     * @throws NullPointerException if the set is {@code null}
     */
    public static Optional<String> nextWaitRegionClass(Set<String> failingClasses) {
        Objects.requireNonNull(failingClasses, "failingClasses");
        return WAIT_REGION_ORDER.stream().filter(failingClasses::contains).findFirst();
    }
}
