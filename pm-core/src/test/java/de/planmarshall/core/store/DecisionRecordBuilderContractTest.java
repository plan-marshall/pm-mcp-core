/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.DecisionRecord.Decider;
import de.planmarshall.core.store.DecisionRecord.Measurement;

/**
 * The builders of {@link DecisionRecord} and of its nested records build the canonical constructor's value and refuse
 * an absent required component with the same refusal as the constructor.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// the builder chains inside the assertions are the values under test
@DisplayName("Decision record builders")
class DecisionRecordBuilderContractTest {

    @Test
    @DisplayName("the record builder builds the constructor's value and refuses an absent event")
    void builderBuildsRecord() {
        var canonical = DecisionRecordCodecTest.decided(DeciderKind.ROLE);
        var built = DecisionRecord.builder().event(canonical.event()).decisionId(canonical.decisionId())
                .declarationDigest(canonical.declarationDigest()).decisionPoint(canonical.decisionPoint())
                .stateId(canonical.stateId()).subject(canonical.subject()).decisionKind(canonical.decisionKind())
                .decider(canonical.decider()).evidence(canonical.evidence()).options(canonical.options())
                .confidence(canonical.confidence()).measurements(canonical.measurements())
                .choice(canonical.choice()).reason(canonical.reason()).rationale(canonical.rationale())
                .headSha(canonical.headSha()).follows(canonical.follows()).cause(canonical.cause())
                .ref(canonical.ref()).at(canonical.at()).build();
        var fromConstructor = assertThrows(NullPointerException.class,
                () -> new DecisionRecord(null, canonical.decisionId(), canonical.declarationDigest(),
                        canonical.decisionPoint(), canonical.stateId(), canonical.subject(),
                        canonical.decisionKind(), canonical.decider(), canonical.evidence(), canonical.options(),
                        canonical.confidence(), canonical.measurements(), canonical.choice(), canonical.reason(),
                        canonical.rationale(), canonical.headSha(), canonical.follows(), canonical.cause(),
                        canonical.ref(), canonical.at()),
                "the constructor refuses an absent event");
        var incomplete = DecisionRecord.builder().decisionId(canonical.decisionId())
                .declarationDigest(canonical.declarationDigest()).decisionPoint(canonical.decisionPoint())
                .stateId(canonical.stateId()).subject(canonical.subject()).decisionKind(canonical.decisionKind())
                .decider(canonical.decider()).evidence(canonical.evidence()).options(canonical.options())
                .confidence(canonical.confidence()).measurements(canonical.measurements())
                .choice(canonical.choice()).reason(canonical.reason()).rationale(canonical.rationale())
                .headSha(canonical.headSha()).follows(canonical.follows()).cause(canonical.cause())
                .ref(canonical.ref()).at(canonical.at());
        var fromBuilder = assertThrows(NullPointerException.class, incomplete::build,
                "the builder refuses an absent event");

        assertAll(
                () -> assertEquals(canonical, built, "the builder builds the constructor's value"),
                () -> assertEquals(fromConstructor.getMessage(), fromBuilder.getMessage(),
                        "both refuse an absent event with the same message"));
    }

    @Test
    @DisplayName("the decider builder builds the constructor's value and refuses an absent kind")
    void builderBuildsDecider() {
        var canonical = Decider.builder().kind(DeciderKind.ROLE).role("review")
                .harness("opencode").model("model-" + Generators.integers(1, 99).next()).effort("high")
                .queueTaskId("qt-0123456789abcdef").build();
        var built = Decider.builder().kind(canonical.kind()).rule(canonical.rule()).role(canonical.role())
                .harness(canonical.harness()).model(canonical.model()).effort(canonical.effort())
                .queueTaskId(canonical.queueTaskId()).votes(canonical.votes()).channel(canonical.channel())
                .deviceId(canonical.deviceId()).answer(canonical.answer()).afterChat(canonical.afterChat())
                .waiverId(canonical.waiverId()).build();

        assertAll(
                () -> assertEquals(canonical, built, "the decider builder builds the constructor's value"),
                () -> assertThrows(NullPointerException.class, () -> Decider.builder().role("review").build(),
                        "the decider builder refuses an absent kind"));
    }

    @Test
    @DisplayName("the measurement builder builds the constructor's value and refuses an absent name")
    void builderBuildsMeasurement() {
        var canonical = Measurement.builder().name("overlap_paths").value(BigDecimal.valueOf(2))
                .comparator(Measurement.Comparator.GE).threshold(BigDecimal.valueOf(2))
                .source(Measurement.Source.UNIT).key("core.change-type").unitDigest("a".repeat(64)).build();
        var built = Measurement.builder().name(canonical.name()).value(canonical.value())
                .comparator(canonical.comparator()).threshold(canonical.threshold()).source(canonical.source())
                .key(canonical.key()).unitDigest(canonical.unitDigest()).build();

        assertAll(
                () -> assertEquals(canonical, built, "the measurement builder builds the constructor's value"),
                () -> assertThrows(NullPointerException.class,
                        () -> Measurement.builder().value(BigDecimal.valueOf(1)).build(),
                        "the measurement builder refuses an absent name"));
    }

    @Test
    @DisplayName("the record refuses a decided member on a corrected record and a corrected member on a decided record")
    void recordRefusesMembersOfTheOtherForm() {
        var decided = DecisionRecordCodecTest.decided(DeciderKind.ROLE);
        var corrected = DecisionRecordCodecTest.corrected();
        var at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_900_000_000L).next());

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> decided.toBuilder().cause(DecisionRecord.Cause.REVERTED).at(at).build(),
                        "a decided record should refuse cause"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> corrected.toBuilder().decisionPoint("outline.change-type").at(at).build(),
                        "a corrected record should refuse decision_point"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> decided.toBuilder().confidence(101).build(),
                        "a confidence above 100 should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> corrected.toBuilder().cause(null).build(),
                        "a corrected record should require cause"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> decided.toBuilder().decisionId("D-1").build(),
                        "a decision id with fewer than four digits should be refused"));
    }

    @Test
    @DisplayName("the decider's members are refused outside the context their kind describes")
    void deciderMembersAreRefusedOutsideTheirContext() {
        var decided = DecisionRecordCodecTest.decided(DeciderKind.ROLE);
        var corrected = DecisionRecordCodecTest.corrected();
        var waiverOnDecided = Decider.builder().kind(DeciderKind.OPERATOR).waiverId("W-1").build();
        var waiverOnReverted = Decider.builder().kind(DeciderKind.OPERATOR).waiverId("W-1").build();
        var answerOnCorrected = Decider.builder().kind(DeciderKind.OPERATOR).channel(DecisionRecord.Channel.CLI)
                .answer(DecisionRecord.AnswerKind.CHOSEN).build();

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> decided.toBuilder().decider(waiverOnDecided).build(),
                        "a waived operator decider is refused on a decided line"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> corrected.toBuilder().cause(DecisionRecord.Cause.REVERTED).decider(waiverOnReverted)
                                .build(),
                        "a waiver is refused with a cause other than overridden"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> corrected.toBuilder().cause(DecisionRecord.Cause.OVERRIDDEN).decider(answerOnCorrected)
                                .ref(null).build(),
                        "operator answer members are refused on a corrected line"));
    }
}
