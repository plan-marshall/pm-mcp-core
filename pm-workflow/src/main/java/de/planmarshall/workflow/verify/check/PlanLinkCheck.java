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
import de.planmarshall.workflow.ast.ParamSpec;
import de.planmarshall.workflow.ast.ParamType;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.verify.EntityKindRegistry;
import de.planmarshall.workflow.verify.UnitGraph;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.Violation;

/**
 * Rule 12, the plan part: the one link of the relation {@code escalate}, and the {@code secret} parameter, which
 * stands only where the operator enters it and nothing keeps it.
 *
 * @since 0.1
 */
public final class PlanLinkCheck implements RuleCheck {

    private static final Set<VerificationRule> RULES = Set.of(VerificationRule.LINK_COMPATIBILITY);

    private final EntityKindRegistry entityKinds;

    /**
     * @param entityKinds the registered entity kinds
     */
    public PlanLinkCheck(EntityKindRegistry entityKinds) {
        this.entityKinds = entityKinds;
    }

    @Override
    public int specificationRule() {
        return 12;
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
        for (var state : definition.states().values()) {
            checkEscalation(state, findings);
            checkSecretParameters(definition, state, findings);
        }
    }

    /** Rule 12: a link of the relation {@code escalate} names {@code request_waiver}. */
    private static void checkEscalation(StateNode state, Findings findings) {
        for (var link : UnitGraph.declaredLinks(state.behavior())) {
            if (link.rel() == LinkRelation.ESCALATE && !"request_waiver".equals(link.idPattern())) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.LINK_COMPATIBILITY)
                        .stateId(state.id())
                        .location(link.location())
                        .message("the link '%s' of relation ESCALATE must name 'request_waiver'"
                                .formatted(link.idPattern()))
                        .build());
            }
        }
    }

    /**
     * Rule 12: a {@code secret} parameter stands only where the operator enters it and nothing keeps it. A link of a
     * worker unit is followed by a model, and a slot is written into the status of the scope, so both are refused.
     */
    private void checkSecretParameters(WorkflowDefinition definition, StateNode state, Findings findings) {
        var fills = state.fills();
        for (var link : UnitGraph.declaredLinks(state.behavior())) {
            for (var param : link.freeParams()) {
                if (!(param.type() instanceof ParamType.Secret)) {
                    continue;
                }
                if (isWorkerUnit(definition)) {
                    findings.add(secretViolation(state, param, "the link '%s' declares the secret parameter '%s', "
                            + "but a model follows the links of the unit '%s'; a secret is entered by the operator only",
                            link.idPattern(), param.name(), definition.id()));
                }
                if (fills != null && fills.fromParam().equals(param.name())) {
                    findings.add(secretViolation(state, param, "the fills clause of '%s' takes the secret parameter "
                            + "'%s' of the link '%s'; a secret is never kept in a slot",
                            state.id(), param.name(), link.idPattern()));
                }
            }
        }
    }

    private static Violation secretViolation(StateNode state, ParamSpec param, String format, Object... arguments) {
        return Violation.builder()
                .rule(VerificationRule.LINK_COMPATIBILITY)
                .stateId(state.id())
                .location(param.location())
                .message(format.formatted(arguments))
                .build();
    }

    private boolean isWorkerUnit(WorkflowDefinition definition) {
        return PlanVocabulary.isWorkerUnit(definition, entityKinds);
    }
}
