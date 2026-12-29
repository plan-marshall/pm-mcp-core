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

import de.planmarshall.workflow.verify.VerificationRule;

/**
 * One check of the static verifier: one rule of the specification, or the general or the plan part of one.
 *
 * @since 0.1
 */
public interface RuleCheck {

    /**
     * @return the number of the rule in the Workflow DSL's Static AST Verification Rules this check implements
     */
    int specificationRule();

    /**
     * @return whether the check holds for every workflow or for a plan
     */
    CheckPart part();

    /**
     * @return the rules this check reports its findings under, never empty
     */
    Set<VerificationRule> rules();

    /**
     * Runs the check over one unit. It never stops at the first finding.
     *
     * @param context  the unit with its graph
     * @param findings receives every finding of the check
     */
    void check(CheckContext context, Findings findings);
}
