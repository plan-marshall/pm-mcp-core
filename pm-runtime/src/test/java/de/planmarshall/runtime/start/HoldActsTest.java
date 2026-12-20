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
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import org.easymock.Capture;
import org.easymock.CaptureType;
import org.easymock.EasyMock;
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
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ScopeIntegrity;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.start.HoldActs.ActRequest;
import de.planmarshall.runtime.start.HoldActs.CurrentHold;
import de.planmarshall.runtime.start.HoldActs.GitBaseline;
import de.planmarshall.runtime.start.HoldActs.StalledWorkerEnd;
import de.planmarshall.runtime.test.AuditSinkDoubles;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The acts of the hold {@code stalled} (PLAN-CL-17 D2): {@code retry_now} steps the scope through the step port,
 * {@code recycle_worker} ends the worker of the stalled task through its port, each runs once and answers with the
 * hold as it then stands, and a stale act changes nothing. The ports are EasyMock doubles.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Acts of the stalled hold")
class HoldActsTest {

    private static final Instant AT = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    private static final String PROJECT_ID = RuntimeGenerators.projectIds().next();
    private static final String PLAN = RuntimeGenerators.planIds().next();
    private static final String OTHER_PLAN = distinctPlan(PLAN);
    private static final String THIRD_PLAN = distinctPlan(PLAN, OTHER_PLAN);
    private static final String STORE = RuntimeGenerators.shortWords().next() + ".json";
    private static final String OTHER_STORE = "other-" + STORE;
    private static final String ENROLMENT_STORE = PROJECT_ID + ".json";
    private static final String GENERATION = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
    private static final String REASON = RuntimeGenerators.words().next();

    private static String distinctPlan(String... excluded) {
        var planId = RuntimeGenerators.planIds().next();
        while (Arrays.asList(excluded).contains(planId)) {
            planId = RuntimeGenerators.planIds().next();
        }
        return planId;
    }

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

    private static OverdueActs overdueActs() {
        WaitObservation observation = EasyMock.createNiceMock(WaitObservation.class);
        RunCancelPort cancel = EasyMock.createNiceMock(RunCancelPort.class);
        EasyMock.replay(observation, cancel);
        return new OverdueActs(observation, cancel);
    }

    private HoldActs acts() {
        return new HoldActs(base, PROJECT_ID, locks, audit, Clock.fixed(AT, ZoneOffset.UTC),
                currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, overdueActs());
    }

    private static Hold stalledHold() {
        return Hold.builder()
                .holdId("stalled:plan:" + PLAN + ":1")
                .kind(HoldKind.STALLED)
                .cause(Hold.Cause.NO_PROGRESS)
                .since(AT)
                .scopeType(AuditRecord.Scope.PLAN)
                .scopeId(PLAN)
                .state("execute.run")
                .callPath(List.of())
                .facts(Map.of("idle_seconds", "900"))
                .build();
    }

    private static ActRequest request(Hold hold, String act, Map<String, String> arguments) {
        return new ActRequest(hold, act, ScopeEnd.Channel.CLI, null, REASON, false, arguments, AT);
    }

    @Test
    @DisplayName("retry_now steps the scope once through the port and answers with the hold as it then stands")
    void retryNowStepsOnceAndAnswers() {
        var hold = stalledHold();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN))
                .andReturn(Optional.of(hold)).once();
        expect(stepNow.stepNow(EasyMock.anyObject(ScopeStepNow.StepNow.class)))
                .andReturn(ScopeStepNow.Result.stepped()).once();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN))
                .andReturn(Optional.empty()).once();
        audit.append(EasyMock.anyObject());
        EasyMock.expectLastCall().once();
        Capture<ReportKind> kinds = newCapture(CaptureType.ALL);
        Capture<ReportFrom> froms = newCapture(CaptureType.ALL);
        Capture<Map<String, String>> subjects = newCapture(CaptureType.ALL);
        Capture<Map<String, String>> bodies = newCapture(CaptureType.ALL);
        expect(reports.report(EasyMock.capture(kinds), EasyMock.capture(froms), EasyMock.capture(subjects),
                EasyMock.capture(bodies), EasyMock.anyObject())).andReturn(null).once();
        replay(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);

        var outcome = acts().act(request(hold, "retry_now", Map.of()));

        assertAll(
                () -> assertInstanceOf(HoldActs.Outcome.Released.class, outcome,
                        "the stepped scope released its hold"),
                () -> assertEquals(ReportKind.PLAN_HOLD_RELEASED, kinds.getValue(),
                        "the stalled act reports the hold released"),
                () -> assertEquals(ReportFrom.plan(PROJECT_ID, PLAN), froms.getValue(),
                        "the report comes from the project and the plan"),
                () -> assertEquals(PLAN, subjects.getValue().get("scope_id"),
                        "the subject names the plan"),
                () -> assertEquals("retry_now", bodies.getValue().get("act"),
                        "the body names the act"));
        verify(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);
    }

    @Test
    @DisplayName("recycle_worker ends the stalled worker once and answers still held when it stands")
    void recycleWorkerEndsOnceAndAnswersStillHeld() {
        var hold = stalledHold();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN))
                .andReturn(Optional.of(hold)).once();
        expect(workers.endStalledWorker(GENERATION)).andReturn(true).once();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN))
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
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN))
                .andReturn(Optional.of(hold)).once();
        expect(workers.endStalledWorker(GENERATION)).andReturn(false).once();
        Capture<AuditEvent> events = newCapture(CaptureType.ALL);
        audit.append(EasyMock.capture(events));
        EasyMock.expectLastCall().once();
        replay(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);

        var outcome = acts().act(request(hold, "recycle_worker", Map.of("generation_id", GENERATION)));

        assertAll(
                () -> assertInstanceOf(HoldActs.Outcome.StillHeld.class, outcome,
                        "the budget refusal leaves the hold standing"),
                () -> assertEquals(AuditEvent.OUTCOME_FAILED, events.getValue().outcome(),
                        "the refused act is audited as failed"));
        verify(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);
    }

    @Test
    @DisplayName("an act on a scope that is no longer stalled is answered released and changes nothing")
    void staleActChangesNothing() {
        var hold = stalledHold();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN))
                .andReturn(Optional.empty()).once();
        replay(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);

        var outcome = acts().act(request(hold, "retry_now", Map.of()));

        assertInstanceOf(HoldActs.Outcome.Released.class, outcome, "the stale act is answered released");
        verify(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);
    }

    @Test
    @DisplayName("a step the port refuses answers step_refused and is audited as failed")
    void stepRefusedAnswersRefused() {
        var hold = stalledHold();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN))
                .andReturn(Optional.of(hold)).once();
        expect(stepNow.stepNow(EasyMock.anyObject(ScopeStepNow.StepNow.class)))
                .andReturn(ScopeStepNow.Result.refused(ScopeStepNow.Cause.NOT_OFFERED)).once();
        audit.append(EasyMock.anyObject());
        EasyMock.expectLastCall().once();
        replay(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);

        var outcome = acts().act(request(hold, "retry_now", Map.of()));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "the port refusal is answered");
        assertEquals("step_refused", refused.refusal(), "the refusal names the step refusal");
        verify(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);
    }

    @Test
    @DisplayName("recycle_worker without a generation id and an unknown act are refused")
    void invalidArgumentsRefused() {
        var hold = stalledHold();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN))
                .andReturn(Optional.of(hold)).times(2);
        audit.append(EasyMock.anyObject());
        EasyMock.expectLastCall().times(2);
        replay(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);

        var missing = acts().act(request(hold, "recycle_worker", Map.of()));
        var unknown = acts().act(request(hold, "bogus_act", Map.of()));

        assertAll(
                () -> assertEquals("invalid_link_args",
                        assertInstanceOf(HoldActs.Outcome.Refused.class, missing, "the missing id is refused")
                                .refusal(), "the refusal names the missing generation id"),
                () -> assertEquals("act_not_offered",
                        assertInstanceOf(HoldActs.Outcome.Refused.class, unknown, "the unknown act is refused")
                                .refusal(), "the refusal names the unknown act"));
        verify(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);
    }

    @Test
    @DisplayName("the step port receives the scope, the reason and the channel of the act")
    void stepPortReceivesActFacts() {
        var hold = stalledHold();
        var expected = new ScopeStepNow.StepNow("plan", PLAN, REASON,
                ScopeEnd.Channel.CLI, null);
        expect(currentHolds.currentHold(eq(AuditRecord.Scope.PLAN), eq(PLAN)))
                .andReturn(Optional.of(hold)).once();
        expect(stepNow.stepNow(eq(expected))).andReturn(ScopeStepNow.Result.stepped()).once();
        expect(currentHolds.currentHold(eq(AuditRecord.Scope.PLAN), eq(PLAN)))
                .andReturn(Optional.of(hold)).once();
        audit.append(EasyMock.anyObject());
        EasyMock.expectLastCall().once();
        replay(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);

        acts().act(request(hold, "retry_now", Map.of()));

        verify(currentHolds, stepNow, workers, scopeEnd, reports, enrolments, gitBaseline, audit, locks);
    }

    // --- D3: the acts of the integrity hold, over real stores -------------------------------

    private static final Instant RELEASED_AT = AT.plusSeconds(600);

    private Capture<AuditEvent> storeAuditEvents;
    private FileLockManager storeLocks;

    private HoldActs storeActs(GitBaseline git, HoldActs.EnrolmentRebaseline enrol) {
        storeAuditEvents = newCapture(CaptureType.ALL);
        var sink = AuditSinkDoubles.capturing(storeAuditEvents);
        storeLocks = new FileLockManager(sink);
        return new HoldActs(base, PROJECT_ID, storeLocks, sink,
                Clock.fixed(AT, ZoneOffset.UTC), currentHolds, stepNow, workers, scopeEnd, reports,
                enrol, git, overdueActs());
    }

    private static WorkflowStatus.Integrity storeCause(byte[] recorded, byte[] current) {
        return WorkflowStatus.Integrity.builder()
                .kind("store_tampered")
                .store(STORE)
                .recordedSize((long) recorded.length)
                .currentSize((long) current.length)
                .recordedDigest(StoreDigest.of(recorded).sha256())
                .currentDigest(StoreDigest.of(current).sha256())
                .parts(List.of())
                .build();
    }

    private static final byte[] ENROLMENT_CONTENT = "enrolment-content".getBytes(StandardCharsets.UTF_8);

    private static WorkflowStatus.Integrity enrolmentCause() {
        return enrolmentCause(ENROLMENT_CONTENT);
    }

    private static WorkflowStatus.Integrity enrolmentCause(byte[] current) {
        var digest = StoreDigest.of(current);
        return WorkflowStatus.Integrity.builder()
                .kind("enrolment_tampered")
                .store(ENROLMENT_STORE)
                .recordedSize(10L)
                .currentSize(digest.size())
                .recordedDigest("0".repeat(64))
                .currentDigest(digest.sha256())
                .parts(List.of())
                .build();
    }

    private static WorkflowStatus.Integrity gitCause() {
        return WorkflowStatus.Integrity.builder()
                .kind("git_metadata_changed")
                .parts(List.of(new WorkflowStatus.Integrity.GitPart("config", "0".repeat(64), "1".repeat(64), null)))
                .build();
    }

    /** Commits a store and a breached status for one plan; the tampered bytes are written outside a transaction. */
    private JournalScope commitBreachedPlan(String planId, List<WorkflowStatus.Integrity> causes, byte[] tampered)
            throws Exception {
        var scope = JournalScope.plan(base, PROJECT_ID, planId);
        Files.createDirectories(scope.journalFile().getParent());
        var sink = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
        var condition = WorkflowStatus.PendingCondition.builder()
                .kind("integrity_breach")
                .remedyAttempts(0)
                .integrities(causes)
                .facts("{}")
                .raisedAt(AT)
                .build();
        var status = WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(planId)
                .phase("phase-5-execute")
                .state("execute.run")
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .slots(Map.of())
                .pendingCondition(condition)
                .createdAt(AT)
                .phaseEnteredAt(AT)
                .updatedAt(AT)
                .retained(Map.of())
                .build();
        try (var transaction = storeLocks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, sink, Clock.systemUTC());
            write.replace(STORE, "recorded-content".getBytes(StandardCharsets.UTF_8));
            new WorkflowStatusStore(scope).write(write, status);
            write.commit();
        }
        if (tampered != null) {
            Files.write(scope.resolve(STORE), tampered);
        }
        if (causes.stream().anyMatch(cause -> "enrolment_tampered".equals(cause.kind()))) {
            var enrolmentDirectory = base.resolve("enrolments");
            Files.createDirectories(enrolmentDirectory);
            Files.write(enrolmentDirectory.resolve(ENROLMENT_STORE), ENROLMENT_CONTENT);
        }
        return scope;
    }

    private static ActRequest integrityRequest(Hold hold, String act, Map<String, String> arguments,
            boolean confirmed) {
        return new ActRequest(hold, act, ScopeEnd.Channel.CLI, null, REASON, confirmed, arguments,
                RELEASED_AT);
    }

    private static Optional<WorkflowStatus.PendingCondition> conditionOf(JournalScope scope) {
        return new WorkflowStatusStore(scope).read().flatMap(WorkflowStatus::condition);
    }

    @Test
    @DisplayName("accept-edit clears only its own cause; the other cause survives and no wait row is written")
    void acceptEditClearsOnlyItsCause() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var acts = storeActs(git, enrol);
        var recorded = "recorded-content".getBytes(StandardCharsets.UTF_8);
        var tampered = "tampered-content".getBytes(StandardCharsets.UTF_8);
        var scope = commitBreachedPlan(PLAN, List.of(storeCause(recorded, tampered), enrolmentCause()), tampered);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();

        var outcome = acts.act(integrityRequest(hold, "accept-edit", Map.of("store", STORE), true));

        var held = assertInstanceOf(HoldActs.Outcome.StillHeld.class, outcome, "one cause still stands");
        assertEquals(Hold.Cause.ENROLMENT_TAMPERED, held.cause(), "the enrolment cause is the standing cause");
        assertEquals(List.of(enrolmentCause()), conditionOf(scope).orElseThrow().integrities(),
                "only the enrolment cause remains");
        assertTrue(new MetricsStore(scope).snapshot().waitRows().isEmpty(),
                "a cause left standing writes no wait row");
        replay(git, enrol);
        verify(git, enrol);
    }

    @Test
    @DisplayName("accept-edit of the last cause releases with exactly one integrity_hold wait row")
    void acceptEditLastCauseReleasesWithWaitRow() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        expect(reports.report(EasyMock.anyObject(), EasyMock.anyObject(), EasyMock.anyObject(),
                EasyMock.anyObject(), EasyMock.anyObject())).andReturn(null).once();
        var acts = storeActs(git, enrol);
        var recorded = "recorded-content".getBytes(StandardCharsets.UTF_8);
        var tampered = "tampered-content".getBytes(StandardCharsets.UTF_8);
        var scope = commitBreachedPlan(PLAN, List.of(storeCause(recorded, tampered)), tampered);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol, reports);

        var outcome = acts.act(integrityRequest(hold, "accept-edit", Map.of("store", STORE), true));

        assertInstanceOf(HoldActs.Outcome.Released.class, outcome, "the last cause gone releases the hold");
        assertTrue(conditionOf(scope).isEmpty(), "the condition is cleared with its last cause");
        var waits = new MetricsStore(scope).snapshot().waitRows();
        assertEquals(1, waits.size(), "exactly one wait row was appended");
        assertEquals(WaitReason.INTEGRITY_HOLD, waits.getFirst().waitReason(),
                "the row reason is the integrity hold");
        assertEquals(AT, waits.getFirst().startedAt(), "the row starts at the raise instant");
        assertEquals(600_000L, waits.getFirst().durationMs(), "the row spans to the release instant");
        verify(git, enrol, reports);
    }

    @Test
    @DisplayName("accept-edit of an enrolment cause re-baselines the enrolment and clears its cause")
    void acceptEditEnrolmentCause() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        enrol.rebaseline();
        EasyMock.expectLastCall().once();
        expect(reports.report(EasyMock.anyObject(), EasyMock.anyObject(), EasyMock.anyObject(),
                EasyMock.anyObject(), EasyMock.anyObject())).andReturn(null).once();
        var acts = storeActs(git, enrol);
        var scope = commitBreachedPlan(PLAN, List.of(enrolmentCause()), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol, reports);

        var outcome = acts.act(integrityRequest(hold, "accept-edit",
                Map.of("store", ENROLMENT_STORE), true));

        assertInstanceOf(HoldActs.Outcome.Released.class, outcome, "the enrolment cause gone releases");
        assertTrue(conditionOf(scope).isEmpty(), "the condition is cleared with its only cause");
        verify(git, enrol, reports);
    }

    @Test
    @DisplayName("accept-edit of a cause the hold does not carry is refused and changes nothing")
    void acceptEditForeignCauseRefused() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var acts = storeActs(git, enrol);
        var scope = commitBreachedPlan(PLAN, List.of(enrolmentCause()), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol);

        var outcome = acts.act(integrityRequest(hold, "accept-edit", Map.of("store", STORE), true));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "the foreign cause is refused");
        assertEquals("cause_not_carried", refused.refusal(), "the refusal names the uncarried cause");
        assertEquals(List.of(enrolmentCause()), conditionOf(scope).orElseThrow().integrities(),
                "the standing cause is untouched by the refusal");
        verify(git, enrol);
    }

    @Test
    @DisplayName("an unconfirmed rebaseline is refused before anything is shown or moved")
    void unconfirmedRebaselineRefused() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var acts = storeActs(git, enrol);
        commitBreachedPlan(PLAN, List.of(gitCause()), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol);

        var outcome = acts.act(integrityRequest(hold, "rebaseline", Map.of(), false));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "the unconfirmed act is refused");
        assertEquals("unconfirmed", refused.refusal(), "the refusal names the missing confirmation");
        verify(git, enrol);
    }

    @Test
    @DisplayName("a rebaseline whose metadata differs from what was shown is refused rebaseline_stale")
    void staleRebaselineRefused() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        expect(git.currentDigests()).andReturn(new TreeMap<>(Map.of("config", "2".repeat(64)))).once();
        expect(git.baselineDigests()).andReturn(new TreeMap<>(Map.of("config", "0".repeat(64)))).once();
        expect(git.withheld()).andReturn(false).once();
        var acts = storeActs(git, enrol);
        var scope = commitBreachedPlan(PLAN, List.of(gitCause()), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol, reports);

        var outcome = acts.act(integrityRequest(hold, "rebaseline", Map.of(), true));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "the stale act is refused");
        assertEquals("rebaseline_stale", refused.refusal(), "the refusal is the stale rebaseline");
        assertTrue(conditionOf(scope).isPresent(), "the cause still stands after the refusal");
        verify(git, enrol);
    }

    @Test
    @DisplayName("a confirmed rebaseline moves the baseline and clears the cause on every plan")
    void rebaselineClearsEveryPlan() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var shown = new TreeMap<>(Map.of("config", "1".repeat(64)));
        expect(git.currentDigests()).andReturn(shown).once();
        expect(git.baselineDigests()).andReturn(new TreeMap<>(Map.of("config", "0".repeat(64)))).once();
        expect(git.withheld()).andReturn(false).once();
        expect(git.rebaseline(eq(shown))).andReturn(true).once();
        expect(reports.report(EasyMock.anyObject(), EasyMock.anyObject(), EasyMock.anyObject(),
                EasyMock.anyObject(), EasyMock.anyObject())).andReturn(null).times(2);
        var acts = storeActs(git, enrol);
        var scope = commitBreachedPlan(PLAN, List.of(gitCause()), null);
        var otherScope = commitBreachedPlan(OTHER_PLAN, List.of(gitCause()), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol, reports);

        var outcome = acts.act(integrityRequest(hold, "rebaseline", Map.of(), true));

        assertInstanceOf(HoldActs.Outcome.Released.class, outcome, "the cleared cause releases this plan");
        assertTrue(conditionOf(scope).isEmpty(), "this plan's condition is cleared by the rebaseline");
        assertTrue(conditionOf(otherScope).isEmpty(), "every plan's cause is cleared by the rebaseline");
        assertEquals(1, new MetricsStore(scope).snapshot().waitRows().size(),
                "the released plan wrote its one wait row");
        verify(git, enrol, reports);
    }

    @Test
    @DisplayName("accept-edit keeps a mismatch of another store as a cause instead of releasing the scope")
    void acceptEditKeepsOtherStoreMismatch() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var acts = storeActs(git, enrol);
        var recorded = "recorded-content".getBytes(StandardCharsets.UTF_8);
        var tampered = "tampered-content".getBytes(StandardCharsets.UTF_8);
        var scope = commitBreachedPlan(PLAN, List.of(storeCause(recorded, tampered)), tampered);
        try (var transaction = storeLocks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope,
                    AuditSinkDoubles.capturing(newCapture(CaptureType.ALL)), Clock.systemUTC());
            write.replace(OTHER_STORE, "other-recorded".getBytes(StandardCharsets.UTF_8));
            write.commit();
        }
        Files.write(scope.resolve(OTHER_STORE), "other-tampered".getBytes(StandardCharsets.UTF_8));
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol);

        var outcome = acts.act(integrityRequest(hold, "accept-edit", Map.of("store", STORE), true));

        assertInstanceOf(HoldActs.Outcome.StillHeld.class, outcome, "the other store keeps the scope held");
        assertAll(
                () -> assertEquals(OTHER_STORE,
                        conditionOf(scope).orElseThrow().integrities().getFirst().store(),
                        "the recorded cause names the other mismatching store"),
                () -> assertEquals(1, conditionOf(scope).orElseThrow().integrities().size(),
                        "only the other store's cause remains"));
        verify(git, enrol);
    }

    @Test
    @DisplayName("a seam that reports changed metadata before writing refuses rebaseline_stale and keeps the cause")
    void rebaselineSeamStale() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var shown = new TreeMap<>(Map.of("config", "1".repeat(64)));
        expect(git.currentDigests()).andReturn(shown).once();
        expect(git.baselineDigests()).andReturn(new TreeMap<>(Map.of("config", "0".repeat(64)))).once();
        expect(git.withheld()).andReturn(false).once();
        expect(git.rebaseline(eq(shown))).andReturn(false).once();
        var acts = storeActs(git, enrol);
        var scope = commitBreachedPlan(PLAN, List.of(gitCause()), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol);

        var outcome = acts.act(integrityRequest(hold, "rebaseline", Map.of(), true));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "the stale write is refused");
        assertEquals("rebaseline_stale", refused.refusal(), "the seam refusal is rebaseline_stale");
        assertTrue(conditionOf(scope).isPresent(), "the git cause stays after the refused write");
        verify(git, enrol);
    }

    @Test
    @DisplayName("a failed release report does not stop the sweep and stays pending for the next act")
    void failedReleaseReportStaysPending() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var shown = new TreeMap<>(Map.of("config", "1".repeat(64)));
        expect(git.currentDigests()).andReturn(shown).once();
        expect(git.baselineDigests()).andReturn(new TreeMap<>(Map.of("config", "0".repeat(64)))).once();
        expect(git.withheld()).andReturn(false).once();
        expect(git.rebaseline(eq(shown))).andReturn(true).once();
        var calls = new AtomicInteger();
        expect(reports.report(EasyMock.anyObject(), EasyMock.anyObject(), EasyMock.anyObject(),
                EasyMock.anyObject(), EasyMock.anyObject())).andAnswer(() -> {
            if (calls.getAndIncrement() == 0) {
                throw new UncheckedIOException(new IOException("report sink unavailable"));
            }
            return null;
        }).anyTimes();
        var acts = storeActs(git, enrol);
        var scope = commitBreachedPlan(PLAN, List.of(gitCause()), null);
        var otherScope = commitBreachedPlan(OTHER_PLAN, List.of(gitCause()), null);
        var thirdScope = commitBreachedPlan(THIRD_PLAN, List.of(gitCause()), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol, reports);

        var first = acts.act(integrityRequest(hold, "rebaseline", Map.of(), true));
        var second = acts.act(integrityRequest(hold, "rebaseline", Map.of(), true));

        assertAll(
                () -> assertInstanceOf(HoldActs.Outcome.Released.class, first, "the first act releases"),
                () -> assertInstanceOf(HoldActs.Outcome.Released.class, second, "the retry answers released"),
                () -> assertTrue(conditionOf(scope).isEmpty(), "the presented plan is cleared"),
                () -> assertTrue(conditionOf(otherScope).isEmpty(), "the other plan is cleared despite the failure"),
                () -> assertTrue(conditionOf(thirdScope).isEmpty(), "the sweep reaches every plan"),
                () -> assertTrue(calls.get() >= 4, "the pending report is retried on the next act"));
        verify(git, enrol);
    }

    @Test
    @DisplayName("rebaseline clears a different superseded git cause of another plan")
    void rebaselineClearsSupersededDifferentCause() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var shown = new TreeMap<>(Map.of("config", "1".repeat(64)));
        expect(git.currentDigests()).andReturn(shown).once();
        expect(git.baselineDigests()).andReturn(new TreeMap<>(Map.of("config", "0".repeat(64)))).once();
        expect(git.withheld()).andReturn(false).once();
        expect(git.rebaseline(eq(shown))).andReturn(true).once();
        expect(reports.report(EasyMock.anyObject(), EasyMock.anyObject(), EasyMock.anyObject(),
                EasyMock.anyObject(), EasyMock.anyObject())).andReturn(null).times(2);
        var superseded = WorkflowStatus.Integrity.builder()
                .kind("git_metadata_changed")
                .parts(List.of(new WorkflowStatus.Integrity.GitPart("config", "2".repeat(64), "3".repeat(64), null)))
                .build();
        var acts = storeActs(git, enrol);
        var scope = commitBreachedPlan(PLAN, List.of(gitCause()), null);
        var otherScope = commitBreachedPlan(OTHER_PLAN, List.of(superseded), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol, reports);

        var outcome = acts.act(integrityRequest(hold, "rebaseline", Map.of(), true));

        assertAll(
                () -> assertInstanceOf(HoldActs.Outcome.Released.class, outcome, "the presented plan released"),
                () -> assertTrue(conditionOf(scope).isEmpty(), "the presented plan is cleared"),
                () -> assertTrue(conditionOf(otherScope).isEmpty(),
                        "the older-baseline cause is superseded and cleared"));
        verify(git, enrol);
    }

    @Test
    @DisplayName("two HoldActs instances serialize their integrity resolution on one shared guard")
    void resolutionGuardIsSharedAcrossInstances() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var shown = new TreeMap<>(Map.of("config", "1".repeat(64)));
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        expect(git.currentDigests()).andReturn(shown).once();
        expect(git.baselineDigests()).andReturn(new TreeMap<>(Map.of("config", "0".repeat(64)))).once();
        expect(git.withheld()).andReturn(false).once();
        expect(git.rebaseline(eq(shown))).andAnswer(() -> {
            entered.countDown();
            if (!release.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("the concurrent test timed out");
            }
            return true;
        }).once();
        expect(reports.report(EasyMock.anyObject(), EasyMock.anyObject(), EasyMock.anyObject(),
                EasyMock.anyObject(), EasyMock.anyObject())).andReturn(null).once();
        var firstActs = storeActs(git, enrol);
        var secondActs = new HoldActs(base, PROJECT_ID, storeLocks, AuditSinkDoubles.capturing(),
                Clock.fixed(AT, ZoneOffset.UTC), currentHolds, stepNow, workers, scopeEnd, reports, enrol, git,
                overdueActs());
        commitBreachedPlan(PLAN, List.of(gitCause()), null);
        var hold = firstActs.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol, reports);

        var first = CompletableFuture.supplyAsync(
                () -> firstActs.act(integrityRequest(hold, "rebaseline", Map.of(), true)));
        assertTrue(entered.await(5, TimeUnit.SECONDS), "the first instance reaches the seam");
        var secondStarted = new CountDownLatch(1);
        var second = CompletableFuture.supplyAsync(() -> {
            secondStarted.countDown();
            return secondActs.act(integrityRequest(hold, "rebaseline", Map.of(), true));
        });
        assertTrue(secondStarted.await(5, TimeUnit.SECONDS), "the second instance starts");
        assertThrows(TimeoutException.class, () -> second.get(200, TimeUnit.MILLISECONDS),
                "the second instance waits on the shared guard");
        release.countDown();

        assertAll(
                () -> assertInstanceOf(HoldActs.Outcome.Released.class, first.get(5, TimeUnit.SECONDS),
                        "the first resolution releases the hold"),
                () -> assertInstanceOf(HoldActs.Outcome.Released.class, second.get(5, TimeUnit.SECONDS),
                        "the second instance answers released"));
        verify(git, enrol);
    }

    @Test
    @DisplayName("the re-baselined store verifies again under the scope lock")
    void rebaselinedStoreVerifies() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        expect(reports.report(EasyMock.anyObject(), EasyMock.anyObject(), EasyMock.anyObject(),
                EasyMock.anyObject(), EasyMock.anyObject())).andReturn(null).once();
        var acts = storeActs(git, enrol);
        var recorded = "recorded-content".getBytes(StandardCharsets.UTF_8);
        var tampered = "tampered-content".getBytes(StandardCharsets.UTF_8);
        var scope = commitBreachedPlan(PLAN, List.of(storeCause(recorded, tampered)), tampered);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol, reports);

        acts.act(integrityRequest(hold, "accept-edit", Map.of("store", STORE), true));

        try (var transaction = storeLocks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var sink = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
            var verifications = ScopeIntegrity.verifyAll(transaction, scope, sink);
            assertTrue(verifications.stream().noneMatch(v -> v instanceof ScopeIntegrity.Mismatch),
                    "no store mismatches its sidecar after the accept");
        }
        verify(git, enrol, reports);
    }

    // --- D4: the shared act surface ---------------------------------------------------------

    /** Commits a bare status of one plan (no store), for the cancel classification reads. */
    private JournalScope commitPlanStatus(String planId, WorkflowStatus.PendingCondition condition,
            PlanPauseRecord pause) throws Exception {
        var scope = JournalScope.plan(base, PROJECT_ID, planId);
        Files.createDirectories(scope.journalFile().getParent());
        var sink = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
        var status = WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(planId)
                .phase("phase-5-execute")
                .state("execute.run")
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .slots(Map.of())
                .pendingCondition(condition)
                .pause(pause)
                .createdAt(AT)
                .phaseEnteredAt(AT)
                .updatedAt(AT)
                .retained(Map.of())
                .build();
        try (var transaction = storeLocks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, sink, Clock.systemUTC());
            new WorkflowStatusStore(scope).write(write, status);
            write.commit();
        }
        return scope;
    }

    private static ScopeEnd.PlanCancel planCancel(Hold hold) {
        return ScopeEnd.PlanCancel.builder()
                .planId(hold.scopeId())
                .holdId(hold.holdId())
                .holdKind(hold.kind().wireName())
                .since(hold.since())
                .state(hold.state())
                .callPath(hold.callPath())
                .instanceVersion(hold.instanceVersion())
                .reason(REASON)
                .channel(ScopeEnd.Channel.CLI)
                .build();
    }

    @Test
    @DisplayName("the cancel of a plan under an integrity hold hands the hold-conditioned cancel to the end port")
    void cancelIntegrityPlanHandsAborted() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var acts = storeActs(git, enrol);
        var recorded = "recorded-content".getBytes(StandardCharsets.UTF_8);
        commitBreachedPlan(PLAN, List.of(storeCause(recorded, recorded)), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        expect(scopeEnd.cancelPlan(eq(planCancel(hold)))).andReturn(ScopeEnd.Result.ended()).once();
        replay(git, enrol, scopeEnd);

        acts.act(new ActRequest(hold, "cancel", ScopeEnd.Channel.CLI, null, REASON, false,
                Map.of(), RELEASED_AT));

        verify(git, enrol, scopeEnd);
    }

    @Test
    @DisplayName("the cancel of a running held plan hands the hold-conditioned cancel to the end port")
    void cancelRunningPlanHandsCancelled() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var acts = storeActs(git, enrol);
        commitPlanStatus(PLAN, null, null);
        var hold = stalledHold();
        expect(scopeEnd.cancelPlan(eq(planCancel(hold)))).andReturn(ScopeEnd.Result.ended()).once();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.of(hold)).once();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.empty()).once();
        expect(reports.report(EasyMock.anyObject(), EasyMock.anyObject(), EasyMock.anyObject(),
                EasyMock.anyObject(), EasyMock.anyObject())).andReturn(null).once();
        replay(git, enrol, scopeEnd, currentHolds, reports);

        var outcome = acts.act(new ActRequest(hold, "cancel", ScopeEnd.Channel.CLI, null, REASON, false,
                Map.of(), RELEASED_AT));

        assertInstanceOf(HoldActs.Outcome.Released.class, outcome, "the ended plan released its hold");
        verify(git, enrol, scopeEnd, currentHolds, reports);
    }

    @Test
    @DisplayName("the cancel of a paused held plan hands the hold-conditioned cancel to the end port")
    void cancelPausedPlanHandsAbandoned() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var acts = storeActs(git, enrol);
        var pause = new PlanPauseRecord(
                PlanPauseRecord.AFTER_TASK, AT, AT, "cli", null);
        commitPlanStatus(PLAN, null, pause);
        var hold = Hold.builder()
                .holdId("condition:plan:" + PLAN + ":1")
                .kind(HoldKind.CONDITION)
                .cause(Hold.Cause.PRECONDITION_UNMET)
                .since(AT)
                .scopeType(AuditRecord.Scope.PLAN)
                .scopeId(PLAN)
                .state("execute.run")
                .callPath(List.of())
                .facts(Map.of("reason", "grant_missing"))
                .build();
        expect(scopeEnd.cancelPlan(eq(planCancel(hold)))).andReturn(ScopeEnd.Result.ended()).once();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.of(hold)).once();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.empty()).once();
        expect(reports.report(EasyMock.anyObject(), EasyMock.anyObject(), EasyMock.anyObject(),
                EasyMock.anyObject(), EasyMock.anyObject())).andReturn(null).once();
        replay(git, enrol, scopeEnd, currentHolds, reports);

        var outcome = acts.act(new ActRequest(hold, "cancel", ScopeEnd.Channel.CLI, null, REASON,
                false, Map.of(), RELEASED_AT));

        assertInstanceOf(HoldActs.Outcome.Released.class, outcome, "the abandoned plan released its hold");
        verify(git, enrol, scopeEnd, currentHolds, reports);
    }

    @Test
    @DisplayName("the cancel of an epic under an integrity hold hands the aborted terminal reason to the port")
    void cancelIntegrityEpicHandsAborted() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var epicId = "epic-under-cancel";
        var expected = new ScopeEnd.EpicEnd(epicId, ScopeEnd.TerminalReason.ABORTED, REASON);
        expect(scopeEnd.endEpic(eq(expected))).andReturn(ScopeEnd.Result.ended()).once();
        var acts = storeActs(git, enrol);
        var scope = JournalScope.epic(base, PROJECT_ID, epicId);
        Files.createDirectories(scope.journalFile().getParent());
        var sink = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
        var condition = WorkflowStatus.PendingCondition.builder()
                .kind("integrity_breach")
                .remedyAttempts(0)
                .integrities(List.of(enrolmentCause()))
                .facts("{}")
                .raisedAt(AT)
                .build();
        var status = WorkflowStatus.builder()
                .scopeType(JournalScopeType.EPIC)
                .scopeId(epicId)
                .phase("epic")
                .state("epic.active")
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .slots(Map.of())
                .pendingCondition(condition)
                .createdAt(AT)
                .phaseEnteredAt(AT)
                .updatedAt(AT)
                .retained(Map.of())
                .build();
        try (var transaction = storeLocks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, sink, Clock.systemUTC());
            new WorkflowStatusStore(scope).write(write, status);
            write.commit();
        }
        var hold = acts.integrityHold(AuditRecord.Scope.EPIC, epicId).orElseThrow();
        replay(git, enrol, scopeEnd);

        acts.act(new ActRequest(hold, "cancel", ScopeEnd.Channel.CLI, null, REASON, false,
                Map.of(), RELEASED_AT));

        verify(git, enrol, scopeEnd);
    }

    @Test
    @DisplayName("an act is audited with its channel and device")
    void actAuditedWithChannelAndDevice() {
        Capture<AuditEvent> events = newCapture(CaptureType.ALL);
        var sink = AuditSinkDoubles.capturing(events);
        LockManager locksMock = createMock(LockManager.class);
        var capturingActs = new HoldActs(base, PROJECT_ID, locksMock, sink,
                Clock.fixed(AT, ZoneOffset.UTC), currentHolds, stepNow, workers, scopeEnd, reports,
                enrolments, gitBaseline, overdueActs());
        var hold = stalledHold();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.of(hold)).once();
        expect(stepNow.stepNow(EasyMock.anyObject(ScopeStepNow.StepNow.class)))
                .andReturn(ScopeStepNow.Result.stepped()).once();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.of(hold)).once();
        replay(currentHolds, stepNow);

        capturingActs.act(new ActRequest(hold, "retry_now", ScopeEnd.Channel.WEB, "dev-0123456789ab",
                REASON, false, Map.of(), AT));

        var event = events.getValues().getFirst();
        assertEquals("hold_acted", event.event(), "the audit record is the hold act");
        assertEquals("web", event.details().get("channel"), "the audit names the web channel");
        assertEquals("dev-0123456789ab", event.details().get("device_id"), "the audit names the paired device");
        verify(currentHolds, stepNow);
    }

    @Test
    @DisplayName("a hold released by an act hands one plan.hold_released report to the sink")
    void actReleaseHandsReport() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var acts = storeActs(git, enrol);
        commitPlanStatus(PLAN, null, null);
        var hold = Hold.builder()
                .holdId("condition:plan:" + PLAN + ":1")
                .kind(HoldKind.CONDITION)
                .cause(Hold.Cause.PRECONDITION_UNMET)
                .since(AT)
                .scopeType(AuditRecord.Scope.PLAN)
                .scopeId(PLAN)
                .state("execute.run")
                .callPath(List.of())
                .facts(Map.of("reason", "grant_missing"))
                .build();
        Capture<ReportKind> kinds = newCapture(CaptureType.ALL);
        Capture<ReportFrom> froms = newCapture(CaptureType.ALL);
        Capture<Map<String, String>> subjects = newCapture(CaptureType.ALL);
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.of(hold)).once();
        expect(scopeEnd.cancelPlan(EasyMock.anyObject())).andReturn(ScopeEnd.Result.ended()).once();
        expect(currentHolds.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.empty()).once();
        expect(reports.report(EasyMock.capture(kinds), EasyMock.capture(froms), EasyMock.capture(subjects),
                EasyMock.anyObject(), EasyMock.anyObject())).andReturn(null).once();
        replay(git, enrol, scopeEnd, currentHolds, reports);

        var outcome = acts.act(new ActRequest(hold, "cancel", ScopeEnd.Channel.CLI, null, "stop the plan", false,
                Map.of(), RELEASED_AT));

        assertInstanceOf(HoldActs.Outcome.Released.class, outcome, "the cancelled plan released the hold");
        assertEquals(ReportKind.PLAN_HOLD_RELEASED, kinds.getValue(),
                "the report is the hold released");
        assertEquals(ReportFrom.plan(PROJECT_ID, PLAN), froms.getValue(),
                "the report comes from the project and the plan");
        assertEquals(PLAN, subjects.getValue().get("scope_id"), "the subject names the held plan");
        verify(git, enrol, scopeEnd, currentHolds, reports);
    }

    @Test
    @DisplayName("a stale git rebaseline sees a newly changed part not in the presented cause")
    void staleRebaselineSeesUnshownPart() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        expect(git.currentDigests()).andReturn(new TreeMap<>(Map.of("config", "1".repeat(64),
                "hooks/pre-commit", "2".repeat(64)))).once();
        expect(git.baselineDigests()).andReturn(new TreeMap<>(Map.of("config", "1".repeat(64),
                "hooks/pre-commit", "0".repeat(64)))).once();
        expect(git.withheld()).andReturn(false).once();
        var acts = storeActs(git, enrol);
        commitBreachedPlan(PLAN, List.of(gitCause()), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol);

        var outcome = acts.act(integrityRequest(hold, "rebaseline", Map.of(), true));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "the unseen change is refused");
        assertEquals("rebaseline_stale", refused.refusal(), "the unseen part makes the act stale");
        verify(git, enrol);
    }

    @Test
    @DisplayName("an act with a blank reason or a bad device is refused before anything runs")
    void actValidationRefuses() {
        var hold = stalledHold();
        var target = acts();
        var blankRequest = new ActRequest(hold, "retry_now", ScopeEnd.Channel.CLI, null, " ",
                false, Map.of(), AT);
        var badDeviceRequest = new ActRequest(hold, "retry_now", ScopeEnd.Channel.WEB, "device-42",
                REASON, false, Map.of(), AT);
        var blankReason = assertThrows(IllegalArgumentException.class, () -> target.act(blankRequest),
                "a blank reason is refused");
        var badDevice = assertThrows(IllegalArgumentException.class, () -> target.act(badDeviceRequest),
                "a device outside the schema is refused");

        assertAll(
                () -> assertFalse(blankReason.getMessage().isBlank(), "the refusal names the missing reason"),
                () -> assertFalse(badDevice.getMessage().isBlank(), "the refusal names the bad device"));
    }

    @Test
    @DisplayName("a stale integrity act after a cause cleared changes nothing")
    void staleIntegrityActChangesNothing() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var acts = storeActs(git, enrol);
        var recorded = "recorded-content".getBytes(StandardCharsets.UTF_8);
        var tampered = "tampered-content".getBytes(StandardCharsets.UTF_8);
        var scope = commitBreachedPlan(PLAN, List.of(storeCause(recorded, tampered), enrolmentCause()), tampered);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol);

        var first = acts.act(integrityRequest(hold, "accept-edit", Map.of("store", STORE), true));
        var eventsAfterFirst = storeAuditEvents.getValues().size();
        var waitsAfterFirst = new MetricsStore(scope).snapshot().waitRows().size();
        // the store is gone: a removed guard would try to re-baseline a missing file and throw
        Files.delete(scope.resolve(STORE));
        var second = acts.act(integrityRequest(hold, "accept-edit", Map.of("store", STORE), true));

        assertAll(
                () -> assertInstanceOf(HoldActs.Outcome.StillHeld.class, first,
                        "the first act leaves the other cause standing"),
                () -> assertEquals(waitsAfterFirst, new MetricsStore(scope).snapshot().waitRows().size(),
                        "the stale act writes no second wait row"),
                () -> assertEquals(eventsAfterFirst, storeAuditEvents.getValues().size(),
                        "the stale act writes no second audit record"),
                () -> assertInstanceOf(HoldActs.Outcome.StillHeld.class, second,
                        "the stale act answers the hold still standing"));
        verify(git, enrol);
    }

    @Test
    @DisplayName("a rebaseline with an appeared part not shown is refused stale")
    void rebaselineAppearedPartRefused() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        expect(git.currentDigests()).andReturn(new TreeMap<>(Map.of("config", "1".repeat(64),
                "hooks/pre-commit", "2".repeat(64)))).once();
        expect(git.baselineDigests()).andReturn(new TreeMap<>(Map.of("config", "1".repeat(64)))).once();
        expect(git.withheld()).andReturn(false).once();
        var acts = storeActs(git, enrol);
        commitBreachedPlan(PLAN, List.of(gitCause()), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol);

        var outcome = acts.act(integrityRequest(hold, "rebaseline", Map.of(), true));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "the appeared part is refused");
        assertEquals("rebaseline_stale", refused.refusal(), "the appeared part makes the act stale");
        verify(git, enrol);
    }

    @Test
    @DisplayName("a stale enrolment act does not re-baseline the enrolment a second time")
    void staleEnrolmentActDoesNotRebaseline() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        enrol.rebaseline();
        EasyMock.expectLastCall().once();
        var acts = storeActs(git, enrol);
        commitBreachedPlan(PLAN, List.of(gitCause(), enrolmentCause()), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol);

        var first = acts.act(integrityRequest(hold, "accept-edit",
                Map.of("store", ENROLMENT_STORE), true));
        var second = acts.act(integrityRequest(hold, "accept-edit",
                Map.of("store", ENROLMENT_STORE), true));

        assertAll(
                () -> assertInstanceOf(HoldActs.Outcome.StillHeld.class, first,
                        "the first enrolment act leaves the git cause standing"),
                () -> assertInstanceOf(HoldActs.Outcome.StillHeld.class, second,
                        "the stale act answers the hold still standing"));
        verify(git, enrol);
    }

    @Test
    @DisplayName("a stale git rebaseline moves the baseline no second time")
    void staleGitRebaselineDoesNotMoveBaseline() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var shown = new TreeMap<>(Map.of("config", "1".repeat(64)));
        expect(git.currentDigests()).andReturn(shown).once();
        expect(git.baselineDigests()).andReturn(new TreeMap<>(Map.of("config", "0".repeat(64)))).once();
        expect(git.withheld()).andReturn(false).once();
        expect(git.rebaseline(eq(shown))).andReturn(true).once();
        var acts = storeActs(git, enrol);
        commitBreachedPlan(PLAN, List.of(gitCause(), enrolmentCause()), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol);

        var first = acts.act(integrityRequest(hold, "rebaseline", Map.of(), true));
        var second = acts.act(integrityRequest(hold, "rebaseline", Map.of(), true));

        assertAll(
                () -> assertInstanceOf(HoldActs.Outcome.StillHeld.class, first,
                        "the first rebaseline leaves the enrolment cause standing"),
                () -> assertInstanceOf(HoldActs.Outcome.StillHeld.class, second,
                        "the stale act answers the hold still standing"));
        verify(git, enrol);
    }

    @Test
    @DisplayName("a withheld empty baseline does not become an appeared-part stale refusal")
    void withheldBaselineAccepted() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var shown = new TreeMap<>(Map.of("config", "1".repeat(64), "other", "2".repeat(64)));
        expect(git.currentDigests()).andReturn(shown).once();
        expect(git.baselineDigests()).andReturn(new TreeMap<>()).once();
        expect(git.withheld()).andReturn(true).once();
        expect(git.rebaseline(eq(shown))).andReturn(true).once();
        expect(reports.report(EasyMock.anyObject(), EasyMock.anyObject(), EasyMock.anyObject(),
                EasyMock.anyObject(), EasyMock.anyObject())).andReturn(null).once();
        var acts = storeActs(git, enrol);
        commitBreachedPlan(PLAN, List.of(gitCause()), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol, reports);

        var outcome = acts.act(integrityRequest(hold, "rebaseline", Map.of(), true));

        assertInstanceOf(HoldActs.Outcome.Released.class, outcome, "a withheld baseline is accepted");
        verify(git, enrol, reports);
    }

    @Test
    @DisplayName("a genuinely empty baseline still catches an appeared part")
    void emptyBaselineAppearedPartRefused() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        expect(git.currentDigests()).andReturn(new TreeMap<>(Map.of("config", "1".repeat(64),
                "new", "2".repeat(64)))).once();
        expect(git.baselineDigests()).andReturn(new TreeMap<>()).once();
        expect(git.withheld()).andReturn(false).once();
        var acts = storeActs(git, enrol);
        commitBreachedPlan(PLAN, List.of(gitCause()), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol);

        var outcome = acts.act(integrityRequest(hold, "rebaseline", Map.of(), true));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "the appeared part is refused");
        assertEquals("rebaseline_stale", refused.refusal(), "an empty baseline still answers stale");
        verify(git, enrol);
    }

    @Test
    @DisplayName("a changed unreadable baseline key is compared and refuses stale")
    void unreadableBaselineKeyCompared() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        expect(git.currentDigests()).andReturn(new TreeMap<>(Map.of("config", "1".repeat(64),
                "unreadable", "b"))).once();
        expect(git.baselineDigests()).andReturn(new TreeMap<>(Map.of("config", "0".repeat(64),
                "unreadable", "a"))).once();
        expect(git.withheld()).andReturn(false).once();
        var acts = storeActs(git, enrol);
        commitBreachedPlan(PLAN, List.of(gitCause()), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol);

        var outcome = acts.act(integrityRequest(hold, "rebaseline", Map.of(), true));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "the unreadable change refuses");
        assertEquals("rebaseline_stale", refused.refusal(), "the unreadable part is compared, not skipped");
        verify(git, enrol);
    }

    @Test
    @DisplayName("an unconfirmed accept-edit is refused before the store is re-baselined")
    void unconfirmedAcceptEditRefused() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var acts = storeActs(git, enrol);
        var recorded = "recorded-content".getBytes(StandardCharsets.UTF_8);
        commitBreachedPlan(PLAN, List.of(storeCause(recorded, recorded)), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol);

        var outcome = acts.act(integrityRequest(hold, "accept-edit", Map.of("store", STORE), false));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "the unconfirmed accept is refused");
        assertEquals("unconfirmed", refused.refusal(), "the refusal names the missing confirmation");
        verify(git, enrol);
    }

    @Test
    @DisplayName("an overdue hold offers observe_now and cancel_run beside cancel and dispatches observe_now")
    void overdueHoldDispatchesObserveNow() {
        WaitObservation observation = createMock(WaitObservation.class);
        RunCancelPort cancel = createNiceMock(RunCancelPort.class);
        expect(observation.observeNow(EasyMock.anyObject())).andReturn(WaitObservation.Result.observed()).once();
        replay(observation, cancel);
        var hold = Hold.builder()
                .holdId("overdue:plan:" + PLAN + ":1")
                .kind(HoldKind.OVERDUE)
                .cause(Hold.Cause.NO_CHANGE)
                .since(AT)
                .tried(List.of())
                .awaited(Awaited.builder().kind(Awaited.Kind.WAIT).id("wait-one").since(AT).duration(
                        Duration.ofSeconds(60)).lastObservedChange(AT).build())
                .scopeType(AuditRecord.Scope.PLAN)
                .scopeId(PLAN)
                .state("execute.review")
                .callPath(List.of())
                .facts(Map.of())
                .build();
        CurrentHold localCurrent = createMock(CurrentHold.class);
        expect(localCurrent.currentHold(AuditRecord.Scope.PLAN, PLAN)).andReturn(Optional.of(hold)).times(2);
        AuditSink localAudit = createMock(AuditSink.class);
        localAudit.append(EasyMock.anyObject());
        EasyMock.expectLastCall().once();
        replay(localCurrent, localAudit);
        var target = new HoldActs(base, PROJECT_ID, createNiceMock(LockManager.class), localAudit,
                Clock.fixed(AT, ZoneOffset.UTC), localCurrent, createNiceMock(ScopeStepNow.class),
                createNiceMock(StalledWorkerEnd.class), createNiceMock(ScopeEnd.class),
                createNiceMock(ReportSink.class), createNiceMock(HoldActs.EnrolmentRebaseline.class),
                createNiceMock(GitBaseline.class), new OverdueActs(observation, cancel));

        var outcome = target.act(new ActRequest(hold, "observe_now", ScopeEnd.Channel.CLI, null, REASON,
                false, Map.of(), AT));

        assertAll(
                () -> assertEquals(List.of("observe_now", "cancel_run", "cancel"), hold.offeredActs(),
                        "the overdue hold offers its two acts and the scope cancel"),
                () -> assertInstanceOf(HoldActs.Outcome.StillHeld.class, outcome,
                        "the hold is answered as it then stands"));
        verify(observation, cancel, localCurrent, localAudit);
    }

    // --- D5: the integrity hold's acts always answer ----------------------------------------------

    @Test
    @DisplayName("accept-edit of a store deleted out of band refuses and leaves the hold standing with cancel")
    void acceptEditDeletedStoreRefuses() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var acts = storeActs(git, enrol);
        var recorded = "recorded-content".getBytes(StandardCharsets.UTF_8);
        var tampered = "tampered-content".getBytes(StandardCharsets.UTF_8);
        var scope = commitBreachedPlan(PLAN, List.of(storeCause(recorded, tampered)), tampered);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        Files.delete(scope.resolve(STORE));
        replay(git, enrol);

        var outcome = acts.act(integrityRequest(hold, "accept-edit", Map.of("store", STORE), true));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "the deleted store is refused");
        assertAll(
                () -> assertEquals("rebaseline_stale", refused.refusal(), "the refusal names the stale store"),
                () -> assertFalse(refused.detail().isBlank(), "the refusal carries its reason"),
                () -> assertTrue(conditionOf(scope).isPresent(), "the hold stays standing after the refusal"),
                () -> assertTrue(hold.offeredActs().contains("cancel"), "cancel is still offered"));
        verify(git, enrol);
    }

    @Test
    @DisplayName("accept-edit of a deleted store with no current digest refuses rebaseline_stale")
    void acceptEditDeletedStoreWithoutCurrentDigestRefuses() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var acts = storeActs(git, enrol);
        var recorded = "recorded-content".getBytes(StandardCharsets.UTF_8);
        var cause = WorkflowStatus.Integrity.builder()
                .kind("store_tampered")
                .store(STORE)
                .recordedSize((long) recorded.length)
                .recordedDigest(StoreDigest.of(recorded).sha256())
                .parts(List.of())
                .build();
        var scope = commitBreachedPlan(PLAN, List.of(cause), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        Files.delete(scope.resolve(STORE));
        replay(git, enrol);

        var outcome = acts.act(integrityRequest(hold, "accept-edit", Map.of("store", STORE), true));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome,
                "the missing store without a current digest is refused");
        assertAll(
                () -> assertEquals("rebaseline_stale", refused.refusal(),
                        "the refusal names the stale rebaseline"),
                () -> assertFalse(refused.detail().isBlank(), "the refusal carries its reason"),
                () -> assertTrue(conditionOf(scope).isPresent(), "the hold stays standing after the refusal"));
        verify(git, enrol);
    }

    @Test
    @DisplayName("accept-edit refuses when the store's current digest differs from the cause's shown digest")
    void acceptEditStaleStoreRefused() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var acts = storeActs(git, enrol);
        var recorded = "recorded-content".getBytes(StandardCharsets.UTF_8);
        var tampered = "tampered-content".getBytes(StandardCharsets.UTF_8);
        var scope = commitBreachedPlan(PLAN, List.of(storeCause(recorded, tampered)), tampered);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        Files.write(scope.resolve(STORE), "changed-again".getBytes(StandardCharsets.UTF_8));
        replay(git, enrol);

        var outcome = acts.act(integrityRequest(hold, "accept-edit", Map.of("store", STORE), true));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "the stale edit is refused");
        assertAll(
                () -> assertEquals("rebaseline_stale", refused.refusal(), "the refusal names staleness"),
                () -> assertTrue(conditionOf(scope).isPresent(), "the hold stands after the stale refusal"),
                () -> assertEquals("changed-again", Files.readString(scope.resolve(STORE)),
                        "the unseen edit is left as it was"));
        verify(git, enrol);
    }

    @Test
    @DisplayName("accept-edit refuses an enrolment edited again between display and confirm")
    void acceptEditStaleEnrolmentRefused() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var acts = storeActs(git, enrol);
        var shown = "shown-enrolment".getBytes(StandardCharsets.UTF_8);
        var scope = commitBreachedPlan(PLAN, List.of(enrolmentCause(shown)), null);
        Files.write(base.resolve("enrolments").resolve(ENROLMENT_STORE), shown);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        Files.write(base.resolve("enrolments").resolve(ENROLMENT_STORE),
                "edited-again-enrolment".getBytes(StandardCharsets.UTF_8));
        replay(git, enrol);

        var outcome = acts.act(integrityRequest(hold, "accept-edit",
                Map.of("store", ENROLMENT_STORE), true));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "the stale enrolment is refused");
        assertAll(
                () -> assertEquals("rebaseline_stale", refused.refusal(), "the refusal names staleness"),
                () -> assertTrue(conditionOf(scope).isPresent(), "the hold stands after the stale refusal"));
        verify(git, enrol);
    }

    @Test
    @DisplayName("accept-edit refuses a store that cannot be read as store_unreadable, not as stale")
    void acceptEditUnreadableStoreRefusedUnreadable() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var acts = storeActs(git, enrol);
        var recorded = "recorded-content".getBytes(StandardCharsets.UTF_8);
        var tampered = "tampered-content".getBytes(StandardCharsets.UTF_8);
        var scope = commitBreachedPlan(PLAN, List.of(storeCause(recorded, tampered)), tampered);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        Files.delete(scope.resolve(STORE));
        Files.createDirectory(scope.resolve(STORE));
        replay(git, enrol);

        var outcome = acts.act(integrityRequest(hold, "accept-edit", Map.of("store", STORE), true));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome,
                "the unreadable store is refused, not thrown");
        assertAll(
                () -> assertEquals("store_unreadable", refused.refusal(),
                        "the refusal names the unreadable store"),
                () -> assertFalse(refused.detail().isBlank(), "the refusal carries its reason"),
                () -> assertTrue(conditionOf(scope).isPresent(), "the hold stands after the refusal"));
        verify(git, enrol);
    }

    @Test
    @DisplayName("a StoreRefusal from the rebaseline answers a refusal and keeps the hold standing")
    void acceptEditStoreRefusalAnswersRefusal() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var acts = storeActs(git, enrol);
        var recorded = "recorded-content".getBytes(StandardCharsets.UTF_8);
        var tampered = "tampered-content".getBytes(StandardCharsets.UTF_8);
        var scope = commitBreachedPlan(PLAN, List.of(storeCause(recorded, tampered)), tampered);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        Files.writeString(scope.sidecarFile(), "not-json");
        replay(git, enrol);

        var outcome = acts.act(integrityRequest(hold, "accept-edit", Map.of("store", STORE), true));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome,
                "the rebaseline refusal is answered, not thrown");
        assertAll(
                () -> assertFalse(refused.refusal().isBlank(), "the refusal names the failure"),
                () -> assertFalse(refused.detail().isBlank(), "the refusal carries its reason"),
                () -> assertTrue(conditionOf(scope).isPresent(), "the hold stands after the refused rebaseline"),
                () -> assertTrue(hold.offeredActs().contains("cancel"), "cancel is still offered after refusal"));
        verify(git, enrol);
    }

    @Test
    @DisplayName("a scope whose status document is unreadable answers a store_unreadable refusal for cancel")
    void unreadableStatusAnswersRefusal() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var acts = storeActs(git, enrol);
        var recorded = "recorded-content".getBytes(StandardCharsets.UTF_8);
        var scope = commitBreachedPlan(PLAN, List.of(storeCause(recorded, recorded)), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        Files.write(scope.resolve("mcp/status.json"), "{not-valid-json".getBytes(StandardCharsets.UTF_8));
        replay(git, enrol);

        var outcome = acts.act(new ActRequest(hold, "cancel", ScopeEnd.Channel.CLI, null, REASON, false,
                Map.of(), RELEASED_AT));

        var refused = assertInstanceOf(HoldActs.Outcome.Refused.class, outcome,
                "the unreadable status answers an act refusal");
        assertAll(
                () -> assertEquals("store_unreadable", refused.refusal(), "the refusal names the unreadable store"),
                () -> assertFalse(refused.detail().isBlank(), "the refusal carries its reason"));
        verify(git, enrol);
    }

    @Test
    @DisplayName("a refused act is audited as failed with its channel and device")
    void refusedActAuditedAsFailed() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var acts = storeActs(git, enrol);
        commitBreachedPlan(PLAN, List.of(enrolmentCause()), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol);

        var device = "dev-" + Generators.strings("0123456789abcdef", 12, 12).next();
        var outcome = acts.act(new ActRequest(hold, "accept-edit", ScopeEnd.Channel.WEB, device, REASON, true,
                Map.of("store", STORE), RELEASED_AT));

        assertInstanceOf(HoldActs.Outcome.Refused.class, outcome, "the foreign cause is refused");
        var event = storeAuditEvents.getValue();
        assertAll(
                () -> assertEquals(AuditEvent.OUTCOME_FAILED, event.outcome(), "the refused act is audited failed"),
                () -> assertEquals("hold_acted", event.event(), "the refused act carries the hold_acted record"),
                () -> assertEquals("web", event.details().get("channel"), "the refused act audit names the channel"),
                () -> assertEquals(device, event.details().get("device_id"),
                        "the refused act audit names the paired device"));
        verify(git, enrol);
    }

    @Test
    @DisplayName("the swallowed release-report failures log a WARN through the module holder")
    void swallowedReleaseReportFailuresLogWarn() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        expect(reports.report(EasyMock.anyObject(), EasyMock.anyObject(), EasyMock.anyObject(),
                EasyMock.anyObject(), EasyMock.anyObject()))
                .andThrow(new UncheckedIOException(new IOException("report sink unavailable"))).anyTimes();
        var acts = storeActs(git, enrol);
        var recorded = "recorded-content".getBytes(StandardCharsets.UTF_8);
        var tampered = "tampered-content".getBytes(StandardCharsets.UTF_8);
        commitBreachedPlan(PLAN, List.of(storeCause(recorded, tampered)), tampered);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol, reports);

        acts.act(integrityRequest(hold, "accept-edit", Map.of("store", STORE), true));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WARN.HOLD_RELEASE_REPORT_FAILED.resolveIdentifierString());
        acts.act(integrityRequest(hold, "accept-edit", Map.of("store", STORE), true));

        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                WARN.HOLD_RELEASE_REPORT_FAILED.resolveIdentifierString());
        verify(git, enrol);
    }
}
