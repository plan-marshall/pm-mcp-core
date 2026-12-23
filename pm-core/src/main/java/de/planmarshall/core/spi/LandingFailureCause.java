/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.util.Optional;

/**
 * Why a landing failed, the closed set of causes of the hold {@code landing_failed} (PM-WF-16; State Catalogue
 * § Holds and Their Acts). The set is declared once, here: the wait of a short landing ({@code pm-workflow}) produces
 * its causes from this type and the hold record ({@code pm-runtime}) takes the wire names of its
 * {@code landing_failed} causes from it, so the producer and the record cannot name one cause in two ways.
 *
 * @since 0.1
 */
public enum LandingFailureCause {
    /** The landing was ejected from the merge queue. */
    EJECTED("ejected"),
    /** The landing's pull request was closed without a merge. */
    CLOSED("closed"),
    /** The stall-bounded wait for the merge ended without a verdict. */
    TIMED_OUT("timed_out"),
    /** The landing's merge was cancelled. */
    CANCELLED("cancelled"),
    /** The merge of the landing was refused. */
    REFUSED_MERGE("refused_merge"),
    /** The push of the landing was refused. */
    REFUSED_PUSH("refused_push");

    private final String wireName;

    LandingFailureCause(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the cause in a record and in a hold */
    public String wireName() {
        return wireName;
    }

    /**
     * @param wireName the name of a cause in a record
     * @return the cause of that name, or empty for any other text
     */
    public static Optional<LandingFailureCause> ofWireName(String wireName) {
        for (var cause : values()) {
            if (cause.wireName.equals(wireName)) {
                return Optional.of(cause);
            }
        }
        return Optional.empty();
    }
}
