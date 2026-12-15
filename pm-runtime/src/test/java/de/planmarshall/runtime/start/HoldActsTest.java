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
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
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
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ScopeIntegrity;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.start.HoldActs.ActRequest;
import de.planmarshall.runtime.start.HoldActs.CurrentHold;
import de.planmarshall.runtime.start.HoldActs.GitBaseline;
import de.planmarshall.runtime.start.HoldActs.StalledWorkerEnd;
import de.planmarshall.runtime.test.AuditSinkDoubles;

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

    // --- D3: the acts of the integrity hold, over real stores -------------------------------

    private static final String PLAN = "workflow-engine";
    private static final String OTHER_PLAN = "other-engine";
    private static final String STORE = "state.json";
    private static final Instant RELEASED_AT = AT.plusSeconds(600);

    private Capture<AuditEvent> storeAuditEvents;
    private FileLockManager storeLocks;

    private HoldActs storeActs(GitBaseline git, HoldActs.EnrolmentRebaseline enrol) {
        storeAuditEvents = newCapture(CaptureType.ALL);
        var sink = AuditSinkDoubles.capturing(storeAuditEvents);
        storeLocks = new FileLockManager(sink);
        return new HoldActs(base, "project-under-test", storeLocks, sink,
                Clock.fixed(AT, java.time.ZoneOffset.UTC), currentHolds, stepNow, workers, scopeEnd, reports,
                enrol, git);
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

    private static WorkflowStatus.Integrity enrolmentCause() {
        return WorkflowStatus.Integrity.builder()
                .kind("enrolment_tampered")
                .store("project-under-test.json")
                .recordedSize(10L)
                .currentSize(12L)
                .recordedDigest("0".repeat(64))
                .currentDigest("1".repeat(64))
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
        var scope = JournalScope.plan(base, "project-under-test", planId);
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
        return scope;
    }

    private static ActRequest integrityRequest(Hold hold, String act, Map<String, String> arguments,
            boolean confirmed) {
        return new ActRequest(hold, act, ScopeEnd.Channel.CLI, null, "reviewed the edit", confirmed, arguments,
                RELEASED_AT);
    }

    private static java.util.Optional<WorkflowStatus.PendingCondition> conditionOf(JournalScope scope) {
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
        var acts = storeActs(git, enrol);
        var recorded = "recorded-content".getBytes(StandardCharsets.UTF_8);
        var tampered = "tampered-content".getBytes(StandardCharsets.UTF_8);
        var scope = commitBreachedPlan(PLAN, List.of(storeCause(recorded, tampered)), tampered);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();

        var outcome = acts.act(integrityRequest(hold, "accept-edit", Map.of("store", STORE), true));

        assertInstanceOf(HoldActs.Outcome.Released.class, outcome, "the last cause gone releases the hold");
        assertTrue(conditionOf(scope).isEmpty(), "the condition is cleared with its last cause");
        var waits = new MetricsStore(scope).snapshot().waitRows();
        assertEquals(1, waits.size(), "exactly one wait row was appended");
        assertEquals(WaitReason.INTEGRITY_HOLD, waits.getFirst().waitReason(),
                "the row reason is the integrity hold");
        assertEquals(AT, waits.getFirst().startedAt(), "the row starts at the raise instant");
        assertEquals(600_000L, waits.getFirst().durationMs(), "the row spans to the release instant");
        replay(git, enrol);
        verify(git, enrol);
    }

    @Test
    @DisplayName("accept-edit of an enrolment cause re-baselines the enrolment and clears its cause")
    void acceptEditEnrolmentCause() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        enrol.rebaseline();
        EasyMock.expectLastCall().once();
        var acts = storeActs(git, enrol);
        var scope = commitBreachedPlan(PLAN, List.of(enrolmentCause()), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol);

        var outcome = acts.act(integrityRequest(hold, "accept-edit",
                Map.of("store", "project-under-test.json"), true));

        assertInstanceOf(HoldActs.Outcome.Released.class, outcome, "the enrolment cause gone releases");
        assertTrue(conditionOf(scope).isEmpty(), "the condition is cleared with its only cause");
        verify(git, enrol);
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
        var acts = storeActs(git, enrol);
        var scope = commitBreachedPlan(PLAN, List.of(gitCause()), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol);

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
        expect(git.currentDigests()).andReturn(new TreeMap<>(Map.of("config", "1".repeat(64)))).once();
        git.rebaseline();
        EasyMock.expectLastCall().once();
        var acts = storeActs(git, enrol);
        var scope = commitBreachedPlan(PLAN, List.of(gitCause()), null);
        var otherScope = commitBreachedPlan(OTHER_PLAN, List.of(gitCause()), null);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol);

        var outcome = acts.act(integrityRequest(hold, "rebaseline", Map.of(), true));

        assertInstanceOf(HoldActs.Outcome.Released.class, outcome, "the cleared cause releases this plan");
        assertTrue(conditionOf(scope).isEmpty(), "this plan's condition is cleared by the rebaseline");
        assertTrue(conditionOf(otherScope).isEmpty(), "every plan's cause is cleared by the rebaseline");
        assertEquals(1, new MetricsStore(scope).snapshot().waitRows().size(),
                "the released plan wrote its one wait row");
        verify(git, enrol);
    }

    @Test
    @DisplayName("the re-baselined store verifies again under the scope lock")
    void rebaselinedStoreVerifies() throws Exception {
        GitBaseline git = createMock(GitBaseline.class);
        HoldActs.EnrolmentRebaseline enrol = createMock(HoldActs.EnrolmentRebaseline.class);
        var acts = storeActs(git, enrol);
        var recorded = "recorded-content".getBytes(StandardCharsets.UTF_8);
        var tampered = "tampered-content".getBytes(StandardCharsets.UTF_8);
        var scope = commitBreachedPlan(PLAN, List.of(storeCause(recorded, tampered)), tampered);
        var hold = acts.integrityHold(AuditRecord.Scope.PLAN, PLAN).orElseThrow();
        replay(git, enrol);

        acts.act(integrityRequest(hold, "accept-edit", Map.of("store", STORE), true));

        try (var transaction = storeLocks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var sink = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
            var verifications = ScopeIntegrity.verifyAll(transaction, scope, sink);
            assertTrue(verifications.stream().noneMatch(v -> v instanceof ScopeIntegrity.Mismatch),
                    "no store mismatches its sidecar after the accept");
        }
        verify(git, enrol);
    }
}
