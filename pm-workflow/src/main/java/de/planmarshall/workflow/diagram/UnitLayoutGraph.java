/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.diagram;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;


import lombok.experimental.UtilityClass;

import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * The adapter of a verified unit to the input graph of the positioned layout (Workflow DSL Specification, Positioned
 * Layout; PLAN-V2-292): one node per state, one edge per outcome transition of {@link StateTransitions}.
 * <p>
 * The adapter owns no identity of its own: the caller supplies a function that gives every state the {@code node_id} of
 * the process tree, so a node of the layout is the node the operator sees, and the same unit can be laid out under a
 * caller's own addressing. The graph's node order follows the unit — the start state first where the unit declares one,
 * the rest in declaration order (a unit that binds entries keeps its declaration order, because it declares no start) —
 * because the layout breaks every barycentre tie by that order and starts its depth-first search at the first node.
 * <p>
 * A pruned state is absent from the graph, not hidden: neither it nor any transition that leaves or reaches it is an
 * element of the layout. The same holds for a transition into an abort terminal the unit does not declare: the static
 * verifier accepts it because the engine enters that terminal, so it is no state of the unit and its edge is absent too,
 * which keeps {@code renderLayout} total over every unit the verifier accepts. Every other edge carries the outcome as
 * its kind and as the label text the client draws; no position of that text is computed here or by the layout (the
 * client places it). The adapter is pure: equal inputs give equal graphs, it reads no file, no clock and no store.
 *
 * @since 0.1
 */
@UtilityClass
final class UnitLayoutGraph {

    /**
     * Builds the graph of a unit whose every state is laid out.
     *
     * @param definition the unit, verified
     * @param nodeId     the caller's identity: it gives each state the {@code node_id} of the process tree
     * @return the input graph of the layout
     */
    static LayoutGraph of(WorkflowDefinition definition, UnaryOperator<String> nodeId) {
        return of(definition, nodeId, Set.of());
    }

    /**
     * Builds the graph of a unit, leaving the pruned states and their transitions out.
     *
     * @param definition   the unit, verified
     * @param nodeId       the caller's identity: it gives each state the {@code node_id} of the process tree
     * @param prunedStates the states an instance pruned; empty for a unit whose every state is laid out
     * @return the input graph of the layout
     */
    static LayoutGraph of(WorkflowDefinition definition, UnaryOperator<String> nodeId, Set<String> prunedStates) {
        Objects.requireNonNull(definition, "definition");
        Objects.requireNonNull(nodeId, "nodeId");
        Objects.requireNonNull(prunedStates, "prunedStates");
        var transitions = StateTransitions.of(definition);
        var states = orderedStates(definition, prunedStates);
        var nodes = new ArrayList<LayoutGraph.Node>(states.size());
        var edges = new ArrayList<LayoutGraph.Edge>();
        for (var state : states) {
            var identity = identity(nodeId, state.id());
            nodes.add(new LayoutGraph.Node(identity, StateKind.of(state.behavior()).label(),
                    StateTransitions.description(state)));
            for (var transition : transitions.outgoing(state.id())) {
                if (definition.states().containsKey(transition.target())
                        && !prunedStates.contains(transition.target())) {
                    edges.add(new LayoutGraph.Edge(identity, identity(nodeId, transition.target()),
                            transition.outcome(), transition.outcome()));
                }
            }
        }
        return new LayoutGraph(nodes, edges, LayoutDirection.DOWN);
    }

    /**
     * @param definition   the unit
     * @param prunedStates the states to leave out
     * @return the kept states, the start state first and the rest in declaration order
     */
    private static List<StateNode> orderedStates(WorkflowDefinition definition, Set<String> prunedStates) {
        var startState = definition.startState();
        var ordered = new ArrayList<StateNode>(definition.states().size());
        if (startState != null && !prunedStates.contains(startState)) {
            var start = definition.states().get(startState);
            if (start != null) {
                ordered.add(start);
            }
        }
        for (var state : definition.states().values()) {
            if (!state.id().equals(startState) && !prunedStates.contains(state.id())) {
                ordered.add(state);
            }
        }
        return ordered;
    }

    /**
     * @param nodeId  the caller's identity function
     * @param stateId the identifier of a state
     * @return the identity the caller gives the state
     */
    private static String identity(UnaryOperator<String> nodeId, String stateId) {
        return Objects.requireNonNull(nodeId.apply(stateId),
                () -> "the node_id function gave no identity for '%s'".formatted(stateId));
    }
}
