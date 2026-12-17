/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

/**
 * The kind of a {@link Hold}: the closed list of State Catalogue § Holds and Their Acts. The kind {@code overdue}
 * is declared here with its causes; its derivation is PLAN-CL-19's and adds no kind.
 *
 * @since 0.1
 */
public enum HoldKind {

    /** A plan or epic whose progress the runtime judged stalled. */
    STALLED("stalled"),

    /** A plan or epic whose stall-watched wait passed its bound (derived by PLAN-CL-19). */
    OVERDUE("overdue"),

    /** A condition whose clearing needs an act of the operator. */
    CONDITION("condition"),

    /** An {@code integrity_breach}, listing every cause it carries. */
    INTEGRITY_HOLD("integrity_hold"),

    /** An item of an epic held after its task closed {@code lost} or ended {@code infeasible}. */
    HELD("held"),

    /** A failed landing of an epic's ledger or of a project's short landing. */
    LANDING_FAILED("landing_failed");

    private final String wireName;

    HoldKind(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the kind in a record */
    public String wireName() {
        return wireName;
    }
}
