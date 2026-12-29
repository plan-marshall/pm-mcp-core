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

import java.util.Optional;

import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.core.spi.PrimitiveOutcome;
import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.workflow.ast.LinkAction;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.verify.EntityKindRegistry;
import de.planmarshall.workflow.verify.UnitGraph;
import de.planmarshall.workflow.verify.WorkflowCatalog;

/**
 * Derives the class of the outcome of a transition for the two checks of Rule 9.
 *
 * @since 0.1
 */
final class OutcomeClasses {

    private final PrimitiveRegistry registry;

    private final EntityKindRegistry entityKinds;

    private final WorkflowCatalog catalog;

    OutcomeClasses(PrimitiveRegistry registry, EntityKindRegistry entityKinds, WorkflowCatalog catalog) {
        this.registry = registry;
        this.entityKinds = entityKinds;
        this.catalog = catalog;
    }

    /**
     * Derives the class of the outcome a transition is declared on: from the primitive of an auto, job or link state,
     * from the return evaluation of the entity kind of a model job, from the terminals of the callee of a call.
     *
     * @param state      the state that declares the transition
     * @param transition the transition
     * @return the class of its outcome; empty when it cannot be established
     */
    Optional<OutcomeClass> outcomeClassOf(StateNode state, OutcomeTransition transition) {
        var outcomeName = transition.outcomeName();
        return switch (state.behavior()) {
            case StateBehavior.AutoStep auto -> ofPrimitive(auto.primitiveId(), outcomeName);
            case StateBehavior.JobStep job -> ofPrimitive(job.primitiveId(), outcomeName);
            case StateBehavior.ModelJob modelJob -> ofModelJob(modelJob, outcomeName);
            case StateBehavior.SubWorkflowCall call -> ofCall(call, outcomeName);
            // The resolution outcomes of a question class carry no outcome class: the specification gives each
            // class its closed outcome set and no class per outcome (Workflow DSL, Question States), and every
            // resolution enters a re-entrant state that decides. A completion on one is therefore refused.
            case StateBehavior.QuestionWait _ -> Optional.empty();
            case StateBehavior.InteractiveLinks _ -> ofLink(state, transition);
            case StateBehavior.TerminalState _ -> Optional.empty();
        };
    }

    private Optional<OutcomeClass> ofPrimitive(String primitiveId, String outcomeName) {
        var primitive = registry.find(primitiveId);
        if (primitive.isPresent()) {
            for (PrimitiveOutcome outcome : primitive.get().outcomeType().getEnumConstants()) {
                if (outcome.wireName().equals(outcomeName)) {
                    return Optional.of(outcome.outcomeClass());
                }
            }
        }
        return Optional.empty();
    }

    private Optional<OutcomeClass> ofModelJob(StateBehavior.ModelJob modelJob, String outcomeName) {
        if (UnitGraph.LOST_OUTCOME.equals(outcomeName)) {
            return Optional.of(OutcomeClass.INDETERMINATE);
        }
        return entityKinds.find(modelJob.entityKind())
                .flatMap(entityKind -> ofPrimitive(entityKind.returnEvaluationPrimitiveId(), outcomeName));
    }

    private Optional<OutcomeClass> ofCall(StateBehavior.SubWorkflowCall call, String outcomeName) {
        if (Units.STEPPED_OUT.equals(outcomeName)) {
            return Optional.of(OutcomeClass.STEPPED_OUT);
        }
        var callee = catalog.find(call.subWorkflowId());
        if (callee.isPresent()) {
            for (var calleeState : callee.get().states().values()) {
                var calleeOutcome = calleeState.terminalOutcome();
                if (calleeOutcome != null && calleeOutcome.id().equals(outcomeName)) {
                    return Optional.of(calleeOutcome.outcomeClass());
                }
            }
        }
        return Optional.empty();
    }

    private Optional<OutcomeClass> ofLink(StateNode state, OutcomeTransition transition) {
        for (var link : UnitGraph.declaredLinks(state.behavior())) {
            if (link.transitions().contains(transition)
                    && link.action() instanceof LinkAction.ExecutePrimitive(var primitiveId)) {
                var outcomeClass = ofPrimitive(primitiveId, transition.outcomeName());
                if (outcomeClass.isPresent()) {
                    return outcomeClass;
                }
            }
        }
        return Optional.empty();
    }
}
