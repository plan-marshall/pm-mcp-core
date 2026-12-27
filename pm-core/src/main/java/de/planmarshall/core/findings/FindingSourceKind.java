/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import java.util.Arrays;
import java.util.Optional;

/**
 * The closed kind of producer that filed a finding (member {@code source} of the findings ledger record,
 * PM-IMPL-1), and with the provider id the key a finding source is registered under ({@link FindingSourceKey}).
 * <p>
 * The constants are the closed wire vocabulary of the findings store and name no provider identity: no value names
 * a single code analysis provider or a single forge. A review comment has the one source {@link #REVIEW}, whatever
 * forge it came from, and a finding of {@link #ANALYSIS} or {@link #REVIEW} carries the id of its provider apart in
 * {@code provider} ({@link #carriesProvider()}).
 *
 * @since 0.1
 */
public enum FindingSourceKind {
    /** A code analysis provider, named by its provider id. */
    ANALYSIS("analysis"),
    /** A review comment of a pull request or merge request, named by the provider id of its forge. */
    REVIEW("review"),
    /** A failed CI check; the finding carries its CI failure. */
    CI("ci"),
    /** The self-review of a change. */
    SELF_REVIEW("self_review"),
    /** An architecture gate. */
    ARCH_GATE("arch_gate"),
    /** A compiler diagnostic. */
    COMPILER("compiler"),
    /** A quality gate of a phase; the finding names its phase. */
    QGATE("qgate"),
    /** A security audit. */
    SECURITY_AUDIT("security_audit"),
    /** A code review. */
    CODE_REVIEW("code_review"),
    /** The opt-in mutation step; the finding carries its type in {@code finding_type}. */
    MUTATION("mutation");

    private final String wireName;

    FindingSourceKind(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the value in the findings store */
    public String wireName() {
        return wireName;
    }

    /**
     * @return whether a finding of this source names its provider in {@code provider}: the code analysis provider of
     *         {@link #ANALYSIS}, the forge of {@link #REVIEW}; every other source carries none
     */
    public boolean carriesProvider() {
        return this == ANALYSIS || this == REVIEW;
    }

    /**
     * @param wireName the name of a value in the findings store
     * @return the value of that name; empty if no value has it
     */
    public static Optional<FindingSourceKind> fromWireName(String wireName) {
        return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
    }
}
