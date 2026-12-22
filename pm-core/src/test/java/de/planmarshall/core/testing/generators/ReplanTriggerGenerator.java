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
import java.util.HexFormat;

import de.planmarshall.core.store.ReplanTrigger;
import de.planmarshall.core.store.ReplanTrigger.Kind;

/**
 * Generates a valid {@link ReplanTrigger} of a generated kind with the evidence key of that kind: the infeasible task
 * ids, the policy class with the renewal it was spent in, or the base commit and the head of a trial merge, which also
 * carries both commits and its measured figures.
 *
 * @since 0.1
 */
public final class ReplanTriggerGenerator implements TypedGenerator<ReplanTrigger> {

    @Override
    public ReplanTrigger next() {
        return next(Generators.enumValues(Kind.class).next());
    }

    /**
     * @param kind the kind of the trigger
     * @return a valid trigger of that kind
     */
    public ReplanTrigger next(Kind kind) {
        var trigger = ReplanTrigger.builder().kind(kind).phase("phase-5-execute")
                .raisedAt(Instant.ofEpochSecond(Generators.integers(1_700_000_000, 1_800_000_000).next()));
        return switch (kind) {
            case INFEASIBLE -> trigger.checkpoint("execute.exit-barrier")
                    .evidenceKey("TASK-%03d".formatted(Generators.integers(1, 998).next())).build();
            case CEILING -> trigger.checkpoint("execute.remediate-build")
                    .evidenceKey("build-failure:RP-" + Generators.integers(1, 99).next()).build();
            case MERGE_CONFLICT -> {
                var base = sha();
                var head = sha();
                var conflicted = Generators.integers(10, 50).next();
                yield trigger.checkpoint("finalize.merge-sync").phase("phase-6-finalize").baseSha(base).headSha(head)
                        .evidenceKey(base + ".." + head)
                        .measurement("{\"conflicted_files\":%d,\"conflict_min_files\":10}".formatted(conflicted))
                        .build();
            }
        };
    }

    private static String sha() {
        return HexFormat.of().toHexDigits(Generators.longs().next())
                + HexFormat.of().toHexDigits(Generators.longs().next())
                + HexFormat.of().toHexDigits(Generators.integers().next());
    }

    @Override
    public Class<ReplanTrigger> getType() {
        return ReplanTrigger.class;
    }
}
