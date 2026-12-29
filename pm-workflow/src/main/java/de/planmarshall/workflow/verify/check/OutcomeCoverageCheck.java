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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveOutcome;
import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.SourceLocation;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.verify.UnitGraph;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.Violation;

/**
 * Rule 2, the general part: every auto, job and link state routes each outcome of its primitive exactly once, and
 * routes nothing the primitive does not have. An outcome a prune record of the composition settles counts as routed.
 *
 * @since 0.1
 */
public final class OutcomeCoverageCheck implements RuleCheck {

    private static final Set<VerificationRule> RULES = Set.of(VerificationRule.OUTCOME_COVERAGE);

    private final PrimitiveRegistry registry;

    /**
     * @param registry the primitives a unit may name
     */
    public OutcomeCoverageCheck(PrimitiveRegistry registry) {
        this.registry = registry;
    }

    @Override
    public int specificationRule() {
        return 2;
    }

    @Override
    public CheckPart part() {
        return CheckPart.GENERAL;
    }

    @Override
    public Set<VerificationRule> rules() {
        return RULES;
    }

    @Override
    public void check(CheckContext context, Findings findings) {
        var definition = context.definition();
        for (var state : definition.states().values()) {
            checkOutcomeCoverage(state, context.settledOutcomes(state.id()), findings);
        }
    }

    private void checkOutcomeCoverage(StateNode state, Set<String> settled, Findings findings) {
        switch (state.behavior()) {
            case StateBehavior.AutoStep auto ->
                coverOutcomes(state, auto.primitiveId(), auto.transitions(), settled, state.location(), findings);
            case StateBehavior.JobStep job ->
                coverOutcomes(state, job.primitiveId(), job.transitions(), settled, state.location(), findings);
            case StateBehavior.ModelJob _, StateBehavior.QuestionWait _, StateBehavior.InteractiveLinks _,
                StateBehavior.SubWorkflowCall _, StateBehavior.TerminalState _ -> {
                // a job and a question are covered in the plan part; a call routes outcomes that no primitive of
                // the registry declares
            }
        }
        for (var link : UnitGraph.declaredLinks(state.behavior())) {
            coverOutcomes(state, Units.primitiveOf(link), link.transitions(), Set.of(), link.location(), findings);
        }
    }

    /**
     * Rule 2 over the transitions of one primitive; an outcome in {@code settled} a prune record settles. A routed name
     * that is no outcome of the primitive but the wire name of a reason of one of its outcomes is named as such, still
     * one violation of the rule: a reason is carried as data and never routed. An omitted per-reason edge is never
     * reported, because no reason is an outcome.
     */
    private void coverOutcomes(StateNode state, String primitiveId, List<OutcomeTransition> transitions,
            Set<String> settled, SourceLocation siteLocation, Findings findings) {
        var primitive = registry.find(primitiveId);
        if (primitive.isEmpty()) {
            return;
        }
        var wireNames = Units.wireNamesOf(primitive.get());
        var reasonOutcomes = reasonOutcomesOf(primitive.get());
        var routed = new HashSet<String>();
        for (var transition : transitions) {
            var outcome = transition.outcomeName();
            if (!wireNames.contains(outcome)) {
                var reasonOf = reasonOutcomes.get(outcome);
                findings.add(outcomeViolation(state, transition.location(), reasonOf == null
                        ? "routes the outcome '%s', which the primitive '%s' does not have".formatted(outcome,
                        primitiveId)
                        : ("routes '%s', which is a reason of the outcome '%s' of the primitive '%s': a reason is "
                        + "carried as data and never routed").formatted(outcome, reasonOf, primitiveId)));
            } else if (!routed.add(outcome)) {
                findings.add(outcomeViolation(state, transition.location(),
                        "routes the outcome '%s' of the primitive '%s' twice".formatted(outcome, primitiveId)));
            }
        }
        wireNames.stream().filter(outcome -> !routed.contains(outcome) && !settled.contains(outcome))
                .forEach(outcome -> findings.add(outcomeViolation(state, siteLocation,
                        "does not route the outcome '%s' of the primitive '%s'".formatted(outcome, primitiveId))));
    }

    private static Violation outcomeViolation(StateNode state, SourceLocation location, String detail) {
        return Violation.builder()
                .rule(VerificationRule.OUTCOME_COVERAGE)
                .stateId(state.id())
                .location(location)
                .message("the state '%s' %s".formatted(state.id(), detail))
                .build();
    }

    /**
     * @return by the wire name of each reason an outcome of the primitive declares, the wire name of that outcome; a
     *         reason name two outcomes share maps to the first of them in declaration order
     */
    private static Map<String, String> reasonOutcomesOf(Primitive<?, ?> primitive) {
        var reasonOutcomes = new HashMap<String, String>();
        for (var constant : primitive.outcomeType().getEnumConstants()) {
            var outcome = (PrimitiveOutcome) constant;
            outcome.reasonType().ifPresent(type -> {
                for (var reason : type.getEnumConstants()) {
                    reasonOutcomes.putIfAbsent(reason.wireName(), outcome.wireName());
                }
            });
        }
        return reasonOutcomes;
    }
}
