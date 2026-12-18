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
import static de.planmarshall.runtime.start.RecoveryStepFixtures.PROJECT_B;
import static de.planmarshall.runtime.start.RecoveryStepFixtures.claim;
import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.jobIds;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.easymock.Capture;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.AtomicStoreFile;
import de.planmarshall.core.store.AuditAnchor;
import de.planmarshall.core.store.AuditLog;
import de.planmarshall.core.store.AuditLogSink;
import de.planmarshall.core.store.HolderInstance;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.Confinement;
import de.planmarshall.core.store.JobRecord.Egress;
import de.planmarshall.core.store.JobRecord.Execution;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.GitMetadata;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.LeaseOwner;
import de.planmarshall.core.store.LeaseStore;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ModelSlotStore;
import de.planmarshall.core.store.ModelSlotStore.Document;
import de.planmarshall.core.store.ModelSlotStore.Form;
import de.planmarshall.core.store.ModelSlotStore.Lease;
import de.planmarshall.core.store.ModelSlotStore.Revision;
import de.planmarshall.core.store.ModelSlotStore.Waiting;
import de.planmarshall.core.store.ModelSlotStore.WorkerClass;
import de.planmarshall.core.store.ScopeType;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.job.ProcessGroupSignals;
import de.planmarshall.runtime.job.TerminationProtocol;
import de.planmarshall.runtime.launch.ModelSlotScheduler;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.start.RecoveryStep.Outcome;
import de.planmarshall.runtime.test.AuditSinkDoubles;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The leases step of the per-project recovery (PM-ARCH-7, PM-IMPL-7) over a real model-slot store, a real build-slot
 * lease store and a real job record store: the slot of a job that already ended is released on the evidence of its end
 * fate, with one audit record naming the fate, and nothing else is released.
 * <p>
 * The counts and reason codes in the reports the tests read are the specified outcome format of the step; the slot
 * kinds, the name of the audit record and its details are the contract with the Store Schemas specification.
 */
@EnableGeneratorController
@DisplayName("Lease recovery step")
class LeaseRecoveryStepTest {

    /** Contract literal: the minimal worker description of a job record. */
    private static final String WORKER = "{}";

    /** Contract literal: a torn JSON file, the smallest content that cannot be read. */
    private static final String TORN = "{";

    /** Contract literal: the wire name of the audit record of a released slot. */
    private static final String SLOT_RELEASED = "slot_released";

    /** Contract literal: a reason the runtime records for a job it refused before it was spawned. */
    private static final String REFUSAL = "policy";

    @TempDir
    Path base;

    private Instant now;
    private Clock clock;
    private String plan;
    private Scope planScope;
    private final Scope workerScope = new Scope(Scope.Type.PROJECT, null);

    private Capture<AuditEvent> auditEvents;
    private AuditSink audit;
    private FileLockManager lockManager;
    private JobRecordStore jobs;
    private LeaseStore store;
    private ModelSlotStore slotStore;
    private ModelSlotScheduler scheduler;

    @BeforeEach
    void createStores() throws IOException {
        now = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        clock = Clock.fixed(now, ZoneOffset.UTC);
        plan = RuntimeGenerators.planIds().next();
        planScope = new Scope(Scope.Type.PLAN, plan);
        auditEvents = newCapture(CaptureType.ALL);
        audit = AuditSinkDoubles.capturing(auditEvents);
        lockManager = new FileLockManager(audit);
        jobs = JobRecordStore.ofProject(base, PROJECT_A);
        store = RecoveryStepFixtures.buildSlots(base, lockManager);
        // Contract literals: the directory and the file name of the model-slot store the runtime prescribes
        var file = Files.createDirectories(base.resolve("state")).resolve("model-slots.json");
        slotStore = new ModelSlotStore(new AtomicStoreFile(file, LockKey.modelSlots(base)), lockManager);
        // One slot, so the admission of a waiting worker is observable
        scheduler = new ModelSlotScheduler(slotStore, ModelSlotScheduler.MIN_SLOTS,
                ModelSlotScheduler.Liveness.processes(), InstantSource.fixed(now));
    }

    private LeaseRecoveryStep step() {
        return new LeaseRecoveryStep(base, scheduler, audit, List.of(store), clock);
    }

    private LeaseRecoveryStep stepWithoutModelSlots() {
        return new LeaseRecoveryStep(base, null, audit, List.of(store), clock);
    }

    private static String hex(int length) {
        return Generators.strings("0123456789abcdef", length, length).next();
    }

    /** @return a generated slot key that sorts by its prefix */
    private static String slot(String prefix) {
        return "slot-" + prefix + "-" + CoreGenerators.lowerCaseWords(3, 12).next();
    }

    private static String report(Outcome outcome) {
        return assertInstanceOf(Outcome.Done.class, outcome, "the step must be done").report();
    }

    /** Writes the first record of a job, built from its allocated id, in one transaction. */
    private JobRecord write(JobId.Kind kind, Function<JobId, JobRecord> factory) {
        try (var transaction = lockManager.openTransaction()) {
            var job = factory.apply(jobs.allocate(transaction, kind,
                    kind == JobId.Kind.LLM ? workerScope : planScope));
            if (job.status() == Status.QUEUED) {
                jobs.writeQueued(transaction, job);
            } else {
                jobs.writeAhead(transaction, job);
            }
            return job;
        }
    }

    private JobRecord.JobRecordBuilder jobRecord(JobId jobId, JobId.Kind kind) {
        var worker = kind == JobId.Kind.LLM;
        var builder = JobRecord.builder().jobId(jobId).execution(Execution.PROCESS)
                .scope(worker ? workerScope : planScope).budgetKey((worker ? "worker:" : "maven:") + CoreGenerators.lowerCaseWords(3, 12).next())
                .budgetSeconds(Generators.integers(300, 3_600).next())
                .budgetDerivation(new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null))
                .argvDigest(hex(64)).confinement(Confinement.UNAVAILABLE).createdAt(now).clampedValues(List.of());
        if (worker) {
            return builder.worker(WORKER).egress(Egress.UNENFORCED).gitMetadata(GitMetadata.UNENFORCED);
        }
        return kind == JobId.Kind.BUILD || kind == JobId.Kind.PROJECT_SCRIPT ? builder.egress(Egress.UNENFORCED)
                : builder;
    }

    /** @return the record of a worker that waits for a slot: it is running and no process started for it */
    private JobRecord running() {
        return write(JobId.Kind.LLM, jobId -> jobRecord(jobId, JobId.Kind.LLM).status(Status.RUNNING).build());
    }

    /**
     * Writes the record of a job that ended with the given fate.
     *
     * @param kind the kind of the job, whose id a slot names
     * @param fate the fate to record
     * @return the settled record
     */
    private JobRecord settled(JobId.Kind kind, Fate fate) {
        return settledIn(jobs, kind, fate);
    }

    /**
     * Writes the record of a job of one store that ended with the given fate.
     *
     * @param target the job records of the project
     * @param kind   the kind of the job, whose id a slot names
     * @param fate   the fate to record
     * @return the settled record
     */
    private JobRecord settledIn(JobRecordStore target, JobId.Kind kind, Fate fate) {
        try (var transaction = lockManager.openTransaction()) {
            var jobId = target.allocate(transaction, kind, kind == JobId.Kind.LLM ? workerScope : planScope);
            var queued = jobRecord(jobId, kind).status(Status.QUEUED).build();
            target.writeQueued(transaction, queued);
            var ended = queued.toBuilder()
                    .status(fate == Fate.REFUSED ? Status.REFUSED : Status.ENDED)
                    .fate(fate)
                    // Contract literals: the first and the last row of the outcome derivation, which the release
                    // never reads
                    .outcomeRow(fate == Fate.REFUSED ? JobRecord.LAST_OUTCOME_ROW : JobRecord.FIRST_OUTCOME_ROW)
                    .refusalReason(fate == Fate.REFUSED ? REFUSAL : null)
                    .endedAt(now)
                    .build();
            target.writeFate(transaction, ended);
            return ended;
        }
    }

    /** Adds the slot of a worker to the document of the model-slot store. */
    private Lease hold(String projectId, String jobId, HolderInstance holder) {
        var lease = Lease.builder().owner(new LeaseOwner(projectId, ScopeType.PLAN, plan, holder, null)).jobId(jobId)
                .role("writer").workerClass(WorkerClass.WRITER).form(Form.FRESH).planId(plan)
                .acquiredAt(now).leaseExpiresAt(null).build();
        slotStore.update(document -> new Revision<>(
                new Document(append(document.slots(), lease), document.waiting()), lease));
        return lease;
    }

    /** Adds a worker that waits for a slot to the document of the model-slot store. */
    private void waitFor(String jobId, HolderInstance holder) {
        waitFor(PROJECT_A, jobId, holder);
    }

    /** Adds a worker of one project that waits for a slot to the document of the model-slot store. */
    private void waitFor(String projectId, String jobId, HolderInstance holder) {
        var waitingPlan = plan + "-waiting-" + jobId;
        var waiting = Waiting.builder().owner(new LeaseOwner(projectId, ScopeType.PLAN, waitingPlan, holder, null))
                .jobId(jobId).role("writer").workerClass(WorkerClass.WRITER).form(Form.FRESH).planId(waitingPlan)
                .enqueuedAt(now).build();
        slotStore.update(document -> new Revision<>(
                new Document(document.slots(), append(document.waiting(), waiting)), waiting));
    }

    /** Writes a torn record for a job that never had one, as a stop before its first record leaves it. */
    private void tornRecord(JobId jobId) {
        try {
            var file = jobs.recordPath(jobId);
            Files.createDirectories(file.getParent());
            Files.writeString(file, TORN, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Puts a directory where the record file of a job belongs, so reading it fails with an I/O fault. */
    private void unreadableRecord(JobId jobId) {
        try {
            Files.createDirectories(jobs.recordPath(jobId));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static <T> List<T> append(List<T> entries, T entry) {
        var all = new ArrayList<>(entries);
        all.add(entry);
        return List.copyOf(all);
    }

    /** @return the names of the audit records handed over, in their order */
    private List<String> events() {
        return AuditSinkDoubles.eventNames(auditEvents);
    }

    /** @return the single audit record of the release, asserting that exactly one was handed over */
    private AuditEvent singleReleaseRecord() {
        assertEquals(List.of(SLOT_RELEASED), events(), "exactly one release record must be handed over");
        return auditEvents.getValues().getFirst();
    }

    @Test
    @DisplayName("is the leases step")
    void shouldBeLeasesStep() {
        assertEquals(RecoveryStep.Name.LEASES, step().name(), "the step must carry its specified name");
    }

    @Nested
    @DisplayName("the model slot of a job that ended")
    class ModelSlot {

        @ParameterizedTest
        @EnumSource(value = Fate.class, names = {"SUCCEEDED", "REFUSED"})
        @DisplayName("is released on the evidence of its end fate, with one record naming the job and the fate")
        void releasedOnTheEndFate(Fate fate) {
            var job = settled(JobId.Kind.LLM, fate);
            hold(PROJECT_A, job.jobId().value(), RecoveryStepFixtures.dead());

            var outcome = step().run(PROJECT_A);

            var released = singleReleaseRecord();
            assertAll(
                    () -> assertEquals(List.of(), slotStore.snapshot().slots(),
                            "the slot of the ended job must be gone"),
                    () -> assertEquals(SLOT_RELEASED, released.event(), "the record must name the release"),
                    () -> assertEquals(AuditEvent.CATEGORY_STORE, released.category(),
                            "the release is a store record"),
                    () -> assertEquals(AuditEvent.OUTCOME_SUCCEEDED, released.outcome(),
                            "the release must have succeeded"),
                    () -> assertAll("the details of the release record",
                            () -> assertEquals(PROJECT_A, released.details().get(AuditEvent.DETAIL_PROJECT_ID),
                                    "the record must name the project"),
                            () -> assertEquals(EndFateEvidence.SLOT_KIND_MODEL,
                                    released.details().get(EndFateEvidence.DETAIL_SLOT_KIND),
                                    "the record must name the model slot kind"),
                            () -> assertEquals(job.jobId().value(),
                                    released.details().get(AuditEvent.DETAIL_JOB_ID),
                                    "the record must name the job"),
                            () -> assertEquals(fate.wireName(),
                                    released.details().get(EndFateEvidence.DETAIL_FATE),
                                    "the record must name the wire fate"),
                            () -> assertEquals(
                                    EndFateEvidence.transactionId(EndFateEvidence.SLOT_KIND_MODEL, job.jobId()),
                                    released.details().get(AuditEvent.DETAIL_TRANSACTION_ID),
                                    "the record must carry its own transaction id")),
                    () -> assertTrue(report(outcome).startsWith("model slots: 1 released, 0 admitted, 0 kept"),
                            "the report must count the released slot"));
        }

        @Test
        @DisplayName("admits the waiting worker whose runtime is alive into the freed room")
        void admitsTheWaitingWorker() {
            var job = settled(JobId.Kind.LLM, Fate.SUCCEEDED);
            hold(PROJECT_A, job.jobId().value(), RecoveryStepFixtures.dead());
            var next = running();
            waitFor(next.jobId().value(), RecoveryStepFixtures.self());

            var outcome = step().run(PROJECT_A);

            var held = slotStore.snapshot().slots();
            assertAll(
                    () -> assertEquals(List.of(next.jobId().value()), held.stream().map(Lease::jobId).toList(),
                            "the waiting worker must hold the freed slot"),
                    () -> assertEquals(List.of(), slotStore.snapshot().waiting(), "no worker waits any more"),
                    () -> assertTrue(report(outcome).startsWith("model slots: 1 released, 1 admitted"),
                            "the report must count the admitted worker"));
        }

        @Test
        @DisplayName("is kept when the job of the slot has not ended, and no record is written")
        void keptWhileTheJobRuns() {
            var job = running();
            hold(PROJECT_A, job.jobId().value(), RecoveryStepFixtures.dead());

            var outcome = step().run(PROJECT_A);

            assertAll(
                    () -> assertEquals(1, slotStore.snapshot().slots().size(),
                            "the slot of a running job must stay"),
                    () -> assertEquals(List.of(), auditEvents.getValues(),
                            "no record may be written for a kept slot"),
                    () -> assertTrue(report(outcome).startsWith("model slots: 0 released, 0 admitted, 1 kept"),
                            "the report must count the kept slot"));
        }

        @Test
        @DisplayName("is kept when the job record of the slot is absent")
        void keptWithoutAJobRecord() {
            hold(PROJECT_A, jobIds(JobId.Kind.LLM).next(), RecoveryStepFixtures.dead());

            var outcome = step().run(PROJECT_A);

            assertAll(
                    () -> assertEquals(1, slotStore.snapshot().slots().size(),
                            "the slot of the absent record must stay"),
                    () -> assertEquals(List.of(), auditEvents.getValues(),
                            "an absent record is no evidence and writes none"),
                    () -> assertTrue(report(outcome).contains("0 released, 0 admitted, 1 kept"),
                            "the report must count the kept slot"));
        }

        @Test
        @DisplayName("is kept and the unreadable record reported, not released")
        void reportsAnUnreadableRecord() {
            var jobId = new JobId(jobIds(JobId.Kind.LLM).next());
            hold(PROJECT_A, jobId.value(), RecoveryStepFixtures.dead());
            tornRecord(jobId);

            var outcome = step().run(PROJECT_A);

            assertAll(
                    () -> assertEquals(1, slotStore.snapshot().slots().size(),
                            "the slot of the unreadable record stays"),
                    () -> assertEquals(List.of(), auditEvents.getValues(),
                            "an unreadable record is no evidence and writes none"),
                    () -> assertTrue(report(outcome).contains("1 unreadable job record"),
                            "the report must count the unreadable record"));
        }

        @Test
        @DisplayName("is kept and a record that cannot be read by I/O reported, not released")
        void reportsAnUnreadableRecordByIo() {
            var jobId = new JobId(jobIds(JobId.Kind.LLM).next());
            hold(PROJECT_A, jobId.value(), RecoveryStepFixtures.dead());
            unreadableRecord(jobId);

            var outcome = step().run(PROJECT_A);

            assertAll(
                    () -> assertEquals(1, slotStore.snapshot().slots().size(),
                            "the slot of the unreadable record stays"),
                    () -> assertEquals(List.of(), auditEvents.getValues(),
                            "an unreadable record is no evidence and writes none"),
                    () -> assertTrue(report(outcome).contains("1 unreadable job record"),
                            "the report must count the unreadable record"),
                    () -> assertTrue(report(outcome).contains(EndFateEvidence.JOB_RECORD_UNREADABLE),
                            "the report must name the I/O reason"));
        }

        @Test
        @DisplayName("of another project is not judged and stays")
        void anotherProjectIsNotJudged() {
            var job = settled(JobId.Kind.LLM, Fate.SUCCEEDED);
            hold(PROJECT_B, job.jobId().value(), RecoveryStepFixtures.dead());

            step().run(PROJECT_A);

            assertAll(
                    () -> assertEquals(1, slotStore.snapshot().slots().size(),
                            "the slot of another project must stay"),
                    () -> assertEquals(List.of(), auditEvents.getValues(),
                            "the slots of another project are not read for evidence"));
        }

        @Test
        @DisplayName("of a holder that is alive is never judged")
        void liveHolderIsNotJudged() {
            var job = settled(JobId.Kind.LLM, Fate.SUCCEEDED);
            hold(PROJECT_A, job.jobId().value(), RecoveryStepFixtures.self());

            var outcome = step().run(PROJECT_A);

            assertAll(
                    () -> assertEquals(1, slotStore.snapshot().slots().size(),
                            "the slot of a live holder stays"),
                    () -> assertEquals(List.of(), auditEvents.getValues(),
                            "the recovery reads no evidence for a live holder"),
                    () -> assertTrue(report(outcome).contains("0 released, 0 admitted, 0 kept"),
                            "a live holder is not even counted as kept"));
        }

        @Test
        @DisplayName("of an ended job is released and reported as one record")
        void releasedOnTheEndFateIsReported() {
            var job = settled(JobId.Kind.LLM, Fate.KILLED);
            hold(PROJECT_A, job.jobId().value(), RecoveryStepFixtures.dead());

            var outcome = step().run(PROJECT_A);

            assertAll(
                    () -> assertEquals(List.of(SLOT_RELEASED), events(),
                            "the release must be reported by the evidence"),
                    () -> assertTrue(report(outcome).contains("1 released"),
                            "the report must count the released slot"),
                    () -> assertEquals(List.of(), slotStore.snapshot().slots(), "the slot must be gone"));
        }

        @Test
        @DisplayName("cannot carry a job id that is no LLM job id; the store refuses it")
        void noJobIdIsRefusedByTheStore() {
            var name = slot("model");
            var dead = RecoveryStepFixtures.dead();
            var thrown = assertThrows(IllegalArgumentException.class, () -> hold(PROJECT_A, name, dead),
                    "a name that is no job id must be refused");

            assertTrue(thrown.getMessage().contains("job_id"), "the refusal must name the job id");
        }

        @Test
        @DisplayName("drops a dead waiting worker of another project and admits the live one")
        void dropsADeadWaitingWorkerOfAnotherProject() {
            var ended = settled(JobId.Kind.LLM, Fate.SUCCEEDED);
            hold(PROJECT_A, ended.jobId().value(), RecoveryStepFixtures.dead());
            var dead = jobIds(JobId.Kind.LLM).next();
            waitFor(PROJECT_B, dead, RecoveryStepFixtures.dead());
            var live = jobIds(JobId.Kind.LLM).next();
            waitFor(PROJECT_B, live, RecoveryStepFixtures.self());

            step().run(PROJECT_A);

            assertAll(
                    () -> assertEquals(List.of(), slotStore.snapshot().waiting(),
                            "the dead entry is dropped and the live one admitted"),
                    () -> assertEquals(List.of(live), slotStore.snapshot().slots().stream()
                                    .map(Lease::jobId).toList(),
                            "only the live worker of another project is admitted"));
        }

        @Test
        @DisplayName("hands the record to a real audit sink inside the store transaction")
        void runsARealAuditSinkInsideTheStoreTransaction() throws Exception {
            var job = settled(JobId.Kind.LLM, Fate.SUCCEEDED);
            hold(PROJECT_A, job.jobId().value(), RecoveryStepFixtures.dead());
            var next = running();
            waitFor(next.jobId().value(), RecoveryStepFixtures.self());
            Files.createDirectories(LockKey.auditLog(base).lockFile().getParent());
            var log = new AuditLog(base, AuditAnchor.NONE, clock, Generators.letterStrings(3, 8).next());
            var realSink = new AuditLogSink(lockManager, log);
            var step = new LeaseRecoveryStep(base, scheduler, realSink, List.of(store), clock);

            var outcome = step.run(PROJECT_A);

            var releaseRecord = log.snapshot().lines().stream()
                    .map(line -> new String(line.content(), StandardCharsets.UTF_8))
                    .filter(line -> line.contains(SLOT_RELEASED))
                    .findFirst()
                    .orElseThrow();
            assertAll(
                    () -> assertEquals(List.of(next.jobId().value()), slotStore.snapshot().slots().stream()
                            .map(Lease::jobId).toList(), "the live waiting worker is admitted"),
                    () -> assertEquals(List.of(), slotStore.snapshot().waiting(), "no worker waits any more"),
                    () -> assertTrue(releaseRecord.contains(job.jobId().value()),
                            "the durable record names the released job"),
                    () -> assertTrue(releaseRecord.contains(
                                    EndFateEvidence.transactionId(EndFateEvidence.SLOT_KIND_MODEL, job.jobId())),
                            "the durable record carries its transaction id"),
                    () -> assertTrue(report(outcome).startsWith("model slots: 1 released, 1 admitted"),
                            "the report counts the release and the admission"));
        }
    }

    @Nested
    @DisplayName("the crash windows of the release")
    class CrashWindows {

        @Test
        @DisplayName("a model record that cannot be handed over fails the step and keeps the slot")
        void refusedRecordKeepsTheSlot() {
            var job = settled(JobId.Kind.LLM, Fate.SUCCEEDED);
            hold(PROJECT_A, job.jobId().value(), RecoveryStepFixtures.dead());
            AuditSink refusing = createNiceMock(AuditSink.class);
            refusing.append(anyObject(AuditEvent.class));
            expectLastCall().andThrow(new UncheckedIOException("audit log is full",
                    new IOException("audit log is full")));
            replay(refusing);
            var step = new LeaseRecoveryStep(base, scheduler, refusing, List.of(store), clock);

            var outcome = step.run(PROJECT_A);

            var failed = assertInstanceOf(Outcome.Failed.class, outcome, "the step must fail on the refused record");
            assertAll(
                    () -> assertTrue(failed.reason().contains("audit log is full"),
                            "the failure must name the refused record"),
                    () -> assertEquals(1, slotStore.snapshot().slots().size(),
                            "the slot must stay when its record is not durable"));
        }

        @Test
        @DisplayName("a stop after the model record releases on the next run and hands the same id over again")
        void aStopBetweenRecordAndReleaseRepeatsTheId() {
            var job = settled(JobId.Kind.LLM, Fate.SUCCEEDED);
            hold(PROJECT_A, job.jobId().value(), RecoveryStepFixtures.dead());
            Capture<AuditEvent> first = newCapture(CaptureType.ALL);
            AuditSink stopping = createNiceMock(AuditSink.class);
            stopping.append(capture(first));
            expectLastCall().andThrow(new UncheckedIOException("the runtime stopped",
                    new IOException("the runtime stopped")));
            replay(stopping);

            new LeaseRecoveryStep(base, scheduler, stopping, List.of(store), clock).run(PROJECT_A);
            var afterStop = slotStore.snapshot().slots();
            var outcome = step().run(PROJECT_A);

            assertAll(
                    () -> assertEquals(1, afterStop.size(), "the stopped run leaves the slot in place"),
                    () -> assertEquals(1, first.getValues().size(), "the stopped run wrote the record"),
                    () -> assertEquals(List.of(), slotStore.snapshot().slots(),
                            "the next run must release the slot"),
                    () -> assertEquals(
                            first.getValues().getFirst().details().get(AuditEvent.DETAIL_TRANSACTION_ID),
                            singleReleaseRecord().details().get(AuditEvent.DETAIL_TRANSACTION_ID),
                            "the record is handed over again under the same id"),
                    () -> assertTrue(report(outcome).contains("1 released"),
                            "the next run reports the release"));
        }

        @Test
        @DisplayName("a build record that cannot be handed over fails the step and keeps the lease")
        void refusedBuildRecordKeepsTheLease() {
            var job = settled(JobId.Kind.BUILD, Fate.SUCCEEDED);
            claim(store, job.jobId().value(), PROJECT_A, RecoveryStepFixtures.dead());
            AuditSink refusing = createNiceMock(AuditSink.class);
            refusing.append(anyObject(AuditEvent.class));
            expectLastCall().andThrow(new UncheckedIOException("audit log is full",
                    new IOException("audit log is full")));
            replay(refusing);

            var outcome = new LeaseRecoveryStep(base, null, refusing, List.of(store), clock).run(PROJECT_A);

            var failed = assertInstanceOf(Outcome.Failed.class, outcome, "the step must fail on the refused record");
            assertAll(
                    () -> assertTrue(failed.reason().contains("audit log is full"),
                            "the failure must name the refused record"),
                    () -> assertEquals(1, store.snapshot().size(),
                            "the lease must stay when its record is not durable"),
                    () -> assertFalse(store.snapshot().getFirst().owner().isOrphaned(),
                            "the store is untouched by the refused run"));
        }

        @Test
        @DisplayName("a stop after the build record keeps the lease and repeats the same id on the next run")
        void aStopAfterTheBuildRecordRepeatsTheId() {
            var job = settled(JobId.Kind.BUILD, Fate.SUCCEEDED);
            claim(store, job.jobId().value(), PROJECT_A, RecoveryStepFixtures.dead());
            Capture<AuditEvent> first = newCapture(CaptureType.ALL);
            AuditSink stopping = createNiceMock(AuditSink.class);
            stopping.append(capture(first));
            expectLastCall().andThrow(new UncheckedIOException("the runtime stopped",
                    new IOException("the runtime stopped")));
            replay(stopping);

            new LeaseRecoveryStep(base, null, stopping, List.of(store), clock).run(PROJECT_A);
            var afterStop = store.snapshot();
            var outcome = new LeaseRecoveryStep(base, null, audit, List.of(store), clock).run(PROJECT_A);

            assertAll(
                    () -> assertEquals(1, afterStop.size(), "the stopped run leaves the lease in place"),
                    () -> assertEquals(1, first.getValues().size(), "the stopped run wrote the record"),
                    () -> assertEquals(List.of(), store.snapshot(), "the next run must release the lease"),
                    () -> assertEquals(
                            first.getValues().getFirst().details().get(AuditEvent.DETAIL_TRANSACTION_ID),
                            singleReleaseRecord().details().get(AuditEvent.DETAIL_TRANSACTION_ID),
                            "the record is handed over again under the same id"),
                    () -> assertTrue(report(outcome).contains("1 removed"),
                            "the next run reports the release"));
        }

        @Test
        @DisplayName("a store that is refused fails the step and changes nothing else")
        void refusedStoreFailsTheStep() {
            var job = settled(JobId.Kind.LLM, Fate.SUCCEEDED);
            hold(PROJECT_A, job.jobId().value(), RecoveryStepFixtures.dead());
            try {
                // Contract literal: a torn slot store, cut inside its slot array
                Files.writeString(slotStore.store(), "{\"format_version\":1,\"slots\":[", StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }

            var outcome = step().run(PROJECT_A);

            assertAll(
                    () -> assertInstanceOf(Outcome.Failed.class, outcome, "the step must fail on the refused store"),
                    () -> assertEquals(List.of(), auditEvents.getValues(),
                            "a refused store releases nothing and writes no record"),
                    () -> assertEquals(Status.ENDED, jobs.read(job.jobId()).orElseThrow().status(),
                            "the fate of the job is not changed by the step"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a model record appended before a failed document write is repeated on the next run")
        void aModelRecordAppendedBeforeAFailedDocumentWriteIsRepeated() throws Exception {
            var job = settled(JobId.Kind.LLM, Fate.SUCCEEDED);
            hold(PROJECT_A, job.jobId().value(), RecoveryStepFixtures.dead());
            var state = base.resolve("state");
            var permissions = Files.getPosixFilePermissions(state);
            Files.setPosixFilePermissions(state, PosixFilePermissions.fromString("r-xr-xr-x"));
            assumeFalse(Files.isWritable(state), "a state directory without write permission blocks the write");
            try {
                var outcome = step().run(PROJECT_A);

                assertAll(
                        () -> assertInstanceOf(Outcome.Failed.class, outcome,
                                "the failed document write must fail the step"),
                        () -> assertEquals(1, slotStore.snapshot().slots().size(),
                                "the slot stays when the document write fails"),
                        () -> assertEquals(1, auditEvents.getValues().size(), "the record is durable"));
                var first = auditEvents.getValues().getFirst()
                        .details().get(AuditEvent.DETAIL_TRANSACTION_ID);
                Files.setPosixFilePermissions(state, permissions);
                var next = step().run(PROJECT_A);

                assertAll(
                        () -> assertEquals(List.of(), slotStore.snapshot().slots(),
                                "the next run must release the slot"),
                        () -> assertEquals(first, auditEvents.getValues().getLast()
                                        .details().get(AuditEvent.DETAIL_TRANSACTION_ID),
                                "the record is handed over again under the same id"),
                        () -> assertTrue(report(next).contains("1 released"),
                                "the next run reports the release"));
            } finally {
                Files.setPosixFilePermissions(state, permissions);
            }
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a build record appended before a failed store write is repeated on the next run")
        void aBuildRecordAppendedBeforeAFailedStoreWriteIsRepeated() throws Exception {
            var job = settled(JobId.Kind.BUILD, Fate.SUCCEEDED);
            claim(store, job.jobId().value(), PROJECT_A, RecoveryStepFixtures.dead());
            var state = base.resolve("state");
            var permissions = Files.getPosixFilePermissions(state);
            Files.setPosixFilePermissions(state, PosixFilePermissions.fromString("r-xr-xr-x"));
            assumeFalse(Files.isWritable(state), "a state directory without write permission blocks the write");
            try {
                var outcome = new LeaseRecoveryStep(base, null, audit, List.of(store), clock).run(PROJECT_A);

                assertAll(
                        () -> assertInstanceOf(Outcome.Failed.class, outcome,
                                "the failed store write must fail the step"),
                        () -> assertEquals(1, store.snapshot().size(),
                                "the lease stays when the store write fails"),
                        () -> assertEquals(1, auditEvents.getValues().size(), "the record is durable"));
                var first = auditEvents.getValues().getFirst()
                        .details().get(AuditEvent.DETAIL_TRANSACTION_ID);
                Files.setPosixFilePermissions(state, permissions);
                var next = new LeaseRecoveryStep(base, null, audit, List.of(store), clock).run(PROJECT_A);

                assertAll(
                        () -> assertEquals(List.of(), store.snapshot(), "the next run must release the lease"),
                        () -> assertEquals(first, auditEvents.getValues().getLast()
                                        .details().get(AuditEvent.DETAIL_TRANSACTION_ID),
                                "the record is handed over again under the same id"),
                        () -> assertTrue(report(next).contains("1 removed"),
                                "the next run reports the release"));
            } finally {
                Files.setPosixFilePermissions(state, permissions);
            }
        }
    }

    @Nested
    @DisplayName("the build slot of a job that ended")
    class BuildSlot {

        @Test
        @DisplayName("is released on the evidence of its end fate, with one record naming the job and the fate")
        void releasedOnTheEndFate() {
            var job = settled(JobId.Kind.BUILD, Fate.SUCCEEDED);
            claim(store, job.jobId().value(), PROJECT_A, RecoveryStepFixtures.dead());

            var outcome = step().run(PROJECT_A);

            var released = singleReleaseRecord();
            assertAll(
                    () -> assertEquals(List.of(), store.snapshot(), "the lease of the ended job must be gone"),
                    () -> assertEquals(SLOT_RELEASED, released.event(), "the record must name the release"),
                    () -> assertEquals(EndFateEvidence.SLOT_KIND_BUILD,
                            released.details().get(EndFateEvidence.DETAIL_SLOT_KIND), "the record names the kind"),
                    () -> assertEquals(job.jobId().value(), released.details().get(AuditEvent.DETAIL_JOB_ID),
                            "the record must name the job"),
                    () -> assertEquals(Fate.SUCCEEDED.wireName(),
                            released.details().get(EndFateEvidence.DETAIL_FATE), "the record must name the fate"),
                    () -> assertTrue(report(outcome).contains("0 kept, 0 orphaned, 1 removed"),
                            "the report must count the removed lease"));
        }

        @Test
        @DisplayName("of a job that has not ended is orphaned and kept")
        void keptWhileTheJobRuns() {
            var job = running();
            claim(store, job.jobId().value(), PROJECT_A, RecoveryStepFixtures.dead());

            var outcome = step().run(PROJECT_A);

            assertAll(
                    () -> assertEquals(1, store.snapshot().size(), "the lease of a running job stays"),
                    () -> assertTrue(store.snapshot().getFirst().owner().isOrphaned(),
                            "the lease is marked orphaned by the sweep"),
                    () -> assertEquals(List.of(), auditEvents.getValues(),
                            "no record is written for a kept lease"),
                    () -> assertTrue(report(outcome).contains("0 kept, 1 orphaned, 0 removed (all_kept)"),
                            "the report must count the orphaned lease"));
        }

        @Test
        @DisplayName("whose key is no job id is orphaned and kept")
        void keptWithoutAJobId() {
            claim(store, slot("a"), PROJECT_A, RecoveryStepFixtures.dead());

            var outcome = step().run(PROJECT_A);

            assertAll(
                    () -> assertEquals(1, store.snapshot().size(), "a name that is no job id releases nothing"),
                    () -> assertEquals(List.of(), auditEvents.getValues(), "no record is written for it"),
                    () -> assertTrue(report(outcome).contains("1 orphaned"),
                            "the report must count the orphaned lease"));
        }

        @Test
        @DisplayName("reads the records of the project it recovers")
        void readsTheRecordsOfTheRecoveredProject() {
            var job = settledIn(JobRecordStore.ofProject(base, PROJECT_B), JobId.Kind.BUILD, Fate.SUCCEEDED);
            claim(store, job.jobId().value(), PROJECT_B, RecoveryStepFixtures.dead());

            var outcome = step().run(PROJECT_B);

            assertAll(
                    () -> assertEquals(List.of(), store.snapshot(),
                            "the lease of the recovered project is released"),
                    () -> assertTrue(report(outcome).contains("0 kept, 0 orphaned, 1 removed"),
                            "the report must count the released lease"));
        }

        @Test
        @DisplayName("of another project is not judged and stays as it was")
        void anotherProjectIsNotJudged() {
            var job = settled(JobId.Kind.BUILD, Fate.SUCCEEDED);
            var foreign = claim(store, job.jobId().value(), PROJECT_B, RecoveryStepFixtures.dead());

            step().run(PROJECT_A);

            assertAll(
                    () -> assertEquals(List.of(foreign), store.snapshot(),
                            "the lease of another project stays"),
                    () -> assertEquals(List.of(), auditEvents.getValues(),
                            "the leases of another project are not read for evidence"));
        }

        @Test
        @DisplayName("of a holder that is alive is kept and never read for evidence")
        void liveHolderIsNotJudged() {
            var job = settled(JobId.Kind.BUILD, Fate.SUCCEEDED);
            var live = claim(store, job.jobId().value(), PROJECT_A, RecoveryStepFixtures.self());

            var outcome = step().run(PROJECT_A);

            assertAll(
                    () -> assertEquals(List.of(live), store.snapshot(), "the lease of a live holder stays"),
                    () -> assertEquals(List.of(), auditEvents.getValues(),
                            "the recovery reads no evidence for a live holder"),
                    () -> assertTrue(report(outcome).contains("1 kept, 0 orphaned, 0 removed"),
                            "the report must count the kept lease"));
        }

        @Test
        @DisplayName("is reported when the record of its job cannot be read")
        void reportsAnUnreadableRecord() {
            var jobId = new JobId(jobIds(JobId.Kind.BUILD).next());
            claim(store, jobId.value(), PROJECT_A, RecoveryStepFixtures.dead());
            tornRecord(jobId);

            var outcome = step().run(PROJECT_A);

            assertAll(
                    () -> assertEquals(1, store.snapshot().size(), "the lease stays with no evidence"),
                    () -> assertTrue(report(outcome).contains("1 unreadable job record (unreadable)"),
                            "the report must count the unreadable record"));
        }

        @Test
        @DisplayName("counts every unreadable job record, not the distinct refusal codes")
        void countsEveryUnreadableRecord() {
            var first = new JobId(jobIds(JobId.Kind.BUILD).next());
            var second = new JobId(jobIds(JobId.Kind.BUILD).next());
            claim(store, first.value(), PROJECT_A, RecoveryStepFixtures.dead());
            claim(store, second.value(), PROJECT_A, RecoveryStepFixtures.dead());
            tornRecord(first);
            tornRecord(second);

            var outcome = step().run(PROJECT_A);

            assertAll(
                    () -> assertEquals(2, store.snapshot().size(), "both leases stay with no evidence"),
                    () -> assertTrue(report(outcome).contains("2 unreadable job records (unreadable)"),
                            "the report counts records, not refusal codes"));
        }
    }

    @Nested
    @DisplayName("the job of the same recovery")
    class SameRecovery {

        @Test
        @DisplayName("settled killed by the jobs step is released by the leases step of that recovery")
        void killedByTheJobsStepIsReleasedByTheLeasesStep() {
            var job = running();
            hold(PROJECT_A, job.jobId().value(), RecoveryStepFixtures.dead());
            // A worker of a previous runtime without a PID is settled without any signal: rule (c)
            ProcessGroupSignals signals = createNiceMock(ProcessGroupSignals.class);
            replay(signals);
            var jobsStep = new JobRecoveryStep(base, lockManager,
                    new JobRecoveryStep.Signalling(signals, new TerminationProtocol(signals)), audit, now,
                    JobRecoveryStep.Slots.NONE, clock);
            var recovery = new ProjectRecovery(() -> List.of(PROJECT_A),
                    RecoveryStepFixtures.completeSteps(jobsStep, step()), Runnable::run);

            var result = recovery.awaitRecovered(PROJECT_A);

            var settledJob = jobs.read(job.jobId()).orElseThrow();
            assertAll(
                    () -> assertInstanceOf(ProjectRecovery.Result.Recovered.class, result,
                            "the recovery of the project must finish"),
                    () -> assertEquals(Fate.KILLED, settledJob.fate(), "the jobs step settles the job killed"),
                    () -> assertEquals(List.of(), slotStore.snapshot().slots(),
                            "the leases step releases the slot of the settled job"),
                    () -> assertTrue(events().contains(SLOT_RELEASED),
                            "the release record is handed over by the same recovery"));
        }
    }

    @Nested
    @DisplayName("the lease store sweep")
    class Sweep {

        @Test
        @DisplayName("orphans only the leases of the recovered project; those of another project stay as they were")
        void shouldOrphanOnlyLeasesOfProject() {
            var own = claim(store, slot("a"), PROJECT_A, RecoveryStepFixtures.dead());
            var foreign = claim(store, slot("b"), PROJECT_B, RecoveryStepFixtures.dead());

            var outcome = stepWithoutModelSlots().run(PROJECT_A);

            assertAll(
                    () -> assertEquals(List.of(own.withOwner(own.owner().orphaned(now)), foreign), store.snapshot(),
                            "only the lease of the project must be orphaned"),
                    () -> assertTrue(report(outcome).contains("0 kept, 1 orphaned, 0 removed (all_kept)"),
                            "the report must count the orphaned lease"));
        }

        @Test
        @DisplayName("reports a store that does not exist as root_absent and the step is done")
        void shouldReportAbsentStore() {
            var absent = report(stepWithoutModelSlots().run(PROJECT_A));

            assertTrue(absent.endsWith("0 kept, 0 orphaned, 0 removed (root_absent)"),
                    "the report must name the absent store");
        }

        @Test
        @DisplayName("reports an empty store with its counts and the step is done")
        void shouldReportEmptyStore() {
            var own = claim(store, slot("a"), PROJECT_A, RecoveryStepFixtures.self());
            store.release(own.key(), own.owner());

            var empty = report(stepWithoutModelSlots().run(PROJECT_A));

            assertTrue(empty.contains("0 kept, 0 orphaned, 0 removed"), "the report must count an empty store");
        }

        @Test
        @DisplayName("a refused store fails the step with its name and refusal, and no later store is swept")
        void shouldFailOnRefusedStore() throws Exception {
            // Contract literals: the directory and the file name of the model-slot lease store of the runtime
            var following = new LeaseStore(new AtomicStoreFile(base.resolve("state").resolve("model-slots.json"),
                    LockKey.modelSlots(base)), lockManager);
            var untouched = claim(following, slot("b"), PROJECT_A, RecoveryStepFixtures.dead());
            // Contract literal: a torn lease store, cut inside its lease array
            Files.writeString(store.store(), "{\"format_version\":1,\"leases\":[", StandardCharsets.UTF_8);

            var outcome = new LeaseRecoveryStep(base, null, audit, List.of(store, following), clock).run(PROJECT_A);

            assertAll(
                    () -> assertEquals(new Outcome.Failed("lease store " + store.store() + " refused: UNREADABLE"),
                            outcome, "the failure must name the refused store"),
                    () -> assertEquals(List.of(untouched), following.snapshot(),
                            "the following store must not be swept"));
        }

        @Test
        @DisplayName("without a lease store and without model slots there is nothing to sweep")
        void shouldReportNoStore() {
            var outcome = new LeaseRecoveryStep(base, null, audit, List.of(), clock).run(PROJECT_A);

            assertEquals(new Outcome.Done("no lease store"), outcome, "the step must report no lease store");
        }
    }
}
