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

import de.planmarshall.core.store.CleanupEvent;
import de.planmarshall.core.store.CleanupJobId;

/**
 * Generates a valid {@code job} {@link CleanupEvent} with one item of every member set: a store-assigned job id, an
 * instant, one item with its reference, title, outcome, ended instant, size, duration and duration source. A test that
 * needs another event builds it from the record's builder, as those events carry other members.
 *
 * @since 0.1
 */
public final class CleanupEventGenerator implements TypedGenerator<CleanupEvent> {

    @Override
    public CleanupEvent next() {
        var kind = Generators.enumValues(CleanupEvent.Kind.class).next();
        var id = "item-" + Generators.integers(1_000, 999_999).next();
        var project = "project-" + Generators.integers(1_000, 999_999).next();
        var projectId = kind == CleanupEvent.Kind.REPORT ? null : project;
        var ref = new CleanupEvent.ItemRef(kind, id, projectId);
        var item = CleanupEvent.Item.builder()
                .ref(ref)
                .title("title-" + Generators.integers(1_000, 999_999).next())
                .outcome("outcome-" + Generators.integers(1_000, 999_999).next())
                .endedAt(instant())
                .sizeBytes(Generators.longs(0, 1_000_000).next())
                .durationDays(Generators.integers(7, 365).next())
                .durationSource(Generators.enumValues(CleanupEvent.DurationSource.class).next())
                .build();
        return CleanupEvent.builder()
                .formatVersion(CleanupEvent.FORMAT_VERSION)
                .event(CleanupEvent.Event.JOB)
                .jobId(CleanupJobId.of(Generators.longs(1, 9_999).next()))
                .at(instant())
                .items(List.of(item))
                .build();
    }

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
    }

    @Override
    public Class<CleanupEvent> getType() {
        return CleanupEvent.class;
    }
}
