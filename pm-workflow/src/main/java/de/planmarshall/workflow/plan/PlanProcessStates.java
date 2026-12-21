/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.TerminalOutcome;
import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * The state of every node of a plan's process, derived from the plan's append-only history and the instance version in
 * force (Store Schemas § The Plan's History; Workflow DSL Specification, Plan Instance, Display).
 * <p>
 * Nothing is stored beside the history: a runtime that restarts reads {@code mcp/history.jsonl} and the version's
 * composed files and derives the same states. A state entered and not left is {@code running}; the plan's current state
 * of that kind is {@code waiting_for_operator} when it rests in a question wait, {@code running} otherwise. A state
 * entered and left is {@code done}, or {@code failed} with the outcome it settled when its terminal outcome is of the
 * class {@link OutcomeClass#FAILURE}. A state never entered is {@code planned} while the plan runs, and
 * {@code not_taken} once the plan reached a terminal state. A node the composition pruned — a phase call or a state
 * inside a composed unit — is {@code not_in_plan} with its prune reason.
 *
 * @since 0.1
 */
@UtilityClass
public final class PlanProcessStates {

    /**
     * @param instance the instance version in force
     * @param history  the plan's history, in the order of the log
     * @return one node state per state of the plan unit and of every composed unit, in the declaration order, and one
     *         per pruned call site and pruned state of the version
     * @throws NullPointerException if an argument is {@code null}
     */
    public static List<NodeState> derive(PlanInstance instance, List<PlanHistoryLine> history) {
        Objects.requireNonNull(instance, "instance");
        Objects.requireNonNull(history, "history");
        var last = lastLines(history);
        var ended = instance.unit().states().values().stream()
                .anyMatch(state -> state.terminalOutcome() != null && last.containsKey(state.id())
                        && last.get(state.id()).event() == PlanHistoryLine.Event.ENTERED);
        var current = currentState(history);
        var nodes = new ArrayList<NodeState>();
        append(nodes, instance.unit(), last, ended, current);
        instance.units().forEach(unit -> append(nodes, unit.definition(), last, ended, current));
        for (var pruned : prunedNodeStates(instance)) {
            if (nodes.stream().noneMatch(node -> node.node().equals(pruned.node()))) {
                nodes.add(pruned);
            }
        }
        return List.copyOf(nodes);
    }

    /**
     * Derives the states of one unit from the history lines of its call path. A root unit is ended when its terminal
     * state was entered; a called unit only when its terminal state was left, so a pause holding it at the terminal
     * before the return does not mark its unvisited states {@code not_taken}.
     *
     * @param unit    the unit whose states are derived
     * @param history the history lines of the unit's call path
     * @param root    whether the unit is the plan unit
     * @return one node state per state of the unit, in declaration order
     * @throws NullPointerException if an argument is {@code null}
     */
    static List<NodeState> deriveUnit(WorkflowDefinition unit, List<PlanHistoryLine> history, boolean root) {
        Objects.requireNonNull(unit, "unit");
        Objects.requireNonNull(history, "history");
        var last = lastLines(history);
        var ended = unit.states().values().stream()
                .anyMatch(state -> state.terminalOutcome() != null && last.containsKey(state.id())
                        && (root ? last.get(state.id()).event() == PlanHistoryLine.Event.ENTERED
                        : last.get(state.id()).event() == PlanHistoryLine.Event.LEFT));
        var nodes = new ArrayList<NodeState>();
        append(nodes, unit, last, ended, currentState(history));
        return List.copyOf(nodes);
    }

    private static Map<String, PlanHistoryLine> lastLines(List<PlanHistoryLine> history) {
        var last = new LinkedHashMap<String, PlanHistoryLine>();
        for (var line : history) {
            if (line.event() == PlanHistoryLine.Event.ENTERED || line.event() == PlanHistoryLine.Event.LEFT) {
                last.put(line.node(), line);
            }
        }
        return last;
    }

    private static @Nullable String currentState(List<PlanHistoryLine> history) {
        // the state the plan is in, read from the history alone: the node of the last entered line that no later left
        // line of that node follows; null when there is none
        @Nullable String resting = null;
        for (var line : history) {
            if (line.event() == PlanHistoryLine.Event.ENTERED) {
                resting = line.node();
            } else if (line.event() == PlanHistoryLine.Event.LEFT && line.node().equals(resting)) {
                resting = null;
            }
        }
        return resting;
    }

    private static void append(List<NodeState> nodes, WorkflowDefinition unit,
            Map<String, PlanHistoryLine> last, boolean ended, @Nullable String current) {
        for (var state : unit.states().values()) {
            if (nodes.stream().anyMatch(node -> node.node().equals(state.id()))) {
                continue;
            }
            nodes.add(nodeState(state, last.get(state.id()), ended, current));
        }
    }

    private static NodeState nodeState(StateNode state, @Nullable PlanHistoryLine line, boolean ended,
            @Nullable String current) {
        if (line == null) {
            return NodeState.builder()
                    .node(state.id())
                    .state(ended ? State.NOT_TAKEN : State.PLANNED)
                    .outcome(null)
                    .reason(null)
                    .build();
        }
        var terminalOutcome = state.terminalOutcome();
        if (line.event() == PlanHistoryLine.Event.LEFT) {
            return left(state, line, terminalOutcome);
        }
        if (terminalOutcome != null) {
            return NodeState.builder()
                    .node(state.id())
                    .state(isFailure(terminalOutcome) ? State.FAILED : State.DONE)
                    .outcome(terminalOutcome.id())
                    .reason(null)
                    .build();
        }
        var waiting = (state.behavior() instanceof StateBehavior.QuestionWait
                || state.behavior() instanceof StateBehavior.InteractiveLinks)
                && state.id().equals(current);
        return NodeState.builder()
                .node(state.id())
                .state(waiting ? State.WAITING_FOR_OPERATOR : State.RUNNING)
                .outcome(null)
                .reason(null)
                .build();
    }

    /** @return the node state of a state whose last history line is {@code left}: {@code failed} or {@code done} */
    private static NodeState left(StateNode state, PlanHistoryLine line, @Nullable TerminalOutcome terminalOutcome) {
        var lineOutcome = line.outcome();
        if (terminalOutcome != null && isFailure(terminalOutcome)) {
            return NodeState.builder()
                    .node(state.id())
                    .state(State.FAILED)
                    .outcome(lineOutcome != null ? lineOutcome : terminalOutcome.id())
                    .reason(null)
                    .build();
        }
        return NodeState.builder()
                .node(state.id())
                .state(State.DONE)
                .outcome(lineOutcome)
                .reason(null)
                .build();
    }

    private static boolean isFailure(TerminalOutcome outcome) {
        return outcome.outcomeClass() == OutcomeClass.FAILURE;
    }

    /**
     * @return one {@code not_in_plan} node per pruned state and per pruned call site, with the prune reason as the
     *         reason of the node
     */
    private static List<NodeState> prunedNodeStates(PlanInstance instance) {
        var nodes = new ArrayList<NodeState>();
        instance.header().pruned().forEach(pruned -> {
            switch (pruned.element()) {
                case STATE -> nodes.add(NodeState.builder()
                        .node(pruned.id())
                        .state(State.NOT_IN_PLAN)
                        .outcome(null)
                        .reason(pruned.reason().wireName())
                        .build());
                case CALL -> {
                    var slash = pruned.id().indexOf('/');
                    var callSite = slash > 0 ? pruned.id().substring(0, slash) : pruned.id();
                    nodes.add(NodeState.builder()
                            .node(callSite)
                            .state(State.NOT_IN_PLAN)
                            .outcome(null)
                            .reason(pruned.reason().wireName())
                            .build());
                }
                default -> {
                    // a pruned step, link or policy action is no node of the process
                }
            }
        });
        return nodes;
    }

    /**
     * The derived state of one node of the plan's process.
     *
     * @param node    the state id
     * @param state   the derived state
     * @param outcome the outcome the node settled or failed with; {@code null} when it has none
     * @param reason  the prune reason of a {@link State#NOT_IN_PLAN} node; {@code null} for every other node
     * @since 0.1
     */
    @Builder
    public record NodeState(String node, State state, @Nullable String outcome, @Nullable String reason) {

        /** @throws NullPointerException if the node or the state is {@code null} */
        public NodeState {
            Objects.requireNonNull(node, "node");
            Objects.requireNonNull(state, "state");
        }
    }

    /**
     * The derived state of a node of the plan's process.
     *
     * @since 0.1
     */
    public enum State {

        /** The node was entered and left. */
        DONE("done"),

        /** The node was entered and not left; the plan runs on. */
        RUNNING("running"),

        /** The plan rests in the node's operator wait. */
        WAITING_FOR_OPERATOR("waiting_for_operator"),

        /** The node was entered and failed with its outcome. */
        FAILED("failed"),

        /** The node was never entered while the plan runs. */
        PLANNED("planned"),

        /** The node was never entered and the plan reached a terminal state. */
        NOT_TAKEN("not_taken"),

        /** The composition pruned the node's call or the node itself. */
        NOT_IN_PLAN("not_in_plan");

        private final String wireName;

        State(String wireName) {
            this.wireName = wireName;
        }

        /**
         * @return the value a client shows for the state
         */
        public String wireName() {
            return wireName;
        }
    }
}
