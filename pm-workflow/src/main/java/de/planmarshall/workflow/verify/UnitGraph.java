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
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import de.planmarshall.workflow.ast.GuardExpr;
import de.planmarshall.workflow.ast.LinkSpec;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.ast.WorkflowScope;

/**
 * The transition graph of one unit (PM-IMPL-5): the successor and the predecessor edges of every state, built from
 * the transitions of every {@link StateBehavior} variant and of every declared link. A target that is not a state of
 * the unit is kept as a successor; whether a target exists is not this graph's concern.
 * <p>
 * {@link WorkflowValidator} searches it for reachability and exit paths from its roots, the start state or every
 * entry-bound state ({@link WorkflowDefinition#startingStates()}), and for the exits reached from the entries
 * (interface rule 4, {@link #outcomesReachedFromEntries(WorkflowDefinition)}); {@link TransitionFuzzer} reads the
 * exits of a state from the same behaviour switches and the atoms of a guard from {@link #atomsOf(GuardExpr)}.
 */
public final class UnitGraph {

    /** The reserved outcome of a task state that the engine routes by default when no transition declares it. */
    public static final String LOST_OUTCOME = "lost";

    /** The atom of the built-in guard {@code in_worktree}. */
    public static final String IN_WORKTREE = "in_worktree";

    /** The atom of the built-in guard {@code has_open_findings}. */
    public static final String HAS_OPEN_FINDINGS = "has_open_findings";

    /** The atom of the built-in guard {@code all_tasks_completed}. */
    public static final String ALL_TASKS_COMPLETED = "all_tasks_completed";

    /** The prefix of the atom of a {@code predicate:} guard, followed by the primitive's identifier. */
    public static final String PREDICATE_PREFIX = "predicate:";

    /**
     * The largest number of simple cycles {@link #findSimpleCycles(WorkflowDefinition)} enumerates for one unit,
     * {@code 2^16}: a unit that carries more is refused by Rule 11 instead of being searched to the end (ADR 045).
     */
    public static final int CYCLE_CAP = 1 << 16;

    private final Map<String, Set<String>> successors;

    private final Map<String, Set<String>> predecessors;

    private UnitGraph(Map<String, Set<String>> successors, Map<String, Set<String>> predecessors) {
        this.successors = successors;
        this.predecessors = predecessors;
    }

    /**
     * @param definition the unit
     * @return the graph of the unit's states, in declaration order
     */
    public static UnitGraph of(WorkflowDefinition definition) {
        var successors = new LinkedHashMap<String, Set<String>>();
        var predecessors = new LinkedHashMap<String, Set<String>>();
        for (var state : definition.states().values()) {
            predecessors.computeIfAbsent(state.id(), id -> new LinkedHashSet<>());
            var targets = new LinkedHashSet<String>();
            for (var transition : allTransitions(state.behavior())) {
                targets.add(transition.targetStateId());
                predecessors.computeIfAbsent(transition.targetStateId(), id -> new LinkedHashSet<>()).add(state.id());
            }
            successors.put(state.id(), Collections.unmodifiableSet(targets));
        }
        return new UnitGraph(Collections.unmodifiableMap(successors), Collections.unmodifiableMap(predecessors));
    }

    /**
     * Builds a graph from explicit edges: the call-resolved graph of a unit and the sub-workflows it calls
     * ({@link CallGraphExpansion}) states its successors and predecessors itself.
     *
     * @param successors   the successors of every state, in declaration order
     * @param predecessors the predecessors of every state, in declaration order
     * @return the graph over those edges
     */
    public static UnitGraph of(Map<String, Set<String>> successors, Map<String, Set<String>> predecessors) {
        return new UnitGraph(successors, predecessors);
    }

    /**
     * @param stateId a state of the unit
     * @return the targets of its transitions in declaration order; empty for a terminal or an unknown state
     */
    public Set<String> successors(String stateId) {
        return successors.getOrDefault(stateId, Set.of());
    }

    /**
     * @param stateId a state of the unit, or a target that is none
     * @return the states with a transition into it, in declaration order
     */
    public Set<String> predecessors(String stateId) {
        return predecessors.getOrDefault(stateId, Set.of());
    }

    /**
     * @param starts the identifiers to start from
     * @return every identifier reachable from them along the successor edges, the starts included
     */
    public Set<String> forwardClosure(Set<String> starts) {
        return closure(starts, true);
    }

    /**
     * @param ends the identifiers to end in
     * @return every identifier from which one of them is reachable, the ends included
     */
    public Set<String> backwardClosure(Set<String> ends) {
        return closure(ends, false);
    }

    /**
     * Interface rule 4, the exits of a unit with entries: which outcomes the terminals reachable from at least one of
     * its entries report. That every state is reachable from the starting point or from an entry is the reachability
     * over {@link WorkflowDefinition#startingStates()}.
     *
     * @param definition the unit
     * @return the outcome of every terminal reachable from an entry-bound state, in declaration order of the
     *         terminals; empty for a unit that binds no entry
     */
    public Set<String> outcomesReachedFromEntries(WorkflowDefinition definition) {
        var entryStates = new LinkedHashSet<String>();
        definition.entryBindings().values().forEach(binding -> entryStates.add(binding.stateId()));
        var reached = forwardClosure(entryStates);
        var outcomes = new LinkedHashSet<String>();
        for (var state : definition.states().values()) {
            var outcome = state.terminalOutcome();
            if (outcome != null && reached.contains(state.id())) {
                outcomes.add(outcome.id());
            }
        }
        return Collections.unmodifiableSet(outcomes);
    }

    private Set<String> closure(Set<String> seeds, boolean forward) {
        var seen = new LinkedHashSet<>(seeds);
        var queue = new ArrayDeque<>(seeds);
        while (!queue.isEmpty()) {
            var current = queue.poll();
            for (var next : forward ? successors(current) : predecessors(current)) {
                if (seen.add(next)) {
                    queue.add(next);
                }
            }
        }
        return seen;
    }

    /**
     * @param behavior what a state does
     * @return the links the state declares; empty for every behaviour but a resting link state
     */
    public static List<LinkSpec> declaredLinks(StateBehavior behavior) {
        return switch (behavior) {
            case StateBehavior.InteractiveLinks links -> links.links();
            case StateBehavior.AutoStep _, StateBehavior.JobStep _, StateBehavior.ModelJob _,
                StateBehavior.QuestionWait _, StateBehavior.SubWorkflowCall _, StateBehavior.TerminalState _ ->
                List.of();
        };
    }

    /**
     * @param behavior what a state does
     * @return the transitions the engine takes on its own, outside of any declared link: those of {@code auto},
     *         {@code job}, {@code composite_job}, {@code job llm}, {@code call} and the resolution outcomes of a
     *         question; empty for links and terminal states
     */
    public static List<OutcomeTransition> engineTransitions(StateBehavior behavior) {
        return switch (behavior) {
            case StateBehavior.AutoStep auto -> auto.transitions();
            case StateBehavior.JobStep job -> job.transitions();
            case StateBehavior.ModelJob modelJob -> modelJob.transitions();
            case StateBehavior.SubWorkflowCall call -> call.transitions();
            case StateBehavior.QuestionWait question -> question.transitions();
            case StateBehavior.InteractiveLinks _, StateBehavior.TerminalState _ -> List.of();
        };
    }

    /**
     * Tells whether a state of a unit that passed {@link WorkflowValidator} leaves the unit through an exit no
     * transition declares: the verifier admits an undeclared {@code lost} only where the engine routes it by default,
     * so every task state without a {@code lost} transition takes that route.
     *
     * @param scope the scope of the unit
     * @param state a state of the unit
     * @return {@code true} when the state has such an implicit exit
     * @see #hasImplicitExit(WorkflowScope, StateNode, boolean)
     */
    public static boolean hasImplicitExit(WorkflowScope scope, StateNode state) {
        return hasImplicitExit(scope, state, true);
    }

    /**
     * Tells whether a state leaves the unit through an exit no transition declares: the implicit {@code step_out} of
     * a link state of a {@link WorkflowScope#SUBWORKFLOW} unit, and, where the engine routes the reserved outcome
     * {@code lost} by default, the default route of a task state that declares no {@code lost} transition (Rule 2).
     *
     * @param scope            the scope of the unit
     * @param state            a state of the unit
     * @param defaultLostRoute whether the engine routes an undeclared {@code lost} of the unit to the phase's fallback:
     *                         in a plan unit and in a sub-workflow every caller chain of which ends in plan units
     * @return {@code true} when the state has such an implicit exit
     */
    public static boolean hasImplicitExit(WorkflowScope scope, StateNode state, boolean defaultLostRoute) {
        return switch (state.behavior()) {
            case StateBehavior.InteractiveLinks _ -> scope == WorkflowScope.SUBWORKFLOW;
            case StateBehavior.ModelJob modelJob -> defaultLostRoute && modelJob.transitions().stream()
                    .noneMatch(transition -> LOST_OUTCOME.equals(transition.outcomeName()));
            case StateBehavior.AutoStep _, StateBehavior.JobStep _, StateBehavior.SubWorkflowCall _,
                StateBehavior.QuestionWait _, StateBehavior.TerminalState _ -> false;
        };
    }

    /**
     * @param expr a guard expression
     * @return the primitive of every {@code predicate:} atom of the expression, in source order
     */
    public static Stream<String> predicatesOf(GuardExpr expr) {
        return switch (expr) {
            case GuardExpr.CustomPredicate predicate -> Stream.of(predicate.primitiveId());
            case GuardExpr.And and -> Stream.concat(predicatesOf(and.left()), predicatesOf(and.right()));
            case GuardExpr.Or or -> Stream.concat(predicatesOf(or.left()), predicatesOf(or.right()));
            case GuardExpr.Not not -> predicatesOf(not.operand());
            case GuardExpr.InWorktree _, GuardExpr.HasOpenFindings _, GuardExpr.AllTasksCompleted _ -> Stream.empty();
        };
    }

    /**
     * Names the atoms of a guard expression: {@link #IN_WORKTREE}, {@link #HAS_OPEN_FINDINGS} and
     * {@link #ALL_TASKS_COMPLETED} for the built-in guards, {@link #PREDICATE_PREFIX} followed by the primitive's
     * identifier for a {@code predicate:} guard, and the atoms of the operands of {@code and}, {@code or} and
     * {@code not}. The switch is exhaustive over the variants of {@link GuardExpr}, so a new variant fails to compile
     * here; an atom expression yields exactly its own name.
     *
     * @param expr a guard expression
     * @return the name of every atom of the expression, in source order, a repeated atom once per occurrence
     */
    public static Stream<String> atomsOf(GuardExpr expr) {
        return switch (expr) {
            case GuardExpr.InWorktree _ -> Stream.of(IN_WORKTREE);
            case GuardExpr.HasOpenFindings _ -> Stream.of(HAS_OPEN_FINDINGS);
            case GuardExpr.AllTasksCompleted _ -> Stream.of(ALL_TASKS_COMPLETED);
            case GuardExpr.CustomPredicate(var primitiveId) -> Stream.of(PREDICATE_PREFIX + primitiveId);
            case GuardExpr.And(var left, var right) -> Stream.concat(atomsOf(left), atomsOf(right));
            case GuardExpr.Or(var left, var right) -> Stream.concat(atomsOf(left), atomsOf(right));
            case GuardExpr.Not(var operand) -> atomsOf(operand);
        };
    }

    /**
     * @param behavior what a state does
     * @return all transitions of the behavior in declaration order
     */
    public static List<OutcomeTransition> allTransitions(StateBehavior behavior) {
        var transitions = new ArrayList<>(engineTransitions(behavior));
        for (var link : declaredLinks(behavior)) {
            transitions.addAll(link.transitions());
        }
        return transitions;
    }

    /**
     * Tells whether a link identifier pattern is an implicit link identifier for the state:
     * {@code ack}, {@code consult:<role>}, {@code answer:<question_id>}, or {@code step_out} when
     * the state has an implicit step out exit.
     *
     * @param scope the scope of the unit
     * @param state a state of the unit
     * @param idPattern the identifier pattern of the link
     * @return {@code true} when the pattern matches an implicit link
     */
    public static boolean isImplicitLink(WorkflowScope scope, StateNode state, String idPattern) {
        if ("ack".equals(idPattern) || idPattern.startsWith("consult:") || idPattern.startsWith("answer:")) {
            return true;
        }
        return hasImplicitExit(scope, state) && "step_out".equals(idPattern);
    }

    /**
     * @param definition the unit
     * @return all transition targets across all states of the unit
     */
    public static Set<String> allTargets(WorkflowDefinition definition) {
        var targets = new LinkedHashSet<String>();
        for (var state : definition.states().values()) {
            for (var transition : allTransitions(state.behavior())) {
                targets.add(transition.targetStateId());
            }
        }
        return Collections.unmodifiableSet(targets);
    }

    /**
     * Finds all states reachable from the roots without passing through any state in {@code producers} before
     * reaching the state.
     *
     * @param roots     the states control enters the unit at: its start state or every entry-bound state
     *                  ({@link WorkflowDefinition#startingStates()})
     * @param producers the set of states that produce the artifact
     * @return the set of states reached without a preceding producer, the roots included
     */
    public Set<String> reachableWithoutProducers(List<String> roots, Set<String> producers) {
        var seen = new LinkedHashSet<>(roots);
        var queue = new ArrayDeque<String>();
        roots.stream().filter(root -> !producers.contains(root)).forEach(queue::add);
        while (!queue.isEmpty()) {
            var current = queue.poll();
            for (var next : successors(current)) {
                if (seen.add(next) && !producers.contains(next)) {
                    queue.add(next);
                }
            }
        }
        return seen;
    }

    /**
     * Finds the elementary simple cycles of the unit graph, at most {@link #CYCLE_CAP} of them (ADR 045).
     *
     * @param definition the workflow definition
     * @return the simple cycles as {@link #findSimpleCycles(WorkflowDefinition, int)} finds them under
     *         {@link #CYCLE_CAP}; empty when the unit carries more
     */
    public static Optional<List<List<String>>> findSimpleCycles(WorkflowDefinition definition) {
        return findSimpleCycles(definition, CYCLE_CAP);
    }

    /**
     * Finds the elementary simple cycles of the unit graph, and stops as soon as it finds one more than the cap.
     * <p>
     * The search starts from every state in declaration order and descends only into states whose index is greater
     * than the index of its start state, so each cycle is found once, from its first state. It runs inside the
     * strongly connected component of its start state: a state outside that component lies on no cycle through the
     * start, and the depth-first search would still walk every simple path from the start that keeps to a larger
     * index. The components are computed once, and the search keeps the declaration order of the states and of their
     * successors, so the returned list is the one an unrestricted search finds. The number of simple cycles can grow
     * exponentially with the states (a chain of {@code n} diamonds closed by one loop-back carries {@code 2^n}), so the
     * search stops at the cap instead of materialising every cycle.
     *
     * @param definition the workflow definition
     * @param cap        the largest number of cycles the search returns
     * @return the list of simple cycles, each represented as a sequence of state IDs ending in the start state; empty
     *         when the unit carries more than {@code cap} of them
     */
    public static Optional<List<List<String>>> findSimpleCycles(WorkflowDefinition definition, int cap) {
        var stateIds = new ArrayList<>(definition.states().keySet());
        var graph = of(definition);
        var cyclic = cyclicComponents(stateIds, graph);
        var cycles = new ArrayList<List<String>>();
        var stateIndex = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < stateIds.size(); i++) {
            stateIndex.put(stateIds.get(i), i);
        }

        for (int i = 0; i < stateIds.size(); i++) {
            var startId = stateIds.get(i);
            var component = cyclic.get(startId);
            if (component == null) {
                continue;
            }
            var path = new ArrayList<String>();
            path.add(startId);
            var inPath = new LinkedHashSet<String>();
            inPath.add(startId);
            if (!dfsCycles(graph, startId, new CycleScope(i, stateIndex, component, cap), path, inPath, cycles)) {
                return Optional.empty();
            }
        }
        return Optional.of(Collections.unmodifiableList(cycles));
    }

    /**
     * The part of one cycle search that every step of it shares: the index of the start state, the index of every
     * state, the component of the start state, which is the only place the search descends into, and the cap.
     *
     * @param startIndex the index of the start state in declaration order
     * @param stateIndex the index of every state in declaration order
     * @param component  the strongly connected component of the start state
     * @param cap        the largest number of cycles the search collects
     */
    private record CycleScope(int startIndex, Map<String, Integer> stateIndex, Set<String> component, int cap) {
    }

    /**
     * @return {@code false} once the search has found more cycles than the cap, {@code true} otherwise
     */
    private static boolean dfsCycles(UnitGraph graph, String current, CycleScope scope, List<String> path,
            Set<String> inPath, List<List<String>> cycles) {
        var start = path.getFirst();
        for (var next : graph.successors(current)) {
            if (next.equals(start)) {
                if (cycles.size() == scope.cap()) {
                    return false;
                }
                var cycle = new ArrayList<>(path);
                cycle.add(start);
                cycles.add(Collections.unmodifiableList(cycle));
            } else {
                var nextIndex = scope.stateIndex().get(next);
                if (nextIndex != null && nextIndex > scope.startIndex() && scope.component().contains(next)
                        && inPath.add(next)) {
                    path.add(next);
                    var withinCap = dfsCycles(graph, next, scope, path, inPath, cycles);
                    path.removeLast();
                    inPath.remove(next);
                    if (!withinCap) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /**
     * Computes the strongly connected components of the unit graph that carry a cycle. The components are found by two
     * passes over the graph, so the cost is linear in its states and edges; a component carries a cycle when it holds
     * more than one state or a state that is its own successor.
     *
     * @param stateIds the states of the unit, in declaration order
     * @param graph    the graph of the unit
     * @return every state that lies on a cycle, mapped to the component it belongs to
     */
    private static Map<String, Set<String>> cyclicComponents(List<String> stateIds, UnitGraph graph) {
        var known = new LinkedHashSet<>(stateIds);
        var finishOrder = finishOrder(stateIds, graph, known);
        var assigned = new HashSet<String>();
        var cyclic = new LinkedHashMap<String, Set<String>>();
        for (var index = finishOrder.size() - 1; index >= 0; index--) {
            var root = finishOrder.get(index);
            if (!assigned.add(root)) {
                continue;
            }
            var component = new LinkedHashSet<String>();
            var queue = new ArrayDeque<String>();
            queue.add(root);
            while (!queue.isEmpty()) {
                var current = queue.poll();
                component.add(current);
                for (var previous : graph.predecessors(current)) {
                    if (known.contains(previous) && assigned.add(previous)) {
                        queue.add(previous);
                    }
                }
            }
            if (component.size() > 1 || graph.successors(root).contains(root)) {
                for (var stateId : component) {
                    cyclic.put(stateId, component);
                }
            }
        }
        return cyclic;
    }

    /**
     * @param stateIds the states of the unit, in declaration order
     * @param graph    the graph of the unit
     * @param known    the states of the unit as a set
     * @return the states in the order a depth-first search over the successor edges finishes them
     */
    private static List<String> finishOrder(List<String> stateIds, UnitGraph graph, Set<String> known) {
        var visited = new HashSet<String>();
        var order = new ArrayList<String>(stateIds.size());
        for (var start : stateIds) {
            if (visited.add(start)) {
                var stack = new ArrayDeque<String>();
                var successors = new ArrayDeque<Iterator<String>>();
                stack.push(start);
                successors.push(successorsIn(graph, start, known).iterator());
                while (!stack.isEmpty()) {
                    var remaining = successors.peek();
                    if (remaining.hasNext()) {
                        var next = remaining.next();
                        if (visited.add(next)) {
                            stack.push(next);
                            successors.push(successorsIn(graph, next, known).iterator());
                        }
                    } else {
                        successors.pop();
                        order.add(stack.pop());
                    }
                }
            }
        }
        return order;
    }

    /**
     * @param graph   the graph of the unit
     * @param stateId a state of the unit
     * @param known   the states of the unit as a set
     * @return the successors of the state that are states of the unit, in declaration order
     */
    private static List<String> successorsIn(UnitGraph graph, String stateId, Set<String> known) {
        return graph.successors(stateId).stream().filter(known::contains).toList();
    }
}
