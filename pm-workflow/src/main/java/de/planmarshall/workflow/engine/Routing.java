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

import java.util.List;
import java.util.Map;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.InternalFaultException.Reason;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.TerminalOutcome;
import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * The route by an outcome: the one transition of an outcome whose result guard holds, and what a walk reads of a unit
 * to take it.
 *
 * @since 0.1
 */
@UtilityClass
class Routing {

    /**
     * @param definition a unit
     * @param stateId    the identifier of a state
     * @return the state of the unit
     * @throws InternalFaultException if the unit has no such state
     */
    StateNode stateOf(WorkflowDefinition definition, String stateId) {
        var node = definition.states().get(stateId);
        if (node == null) {
            throw EngineParts.fault(Reason.UNRESOLVED_NAME, "the unit '%s' has no state '%s'", definition.id(),
                    stateId);
        }
        return node;
    }

    /**
     * @param definition a unit
     * @return the start state of the unit
     * @throws IllegalArgumentException if the unit declares no start state: a unit with entries is called, never
     *                                  started
     */
    StateNode startStateOf(WorkflowDefinition definition) {
        var startStateId = definition.startState();
        if (startStateId == null) {
            throw new IllegalArgumentException(
                    "the unit '%s' declares no start state; a unit with entries is called, never started"
                            .formatted(definition.id()));
        }
        return stateOf(definition, startStateId);
    }

    /**
     * Selects the one transition of an outcome: of the transitions routing it, the one without a result guard or whose
     * result guard holds over the result record.
     *
     * @param node        the state that routes the outcome
     * @param transitions the transitions of the state
     * @param outcome     the outcome
     * @param result      the result record the result guards are held against
     * @return the transition
     * @throws InternalFaultException if not exactly one transition routes the outcome
     */
    OutcomeTransition transitionOf(StateNode node, List<OutcomeTransition> transitions, String outcome,
            Map<String, Object> result) {
        var matching = transitions.stream()
                .filter(transition -> transition.outcomeName().equals(outcome))
                .filter(transition -> resultGuardHolds(transition, result))
                .toList();
        if (matching.size() != 1) {
            throw EngineParts.fault(Reason.UNDECLARED_OUTCOME,
                    "the state '%s' has %d transitions for the outcome '%s', not one", node.id(), matching.size(),
                    outcome);
        }
        return matching.getFirst();
    }

    /**
     * @param call    a call state
     * @param outcome the outcome its callee returns
     * @param result  the result record of the callee's frame
     * @return the targets of the transitions that route the outcome and whose result guard holds
     */
    List<String> targetsOf(StateBehavior.SubWorkflowCall call, String outcome, Map<String, Object> result) {
        return call.transitions().stream()
                .filter(transition -> transition.outcomeName().equals(outcome) && resultGuardHolds(transition, result))
                .map(OutcomeTransition::targetStateId).toList();
    }

    /** Whether a transition has no result guard, or its result guard holds over the result record. */
    private boolean resultGuardHolds(OutcomeTransition transition, Map<String, Object> result) {
        var guard = transition.resultGuard();
        return guard == null || GuardEvaluator.holds(guard, result);
    }

    /**
     * @param terminal a terminal state
     * @return the outcome the terminal state reports
     * @throws InternalFaultException if the terminal state declares none, a fault of the unit
     */
    TerminalOutcome terminalOutcomeOf(StateNode terminal) {
        var outcome = terminal.terminalOutcome();
        if (outcome == null) {
            throw EngineParts.fault(Reason.UNRESOLVED_NAME, "the terminal state '%s' declares no outcome",
                    terminal.id());
        }
        return outcome;
    }

    /**
     * @param counters    the retry counters of a scope
     * @param subWorkflow a sub-workflow whose frame is popped or unwound
     * @return the counters without the counts of every state of the sub-workflow
     */
    RetryCounters clearedFor(RetryCounters counters, WorkflowDefinition subWorkflow) {
        var cleared = counters;
        for (var stateId : subWorkflow.states().keySet()) {
            cleared = cleared.clearedFor(stateId);
        }
        return cleared;
    }
}
