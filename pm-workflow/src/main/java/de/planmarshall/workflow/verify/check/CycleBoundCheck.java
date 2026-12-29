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

import de.planmarshall.workflow.verify.UnitGraph;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.Violation;

/**
 * Rule 11, the general part: the simple cycles of a unit are bounded. A unit with more of them than
 * {@link UnitGraph#CYCLE_CAP} is refused as a whole instead of being searched to the end (ADR 045).
 *
 * @since 0.1
 */
public final class CycleBoundCheck implements RuleCheck {

    private static final Set<VerificationRule> RULES = Set.of(VerificationRule.CYCLE_AWAITED_EVENT);

    @Override
    public int specificationRule() {
        return 11;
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
        if (context.simpleCycles().isPresent()) {
            return;
        }
        var firstState = definition.states().get(Units.unitStateId(definition));
        findings.add(Violation.builder()
                .rule(VerificationRule.CYCLE_AWAITED_EVENT)
                .stateId(Units.unitStateId(definition))
                .location(firstState != null ? firstState.location() : definition.location())
                .message("the unit '%s' carries more than %d simple cycles, the most Rule 11 enumerates"
                        .formatted(definition.id(), UnitGraph.CYCLE_CAP))
                .build());
    }
}
