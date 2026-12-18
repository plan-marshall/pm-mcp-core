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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.DecisionRecord.Decider;
import de.planmarshall.core.store.DecisionRecord.DecisionKind;
import de.planmarshall.core.store.DecisionRecord.Event;
import de.planmarshall.core.store.DecisionRecord.Evidence;
import de.planmarshall.core.store.DecisionRecord.Measurement;
import de.planmarshall.core.store.DecisionRecord.Subject;
import de.planmarshall.core.store.DecisionRecord.SubjectKind;

/**
 * Generates a valid decided {@link DecisionRecord} with every member set: a decision identifier, a declaration digest,
 * a decision point, a state, a subject, a decision kind, a role decider, evidence, options, confidence, one measurement
 * with a threshold and a source, a choice, a reason, a rationale, a head sha, a followed decision and an instant.
 *
 * @since 0.1
 */
public final class DecisionRecordGenerator implements TypedGenerator<DecisionRecord> {

    @Override
    public DecisionRecord next() {
        var number = Generators.integers(1, 9999).next();
        var digest = "%064x".formatted(Generators.longs().next());
        var head = "%040x".formatted(Generators.longs(1, Long.MAX_VALUE).next());
        return DecisionRecord.builder()
                .event(Event.DECIDED)
                .decisionId("D-%04d".formatted(number))
                .declarationDigest(digest)
                .decisionPoint("outline.change-type")
                .stateId("phase-3-outline")
                .subject(new Subject(SubjectKind.QUESTION, "Q-%03d".formatted(Generators.integers(1, 999).next())))
                .decisionKind(DecisionKind.APPROACH)
                .decider(Decider.builder().kind(DeciderKind.ROLE)
                        .role("review")
                        .harness("opencode")
                        .model("model-" + Generators.integers(1, 99).next())
                        .effort("high")
                        .queueTaskId("qt-%016x".formatted(Generators.longs().next()))
                        .build())
                .evidence(new Evidence(digest, List.of("pm://plan/p/question/Q-001")))
                .options(List.of("keep", "drop"))
                .confidence(Generators.integers(0, 100).next())
                .measurements(List.of(Measurement.builder()
                        .name("overlap_paths")
                        .value(BigDecimal.valueOf(Generators.integers(0, 100).next()))
                        .comparator(Measurement.Comparator.GE)
                        .threshold(BigDecimal.valueOf(Generators.integers(0, 100).next()))
                        .source(Measurement.Source.UNIT)
                        .key("core.change-type")
                        .unitDigest(digest)
                        .build()))
                .choice("keep")
                .reason("below_threshold")
                .rationale("the generated decision stays within its threshold")
                .headSha(head)
                .follows("D-%04d".formatted(Generators.integers(1, 9999).next()))
                .cause(null)
                .ref(null)
                .at(Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()))
                .build();
    }

    @Override
    public Class<DecisionRecord> getType() {
        return DecisionRecord.class;
    }
}
