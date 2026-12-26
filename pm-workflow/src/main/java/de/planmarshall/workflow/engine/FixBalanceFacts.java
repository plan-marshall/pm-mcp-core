/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.FixBalance;
import de.planmarshall.core.findings.RemediationClass;

/**
 * What the next decision task of a remediation unit is told about the unit's previous fix (PM-WF-7; Store Schemas § Fix
 * Attribution and § Fix Size): the findings the fix cleared and introduced, its size, and the size of the plan's change
 * before its first fix and at its present head.
 * <p>
 * The figures inform the decision and decide nothing: no guard, budget or re-planning trigger takes this value.
 *
 * @param round         the last round of the unit's class with a fix commit
 * @param sizeBeforeFix the size of the plan's change before its first fix; {@code null} when it is unknown
 * @param sizeAtLanding the size of the plan's change at its present head; {@code null} when it is unknown
 * @since 0.1
 */
public record FixBalanceFacts(FixBalance.Round round, FixBalance.@Nullable Size sizeBeforeFix,
FixBalance.@Nullable Size sizeAtLanding) {

    private static final String UNIT_PREFIX = "remediation.";

    /** @throws NullPointerException if the round is {@code null} */
    public FixBalanceFacts {
        Objects.requireNonNull(round, "round");
    }

    /**
     * @param unitId  the remediation unit that decides, for example {@code remediation.ci-failure}
     * @param balance the balance of the plan's fixes, read against its present head
     * @return the figures of the last round of the unit's class; empty when no fix of the class landed, because such a
     *         round has no figures
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Optional<FixBalanceFacts> of(String unitId, FixBalance balance) {
        Objects.requireNonNull(unitId, "unitId");
        Objects.requireNonNull(balance, "balance");
        if (!unitId.startsWith(UNIT_PREFIX)) {
            return Optional.empty();
        }
        return RemediationClass.fromWireName(unitId.substring(UNIT_PREFIX.length()))
                .flatMap(unit -> balance.rounds().stream()
                        .filter(round -> round.remediation().remediationClass() == unit)
                        .reduce((earlier, later) -> later.remediation().round() > earlier.remediation().round() ? later
                                : earlier))
                .map(round -> new FixBalanceFacts(round, balance.sizeBeforeFix(), balance.sizeAtLanding()));
    }

    /**
     * @return the figures as the texts the facts of a decision render, in a fixed order; a figure that could not be read
     *         is {@value FixBalance#UNKNOWN}
     */
    public Map<String, String> asFacts() {
        var facts = new LinkedHashMap<String, String>();
        facts.put("previous_fix_round", String.valueOf(round.remediation().round()));
        facts.put("findings_cleared", FixBalance.text(round.findingsCleared()));
        facts.put("findings_introduced", FixBalance.text(round.findingsIntroduced()));
        facts.put("fix_size", FixBalance.text(round.size()));
        facts.put("size_before_fix", FixBalance.text(sizeBeforeFix));
        facts.put("size_at_landing", FixBalance.text(sizeAtLanding));
        facts.put("attribution", FixBalance.ATTRIBUTION_NOTE);
        return Collections.unmodifiableMap(facts);
    }
}
