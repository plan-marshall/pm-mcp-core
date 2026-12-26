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
import java.util.Comparator;
import java.util.List;
import lombok.experimental.UtilityClass;

/**
 * The check that a {@code refines} names the {@code provides} of an item of the layer above (Kits § One Job, One Item):
 * {@code general} above an ecosystem, an ecosystem above a technology. {@link KitOrder} puts an item after the one it
 * refines and after every item of a layer above, so a pair that breaks the rule has no order at all.
 * <p>
 * A {@code refines} whose {@code provides} no item of the set holds breaks nothing: there is no text to come before.
 *
 * @since 0.1
 */
@UtilityClass
public class RefinesCheck {

    /**
     * @param items the items in effect at a level
     * @return every pair that breaks the rule, ordered by the refining item and then by the refined one
     */
    public static List<RefinesConflict> check(Collection<KitItem> items) {
        var sorted = items.stream().sorted(Comparator.comparing(KitItem::id)).toList();
        var found = new ArrayList<RefinesConflict>();
        for (var item : sorted) {
            var refines = item.refines();
            if (refines != null) {
                sorted.stream().filter(held -> refines.equals(held.provides()) && !held.id().equals(item.id())
                                && held.layer().compareTo(item.layer()) >= 0)
                        .forEach(held -> found.add(new RefinesConflict(item.id(), held.id(), refines)));
            }
        }
        return List.copyOf(found);
    }
}
