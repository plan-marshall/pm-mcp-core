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
import java.util.Locale;

import de.planmarshall.core.findings.ReviewParticipationRecord;
import de.planmarshall.core.findings.ReviewParticipationRecord.Evidence;
import de.planmarshall.core.findings.ReviewParticipationRecord.Refusal;
import de.planmarshall.core.findings.ReviewParticipationRecord.RosterClass;
import de.planmarshall.core.findings.ReviewParticipationRecord.RosterProvenance;
import de.planmarshall.core.findings.ReviewParticipationRecord.ShaSource;
import de.planmarshall.core.findings.ReviewParticipationRecord.State;

/**
 * Generates a valid {@link ReviewParticipationRecord} with every member set, so a round-trip test covers each member of
 * the participation record.
 *
 * @since 0.1
 */
public final class ReviewParticipationRecordGenerator implements TypedGenerator<ReviewParticipationRecord> {

    @Override
    public ReviewParticipationRecord next() {
        var observedAt = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        var updatedAt = observedAt.plusSeconds(Generators.integers(1, 600).next());
        var sha = "%040x".formatted(Generators.longs().next());
        var botKind = "b" + Generators.letterStrings(3, 10).next().toLowerCase(Locale.ROOT);
        var state = State.values()[Generators.integers(0, State.values().length - 1).next()];
        var rosterClass = RosterClass.values()[Generators.integers(0, RosterClass.values().length - 1).next()];
        var provenance = RosterProvenance.values()[Generators.integers(0,
                RosterProvenance.values().length - 1).next()];
        var shaSource = ShaSource.values()[Generators.integers(0, ShaSource.values().length - 1).next()];
        var evidenceKind = Evidence.Kind.values()[Generators.integers(0, Evidence.Kind.values().length - 1).next()];
        var refusalMode = Refusal.Mode.values()[Generators.integers(0, Refusal.Mode.values().length - 1).next()];
        var etaState = Refusal.EtaState.values()[Generators.integers(0, Refusal.EtaState.values().length - 1).next()];
        return ReviewParticipationRecord.builder()
                .formatVersion(ReviewParticipationRecord.FORMAT_VERSION)
                .prNumber(Generators.integers(1, 99_999).next())
                .round(Generators.integers(1, 50).next())
                .botKind(botKind)
                .state(state)
                .rosterClass(rosterClass)
                .rosterProvenance(provenance)
                .headAtObservation(sha)
                .coveredCommitSha(sha)
                .shaSource(shaSource)
                .reviewerLogin("reviewer-" + Generators.letterStrings(3, 10).next().toLowerCase(Locale.ROOT))
                .evidence(Evidence.builder()
                        .kind(evidenceKind)
                        .objectId(Generators.letterStrings(4, 20).next())
                        .createdAt(observedAt.minusSeconds(Generators.integers(1, 600).next()))
                        .updatedAt(updatedAt)
                        .build())
                .refusal(Refusal.builder()
                        .mode(refusalMode)
                        .body(Generators.letterStrings(5, 60).next())
                        .observedAt(observedAt)
                        .eta(observedAt.plusSeconds(Generators.integers(60, 7200).next()))
                        .etaState(etaState)
                        .cap(Generators.letterStrings(2, 10).next())
                        .tier(Generators.letterStrings(2, 10).next())
                        .answersTriggerId(Generators.letterStrings(2, 10).next())
                        .build())
                .observedAt(observedAt)
                .build();
    }

    @Override
    public Class<ReviewParticipationRecord> getType() {
        return ReviewParticipationRecord.class;
    }
}
