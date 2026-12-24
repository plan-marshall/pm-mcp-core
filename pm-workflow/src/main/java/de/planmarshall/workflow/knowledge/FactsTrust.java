/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.knowledge;

/**
 * The port through which the knowledge search learns whether the facts snapshot of a decision held an item marked
 * untrusted (PM-TOOL-3, PM-SEC-1). The assembly supplies it: it reads the snapshot
 * {@code decision-facts/<facts_digest>.toon} of the scope. Every answer but {@link Verdict#TRUSTED} marks the
 * rationale of the decision untrusted.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface FactsTrust {

    /**
     * @param scope       the scope of the decision log, as {@code DecisionLogs.Log#scope()} names it
     * @param factsDigest the digest the decision's evidence names
     * @return what the snapshot says about its items
     */
    Verdict of(String scope, String factsDigest);

    /**
     * What a facts snapshot says about the trust of its items.
     *
     * @since 0.1
     */
    enum Verdict {
        /** The snapshot was read and holds no item marked untrusted. */
        TRUSTED,
        /** The snapshot was read and holds an item marked untrusted. */
        UNTRUSTED,
        /** The snapshot is missing or cannot be read. */
        UNKNOWN
    }
}
