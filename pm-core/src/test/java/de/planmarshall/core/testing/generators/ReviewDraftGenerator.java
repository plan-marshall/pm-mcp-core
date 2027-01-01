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

import de.planmarshall.core.store.EpicRegisterItem.Register;
import de.planmarshall.core.store.EpicRegisterItemCodec;
import de.planmarshall.core.store.ReviewDraft;

/**
 * Generates a valid review draft with one item that has a proposal and the disposition {@code keep}: a generated item
 * id and instant of second precision (the shape the codec writes) and generated rationale text. A test that needs a
 * drafted row, a trigger or another disposition builds it through the record's builder and factories.
 *
 * @since 0.1
 */
public final class ReviewDraftGenerator implements TypedGenerator<ReviewDraft> {

    @Override
    public ReviewDraft next() {
        var suffix = "%d".formatted(Generators.integers(1, 999_999).next());
        var rationale = Generators.letterStrings(5, 40).next();
        var item = new ReviewDraft.Item("EI-" + suffix,
                new ReviewDraft.Proposal(ReviewDraft.Proposal.Kind.KEEP, rationale),
                ReviewDraft.Disposition.keep(),
                EpicRegisterItemCodec.version(new EpicRegisterItemGenerator().next()),
                new ChatOriginGenerator().next());
        return ReviewDraft.builder()
                .formatVersion(ReviewDraft.FORMAT_VERSION)
                .revision(Generators.longs(0, 1_000_000L).next())
                .register(Register.FINDINGS)
                .items(List.of(item))
                .updatedAt(Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next()))
                .build();
    }

    @Override
    public Class<ReviewDraft> getType() {
        return ReviewDraft.class;
    }
}
