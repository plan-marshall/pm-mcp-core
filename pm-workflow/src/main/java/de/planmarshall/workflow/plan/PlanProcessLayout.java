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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.workflow.ast.LinkSpec;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * The engine side of a plan's process layout: the edges of one unit of the tree, each loop marked back with its run
 * count and each branch the plan did not take marked not taken (Runtime &amp; Interaction Model § The Plan's Process as
 * a Structure, Layout; Workflow DSL § Positioned Layout). It reads the composed instance and the plan's history and
 * keeps no store and no DSL text.
 * <p>
 * The node ids of the edges are the {@code node_id} values of {@link PlanProcessTree}. A back edge is one the
 * depth-first search from the unit's ordered states finds into a state of its own stack, as the positioned layout
 * marks it. Its {@code run_count} and {@code not_taken} come from the plan's history: the number of {@code left}
 * lines of the source state with the edge's outcome. The wire names are {@code node_id}, {@code unit},
 * {@code instance_version} and {@code edges}; an edge carries {@code from}, {@code to}, {@code kind}, {@code label},
 * {@code back}, {@code run_count} and {@code not_taken}.
 *
 * @param nodeId          the requested unit's node id in the tree; {@code null} for the plan unit
 * @param unit            the workflow unit laid out
 * @param instanceVersion the instance version laid out, from 1
 * @param edges           every declared edge of the unit, in declaration order
 * @since 0.1
 */
@Builder
public record PlanProcessLayout(@Nullable String nodeId, String unit, int instanceVersion, List<Edge> edges) {

    /**
     * @throws NullPointerException     if the unit or edges is {@code null}
     * @throws IllegalArgumentException if the version is below 1
     */
    public PlanProcessLayout {
        Objects.requireNonNull(unit, "unit");
        if (unit.isBlank()) {
            throw new IllegalArgumentException("a layout unit must not be blank");
        }
        if (instanceVersion < 1) {
            throw new IllegalArgumentException("a layout instance version starts at 1: " + instanceVersion);
        }
        edges = List.copyOf(Objects.requireNonNull(edges, "edges"));
    }

    /**
     * One edge of the unit layout.
     *
     * @param from      the source node's {@code node_id}
     * @param to        the target node's {@code node_id}
     * @param kind      the outcome that takes the edge
     * @param label     the text of the edge, the same outcome
     * @param back      whether the edge is a back edge closing a cycle
     * @param runCount  how often the history traversed the edge, from 0
     * @param notTaken  whether the history never traversed the edge
     * @since 0.1
     */
    @Builder
    public record Edge(String from, String to, String kind, String label, boolean back, int runCount,
    boolean notTaken) {

        /**
         * @throws NullPointerException     if a text component is {@code null}
         * @throws IllegalArgumentException if the run count is negative or the endpoints are blank
         */
        public Edge {
            Objects.requireNonNull(from, "from");
            Objects.requireNonNull(to, "to");
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(label, "label");
            if (from.isBlank() || to.isBlank() || kind.isBlank()) {
                throw new IllegalArgumentException("an edge names its source, target and kind");
            }
            if (runCount < 0) {
                throw new IllegalArgumentException("an edge's run count must not be negative: " + runCount);
            }
        }
    }

    /**
     * Builds the layout of the plan unit.
     *
     * @param instance the plan instance in force
     * @param history  the plan's history, in log order
     * @return the plan unit's layout
     */
    public static PlanProcessLayout of(PlanInstance instance, List<PlanHistoryLine> history) {
        return of(instance, history, null, Map.of());
    }

    /**
     * Builds the layout of the unit selected by a tree node id, or of the plan unit when the node id is {@code null}
     * or blank.
     *
     * @param instance   the plan instance in force
     * @param history    the plan's history, in log order
     * @param unitNodeId the unit's node id in the tree; {@code null} or blank for the plan unit
     * @return the selected unit's layout
     */
    public static PlanProcessLayout of(PlanInstance instance, List<PlanHistoryLine> history,
            @Nullable String unitNodeId) {
        return of(instance, history, unitNodeId, Map.of());
    }

    /**
     * Builds the layout of the selected unit, expanding digest-bound sub-units the caller resolved.
     *
     * @param instance   the plan instance in force
     * @param history    the plan's history, in log order
     * @param unitNodeId the unit's node id in the tree; {@code null} or blank for the plan unit
     * @param subUnits   the resolved digest-bound sub-units by unit id
     * @return the selected unit's layout
     */
    public static PlanProcessLayout of(PlanInstance instance, List<PlanHistoryLine> history,
            @Nullable String unitNodeId, Map<String, WorkflowDefinition> subUnits) {
        Objects.requireNonNull(instance, "instance");
        Objects.requireNonNull(history, "history");
        Objects.requireNonNull(subUnits, "subUnits");
        var selected = resolve(instance, unitNodeId, subUnits);
        var unit = selected.unit();
        var prefix = String.join("/", selected.callSitePath());
        var ordered = orderedStates(unit);
        var nodeIds = new LinkedHashSet<String>();
        for (var state : ordered) {
            nodeIds.add(PlanProcessTree.nodeId(prefix, state.id()));
        }
        var leftCounts = leftCounts(unitHistory(history, selected), unit);
        var drafts = new ArrayList<EdgeDraft>();
        for (var state : ordered) {
            var from = PlanProcessTree.nodeId(prefix, state.id());
            for (var transition : transitions(state)) {
                var target = PlanProcessTree.nodeId(prefix, transition.targetStateId());
                if (!nodeIds.contains(target)) {
                    continue;
                }
                var runCount = leftCounts.getOrDefault(new TransitionKey(state.id(), transition.outcomeName(),
                        transition.targetStateId()), 0);
                drafts.add(new EdgeDraft(from, target, transition.outcomeName(), runCount));
            }
        }
        markBackEdges(ordered, prefix, drafts);
        var edges = drafts.stream().map(draft -> Edge.builder()
                .from(draft.from())
                .to(draft.to())
                .kind(draft.outcome())
                .label(draft.outcome())
                .back(draft.back())
                .runCount(draft.runCount())
                .notTaken(draft.runCount() == 0)
                .build()).toList();
        return new PlanProcessLayout(blankToNull(unitNodeId), unit.id(), instance.version(), edges);
    }

    private static @Nullable String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static Resolved resolve(PlanInstance instance, @Nullable String unitNodeId,
            Map<String, WorkflowDefinition> subUnits) {
        if (unitNodeId == null || unitNodeId.isBlank()) {
            return new Resolved(instance.unit(), List.of(), List.of());
        }
        var segments = unitNodeId.split("/", -1);
        var callSitePath = new ArrayList<String>();
        var callPath = new ArrayList<String>();
        var current = instance.unit();
        for (var index = 0; index < segments.length; index++) {
            var segment = segments[index];
            var state = current.states().get(segment);
            if (state == null) {
                throw new IllegalArgumentException("the node '%s' names no state '%s' of unit '%s'"
                        .formatted(unitNodeId, segment, current.id()));
            }
            if (state.behavior() instanceof StateBehavior.SubWorkflowCall(var subWorkflowId, _, _, _)) {
                callSitePath.add(segment);
                callPath.add(subWorkflowId);
                current = findUnit(instance, subWorkflowId, subUnits);
            } else {
                throw new IllegalArgumentException("the node '%s' names the state '%s', which calls no unit"
                        .formatted(unitNodeId, segment));
            }
        }
        return new Resolved(current, List.copyOf(callSitePath), List.copyOf(callPath));
    }

    private static WorkflowDefinition findUnit(PlanInstance instance, String unitId,
            Map<String, WorkflowDefinition> subUnits) {
        var composed = instance.composed(unitId).map(ComposedUnit::definition);
        if (composed.isPresent()) {
            return composed.get();
        }
        var subUnit = subUnits.get(unitId);
        if (subUnit != null) {
            return subUnit;
        }
        throw new IllegalArgumentException("the instance carries no unit '%s'".formatted(unitId));
    }

    private static List<StateNode> orderedStates(WorkflowDefinition unit) {
        var ordered = new ArrayList<StateNode>();
        var start = unit.startState();
        if (start != null) {
            var state = unit.states().get(start);
            if (state != null) {
                ordered.add(state);
            }
        }
        for (var state : unit.states().values()) {
            if (!state.id().equals(start)) {
                ordered.add(state);
            }
        }
        return List.copyOf(ordered);
    }

    /** The lines written in the selected unit, in the order of the log: those of its call site alone. */
    private static List<PlanHistoryLine> unitHistory(List<PlanHistoryLine> history, Resolved selected) {
        return history.stream()
                .filter(line -> line.writtenIn(selected.callPath(), selected.callSitePath()))
                .sorted(Comparator.comparingLong(PlanHistoryLine::seq))
                .toList();
    }

    private static Map<TransitionKey, Integer> leftCounts(List<PlanHistoryLine> ordered, WorkflowDefinition unit) {
        var counts = new LinkedHashMap<TransitionKey, Integer>();
        for (var index = 0; index < ordered.size(); index++) {
            var line = ordered.get(index);
            if (line.event() != PlanHistoryLine.Event.LEFT || line.outcome() == null) {
                continue;
            }
            var entered = nextEntered(ordered, index);
            var candidates = outcomeTransitions(unit, line.node(), line.outcome());
            var target = entered;
            if (target == null || candidates.stream().noneMatch(
                    transition -> transition.targetStateId().equals(entered))) {
                target = candidates.size() == 1 ? candidates.getFirst().targetStateId() : null;
            }
            if (target != null) {
                counts.merge(new TransitionKey(line.node(), line.outcome(), target), 1, Integer::sum);
            }
        }
        return counts;
    }

    private static @Nullable String nextEntered(List<PlanHistoryLine> history, int leftIndex) {
        for (var index = leftIndex + 1; index < history.size(); index++) {
            var candidate = history.get(index);
            if (candidate.event() == PlanHistoryLine.Event.ENTERED) {
                return candidate.node();
            }
        }
        return null;
    }

    private static List<OutcomeTransition> outcomeTransitions(WorkflowDefinition unit, String stateId,
            String outcome) {
        var state = unit.states().get(stateId);
        if (state == null) {
            return List.of();
        }
        return transitions(state).stream().filter(transition -> transition.outcomeName().equals(outcome)).toList();
    }

    private static List<OutcomeTransition> transitions(StateNode state) {
        return switch (state.behavior()) {
            case StateBehavior.AutoStep(_, var transitions) -> transitions;
            case StateBehavior.JobStep(_, _, var transitions) -> transitions;
            case StateBehavior.ModelJob job -> job.transitions();
            case StateBehavior.SubWorkflowCall(_, _, _, var transitions) -> transitions;
            case StateBehavior.QuestionWait(_, var transitions) -> transitions;
            case StateBehavior.InteractiveLinks(var links) -> links.stream()
                    .map(LinkSpec::transitions)
                    .flatMap(List::stream)
                    .toList();
            case StateBehavior.TerminalState _ -> List.of();
        };
    }

    private static void markBackEdges(List<StateNode> ordered, String prefix, List<EdgeDraft> drafts) {
        var index = new LinkedHashMap<String, Integer>();
        for (var node = 0; node < ordered.size(); node++) {
            index.put(PlanProcessTree.nodeId(prefix, ordered.get(node).id()), node);
        }
        var outgoing = new ArrayList<List<Integer>>();
        for (var node = 0; node < ordered.size(); node++) {
            outgoing.add(new ArrayList<>());
        }
        for (var edge = 0; edge < drafts.size(); edge++) {
            outgoing.get(index.get(drafts.get(edge).from())).add(edge);
        }
        var colour = new int[ordered.size()];
        for (var node = 0; node < ordered.size(); node++) {
            if (colour[node] == 0) {
                search(node, outgoing, index, drafts, colour);
            }
        }
    }

    private static void search(int node, List<List<Integer>> outgoing, Map<String, Integer> index,
            List<EdgeDraft> drafts, int[] colour) {
        colour[node] = 1;
        for (var edgeIndex : outgoing.get(node)) {
            var draft = drafts.get(edgeIndex);
            var target = index.get(draft.to());
            if (colour[target] == 1) {
                draft.markBack();
            } else if (colour[target] == 0) {
                search(target, outgoing, index, drafts, colour);
            }
        }
        colour[node] = 2;
    }

    private record Resolved(WorkflowDefinition unit, List<String> callSitePath, List<String> callPath) {
    }

    private record TransitionKey(String node, String outcome, String target) {
    }

    private static final class EdgeDraft {

        private final String from;
        private final String to;
        private final String outcome;
        private final int runCount;
        private boolean back;

        private EdgeDraft(String from, String to, String outcome, int runCount) {
            this.from = from;
            this.to = to;
            this.outcome = outcome;
            this.runCount = runCount;
        }

        String from() {
            return from;
        }

        String to() {
            return to;
        }

        String outcome() {
            return outcome;
        }

        int runCount() {
            return runCount;
        }

        boolean back() {
            return back;
        }

        void markBack() {
            back = true;
        }
    }
}
