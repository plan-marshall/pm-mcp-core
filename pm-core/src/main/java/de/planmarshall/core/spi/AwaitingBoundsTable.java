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

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The bounds of the awaiting primitives, keyed by primitive group (PM-WF-8).
 *
 * @since 0.1
 */
public final class AwaitingBoundsTable {

    private final Map<String, AwaitingBounds> rowsByGroup;

    /**
     * @param rows the rows of the table, one per group
     */
    public AwaitingBoundsTable(Collection<AwaitingBounds> rows) {
        this.rowsByGroup = Map.of();
    }

    /**
     * @param group the group of a row
     * @return the row of the group; empty when the table holds none
     */
    public Optional<AwaitingBounds> find(String group) {
        return Optional.empty();
    }

    /**
     * @return the groups the table holds a row for; unmodifiable
     */
    public Set<String> groups() {
        return rowsByGroup.keySet();
    }
}
