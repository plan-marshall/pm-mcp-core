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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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

/**
 * The acts of the hold {@code stalled} (PLAN-CL-17 D2): {@code retry_now} steps the scope through the step port,
 * {@code recycle_worker} ends the worker of the stalled task through its port, each runs once and answers with the
 * hold as it then stands, and a stale act changes nothing. The ports are EasyMock doubles.
 */
@DisplayName("Acts of the stalled hold")
class HoldActsTest {

    private static final Instant AT = Instant.parse("2026-12-15T10:00:00Z");
    private static final String GENERATION = "g-0123456789abcdef";

    @TempDir
    Path base;

    private final CurrentHold currentHolds = createMock(CurrentHold.class);
    private final ScopeStepNow stepNow = createMock(ScopeStepNow.class);
    private final StalledWorkerEnd workers = createMock(StalledWorkerEnd.class);
    private final ScopeEnd scopeEnd = createMock(ScopeEnd.class);
    private final ReportSink reports = createMock(ReportSink.class);
    private final HoldActs.EnrolmentRebaseline enrolments = createMock(HoldActs.EnrolmentRebaseline.class);
    private final GitBaseline gitBaseline = createMock(GitBaseline.class);
    private final AuditSink audit = createMock(AuditSink.class);
    private final LockManager locks = createMock(LockManager.class);

    private HoldActs acts() {
        return new HoldActs(base, "project-under-test", locks, audit, Clock.fixed(AT, java.time.ZoneOffset.UTC),
                currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline);
    }

    private static Hold stalledHold() {
        return Hold.builder()
                .holdId("stalled:plan:workflow-engine:1")
                .kind(HoldKind.STALLED)
                .cause(Hold.Cause.NO_PROGRESS)
                .since(AT)
                .scopeType(AuditRecord.Scope.PLAN)
                .scopeId("workflow-engine")
                .state("execute.run")
                .callPath(List.of())
                .facts(Map.of("idle_seconds", "900"))
                .build();
    }

    private static ActRequest request(Hold hold, String act, Map<String, String> arguments) {
        return new ActRequest(hold, act, ScopeEnd.Channel.CLI, null, "the scope is stuck", false, arguments, AT);
    }

    @Test
    @DisplayName("retry_now steps the scope once through the port and answers with the hold as it then stands")
    void retryNowStepsOnceAndAnswers() {
        var hold = stalledHold();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, "workflow-engine"))
                .andReturn(Optional.of(hold)).once();
        expect(stepNow.stepNow(EasyMock.anyObject(ScopeStepNow.StepNow.class)))
                .andReturn(ScopeStepNow.Result.stepped()).once();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, "workflow-engine"))
                .andReturn(Optional.empty()).once();
        audit.append(EasyMock.anyObject());
        EasyMock.expectLastCall().once();
        replay(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);

        var outcome = acts().act(request(hold, "retry_now", Map.of()));

        assertInstanceOf(HoldActs.Outcome.Released.class, outcome, "the stepped scope released its hold");
        verify(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);
    }

    @Test
    @DisplayName("recycle_worker ends the stalled worker once and answers still held when it stands")
    void recycleWorkerEndsOnceAndAnswersStillHeld() {
        var hold = stalledHold();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, "workflow-engine"))
                .andReturn(Optional.of(hold)).once();
        expect(workers.endStalledWorker(GENERATION)).andReturn(true).once();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, "workflow-engine"))
                .andReturn(Optional.of(hold)).once();
        audit.append(EasyMock.anyObject());
        EasyMock.expectLastCall().once();
        replay(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);

        var outcome = acts().act(request(hold, "recycle_worker", Map.of("generation_id", GENERATION)));

        var held = assertInstanceOf(HoldActs.Outcome.StillHeld.class, outcome,
                "the hold stands as it stood before");
        assertEquals(Hold.Cause.NO_PROGRESS, held.cause(), "the answer stills held with its cause");
        verify(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);
    }

    @Test
    @DisplayName("a recycle the re-offer budget refuses answers still held and runs no step")
    void recycleRefusedByBudgetAnswersStillHeld() {
        var hold = stalledHold();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, "workflow-engine"))
                .andReturn(Optional.of(hold)).once();
        expect(workers.endStalledWorker(GENERATION)).andReturn(false).once();
        audit.append(EasyMock.anyObject());
        EasyMock.expectLastCall().once();
        replay(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);

        var outcome = acts().act(request(hold, "recycle_worker", Map.of("generation_id", GENERATION)));

        assertInstanceOf(HoldActs.Outcome.StillHeld.class, outcome, "the budget refusal leaves the hold standing");
        verify(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);
    }

    @Test
    @DisplayName("an act on a scope that is no longer stalled is answered released and changes nothing")
    void staleActChangesNothing() {
        var hold = stalledHold();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, "workflow-engine"))
                .andReturn(Optional.empty()).once();
        replay(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);

        var outcome = acts().act(request(hold, "retry_now", Map.of()));

        assertInstanceOf(HoldActs.Outcome.Released.class, outcome, "the stale act is answered released");
        verify(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);
    }

    @Test
    @DisplayName("the step port receives the scope, the reason and the channel of the act")
    void stepPortReceivesActFacts() {
        var hold = stalledHold();
        var expected = new ScopeStepNow.StepNow("plan", "workflow-engine", "the scope is stuck",
                ScopeEnd.Channel.CLI, null);
        expect(currentHolds.currentHold(eq(AuditRecord.Scope.PLAN), eq("workflow-engine")))
                .andReturn(Optional.of(hold)).once();
        expect(stepNow.stepNow(eq(expected))).andReturn(ScopeStepNow.Result.stepped()).once();
        expect(currentHolds.currentHold(eq(AuditRecord.Scope.PLAN), eq("workflow-engine")))
                .andReturn(Optional.of(hold)).once();
        audit.append(EasyMock.anyObject());
        EasyMock.expectLastCall().once();
        replay(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);

        acts().act(request(hold, "retry_now", Map.of()));

        verify(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);
    }
}
