/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * The one closed set of decider kinds (Store Schemas § Decision Log, Decider Kind): who took a choice, named by every
 * record that names a decider — the decision log's {@code decider.kind}, an intent record's {@code choices[].decider}
 * and an intent amendment's {@code source}. Each record admits its own subset:
 * <ul>
 * <li>the decision log admits every kind but {@link #FACT}: {@link #DECISION_LOG_SUBSET};</li>
 * <li>an intent choice and an intent amendment admit {@link #OPERATOR}, {@link #ROLE}, {@link #QUORUM} and
 * {@link #FACT}: {@link #INTENT_SUBSET}.</li>
 * </ul>
 * A value outside a record's subset is refused naming it. The old stored names {@code user}, {@code model} and
 * {@code refutation} are no kinds of this set and are read by no reader (ADR core-store/081).
 *
 * @since 0.1
 */
public enum DeciderKind {

    /** The operator: an answer in either client, or on a corrected line the waiver that overrode a gate. */
    OPERATOR("operator"),
    /** A quorum of roles whose votes agreed in the adjudication. */
    QUORUM("quorum"),
    /** A task of a role, by its own judgment. */
    ROLE("role"),
    /** A server rule that compares a measured value with a threshold or applies a fixed rule. */
    SERVER_RULE("server_rule"),
    /** Evidence, not a judgment: what exploring found, an in-triage refutation or premise evidence. */
    FACT("fact");

    /** The kinds the decision log admits: every kind but {@link #FACT}. */
    public static final Set<DeciderKind> DECISION_LOG_SUBSET = Collections
            .unmodifiableSet(EnumSet.complementOf(EnumSet.of(FACT)));

    /** The kinds an intent choice and an intent amendment admit. */
    public static final Set<DeciderKind> INTENT_SUBSET = Set.of(OPERATOR, ROLE, QUORUM, FACT);

    private final String wireName;

    DeciderKind(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the kind in a record */
    public String wireName() {
        return wireName;
    }

    /**
     * @param wireName the name of a kind in a record
     * @return the kind of that name; empty if no kind has it
     */
    public static Optional<DeciderKind> fromWireName(String wireName) {
        return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
    }

    /**
     * Refuses a kind outside the subset a record admits, naming the value.
     *
     * @param subset  the kinds the record admits
     * @param context the record whose subset is checked
     * @return this kind
     * @throws IllegalArgumentException if this kind is not in the subset
     */
    public DeciderKind requireIn(Set<DeciderKind> subset, String context) {
        if (!subset.contains(this)) {
            throw new IllegalArgumentException(
                    "the decider kind '%s' is not admitted for %s".formatted(wireName, context));
        }
        return this;
    }
}
