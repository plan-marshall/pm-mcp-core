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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.Builder;

/**
 * What a level of the kit may pick from (PM-SKILL-6; Kits § The Levels): for a project the machine's items that are
 * available to it, for an epic the items its project has in effect and the project's own skills.
 *
 * @param items      the items, each once
 * @param tools      per server item the tools the level may allow
 * @param shipped    the ids of the release's items, those the machine switched off included
 * @param own        the ids of the items the project itself brought, which an epic may adopt for itself alone
 * @param ecosystems the machine's ecosystems, {@code general} always among them
 * @since 0.1
 */
@Builder
public record KitOffer(List<KitItem> items, Map<String, Set<String>> tools, Set<String> shipped, Set<String> own,
Set<String> ecosystems) {

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if two items have one id
     */
    public KitOffer {
        items = List.copyOf(Objects.requireNonNull(items, "items"));
        if (items.stream().map(KitItem::id).distinct().count() != items.size()) {
            throw new IllegalArgumentException("Two offered kit items have one id");
        }
        var copy = new LinkedHashMap<String, Set<String>>();
        Objects.requireNonNull(tools, "tools").forEach((server, names) -> copy.put(server,
                Collections.unmodifiableSet(new LinkedHashSet<>(names))));
        tools = Collections.unmodifiableMap(copy);
        shipped = Set.copyOf(Objects.requireNonNull(shipped, "shipped"));
        own = Set.copyOf(Objects.requireNonNull(own, "own"));
        ecosystems = Stream.concat(Stream.of(KitVocabulary.GENERAL),
                        Objects.requireNonNull(ecosystems, "ecosystems").stream())
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * @param id an item id
     * @return the offered item of that id; empty if there is none
     */
    public Optional<KitItem> item(String id) {
        return items.stream().filter(item -> item.id().equals(id)).findFirst();
    }

    /**
     * @param item an item
     * @return whether the machine has the item's ecosystem; an item that names none is of every machine
     */
    public boolean hasEcosystemOf(KitItem item) {
        return item.labels().ecosystemLabel().map(ecosystems::contains).orElse(true);
    }

    /** @return the offer on a machine that has the ecosystem of every item */
    KitOffer withEveryEcosystem() {
        return new KitOffer(items, tools, shipped, own, Stream.concat(ecosystems.stream(),
                items.stream().map(item -> item.labels().ecosystemLabel()).flatMap(Optional::stream))
                .collect(Collectors.toSet()));
    }

    /**
     * Narrows the offer of a project to the one of its epics: what the project has in effect, with the tools it allows,
     * and the project's own skills, which an epic may adopt although the project did not.
     *
     * @param project what the project has in effect
     * @return the offer of an epic of the project
     */
    public KitOffer forEpic(KitLevel project) {
        var chosen = project.items().stream().map(KitItem::id).collect(Collectors.toSet());
        var adoptable = items.stream().filter(item -> own.contains(item.id()) && !chosen.contains(item.id())).toList();
        var offered = new LinkedHashMap<>(project.tools());
        for (var item : adoptable) {
            var names = tools.get(item.id());
            if (names != null) {
                offered.put(item.id(), names);
            }
        }
        return new KitOffer(Stream.concat(project.items().stream(), adoptable.stream()).toList(), offered, shipped, own,
                ecosystems);
    }
}
