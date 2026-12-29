/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify.check;

import java.util.HashSet;
import java.util.Set;

import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.ast.WorkflowScope;
import de.planmarshall.workflow.verify.UnitGraph;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.Violation;

/**
 * Rule 3, the plan part: the question state the engine makes for a model job collides with no declared state, the
 * abort terminals are targeted and declared as the specification admits, no transition targets a reserved condition or
 * state identifier, a landing variant and the resident machine unit declare their stop points as their kind asks, and
 * the resident workspace and machine units return from every state. The part of the rule on the configuration is
 * {@code ConfigReachability}.
 *
 * @since 0.1
 */
public final class PlanStructureCheck implements RuleCheck {

    private static final Set<VerificationRule> RULES = Set.of(VerificationRule.STATE_ID_UNIQUE,
            VerificationRule.ABORT_TERMINAL_TARGETING, VerificationRule.TARGET_NOT_RESERVED,
            VerificationRule.INTERFACE_STOP_POINTS_OR_EXITS, VerificationRule.EXIT_PATH);

    @Override
    public int specificationRule() {
        return 3;
    }

    @Override
    public CheckPart part() {
        return CheckPart.PLAN;
    }

    @Override
    public Set<VerificationRule> rules() {
        return RULES;
    }

    @Override
    public void check(CheckContext context, Findings findings) {
        var definition = context.definition();
        checkStateIdUniqueness(definition, findings);
        var targetedAbortTerminals = new HashSet<String>();
        for (var state : definition.states().values()) {
            checkAbortTerminalTargeting(state, findings, targetedAbortTerminals);
            checkReservedTargets(state, findings);
        }
        checkStopPoints(definition, findings);
        checkAbortTerminalOutcome(definition, findings);
        checkExitPaths(definition, context.graph(), findings);
    }

    private static void checkStateIdUniqueness(WorkflowDefinition definition, Findings findings) {
        for (var state : definition.states().values()) {
            if (state.behavior() instanceof StateBehavior.ModelJob modelJob && modelJob.ask()) {
                var askedStateId = state.id() + ".asked";
                if (definition.states().containsKey(askedStateId)) {
                    findings.add(Violation.builder()
                            .rule(VerificationRule.STATE_ID_UNIQUE)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the engine-made question state '%s' of the state '%s' collides with a declared state"
                                    .formatted(askedStateId, state.id()))
                            .build());
                }
            }
        }
    }

    private static void checkAbortTerminalTargeting(StateNode state, Findings findings,
            Set<String> targetedAbortTerminals) {
        for (var transition : UnitGraph.allTransitions(state.behavior())) {
            var target = transition.targetStateId();
            if ("plan.aborted".equals(target)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.ABORT_TERMINAL_TARGETING)
                        .stateId(state.id())
                        .location(transition.location())
                        .message("the abort terminal 'plan.aborted' must not be targeted by any declared transition")
                        .build());
            } else if ("epic.aborted".equals(target)) {
                if (!"epic.next-work".equals(state.id()) || !"abort_landed".equals(transition.outcomeName())) {
                    findings.add(Violation.builder()
                            .rule(VerificationRule.ABORT_TERMINAL_TARGETING)
                            .stateId(state.id())
                            .location(transition.location())
                            .message("the abort terminal 'epic.aborted' may only be targeted by 'abort_landed' of 'epic.next-work'")
                            .build());
                } else if (!targetedAbortTerminals.add(target)) {
                    findings.add(Violation.builder()
                            .rule(VerificationRule.ABORT_TERMINAL_TARGETING)
                            .stateId(state.id())
                            .location(transition.location())
                            .message("the abort terminal 'epic.aborted' must be targeted by at most one declared transition")
                            .build());
                }
            }
        }
    }

    /**
     * Pins the outcome id of every abort terminal to {@code aborted}: the engine's end phase keys on it, so a terminal
     * of class failure with another id would end {@code completed} where it ends {@code aborted}.
     */
    private static void checkAbortTerminalOutcome(WorkflowDefinition definition, Findings findings) {
        for (var state : definition.states().values()) {
            if (!PlanVocabulary.ABORT_TERMINALS.contains(state.id())) {
                continue;
            }
            var outcome = state.terminalOutcome();
            if (outcome == null) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.ABORT_TERMINAL_TARGETING)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the abort terminal '%s' is no terminal state".formatted(state.id()))
                        .build());
            } else if (!PlanVocabulary.ABORTED_OUTCOME.equals(outcome.id())) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.ABORT_TERMINAL_TARGETING)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the abort terminal '%s' declares the outcome '%s', not '%s'"
                                .formatted(state.id(), outcome.id(), PlanVocabulary.ABORTED_OUTCOME))
                        .build());
            }
        }
    }

    private static void checkReservedTargets(StateNode state, Findings findings) {
        for (var transition : UnitGraph.allTransitions(state.behavior())) {
            var target = transition.targetStateId();
            if (PlanVocabulary.isReservedTarget(target)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.TARGET_NOT_RESERVED)
                        .stateId(state.id())
                        .location(transition.location())
                        .message("the transition '%s' targets '%s', which is a reserved condition or state identifier"
                                .formatted(transition.outcomeName(), target))
                        .build());
            }
        }
    }

    /**
     * Interface rule 2 for the units the plan judges itself: a landing variant declares neither an exit nor a
     * terminal, and a resident machine unit declares no terminal at all.
     */
    private static void checkStopPoints(WorkflowDefinition definition, Findings findings) {
        var exits = Units.declaredExits(definition);
        var terminals = definition.states().values().stream().filter(Units::isTerminal).toList();
        if (PlanVocabulary.isLandingVariant(definition)) {
            if (!exits.isEmpty()) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.INTERFACE_STOP_POINTS_OR_EXITS)
                        .stateId(Units.unitStateId(definition))
                        .location(definition.frontmatter().location())
                        .message("the landing variant declares the exits %s; it continues in the phase and declares none"
                                .formatted(exits))
                        .build());
            }
            terminals.forEach(terminal -> findings.add(Violation.builder()
                    .rule(VerificationRule.INTERFACE_STOP_POINTS_OR_EXITS)
                    .stateId(terminal.id())
                    .location(terminal.location())
                    .message("the landing variant declares the terminal '%s'; it continues in the phase and declares none"
                            .formatted(terminal.id()))
                    .build()));
            return;
        }
        if (definition.scope() == WorkflowScope.MACHINE) {
            terminals.forEach(terminal -> findings.add(Violation.builder()
                    .rule(VerificationRule.INTERFACE_STOP_POINTS_OR_EXITS)
                    .stateId(terminal.id())
                    .location(terminal.location())
                    .message("the resident machine unit declares the terminal '%s'; it lives on and rests in '%s'"
                            .formatted(terminal.id(), PlanVocabulary.MACHINE_RESTING_STATE))
                    .build()));
        }
    }

    /**
     * Rule 3 for the resident units: every state of the workspace unit has a path back to where control enters it, and
     * the machine unit returns to its resting state.
     */
    private static void checkExitPaths(WorkflowDefinition definition, UnitGraph graph, Findings findings) {
        if (definition.scope() == WorkflowScope.WORKSPACE) {
            var roots = definition.startingStates();
            var returning = graph.backwardClosure(Set.copyOf(roots));
            definition.states().values().stream()
                    .filter(state -> !Units.isTerminal(state) && !returning.contains(state.id()))
                    .forEach(state -> findings.add(Violation.builder()
                            .rule(VerificationRule.EXIT_PATH)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the state '%s' has no path back to %s".formatted(state.id(), Units.startingPoint(definition)))
                            .build()));
            return;
        }
        if (definition.scope() == WorkflowScope.MACHINE) {
            checkMachineExitPaths(definition, graph, findings);
        }
    }

    /**
     * Rule 3 over a resident machine unit: it declares no terminal and returns from every state to its resting state
     * {@value PlanVocabulary#MACHINE_RESTING_STATE}, which the unit must declare (Workflow DSL, Machine Scope, item 7).
     */
    private static void checkMachineExitPaths(WorkflowDefinition definition, UnitGraph graph,
            Findings findings) {
        if (!definition.states().containsKey(PlanVocabulary.MACHINE_RESTING_STATE)) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.EXIT_PATH)
                    .stateId(Units.unitStateId(definition))
                    .location(definition.location())
                    .message("the resident machine unit declares no resting state '%s'"
                            .formatted(PlanVocabulary.MACHINE_RESTING_STATE))
                    .build());
            return;
        }
        var returning = graph.backwardClosure(Set.of(PlanVocabulary.MACHINE_RESTING_STATE));
        definition.states().values().stream()
                .filter(state -> !Units.isTerminal(state) && !returning.contains(state.id()))
                .forEach(state -> findings.add(Violation.builder()
                        .rule(VerificationRule.EXIT_PATH)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the state '%s' has no path back to the resting state '%s'"
                                .formatted(state.id(), PlanVocabulary.MACHINE_RESTING_STATE))
                        .build()));
    }
}
