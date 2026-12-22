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

import java.time.Instant;
import java.util.List;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.planmarshall.core.store.FollowUpRecord;
import de.planmarshall.core.store.FollowUpRecord.Kind;
import de.planmarshall.core.store.FollowUpRecord.MovedDeliverable;

/**
 * Generates a valid {@link FollowUpRecord} of a generated kind with one moved deliverable; a split follow-up carries
 * its preserved ref, every other kind none, and no record names an epic row.
 *
 * @since 0.1
 */
public final class FollowUpRecordGenerator implements TypedGenerator<FollowUpRecord> {

    @Override
    public FollowUpRecord next() {
        var kind = Generators.enumValues(Kind.class).next();
        return FollowUpRecord.builder().followUpId("FU-" + Generators.integers(1, 9999).next())
                .replanId("RP-" + Generators.integers(1, 9999).next()).kind(kind)
                .title(Generators.letterStrings(3, 60).next()).scope(Generators.letterStrings(10, 200).next())
                .deliverables(List.of(new MovedDeliverable("D" + Generators.integers(1, 20).next(),
                        Generators.letterStrings(3, 40).next())))
                .splitRef(kind == Kind.SPLIT ? "refs/pm-mcp/splits/plan-core/1" : null)
                .recordedAt(Instant.ofEpochSecond(Generators.integers(1_700_000_000, 1_800_000_000).next())).build();
    }

    @Override
    public Class<FollowUpRecord> getType() {
        return FollowUpRecord.class;
    }
}
