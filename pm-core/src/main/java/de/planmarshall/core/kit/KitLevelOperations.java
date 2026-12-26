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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.config.ProjectKit;
import de.planmarshall.core.kit.KitChange.Reason;

/**
 * The operator's changes to a level of the kit as pure transitions (PM-SKILL-6; Kits § The Levels): the whitelist of a
 * project and the selection of an epic have one shape, and each level is changed against what the level above offers.
 * Every value a transition gives is one {@link ProjectKit#from} reads back.
 * <p>
 * An item that is replaced stays switched on and is out of effect while its replacement is on, as on the machine: when
 * the replacement is denied, the replaced item does its job again.
 *
 * @since 0.1
 */
@UtilityClass
public class KitLevelOperations {

    /**
     * Switches an item on.
     *
     * @param kit       the level's recorded value, or the default where it records none
     * @param allowance what the operator states
     * @param offer     what the level above offers
     * @return the changed level, or the first refusal
     */
    public static KitChange allow(ProjectKit kit, KitAllowance allowance, KitOffer offer) {
        var id = allowance.itemId();
        var refusal = unpickable(id, allowance.tools() == null ? Set.of() : allowance.tools(), offer)
                .or(() -> unreplaceable(allowance, offer));
        if (refusal.isPresent()) {
            return refusal.get();
        }
        var changed = switchedOn(kit, allowance);
        var others = new ArrayList<KitItem>();
        for (var item : KitLevel.of(changed, offer).items()) {
            if (!item.id().equals(id)) {
                others.add(item);
            }
        }
        var item = offer.item(id).orElseThrow();
        var conflict = ProvidesCheck.switchOn(others, item, Map.of()).conflictValue();
        if (conflict.isPresent()) {
            return providesConflict(conflict.get());
        }
        others.add(item);
        // A pair that broke the rule before is not this item's fault, and refusing for it would name the wrong one.
        return RefinesCheck.check(others).stream()
                .filter(pair -> pair.item().equals(id) || pair.refined().equals(id)).findFirst()
                .<KitChange>map(KitLevelOperations::refinesInvalid).orElseGet(() -> new KitChange.Changed(changed));
    }

    private static ProjectKit switchedOn(ProjectKit kit, KitAllowance allowance) {
        var id = allowance.itemId();
        var items = new LinkedHashSet<>(kit.items());
        items.add(id);
        var tools = new LinkedHashMap<>(kit.tools());
        if (allowance.tools() != null) {
            tools.put(id, allowance.tools());
        }
        var switchedOff = new LinkedHashSet<>(kit.switchedOff());
        switchedOff.remove(id);
        var replacements = without(kit.replacements(), id);
        if (allowance.replaces() != null) {
            switchedOff.remove(allowance.replaces());
            replacements.put(allowance.replaces(), id);
        }
        return new ProjectKit(items, tools, switchedOff, replacements);
    }

    /**
     * Takes an item out of the chains of replacements. What it replaced is replaced by its own replacement from now on,
     * so no two items ever name the same replacement and a removal brings back one item at most.
     */
    private static Map<String, String> without(Map<String, String> replacements, String id) {
        var successor = replacements.get(id);
        var kept = new LinkedHashMap<String, String>();
        replacements.forEach((replaced, by) -> {
            var next = by.equals(id) ? successor : by;
            if (!replaced.equals(id) && next != null && !next.equals(replaced)) {
                kept.put(replaced, next);
            }
        });
        return kept;
    }

    /** Why the level cannot pick the item with these tools from the offer. */
    private static Optional<KitChange.Refused> unpickable(String id, Set<String> tools, KitOffer offer) {
        var item = offer.item(id).orElse(null);
        if (item == null) {
            return refused(Reason.ITEM_NOT_REGISTERED, "the level above offers no item '%s'".formatted(id));
        }
        if (!offer.hasEcosystemOf(item)) {
            return refused(Reason.ECOSYSTEM_NOT_ON_MACHINE,
                    "the machine does not have the ecosystem of '%s'".formatted(id));
        }
        var offered = offer.tools().getOrDefault(id, Set.of());
        var missing = tools.stream().filter(tool -> !offered.contains(tool) || !ProjectKit.isToolName(tool)).sorted()
                .toList();
        return missing.isEmpty() ? Optional.empty()
                : refused(Reason.TOOL_NOT_OFFERED, "'%s' offers no tool %s".formatted(id, missing));
    }

    private static Optional<KitChange.Refused> unreplaceable(KitAllowance allowance, KitOffer offer) {
        var id = allowance.itemId();
        var replaces = allowance.replaces();
        var job = offer.item(id).flatMap(KitItem::providesValue);
        if (replaces == null || !replaces.equals(id) && job.isPresent()
                && offer.item(replaces).flatMap(KitItem::providesValue).equals(job)) {
            return Optional.empty();
        }
        return refused(Reason.REPLACEMENT_INVALID,
                "'%s' is no other offered item that provides what '%s' provides".formatted(replaces, id));
    }

    private static Optional<KitChange.Refused> refused(Reason reason, String detail) {
        return Optional.of(new KitChange.Refused(reason, detail));
    }

    private static KitChange.Refused providesConflict(ProvidesConflict conflict) {
        return new KitChange.Refused(Reason.PROVIDES_CONFLICT, conflict.message());
    }

    private static KitChange.Refused refinesInvalid(RefinesConflict conflict) {
        return new KitChange.Refused(Reason.REFINES_INVALID, conflict.message());
    }

    /**
     * Removes the level's entry of an item, never the item of a level above. A shipped item is recorded as switched off,
     * so that a later proposal does not offer it as new. An item the level does not have is no error.
     *
     * @param kit    the level's recorded value, or the default where it records none
     * @param itemId the item
     * @param offer  what the level above offers
     * @return the changed level; refused with {@code provides_conflict} where the removal would bring back two items of
     *         one job, which only a document written by hand can hold
     */
    public static KitChange deny(ProjectKit kit, String itemId, KitOffer offer) {
        var items = new LinkedHashSet<>(kit.items());
        items.remove(itemId);
        var tools = new LinkedHashMap<>(kit.tools());
        tools.remove(itemId);
        var switchedOff = new LinkedHashSet<>(kit.switchedOff());
        var replacements = without(kit.replacements(), itemId);
        if (offer.shipped().contains(itemId)) {
            var successor = kit.replacements().get(itemId);
            if (successor == null) {
                switchedOff.add(itemId);
            } else {
                replacements.put(itemId, successor);
            }
        }
        var changed = new ProjectKit(items, tools, switchedOff, replacements);
        var before = conflicts(kit, offer);
        return conflicts(changed, offer).stream().filter(conflict -> !before.contains(conflict)).findFirst()
                .<KitChange>map(KitLevelOperations::providesConflict).orElseGet(() -> new KitChange.Changed(changed));
    }

    private static List<ProvidesConflict> conflicts(ProjectKit kit, KitOffer offer) {
        return ProvidesCheck.check(KitLevel.of(kit, offer).items(), Map.of());
    }

    /**
     * Takes tools of a server back; the server stays switched on, also without a tool.
     *
     * @param kit    the level's recorded value
     * @param itemId the server
     * @param tools  the tools to take back; one that is not allowed is no error
     * @return the changed level
     */
    public static ProjectKit denyTools(ProjectKit kit, String itemId, Set<String> tools) {
        var recorded = kit.tools().get(itemId);
        if (recorded == null) {
            return kit;
        }
        var kept = new LinkedHashSet<>(recorded);
        kept.removeAll(tools);
        var all = new LinkedHashMap<>(kit.tools());
        all.put(itemId, kept);
        return new ProjectKit(kit.items(), all, kit.switchedOff(), kit.replacements());
    }

    /**
     * Holds a whole level against the one above, for a selection that is stated at once and when an item, a label or
     * the vocabulary changes.
     *
     * @param kit   the level's value
     * @param offer what the level above offers
     * @return the first refusal; empty where the level picks only from the offer and keeps its rules
     */
    public static Optional<KitChange.Refused> check(ProjectKit kit, KitOffer offer) {
        for (var id : kit.items()) {
            var refusal = unpickable(id, kit.tools().getOrDefault(id, Set.of()), offer);
            if (refusal.isPresent()) {
                return refusal;
            }
        }
        return conflicts(kit, offer).stream().findFirst().map(KitLevelOperations::providesConflict)
                .or(() -> RefinesCheck.check(KitLevel.of(kit, offer).items()).stream().findFirst()
                        .map(KitLevelOperations::refinesInvalid));
    }
}
