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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import lombok.experimental.UtilityClass;

/**
 * Orders the items of a kit by layer and refine relation (Kits § General Practices and Reference Material, The Match
 * Rule): the layer {@code general} first, then the ecosystem layer, then the technology layer, with a refining item
 * after the item it refines.
 *
 * @since 0.1
 */
@UtilityClass
public class KitOrder {

    /**
     * Orders the given items general first, then ecosystem, then technology; an item whose {@code refines} names the
     * {@code provides} of an item in the set follows that item.
     *
     * @param items the items to order
     * @return the ordered items
     * @throws IllegalArgumentException if two items share an id, or the layer and refine constraints form a cycle
     */
    public static List<KitItem> order(Collection<KitItem> items) {
        Objects.requireNonNull(items, "items");
        var byId = index(items);
        var prerequisites = prerequisites(byId);
        var dependents = dependents(prerequisites);
        var ordered = sort(byId, prerequisites, dependents);
        if (ordered.size() != byId.size()) {
            throw new IllegalArgumentException("The layer and refine constraints of the kit items form a cycle");
        }
        return Collections.unmodifiableList(ordered);
    }

    private static Map<String, KitItem> index(Collection<KitItem> items) {
        var byId = new TreeMap<String, KitItem>();
        for (var item : items) {
            Objects.requireNonNull(item, "item");
            if (byId.put(item.id(), item) != null) {
                throw new IllegalArgumentException("Two kit items name the id '%s'".formatted(item.id()));
            }
        }
        return byId;
    }

    private static Map<String, Set<String>> prerequisites(Map<String, KitItem> byId) {
        var prerequisites = new LinkedHashMap<String, Set<String>>();
        for (var id : byId.keySet()) {
            prerequisites.put(id, new LinkedHashSet<>());
        }
        addLayerOrder(byId, prerequisites);
        addRefineOrder(byId, prerequisites);
        return prerequisites;
    }

    private static Map<String, Set<String>> dependents(Map<String, Set<String>> prerequisites) {
        var dependents = new LinkedHashMap<String, Set<String>>();
        prerequisites.keySet().forEach(id -> dependents.put(id, new TreeSet<>()));
        for (var entry : prerequisites.entrySet()) {
            for (var prerequisite : entry.getValue()) {
                dependents.get(prerequisite).add(entry.getKey());
            }
        }
        return dependents;
    }

    private static List<KitItem> sort(Map<String, KitItem> byId, Map<String, Set<String>> prerequisites,
            Map<String, Set<String>> dependents) {
        var ready = new PriorityQueue<>(Comparator.comparingInt((String id) -> byId.get(id).layer().ordinal())
                .thenComparing(Comparator.naturalOrder()));
        prerequisites.forEach((id, required) -> {
            if (required.isEmpty()) {
                ready.add(id);
            }
        });
        var ordered = new ArrayList<KitItem>(byId.size());
        while (!ready.isEmpty()) {
            var id = ready.poll();
            ordered.add(byId.get(id));
            for (var dependent : dependents.get(id)) {
                var remaining = prerequisites.get(dependent);
                remaining.remove(id);
                if (remaining.isEmpty()) {
                    ready.add(dependent);
                }
            }
        }
        return ordered;
    }

    private static void addLayerOrder(Map<String, KitItem> byId, Map<String, Set<String>> prerequisites) {
        for (var item : byId.values()) {
            for (var candidate : byId.values()) {
                if (!item.id().equals(candidate.id())
                        && candidate.layer().ordinal() < item.layer().ordinal()) {
                    prerequisites.get(item.id()).add(candidate.id());
                }
            }
        }
    }

    private static void addRefineOrder(Map<String, KitItem> byId, Map<String, Set<String>> prerequisites) {
        var providers = new TreeMap<String, Set<String>>();
        for (var item : byId.values()) {
            item.providesValue()
                    .ifPresent(provides -> providers.computeIfAbsent(provides, key -> new TreeSet<>()).add(item.id()));
        }
        for (var item : byId.values()) {
            item.refinesValue().ifPresent(refined -> providers.getOrDefault(refined, Set.of()).forEach(provider -> {
                if (!provider.equals(item.id())) {
                    prerequisites.get(item.id()).add(provider);
                }
            }));
        }
    }
}
