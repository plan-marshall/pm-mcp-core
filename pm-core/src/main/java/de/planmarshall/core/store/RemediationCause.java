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
import java.util.Objects;
import java.util.Optional;

/**
 * The persisted cause of the last remediation entered that no router has routed yet, the status member
 * {@code remediation_cause} of a plan scope (PM-WF-2). The transition that enters a remediation writes it, and the
 * routers of Phase 5 read it and clear it in the transaction that routes. A remediation that ends without a router
 * leaves it set until the next entry writes its own.
 *
 * @since 0.1
 */
public enum RemediationCause {

    /** A deliverable build that did not end {@code succeeded}. */
    DELIVERABLE("deliverable"),

    /** A red or cancelled verify sweep, and every fate of its localisation. */
    SWEEP("sweep"),

    /** A loop-back of the finalize phase. */
    FINALIZE("finalize"),

    /** A dirty tree at the exit barrier of the execute phase. */
    EXIT_BARRIER("exit_barrier"),

    /** A dirty tree at the exit barrier of the land lane. */
    LAND_EXIT("land_exit");

    private final String wireName;

    RemediationCause(String wireName) {
        this.wireName = wireName;
    }

    /** @return the cause as the status document spells it */
    public String wireName() {
        return wireName;
    }

    /**
     * @param wireName a cause as the status document spells it
     * @return the cause; empty for a name outside the closed set
     * @throws NullPointerException if the name is {@code null}
     */
    public static Optional<RemediationCause> fromWireName(String wireName) {
        Objects.requireNonNull(wireName, "wireName");
        return Arrays.stream(values()).filter(cause -> cause.wireName.equals(wireName)).findFirst();
    }
}
