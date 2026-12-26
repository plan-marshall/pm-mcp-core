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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ProjectKit;

/**
 * What one level of the kit has in effect (PM-SKILL-6; Kits § The Levels): the items it switched on that the level
 * above still offers, without those another item replaces there, and per server the tools it allows.
 * <p>
 * The narrowing is computed at every reading and not only when a level changes: an item the operator switched off for
 * the machine is absent from every project, and one the project denied later from every epic, although their own
 * documents still name it.
 *
 * @param items the items in effect, in the order of the offer
 * @param tools per server in effect the allowed tools; a server without an entry has none
 * @since 0.1
 */
public record KitLevel(List<KitItem> items, Map<String, Set<String>> tools) {

    /** @throws NullPointerException if a component is {@code null} */
    public KitLevel {
        items = List.copyOf(Objects.requireNonNull(items, "items"));
        var copy = new LinkedHashMap<String, Set<String>>();
        Objects.requireNonNull(tools, "tools").forEach((server, names) -> copy.put(server,
                Collections.unmodifiableSet(new LinkedHashSet<>(names))));
        tools = Collections.unmodifiableMap(copy);
    }

    /**
     * @param kit   what the level switched on
     * @param offer what the level above offers
     * @return what the level has in effect
     */
    public static KitLevel of(ProjectKit kit, KitOffer offer) {
        var offered = new LinkedHashMap<String, KitItem>();
        offer.items().stream().filter(item -> kit.items().contains(item.id()) && offer.hasEcosystemOf(item))
                .forEach(item -> offered.put(item.id(), item));
        var inEffect = offered.values().stream().filter(item -> !replaced(item, kit.replacements(), offered)).toList();
        var allowed = new LinkedHashMap<String, Set<String>>();
        for (var item : inEffect) {
            var picked = kit.tools().get(item.id());
            if (picked != null) {
                var names = new LinkedHashSet<>(picked);
                names.retainAll(offer.tools().getOrDefault(item.id(), Set.of()));
                allowed.put(item.id(), names);
            }
        }
        return new KitLevel(inEffect, allowed);
    }

    /**
     * Whether an item of the same job takes the item's place. The replacements are followed to the end, because an item
     * in the middle of a chain may be one the level above does not offer now.
     */
    private static boolean replaced(KitItem item, Map<String, String> replacements, Map<String, KitItem> offered) {
        var seen = new HashSet<String>();
        var next = replacements.get(item.id());
        while (next != null && seen.add(next)) {
            var replacement = offered.get(next);
            if (replacement != null && sameJob(replacement, item)) {
                return true;
            }
            next = replacements.get(next);
        }
        return false;
    }

    /** Whether two items do one job; items that name none have no job in common. */
    static boolean sameJob(KitItem item, KitItem other) {
        var job = item.provides();
        return job != null && job.equals(other.provides());
    }

    /**
     * @param selection the epic's recorded selection, or {@code null} where it records none
     * @param project   what the epic's project has in effect
     * @param offer     what the machine offers the project
     * @return what the epic has in effect: without a selection, what the project has
     */
    public static KitLevel ofEpic(@Nullable ProjectKit selection, KitLevel project, KitOffer offer) {
        return selection == null ? project : of(selection, offer.forEpic(project));
    }
}
