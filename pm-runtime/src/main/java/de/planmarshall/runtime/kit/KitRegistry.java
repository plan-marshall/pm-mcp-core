/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import de.planmarshall.core.kit.KitItem;

/**
 * The machine's registry as every reader sees it (PM-SKILL-6): the items of the release laid over the recorded
 * document. An item of the release is present without an entry; an entry only switches it off or replaces it. Where a
 * later release ships an item under the id of a registered one, the shipped item stands and the registered one is
 * hidden and reported, so a downloaded text never takes the place of one the release vouches for. A hidden item replaces
 * nothing either, nor does one whose job is no longer the shipped item's: the shipped item is active again.
 *
 * @param document the recorded document
 * @param shipped  the items of the release, in their order
 * @since 0.1
 */
public record KitRegistry(KitRegistryCodec.Document document, List<ShippedItem> shipped) {

    /** What became of an item of the release. */
    public enum ShippedState {

        /** The item can be switched on. */
        ACTIVE,

        /** The operator switched the item off for the machine. */
        SWITCHED_OFF,

        /** A registered item that is available and does the same job takes the item's place on the machine. */
        REPLACED
    }

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the release names an item twice
     */
    public KitRegistry {
        Objects.requireNonNull(document, "document");
        shipped = List.copyOf(Objects.requireNonNull(shipped, "shipped"));
        if (shipped.stream().map(ShippedItem::id).distinct().count() != shipped.size()) {
            throw new IllegalArgumentException("The release ships two items of one id");
        }
    }

    /**
     * @param document the recorded document
     * @param shipped  the items of the release
     * @return the registry
     */
    public static KitRegistry of(KitRegistryCodec.Document document, Collection<ShippedItem> shipped) {
        return new KitRegistry(document, List.copyOf(shipped));
    }

    /** @return the revision of the recorded document */
    public long revision() {
        return document.revision();
    }

    /** @return the registered items by id, the hidden ones included */
    public Map<String, KitItemRecord> registered() {
        return document.items();
    }

    /** @return the items a project or an epic may switch on: the shipped ones first, then the registered ones */
    public List<KitItem> available() {
        var hidden = hiddenByShipped();
        return Stream.concat(
                shipped.stream().filter(item -> stateOf(item.id()) == ShippedState.ACTIVE).map(ShippedItem::item),
                document.items().values().stream()
                        .filter(item -> item.status().usable() && !hidden.contains(item.id()))
                        .map(KitItemRecord::item)).toList();
    }

    /**
     * @param id an item id
     * @return what became of the shipped item of that id; empty if the release ships none
     */
    public Optional<ShippedState> shippedState(String id) {
        return isShipped(id) ? Optional.of(stateOf(id)) : Optional.empty();
    }

    /** @return the registered ids that a shipped item of the same id hides */
    public Set<String> hiddenByShipped() {
        var hidden = new LinkedHashSet<>(document.items().keySet());
        hidden.retainAll(shippedById().keySet());
        return Collections.unmodifiableSet(hidden);
    }

    /**
     * @param id an item id
     * @return whether the release ships an item of that id
     */
    public boolean isShipped(String id) {
        return shippedById().containsKey(id);
    }

    private ShippedState stateOf(String id) {
        var override = document.shipped().get(id);
        if (override == null) {
            return ShippedState.ACTIVE;
        }
        if (override.replacement() == null) {
            return ShippedState.SWITCHED_OFF;
        }
        var replacement = document.items().get(override.replacement());
        return canReplace(replacement, shippedById().get(id)) ? ShippedState.REPLACED : ShippedState.ACTIVE;
    }

    /**
     * @param item     a registered item
     * @param replaced a shipped item
     * @return whether the item can take the place of the shipped one: it is not hidden, can be used and does the same job
     */
    boolean canReplace(KitItemRecord item, ShippedItem replaced) {
        return !isShipped(item.id()) && item.status().usable() && item.provides() != null
                && item.provides().equals(replaced.item().provides());
    }

    private Map<String, ShippedItem> shippedById() {
        var byId = new LinkedHashMap<String, ShippedItem>();
        shipped.forEach(item -> byId.put(item.id(), item));
        return byId;
    }
}
