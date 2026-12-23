/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.util.Comparator;
import java.util.Objects;

/**
 * One directed dependency edge between two modules of one crawl: the module {@code from} depends on the module
 * {@code to} (PM-EXT-3). The edges of a {@link ModuleCrawl} are ordered by {@code (from, to)}.
 *
 * @param from the module id the edge starts at
 * @param to   the module id the edge points at
 * @since 0.1
 */
public record ModuleEdge(String from, String to) implements Comparable<ModuleEdge> {

    private static final Comparator<ModuleEdge> ORDER = Comparator.comparing(ModuleEdge::from)
            .thenComparing(ModuleEdge::to);

    /**
     * @throws NullPointerException     if a module id is {@code null}
     * @throws IllegalArgumentException if a module id is blank
     */
    public ModuleEdge {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        if (from.isBlank() || to.isBlank()) {
            throw new IllegalArgumentException("A module edge names both of its modules");
        }
    }

    @Override
    public int compareTo(ModuleEdge other) {
        return ORDER.compare(this, other);
    }
}
