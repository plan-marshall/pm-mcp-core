/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.dialect;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;


import lombok.experimental.UtilityClass;

import de.cuioss.workflow.dsl.ParseRules;
import de.planmarshall.workflow.dsl.RefusalRule;

/**
 * The rule ids of the plan dialect's own findings and the table that turns a rule id of the shared core into the
 * {@link RefusalRule} a caller of the product sees (PM-IMPL-5).
 * <p>
 * A finding of the dialect carries the id {@code plan.<rule>}, where {@code <rule>} is the refusal rule in lower case
 * with hyphens. A finding of the core's parser carries one of the ids of {@link ParseRules}. Outwards both are named
 * by the refusal rule of the product, so no caller learns a rule id of the core. The two rules for another format,
 * {@link #FORMAT_OUTDATED} and {@link #FORMAT_NEWER}, have no {@link RefusalRule} of their own:
 * {@link #refusalRule(String)} returns empty for them, {@link PlanUnitReader} reports them as {@code STRUCTURE}, and
 * {@code PlanUnitReader.refusingRule} names the dialect's rule id.
 *
 * @since 0.1
 */
@UtilityClass
public class PlanRules {

    private static final String PREFIX = "plan.";

    /** The rule id of a finding for a unit whose format is older than the one the core reads. */
    public static final String FORMAT_OUTDATED = PREFIX + "format-outdated";

    /** The rule id of a finding for a unit whose format is newer than the one the core reads. */
    public static final String FORMAT_NEWER = PREFIX + "format-newer";

    private static final Map<String, RefusalRule> CORE_RULES = Map.of(
            ParseRules.SIZE, RefusalRule.FRONTMATTER,
            ParseRules.FRONTMATTER, RefusalRule.FRONTMATTER,
            ParseRules.STRUCTURE, RefusalRule.STRUCTURE,
            ParseRules.FORMAT_VERSION, RefusalRule.STRUCTURE,
            ParseRules.MISSING_SCOPE, RefusalRule.MISSING_SCOPE,
            ParseRules.UNKNOWN_WORD, RefusalRule.STRUCTURE,
            ParseRules.RESERVED_WORD, RefusalRule.RESERVED_KEYWORD,
            ParseRules.DUPLICATE_ID, RefusalRule.DUPLICATE_ID,
            ParseRules.CLAUSE_PLACE, RefusalRule.STRUCTURE,
            ParseRules.ATOM_ALIAS, RefusalRule.STRUCTURE);

    /**
     * Names the rule id a finding of the dialect carries for a refusal rule.
     *
     * @param rule the refusal rule of the product
     * @return the rule id, {@code plan.} followed by the rule in lower case with hyphens
     */
    public static String of(RefusalRule rule) {
        return PREFIX + rule.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    /**
     * Finds the refusal rule of the product a rule id stands for. The format rules {@value #FORMAT_OUTDATED} and
     * {@value #FORMAT_NEWER} have no refusal rule of their own, so both return empty.
     *
     * @param rule a rule id of the dialect or of the core's parser
     * @return the refusal rule, or empty for an id neither of them gives, among them {@value #FORMAT_OUTDATED} and
     *         {@value #FORMAT_NEWER}
     */
    public static Optional<RefusalRule> refusalRule(String rule) {
        for (var candidate : RefusalRule.values()) {
            if (of(candidate).equals(rule)) {
                return Optional.of(candidate);
            }
        }
        return Optional.ofNullable(CORE_RULES.get(rule));
    }
}
