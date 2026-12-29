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

import de.planmarshall.workflow.ast.LinkRelation;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.ast.WorkflowScope;
import de.planmarshall.workflow.verify.UnitGraph;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.Violation;

/**
 * Rule 4: a unit a worker acts in holds no model job, routes into none and consults no further role, so a task is a
 * leaf.
 *
 * @since 0.1
 */
public final class LeafTaskCheck extends RuleCheck {

    private static final Set<VerificationRule> RULES = Set.of(VerificationRule.LEAF_TASK_CONSTRAINT);

    /** Creates the check. */
    public LeafTaskCheck() {
        super(4, CheckPart.PLAN, RULES);
    }

    @Override
    public void check(CheckContext context, Findings findings) {
        var definition = context.definition();
        checkLeafTaskConstraint(definition, findings);
    }

    private static void checkLeafTaskConstraint(WorkflowDefinition definition, Findings findings) {
        boolean isWorkerUnit = definition.scope() == WorkflowScope.ENTITY
                || PlanVocabulary.WORKER_TASK.equals(definition.id());
        boolean isConsultation = definition.id().contains("consult") || "consultation".equals(definition.id());
        if (isWorkerUnit) {
            definition.states().values().forEach(state -> checkWorkerState(definition, state, findings));
        }
        if (isConsultation) {
            definition.states().values().forEach(state -> checkConsultationState(state, findings));
        }
    }

    private static void checkWorkerState(WorkflowDefinition definition, StateNode state, Findings findings) {
        if (state.behavior() instanceof StateBehavior.ModelJob) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.LEAF_TASK_CONSTRAINT)
                    .stateId(state.id())
                    .location(state.location())
                    .message("a worker unit must not contain a model job state")
                    .build());
        }
        for (var link : UnitGraph.declaredLinks(state.behavior())) {
            for (var transition : link.transitions()) {
                var target = definition.states().get(transition.targetStateId());
                if (target != null && target.behavior() instanceof StateBehavior.ModelJob) {
                    findings.add(Violation.builder()
                            .rule(VerificationRule.LEAF_TASK_CONSTRAINT)
                            .stateId(state.id())
                            .location(transition.location())
                            .message("a worker unit link transition must not enter a model job state")
                            .build());
                }
            }
        }
    }

    private static void checkConsultationState(StateNode state, Findings findings) {
        for (var link : UnitGraph.declaredLinks(state.behavior())) {
            if (link.rel() == LinkRelation.CONSULT || link.idPattern().startsWith("consult:")) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.LEAF_TASK_CONSTRAINT)
                        .stateId(state.id())
                        .location(link.location())
                        .message("a consultation task must not offer a consult link")
                        .build());
            }
        }
        if (state.behavior() instanceof StateBehavior.ModelJob modelJob && !modelJob.consultRoles().isEmpty()) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.LEAF_TASK_CONSTRAINT)
                    .stateId(state.id())
                    .location(state.location())
                    .message("a consultation task must not consult further roles")
                    .build());
        }
    }
}
