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

import static de.planmarshall.workflow.engine.EngineFixtures.EXECUTE;
import static de.planmarshall.workflow.engine.EngineFixtures.planStatus;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.engine.LoopBackBudget.Charge;
import de.planmarshall.workflow.engine.RemediationCallSites.CallSite;
import de.planmarshall.workflow.engine.RemediationCallSites.EffectiveCeiling;
import de.planmarshall.workflow.engine.RemediationCallSites.RaiseWaiver;
import de.planmarshall.workflow.engine.RemediationOffer.BudgetCheck;
import de.planmarshall.workflow.engine.RemediationOffer.CeilingSource;
import de.planmarshall.workflow.engine.RemediationOffer.Counter;
import de.planmarshall.workflow.plan.CompositionRule;
import de.planmarshall.workflow.plan.CompositionRules;

/**
 * The call sites, their default budgets, the effective ceiling with its source, the wait-region order and the
 * exhausted exit (Workflow DSL Specification § Call Sites &amp; Default Budgets). The state ids, budget numbers and the
 * shipped {@code land-lane} rule are contract values.
 */
@EnableGeneratorController
@DisplayName("RemediationCallSites")
class RemediationCallSitesTest {

    @Test
    @DisplayName("each call state carries its default retry and fix budget and the call-argument ceiling source")
    void eachCallStateHasItsDefaultBudget() {
        var expected = Map.ofEntries(
                Map.entry("refine.remediate-qgate", List.of(0, 3)),
                Map.entry("outline.remediate-qgate", List.of(0, 3)),
                Map.entry("plan.remediate-qgate", List.of(0, 3)),
                Map.entry("execute.remediate-build", List.of(1, 3)),
                Map.entry("land.remediate-build", List.of(1, 3)),
                Map.entry("finalize.remediate-build", List.of(1, 3)),
                Map.entry("finalize.remediate-ci", List.of(2, 3)),
                Map.entry("finalize.remediate-barrier-ci", List.of(2, 3)),
                Map.entry("finalize.remediate-analysis", List.of(1, 3)),
                Map.entry("finalize.remediate-review", List.of(1, 3)),
                Map.entry("finalize.remediate-barrier", List.of(1, 3)),
                Map.entry("finalize.remediate-self-review", List.of(0, 3)),
                Map.entry("finalize.remediate-security-audit", List.of(0, 3)),
                Map.entry("finalize.remediate-sync-conflict", List.of(0, 2)),
                Map.entry("finalize.remediate-merge-conflict", List.of(0, 2)),
                Map.entry("replan.resolve-conflict", List.of(0, 2)));
        var expectedExits = Map.ofEntries(
                Map.entry("refine.remediate-qgate", "plan.return"),
                Map.entry("outline.remediate-qgate", "plan.return"),
                Map.entry("plan.remediate-qgate", "plan.return"),
                Map.entry("execute.remediate-build", "execute.replan"),
                Map.entry("land.remediate-build", "land.handed-back"),
                Map.entry("finalize.remediate-build", "finalize.replan"),
                Map.entry("finalize.remediate-ci", "finalize.replan"),
                Map.entry("finalize.remediate-barrier-ci", "finalize.replan"),
                Map.entry("finalize.remediate-analysis", "finalize.replan"),
                Map.entry("finalize.remediate-review", "finalize.replan"),
                Map.entry("finalize.remediate-barrier", "finalize.replan"),
                Map.entry("finalize.remediate-self-review", "finalize.replan"),
                Map.entry("finalize.remediate-security-audit", "finalize.replan"),
                Map.entry("finalize.remediate-sync-conflict", "finalize.replan"),
                Map.entry("finalize.remediate-merge-conflict", "finalize.replan"),
                Map.entry("replan.resolve-conflict", "replan.hand-back"));

        assertAll("the call-state table",
                () -> assertEquals(expected.keySet(), RemediationCallSites.callSites().stream()
                                .map(RemediationCallSites.CallSite::callSite).collect(Collectors.toSet()),
                        "every call state of the table is declared"),
                () -> RemediationCallSites.callSites().forEach(site -> {
                    assertEquals(expected.get(site.callSite()).get(0), site.defaultRetryBudget(),
                            "the default retry budget of " + site.callSite());
                    assertEquals(expected.get(site.callSite()).get(1), site.defaultFixBudget(),
                            "the default fix budget of " + site.callSite());
                    var retry = RemediationCallSites.effectiveRetryCeiling(site.defaultRetryBudget(), null, null);
                    var fix = RemediationCallSites.effectiveFixCeiling(site.defaultFixBudget(), null, null);
                    assertAll("the ceiling sources of " + site.callSite(),
                            () -> assertEquals(CeilingSource.CALL_ARGUMENT, retry.source(),
                                    "the retry ceiling comes from the call argument"),
                            () -> assertEquals(site.defaultRetryBudget(), retry.value(),
                                    "the retry ceiling keeps the call argument"),
                            () -> assertEquals(CeilingSource.CALL_ARGUMENT, fix.source(),
                                    "the fix ceiling comes from the call argument"),
                            () -> assertEquals(expectedExits.get(site.callSite()), site.exhaustedExit().state(),
                                    "the exhausted exit of " + site.callSite() + " follows the table"));
                }));
    }

    @Test
    @DisplayName("the qgate and merge-conflict call states bind only fix")
    void qgateAndMergeBindOnlyFix() {
        var sites = List.of("refine.remediate-qgate", "outline.remediate-qgate", "plan.remediate-qgate",
                "finalize.remediate-sync-conflict", "finalize.remediate-merge-conflict", "replan.resolve-conflict");

        assertAll("the shipped action bindings",
                () -> sites.forEach(callSite -> assertEquals(Set.of(RemediationAction.FIX),
                        RemediationCallSites.callSite(callSite).orElseThrow().actions(),
                        "the call state " + callSite + " binds only fix")));
    }

    @Test
    @DisplayName("a ceiling above the hard limit is capped and each source is kept")
    void ceilingAboveHardLimitCapped() {
        var templateAbove = RemediationCallSites.effectiveRetryCeiling(7, null, null);
        var waiverAbove = RemediationCallSites.effectiveFixCeiling(3, null, new RaiseWaiver("W-1", 9));
        var ruleZero = RemediationCallSites.effectiveFixCeiling(3, 0, null);

        assertAll("the effective ceilings",
                () -> assertEquals(new EffectiveCeiling(5, CeilingSource.CALL_ARGUMENT, null), templateAbove,
                        "a template argument above 5 is capped"),
                () -> assertEquals(new EffectiveCeiling(5, CeilingSource.WAIVER, "W-1"), waiverAbove,
                        "a raise waiver above 5 is capped and names the waiver"),
                () -> assertEquals(new EffectiveCeiling(0, CeilingSource.COMPOSITION_RULE, null), ruleZero,
                        "a composition rule binding zero is the ceiling"));
    }

    @Test
    @DisplayName("a spent budget leaves no offered remedy and ends exhausted")
    void spentBudget() {
        var plan = planStatus(EXECUTE, "execute.replan");
        var site = RemediationCallSites.callSite("finalize.remediate-ci").orElseThrow();
        var policyClass = "ci-failure";
        var first = assertInstanceOf(Charge.Granted.class,
                LoopBackBudget.policyRetry(plan, policyClass, site.defaultRetryBudget()), "the first retry is granted")
                .status();
        var second = assertInstanceOf(Charge.Granted.class,
                LoopBackBudget.policyRetry(first, policyClass, site.defaultRetryBudget()),
                "the second retry is granted").status();
        var third = LoopBackBudget.policyRetry(second, policyClass, site.defaultRetryBudget());
        var counter = new Counter(site.defaultRetryBudget(), site.defaultRetryBudget(), CeilingSource.CALL_ARGUMENT);

        var outcome = RemediationOffer.offer(Set.of(RemediationAction.RETRY), Map.of(RemediationAction.RETRY, counter),
                true, false, false);

        assertAll("the spent budget",
                () -> assertEquals(2, second.policyCounters().get(policyClass).retryUsed(),
                        "the default retry budget is two charges"),
                () -> assertInstanceOf(Charge.Exhausted.class, third, "the third retry is exhausted"),
                () -> assertTrue(outcome.exhausted(), "no remedy remains after the budget is spent"),
                () -> assertFalse(second.policyCounters().isEmpty(), "the counter is persisted in the status"));
    }

    /** The six remediation units of Workflow DSL § Remediation Units; the names are the contract. */
    private static final Set<String> UNITS = Set.of("remediation.ci-failure", "remediation.review-findings",
            "remediation.analysis", "remediation.build-failure", "remediation.merge-conflict",
            "remediation.qgate-findings");

    @Test
    @DisplayName("the call sites of the budget check cover every remediation unit")
    void callSitesCoverEveryUnit() {
        assertEquals(UNITS, RemediationCallSites.callSites().stream().map(CallSite::unit).collect(Collectors.toSet()),
                "every remediation unit has a call site");
    }

    static Stream<CallSite> callSites() {
        return RemediationCallSites.callSites().stream();
    }

    private static Map<RemediationAction, Counter> counters(CallSite site, int spentBelow) {
        return site.actions().stream().collect(Collectors.toMap(Function.identity(), action -> {
            var ceiling = action == RemediationAction.RETRY ? site.defaultRetryBudget() : site.defaultFixBudget();
            return new Counter(ceiling - spentBelow, ceiling, CeilingSource.CALL_ARGUMENT);
        }));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("callSites")
    @DisplayName("check-budgets with no admissible action settles exhausted, with budget left it does not")
    void checkBudgetsSettlesExhausted(CallSite site) {
        assertAll(site.callSite(),
                () -> assertEquals(BudgetCheck.EXHAUSTED,
                        RemediationOffer.checkBudgets(site.actions(), counters(site, 0), true),
                        "every budget spent settles exhausted"),
                () -> assertEquals(BudgetCheck.EXHAUSTED, RemediationOffer.checkBudgets(Set.of(), Map.of(), true),
                        "no bound action settles exhausted"),
                () -> assertTrue(RemediationOffer.offer(site.actions(), counters(site, 0), true, true, false)
                        .exhausted(), "a waivable gate opens no waiver by itself"),
                () -> assertEquals(BudgetCheck.BUDGET_LEFT,
                        RemediationOffer.checkBudgets(site.actions(), counters(site, 1), true),
                        "one unit left settles budget_left"),
                () -> assertEquals(site.actions().equals(Set.of(RemediationAction.LOOP_BACK)) ? BudgetCheck.EXHAUSTED
                                : BudgetCheck.BUDGET_LEFT,
                        RemediationOffer.checkBudgets(site.actions(), counters(site, 1), false),
                        "loop_back alone needs the worktree"),
                () -> assertEquals("exhausted", BudgetCheck.EXHAUSTED.wireName(), "the outcome is on the wire"),
                () -> assertEquals("budget_left", BudgetCheck.BUDGET_LEFT.wireName(), "the control is on the wire"));
    }

    @Test
    @DisplayName("two failing classes in the wait region are taken one at a time in the fixed order")
    void waitRegionOrder() {
        assertEquals(List.of("ci-failure", "analysis", "review-findings"), RemediationCallSites.waitRegionOrder(),
                "the wait region order is CI, analysis, review findings");

        var both = RemediationCallSites.nextWaitRegionClass(Set.of("review-findings", "analysis"));
        var second = RemediationCallSites.nextWaitRegionClass(Set.of("review-findings"));
        var ciFirst = RemediationCallSites.nextWaitRegionClass(Set.of("review-findings", "ci-failure"));

        assertAll("the one-at-a-time order",
                () -> assertEquals(Optional.of("analysis"), both, "analysis precedes review findings"),
                () -> assertEquals(Optional.of("review-findings"), second, "review findings is taken after analysis"),
                () -> assertEquals(Optional.of("ci-failure"), ciFirst, "CI precedes review findings"),
                () -> assertEquals(Optional.empty(), RemediationCallSites.nextWaitRegionClass(Set.of()),
                        "no failing class has no next class"));
    }

    @Test
    @DisplayName("a land plan's exhaustion follows the shipped land-lane rule and hands the plan back")
    void landPlanExhaustion() {
        var loading = CompositionRules.shipped();
        var rules = assertInstanceOf(CompositionRules.Loaded.class, loading, "the shipped rule file loads").rules();
        var landLane = rules.rules().stream().filter(rule -> "land-lane".equals(rule.id())).findFirst().orElseThrow();
        var actions = landLane.bindings().stream().filter(binding -> "actions".equals(binding.argument())).findFirst()
                .map(CompositionRule.Binding::value).map(List::of).orElseGet(List::of);
        var fixBudget = landLane.bindings().stream().filter(binding -> "fix_budget".equals(binding.argument()))
                .findFirst().map(CompositionRule.Binding::value).map(List::of).orElseGet(List::of);
        var site = RemediationCallSites.callSite("land.remediate-build").orElseThrow();
        var fixCeiling = RemediationCallSites.effectiveFixCeiling(site.defaultFixBudget(), 0, null);
        var retryCounter = new Counter(1, site.defaultRetryBudget(), CeilingSource.CALL_ARGUMENT);
        var outcome = RemediationOffer.offer(Set.of(RemediationAction.RETRY), Map.of(RemediationAction.RETRY,
                retryCounter), true, false, false);

        assertAll("the land-lane rule over the call site",
                () -> assertEquals(List.of(new CallValue.EnumList(List.of("retry"))), actions,
                        "the shipped land rule binds actions=[retry]"),
                () -> assertEquals(List.of(new CallValue.IntValue(0)), fixBudget,
                        "the shipped land rule binds fix_budget=0"),
                () -> assertEquals(new EffectiveCeiling(0, CeilingSource.COMPOSITION_RULE, null), fixCeiling,
                        "the fix ceiling is the rule's zero"),
                () -> assertTrue(outcome.exhausted(), "a spent land retry budget exhausts the unit"),
                () -> assertEquals("land.handed-back", site.exhaustedExit().state(),
                        "the land plan's exhaustion hands the plan back"));
    }
}
