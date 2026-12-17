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

import static de.planmarshall.runtime.start.RecoveryStepFixtures.PROJECT_A;
import static de.planmarshall.runtime.start.RecoveryStepFixtures.STORE;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.easymock.Capture;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.start.RecoveryStep.Outcome;
import de.planmarshall.runtime.test.AuditSinkDoubles;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The journal roll-forward step of the per-project recovery over plan scopes in a test base, on the lock manager of
 * the runtime. The reports and reasons the tests compare are the specified outcome texts of the step.
 */
@EnableGeneratorController
@DisplayName("Journal roll-forward step")
class JournalRollForwardStepTest {

    /** Contract literal: the wire name of the audit record of a rolled-forward transaction. */
    private static final String ROLLED_FORWARD = "transaction_rolled_forward";

    @TempDir
    Path base;

    private final Capture<AuditEvent> auditEvents = newCapture(CaptureType.ALL);
    private final AuditSink auditSink = AuditSinkDoubles.capturing(auditEvents);
    private byte[] content;
    private String planAId;
    private String planBId;

    private FileLockManager lockManager;
    private JournalScope planA;
    private JournalScope planB;

    @BeforeEach
    void createScopes() {
        content = ("{\"state\":\"" + CoreGenerators.lowerCaseWords(3, 12).next() + "\"}").getBytes(StandardCharsets.UTF_8);
        planAId = RuntimeGenerators.planIds().next();
        planBId = "other-" + CoreGenerators.lowerCaseWords(3, 12).next();
        lockManager = new FileLockManager(auditSink);
        planA = JournalScope.plan(base, PROJECT_A, planAId);
        planB = JournalScope.plan(base, PROJECT_A, planBId);
    }

    private Outcome run(JournalScope... scopes) {
        return new JournalRollForwardStep(_ -> List.of(scopes), lockManager, auditSink).run(PROJECT_A);
    }

    @Test
    @DisplayName("is the journal roll-forward step")
    void shouldBeJournalRollForwardStep() {
        assertEquals(RecoveryStep.Name.JOURNAL_ROLL_FORWARD,
                new JournalRollForwardStep(JournalRollForwardStep.ProjectScopes.NONE, lockManager, auditSink).name(),
                "the step must carry its specified name");
    }

    @Test
    @DisplayName("an interrupted journal is rolled forward and its record reaches the audit sink")
    void shouldRollForwardInterruptedJournal() throws Exception {
        var journal = RecoveryStepFixtures.interruptedReplace(planA, content);

        var outcome = run(planA);

        var report = assertInstanceOf(Outcome.Done.class, outcome, "the step must be done").report();
        var transactionId = journal.transactionId().value();
        assertAll(
                () -> assertArrayEquals(content, Files.readAllBytes(planA.resolve(STORE)),
                        "the store must hold the rolled-forward content"),
                () -> assertFalse(Files.exists(planA.journalFile()),
                        "the journal must be deleted after recovery"),
                () -> assertEquals("plan " + planAId + ": rolled forward " + transactionId + ", applied [" + STORE
                        + "]", report, "the report must name the rolled transaction"),
                () -> assertEquals(List.of(ROLLED_FORWARD), AuditSinkDoubles.eventNames(auditEvents),
                        "one rolled-forward record must reach the sink"),
                // Contract literal: the wire name of the detail of the record
                () -> assertEquals(transactionId, auditEvents.getValues().getFirst().details().get("transaction_id"),
                        "the record must carry the transaction id"));
    }

    @Test
    @DisplayName("an audit refusal leaves the journal open, reports the scope failed and retries cleanly")
    void auditFailureLeavesJournalOpenForRetry() throws Exception {
        var journal = RecoveryStepFixtures.interruptedReplace(planA, content);
        AuditSink failing = createMock(AuditSink.class);
        failing.append(anyObject(AuditEvent.class));
        expectLastCall().andThrow(new UncheckedIOException(new IOException("audit sink down"))).anyTimes();
        replay(failing);
        var failingStep = new JournalRollForwardStep(_ -> List.of(planA), lockManager, failing);

        var failed = failingStep.run(PROJECT_A);

        assertAll(
                () -> assertInstanceOf(Outcome.Failed.class, failed, "the scope fails while the audit is owed"),
                () -> assertTrue(((Outcome.Failed) failed).reason().contains("journal left for retry"),
                        "the failure names the journal left for retry"),
                () -> assertTrue(Files.exists(planA.journalFile()), "the journal stays for the next recovery"));
        verify(failing);
        var retried = run(planA);
        assertAll(
                () -> assertInstanceOf(Outcome.Done.class, retried, "the retry recovers the scope"),
                () -> assertFalse(Files.exists(planA.journalFile()), "the journal is closed after the retry"));
    }

    @Test
    @DisplayName("a scope without a journal has nothing to recover")
    void shouldReportNothingToRecover() throws Exception {
        Files.createDirectories(planA.journalFile().getParent());

        var outcome = run(planA);

        assertAll(
                () -> assertEquals(new Outcome.Done("plan " + planAId + ": nothing to recover"), outcome,
                        "the step must report nothing to recover"),
                () -> assertEquals(List.of(), AuditSinkDoubles.eventNames(auditEvents), "no record must reach the sink"));
    }

    @Test
    @DisplayName("a changed staged file is an invariant violation that leaves journal and store; the next scope is"
            + " still recovered")
    void shouldReportInvariantViolationAndGoOn() throws Exception {
        var broken = RecoveryStepFixtures.interruptedReplace(planA, content);
        var staged = planA.resolve(broken.targets().getFirst().stagedPath());
        var changed = Generators.letterStrings(3, 30).next();
        Files.writeString(staged, changed, StandardCharsets.UTF_8);
        var journalBefore = Files.readAllBytes(planA.journalFile());
        RecoveryStepFixtures.interruptedReplace(planB, content);

        var outcome = run(planA, planB);

        var reason = assertInstanceOf(Outcome.Failed.class, outcome, "a violation must fail the step").reason();
        assertAll(
                () -> assertTrue(reason.startsWith("plan " + planAId + ": invariant violation in [" + STORE + "]"),
                        "the reason must name the violation"),
                () -> assertTrue(reason.contains("plan " + planBId + ": rolled forward"),
                        "the reason must name the recovered scope"),
                () -> assertArrayEquals(journalBefore, Files.readAllBytes(planA.journalFile()),
                        "the journal must stay for the violating scope"),
                () -> assertFalse(Files.exists(planA.resolve(STORE)), "store of the violating scope untouched"),
                () -> assertEquals(changed, Files.readString(staged), "the changed staged file must be kept"),
                () -> assertArrayEquals(content, Files.readAllBytes(planB.resolve(STORE)),
                        "the next scope must be rolled forward"));
    }

    @Test
    @DisplayName("a refused journal is a failure of its scope and is left in place")
    void shouldReportRefusedJournal() throws Exception {
        Files.createDirectories(planA.journalFile().getParent());
        // Contract literal: a torn journal, cut inside its first field
        Files.writeString(planA.journalFile(), "{\"format_version\":", StandardCharsets.UTF_8);

        var outcome = run(planA);

        var reason = assertInstanceOf(Outcome.Failed.class, outcome, "a refused journal must fail").reason();
        assertAll(
                () -> assertEquals("plan " + planAId + ": store refused (UNREADABLE)", reason,
                        "the reason must name the refusal"),
                () -> assertTrue(Files.exists(planA.journalFile()), "the refused journal must be kept"));
    }

    @Test
    @DisplayName("a project without a journal scope has nothing to roll forward")
    void shouldReportNoScope() {
        assertEquals(new Outcome.Done("no journal scope"), run(), "the step must report no journal scope");
    }

    @Test
    @DisplayName("a store edited outside a transaction raises its store_tampered cause on the scope")
    void tamperedStoreRaisesBreach() throws Exception {
        commitStatusAndStore();
        var tampered = Generators.letterStrings(4, 20).next().getBytes(StandardCharsets.UTF_8);
        Files.write(planA.resolve(STORE), tampered);

        var outcome = run(planA);

        var report = assertInstanceOf(Outcome.Done.class, outcome, "the step stays done after the raise").report();
        var condition = new WorkflowStatusStore(planA).read().flatMap(WorkflowStatus::condition).orElseThrow();
        assertAll(
                () -> assertEquals("integrity_breach", condition.kind(), "the breach is the raised condition"),
                () -> assertEquals(1, condition.integrities().size(), "exactly one cause is held"),
                () -> assertEquals("store_tampered", condition.integrities().getFirst().kind(),
                        "the cause kind is the tampered store"),
                () -> assertEquals(STORE, condition.integrities().getFirst().store(),
                        "the cause names the tampered store"),
                () -> assertTrue(report.contains("integrity_breach raised for [" + STORE + "]"),
                        "the report names the raised store"));
    }

    @Test
    @DisplayName("a scope whose stores match raises nothing (matched control)")
    void matchingStoresRaiseNothing() {
        commitStatusAndStore();

        var outcome = run(planA);

        assertInstanceOf(Outcome.Done.class, outcome, "the step stays done after the raise");
        assertTrue(new WorkflowStatusStore(planA).read().flatMap(WorkflowStatus::condition).isEmpty(),
                "a matching scope carries no condition");
    }

    /** Commits the store and a status document of plan A in scope transactions, as a running plan would. */
    private void commitStatusAndStore() {
        var at = Instant.parse("2026-12-15T10:00:00Z");
        var status = WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(planAId)
                .phase("phase-5-execute")
                .state("execute.run")
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .slots(Map.of())
                .createdAt(at)
                .phaseEnteredAt(at)
                .updatedAt(at)
                .retained(Map.of())
                .build();
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(planA.lockKey());
            RecoveryStepFixtures.replace(transaction, planA, content, auditSink, null);
            var write = ScopeTransaction.open(transaction, planA, auditSink, Clock.systemUTC());
            new WorkflowStatusStore(planA).write(write, status);
            write.commit();
        }
    }
}
