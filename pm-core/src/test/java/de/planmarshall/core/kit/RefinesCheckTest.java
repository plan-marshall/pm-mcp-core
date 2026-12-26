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

import static de.planmarshall.core.kit.KitSelectionFixtures.itemLabels;
import static de.planmarshall.core.kit.KitSelectionFixtures.word;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * {@link RefinesCheck} (Kits § One Job, One Item): a refining item lies in a layer below the one it refines. The layers
 * are the contract; the ids and the jobs are generated.
 */
@EnableGeneratorController
@DisplayName("Refines check")
class RefinesCheckTest {

    private final String job = "practice:" + word();

    private static ItemLabels labels(KitLayer layer) {
        return switch (layer) {
            case GENERAL -> itemLabels("general", Set.of(), Set.of(), Set.of());
            case ECOSYSTEM -> itemLabels("java", Set.of(), Set.of(), Set.of());
            case TECHNOLOGY -> itemLabels("java", Set.of("junit"), Set.of(), Set.of());
        };
    }

    private static KitItem item(String prefix, KitLayer layer, @Nullable String provides, @Nullable String refines) {
        return new KitItem(prefix + word(), labels(layer), provides, refines);
    }

    @ParameterizedTest(name = "{0} refines {1}")
    @CsvSource({"ECOSYSTEM, GENERAL", "TECHNOLOGY, GENERAL", "TECHNOLOGY, ECOSYSTEM"})
    @DisplayName("an item may refine one of a layer above, and the two have an order")
    void layerAbove(KitLayer refining, KitLayer refined) {
        var items = List.of(item("a-", refining, null, job), item("b-", refined, job, null));

        assertEquals(List.of(), RefinesCheck.check(items), "A layer above should be no finding");
        assertEquals(items.reversed(), KitOrder.order(items), "The refined item should come first");
    }

    @ParameterizedTest(name = "{0} refines {1}")
    @CsvSource({"GENERAL, GENERAL", "GENERAL, ECOSYSTEM", "ECOSYSTEM, TECHNOLOGY", "TECHNOLOGY, TECHNOLOGY"})
    @DisplayName("an item that refines one of its own layer or of one below is found, with both named")
    void notAbove(KitLayer refining, KitLayer refined) {
        var item = item("a-", refining, null, job);
        var held = item("b-", refined, job, null);

        var found = RefinesCheck.check(List.of(held, item));

        assertEquals(List.of(new RefinesConflict(item.id(), held.id(), job)), found, "The pair should be found once");
        assertTrue(found.getFirst().message().contains(item.id()) && found.getFirst().message().contains(held.id()),
                "The message should name both items");
    }

    @Test
    @DisplayName("a refines nobody holds is no finding")
    void nobodyHoldsIt() {
        var items = List.of(item("a-", KitLayer.GENERAL, null, job), item("b-", KitLayer.GENERAL, null, null));

        assertEquals(List.of(), RefinesCheck.check(items), "Nothing should come before the item");
        assertDoesNotThrow(() -> KitOrder.order(items), "The items should have an order");
    }

    @Test
    @DisplayName("the pair the check finds between two layers is the one the order refuses as a cycle")
    void refusedByTheOrder() {
        var items = List.of(item("a-", KitLayer.GENERAL, null, job), item("b-", KitLayer.TECHNOLOGY, job, null));

        assertThrows(IllegalArgumentException.class, () -> KitOrder.order(items), "The pair should have no order");
        assertEquals(1, RefinesCheck.check(items).size(), "The check should find the same pair");
    }
}
