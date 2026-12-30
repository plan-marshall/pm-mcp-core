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

import java.util.List;
import java.util.Objects;

import de.planmarshall.core.service.NeedsOperatorSource;

/**
 * The {@link NeedsOperatorSource} contribution of the kind {@code kit_refused} (Runtime &amp; Interaction Model § What
 * Needs the Operator; Kits § The Machine Registry): an item of the origin {@code machine} counts for the machine, a
 * skill of the origin {@code project:<project_id>} for its project. An active or {@code update_available} item counts
 * nothing.
 *
 * @since 0.1
 */
public final class KitNeedsOperator implements NeedsOperatorSource {

    private static final Kind OWNED = Kind.KIT_REFUSED;

    private final KitRegistryStore registry;
    private final KitOrigin origin;

    /**
     * @param registry the machine's kit registry
     * @param origin   the scope whose refused items are counted: {@link KitOrigin#MACHINE} or a project's origin
     */
    public KitNeedsOperator(KitRegistryStore registry, KitOrigin origin) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.origin = Objects.requireNonNull(origin, "origin");
    }

    @Override
    public List<Kind> ownedKinds() {
        return List.of(OWNED);
    }

    @Override
    public List<Entry> contributions() {
        var refused = registry.read().registered().values().stream()
                .filter(item -> origin.equals(item.origin()))
                .filter(item -> item.status().state() == KitStatus.State.REFUSED)
                .toList();
        if (refused.isEmpty()) {
            return List.of();
        }
        var first = refused.getFirst();
        return List.of(Entry.builder().kind(OWNED).count(refused.size())
                .address("/api/v1/kit/items/" + first.id())
                .since(NeedsOperatorSource.oldest(refused.stream().map(KitItemRecord::recordedAt).toList()).orElse(null))
                .build());
    }
}
