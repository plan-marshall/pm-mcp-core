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
import static de.planmarshall.runtime.kit.KitItemFixtures.skill;
import static de.planmarshall.runtime.kit.KitItemFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.config.ProjectKit;
import de.planmarshall.core.kit.KitItem;
import de.planmarshall.core.kit.KitLevel;

/**
 * What {@link KitRegistry} offers a project's level and its default (Kits § The Levels). The job and the ecosystem are
 * names of the compiled vocabulary, a contract; the ids are generated.
 */
@EnableGeneratorController
@DisplayName("Offer of the registry to a project")
class KitRegistryOfferTest {


    private static final String JOB = "standards:java-testing";

    private final String project = id("project-");

    private static List<String> ids(List<KitItem> items) {
        return items.stream().map(KitItem::id).toList();
    }

    private static KitRegistry registry(List<KitItemRecord> items, List<ShippedOverride> overrides,
            ShippedItem... shipped) {
        return KitRegistry.of(KitRegistryCodec.Document.of(items, overrides, 1L), List.of(shipped));
    }

    @Test
    @DisplayName("a project is offered the shipped items, the machine's and its own, with the servers' tools")
    void offeredItems() {
        var shipped = KitItemFixtures.shipped(id("a-"), JOB);
        var machine = KitItemFixtures.server("m" + word(), KitSourceKind.REMOTE);
        var own = skill(id("o-")).toBuilder().origin(KitOrigin.project(project)).build();
        var foreign = skill(id("f-")).toBuilder().origin(KitOrigin.project(id("project-other-"))).build();

        var offer = registry(List.of(machine, own, foreign), List.of(), shipped).offerTo(project, Set.of("java"));

        assertAll(
                () -> assertEquals(Set.of(shipped.id(), machine.id(), own.id()), Set.copyOf(ids(offer.items())),
                        "another project's item should be left out"),
                () -> assertEquals(Set.of(own.id()), offer.own(), "the project's own item should be marked"),
                () -> assertEquals(Set.of(shipped.id()), offer.shipped(), "the shipped item should be marked"),
                () -> assertEquals(Map.of(machine.id(), Set.of("navigate")), offer.tools(),
                        "the fetched tools should be offered"),
                () -> assertEquals(Set.of("general", "java"), offer.ecosystems(), "general should be there"));
    }

    @Test
    @DisplayName("a server the project brought is in an epic only where the project has it switched on")
    void ownServerIsNotAdoptable() {
        var server = KitItemFixtures.server("s" + word(), KitSourceKind.REMOTE).toBuilder()
                .origin(KitOrigin.project(project)).build();
        var skill = skill(id("o-")).toBuilder().origin(KitOrigin.project(project)).build();
        var offer = registry(List.of(server, skill), List.of()).offerTo(project, Set.of("java"));
        var both = ProjectKit.ofItems(List.of(server.id(), skill.id()));
        var none = KitLevel.of(ProjectKit.ofItems(List.of()), offer);
        var switchedOn = KitLevel.of(ProjectKit.ofItems(List.of(server.id())), offer);

        assertAll(
                () -> assertEquals(Set.of(server.id(), skill.id()), Set.copyOf(ids(offer.items())),
                        "the project should be offered both"),
                () -> assertEquals(Set.of(skill.id()), offer.own(), "only the skill should be adoptable"),
                () -> assertEquals(List.of(skill.id()), ids(KitLevel.ofEpic(both, none, offer).items()),
                        "the server the project denied should be absent"),
                () -> assertEquals(Set.of(server.id(), skill.id()),
                        Set.copyOf(ids(KitLevel.ofEpic(both, switchedOn, offer).items())),
                        "the server the project has should be there"));
    }

    @Test
    @DisplayName("a shipped item another project's item replaces is offered, and to that project its replacement")
    void replacedByAProjectItem() {
        var shipped = KitItemFixtures.shipped(id("a-"), JOB);
        var own = skill(id("o-")).toBuilder().provides(JOB).origin(KitOrigin.project(project)).build();
        var registry = registry(List.of(own), List.of(ShippedOverride.replacedBy(shipped.id(), own.id())), shipped);

        assertAll(
                () -> assertEquals(List.of(shipped.id()),
                        ids(registry.offerTo(id("project-other-"), Set.of("java")).items()),
                        "the other project should keep the shipped one"),
                () -> assertEquals(List.of(shipped.id()), ids(registry.activeShipped(id("project-other-"))),
                        "the other project's default should have it"),
                () -> assertEquals(List.of(), registry.activeShipped(project), "the project replaced it by its own"),
                () -> assertEquals(List.of(own.id()), ids(registry.offerTo(project, Set.of("java")).items()),
                        "the project should have its own"));
    }

    @Test
    @DisplayName("a shipped item the machine switched off is neither offered nor in the default, and stays shipped")
    void switchedOffAtTheMachine() {
        var off = KitItemFixtures.shipped(id("a-"), JOB);
        var kept = KitItemFixtures.shipped(id("b-"), "standards:css");
        var registry = registry(List.of(), List.of(ShippedOverride.switchedOff(off.id())), off, kept);

        var offer = registry.offerTo(project, Set.of("java"));

        assertAll(
                () -> assertEquals(List.of(kept.id()), ids(registry.activeShipped(project)),
                        "the default should not see the item"),
                () -> assertEquals(List.of(kept.id()), ids(offer.items()), "the item should not be offered"),
                () -> assertEquals(Set.of(off.id(), kept.id()), offer.shipped(), "both should count as shipped"));
    }

    @Test
    @DisplayName("an item of the machine is never among the shipped ones of the default")
    void onlyShippedItems() {
        var shipped = KitItemFixtures.shipped(id("a-"), JOB);

        assertEquals(List.of(shipped.id()),
                ids(registry(List.of(skill(id("m-"))), List.of(), shipped).activeShipped(project)),
                "only the item of the release should be there");
    }
}
