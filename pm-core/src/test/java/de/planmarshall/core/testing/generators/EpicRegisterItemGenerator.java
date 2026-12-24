/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.testing.generators;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import java.time.Instant;
import java.util.List;

import de.planmarshall.core.store.EpicRegisterItem;
import de.planmarshall.core.store.EpicRegisterItem.Origin;
import de.planmarshall.core.store.EpicRegisterItem.OriginKind;
import de.planmarshall.core.store.EpicRegisterItem.Register;
import de.planmarshall.core.store.EpicRegisterItem.State;

/**
 * Generates a valid open finding {@link EpicRegisterItem}: a generated item id and instants of second precision (the one
 * shape the codec writes), a statement, two rules, and an observation origin without a reference. A test that needs a
 * watch, a trigger, a dropped or a promoted item builds it from the record's builder.
 *
 * @since 0.1
 */
public final class EpicRegisterItemGenerator implements TypedGenerator<EpicRegisterItem> {

    @Override
    public EpicRegisterItem next() {
        var suffix = "%d".formatted(Generators.integers(1, 999_999).next());
        return EpicRegisterItem.builder()
                .formatVersion(EpicRegisterItem.FORMAT_VERSION)
                .itemId("EI-" + suffix)
                .register(Register.FINDINGS)
                .statement("A finding the epic has to decide on")
                .rules(List.of("PM-WF-15", "core-store"))
                .origin(new Origin(OriginKind.OBSERVATION, null))
                .state(State.OPEN)
                .dispositionOrigin(new ChatOriginGenerator().next())
                .openedAt(instant())
                .updatedAt(instant())
                .build();
    }

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
    }

    @Override
    public Class<EpicRegisterItem> getType() {
        return EpicRegisterItem.class;
    }
}
