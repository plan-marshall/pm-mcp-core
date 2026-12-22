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

import static de.planmarshall.runtime.kit.KitItemFixtures.id;
import static de.planmarshall.runtime.kit.KitItemFixtures.newer;
import static de.planmarshall.runtime.kit.KitItemFixtures.shipped;
import static de.planmarshall.runtime.kit.KitItemFixtures.skill;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.kit.KitItem;

/**
 * The registry as a reader sees it (PM-SKILL-6): the shipped items of the release are laid over the recorded document,
 * where only the operator's switch-off or replacement of one is an entry. The ids and the jobs are generated.
 */
@EnableGeneratorController
@DisplayName("Kit registry with the shipped items")
class KitRegistryTest {

    private static final String JOB = "standards:java-testing";

    private static List<String> ids(List<KitItem> items) {
        return items.stream().map(KitItem::id).toList();
    }

    @Test
    @DisplayName("every shipped item is present and available without an entry of its own")
    void shippedWithoutEntry() {
        var registered = skill(id("m"));
        var shipped = shipped(id("a"), JOB);

        var registry = KitRegistry.of(KitRegistryCodec.Document.of(List.of(registered), List.of(), 1L),
                List.of(shipped));

        assertAll(
                () -> assertEquals(List.of(shipped.id(), registered.id()), ids(registry.available()),
                        "shipped items come before registered ones"),
                () -> assertEquals(KitRegistry.ShippedState.ACTIVE, registry.shippedState(shipped.id()).orElseThrow(),
                        "a shipped item is active by default"),
                () -> assertEquals(Optional.empty(), registry.shippedState(registered.id()),
                        "a registered item has no shipped state"));
    }

    @Test
    @DisplayName("a switched off and a replaced shipped item are present but not available")
    void overriddenItems() {
        var replacing = skill(id("m")).toBuilder().provides(JOB).build();
        var off = shipped(id("a"), "standards:css");
        var replaced = shipped(id("b"), JOB);
        var kept = shipped(id("c"), "standards:javadoc");

        var registry = KitRegistry.of(KitRegistryCodec.Document.of(List.of(replacing),
                        List.of(ShippedOverride.switchedOff(off.id()),
                                ShippedOverride.replacedBy(replaced.id(), replacing.id())), 1L),
                List.of(off, replaced, kept));

        assertAll(
                () -> assertEquals(List.of(kept.id(), replacing.id()), ids(registry.available()),
                        "only the kept and the replacing item are available"),
                () -> assertEquals(KitRegistry.ShippedState.SWITCHED_OFF,
                        registry.shippedState(off.id()).orElseThrow(), "the switch-off is shown"),
                () -> assertEquals(KitRegistry.ShippedState.REPLACED,
                        registry.shippedState(replaced.id()).orElseThrow(), "the replacement is shown"),
                () -> assertEquals(3, registry.shipped().size(), "every shipped item stays in the registry"));
    }

    @Test
    @DisplayName("an entry of a shipped item the release no longer has takes no effect")
    void entryOfARemovedShippedItem() {
        var gone = id("a");

        var registry = KitRegistry.of(KitRegistryCodec.Document.of(List.of(),
                List.of(ShippedOverride.switchedOff(gone)), 1L), List.of());

        assertAll(
                () -> assertEquals(Optional.empty(), registry.shippedState(gone), "the item is not shipped"),
                () -> assertEquals(List.of(), registry.available(), "nothing is available"));
    }

    @Test
    @DisplayName("a refused item is not available, one with an update available still is")
    void statusDecidesAvailability() {
        var refused = skill(id("a")).toBuilder().status(KitStatus.refused("level_1")).build();
        var update = skill(id("b"));
        var updated = update.toBuilder().status(KitStatus.updateAvailable(newer(update))).build();

        var registry = KitRegistry.of(KitRegistryCodec.Document.of(List.of(refused, updated), List.of(), 1L),
                List.of());

        assertEquals(List.of(updated.id()), ids(registry.available()),
                "only the item with an update is available");
    }

    @Test
    @DisplayName("a registered item whose id a later release ships is reported and never stands in for the shipped one")
    void shippedNameWins() {
        var registered = skill(id("a"));
        var shipped = shipped(registered.id(), JOB);

        var registry = KitRegistry.of(KitRegistryCodec.Document.of(List.of(registered), List.of(), 1L),
                List.of(shipped));

        assertAll(
                () -> assertEquals(List.of(shipped.item()), registry.available(),
                        "the trusted shipped item is available"),
                () -> assertEquals(Set.of(registered.id()), registry.hiddenByShipped(),
                        "the hidden item is named for the operator"));
    }

    @Test
    @DisplayName("two shipped items of one id are a defect of the release")
    void shippedIdsAreUnique() {
        var shipped = shipped(id("a"), JOB);
        var document = KitRegistryCodec.Document.of(List.of(), List.of(), 0L);
        var twice = List.of(shipped, shipped);

        assertThrows(IllegalArgumentException.class, () -> KitRegistry.of(document, twice),
                "a repeated shipped id should be refused");
    }

    @Test
    @DisplayName("a shipped item whose replacement a later release hides is available again")
    void hiddenReplacement() {
        var replacing = skill(id("a")).toBuilder().provides(JOB).build();
        var replaced = shipped(id("b"), JOB);
        var sameId = shipped(replacing.id(), "standards:css");

        var registry = KitRegistry.of(KitRegistryCodec.Document.of(List.of(replacing),
                List.of(ShippedOverride.replacedBy(replaced.id(), replacing.id())), 1L), List.of(replaced, sameId));

        assertAll(
                () -> assertEquals(List.of(replaced.item(), sameId.item()), registry.available(),
                        "the job never stays without an item"),
                () -> assertEquals(KitRegistry.ShippedState.ACTIVE,
                        registry.shippedState(replaced.id()).orElseThrow(), "a hidden item replaces nothing"));
    }

    @Test
    @DisplayName("a shipped item that a later release gives another job is available again beside its old replacement")
    void replacementOfAnotherJob() {
        var replacing = skill(id("a")).toBuilder().provides(JOB).build();
        var changed = shipped(id("b"), "standards:css");

        var registry = KitRegistry.of(KitRegistryCodec.Document.of(List.of(replacing),
                List.of(ShippedOverride.replacedBy(changed.id(), replacing.id())), 1L), List.of(changed));

        assertEquals(List.of(changed.item(), replacing.item()), registry.available(),
                "the job of the changed item is done");
    }
}
