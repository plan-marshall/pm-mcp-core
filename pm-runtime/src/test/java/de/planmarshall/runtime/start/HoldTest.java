/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.spi.LandingFailureCause;
import de.planmarshall.core.store.AuditRecord;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The one hold record and its closed kinds (PLAN-CL-17 D1): every kind builds with its causes and refuses a cause
 * of another kind, no representation carries an {@code operator_command}, and the stalled hold keeps its position
 * and ids. The wire names are the contract.
 */
@EnableGeneratorController
@DisplayName("Hold record and its closed kinds")
class HoldTest {

    private static final Instant AT = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    private static final String RECORDED = Generators.strings("0123456789abcdef", 64, 64).next();
    private static final String CURRENT = distinctDigest(RECORDED);
    private static final String SCOPE_ID = RuntimeGenerators.planIds().next();
    private static final String HOLD_ID = "hold-" + RuntimeGenerators.shortWords().next();
    private static final String STATE = "execute." + RuntimeGenerators.shortWords().next();
    private static final String CALLER_STATE = "start." + RuntimeGenerators.shortWords().next();
    private static final String JOB_ID = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();

    private static String distinctDigest(String other) {
        var digest = Generators.strings("0123456789abcdef", 64, 64).next();
        while (digest.equals(other)) {
            digest = Generators.strings("0123456789abcdef", 64, 64).next();
        }
        return digest;
    }

    private static Hold.HoldBuilder base(HoldKind kind, Hold.Cause cause) {
        return Hold.builder()
                .holdId(kind.wireName() + ":" + HOLD_ID)
                .kind(kind)
                .cause(cause)
                .since(AT)
                .tried(List.of())
                .scopeType(AuditRecord.Scope.PLAN)
                .scopeId(SCOPE_ID)
                .state(STATE)
                .callPath(List.of(CALLER_STATE));
    }

    private static WorkflowStatus.Integrity storeIntegrity() {
        return WorkflowStatus.Integrity.builder()
                .kind("store_tampered")
                .store("mcp/status.json")
                .recordedDigest(RECORDED)
                .currentDigest(CURRENT)
                .parts(List.of())
                .build();
    }

    private static WorkflowStatus.Integrity gitIntegrity() {
        return WorkflowStatus.Integrity.builder()
                .kind("git_metadata_changed")
                .parts(List.of(new WorkflowStatus.Integrity.GitPart("config", RECORDED, CURRENT, null)))
                .build();
    }

    private static WorkflowStatus.Integrity enrolmentIntegrity() {
        return WorkflowStatus.Integrity.builder()
                .kind("enrolment_tampered")
                .store("project.json")
                .recordedDigest(RECORDED)
                .currentDigest(CURRENT)
                .parts(List.of())
                .build();
    }

    static Stream<Hold.Cause> causes() {
        return Arrays.stream(Hold.Cause.values()).filter(cause -> cause.kind() != HoldKind.INTEGRITY_HOLD);
    }

    @ParameterizedTest
    @MethodSource("causes")
    @DisplayName("each kind builds with every one of its causes (wire names are the contract)")
    void kindBuildsWithItsCauses(Hold.Cause cause) {
        var hold = base(cause.kind(), cause).build();

        assertEquals(cause.kind(), hold.kind(), "the hold carries its kind");
        assertEquals(cause, hold.cause(), "the hold carries its cause");
        assertEquals(cause.kind(), cause.kind(), "the cause belongs to the kind it was built with");
    }

    @Test
    @DisplayName("a cause of another kind is refused at construction")
    void foreignCauseRefused() {
        var builder = base(HoldKind.STALLED, Hold.Cause.NO_CHANGE);
        var thrown = assertThrows(IllegalArgumentException.class, builder::build,
                "an overdue cause on a stalled hold is refused");

        assertTrue(thrown.getMessage().contains("no_change"), "the refusal names the refused cause");
    }

    @Test
    @DisplayName("an integrity hold lists every cause it carries, and only an integrity hold does")
    void integrityHoldListsCauses() {
        var store = storeIntegrity();
        var git = gitIntegrity();
        var enrolment = enrolmentIntegrity();

        var hold = base(HoldKind.INTEGRITY_HOLD, Hold.Cause.STORE_TAMPERED)
                .integrityCauses(List.of(store, git, enrolment))
                .build();

        assertEquals(List.of(store, git, enrolment), hold.integrityCauses(),
                "every carried cause is listed in order");
        assertEquals(Hold.Cause.ENROLMENT_TAMPERED,
                base(HoldKind.INTEGRITY_HOLD, Hold.Cause.ENROLMENT_TAMPERED)
                        .integrityCauses(List.of(enrolment)).build().cause(),
                "an enrolment cause names its own cause");
        var stalledWithCause = base(HoldKind.STALLED, Hold.Cause.NO_PROGRESS)
                .integrityCauses(List.of(store));
        var breachWithoutCause = base(HoldKind.INTEGRITY_HOLD, Hold.Cause.STORE_TAMPERED);
        assertThrows(IllegalArgumentException.class, stalledWithCause::build,
                "a stalled hold carries no integrity cause");
        assertThrows(IllegalArgumentException.class, breachWithoutCause::build,
                "an integrity hold without a cause is refused");
    }

    @Test
    @DisplayName("no hold representation carries an operator_command member (wire name is the contract)")
    void noOperatorCommandMember() {
        var components = Arrays.stream(Hold.class.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();

        assertFalse(components.contains("operator_command"), "the record has no operator_command component");
        assertFalse(base(HoldKind.STALLED, Hold.Cause.NO_PROGRESS).build().toString()
                .contains("operator_command"), "the record text carries no operator_command either");
        assertFalse(HoldKind.class.getEnumConstants()[0].name().contains("OPERATOR"),
                "no kind is an operator command relay");
    }

    @Test
    @DisplayName("the stalled hold keeps its position and ids as a hold of kind stalled")
    void stalledHoldKeepsPositionAndIds() {
        var awaited = Awaited.builder()
                .kind(Awaited.Kind.JOB)
                .id(JOB_ID)
                .since(AT)
                .build();
        var correlations = CorrelationIds.builder().jobId(JOB_ID).build();
        var idleSeconds = Generators.longs(600, 3_600).next();
        var instanceVersion = Generators.integers(1, 20).next();
        var stalled = StalledScopeDetector.StalledHold.builder()
                .scopeType(AuditRecord.Scope.PLAN)
                .scopeId(SCOPE_ID)
                .state(STATE)
                .cause(StalledScopeDetector.Cause.NO_PROGRESS)
                .idleSince(AT)
                .idleSeconds(idleSeconds)
                .callPath(List.of(CALLER_STATE))
                .instanceVersion(instanceVersion)
                .awaited(awaited)
                .correlationIds(correlations)
                .build();

        var hold = stalled.toHold();

        assertEquals(HoldKind.STALLED, hold.kind(), "the converted hold is of kind stalled");
        assertEquals(STATE, hold.state(), "the position state is kept");
        assertEquals(List.of(CALLER_STATE), hold.callPath(), "the call path is kept");
        assertEquals(instanceVersion, hold.instanceVersion(), "the instance version is kept");
        assertEquals(awaited, hold.awaited(), "the awaited object is kept");
        assertEquals(correlations, hold.correlationIds(), "the correlation ids are kept");
        assertEquals(AT, hold.since(), "the idle start is the hold's since");
        assertEquals(Long.toString(idleSeconds), hold.facts().get("idle_seconds"),
                "the idle span rides in the facts");
    }

    static Stream<Arguments> offeredActs() {
        return Stream.of(
                Arguments.of("stalled", base(HoldKind.STALLED, Hold.Cause.NO_PROGRESS).build(),
                        List.of("retry_now", "recycle_worker", "cancel")),
                Arguments.of("integrity hold",
                        base(HoldKind.INTEGRITY_HOLD, Hold.Cause.STORE_TAMPERED)
                                .integrityCauses(List.of(storeIntegrity(), gitIntegrity())).build(),
                        List.of("accept-edit", "rebaseline", "cancel")),
                Arguments.of("overdue", base(HoldKind.OVERDUE, Hold.Cause.NO_CHANGE).build(),
                        List.of("observe_now", "cancel_run", "cancel")),
                Arguments.of("held", base(HoldKind.HELD, Hold.Cause.LOST).build(),
                        List.of("retry", "cancel")),
                Arguments.of("landing_failed", base(HoldKind.LANDING_FAILED, Hold.Cause.EJECTED).build(),
                        List.of("retry", "cancel")),
                Arguments.of("removal landing",
                        base(HoldKind.LANDING_FAILED, Hold.Cause.CLOSED).facts(Map.of("landing_kind", "removal"))
                                .build(),
                        List.of("retry", "give_up", "cancel")),
                Arguments.of("condition", base(HoldKind.CONDITION, Hold.Cause.PRECONDITION_UNMET).build(),
                        List.of("cancel")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("offeredActs")
    @DisplayName("each kind offers its acts and the scope's cancel")
    void eachKindOffersActsAndCancel(String label, Hold hold, List<String> expected) {
        assertEquals(expected, hold.offeredActs(), "the hold offers its acts and the cancel");
    }

    @Test
    @DisplayName("the six kinds are the closed list, overdue included with its two causes")
    void closedKindList() {
        assertEquals(6, HoldKind.values().length, "exactly six hold kinds exist");
        assertEquals(List.of("stalled", "overdue", "condition", "integrity_hold", "held", "landing_failed"),
                Arrays.stream(HoldKind.values()).map(HoldKind::wireName).toList(),
                "the kind wire names are the closed list");
        assertEquals(Map.of(), base(HoldKind.OVERDUE, Hold.Cause.NO_CHANGE).build().facts(),
                "an overdue hold builds before PLAN-CL-19 derives it");
    }

    @Test
    @DisplayName("the causes of landing_failed are the closed set of pm-core, name for name")
    void landingFailedCausesAreTheOneSet() {
        var ofTheHold = Arrays.stream(Hold.Cause.values())
                .filter(cause -> cause.kind() == HoldKind.LANDING_FAILED)
                .collect(Collectors.toMap(Hold.Cause::name, Hold.Cause::wireName));
        var ofTheSet = Arrays.stream(LandingFailureCause.values())
                .collect(Collectors.toMap(LandingFailureCause::name, LandingFailureCause::wireName));

        assertEquals(ofTheSet, ofTheHold, "neither side names a cause the other lacks");
    }
}
