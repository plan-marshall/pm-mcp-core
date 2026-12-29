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

import java.util.List;
import java.util.Set;

import de.planmarshall.workflow.ast.StateMigration;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.Violation;

/**
 * Rule 5: every state name of an earlier release is a state of the unit or is migrated to one.
 *
 * @since 0.1
 */
public final class ReleasedStateCheck extends RuleCheck {

    private static final Set<VerificationRule> RULES = Set.of(VerificationRule.RELEASED_STATE);

    private final List<String> releasedStates;

    /**
     * @param releasedStates the state names of earlier releases, in the order they are reported
     */
    public ReleasedStateCheck(List<String> releasedStates) {
        super(5, CheckPart.GENERAL, RULES);
        this.releasedStates = releasedStates;
    }

    @Override
    public void check(CheckContext context, Findings findings) {
        checkReleasedStates(context.definition(), findings);
    }

    private void checkReleasedStates(WorkflowDefinition definition, Findings findings) {
        for (var released : releasedStates) {
            var migrations = definition.migrations().stream()
                    .filter(migration -> migration.oldStateId().equals(released)).toList();
            if (definition.states().containsKey(released) || migrations.stream()
                    .anyMatch(migration -> definition.states().containsKey(migration.newStateId()))) {
                continue;
            }
            var location = migrations.stream().findFirst().map(StateMigration::location)
                    .orElse(definition.location());
            var detail = migrations.isEmpty() ? "no migrate declaration names it"
                    : "its migrate declaration targets '%s', which is not a state"
                    .formatted(migrations.getFirst().newStateId());
            findings.add(Violation.builder()
                    .rule(VerificationRule.RELEASED_STATE)
                    .stateId(released)
                    .location(location)
                    .message("the released state '%s' is not a state of the unit and %s".formatted(released, detail))
                    .build());
        }
    }
}
