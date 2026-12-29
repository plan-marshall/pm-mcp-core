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

import de.planmarshall.workflow.ast.LinkForm;
import de.planmarshall.workflow.ast.LinkRelation;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.verify.UnitGraph;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.Violation;

/**
 * Rule 12, the general part: no link clause declares a relation the engine owns, and the form of every declared link
 * fits its relation and its parameters.
 *
 * @since 0.1
 */
public final class LinkFormCheck implements RuleCheck {

    private static final Set<VerificationRule> RULES = Set.of(VerificationRule.LINK_COMPATIBILITY);

    @Override
    public int specificationRule() {
        return 12;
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
            checkLinkCompatibility(state, findings);
        }
    }

    /**
     * Rule 12: a relation the engine owns is declared in no link clause, the relation of a link admits its form, a
     * {@code submit} link declares parameters and a {@code noop} link declares none. The relation the engine owns is
     * reported here, first of its link as before the split, and not in the plan part: the order of the findings of
     * one link is kept (ADR 057).
     */
    private static void checkLinkCompatibility(StateNode state, Findings findings) {
        for (var link : UnitGraph.declaredLinks(state.behavior())) {
            if (link.rel() == LinkRelation.CONSULT || link.rel() == LinkRelation.ABORT) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.LINK_COMPATIBILITY)
                        .stateId(state.id())
                        .location(link.location())
                        .message("the relation %s is engine-owned and must not be declared in a link clause"
                                .formatted(link.rel()))
                        .build());
            }
            if (!link.rel().allowedForms().contains(link.form())) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.LINK_COMPATIBILITY)
                        .stateId(state.id())
                        .location(link.location())
                        .message("the link '%s' of relation %s does not admit the form %s"
                                .formatted(link.idPattern(), link.rel(), link.form()))
                        .build());
            }
            if (link.form() == LinkForm.SUBMIT && link.freeParams().isEmpty()) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.LINK_COMPATIBILITY)
                        .stateId(state.id())
                        .location(link.location())
                        .message("the link '%s' has form 'submit' but declares no parameters"
                                .formatted(link.idPattern()))
                        .build());
            }
            if (link.form() == LinkForm.NOOP && !link.freeParams().isEmpty()) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.LINK_COMPATIBILITY)
                        .stateId(state.id())
                        .location(link.location())
                        .message("the link '%s' has form 'noop' but declares parameters"
                                .formatted(link.idPattern()))
                        .build());
            }
        }
    }
}
