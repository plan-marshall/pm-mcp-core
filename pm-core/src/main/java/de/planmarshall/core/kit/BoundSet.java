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

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The set of items a plan bound at its start (PM-SKILL-6): the epic's selection, or the project's whitelist for a plan
 * without an epic, without the items a replacement of that level replaces. A level is checked for one item per job when
 * it changes, never while a plan runs, so a set that breaks the rule is refused here and nothing is chosen.
 *
 * @param items the items, ordered by id
 * @since 0.1
 */
public record BoundSet(List<BoundItem> items) {

    /**
     * @throws NullPointerException     if the items are {@code null}
     * @throws IllegalArgumentException if two items have one id or hold one {@code provides}
     */
    public BoundSet {
        items = Objects.requireNonNull(items, "items").stream()
                .sorted(Comparator.comparing((BoundItem item) -> item.item().id())).toList();
        var ids = new HashSet<String>();
        for (var item : items) {
            if (!ids.add(item.item().id())) {
                throw new IllegalArgumentException("Two bound items have the id '%s'".formatted(item.item().id()));
            }
        }
        var conflicts = ProvidesCheck.check(items.stream().map(BoundItem::item).toList(), Map.of());
        if (!conflicts.isEmpty()) {
            throw new IllegalArgumentException(conflicts.getFirst().message());
        }
    }
}
