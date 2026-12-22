/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import java.util.Objects;

/**
 * One {@code provides} conflict over an enabled set: the provided job, the item that already holds it, and the item
 * that would conflict with it (Kits § {@code provides}: One Job, One Item).
 *
 * @param provides the {@code provides} value held twice
 * @param holder   the enabled item that holds it
 * @param other    the switching-on item or second enabled item that conflicts with the holder
 * @since 0.1
 */
public record ProvidesConflict(String provides, String holder, String other) {

    /** The refusal reason of a {@code provides} conflict. */
    public static final String CONFLICT_REASON = ProvidesCheck.PROVIDES_CONFLICT;

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if a component is blank
     */
    public ProvidesConflict {
        if (Objects.requireNonNull(provides, "provides").isBlank()
                || Objects.requireNonNull(holder, "holder").isBlank()
                || Objects.requireNonNull(other, "other").isBlank()) {
            throw new IllegalArgumentException("A provides conflict names its provides and both items");
        }
    }

    /** @return the closed refusal reason, {@code provides_conflict} */
    public String reason() {
        return CONFLICT_REASON;
    }

    /** @return the human-readable refusal naming the other holder */
    public String message() {
        return "%s: the provides '%s' of '%s' is already held by '%s'".formatted(CONFLICT_REASON, provides, other,
                holder);
    }
}
