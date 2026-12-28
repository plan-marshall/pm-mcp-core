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
import java.util.Arrays;
import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import de.planmarshall.workflow.ast.ConfigCondition;
import de.planmarshall.workflow.ast.LinkSpec;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.SourceLocation;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * Rule 3, configuration reachability: the reachability of every state and every outcome transition of a unit under
 * each combination of the values of the configuration keys its guards name in {@code depends_on_config} (PM-IMPL-5,
 * PM-TEST-3; ADR {@code workflow-verify/056}).
 * <p>
 * A declared link is active under a combination when every key its clause names has the named value; a link without a
 * clause and every transition the engine takes on its own are always active. The check compares values and evaluates
 * no predicate: the guard expression of a link is never read. A state or a transition that no combination reaches is
 * a violation at its line, one that some combinations miss is an advisory that lists them. A state that a combination
 * reaches and leaves without any active transition is a violation too, because the scope would rest there with nothing
 * to choose; the implicit {@code step_out} and the default route of {@code lost} count as a way on. A clause that
 * names a key
 * the closed configuration does not hold, a key whose domain is neither an enumeration nor a boolean, or a value
 * outside the domain is refused, and so is a unit whose keys span more than {@link #COMBINATION_CAP} combinations:
 * such a unit is never checked in part. A key the configuration compiles no default for can be absent, and it is
 * enumerated with that case as one more value, under which no clause on the key holds.
 * <p>
 * Three limits (ADR 056): a transition of a sub-workflow call counts as taken under every combination, the callee is
 * not entered; the path from a state to an exit of the unit is judged on the unconditional graph, so states that lead
 * only to each other under a combination are not refused as long as each has a way on; and the clause is held against
 * no predicate, so a guard whose predicate reads a key the clause leaves out is checked for nothing. At run time the
 * clause decides with the expression of the guard ({@code GuardEvaluator}).
 */
final class ConfigReachability {

    /**
     * The largest number of combinations the check enumerates for one unit, {@code 2^8}; a unit whose keys span more
     * is refused by name (ADR 056).
     */
    static final int COMBINATION_CAP = 1 << 8;

    /**
     * Stands for a key without a value in a combination. No clause can name it: the grammar's value is an identifier.
     */
    static final String UNSET = "(unset)";

    private final WorkflowDefinition definition;

    private final ConfigKeyRegistry configKeys;

    private final Set<String> exemptStates;

    private final List<Violation> violations;

    private final List<Violation> advisories;

    private ConfigReachability(WorkflowDefinition definition, ConfigKeyRegistry configKeys, Set<String> exemptStates,
            List<Violation> violations, List<Violation> advisories) {
        this.definition = definition;
        this.configKeys = configKeys;
        this.exemptStates = exemptStates;
        this.violations = violations;
        this.advisories = advisories;
    }

    /**
     * Runs the check over one unit. A unit none of whose guards carries the clause is left alone.
     *
     * @param definition   the unit
     * @param configKeys   the keys of the closed configuration with the values a clause may name
     * @param graph        the unconditional graph of the unit; a state it does not reach is reported by graph
     *                     reachability and not again here
     * @param exemptStates the states that count as reachable from every state, the abort terminals
     * @param violations   receives what refuses the unit
     * @param advisories   receives what is reported without refusing it
     */
    static void check(WorkflowDefinition definition, ConfigKeyRegistry configKeys, UnitGraph graph,
            Set<String> exemptStates, List<Violation> violations, List<Violation> advisories) {
        new ConfigReachability(definition, configKeys, exemptStates, violations, advisories).run(graph);
    }

    private void run(UnitGraph graph) {
        var domains = domains();
        if (domains.isEmpty()) {
            return;
        }
        var combinations = combinations(domains.orElseThrow());
        if (combinations.isEmpty()) {
            return;
        }
        report(reach(combinations), combinations, graph.forwardClosure(Set.copyOf(definition.startingStates())));
    }

    /**
     * Reads the domain of every key the unit's clauses name, in the order of their first use.
     *
     * @return the values of each key; empty when a clause was refused, so that nothing is enumerated
     */
    private Optional<Map<String, List<String>>> domains() {
        var domains = new LinkedHashMap<String, List<String>>();
        var refused = false;
        for (var state : definition.states().values()) {
            for (var link : UnitGraph.declaredLinks(state.behavior())) {
                for (var condition : conditionsOf(link)) {
                    refused |= !bind(state, link, condition, domains);
                }
            }
        }
        return refused ? Optional.empty() : Optional.of(domains);
    }

    private static List<ConfigCondition> conditionsOf(LinkSpec link) {
        var guard = link.guard();
        return guard == null ? List.of() : guard.dependsOnConfig();
    }

    /** Binds one entry of a clause to its key; {@code false} when the entry is refused. */
    private boolean bind(StateNode state, LinkSpec link, ConfigCondition condition,
            Map<String, List<String>> domains) {
        var key = configKeys.find(condition.key());
        String defect;
        if (key.isEmpty()) {
            defect = "which the closed configuration does not hold";
        } else if (key.get().guardValues().isEmpty()) {
            defect = "whose domain is neither an enumeration nor a boolean, so its values cannot be enumerated";
        } else if (!key.get().guardValues().contains(condition.value())) {
            defect = "with the value '%s', which its domain %s does not hold"
                    .formatted(condition.value(), key.get().guardValues());
        } else {
            domains.putIfAbsent(condition.key(), valuesOf(key.get()));
            return true;
        }
        violations.add(violation(VerificationRule.CONFIG_KEY_BINDING, state.id(), link.location(),
                "the depends_on_config clause of the link '%s' names the key '%s', %s"
                        .formatted(link.idPattern(), condition.key(), defect)));
        return false;
    }

    /**
     * The values a key is enumerated with: the ones a clause may name, and {@link #UNSET} for a key the configuration
     * compiles no default for, because such a key can be absent and no clause on it holds then.
     */
    private static List<String> valuesOf(ConfigKeyRegistry.ConfigKey key) {
        if (key.compiledDefault()) {
            return key.guardValues();
        }
        var values = new ArrayList<>(key.guardValues());
        values.add(UNSET);
        return List.copyOf(values);
    }

    /**
     * Enumerates every combination of the values of the keys, the first key varying slowest.
     *
     * @return the combinations; empty when the unit declares no key, or more combinations than the cap, which is
     *         refused here
     */
    private List<Map<String, String>> combinations(Map<String, List<String>> domains) {
        if (domains.isEmpty()) {
            return List.of();
        }
        var count = 1L;
        for (var values : domains.values()) {
            count = Math.min(count * values.size(), Integer.MAX_VALUE);
        }
        if (count > COMBINATION_CAP) {
            violations.add(violation(VerificationRule.REACHABILITY, unitStateId(), definition.location(),
                    "the unit '%s' spans %s combinations of the values of its depends_on_config keys %s, more than the %d the verifier enumerates"
                            .formatted(definition.id(), count == Integer.MAX_VALUE ? "at least " + count : count,
                                    domains.keySet(), COMBINATION_CAP)));
            return List.of();
        }
        List<Map<String, String>> combinations = List.of(Map.of());
        for (var domain : domains.entrySet()) {
            var extended = new ArrayList<Map<String, String>>();
            for (var combination : combinations) {
                for (var value : domain.getValue()) {
                    var next = new LinkedHashMap<>(combination);
                    next.put(domain.getKey(), value);
                    extended.add(next);
                }
            }
            combinations = extended;
        }
        return combinations;
    }

    private String unitStateId() {
        return definition.startingStates().stream().findFirst().orElse(definition.id());
    }

    /**
     * What each combination reaches: per state and per transition, the indexes of the combinations that reach it.
     *
     * @param states      the combinations that reach each state
     * @param transitions the combinations under which each transition is taken from a reached state
     */
    private record Reach(Map<String, BitSet> states, Map<OutcomeTransition, BitSet> transitions) {
    }

    private Reach reach(List<Map<String, String>> combinations) {
        var reach = new Reach(new LinkedHashMap<>(), new IdentityHashMap<>());
        for (var index = 0; index < combinations.size(); index++) {
            walk(combinations.get(index), index, reach);
        }
        return reach;
    }

    private void walk(Map<String, String> combination, int index, Reach reach) {
        var seen = new LinkedHashSet<>(definition.startingStates());
        var queue = new ArrayDeque<>(seen);
        while (!queue.isEmpty()) {
            var current = queue.poll();
            reach.states().computeIfAbsent(current, _ -> new BitSet()).set(index);
            var state = definition.states().get(current);
            if (state == null) {
                continue;
            }
            for (var transition : activeTransitions(state, combination)) {
                reach.transitions().computeIfAbsent(transition, _ -> new BitSet()).set(index);
                if (seen.add(transition.targetStateId())) {
                    queue.add(transition.targetStateId());
                }
            }
        }
    }

    private static List<OutcomeTransition> activeTransitions(StateNode state, Map<String, String> combination) {
        var transitions = new ArrayList<>(UnitGraph.engineTransitions(state.behavior()));
        for (var link : UnitGraph.declaredLinks(state.behavior())) {
            if (active(link, combination)) {
                transitions.addAll(link.transitions());
            }
        }
        return transitions;
    }

    /** A link is active when every key its clause names has the named value. */
    private static boolean active(LinkSpec link, Map<String, String> combination) {
        return conditionsOf(link).stream()
                .allMatch(condition -> condition.value().equals(combination.get(condition.key())));
    }

    private void report(Reach reach, List<Map<String, String>> combinations, Set<String> unconditional) {
        for (var state : definition.states().values()) {
            if (!unconditional.contains(state.id()) || exemptStates.contains(state.id())) {
                continue;
            }
            var reached = reach.states().getOrDefault(state.id(), new BitSet());
            judge(reached, combinations, state.id(), state.location(), "the state '%s'".formatted(state.id()));
            if (!reached.isEmpty()) {
                reportTransitions(state, reached, reach, combinations);
                refuseWithoutAWayOn(state, reached, combinations);
            }
        }
    }

    /** Judges every transition of a reached state that fewer combinations take than reach the state. */
    private void reportTransitions(StateNode state, BitSet reached, Reach reach,
            List<Map<String, String>> combinations) {
        for (var transition : UnitGraph.allTransitions(state.behavior())) {
            var taken = reach.transitions().getOrDefault(transition, new BitSet());
            if (!taken.equals(reached)) {
                judge(taken, combinations, state.id(), transition.location(),
                        "the transition '%s' -> '%s' of the state '%s'".formatted(transition.outcomeName(),
                                transition.targetStateId(), state.id()));
            }
        }
    }

    /**
     * Refuses a state that some combination reaching it leaves without an active transition: the scope would rest there
     * with nothing to choose. An implicit exit is a way on, as it is for the exit paths of the unit.
     */
    private void refuseWithoutAWayOn(StateNode state, BitSet reached, List<Map<String, String>> combinations) {
        if (state.behavior() instanceof StateBehavior.TerminalState
                || UnitGraph.hasImplicitExit(definition.scope(), state)) {
            return;
        }
        var stranded = reached.stream().filter(index -> activeTransitions(state, combinations.get(index)).isEmpty())
                .toArray();
        if (stranded.length > 0) {
            violations.add(violation(VerificationRule.REACHABILITY, state.id(), state.location(),
                    "the state '%s' keeps no way on under %d of the %d combinations of the depends_on_config values that reach it: %s"
                            .formatted(state.id(), stranded.length, reached.cardinality(), Arrays.stream(stranded)
                                    .mapToObj(index -> text(combinations.get(index)))
                                    .collect(Collectors.joining("; ")))));
        }
    }

    /** Refuses what no combination reaches and reports what some combinations miss, with those combinations. */
    private void judge(BitSet reached, List<Map<String, String>> combinations, String stateId,
            SourceLocation location, String subject) {
        if (reached.isEmpty()) {
            violations.add(violation(VerificationRule.REACHABILITY, stateId, location,
                    "%s is reached under no combination of the values of the depends_on_config keys %s"
                            .formatted(subject, combinations.getFirst().keySet())));
        } else if (reached.cardinality() < combinations.size()) {
            var missed = IntStream.range(0, combinations.size()).filter(index -> !reached.get(index))
                    .mapToObj(index -> text(combinations.get(index))).collect(Collectors.joining("; "));
            advisories.add(violation(VerificationRule.REACHABILITY, stateId, location,
                    "%s is not reached under %d of %d combinations of the depends_on_config values: %s"
                            .formatted(subject, combinations.size() - reached.cardinality(), combinations.size(),
                                    missed)));
        }
    }

    private static String text(Map<String, String> combination) {
        return combination.entrySet().stream().map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(Collectors.joining(", "));
    }

    private static Violation violation(VerificationRule rule, String stateId, SourceLocation location,
            String message) {
        return Violation.builder().rule(rule).stateId(stateId).location(location).message(message).build();
    }
}
