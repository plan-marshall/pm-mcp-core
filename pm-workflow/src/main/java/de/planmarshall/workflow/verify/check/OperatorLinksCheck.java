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

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;

import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.verify.EntityKindRegistry;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.Violation;
import de.planmarshall.workflow.verify.WorkflowCatalog;

/**
 * Rule 10: a unit a worker acts in declares no link, and reaches none through a call.
 *
 * @since 0.1
 */
public final class OperatorLinksCheck extends RuleCheck {

    private static final Set<VerificationRule> RULES = Set.of(VerificationRule.OPERATOR_LINKS_APART);

    private final EntityKindRegistry entityKinds;

    private final WorkflowCatalog catalog;

    /**
     * @param entityKinds the registered entity kinds
     * @param catalog     the registered sub-workflow catalog
     */
    public OperatorLinksCheck(EntityKindRegistry entityKinds, WorkflowCatalog catalog) {
        super(10, CheckPart.PLAN, RULES);
        this.entityKinds = entityKinds;
        this.catalog = catalog;
    }

    @Override
    public void check(CheckContext context, Findings findings) {
        checkOperatorLinks(context.definition(), findings);
    }

    /**
     * Rule 10: a declared {@code link} clause is an operator link, admitted in every unit and every scope; a unit a
     * worker acts in (the entity unit of every registered entity kind and the task protocol unit {@code worker-task})
     * renders its links from the entity kind instead and declares none, so a resting link state there would be
     * rendered to a model. Every unit a worker unit reaches through a call is a worker unit too (Rule 4) and is checked
     * with it.
     */
    private void checkOperatorLinks(WorkflowDefinition definition, Findings findings) {
        if (!isWorkerUnit(definition)) {
            return;
        }
        for (var state : definition.states().values()) {
            if (state.behavior() instanceof StateBehavior.InteractiveLinks) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.OPERATOR_LINKS_APART)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the resting link state '%s' declares links in the worker unit '%s'; a model acts only through "
                                .formatted(state.id(), definition.id())
                                + "the links of its task entity, never through a declared link clause")
                        .build());
            } else if (state.behavior() instanceof StateBehavior.SubWorkflowCall call) {
                firstCalleeWithLinks(call.subWorkflowId()).ifPresent(callee -> findings.add(Violation.builder()
                        .rule(VerificationRule.OPERATOR_LINKS_APART)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the sub-workflow '%s' reached by the call of the worker unit '%s' declares links, which a model "
                                .formatted(callee, definition.id())
                                + "never acts through")
                        .build()));
            }
        }
    }

    /**
     * Walks the sub-workflows a call reaches, the callee and every unit it calls in turn. Each unit is visited once, so
     * a call cycle, which Rule 7 refuses, does not loop; an unregistered callee is refused by Rule 6 and contributes
     * nothing.
     *
     * @param calleeId the unit the call names
     * @return the first reached unit, in call order, that declares a resting link state
     */
    private Optional<String> firstCalleeWithLinks(String calleeId) {
        var visited = new HashSet<String>();
        var queue = new ArrayDeque<>(List.of(calleeId));
        while (!queue.isEmpty()) {
            var id = queue.poll();
            var callee = visited.add(id) ? catalog.find(id) : Optional.<WorkflowDefinition>empty();
            if (callee.isPresent() && restsInLinks(callee.get(), queue)) {
                return Optional.of(id);
            }
        }
        return Optional.empty();
    }

    /**
     * @param callee a reached unit
     * @param queue  the units still to visit, which receives every unit the callee calls before its first link state
     * @return whether the callee declares a resting link state
     */
    private static boolean restsInLinks(WorkflowDefinition callee, Queue<String> queue) {
        for (var calleeState : callee.states().values()) {
            switch (calleeState.behavior()) {
                case StateBehavior.InteractiveLinks _ -> {
                    return true;
                }
                case StateBehavior.SubWorkflowCall nested -> queue.add(nested.subWorkflowId());
                default -> {
                    // no declared link and no further call
                }
            }
        }
        return false;
    }

    private boolean isWorkerUnit(WorkflowDefinition definition) {
        return PlanVocabulary.isWorkerUnit(definition, entityKinds);
    }
}
