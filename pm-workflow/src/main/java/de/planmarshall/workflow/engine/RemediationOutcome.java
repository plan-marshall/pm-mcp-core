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

import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import de.planmarshall.core.spi.OutcomeClass;

/**
 * The domain outcomes of the remediation policy units (Workflow DSL Specification § Remediation Policy Units): the
 * closed set {@code resolved}, {@code waived}, {@code exhausted} and {@code fix_requested}, together with the
 * per-class subset the specification table fixes ({@code remediation.merge-conflict} has no {@code waived} and no
 * {@code fix_requested}; {@code remediation.build-failure} has no {@code waived}; {@code remediation.analysis} has no
 * {@code fix_requested}).
 *
 * @since 0.1
 */
public enum RemediationOutcome {

    /** The failure is settled; a success terminal. */
    RESOLVED("resolved", OutcomeClass.SUCCESS),

    /** An operator waiver settles the failure; a success terminal. */
    WAIVED("waived", OutcomeClass.SUCCESS),

    /** The budgets are spent without a passing run; a failure terminal. */
    EXHAUSTED("exhausted", OutcomeClass.FAILURE),

    /** The failure needs a fix the caller allocates; an unsettled terminal. */
    FIX_REQUESTED("fix_requested", OutcomeClass.UNSETTLED);

    private static final Map<String, Set<RemediationOutcome>> ADMITTED = Map.of(
            "remediation.ci-failure", Set.of(RESOLVED, WAIVED, EXHAUSTED, FIX_REQUESTED),
            "remediation.review-findings", Set.of(RESOLVED, WAIVED, EXHAUSTED, FIX_REQUESTED),
            "remediation.analysis", Set.of(RESOLVED, WAIVED, EXHAUSTED),
            "remediation.build-failure", Set.of(RESOLVED, EXHAUSTED, FIX_REQUESTED),
            "remediation.merge-conflict", Set.of(RESOLVED, EXHAUSTED),
            "remediation.qgate-findings", Set.of(RESOLVED, WAIVED, EXHAUSTED, FIX_REQUESTED));

    private final String wireName;
    private final OutcomeClass outcomeClass;

    RemediationOutcome(String wireName, OutcomeClass outcomeClass) {
        this.wireName = wireName;
        this.outcomeClass = outcomeClass;
    }

    /**
     * @return the name of the outcome in the workflow text
     */
    public String wireName() {
        return wireName;
    }

    /**
     * @return the outcome class of the terminal that reports the outcome
     */
    public OutcomeClass outcomeClass() {
        return outcomeClass;
    }

    /**
     * @param wireName the name in the workflow text
     * @return the outcome of that name; empty when no outcome has it
     */
    public static Optional<RemediationOutcome> fromWireName(String wireName) {
        return Arrays.stream(values()).filter(outcome -> outcome.wireName.equals(wireName)).findFirst();
    }

    /**
     * The outcomes a remediation class admits, as the specification table fixes them.
     *
     * @param unitId the identifier of the remediation unit, for example {@code remediation.ci-failure}
     * @return the admitted outcomes; empty for an identifier that is no remediation policy unit
     */
    public static Optional<Set<RemediationOutcome>> admittedBy(String unitId) {
        var admitted = ADMITTED.get(unitId);
        return admitted == null ? Optional.empty() : Optional.of(admitted);
    }
}
