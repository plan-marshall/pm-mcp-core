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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import lombok.experimental.UtilityClass;

/**
 * The {@code provides} check over an enabled set (Kits § {@code provides}: One Job, One Item): each {@code provides}
 * value is held by at most one enabled item.
 * <p>
 * Switching on an item whose {@code provides} another enabled item holds is refused with {@code provides_conflict}
 * naming the other holder, unless the new item replaces the holder for that level. A replacement is a map from the
 * replaced item's id (a shipped item included) to the replacing item's id; the replaced item no longer holds its
 * {@code provides} at that level. The check runs over the whole enabled set again whenever a vocabulary or an item
 * changes. Items without {@code provides} and an item's {@code refines} never enter a conflict.
 *
 * @since 0.1
 */
@UtilityClass
public class ProvidesCheck {

    /** The refusal reason of a {@code provides} conflict. */
    public static final String PROVIDES_CONFLICT = "provides_conflict";

    /**
     * Re-checks a whole enabled set: every item whose id is a replacement key for this level is dropped, then every
     * remaining pair of items holding one {@code provides} is reported.
     *
     * @param enabled      the enabled items of the level
     * @param replacements the replacements of the level, from replaced item id to replacing item id
     * @return every conflict, in item-id order; empty when every {@code provides} is held at most once
     */
    public static List<ProvidesConflict> check(Collection<KitItem> enabled, Map<String, String> replacements) {
        Objects.requireNonNull(enabled, "enabled");
        Objects.requireNonNull(replacements, "replacements");
        var effective = new TreeMap<String, KitItem>();
        for (var item : enabled) {
            Objects.requireNonNull(item, "item");
            if (!replacements.containsKey(item.id())) {
                effective.putIfAbsent(item.id(), item);
            }
        }
        return conflicts(effective.values());
    }

    /**
     * Checks switching one item on over an enabled set.
     *
     * @param enabled      the items currently enabled at the level
     * @param candidate    the item to switch on
     * @param replacements the replacements of the level, from replaced item id to replacing item id
     * @return the allowed verdict, or the refused verdict with {@code provides_conflict} naming the other holder
     */
    public static ProvidesVerdict switchOn(Collection<KitItem> enabled, KitItem candidate,
            Map<String, String> replacements) {
        Objects.requireNonNull(enabled, "enabled");
        Objects.requireNonNull(candidate, "candidate");
        Objects.requireNonNull(replacements, "replacements");
        var provides = candidate.provides();
        if (provides == null || provides.isBlank()) {
            return ProvidesVerdict.allow();
        }
        var holders = new TreeMap<String, KitItem>();
        for (var item : enabled) {
            Objects.requireNonNull(item, "item");
            if (item.id().equals(candidate.id()) || replacements.containsKey(item.id())) {
                continue;
            }
            if (provides.equals(item.provides())) {
                holders.put(item.id(), item);
            }
        }
        if (holders.isEmpty()) {
            return ProvidesVerdict.allow();
        }
        var holder = holders.firstEntry().getKey();
        return ProvidesVerdict.refuse(new ProvidesConflict(provides, holder, candidate.id()));
    }

    private static List<ProvidesConflict> conflicts(Collection<KitItem> items) {
        var byProvides = new LinkedHashMap<String, List<KitItem>>();
        var sorted = new ArrayList<>(items);
        sorted.sort(Comparator.comparing(KitItem::id));
        for (var item : sorted) {
            var provides = item.provides();
            if (provides != null && !provides.isBlank()) {
                byProvides.computeIfAbsent(provides, key -> new ArrayList<>()).add(item);
            }
        }
        var result = new ArrayList<ProvidesConflict>();
        for (var entry : byProvides.entrySet()) {
            var members = entry.getValue();
            for (var index = 1; index < members.size(); index++) {
                result.add(new ProvidesConflict(entry.getKey(), members.getFirst().id(), members.get(index).id()));
            }
        }
        return Collections.unmodifiableList(result);
    }
}
