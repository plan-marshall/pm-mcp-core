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

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.verify.UnitGraph;

/**
 * What every {@link RuleCheck} of one verification reads: the unit, its graph and what the composition settled. The
 * simple cycles of the unit are searched once, for every check that reads them.
 *
 * @since 0.1
 */
public final class CheckContext {

    private final WorkflowDefinition definition;

    private final UnitGraph graph;

    private final Map<String, Set<String>> settledByPrune;

    private final @Nullable List<List<String>> simpleCycles;

    /**
     * @param definition     the parsed unit
     * @param graph          the graph of the unit
     * @param settledByPrune by state id, the outcomes of an auto or job state that a prune record of the composition
     *                       settles; empty for a unit no composition pruned
     * @throws NullPointerException if an argument is {@code null}
     */
    public CheckContext(WorkflowDefinition definition, UnitGraph graph, Map<String, Set<String>> settledByPrune) {
        this.definition = Objects.requireNonNull(definition, "definition");
        this.graph = Objects.requireNonNull(graph, "graph");
        this.settledByPrune = Objects.requireNonNull(settledByPrune, "settledByPrune");
        this.simpleCycles = UnitGraph.findSimpleCycles(definition).orElse(null);
    }

    /** @return the parsed unit */
    public WorkflowDefinition definition() {
        return definition;
    }

    /** @return the graph of the unit */
    public UnitGraph graph() {
        return graph;
    }

    /**
     * @param stateId a state of the unit
     * @return the outcomes of the state that a prune record settles; empty when there is none
     */
    public Set<String> settledOutcomes(String stateId) {
        return settledByPrune.getOrDefault(stateId, Set.of());
    }

    /**
     * @return the simple cycles of the unit; empty when it carries more than {@link UnitGraph#CYCLE_CAP}
     */
    public Optional<List<List<String>>> simpleCycles() {
        return Optional.ofNullable(simpleCycles);
    }
}
