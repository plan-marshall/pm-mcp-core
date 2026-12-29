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
import java.util.LinkedHashSet;
import java.util.Set;

import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.ast.WorkflowScope;
import de.planmarshall.workflow.verify.UnitGraph;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.Violation;

/**
 * Rule 3, the general part: the start state, the entry bindings and every transition target exist, the links of a state
 * have distinct identifiers, the unit binds its entries and reports its exits, every state is reachable, every exit is
 * reached from an entry, and every state has a path to a terminal state.
 *
 * @since 0.1
 */
public final class StructureCheck implements RuleCheck {

    private static final Set<VerificationRule> RULES = Set.of(VerificationRule.STATE_EXISTS,
            VerificationRule.LINK_ID_UNIQUE, VerificationRule.INTERFACE_START_OR_ENTRIES,
            VerificationRule.INTERFACE_STOP_POINTS_OR_EXITS, VerificationRule.INTERFACE_EXIT_REACHED,
            VerificationRule.REACHABILITY, VerificationRule.EXIT_PATH);

    private final Exemptions exemptions;

    /**
     * @param exemptions the cases the client of the language takes out of the general rule
     */
    public StructureCheck(Exemptions exemptions) {
        this.exemptions = exemptions;
    }

    @Override
    public int specificationRule() {
        return 3;
    }

    @Override
    public CheckPart part() {
        return CheckPart.GENERAL;
    }

    @Override
    public Set<VerificationRule> rules() {
        return RULES;
    }

    @Override
    public void check(CheckContext context, Findings findings) {
        var definition = context.definition();
        var graph = context.graph();
        checkStateExists(definition, findings);
        for (var state : definition.states().values()) {
            checkLinkIdentifiers(definition.scope(), state, findings);
        }
        checkStartOrEntries(definition, findings);
        checkStopPointsOrExits(definition, findings);
        checkExitsReached(definition, graph, findings);
        checkReachability(definition, graph, findings);
        checkExitPaths(definition, graph, findings);
    }

    private void checkStateExists(WorkflowDefinition definition, Findings findings) {
        var start = definition.startState();
        if (start != null && !definition.states().containsKey(start)) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.STATE_EXISTS)
                    .stateId(start)
                    .location(definition.location())
                    .message("the start state '%s' does not exist in the unit".formatted(start))
                    .build());
        }
        definition.entryBindings().forEach((entry, binding) -> {
            if (!definition.states().containsKey(binding.stateId())) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.STATE_EXISTS)
                        .stateId(binding.stateId())
                        .location(binding.location())
                        .message("the state '%s' the entry '%s' binds does not exist in the unit".formatted(
                                binding.stateId(), entry))
                        .build());
            }
        });
        for (var state : definition.states().values()) {
            for (var transition : UnitGraph.allTransitions(state.behavior())) {
                var target = transition.targetStateId();
                if (!exemptions.engineOwnedTarget(target) && !definition.states().containsKey(target)) {
                    findings.add(Violation.builder()
                            .rule(VerificationRule.STATE_EXISTS)
                            .stateId(state.id())
                            .location(transition.location())
                            .message("the target state '%s' of the transition '%s' does not exist in the unit"
                                    .formatted(target, transition.outcomeName()))
                            .build());
                }
            }
        }
    }

    private static void checkLinkIdentifiers(WorkflowScope scope, StateNode state, Findings findings) {
        var identifiers = new HashSet<String>();
        for (var link : UnitGraph.declaredLinks(state.behavior())) {
            var pattern = link.idPattern();
            if (UnitGraph.isImplicitLink(scope, state, pattern)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.LINK_ID_UNIQUE)
                        .stateId(state.id())
                        .location(link.location())
                        .message("the link '%s' of the state '%s' repeats the identifier of the implicit link"
                                .formatted(pattern, state.id()))
                        .build());
            } else if (!identifiers.add(pattern)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.LINK_ID_UNIQUE)
                        .stateId(state.id())
                        .location(link.location())
                        .message("the link '%s' of the state '%s' repeats the identifier of another link"
                                .formatted(pattern, state.id()))
                        .build());
            }
        }
    }

    /**
     * Interface rule 1: a unit whose frontmatter declares entries declares no start state and binds every declared
     * entry; no unit binds a name its frontmatter does not declare. The parser refuses a start beside an entry line and
     * an entry bound twice, and {@link VerificationRule#STATE_EXISTS} a bound state that does not exist, so neither is
     * repeated here.
     */
    private static void checkStartOrEntries(WorkflowDefinition definition, Findings findings) {
        var entries = Units.declaredEntries(definition);
        var unitStateId = Units.unitStateId(definition);
        if (!entries.isEmpty()) {
            var start = definition.startState();
            if (start != null) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.INTERFACE_START_OR_ENTRIES)
                        .stateId(unitStateId)
                        .location(definition.location())
                        .message(("the unit declares the entries %s and the start state '%s'; a unit "
                                + "with entries binds them instead").formatted(entries, start))
                        .build());
            }
            entries.stream().filter(entry -> !definition.entryBindings().containsKey(entry))
                    .forEach(entry -> findings.add(Violation.builder()
                            .rule(VerificationRule.INTERFACE_START_OR_ENTRIES)
                            .stateId(unitStateId)
                            .location(definition.frontmatter().location())
                            .message("the declared entry '%s' is bound to no state".formatted(entry))
                            .build()));
        }
        definition.entryBindings().forEach((entry, binding) -> {
            if (!entries.contains(entry)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.INTERFACE_START_OR_ENTRIES)
                        .stateId(unitStateId)
                        .location(binding.location())
                        .message("the binding names the entry '%s', which the frontmatter does not declare"
                                .formatted(entry))
                        .build());
            }
        });
    }

    /**
     * Interface rule 2: a unit without exits declares a terminal, its stop point, except the resident workspace
     * unit; a unit with exits reports through its terminals exactly its exits, plus {@code stepped_out} on a terminal
     * of that class. A unit whose stop points the client judges itself is left to it. A terminal {@code stepped_out}
     * of another class is {@link VerificationRule#SUBWORKFLOW_CALL_CONTRACT}'s and is not repeated here.
     */
    private void checkStopPointsOrExits(WorkflowDefinition definition, Findings findings) {
        var exits = Units.declaredExits(definition);
        var terminals = definition.states().values().stream().filter(Units::isTerminal).toList();
        if (exemptions.stopPointsApart(definition)) {
            return;
        }
        if (exits.isEmpty()) {
            if (terminals.isEmpty() && !exemptions.restsWithoutStopPoint(definition)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.INTERFACE_STOP_POINTS_OR_EXITS)
                        .stateId(Units.unitStateId(definition))
                        .location(definition.location())
                        .message("the unit declares neither an exit nor a terminal state")
                        .build());
            }
            return;
        }
        var reported = new HashSet<String>();
        for (var terminal : terminals) {
            var terminalOutcome = terminal.terminalOutcome();
            if (terminalOutcome == null) {
                continue;
            }
            var outcome = terminalOutcome.id();
            if (!exits.contains(outcome) && !Units.STEPPED_OUT.equals(outcome)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.INTERFACE_STOP_POINTS_OR_EXITS)
                        .stateId(terminal.id())
                        .location(terminal.location())
                        .message("the terminal '%s' reports the outcome '%s', which is none of the exits %s"
                                .formatted(terminal.id(), outcome, exits))
                        .build());
            }
            reported.add(outcome);
        }
        exits.stream().filter(exit -> !reported.contains(exit))
                .forEach(exit -> findings.add(Violation.builder()
                        .rule(VerificationRule.INTERFACE_STOP_POINTS_OR_EXITS)
                        .stateId(Units.unitStateId(definition))
                        .location(definition.frontmatter().location())
                        .message("the exit '%s' is the outcome of no terminal state".formatted(exit))
                        .build()));
    }

    /**
     * Interface rule 4: every exit of a unit with entries is reached from at least one entry. An exit no terminal
     * reports is {@link VerificationRule#INTERFACE_STOP_POINTS_OR_EXITS}'s and is not repeated here.
     */
    private static void checkExitsReached(WorkflowDefinition definition, UnitGraph graph,
            Findings findings) {
        if (definition.entryBindings().isEmpty()) {
            return;
        }
        var reportedByTerminals = new HashSet<String>();
        for (var state : definition.states().values()) {
            var outcome = state.terminalOutcome();
            if (outcome != null) {
                reportedByTerminals.add(outcome.id());
            }
        }
        var reached = graph.outcomesReachedFromEntries(definition);
        Units.declaredExits(definition).stream()
                .filter(exit -> reportedByTerminals.contains(exit) && !reached.contains(exit))
                .forEach(exit -> findings.add(Violation.builder()
                        .rule(VerificationRule.INTERFACE_EXIT_REACHED)
                        .stateId(Units.unitStateId(definition))
                        .location(definition.frontmatter().location())
                        .message("the exit '%s' is reached from none of the entries %s".formatted(exit,
                                definition.entryBindings().keySet()))
                        .build()));
    }

    private void checkReachability(WorkflowDefinition definition, UnitGraph graph,
            Findings findings) {
        var roots = definition.startingStates();
        var reached = graph.forwardClosure(Set.copyOf(roots));
        for (var state : definition.states().values()) {
            if (!reached.contains(state.id()) && !exemptions.engineEntered(state.id())) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.REACHABILITY)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the state '%s' is not reachable from %s".formatted(state.id(), Units.startingPoint(definition)))
                        .build());
            }
        }
    }

    /**
     * Rule 3: every state has a path to a terminal state or to a state the scope leaves by an implicit exit. A unit
     * whose paths the client judges itself is left to it.
     */
    private void checkExitPaths(WorkflowDefinition definition, UnitGraph graph, Findings findings) {
        if (exemptions.exitPathsApart(definition)) {
            return;
        }
        var defaultLostRoute = exemptions.lostRoutedByDefault(definition);
        var exits = new LinkedHashSet<String>();
        for (var state : definition.states().values()) {
            if (Units.isTerminal(state) || UnitGraph.hasImplicitExit(definition.scope(), state, defaultLostRoute)) {
                exits.add(state.id());
            }
        }
        var leaving = graph.backwardClosure(exits);
        definition.states().values().stream().filter(state -> !leaving.contains(state.id()))
                .forEach(state -> findings.add(Violation.builder()
                        .rule(VerificationRule.EXIT_PATH)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the state '%s' has no path to a terminal state".formatted(state.id()))
                        .build()));
    }
}
