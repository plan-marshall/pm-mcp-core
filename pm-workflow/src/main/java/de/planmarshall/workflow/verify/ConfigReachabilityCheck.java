/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify;

import java.util.Set;

import de.planmarshall.workflow.verify.check.CheckContext;
import de.planmarshall.workflow.verify.check.CheckPart;
import de.planmarshall.workflow.verify.check.Findings;
import de.planmarshall.workflow.verify.check.RuleCheck;

/**
 * Rule 3, the part on the configuration, as a check of the verifier's list: it runs {@link ConfigReachability} as it
 * is. That class refuses a clause it cannot enumerate under {@link VerificationRule#CONFIG_KEY_BINDING}, a rule of the
 * binding, so this is the one check that reports under a rule of another number than its own.
 */
final class ConfigReachabilityCheck implements RuleCheck {

    private static final Set<VerificationRule> RULES = Set.of(VerificationRule.REACHABILITY,
            VerificationRule.CONFIG_KEY_BINDING);

    private final ConfigKeyRegistry configKeys;

    private final Set<String> exemptStates;

    /**
     * @param configKeys   the keys of the closed configuration with the values a clause may name
     * @param exemptStates the states that count as reachable from every state
     */
    ConfigReachabilityCheck(ConfigKeyRegistry configKeys, Set<String> exemptStates) {
        this.configKeys = configKeys;
        this.exemptStates = exemptStates;
    }

    @Override
    public int specificationRule() {
        return 3;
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
        ConfigReachability.check(context.definition(), configKeys, context.graph(), exemptStates, findings);
    }
}
