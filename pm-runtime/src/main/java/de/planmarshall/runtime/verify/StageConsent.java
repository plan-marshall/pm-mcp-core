/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import de.planmarshall.core.config.ConsentKind;

/**
 * The operator's consent as the runner asks it before a stage's job starts (PM-SEC-8, Store Schemas § Consent Before
 * Acting; PM-CLIENT-5): one answer per kind, consulted before every start.
 * <p>
 * The runner starts nothing a consent has not allowed: a refused kind makes its stage {@code not_run} without a start.
 * The gate itself is {@link de.planmarshall.core.config.ConsentGate}, which decides and does not write; this port names
 * only the question the runner needs answered.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface StageConsent {

    /**
     * @param kind the consent kind the start needs
     * @return whether the kind is granted
     */
    boolean granted(ConsentKind kind);

    /** @return the consent that grants every kind, for a caller that has already asked */
    static StageConsent all() {
        return kind -> true;
    }

    /** @return the consent that grants nothing, so no job is started */
    static StageConsent nothing() {
        return kind -> false;
    }
}
