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

import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueRow.DeclaredSurface;
import de.planmarshall.core.store.EpicQueueRow.Disposition;
import de.planmarshall.core.store.EpicQueueRow.FollowUp;
import de.planmarshall.core.store.EpicQueueRow.Held;
import de.planmarshall.core.store.EpicQueueRow.Intake;
import de.planmarshall.core.store.EpicQueueRow.PromotedFrom;
import de.planmarshall.core.store.EpicQueueRow.Status;

/**
 * Generates a valid {@link EpicQueueRow} with every member set: a generated plan id, ordinal, position and workstream,
 * a status of the closed vocabulary, a hold, one prerequisite, a declared surface, a spec section within its grammar,
 * a done-when inside its bound, an intake, a follow-up and a disposition, and instants of second precision (the one
 * shape the codec writes). A test that needs an absent optional member, an absent hold or an absent start builds it
 * from the record's builder or a copy method.
 *
 * @since 0.1
 */
public final class EpicQueueRowGenerator implements TypedGenerator<EpicQueueRow> {

    @Override
    public EpicQueueRow next() {
        var suffix = "%d".formatted(Generators.integers(1_000, 999_999).next());
        var prerequisite = "plan-" + Generators.integers(1_000, 999_999).next();
        var messageId = "msg-%04d".formatted(Generators.integers(1, 9_999).next());
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId("plan-" + suffix)
                .ordinal("PLAN-" + suffix)
                .position(Generators.integers(0, 1_000_000).next())
                .workstreamId("ws-" + suffix)
                .status(Generators.enumValues(Status.class).next())
                .held(new Held("role_unavailable", instant()))
                .prerequisites(List.of(prerequisite))
                .declaredSurface(new DeclaredSurface(List.of("pm-core/src/main/java"), List.of("pm-core")))
                .specSection("queue-row")
                .doneWhen("The row round-trips through its codec")
                .intake(new Intake("epic-" + suffix, prerequisite, "the epic's queue", messageId))
                .followUp(new FollowUp(prerequisite, "FU-" + suffix, FollowUp.Kind.PREREQUISITE, null))
                .disposition(new Disposition(Disposition.Kind.LEFT_ALONE, messageId, instant()))
                .origin(new ChatOriginGenerator().next())
                .promotedFrom(new PromotedFrom("EI-" + suffix, instant()))
                .stagedAt(instant())
                .startedAt(instant())
                .updatedAt(instant())
                .build();
    }

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
    }

    @Override
    public Class<EpicQueueRow> getType() {
        return EpicQueueRow.class;
    }
}
