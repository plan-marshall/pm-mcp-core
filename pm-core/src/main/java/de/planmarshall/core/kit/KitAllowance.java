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

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * What the operator states when switching an item on for a level (PM-SKILL-6).
 *
 * @param itemId   the item
 * @param tools    the tools picked from the server's list, which take the place of those recorded before; {@code null}
 *                 where none are stated, which leaves the recorded ones
 * @param replaces the item of the same {@code provides} whose place this one takes at the level, or {@code null}
 * @since 0.1
 */
public record KitAllowance(String itemId, @Nullable Set<String> tools, @Nullable String replaces) {

    /** @throws NullPointerException if the item id is {@code null} */
    public KitAllowance {
        Objects.requireNonNull(itemId, "itemId");
        tools = tools == null ? null : Collections.unmodifiableSet(new LinkedHashSet<>(tools));
    }

    /**
     * @param itemId the item
     * @return the switch-on of the item alone
     */
    public static KitAllowance of(String itemId) {
        return new KitAllowance(itemId, null, null);
    }
}
