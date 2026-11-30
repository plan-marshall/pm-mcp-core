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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The bounds of the awaiting primitives of one assembly, keyed by primitive group (PM-WF-8).
 * <p>
 * The table is filled through its constructor and by nothing else: whoever assembles the server passes the rows, and a
 * test passes the ones it needs. A second row for one group is refused, so a group's primitives never disagree about
 * where the bound of their wait comes from.
 *
 * @since 0.1
 */
public final class AwaitingBoundsTable {

    private final Map<String, AwaitingBounds> rowsByGroup;

    /**
     * @param rows the rows of the table, one per group
     * @throws NullPointerException if the collection or one of its rows is {@code null}
     * @throws IllegalArgumentException if two rows are for one group
     */
    public AwaitingBoundsTable(Collection<AwaitingBounds> rows) {
        Objects.requireNonNull(rows, "rows");
        var accepted = new LinkedHashMap<String, AwaitingBounds>();
        for (AwaitingBounds row : rows) {
            Objects.requireNonNull(row, "row");
            if (accepted.putIfAbsent(row.group(), row) != null) {
                throw new IllegalArgumentException("the group '" + row.group() + "' has two rows");
            }
        }
        rowsByGroup = Collections.unmodifiableMap(accepted);
    }

    /**
     * @param group the group of a row
     * @return the row of the group; empty when the table holds none
     */
    public Optional<AwaitingBounds> find(String group) {
        return Optional.ofNullable(rowsByGroup.get(group));
    }

    /**
     * @return the groups the table holds a row for, in the order the rows were passed; unmodifiable
     */
    public Set<String> groups() {
        return rowsByGroup.keySet();
    }
}
