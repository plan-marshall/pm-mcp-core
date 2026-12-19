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
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * The call-resolved graph of a unit and the sub-workflows it calls (PM-IMPL-5, PM-WF-16).
 * <p>
 * The compiled invariants are decided over the graph the engine runs, not over the storage layout: a call edge leaves the
 * call state into the callee's entry, and a terminal of the callee returns to the caller's transition of that outcome.
 * Nothing is expanded in storage; the expansion exists for the verifier only, so a plan whose phases are separate
 * sub-workflows keeps the guarantees the merged plan unit stated (Workflow DSL, Compiled Invariants).
 * <p>
 * The expansion is context-insensitive: a unit called from several call sites contributes its states once, and a
 * terminal of it returns to the targets of every call site that routes its outcome. Reachability and dominance are
 * therefore decided over the union of the call paths, which is the conservative direction for a guarantee: a refactor
 * that opens a bypass on one call path is still seen.
 * <p>
 * A state is keyed by its unit and its local state id ({@code <unit>/<state>}): the specification defines states of two
 * units with the same local id by design (the plan unit calls {@code phase-6-finalize} at its entry {@code hand_back}
 * in a call state {@code finalize.hand-back}, and the phase unit declares a state of that name), so a bare state id
 * would merge two states of different units. The local id stays the diagnostic id of the state node and of every
 * violation; the qualified key names the unit and the state of every graph edge.
 * <p>
 * The phase of a state is the phase of the unit that declares it; a unit that is no phase sub-workflow itself — the land
 * lane, a remediation unit, a chat — carries the phase of the first frame that calls it, so every sub-workflow called
 * within a phase reports that phase and no unit and no state declares a phase of its own.
 *
 * @since 0.1
 */
final class CallGraphExpansion {

    /** The separator between a unit id and a local state id in a qualified key. */
    static final String KEY_SEPARATOR = "/";

    private final Map<String, WorkflowDefinition> units;

    private final Map<String, StateNode> states;

    private final Map<String, String> owners;

    private final Map<String, StateNode> firstByLocal;

    private final Map<StateNode, String> keysByNode;

    private final Map<String, Phase> phases;

    private final UnitGraph graph;

    private CallGraphExpansion(Map<String, WorkflowDefinition> units, Map<String, StateNode> states,
            Map<String, String> owners, Map<String, StateNode> firstByLocal, Map<StateNode, String> keysByNode,
            Map<String, Phase> phases, UnitGraph graph) {
        this.units = units;
        this.states = states;
        this.owners = owners;
        this.firstByLocal = firstByLocal;
        this.keysByNode = keysByNode;
        this.phases = phases;
        this.graph = graph;
    }

    /**
     * @param unitId  the identifier of a unit
     * @param stateId the local identifier of a state
     * @return the qualified key of the state in the expansion
     */
    static String key(String unitId, String stateId) {
        return unitId + KEY_SEPARATOR + stateId;
    }

    /**
     * @param key the key to split
     * @return the local state id of the key
     */
    static String localId(String key) {
        var separator = key.lastIndexOf(KEY_SEPARATOR);
        return separator < 0 ? key : key.substring(separator + 1);
    }

    /**
     * @param key a qualified key
     * @return the identifier of the unit of the key
     */
    static String unitOfKey(String key) {
        var separator = key.indexOf(KEY_SEPARATOR);
        return separator < 0 ? "" : key.substring(0, separator);
    }

    /**
     * The expansion of a unit on its own: the compiled invariants of a unit contract — a remediation, commit,
     * re-planning or adjudication unit — are decided over that unit, never over the sub-workflows it calls.
     *
     * @param unit the unit
     * @return the expansion that holds only the unit's own states
     */
    static CallGraphExpansion single(WorkflowDefinition unit) {
        var units = Map.<String, WorkflowDefinition>of(unit.id(), unit);
        var states = new LinkedHashMap<String, StateNode>();
        var owners = new LinkedHashMap<String, String>();
        var firstByLocal = new LinkedHashMap<String, StateNode>();
        var keysByNode = new IdentityHashMap<StateNode, String>();
        collect(states, owners, firstByLocal, keysByNode, units);
        return new CallGraphExpansion(Collections.unmodifiableMap(new LinkedHashMap<>(units)),
                Collections.unmodifiableMap(states), Collections.unmodifiableMap(owners),
                Collections.unmodifiableMap(firstByLocal), Collections.unmodifiableMap(keysByNode),
                Collections.unmodifiableMap(carriedPhases(unit, units)), graph(units));
    }

    /**
     * Expands the calls of a root unit over the units it reaches.
     *
     * @param root     the unit the search starts from
     * @param callable the units a call may enter, by identifier; the root is used with its own content
     * @return the expansion of the root and of every unit reachable from it
     */
    static CallGraphExpansion of(WorkflowDefinition root, Map<String, WorkflowDefinition> callable) {
        var units = reachableUnits(root, callable);
        var states = new LinkedHashMap<String, StateNode>();
        var owners = new LinkedHashMap<String, String>();
        var firstByLocal = new LinkedHashMap<String, StateNode>();
        var keysByNode = new IdentityHashMap<StateNode, String>();
        collect(states, owners, firstByLocal, keysByNode, units);
        return new CallGraphExpansion(Collections.unmodifiableMap(units), Collections.unmodifiableMap(states),
                Collections.unmodifiableMap(owners), Collections.unmodifiableMap(firstByLocal),
                Collections.unmodifiableMap(keysByNode), Collections.unmodifiableMap(carriedPhases(root, units)),
                graph(units));
    }

    /**
     * @return the root and every unit a call of a reachable unit enters, the root first
     */
    private static Map<String, WorkflowDefinition> reachableUnits(WorkflowDefinition root,
            Map<String, WorkflowDefinition> callable) {
        var units = new LinkedHashMap<String, WorkflowDefinition>();
        var order = new ArrayDeque<WorkflowDefinition>();
        units.put(root.id(), root);
        order.add(root);
        while (!order.isEmpty()) {
            addCallees(order.poll(), callable, units, order);
        }
        return units;
    }

    private static void addCallees(WorkflowDefinition unit, Map<String, WorkflowDefinition> callable,
            Map<String, WorkflowDefinition> units, ArrayDeque<WorkflowDefinition> order) {
        for (var state : unit.states().values()) {
            if (state.behavior() instanceof StateBehavior.SubWorkflowCall call) {
                var callee = callable.get(call.subWorkflowId());
                if (callee != null && units.putIfAbsent(callee.id(), callee) == null) {
                    order.add(callee);
                }
            }
        }
    }

    private static void collect(Map<String, StateNode> states, Map<String, String> owners,
            Map<String, StateNode> firstByLocal, Map<StateNode, String> keysByNode,
            Map<String, WorkflowDefinition> units) {
        for (var definition : units.values()) {
            for (var state : definition.states().values()) {
                var key = key(definition.id(), state.id());
                if (states.putIfAbsent(key, state) == null) {
                    owners.put(key, definition.id());
                    firstByLocal.putIfAbsent(state.id(), state);
                    keysByNode.put(state, key);
                }
            }
        }
    }

    /**
     * @return the units of the expansion by identifier, the root first
     */
    Map<String, WorkflowDefinition> units() {
        return units;
    }

    /**
     * @return every state of the expansion by qualified key, the root's states first
     */
    Map<String, StateNode> states() {
        return states;
    }

    /**
     * @return the identifier of the unit that declares each state, by qualified key
     */
    Map<String, String> owners() {
        return owners;
    }

    /**
     * @return the states by their local id, the root's state first where two units declare one id
     */
    Map<String, StateNode> firstByLocal() {
        return firstByLocal;
    }

    /**
     * @param state a state of the expansion
     * @return its qualified key; empty when the node is no state of this expansion
     */
    Optional<String> keyOf(StateNode state) {
        return Optional.ofNullable(keysByNode.get(state));
    }

    /**
     * @param stateId the local identifier of a state
     * @return the qualified key of the first state with that local id in the expansion; empty when none declares it
     */
    Optional<String> keyOfLocal(String stateId) {
        return Optional.ofNullable(firstByLocal.get(stateId)).flatMap(this::keyOf);
    }

    /**
     * @param unitId  the unit identifier
     * @param stateId the local state id
     * @return the qualified key when the unit declares the state
     */
    Optional<String> keyIn(String unitId, String stateId) {
        var definition = units.get(unitId);
        return definition != null && definition.states().containsKey(stateId) ? Optional.of(key(unitId, stateId))
                : Optional.empty();
    }

    /**
     * @param key the qualified key
     * @return the state, when the expansion declares it
     */
    Optional<StateNode> stateByKey(String key) {
        return Optional.ofNullable(states.get(key));
    }

    /**
     * @param stateId the local identifier of a state
     * @return the first state of the expansion with that local id
     */
    Optional<StateNode> stateByLocal(String stateId) {
        return Optional.ofNullable(firstByLocal.get(stateId));
    }

    /**
     * @param key the qualified key
     * @return the unit that declares the state; empty for an unknown key
     */
    Optional<String> ownerOfKey(String key) {
        return Optional.ofNullable(owners.get(key));
    }

    /**
     * @return the phase of every unit of the expansion that carries one
     */
    Map<String, Phase> phases() {
        return phases;
    }

    /**
     * @return the graph of the expansion: the call edges lead into the callee's entry, and a terminal of the callee
     *         returns to the caller's transitions of its outcome; every node is keyed by its qualified key
     */
    UnitGraph graph() {
        return graph;
    }

    /**
     * Carries the phase of the calling frame into every sub-workflow that is no phase unit itself: the phase sub-workflow
     * on the call stack decides the phase, so the land lane, a remediation unit and a chat report the phase they run in.
     */
    private static Map<String, Phase> carriedPhases(WorkflowDefinition root,
            Map<String, WorkflowDefinition> units) {
        var phases = new LinkedHashMap<String, Phase>();
        var seen = new LinkedHashSet<String>();
        var queue = new ArrayDeque<Map.Entry<String, Optional<Phase>>>();
        var rootPhase = Phase.ofUnit(root.id());
        rootPhase.ifPresent(phase -> phases.put(root.id(), phase));
        queue.add(Map.entry(root.id(), rootPhase));
        while (!queue.isEmpty()) {
            carry(queue, units, phases, seen);
        }
        return phases;
    }

    /**
     * Carries the phase of one queued frame into the sub-workflows it calls, and queues them.
     */
    private static void carry(ArrayDeque<Map.Entry<String, Optional<Phase>>> queue,
            Map<String, WorkflowDefinition> units, Map<String, Phase> phases, Set<String> seen) {
        var current = queue.poll();
        if (!seen.add(current.getKey())) {
            return;
        }
        var definition = units.get(current.getKey());
        if (definition == null) {
            return;
        }
        for (var state : definition.states().values()) {
            if (state.behavior() instanceof StateBehavior.SubWorkflowCall call
                    && units.containsKey(call.subWorkflowId())) {
                var phase = Phase.ofUnit(call.subWorkflowId()).or(current::getValue);
                phase.ifPresent(found -> phases.putIfAbsent(call.subWorkflowId(), found));
                queue.add(Map.entry(call.subWorkflowId(), phase));
            }
        }
    }

    private static UnitGraph graph(Map<String, WorkflowDefinition> units) {
        var successors = new LinkedHashMap<String, Set<String>>();
        var predecessors = new LinkedHashMap<String, Set<String>>();
        seedEdges(successors, predecessors, units);
        linkCallEdges(units, successors);
        indexPredecessors(predecessors, successors);
        return freeze(successors, predecessors);
    }

    /**
     * Seeds every state of the expansion with the targets of its own transitions, both keyed by unit and state.
     */
    private static void seedEdges(Map<String, Set<String>> successors, Map<String, Set<String>> predecessors,
            Map<String, WorkflowDefinition> units) {
        for (var definition : units.values()) {
            for (var state : definition.states().values()) {
                var key = key(definition.id(), state.id());
                var targets = new LinkedHashSet<String>();
                predecessors.computeIfAbsent(key, id -> new LinkedHashSet<>());
                for (var transition : UnitGraph.allTransitions(state.behavior())) {
                    targets.add(key(definition.id(), transition.targetStateId()));
                }
                successors.put(key, targets);
            }
        }
    }

    /**
     * Replaces the transitions of every call state by the edge into its callee's entry and routes the callee's
     * terminals back to the calling states.
     */
    private static void linkCallEdges(Map<String, WorkflowDefinition> units, Map<String, Set<String>> successors) {
        for (var definition : units.values()) {
            for (var state : definition.states().values()) {
                if (state.behavior() instanceof StateBehavior.SubWorkflowCall call) {
                    var callee = units.get(call.subWorkflowId());
                    if (callee != null) {
                        var callKey = key(definition.id(), state.id());
                        entered(callee, call).ifPresent(entry -> {
                            successors.get(callKey).clear();
                            successors.get(callKey).add(key(callee.id(), entry));
                        });
                        returnEdges(units, callee, successors);
                    }
                }
            }
        }
    }

    private static void indexPredecessors(Map<String, Set<String>> predecessors,
            Map<String, Set<String>> successors) {
        for (var entry : successors.entrySet()) {
            for (var target : entry.getValue()) {
                predecessors.computeIfAbsent(target, id -> new LinkedHashSet<>()).add(entry.getKey());
            }
        }
    }

    private static UnitGraph freeze(Map<String, Set<String>> successors, Map<String, Set<String>> predecessors) {
        var successorsCopy = new LinkedHashMap<String, Set<String>>();
        successors.forEach((id, targets) -> successorsCopy.put(id, Collections.unmodifiableSet(targets)));
        var predecessorsCopy = new LinkedHashMap<String, Set<String>>();
        predecessors.forEach((id, sources) -> predecessorsCopy.put(id, Collections.unmodifiableSet(sources)));
        return UnitGraph.of(Collections.unmodifiableMap(successorsCopy), Collections.unmodifiableMap(predecessorsCopy));
    }

    /**
     * Routes every terminal of the callee back to the targets the calling states route its outcome to.
     */
    private static void returnEdges(Map<String, WorkflowDefinition> units, WorkflowDefinition callee,
            Map<String, Set<String>> successors) {
        var callSites = callSites(units, callee.id());
        if (callSites.isEmpty()) {
            return;
        }
        for (var terminal : callee.states().values()) {
            routeTerminal(terminal, callee.id(), callSites, successors);
        }
    }

    /**
     * @return every state of the expansion that calls the given unit, with the unit that declares it
     */
    private static List<CallSite> callSites(Map<String, WorkflowDefinition> units, String calleeId) {
        return units.values().stream()
                .flatMap(definition -> definition.states().values().stream()
                        .filter(state -> state.behavior() instanceof StateBehavior.SubWorkflowCall site
                                && calleeId.equals(site.subWorkflowId()))
                        .map(state -> new CallSite(definition.id(), state)))
                .toList();
    }

    /**
     * Adds to a terminal of the callee an edge into every target the call sites route its outcome to.
     */
    private static void routeTerminal(StateNode terminal, String calleeId, List<CallSite> callSites,
            Map<String, Set<String>> successors) {
        var outcome = terminal.terminalOutcome();
        if (outcome == null) {
            return;
        }
        var terminalKey = key(calleeId, terminal.id());
        successors.computeIfAbsent(terminalKey, id -> new LinkedHashSet<>());
        for (var site : callSites) {
            for (var transition : UnitGraph.allTransitions(site.state().behavior())) {
                if (outcome.id().equals(transition.outcomeName())) {
                    successors.get(terminalKey).add(key(site.unitId(), transition.targetStateId()));
                }
            }
        }
    }

    /** One call site: the unit that declares the call state and the call state. */
    private record CallSite(String unitId, StateNode state) {
    }

    /**
     * @return the state a call enters: its named entry, the callee's sole entry, or its start state
     */
    private static Optional<String> entered(WorkflowDefinition callee, StateBehavior.SubWorkflowCall call) {
        var entry = call.entry();
        if (entry != null) {
            var binding = callee.entryBindings().get(entry);
            return binding == null ? Optional.empty() : Optional.of(binding.stateId());
        }
        if (callee.entryBindings().size() == 1) {
            return Optional.of(callee.entryBindings().values().iterator().next().stateId());
        }
        return Optional.ofNullable(callee.startState());
    }

    /**
     * @return every state of the expansion in declaration order, the root's states first
     */
    Collection<StateNode> orderedStates() {
        return List.copyOf(states.values());
    }

    /**
     * @return the transitions of the expansion, each with its source state and the qualified keys of source and target
     */
    List<CompiledInvariants.Edge> edges() {
        var edges = new ArrayList<CompiledInvariants.Edge>();
        for (var entry : states.entrySet()) {
            var state = entry.getValue();
            var owner = owners.get(entry.getKey());
            for (var transition : UnitGraph.allTransitions(state.behavior())) {
                edges.add(new CompiledInvariants.Edge(state, transition, entry.getKey(),
                        key(owner, transition.targetStateId())));
            }
        }
        return edges;
    }

    /**
     * @return the transitions the expansion has from the state at the source key, in declaration order
     */
    static List<OutcomeTransition> transitionsOf(Map<String, StateNode> states, String sourceKey) {
        var state = states.get(sourceKey);
        return state == null ? List.of() : UnitGraph.allTransitions(state.behavior());
    }
}
