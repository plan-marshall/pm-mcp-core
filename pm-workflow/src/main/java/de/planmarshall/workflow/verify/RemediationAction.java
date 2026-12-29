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

import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The closed action set of the remediation policy units (Workflow DSL Specification § Remediation Policy Units): the
 * values a unit's {@code actions} input binds and a decision task may choose. {@code retry} carries the closed reasons
 * {@link #RETRY_REASONS}, {@code fix} changes code or artifact, {@code loop_back} is the Phase 5 remediation form of a
 * fix and {@code request_waiver} asks the operator while the failing gate is on the closed waivable list.
 * <p>
 * The per-class admission table is the one of the specification's Remediation Policy Units table: a merge conflict is
 * never waivable and a build failure is not waivable either, so {@code request_waiver} is offered by no class that has
 * no waivable gate.
 *
 * @since 0.1
 */
public enum RemediationAction {

    /** Re-run the failed step without changing code; the reason is one of {@link #RETRY_REASONS}. */
    RETRY("retry"),

    /** Change code or artifact and re-verify. */
    FIX("fix"),

    /** The fix runs as Phase 5 remediation tasks in the caller. */
    LOOP_BACK("loop_back"),

    /** Ask the operator for a waiver of the failing gate. */
    REQUEST_WAIVER("request_waiver");

    /** The closed set of reasons a {@code retry} carries. */
    public static final Set<String> RETRY_REASONS = Set.of("flaky", "infra", "timeout");

    /** The actions a unit's {@code actions} input may bind: the three remedies, never {@code request_waiver}. */
    public static final Set<String> BINDABLE = Set.of("retry", "fix", "loop_back");

    private static final Map<String, Set<RemediationAction>> ADMITTED = Map.of(
            "remediation.ci-failure", Set.of(RETRY, FIX, LOOP_BACK, REQUEST_WAIVER),
            "remediation.review-findings", Set.of(RETRY, FIX, LOOP_BACK, REQUEST_WAIVER),
            "remediation.analysis", Set.of(RETRY, FIX, REQUEST_WAIVER),
            "remediation.build-failure", Set.of(RETRY, FIX),
            "remediation.merge-conflict", Set.of(RETRY, FIX),
            "remediation.qgate-findings", Set.of(FIX, REQUEST_WAIVER));

    private final String wireName;

    RemediationAction(String wireName) {
        this.wireName = wireName;
    }

    /**
     * @return the name of the action in the workflow text
     */
    public String wireName() {
        return wireName;
    }

    /**
     * @param wireName the name in the workflow text
     * @return the action of that name; empty when no action has it
     */
    public static Optional<RemediationAction> fromWireName(String wireName) {
        return Arrays.stream(values()).filter(action -> action.wireName.equals(wireName)).findFirst();
    }

    /** @return the identifiers of the remediation units the table names */
    public static Set<String> units() {
        return ADMITTED.keySet();
    }

    /**
     * The actions a remediation class admits, as the specification's table fixes them.
     *
     * @param unitId the identifier of the remediation unit, for example {@code remediation.ci-failure}
     * @return the actions the class admits; empty for an identifier that is no remediation policy unit
     */
    public static Optional<Set<RemediationAction>> admittedBy(String unitId) {
        var admitted = ADMITTED.get(unitId);
        return admitted == null ? Optional.empty() : Optional.of(admitted);
    }

    /**
     * @param unitId the identifier of the remediation unit
     * @param reason the reason of a retry
     * @return whether the reason lies in the closed retry reason set
     */
    public static boolean isRetryReason(String reason) {
        return RETRY_REASONS.contains(reason);
    }
}
