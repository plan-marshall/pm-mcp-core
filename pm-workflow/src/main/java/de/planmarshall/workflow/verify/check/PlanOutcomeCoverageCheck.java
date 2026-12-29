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

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.verify.EntityKindRegistry;
import de.planmarshall.workflow.verify.QuestionClassRegistry;
import de.planmarshall.workflow.verify.UnitGraph;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.Violation;
import de.planmarshall.workflow.verify.WorkflowCatalog;

/**
 * Rule 2, the plan part: a model job routes the outcomes of the return evaluation of its entity kind and the reserved
 * outcome {@code lost}, unless the engine routes {@code lost} to the phase's fallback; a question routes the outcomes
 * of its class.
 *
 * @since 0.1
 */
public final class PlanOutcomeCoverageCheck implements RuleCheck {

    private static final Set<VerificationRule> RULES = Set.of(VerificationRule.MODEL_JOB_OUTCOMES,
            VerificationRule.QUESTION_OUTCOMES);

    private final PrimitiveRegistry registry;

    private final EntityKindRegistry entityKinds;

    private final QuestionClassRegistry questionClasses;

    private final WorkflowCatalog catalog;

    /**
     * @param registry        the primitives a unit may name
     * @param entityKinds     the registered entity kinds
     * @param questionClasses the registered question classes
     * @param catalog         the registered sub-workflow catalog
     */
    public PlanOutcomeCoverageCheck(PrimitiveRegistry registry, EntityKindRegistry entityKinds,
            QuestionClassRegistry questionClasses, WorkflowCatalog catalog) {
        this.registry = registry;
        this.entityKinds = entityKinds;
        this.questionClasses = questionClasses;
        this.catalog = catalog;
    }

    @Override
    public int specificationRule() {
        return 2;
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
        var definition = context.definition();
        var defaultLostRoute = PlanVocabulary.routesLostByDefault(definition, catalog);
        for (var state : definition.states().values()) {
            if (state.behavior() instanceof StateBehavior.ModelJob modelJob) {
                coverModelJobOutcomes(state, modelJob, defaultLostRoute, findings);
            } else if (state.behavior() instanceof StateBehavior.QuestionWait question) {
                coverQuestionOutcomes(state, question, findings);
            }
        }
    }

    private void coverModelJobOutcomes(StateNode state, StateBehavior.ModelJob modelJob, boolean defaultLostRoute,
            Findings findings) {
        var entityKindOpt = entityKinds.find(modelJob.entityKind());
        if (entityKindOpt.isEmpty()) {
            return;
        }
        var primitiveOpt = registry.find(entityKindOpt.get().returnEvaluationPrimitiveId());
        if (primitiveOpt.isEmpty()) {
            return;
        }
        var primitive = primitiveOpt.get();
        var wireNames = Units.wireNamesOf(primitive);
        var expectedOutcomes = new LinkedHashSet<>(wireNames);
        expectedOutcomes.add(UnitGraph.LOST_OUTCOME);

        var routed = new HashSet<String>();
        for (var transition : modelJob.transitions()) {
            var outcome = transition.outcomeName();
            if ("asked".equals(outcome)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.MODEL_JOB_OUTCOMES)
                        .stateId(state.id())
                        .location(transition.location())
                        .message("the state '%s' declares the outcome 'asked', which is engine-made".formatted(state.id()))
                        .build());
            } else if (!expectedOutcomes.contains(outcome)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.MODEL_JOB_OUTCOMES)
                        .stateId(state.id())
                        .location(transition.location())
                        .message("the state '%s' routes the outcome '%s', which the return-evaluation primitive '%s' does not have"
                                .formatted(state.id(), outcome, primitive.id()))
                        .build());
            } else if (!routed.add(outcome)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.MODEL_JOB_OUTCOMES)
                        .stateId(state.id())
                        .location(transition.location())
                        .message("the state '%s' routes the outcome '%s' twice".formatted(state.id(), outcome))
                        .build());
            }
        }

        for (var expected : wireNames) {
            if (!routed.contains(expected)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.MODEL_JOB_OUTCOMES)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the state '%s' does not route the outcome '%s' of the return-evaluation primitive '%s'"
                                .formatted(state.id(), expected, primitive.id()))
                        .build());
            }
        }

        if (!defaultLostRoute && !routed.contains(UnitGraph.LOST_OUTCOME)) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.MODEL_JOB_OUTCOMES)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the state '%s' does not route the reserved outcome 'lost'".formatted(state.id()))
                    .build());
        }
    }

    private void coverQuestionOutcomes(StateNode state, StateBehavior.QuestionWait question,
            Findings findings) {
        var qcOpt = questionClasses.find(question.questionClass());
        if (qcOpt.isEmpty()) {
            return;
        }
        var qc = qcOpt.get();
        var routed = new HashSet<String>();
        for (var transition : question.transitions()) {
            var outcome = transition.outcomeName();
            if (!qc.outcomes().contains(outcome)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.QUESTION_OUTCOMES)
                        .stateId(state.id())
                        .location(transition.location())
                        .message("the question state '%s' routes the outcome '%s', which the question class '%s' does not have"
                                .formatted(state.id(), outcome, qc.name()))
                        .build());
            } else if (!routed.add(outcome)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.QUESTION_OUTCOMES)
                        .stateId(state.id())
                        .location(transition.location())
                        .message("the question state '%s' routes the outcome '%s' of the question class '%s' twice"
                                .formatted(state.id(), outcome, qc.name()))
                        .build());
            }
        }
        for (var outcome : qc.outcomes()) {
            if (!routed.contains(outcome)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.QUESTION_OUTCOMES)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the question state '%s' does not route the outcome '%s' of the question class '%s'"
                                .formatted(state.id(), outcome, qc.name()))
                        .build());
            }
        }
    }
}
