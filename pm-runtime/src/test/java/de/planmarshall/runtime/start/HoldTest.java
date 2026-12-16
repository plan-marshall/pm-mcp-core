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

import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.planmarshall.core.store.AuditRecord;
import de.planmarshall.core.store.WorkflowStatus;

/**
 * The one hold record and its closed kinds (PLAN-CL-17 D1): every kind builds with its causes and refuses a cause
 * of another kind, no representation carries an {@code operator_command}, and the stalled hold keeps its position
 * and ids. The wire names are the contract.
 */
@DisplayName("Hold record and its closed kinds")
class HoldTest {

    private static final Instant AT = Instant.parse("2026-12-15T10:00:00Z");
    private static final String RECORDED = "0".repeat(64);
    private static final String CURRENT = "1".repeat(64);

    private static Hold.HoldBuilder base(HoldKind kind, Hold.Cause cause) {
        return Hold.builder()
                .holdId(kind.wireName() + ":rb-test")
                .kind(kind)
                .cause(cause)
                .since(AT)
                .tried(List.of())
                .scopeType(AuditRecord.Scope.PLAN)
                .scopeId("workflow-engine")
                .state("execute.run")
                .callPath(List.of("execute.start"));
    }

    @ParameterizedTest
    @CsvSource({
            "STALLED, NO_PROGRESS",
            "OVERDUE, NO_CHANGE",
            "OVERDUE, LONG_RUNNING",
            "CONDITION, PRECONDITION_UNMET",
            "CONDITION, FOOTPRINT_VIOLATION",
            "HELD, LOST",
            "HELD, INFEASIBLE",
            "HELD, ROW_UNKNOWN",
            "HELD, ROW_NOT_LAUNCHABLE",
            "HELD, SPEC_UNREADABLE",
            "LANDING_FAILED, EJECTED",
            "LANDING_FAILED, CLOSED",
            "LANDING_FAILED, TIMED_OUT",
            "LANDING_FAILED, CANCELLED",
            "LANDING_FAILED, REFUSED_MERGE",
            "LANDING_FAILED, REFUSED_PUSH"
    })
    @DisplayName("each kind builds with every one of its causes (wire names are the contract)")
    void kindBuildsWithItsCauses(HoldKind kind, Hold.Cause cause) {
        var hold = base(kind, cause).build();

        assertEquals(kind, hold.kind(), "the hold carries its kind");
        assertEquals(cause, hold.cause(), "the hold carries its cause");
        assertEquals(kind, cause.kind(), "the cause belongs to the kind it was built with");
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
        var store = WorkflowStatus.Integrity.builder()
                .kind("store_tampered")
                .store("mcp/status.json")
                .recordedDigest(RECORDED)
                .currentDigest(CURRENT)
                .parts(List.of())
                .build();
        var git = WorkflowStatus.Integrity.builder()
                .kind("git_metadata_changed")
                .parts(List.of(new WorkflowStatus.Integrity.GitPart("config", RECORDED, CURRENT, null)))
                .build();
        var enrolment = WorkflowStatus.Integrity.builder()
                .kind("enrolment_tampered")
                .store("project.json")
                .recordedDigest(RECORDED)
                .currentDigest(CURRENT)
                .parts(List.of())
                .build();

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
                .id("g-0123456789abcdef")
                .since(AT)
                .build();
        var correlations = CorrelationIds.builder().jobId("g-0123456789abcdef").build();
        var stalled = StalledScopeDetector.StalledHold.builder()
                .scopeType(AuditRecord.Scope.PLAN)
                .scopeId("workflow-engine")
                .state("execute.run")
                .cause(StalledScopeDetector.Cause.NO_PROGRESS)
                .idleSince(AT)
                .idleSeconds(900L)
                .callPath(List.of("execute.start"))
                .instanceVersion(3)
                .awaited(awaited)
                .correlationIds(correlations)
                .build();

        var hold = stalled.toHold();

        assertEquals(HoldKind.STALLED, hold.kind(), "the converted hold is of kind stalled");
        assertEquals("execute.run", hold.state(), "the position state is kept");
        assertEquals(List.of("execute.start"), hold.callPath(), "the call path is kept");
        assertEquals(3, hold.instanceVersion(), "the instance version is kept");
        assertEquals(awaited, hold.awaited(), "the awaited object is kept");
        assertEquals(correlations, hold.correlationIds(), "the correlation ids are kept");
        assertEquals(AT, hold.since(), "the idle start is the hold's since");
        assertEquals("900", hold.facts().get("idle_seconds"), "the idle span rides in the facts");
    }

    @Test
    @DisplayName("each kind offers its acts and the scope's cancel")
    void eachKindOffersActsAndCancel() {
        var store = WorkflowStatus.Integrity.builder()
                .kind("store_tampered")
                .store("mcp/status.json")
                .recordedDigest(RECORDED)
                .currentDigest(CURRENT)
                .parts(List.of())
                .build();
        var git = WorkflowStatus.Integrity.builder()
                .kind("git_metadata_changed")
                .parts(List.of(new WorkflowStatus.Integrity.GitPart("config", RECORDED, CURRENT, null)))
                .build();

        assertEquals(List.of("retry_now", "recycle_worker", "cancel"),
                base(HoldKind.STALLED, Hold.Cause.NO_PROGRESS).build().offeredActs(),
                "a stalled hold offers its two acts and the cancel");
        assertEquals(List.of("accept-edit", "rebaseline", "cancel"),
                base(HoldKind.INTEGRITY_HOLD, Hold.Cause.STORE_TAMPERED).integrityCauses(List.of(store, git))
                        .build().offeredActs(),
                "an integrity hold offers each cause its act and the cancel");
        assertEquals(List.of("observe_now", "cancel_run", "cancel"),
                base(HoldKind.OVERDUE, Hold.Cause.NO_CHANGE).build().offeredActs(),
                "an overdue hold offers its acts and the cancel");
        assertEquals(List.of("retry", "cancel"),
                base(HoldKind.HELD, Hold.Cause.LOST).build().offeredActs(),
                "a held item offers retry and the cancel");
        assertEquals(List.of("retry", "cancel"),
                base(HoldKind.LANDING_FAILED, Hold.Cause.EJECTED).build().offeredActs(),
                "a failed landing offers retry and the cancel");
        assertEquals(List.of("retry", "give_up", "cancel"),
                base(HoldKind.LANDING_FAILED, Hold.Cause.CLOSED).facts(Map.of("landing_kind", "removal")).build()
                        .offeredActs(),
                "a removal landing also offers give_up");
        assertEquals(List.of("cancel"),
                base(HoldKind.CONDITION, Hold.Cause.PRECONDITION_UNMET).build().offeredActs(),
                "a condition hold offers the cancel beside its owed dialogues");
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
}
