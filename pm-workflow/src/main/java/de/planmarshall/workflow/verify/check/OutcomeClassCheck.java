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

import java.util.Set;

import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.verify.EntityKindRegistry;
import de.planmarshall.workflow.verify.UnitGraph;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.Violation;
import de.planmarshall.workflow.verify.WorkflowCatalog;

/**
 * Rule 9, the general part: the class of the outcome a completion is declared on can be established. An outcome
 * without a class admits no completion.
 *
 * @since 0.1
 */
public final class OutcomeClassCheck implements RuleCheck {

    private static final Set<VerificationRule> RULES = Set.of(VerificationRule.STEP_COMPLETION);

    private final OutcomeClasses classes;

    /**
     * @param registry    the primitives a unit may name
     * @param entityKinds the registered entity kinds
     * @param catalog     the registered sub-workflow catalog
     */
    public OutcomeClassCheck(PrimitiveRegistry registry, EntityKindRegistry entityKinds, WorkflowCatalog catalog) {
        this.classes = new OutcomeClasses(registry, entityKinds, catalog);
    }

    @Override
    public int specificationRule() {
        return 9;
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
            for (var transition : UnitGraph.allTransitions(state.behavior())) {
                if (classes.outcomeClassOf(definition, state, transition).isEmpty()) {
                    reportUnknownClass(state, transition, findings);
                }
            }
        }
    }

    private static void reportUnknownClass(StateNode state, OutcomeTransition transition, Findings findings) {
        for (var completion : transition.completions()) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.STEP_COMPLETION)
                    .stateId(state.id())
                    .location(completion.location())
                    .message("the step '%s' is completed on the outcome '%s', whose class cannot be established"
                            .formatted(completion.stepId(), transition.outcomeName()))
                    .build());
        }
    }
}
