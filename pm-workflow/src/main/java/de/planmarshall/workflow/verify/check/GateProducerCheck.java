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

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Set;

import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.workflow.ast.LinkAction;
import de.planmarshall.workflow.ast.LinkSpec;
import de.planmarshall.workflow.ast.SourceLocation;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.verify.UnitGraph;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.Violation;

/**
 * Rule 8: every state that requires an artifact is reached only through a state that produces it.
 *
 * @since 0.1
 */
public final class GateProducerCheck implements RuleCheck {

    private static final Set<VerificationRule> RULES = Set.of(VerificationRule.GATE_PRODUCER_COVERAGE);

    private final PrimitiveRegistry registry;

    /**
     * @param registry the primitives a unit may name
     */
    public GateProducerCheck(PrimitiveRegistry registry) {
        this.registry = registry;
    }

    @Override
    public int specificationRule() {
        return 8;
    }

    @Override
    public CheckPart part() {
        return CheckPart.PLAN;
    }

    @Override
    public Set<VerificationRule> rules() {
        return RULES;
    }

    @Override
    public void check(CheckContext context, Findings findings) {
        checkGateProducerCoverage(context.definition(), context.graph(), findings);
    }

    private void checkGateProducerCoverage(WorkflowDefinition definition, UnitGraph graph,
            Findings findings) {
        var producersByArtifact = new HashMap<String, Set<String>>();
        for (var state : definition.states().values()) {
            for (var artifact : producedArtifactsOf(state)) {
                producersByArtifact.computeIfAbsent(artifact, _ -> new LinkedHashSet<>()).add(state.id());
            }
        }

        for (var state : definition.states().values()) {
            for (var artifact : requiredArtifactsOf(state)) {
                checkProducerCoverage(definition, graph, state, state.location(), artifact,
                        producersByArtifact.getOrDefault(artifact, Set.of()), findings);
            }
            for (var link : UnitGraph.declaredLinks(state.behavior())) {
                for (var artifact : requiredArtifactsOf(link)) {
                    checkProducerCoverage(definition, graph, state, link.location(), artifact,
                            producersByArtifact.getOrDefault(artifact, Set.of()), findings);
                }
            }
        }
    }

    private void checkProducerCoverage(WorkflowDefinition definition, UnitGraph graph, StateNode state,
            SourceLocation location, String artifact, Set<String> producers, Findings findings) {
        var reachableWithout = graph.reachableWithoutProducers(definition.startingStates(), producers);
        if (reachableWithout.contains(state.id())) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.GATE_PRODUCER_COVERAGE)
                    .stateId(state.id())
                    .location(location)
                    .message("the state '%s' requires the artifact '%s', but there is a path from %s without a producer"
                            .formatted(state.id(), artifact, Units.startingPoint(definition)))
                    .build());
        }
    }

    private Set<String> producedArtifactsOf(StateNode state) {
        var produced = new LinkedHashSet<String>();
        switch (state.behavior()) {
            case StateBehavior.AutoStep auto ->
                registry.find(auto.primitiveId()).ifPresent(p -> produced.addAll(p.producedArtifacts()));
            case StateBehavior.JobStep job ->
                registry.find(job.primitiveId()).ifPresent(p -> produced.addAll(p.producedArtifacts()));
            default -> {
            }
        }
        var factsId = state.factsPrimitiveId();
        if (factsId != null) {
            registry.find(factsId).ifPresent(p -> produced.addAll(p.producedArtifacts()));
        }
        return produced;
    }

    private Set<String> requiredArtifactsOf(StateNode state) {
        var required = new LinkedHashSet<String>();
        switch (state.behavior()) {
            case StateBehavior.AutoStep auto ->
                registry.find(auto.primitiveId()).ifPresent(p -> required.addAll(p.requiredArtifacts()));
            case StateBehavior.JobStep job ->
                registry.find(job.primitiveId()).ifPresent(p -> required.addAll(p.requiredArtifacts()));
            default -> {
            }
        }
        var factsId = state.factsPrimitiveId();
        if (factsId != null) {
            registry.find(factsId).ifPresent(p -> required.addAll(p.requiredArtifacts()));
        }
        return required;
    }

    private Set<String> requiredArtifactsOf(LinkSpec link) {
        var required = new LinkedHashSet<String>();
        var guard = link.guard();
        if (guard != null) {
            UnitGraph.predicatesOf(guard.expr()).forEach(predId ->
                    registry.find(predId).ifPresent(p -> required.addAll(p.requiredArtifacts())));
        }
        if (link.action() instanceof LinkAction.ExecutePrimitive(var primitiveId)) {
            registry.find(primitiveId).ifPresent(p -> required.addAll(p.requiredArtifacts()));
        }
        return required;
    }
}
