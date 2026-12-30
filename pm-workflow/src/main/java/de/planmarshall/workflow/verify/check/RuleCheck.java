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

import java.util.Objects;
import java.util.Set;

import de.planmarshall.workflow.verify.VerificationRule;

/**
 * One check of the static verifier: one rule of the specification, or the general or the plan part of one.
 *
 * @since 0.1
 */
public abstract class RuleCheck {

    private final int specificationRule;

    private final CheckPart part;

    private final Set<VerificationRule> rules;

    /**
     * @param specificationRule the number of the rule in the Workflow DSL's Static AST Verification Rules
     * @param part              whether the check holds for every workflow or for a plan
     * @param rules             the rules the check reports its findings under, never empty
     * @throws NullPointerException     if the part or the rules are {@code null}
     * @throws IllegalArgumentException if the rules are empty
     */
    protected RuleCheck(int specificationRule, CheckPart part, Set<VerificationRule> rules) {
        this.specificationRule = specificationRule;
        this.part = Objects.requireNonNull(part, "part");
        this.rules = Set.copyOf(rules);
        if (this.rules.isEmpty()) {
            throw new IllegalArgumentException("a check reports under at least one rule");
        }
    }

    /**
     * @return the number of the rule in the Workflow DSL's Static AST Verification Rules this check implements
     */
    public final int specificationRule() {
        return specificationRule;
    }

    /**
     * @return whether the check holds for every workflow or for a plan
     */
    public final CheckPart part() {
        return part;
    }

    /**
     * @return the rules this check reports its findings under, never empty
     */
    public final Set<VerificationRule> rules() {
        return rules;
    }

    /**
     * Runs the check over one unit. It never stops at the first finding.
     *
     * @param context  the unit with its graph
     * @param findings receives every finding of the check
     */
    public abstract void check(CheckContext context, Findings findings);
}
