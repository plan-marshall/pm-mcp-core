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

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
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
        var changed = switchedOn(kit, allowance, offer);
        return broken(kit, changed, offer).<KitChange>map(Function.identity())
                .orElseGet(() -> new KitChange.Changed(changed));
    }

    private static ProjectKit switchedOn(ProjectKit kit, KitAllowance allowance, KitOffer offer) {
        var id = allowance.itemId();
        var items = new LinkedHashSet<>(kit.items());
        items.add(id);
        var tools = new LinkedHashMap<>(kit.tools());
        if (allowance.tools() != null && offer.tools().containsKey(id)) {
            tools.put(id, allowance.tools());
        }
        var switchedOff = new LinkedHashSet<>(kit.switchedOff());
        switchedOff.remove(id);
        var replaced = allowance.replaces();
        var inEffect = KitLevel.of(new ProjectKit(items, Map.of(), Set.of(), kit.replacements()), offer).items().stream()
                .anyMatch(item -> item.id().equals(id));
        // An item takes its place back from the one in effect or the one it replaces now. A replacement that waits or is
        // not offered keeps its place, and what the item itself replaces stays replaced.
        var replacements = inEffect && (replaced == null || !leadsTo(kit.replacements(), id, replaced))
                ? new LinkedHashMap<>(kit.replacements()) : without(kit.replacements(), id);
        if (replaced != null) {
            switchedOff.remove(replaced);
            replace(replacements, replaced, id, items);
        }
        return new ProjectKit(items, tools, switchedOff, replacements);
    }

    /**
     * Puts the replaced item between the new one and what that one replaces already, so that the removal of the new one
     * brings back the replaced item alone.
     */
    private static void replace(Map<String, String> replacements, String replaced, String by, Set<String> items) {
        if (leadsTo(replacements, replaced, by)) {
            return;
        }
        if (items.contains(replaced)) {
            replacements.replaceAll((_, target) -> target.equals(by) ? replaced : target);
        }
        replacements.put(replaced, by);
    }

    /** Whether the one item is replaced by the other, directly or through others. */
    private static boolean leadsTo(Map<String, String> replacements, String replaced, String by) {
        var seen = new HashSet<String>();
        var next = replacements.get(replaced);
        while (next != null && !next.equals(by) && seen.add(next)) {
            next = replacements.get(next);
        }
        return by.equals(next);
    }

    /**
     * Takes an item out of the chains of replacements. What it replaced is replaced by its own replacement from now on.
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
        return Optional.of(replacementInvalid(id, replaces));
    }

    private static Optional<KitChange.Refused> refused(Reason reason, String detail) {
        return Optional.of(new KitChange.Refused(reason, detail));
    }

    /**
     * The first rule of a level that the change breaks and the value before it did not. A pair that broke a rule before
     * is not this change's fault, and refusing for it would name the wrong item.
     */
    private static Optional<KitChange.Refused> broken(ProjectKit before, ProjectKit after, KitOffer offer) {
        var known = rulesBroken(before, offer);
        return rulesBroken(after, offer).stream().filter(rule -> !known.contains(rule)).findFirst();
    }

    /**
     * The rules a level breaks, of what is in effect now and of what is in effect once the machine has the ecosystem of
     * every item: an item that waits for its ecosystem is switched on and comes back without another operation. A machine
     * that has some of the missing ecosystems is not looked at; {@link #check(ProjectKit, KitOffer)} is asked then.
     */
    private static Set<KitChange.Refused> rulesBroken(ProjectKit kit, KitOffer offer) {
        var broken = new LinkedHashSet<KitChange.Refused>();
        var now = KitLevel.of(kit, offer).items();
        var complete = KitLevel.of(kit, offer.withEveryEcosystem()).items();
        broken.addAll(refusals(Reason.PROVIDES_CONFLICT, providesConflicts(now), providesConflicts(complete)));
        broken.addAll(refusals(Reason.REFINES_INVALID, refinesConflicts(now), refinesConflicts(complete)));
        return broken;
    }

    private static List<String> providesConflicts(List<KitItem> items) {
        return ProvidesCheck.check(items, Map.of()).stream().map(ProvidesConflict::message).toList();
    }

    private static List<String> refinesConflicts(List<KitItem> items) {
        return RefinesCheck.check(items).stream().map(RefinesConflict::message).toList();
    }

    /** The operator does not see an item that waits among those in effect, so the refusal says that one waits. */
    private static List<KitChange.Refused> refusals(Reason reason, List<String> now, List<String> complete) {
        return Stream.concat(now.stream(), complete.stream().filter(conflict -> !now.contains(conflict))
                .map(conflict -> conflict + "; one of the two waits for its ecosystem"))
                .map(detail -> new KitChange.Refused(reason, detail)).toList();
    }

    private static KitChange.Refused replacementInvalid(String by, String replaced) {
        return new KitChange.Refused(Reason.REPLACEMENT_INVALID,
                "'%s' is no other offered item that provides what '%s' provides".formatted(replaced, by));
    }

    /**
     * Removes the level's entry of an item, never the item of a level above. A shipped item is recorded as switched off,
     * so that a later proposal does not offer it as new; so is a shipped item that is not switched on and whose
     * replacement goes. An item the level does not have is no error.
     *
     * @param kit    the level's recorded value, or the default where it records none
     * @param itemId the item
     * @param offer  what the level above offers
     * @return the changed level; refused with {@code provides_conflict} where the removal would bring back two items of
     *         one job, and with {@code refines_invalid} where it would bring back one that an item in effect may not
     *         refine, or that may not refine it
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
        kit.replacements().keySet().stream().filter(replaced -> !replacements.containsKey(replaced)
                && !items.contains(replaced) && offer.shipped().contains(replaced)).forEach(switchedOff::add);
        var changed = new ProjectKit(items, tools, switchedOff, replacements);
        return broken(kit, changed, offer).<KitChange>map(Function.identity())
                .orElseGet(() -> new KitChange.Changed(changed));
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
     * Holds a whole level against the one above, for when the machine, an item, a label or the vocabulary changed: a
     * shipped item that is switched on again can do the job of one the level switched on meanwhile.
     *
     * @param kit   the level's value
     * @param offer what the level above offers
     * @return the first refusal; empty where the level picks only from the offer and keeps its rules
     */
    public static Optional<KitChange.Refused> check(ProjectKit kit, KitOffer offer) {
        return check(ProjectKit.ofItems(List.of()), kit, offer);
    }

    /**
     * Holds a level that is stated at once against the one above. Only what it adds to the recorded value is checked: an
     * item the level above took back meanwhile stays recorded and out of effect, and stops no other change. A replacement of
     * an item that is not offered is no refusal: it has no effect until the item is offered.
     *
     * @param recorded the level's recorded value
     * @param kit      the stated value
     * @param offer    what the level above offers
     * @return the first refusal; empty where everything added is offered and no further rule is broken
     */
    public static Optional<KitChange.Refused> check(ProjectKit recorded, ProjectKit kit, KitOffer offer) {
        for (var id : kit.items()) {
            var tools = new LinkedHashSet<>(kit.tools().getOrDefault(id, Set.of()));
            tools.removeAll(recorded.tools().getOrDefault(id, Set.of()));
            if (!recorded.items().contains(id) || !tools.isEmpty()) {
                var refusal = unpickable(id, tools, offer);
                if (refusal.isPresent()) {
                    return refusal;
                }
            }
        }
        for (var replacement : kit.replacements().entrySet()) {
            var replaced = replacement.getKey();
            var by = replacement.getValue();
            if (!by.equals(recorded.replacements().get(replaced)) && isOfTwoJobs(replaced, by, offer)) {
                return Optional.of(replacementInvalid(by, replaced));
            }
        }
        return broken(recorded, kit, offer);
    }

    /** Whether two offered items have no job in common; of an item that is not offered nothing is known. */
    private static boolean isOfTwoJobs(String replaced, String by, KitOffer offer) {
        return offer.item(replaced).flatMap(item -> offer.item(by).filter(other -> !KitLevel.sameJob(item, other)))
                .isPresent();
    }
}
