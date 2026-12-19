/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.verify.CompiledInvariants.Check;
import de.planmarshall.workflow.verify.CompiledInvariants.Context;
import de.planmarshall.workflow.verify.CompiledInvariants.Edge;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The invariant of the refine phase of the plan unit, {@code INV-REFINE-1} (PM-IMPL-5).
 * <p>
 * A deep path is a path through the states of phase {@code refine}. Every such path, from a transition that enters
 * the phase to a transition that leaves it for a state that is not a fallback, passes the deep entry
 * {@link LaneEntryIds#DEEP_ENTRY} ({@code refine.analyze}), except where the default unit itself leaves the phase
 * without passing it; a transition that leaves the phase without passing it and that the default unit does not have is
 * a violation. {@code refine.qgate}, the Q-Gate of a lesson-derived deep plan,
 * is a state of the unit with every transition of the default unit into it, and its {@code blocking} verdict calls
 * {@code remediation.qgate-findings}. The confidence aggregation and the single re-run ceiling are compiled into the
 * primitive of {@code refine.analyze}, which Rule 1 binds.
 *
 * @since 0.1
 */
@UtilityClass
final class RefineInvariants {

    /** The Q-Gate of a lesson-derived deep plan. */
    static final String QGATE = "refine.qgate";

    /** The phase value of the refine phase. */
    static final String PHASE_REFINE = "refine";

    /** The states a path may leave the phase for without passing the deep-path states. */
    private static final Set<String> FALLBACKS = Set.of(CompiledInvariants.PLAN_RETURN, CompiledInvariants.HAND_BACK,
            CompiledInvariants.PLAN_ABORTED);

    static Map<InvariantId, Check> checks() {
        return Map.of(InvariantId.INV_REFINE_1, RefineInvariants::deepPath);
    }

    private static void deepPath(Context context) {
        var id = InvariantId.INV_REFINE_1;
        var required = LaneEntryIds.DEEP_ENTRY;
        context.requirePresent(id, required);
        var known = new LinkedHashSet<String>();
        exitsAvoiding(context, true, required).forEach(edge -> known.add(edge.key()));
        for (var edge : exitsAvoiding(context, false, required)) {
            if (!known.contains(edge.key())) {
                context.reportTransition(id, edge.source(), edge.transition(),
                        "the transition '%s' -> '%s' leaves the refine phase on a path that does not pass '%s'"
                                .formatted(edge.transition().outcomeName(), edge.transition().targetStateId(),
                                        required));
            }
        }
        if (context.requirePresent(id, QGATE)) {
            for (var edge : context.referenceEdges()) {
                var transition = edge.transition();
                if (QGATE.equals(transition.targetStateId()) && !context.hasTransition(edge.source().id(),
                        transition.outcomeName(), QGATE)) {
                    context.reportUnit(id, "the transition '%s' of '%s' into '%s' of the default unit is missing"
                            .formatted(transition.outcomeName(), edge.source().id(), QGATE));
                }
            }
        }
        requireRemediationOnBlocking(context, id, QGATE);
    }

    /**
     * Requires the {@code blocking} verdict of a Q-Gate state to call {@code remediation.qgate-findings}.
     *
     * @param context the unit under check
     * @param id      the invariant the check belongs to
     * @param qgate   the Q-Gate state
     */
    static void requireRemediationOnBlocking(Context context, InvariantId id, String qgate) {
        context.state(qgate).ifPresent(state -> {
            for (var transition : Context.transitionsOn(state, CompiledInvariants.BLOCKING)) {
                var callsRemediation = context.state(transition.targetStateId()).flatMap(Context::callee)
                        .filter(CompiledInvariants.QGATE_REMEDIATION::equals).isPresent();
                if (!callsRemediation) {
                    context.reportTransition(id, state, transition,
                            "the verdict 'blocking' of '%s' enters '%s', which does not call '%s'".formatted(qgate,
                                    transition.targetStateId(), CompiledInvariants.QGATE_REMEDIATION));
                }
            }
        });
    }

    /**
     * @return the transitions that leave the refine phase for a terminal that is not a fallback, from a refine state
     *         reached from an entry of the phase without passing the required state
     */
    private static List<Edge> exitsAvoiding(Context context, boolean reference, String required) {
        var states = reference ? context.referenceStateMap() : context.stateMap();
        var graph = reference ? context.referenceGraph() : context.graph();
        var reached = reachedRefineStates(context, reference, states, refineEntries(context, reference, states), graph,
                required);
        var edges = new ArrayList<Edge>();
        for (var entry : reached.entrySet()) {
            var sourceKey = entry.getKey();
            var source = entry.getValue();
            var owner = CallGraphExpansion.unitOfKey(sourceKey);
            for (var transition : Context.transitions(source)) {
                var targetKey = CallGraphExpansion.key(owner, transition.targetStateId());
                var target = states.get(targetKey);
                if (target != null && Context.isTerminal(target) && !FALLBACKS.contains(target.id())) {
                    edges.add(new Edge(source, transition, sourceKey, targetKey));
                }
            }
        }
        return edges;
    }

    /**
     * @return the qualified keys of the refine states a path enters the phase at: each starting state of the unit or
     *         of the reference (its start state or an entry-bound state) that is a refine state, then every refine
     *         state a transition from outside the phase targets, in declaration order
     */
    private static Set<String> refineEntries(Context context, boolean reference, Map<String, StateNode> states) {
        var entries = new LinkedHashSet<String>();
        var root = reference ? context.reference() : context.unit();
        for (var start : root.startingStates()) {
            var key = reference ? context.referenceKeyIn(root.id(), start) : context.keyIn(root.id(), start);
            if (isRefine(context, reference, states.get(key))) {
                entries.add(key);
            }
        }
        var edges = reference ? context.referenceEdges() : context.allEdges();
        for (var edge : edges) {
            if (!isRefine(context, reference, states.get(edge.sourceKey()))
                    && isRefine(context, reference, states.get(edge.targetKey()))) {
                entries.add(edge.targetKey());
            }
        }
        return entries;
    }

    /**
     * Walks the refine phase breadth-first from its entries without passing the required state.
     *
     * @return the refine states reached, in the order they were reached
     */
    private static Map<String, StateNode> reachedRefineStates(Context context, boolean reference,
            Map<String, StateNode> states, Set<String> entries, UnitGraph graph, String required) {
        var reached = new LinkedHashMap<String, StateNode>();
        var queue = new ArrayDeque<String>();
        var requiredKey = reference ? context.referenceKeyFor(required) : context.keyFor(required);
        entries.stream()
                .filter(entry -> !entry.equals(requiredKey))
                .forEach(entry -> visit(reached, queue, entry, states.get(entry)));
        while (!queue.isEmpty()) {
            for (var next : graph.successors(queue.poll())) {
                var nextState = states.get(next);
                if (isRefine(context, reference, nextState) && !next.equals(requiredKey)) {
                    visit(reached, queue, next, nextState);
                }
            }
        }
        return reached;
    }

    /**
     * Records a reached state and queues it for the walk unless it was reached before.
     */
    private static void visit(Map<String, StateNode> reached, Queue<String> queue, String id, StateNode state) {
        if (reached.putIfAbsent(id, state) == null) {
            queue.add(id);
        }
    }

    private static boolean isRefine(Context context, boolean reference, @Nullable StateNode state) {
        if (state == null) {
            return false;
        }
        var phase = reference ? context.referencePhaseOf(state) : context.phaseOf(state);
        return phase.filter(PHASE_REFINE::equals).isPresent();
    }
}
