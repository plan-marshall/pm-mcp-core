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
 * The closed type of a finding whose producer declares one (member {@code finding_type} of the findings ledger
 * record, PM-IMPL-1): {@code surviving_mutant} and {@code not_mutated} of the opt-in mutation step, and
 * {@code security_guard_removed} of the security audit.
 *
 * @since 0.1
 */
public enum FindingType {
    /** A surviving mutant of the mutation step. */
    SURVIVING_MUTANT("surviving_mutant"),
    /** A changed method or class no mutation run judged, or a timed-out or excluded mutant of the mutation step. */
    NOT_MUTATED("not_mutated"),
    /** A security guard removed by the change. */
    SECURITY_GUARD_REMOVED("security_guard_removed");

    private final String wireName;

    FindingType(String wireName) {
        this.wireName = wireName;
    }

    /**
     * @return the name of the value in the findings store
     */
    public String wireName() {
        return wireName;
    }

    /**
     * @param wireName the name of a value in the findings store
     * @return the type of that name; empty if no type has it
     */
    public static Optional<FindingType> fromWireName(String wireName) {
        return Arrays.stream(values()).filter(type -> type.wireName.equals(wireName)).findFirst();
    }
}
