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

import de.planmarshall.core.spi.validation.SelfReviewSubmission.RoundOutcome;
import de.planmarshall.core.store.SelfReviewRoundRecord;
import de.planmarshall.core.store.SelfReviewRoundRecord.Outcome;
import de.planmarshall.core.store.SelfReviewRoundRecord.Scope;
import de.planmarshall.core.store.SelfReviewRoundRecord.Site;

/**
 * Generates a reviewed delta round with two findings, one self-seeded repeat site and one on a whole file. Only the
 * reason stays absent, which a reviewed round never has.
 *
 * @since 0.1
 */
public final class SelfReviewRoundRecordGenerator implements TypedGenerator<SelfReviewRoundRecord> {

    @Override
    public SelfReviewRoundRecord next() {
        var words = CoreGenerators.lowerCaseWords(3, 12);
        var cohort = Generators.integers(1, 50).next();
        var line = Generators.integers(1, 900).next();
        return SelfReviewRoundRecord.builder()
                .round(Generators.integers(2, 20).next())
                .at(Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()))
                .scope(Scope.DELTA).base(commit()).headAtCompletion(commit()).anchor(commit())
                .outcome(Outcome.REVIEWED).verdict(RoundOutcome.FINDINGS)
                .domains(List.of(words.next())).detectors(List.of(words.next(), words.next()))
                .unapplicable(List.of(words.next())).notScanned(List.of(words.next() + ".py"))
                .uncoveredContentClasses(List.of(words.next())).unknownTargetClass(words.next())
                .cohortSize(cohort).cohortSizeTotal(cohort + Generators.integers(0, 50).next())
                .findings(List.of(new Site("f-" + words.next(), words.next() + ".java", line, true, 1),
                        new Site("g-" + words.next(), words.next() + ".adoc", null, false, 0)))
                .observedOutOfSurface(List.of(words.next()))
                .consumersNotDerived(Generators.integers(0, 9).next()).build();
    }

    /** @return a full commit id */
    private static String commit() {
        return "%040x".formatted(Generators.longs().next());
    }

    @Override
    public Class<SelfReviewRoundRecord> getType() {
        return SelfReviewRoundRecord.class;
    }
}
