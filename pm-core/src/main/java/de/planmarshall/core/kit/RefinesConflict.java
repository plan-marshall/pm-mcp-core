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
 * An item that refines another one which is not of a layer above its own (Kits § One Job, One Item).
 *
 * @param item    the refining item
 * @param refined the item that holds the refined {@code provides}
 * @param refines the {@code provides} both name
 * @since 0.1
 */
public record RefinesConflict(String item, String refined, String refines) {

    /** @throws NullPointerException if a component is {@code null} */
    public RefinesConflict {
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(refined, "refined");
        Objects.requireNonNull(refines, "refines");
    }

    /** @return the finding in words, naming both items */
    public String message() {
        return "'%s' refines '%s' of '%s', which is not of a layer above it".formatted(item, refines, refined);
    }
}
