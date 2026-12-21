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

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.easymock.Capture;
import org.easymock.CaptureType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.ScopeEnd;
import de.planmarshall.core.spi.ScopeStepNow;
import de.planmarshall.core.store.AuditRecord;
import de.planmarshall.runtime.start.HoldActs.ActRequest;
import de.planmarshall.runtime.start.HoldActs.CurrentHold;
import de.planmarshall.runtime.start.HoldActs.GitBaseline;
import de.planmarshall.runtime.start.HoldActs.StalledWorkerEnd;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The acts of the hold {@code overdue} (PLAN-CL-19 D4): {@code observe_now} makes the wait observe what it awaits
 * through {@link WaitObservation}, {@code cancel_run} is confirmed first and cancels the runs of the head through
 * {@link RunCancelPort}; both are audited with channel and device and answered with the hold as it then stands. The
 * ports are EasyMock doubles.
 */
@EnableGeneratorController
@DisplayName("Acts of the overdue hold")
class OverdueActsTest {

    private static final Instant AT = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    private static final String PROJECT_ID = RuntimeGenerators.projectIds().next();
    private static final String PLAN = RuntimeGenerators.planIds().next();
    private static final String WAIT_ID = Generators.letterStrings(4, 12).next();
    private static final String REASON = RuntimeGenerators.words().next();
    private static final Duration EXPECTED = Duration.ofSeconds(Generators.longs(10, 600).next());

    @TempDir
    Path base;

    private final WaitObservation observation = createMock(WaitObservation.class);
    private final RunCancelPort cancel = createMock(RunCancelPort.class);
    private final CurrentHold currentHolds = createMock(CurrentHold.class);
    private final AuditSink audit = createMock(AuditSink.class);

    private HoldActs acts() {
        return new HoldActs(base, PROJECT_ID, createNiceMock(LockManager.class), audit,
                Clock.fixed(AT, ZoneOffset.UTC), currentHolds, createNiceMock(ScopeStepNow.class),
                createNiceMock(StalledWorkerEnd.class), createNiceMock(ScopeEnd.class),
                createNiceMock(ReportSink.class), createNiceMock(HoldActs.EnrolmentRebaseline.class),
                createNiceMock(GitBaseline.class), new OverdueActs(observation, cancel));
    }

    private static Hold overdueHold() {
        return Hold.builder()
                .holdId("overdue:plan:" + PLAN + ":1")
                .kind(HoldKind.OVERDUE)
                .cause(Hold.Cause.NO_CHANGE)
                .since(AT)
                .tried(List.of())
                .awaited(Awaited.builder().kind(Awaited.Kind.WAIT).id(WAIT_ID).since(AT)
                        .duration(EXPECTED).lastObservedChange(AT).build())
                .scopeType(AuditRecord.Scope.PLAN)
                .scopeId(PLAN)
                .state(WAIT_ID)
                .callPath(List.of())
                .facts(Map.of("since_last_change_seconds", "300", "expected_duration_seconds", "100"))
                .build();
    }

    private static ActRequest request(Hold hold, String act, boolean confirmed, String deviceId) {
        return new ActRequest(hold, act, deviceId == null ? ScopeEnd.Channel.CLI : ScopeEnd.Channel.WEB,
                deviceId, REASON, confirmed, Map.of(), AT);
    }

    @Test
    @DisplayName("observe_now calls the observation port once, audited with channel and device, and answers the hold")
    void observeNowCallsPortAndAnswersHold() {
        var hold = overdueHold();
        var expected = WaitObservation.Request.builder().scopeType("plan").scopeId(PLAN).holdId(hold.holdId())
                .waitId(WAIT_ID).reason(REASON).channel(ScopeEnd.Channel.CLI).build();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.of(hold)).once();
        expect(observation.observeNow(eq(expected))).andReturn(WaitObservation.Result.observed()).once();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.of(hold)).once();
        Capture<AuditEvent> events = newCapture(CaptureType.ALL);
        audit.append(capture(events));
        expectLastCall().once();
        replay(currentHolds, observation, cancel, audit);

        var outcome = acts().act(request(hold, OverdueActs.OBSERVE_NOW, false, null));

        var held = assertInstanceOf(HoldActs.Outcome.StillHeld.class, outcome, "the hold still stands");
        assertAll("the observe_now act",
                () -> assertEquals(Hold.Cause.NO_CHANGE, held.cause(), "the answer keeps the cause"),
                () -> assertEquals("hold_acted", events.getValue().event(), "the observe_now act is audited"),
                () -> assertEquals("cli", events.getValue().details().get("channel"), "cli channel is audited"),
                () -> assertEquals(OverdueActs.OBSERVE_NOW, events.getValue().details().get("act"),
                        "the audit names observe_now"));
        verify(currentHolds, observation, cancel, audit);
    }

    @Test
    @DisplayName("a refresh failure after a successful act keeps the success audit and answers still held")
    void refreshFailureAfterPerformKeepsSuccessAudit() {
        var hold = overdueHold();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.of(hold)).once();
        expect(observation.observeNow(anyObject())).andReturn(WaitObservation.Result.observed()).once();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN))
                .andThrow(new UncheckedIOException(new IOException("hold read unavailable"))).once();
        Capture<AuditEvent> events = newCapture(CaptureType.ALL);
        audit.append(capture(events));
        expectLastCall().once();
        replay(currentHolds, observation, cancel, audit);

        var outcome = acts().act(request(hold, OverdueActs.OBSERVE_NOW, false, null));

        var held = assertInstanceOf(HoldActs.Outcome.StillHeld.class, outcome,
                "the performed act answers still held");
        assertAll(
                () -> assertEquals(Hold.Cause.NO_CHANGE, held.cause(), "the answer keeps the presented cause"),
                () -> assertEquals(AuditEvent.OUTCOME_SUCCEEDED, events.getValue().outcome(),
                        "only the success audit is written"));
        verify(currentHolds, observation, cancel, audit);
    }

    @Test
    @DisplayName("cancel_run is confirmed first and refuses before the port when not confirmed")
    void cancelRunRequiresConfirmation() {
        var hold = overdueHold();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.of(hold)).once();
        audit.append(anyObject());
        expectLastCall().once();
        replay(currentHolds, observation, cancel, audit);

        var outcome = acts().act(request(hold, OverdueActs.CANCEL_RUN, false, null));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "an unconfirmed cancel is refused");
        assertEquals("unconfirmed", refused.refusal(), "the refusal names the missing confirmation");
        verify(currentHolds, observation, cancel, audit);
    }

    @Test
    @DisplayName("a confirmed cancel_run cancels the head's runs through the port, audited, and answers the hold")
    void confirmedCancelRunCallsPort() {
        var hold = overdueHold();
        var device = "dev-" + Generators.strings("0123456789abcdef", 12, 12).next();
        var expected = RunCancelPort.Request.builder().scopeType("plan").scopeId(PLAN).holdId(hold.holdId())
                .waitId(WAIT_ID).reason(REASON).channel(ScopeEnd.Channel.WEB).deviceId(device).build();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.of(hold)).once();
        expect(cancel.cancelRuns(eq(expected))).andReturn(RunCancelPort.Result.cancelled()).once();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.of(hold)).once();
        Capture<AuditEvent> events = newCapture(CaptureType.ALL);
        audit.append(capture(events));
        expectLastCall().once();
        replay(currentHolds, observation, cancel, audit);

        var outcome = acts().act(request(hold, OverdueActs.CANCEL_RUN, true, device));

        assertInstanceOf(HoldActs.Outcome.StillHeld.class, outcome, "the hold still stands after cancel");
        assertAll("the cancel_run act",
                () -> assertEquals("web", events.getValue().details().get("channel"), "web channel is audited"),
                () -> assertEquals(device, events.getValue().details().get("device_id"),
                        "the paired device is audited"),
                () -> assertEquals(OverdueActs.CANCEL_RUN, events.getValue().details().get("act"),
                        "the audit names cancel_run"));
        verify(currentHolds, observation, cancel, audit);
    }

    @Test
    @DisplayName("an act on a hold already cleared is answered released and calls no port")
    void actOnClearedHoldAnswersReleased() {
        var hold = overdueHold();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.empty()).once();
        replay(currentHolds, observation, cancel, audit);

        var outcome = acts().act(request(hold, OverdueActs.OBSERVE_NOW, false, null));

        assertInstanceOf(HoldActs.Outcome.Released.class, outcome, "a cleared hold answers released");
        verify(currentHolds, observation, cancel, audit);
    }

    @Test
    @DisplayName("a port refusal answers the act refused and names the cause")
    void portRefusalAnswersRefused() {
        var hold = overdueHold();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.of(hold)).once();
        expect(observation.observeNow(anyObject()))
                .andReturn(WaitObservation.Result.refused(WaitObservation.Cause.NOT_OFFERED)).once();
        audit.append(anyObject());
        expectLastCall().once();
        replay(currentHolds, observation, cancel, audit);

        var outcome = acts().act(request(hold, OverdueActs.OBSERVE_NOW, false, null));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "the port refusal is answered");
        assertAll(
                () -> assertEquals("observation_refused", refused.refusal(), "the refusal names the observation"),
                () -> assertEquals("not_offered", refused.detail(), "the detail names the port cause"));
        verify(currentHolds, observation, cancel, audit);
    }

    @Test
    @DisplayName("an unknown act on an overdue hold is refused act_not_offered")
    void unknownActRefused() {
        var hold = overdueHold();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.of(hold)).once();
        audit.append(anyObject());
        expectLastCall().once();
        replay(currentHolds, observation, cancel, audit);

        var outcome = acts().act(request(hold, "bogus", false, null));

        assertEquals("act_not_offered",
                assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "the unknown act is refused")
                        .refusal(), "the refusal names the unknown act");
        verify(currentHolds, observation, cancel, audit);
    }

    @Test
    @DisplayName("driving HoldActs with an unknown act calls no overdue port and keeps the hold")
    void holdActsWithNoActCallsNoPort() {
        var hold = overdueHold();
        WaitObservation strictObservation = createMock(WaitObservation.class);
        RunCancelPort strictCancel = createMock(RunCancelPort.class);
        replay(strictObservation, strictCancel);
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.of(hold)).once();
        audit.append(anyObject());
        expectLastCall().once();
        replay(currentHolds, audit);
        var target = new HoldActs(base, PROJECT_ID, createNiceMock(LockManager.class), audit,
                Clock.fixed(AT, ZoneOffset.UTC), currentHolds, createNiceMock(ScopeStepNow.class),
                createNiceMock(StalledWorkerEnd.class), createNiceMock(ScopeEnd.class),
                createNiceMock(ReportSink.class), createNiceMock(HoldActs.EnrolmentRebaseline.class),
                createNiceMock(GitBaseline.class), new OverdueActs(strictObservation, strictCancel));

        var outcome = target.act(request(hold, "bogus", false, null));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "the unknown act is refused");
        assertAll(
                () -> assertEquals("act_not_offered", refused.refusal(), "the refusal names the unknown act"),
                () -> assertNotNull(hold.holdId(), "the untouched hold keeps its identity"));
        verify(strictObservation, strictCancel, currentHolds, audit);
    }

    @Test
    @DisplayName("a port failure during an overdue act carries its own cause")
    void portFailureDuringOverdueActCarriesOwnCause() {
        var hold = overdueHold();
        expect(observation.observeNow(anyObject()))
                .andThrow(new UncheckedIOException(new IOException("store down"))).once();
        replay(observation);

        var outcome = new OverdueActs(observation, cancel).act(request(hold, OverdueActs.OBSERVE_NOW, false, null),
                hold);

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "the port failure is refused");
        assertAll("the refusal names the observation failure as its own cause",
                () -> assertEquals("observation_failed", refused.refusal(),
                        "the refusal is observation_failed, not store_unreadable"),
                () -> assertNotNull(refused.detail(), "the refusal carries its detail"));
        verify(observation);
    }

    @Test
    @DisplayName("an observation port failure with a null message still carries a detail and audits")
    void observationFailureWithNullMessageUsesFallbackDetail() {
        var hold = overdueHold();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.of(hold)).once();
        expect(observation.observeNow(anyObject()))
                .andThrow(new UncheckedIOException(null, new IOException(RuntimeGenerators.words().next()))).once();
        audit.append(anyObject());
        expectLastCall().once();
        replay(currentHolds, observation, cancel, audit);

        var outcome = acts().act(request(hold, OverdueActs.OBSERVE_NOW, false, null));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "the port failure is refused");
        assertAll("a null exception message still yields a non-null detail",
                () -> assertEquals("observation_failed", refused.refusal(), "the refusal names observation_failed"),
                () -> assertEquals("UncheckedIOException", refused.detail(), "the detail falls back to the type"));
        verify(currentHolds, observation, cancel, audit);
    }

    @Test
    @DisplayName("a cancel port failure with a null message still carries a detail and audits")
    void cancelFailureWithNullMessageUsesFallbackDetail() {
        var hold = overdueHold();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.of(hold)).once();
        expect(cancel.cancelRuns(anyObject()))
                .andThrow(new UncheckedIOException(null, new IOException(RuntimeGenerators.words().next()))).once();
        audit.append(anyObject());
        expectLastCall().once();
        replay(currentHolds, observation, cancel, audit);

        var outcome = acts().act(request(hold, OverdueActs.CANCEL_RUN, true, null));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "the port failure is refused");
        assertAll("a null cancel exception message yields a non-null detail",
                () -> assertEquals("cancel_failed", refused.refusal(), "the refusal names cancel_failed"),
                () -> assertEquals("UncheckedIOException", refused.detail(), "the detail falls back to the type"));
        verify(currentHolds, observation, cancel, audit);
    }
}
