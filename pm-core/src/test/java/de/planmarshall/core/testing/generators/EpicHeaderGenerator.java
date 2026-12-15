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
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.Source;
import de.planmarshall.core.store.EpicHeader.SourceKind;
import de.planmarshall.core.store.EpicHeader.Workstream;
import de.planmarshall.core.store.EpicIntent;
import de.planmarshall.core.store.StoreDigest;

/**
 * Generates a valid, active {@link EpicHeader} with every member set: a generated id and title, an instant of second
 * precision (the one shape the codec writes), one source, one workstream, an intent, and settings inside the schema's
 * bounds. A test that needs a null intent, an empty decomposition or a terminal header builds it from the record's
 * builder or a copy method.
 *
 * @since 0.1
 */
public final class EpicHeaderGenerator implements TypedGenerator<EpicHeader> {

    private final TypedGenerator<EpicIntent> intents = new EpicIntentGenerator();

    @Override
    public EpicHeader next() {
        var suffix = "%d".formatted(Generators.integers(1_000, 999_999).next());
        var source = Source.builder()
                .sourceId("source-" + suffix)
                .kind(Generators.enumValues(SourceKind.class).next())
                .reference(null)
                .digest(StoreDigest.of(("source-" + suffix).getBytes(StandardCharsets.UTF_8)).sha256())
                .build();
        var workstream = new Workstream("ws-" + suffix, "Workstream " + suffix,
                Generators.integers(1, 999).next());
        return EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION)
                .epicId("epic-" + suffix)
                .title("Epic " + suffix)
                .createdAt(Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next()))
                .sources(List.of(source))
                .intent(intents.next())
                .workstreams(List.of(workstream))
                .parallelizationScope(Generators.integers(1, 10).next())
                .autoStart(Generators.booleans().next())
                .overlapMaxFiles(Generators.integers(0, 20).next())
                .lifecycle(EpicHeader.Lifecycle.ACTIVE)
                .terminalReason(null)
                .archivedAt(null)
                .completionReview(null)
                .build();
    }

    @Override
    public Class<EpicHeader> getType() {
        return EpicHeader.class;
    }
}
