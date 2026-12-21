/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.words;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArgument;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.store.AtomicStoreFile;
import de.planmarshall.core.store.HolderInstance;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.Confinement;
import de.planmarshall.core.store.JobRecord.Execution;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.LeaseOwner;
import de.planmarshall.core.store.LeaseRecord;
import de.planmarshall.core.store.LeaseStore;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ScopeType;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkerState;
import de.planmarshall.core.store.WorkerStateCodec;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.job.JobSettlement.Report;
import de.planmarshall.runtime.job.SettlementStep.Name;
import de.planmarshall.runtime.job.SettlementStep.Outcome;
import de.planmarshall.runtime.job.SettlementStep.Settled;
import de.planmarshall.runtime.job.SettlementStep.Slot;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The settlement of a job at its end (PM-EXEC-4, PM-ARCH-7): the steps run in the fixed write order whatever order
 * they are given in, a failure injected at any step stops the later ones and leaves the stores consistent, so a released
 * slot never precedes the recorded fate, and the steps whose stores do not exist report themselves as not implemented.
 * The settlement runs over a real job record store and a real build-slot lease store on the lock manager of the
 * runtime; a replacement or failing step is an EasyMock double.
 * <p>
 * Contract literals that stay: the order of the step names, the outcome texts of the fate and slot steps, the key of
 * the build slot, the malformed store content {@code {} and the not-implemented marker. The project, the plans, the
 * job id, the instants, the PID, the budget, the digest and the details of the doubled steps are generated.
 */
@EnableGeneratorController
@DisplayName("Job settlement")
class JobSettlementTest {

    /** The key of the build slot: the fixture's one slot. */
    private static final String SLOT_KEY = "build-slot-1";

    /** The report contract of the fate step of a succeeded worker job. */
    private static final String WORKER_FATE_REPORT = "fate succeeded recorded; worker block terminal";

    @TempDir
    Path base;

    private FileLockManager lockManager;
    private JobRecordStore records;
    private LeaseStore slots;
    private LeaseOwner owner;
    private String project;
    private Scope plan;
    private JobId job;
    private Instant createdAt;
    private String budgetKey;
    private int budgetSeconds;
    private String argvDigest;
    private long pid;
    private String doneDetail;

    @BeforeEach
    void createStores() throws IOException {
        project = CoreGenerators.projectEnrolments().next().projectId();
        plan = new Scope(Scope.Type.PLAN, RuntimeGenerators.planIds().next());
        job = new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next());
        createdAt = Instant.ofEpochSecond(Generators.longs(0, 4_000_000_000L).next());
        budgetKey = "maven:" + words().next();
        budgetSeconds = Generators.integers(10, 3600).next();
        argvDigest = RuntimeGenerators.sha256Digests().next();
        pid = Generators.longs(2, 4_000_000).next();
        doneDetail = Generators.letterStrings(1, 32).next();
        lockManager = new FileLockManager(_ -> {
        });
        records = JobRecordStore.ofProject(base, project);
        var slotFile = Files.createDirectories(base.resolve("state")).resolve("build-slots.json");
        slots = new LeaseStore(new AtomicStoreFile(slotFile, LockKey.buildSlots(base)), lockManager);
        var self = ProcessHandle.current();
        owner = new LeaseOwner(project, ScopeType.PLAN, plan.id(),
                new HolderInstance(self.pid(), self.info().startInstant().orElseThrow()), null);
    }

    private JobRecord postSpawn() {
        return JobRecord.builder().jobId(job).execution(Execution.PROCESS).scope(plan).budgetKey(budgetKey)
                .budgetSeconds(budgetSeconds)
                .budgetDerivation(new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null))
                .argvDigest(argvDigest).status(Status.RUNNING).confinement(Confinement.UNAVAILABLE)
                .egress(JobRecord.Egress.UNENFORCED)
                .createdAt(createdAt).clampedValues(List.of()).pid(pid).processStartedAt(createdAt.plusMillis(20))
                .spawnedAt(createdAt).build();
    }

    private JobRecord ended() {
        return postSpawn().toBuilder().status(Status.ENDED).fate(Fate.SUCCEEDED).outcomeRow(7)
                .endedAt(createdAt.plusSeconds(60)).childWallMs(59_000L).exitCode(0L).build();
    }

    /** Runs the job to its post-spawn record and claims its build slot. */
    private Settled runningJobWithSlot() {
        try (var transaction = lockManager.openTransaction()) {
            records.writeAhead(transaction, postSpawn().toBuilder().pid(null).processStartedAt(null).spawnedAt(null)
                    .build());
        }
        try (var transaction = lockManager.openTransaction()) {
            records.writePostSpawn(transaction, postSpawn());
        }
        assertTrue(slots.claim(new LeaseRecord(SLOT_KEY, owner, createdAt, null)).granted(),
                "the job's build slot is granted");
        return new Settled(ended(), new Slot(slots, SLOT_KEY, owner));
    }

    @Test
    @DisplayName("the fate step writes the terminal worker block with the fate")
    void theFateStepWritesTheTerminalWorkerBlock() {
        var workerJob = new JobId(RuntimeGenerators.jobIds(JobId.Kind.LLM).next());
        var digest = RuntimeGenerators.sha256Digests().next();
        var connectedAt = createdAt.plusSeconds(1);
        var running = workerRunning(workerJob, workerState(workerJob, digest, connectedAt));
        try (var transaction = lockManager.openTransaction()) {
            records.writeAhead(transaction, running);
        }

        var report = JobSettlement.of(records, lockManager).settle(new Settled(workerSettled(running), null));

        var written = writtenWorker(workerJob);
        assertAll(
                () -> assertTrue(report.stoppedAt().isEmpty(), "the settlement runs every step"),
                () -> assertTrue(written.state().isTerminal(), "the record carries a terminal worker block"),
                () -> assertEquals(WorkerState.EndReason.TASK_DONE, written.endReason(),
                        "the fate names the task-done end"),
                () -> assertEquals(createdAt.plusSeconds(60), written.stateAt(),
                        "the terminal instant is the job's ended-at"),
                () -> assertNull(written.task(), "the terminal block clears the leased task"),
                () -> assertEquals(new Outcome.Done(WORKER_FATE_REPORT), report.steps().getFirst().outcome(),
                        "the fate step reports the worker's fate"));
    }

    @Test
    @DisplayName("the fate step derives the terminal block from the worker state the record carries")
    void theFateStepKeepsTheNewestWorkerState() {
        var workerJob = new JobId(RuntimeGenerators.jobIds(JobId.Kind.LLM).next());
        var digest = RuntimeGenerators.sha256Digests().next();
        var stale = workerRunning(workerJob, workerState(workerJob, digest, createdAt.plusSeconds(1)));
        var newestConnectedAt = createdAt.plusSeconds(5);
        var newest = workerState(workerJob, digest, newestConnectedAt).toBuilder()
                .state(WorkerState.State.WAITING).stateAt(newestConnectedAt).task(null).build();
        try (var transaction = lockManager.openTransaction()) {
            records.writeAhead(transaction, stale);
        }
        try (var transaction = lockManager.openTransaction()) {
            records.writeWorker(transaction, workerJob, newest);
        }

        // The runner decided the fate on the record it read before the transport wrote the newer worker state.
        var report = JobSettlement.of(records, lockManager).settle(new Settled(workerSettled(stale), null));

        var written = writtenWorker(workerJob);
        assertAll(
                () -> assertTrue(report.stoppedAt().isEmpty(), "the settlement runs every step"),
                () -> assertTrue(written.state().isTerminal(), "the record carries a terminal worker block"),
                () -> assertEquals(WorkerState.EndReason.TASK_DONE, written.endReason(),
                        "the fate names the task-done end"),
                () -> assertEquals(newestConnectedAt, written.connectedAt(),
                        "the worker state written after the runner's read survives"),
                () -> assertEquals(createdAt.plusSeconds(60), written.stateAt(),
                        "the terminal instant is the job's ended-at"));
    }

    @Test
    @DisplayName("the fate step keeps a stored terminal block as the record carries it")
    void theFateStepKeepsAStoredTerminalBlock() {
        var workerJob = new JobId(RuntimeGenerators.jobIds(JobId.Kind.LLM).next());
        var digest = RuntimeGenerators.sha256Digests().next();
        var stale = workerRunning(workerJob, workerState(workerJob, digest, createdAt.plusSeconds(1)));
        var terminalStateAt = createdAt.plusSeconds(5);
        var terminal = workerState(workerJob, digest, terminalStateAt).toBuilder()
                .state(WorkerState.State.ENDED).stateAt(terminalStateAt).task(null)
                .endReason(WorkerState.EndReason.WITHDRAWN).build();
        try (var transaction = lockManager.openTransaction()) {
            records.writeAhead(transaction, stale);
        }
        try (var transaction = lockManager.openTransaction()) {
            records.writeWorker(transaction, workerJob, terminal);
        }

        JobSettlement.of(records, lockManager).settle(new Settled(workerSettled(stale), null));

        var written = writtenWorker(workerJob);
        assertAll(
                () -> assertEquals(WorkerState.State.ENDED, written.state(),
                        "the stored terminal block survives the fate"),
                () -> assertEquals(WorkerState.EndReason.WITHDRAWN, written.endReason(),
                        "the stored end reason survives the fate"),
                () -> assertEquals(terminalStateAt, written.stateAt(),
                        "the stored terminal instant survives the fate write"));
    }

    @Test
    @DisplayName("the fate step keeps a stored worker block the codec refuses and still records the fate")
    void theFateStepKeepsARefusedWorkerBlock() {
        var workerJob = new JobId(RuntimeGenerators.jobIds(JobId.Kind.LLM).next());
        var digest = RuntimeGenerators.sha256Digests().next();
        var running = workerRunning(workerJob, workerState(workerJob, digest, createdAt.plusSeconds(1)));
        // A fixture block the codec refuses: a JSON object that names no member of a worker state.
        var refused = "{\"not\":\"a worker state\"}";
        try (var transaction = lockManager.openTransaction()) {
            records.writeAhead(transaction, running.withWorker(refused));
        }

        // The runner decided the fate on its own readable snapshot; the stored block is the one the codec refuses.
        var outcome = SettlementStep.fate(records, lockManager).run(new Settled(workerSettled(running), null));

        var stored = records.read(workerJob).orElseThrow();
        var recordPath = records.recordPath(workerJob);
        var keptBlock = stored.worker();
        assertAll(
                () -> assertEquals(new Outcome.Done(WORKER_FATE_REPORT), outcome,
                        "the fate step reports the recorded fate"),
                () -> assertEquals(refused, keptBlock, "the refused worker block is kept as stored"),
                () -> assertThrows(StoreRefusal.class, () -> WorkerStateCodec.read(recordPath, keptBlock),
                        "the kept block is still one the codec refuses"),
                () -> assertEquals(Status.ENDED, stored.status(), "the record is settled despite its block"),
                () -> assertEquals(Fate.SUCCEEDED, stored.fate(), "the record carries the job's fate"));
    }

    /** @return the running record of a worker job, carrying the given worker state */
    private JobRecord workerRunning(JobId workerJob, WorkerState worker) {
        return JobRecord.builder().jobId(workerJob).execution(Execution.PROCESS)
                .scope(new Scope(Scope.Type.PROJECT, null))
                .worker(WorkerStateCodec.write(worker)).egress(JobRecord.Egress.UNENFORCED)
                .gitMetadata(JobRecord.GitMetadata.UNENFORCED)
                .budgetKey(budgetKey).budgetSeconds(budgetSeconds)
                .budgetDerivation(new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null))
                .status(Status.RUNNING).confinement(Confinement.UNAVAILABLE).createdAt(createdAt)
                .clampedValues(List.of()).build();
    }

    /** @return the settled record of a worker job whose job succeeded */
    private JobRecord workerSettled(JobRecord running) {
        return running.toBuilder().status(Status.ENDED).fate(Fate.SUCCEEDED).outcomeRow(7)
                .spawnedAt(createdAt).endedAt(createdAt.plusSeconds(60)).childWallMs(59_000L).exitCode(0L).build();
    }

    /** @return the worker state of a running worker job, connected at the given instant and holding a leased task */
    private WorkerState workerState(JobId workerJob, String digest, Instant connectedAt) {
        return WorkerState.builder()
                .role("implementer")
                .configurationDigest(digest)
                .roleClass(WorkerState.RoleClass.WRITER)
                .form(WorkerState.Form.FRESH)
                .harness("claude")
                .harnessVersion("1.5.0")
                .profileSource(WorkerState.ProfileSource.RELEASE)
                .profileDigest("sha256:" + digest)
                .model("claude-sonnet-4")
                .generationId(workerJob)
                .workdir(new WorkerState.Workdir(WorkerState.Workdir.Kind.PROJECT_CHECKOUT, null))
                .promptDigest(digest)
                .jobTokenSha256(digest)
                .connectedAt(connectedAt)
                .state(WorkerState.State.EXECUTING)
                .stateAt(connectedAt)
                .task(RuntimeGenerators.queueTaskIds().next())
                .servedTasks(List.of())
                .idleWakeups(0L)
                .contextTokens(WorkerState.ContextTokens.NOT_MEASURED)
                .deliveredSkills(List.of())
                .startFailure(false)
                .build();
    }

    /** @return the worker block the settled record of the job carries */
    private WorkerState writtenWorker(JobId workerJob) {
        return WorkerStateCodec.read(records.recordPath(workerJob),
                records.read(workerJob).orElseThrow().worker());
    }

    private boolean fateRecorded() {
        return records.read(job).orElseThrow().status() == Status.ENDED;
    }

    private boolean slotHeld() {
        return slots.snapshot().stream().anyMatch(lease -> SLOT_KEY.equals(lease.key()));
    }

    /** @return an EasyMock double of a step of that name whose run does what the behaviour does */
    private static SettlementStep step(Name name, Function<Settled, Outcome> behaviour) {
        SettlementStep step = createMock(SettlementStep.class);
        expect(step.name()).andStubReturn(name);
        expect(step.run(anyObject(Settled.class))).andStubAnswer(() -> behaviour.apply(getCurrentArgument(0)));
        replay(step);
        return step;
    }

    /** A step that records its name when it runs and is done. */
    private SettlementStep recording(Name name, List<Name> ran) {
        return step(name, settled -> {
            ran.add(name);
            return new Outcome.Done(doneDetail);
        });
    }

    /** A step that fails: the crash injected at its place. */
    private static SettlementStep failing(Name name) {
        return step(name, settled -> new Outcome.Failed("crash injected at " + name));
    }

    @Nested
    @DisplayName("the order")
    class Order {

        /** The orders the steps are given in, each a deliberate permutation of the fixed order. */
        static Stream<Arguments> givenOrders() {
            var natural = List.of(Name.values());
            var reversed = new ArrayList<>(natural);
            Collections.reverse(reversed);
            var slotFirst = new ArrayList<>(natural);
            slotFirst.remove(Name.SLOT_RELEASE);
            slotFirst.addFirst(Name.SLOT_RELEASE);
            return Stream.of(Arguments.of("natural", natural), Arguments.of("reversed", reversed),
                    Arguments.of("slot release first", slotFirst));
        }

        @ParameterizedTest(name = "given {0}")
        @MethodSource("givenOrders")
        @DisplayName("is the fixed write order whatever order the steps are given in")
        void fixedOrder(String given, List<Name> names) {
            var ran = new ArrayList<Name>();
            var settlement = new JobSettlement(names.stream().map(name -> recording(name, ran)).toList());

            var report = settlement.settle(new Settled(ended(), null));

            var order = List.of(Name.values());
            assertAll(
                    () -> assertEquals(order, ran, "the steps ran in the fixed order"),
                    () -> assertEquals(order, settlement.order(), "the settlement holds the fixed order"),
                    () -> assertEquals(order, report.steps().stream().map(JobSettlement.StepReport::name).toList(),
                            "the report lists the fixed order"),
                    () -> assertTrue(report.complete(), "the settlement completed"),
                    () -> assertEquals(Name.FATE, order.getFirst(), "the fate is written first"),
                    () -> assertTrue(order.indexOf(Name.FATE) < order.indexOf(Name.SLOT_RELEASE),
                            "the fate precedes the slot release"));
        }

        @Test
        @DisplayName("needs exactly one step per name")
        void oneStepPerName() {
            var ran = new ArrayList<Name>();
            var missing = Arrays.stream(Name.values()).filter(name -> name != Name.METRICS_ROW)
                    .map(name -> recording(name, ran)).toList();
            var duplicate = new ArrayList<>(Arrays.stream(Name.values()).map(name -> recording(name, ran)).toList());
            duplicate.add(recording(Name.FATE, ran));
            var running = postSpawn();
            Slot noSlot = null;

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> new JobSettlement(missing),
                            "a missing step is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new JobSettlement(duplicate),
                            "a duplicate step is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Settled(running, noSlot),
                            "a running job is not settled"));
        }
    }

    @Nested
    @DisplayName("over the real stores")
    class RealStores {

        @Test
        @DisplayName("matched control: a full settlement records the fate and releases the slot exactly once")
        void fullSettlement() {
            var settled = runningJobWithSlot();

            var report = JobSettlement.of(records, lockManager).settle(settled);

            var releases = report.steps().stream().filter(step -> step.name() == Name.SLOT_RELEASE).toList();
            assertAll(
                    () -> assertTrue(report.complete(), "the full settlement completed"),
                    () -> assertTrue(report.stoppedAt().isEmpty(), "the full settlement did not stop"),
                    () -> assertEquals(ended(), records.read(job).orElseThrow(), "the ended record was written"),
                    () -> assertFalse(slotHeld(), "the slot was released"),
                    () -> assertEquals(1, releases.size(), "the slot was released once"),
                    () -> assertEquals(new Outcome.Done("slot " + SLOT_KEY + " released"),
                            releases.getFirst().outcome(), "the release reports the slot"),
                    () -> assertEquals(new Outcome.Done("fate succeeded recorded"),
                            report.steps().getFirst().outcome(), "the fate step reports the fate"));
        }

        @Test
        @DisplayName("the steps without a store are seams that report they are not implemented")
        void seams() {
            var report = JobSettlement.of(records, lockManager).settle(runningJobWithSlot());

            var seams = report.steps().stream().filter(step -> step.name() != Name.FATE
                    && step.name() != Name.SLOT_RELEASE).toList();
            assertAll(
                    () -> assertEquals(List.of(Name.WORKER_QUEUE_TASK, Name.METRICS_ROW, Name.CHANGE_LEDGER_ROW,
                                    Name.TIMING_OBSERVATION, Name.JOB_PRIVATE_DIRECTORY),
                            seams.stream().map(JobSettlement.StepReport::name).toList(),
                            "the seams are the steps without a store"),
                    () -> assertTrue(seams.stream().allMatch(step -> step.outcome()
                                    .equals(new Outcome.Done(SettlementStep.NOT_IMPLEMENTED))),
                            "every seam reports not implemented"));
        }

        @ParameterizedTest(name = "crash at {0}")
        @EnumSource(Name.class)
        @DisplayName("a failed fate stops every step; other failures still release the slot and remove the job-private directory")
        void crashInjection(Name crash) {
            var settled = runningJobWithSlot();
            var steps = new ArrayList<SettlementStep>();
            for (var name : Name.values()) {
                steps.add(name == crash ? failing(name) : switch (name) {
                    case FATE -> SettlementStep.fate(records, lockManager);
                    case SLOT_RELEASE -> SettlementStep.slotRelease();
                    default -> SettlementStep.notImplemented(name);
                });
            }

            var report = new JobSettlement(steps).settle(settled);

            var fateRecorded = fateRecorded();
            var slotReleased = !slotHeld();
            boolean cleanupExpected = crash != Name.FATE;
            assertAll(
                    () -> assertEquals(Optional.of(crash), report.stoppedAt(), "the report names the failed step"),
                    () -> assertEquals(List.of(crash), report.failedSteps(), "every failed step is named"),
                    () -> assertFalse(report.complete(), "the failed settlement did not complete"),
                    () -> assertEquals(crash != Name.FATE, fateRecorded, "the fate is recorded unless it failed"),
                    () -> assertEquals(cleanupExpected && crash != Name.SLOT_RELEASE, slotReleased,
                            "the slot is released after any earlier failure only"),
                    () -> assertTrue(fateRecorded || !slotReleased, "a released slot precedes the recorded fate"),
                    () -> assertEquals(crash == Name.FATE, report.steps().size() == 1,
                            "a failed fate stops every later step"),
                    () -> assertEquals(cleanupExpected,
                            report.steps().stream().anyMatch(step -> step.name() == Name.JOB_PRIVATE_DIRECTORY),
                            "the job-private directory runs after any earlier failure"));
        }

        static Stream<Name> earlierSteps() {
            return Arrays.stream(Name.values())
                    .filter(name -> name.ordinal() > Name.FATE.ordinal()
                            && name.ordinal() < Name.SLOT_RELEASE.ordinal());
        }

        @Test
        @DisplayName("an earlier failure reports the skipped steps, but the gate step still runs")
        void earlierFailureReportsSkippedSteps() {
            var report = JobSettlement.of(records, lockManager,
                    Map.of(Name.WORKER_QUEUE_TASK, failing(Name.WORKER_QUEUE_TASK))).settle(runningJobWithSlot());

            assertAll("skipped steps",
                    () -> assertEquals(List.of(Name.METRICS_ROW, Name.TIMING_OBSERVATION),
                            report.skippedSteps(), "the skipped non-gate steps are named"),
                    () -> assertTrue(report.steps().stream().anyMatch(step -> step.name() == Name.CHANGE_LEDGER_ROW),
                            "the gate step runs regardless of the failed worker queue task"),
                    () -> assertTrue(report.steps().stream().anyMatch(step -> step.name() == Name.SLOT_RELEASE),
                            "the cleanup steps still run"));
        }

        @Test
        @DisplayName("a failed metrics row still runs the gate step")
        void gateRunsAfterMetricsFailure() {
            var metricsReport = JobSettlement.of(records, lockManager,
                    Map.of(Name.METRICS_ROW, failing(Name.METRICS_ROW))).settle(runningJobWithSlot());

            assertTrue(metricsReport.steps().stream().anyMatch(step -> step.name() == Name.CHANGE_LEDGER_ROW),
                    "the gate step runs after a failed metrics row");
        }

        @Test
        @DisplayName("a failed fate skips every later step including the cleanup steps")
        void fateFailureSkipsCleanup() {
            var fateSteps = new ArrayList<SettlementStep>();
            for (var name : Name.values()) {
                fateSteps.add(name == Name.FATE ? failing(name) : SettlementStep.notImplemented(name));
            }
            var fateReport = new JobSettlement(fateSteps).settle(runningJobWithSlot());

            assertEquals(List.of(Name.WORKER_QUEUE_TASK, Name.METRICS_ROW, Name.CHANGE_LEDGER_ROW,
                            Name.TIMING_OBSERVATION, Name.SLOT_RELEASE, Name.JOB_PRIVATE_DIRECTORY),
                    fateReport.skippedSteps(), "a failed fate skips every later step including cleanup");
        }

        @ParameterizedTest(name = "failed {0}")
        @MethodSource("earlierSteps")
        @DisplayName("each earlier step failure through the replacement seam still releases the slot")
        void earlierStepFailureStillReleasesTheSlot(Name earlier) {
            var report = JobSettlement.of(records, lockManager, Map.of(earlier, failing(earlier)))
                    .settle(runningJobWithSlot());

            assertAll("earlier failure releases the slot",
                    () -> assertTrue(fateRecorded(), "the fate was recorded"),
                    () -> assertFalse(slotHeld(), "the slot was released despite the earlier failure"),
                    () -> assertEquals(List.of(earlier), report.failedSteps(), "the report names the failed step"),
                    () -> assertTrue(report.steps().stream().anyMatch(step -> step.name() == Name.SLOT_RELEASE),
                            "the slot release step ran"));
        }

        @Test
        @DisplayName("an unreadable job record fails the fate step, and the slot stays held")
        void fateStoreFailure() throws Exception {
            var settled = runningJobWithSlot();
            Files.writeString(records.recordPath(job), "{");

            var report = JobSettlement.of(records, lockManager).settle(settled);

            assertAll(
                    () -> assertEquals(Optional.of(Name.FATE), report.stoppedAt(), "the settlement stopped at fate"),
                    () -> assertInstanceOf(Outcome.Failed.class, report.steps().getFirst().outcome(),
                            "the fate step failed"),
                    () -> assertTrue(slotHeld(), "the slot of the job stays held"));
        }

        @Test
        @DisplayName("an unreadable lease store fails the slot release after the fate was recorded")
        void slotStoreFailure() throws Exception {
            var settled = runningJobWithSlot();
            Files.writeString(slots.store(), "{");

            var report = JobSettlement.of(records, lockManager).settle(settled);

            assertAll(
                    () -> assertEquals(Optional.of(Name.SLOT_RELEASE), report.stoppedAt(),
                            "the report names the failed release"),
                    () -> assertInstanceOf(Outcome.Failed.class, report.steps().stream()
                                    .filter(step -> step.name() == Name.SLOT_RELEASE).findFirst().orElseThrow()
                                    .outcome(),
                            "the release step failed"),
                    () -> assertTrue(fateRecorded(), "the fate was recorded before"));
        }
    }

    @Nested
    @DisplayName("the slot release")
    class SlotRelease {

        @Test
        @DisplayName("releases nothing for a job without a slot")
        void noSlot() {
            var outcome = SettlementStep.slotRelease().run(new Settled(ended(), null));

            assertEquals(new Outcome.Done("no slot held"), outcome, "a job without a slot releases nothing");
        }

        @Test
        @DisplayName("leaves a lease in place that another owner holds by now")
        void foreignOwner() {
            var other = new LeaseOwner(project, ScopeType.PLAN, "plan-other-" + words().next(), owner.holderInstance(),
                    null);
            assertTrue(slots.claim(new LeaseRecord(SLOT_KEY, other, createdAt, null)).granted(),
                    "the other owner's slot is granted");

            var outcome = SettlementStep.slotRelease().run(new Settled(ended(),
                    new Slot(slots, SLOT_KEY, owner)));

            assertAll(
                    () -> assertEquals(new Outcome.Done("slot " + SLOT_KEY + " not held by the job"), outcome,
                            "the release reports the foreign holder"),
                    () -> assertTrue(slotHeld(), "the foreign lease stays in place"));
        }
    }

    @Nested
    @DisplayName("the replacement steps")
    class ReplacementSteps {

        @Test
        @DisplayName("a replaced step runs in the order of its name")
        void replacedStepRunsInItsPlace() {
            var ran = new ArrayList<Name>();

            var report = JobSettlement.of(records, lockManager, Map.of(Name.CHANGE_LEDGER_ROW,
                    recording(Name.CHANGE_LEDGER_ROW, ran))).settle(runningJobWithSlot());

            assertAll(
                    () -> assertEquals(List.of(Name.values()), report.steps().stream()
                            .map(JobSettlement.StepReport::name).toList(), "the fixed order is unchanged"),
                    () -> assertEquals(List.of(Name.CHANGE_LEDGER_ROW), ran, "the replacement ran once"),
                    () -> assertFalse(slotHeld(), "the slot was released after the settlement"),
                    () -> assertEquals(new Outcome.Done(doneDetail), report.steps().stream()
                            .filter(step -> step.name() == Name.CHANGE_LEDGER_ROW).findFirst().orElseThrow()
                            .outcome(), "the replacement reports what it did"),
                    () -> assertEquals(new Outcome.Done(SettlementStep.NOT_IMPLEMENTED), report.steps().stream()
                            .filter(step -> step.name() == Name.TIMING_OBSERVATION).findFirst().orElseThrow()
                            .outcome(), "a name without a replacement stays a seam"));
        }

        @Test
        @DisplayName("a failed replacement still releases the slot and names the failed step")
        void failedReplacementStillReleasesSlot() {
            var report = JobSettlement.of(records, lockManager, Map.of(Name.TIMING_OBSERVATION,
                    failing(Name.TIMING_OBSERVATION))).settle(runningJobWithSlot());

            assertAll(
                    () -> assertEquals(Optional.of(Name.TIMING_OBSERVATION), report.stoppedAt(),
                            "the report names the failed replaced step"),
                    () -> assertFalse(report.complete(), "the settlement did not complete"),
                    () -> assertTrue(report.steps().stream().anyMatch(step -> step.name() == Name.SLOT_RELEASE),
                            "the slot release ran after the failure"),
                    () -> assertTrue(fateRecorded(), "the fate was recorded before the failure"),
                    () -> assertFalse(slotHeld(), "the slot was released after the failure"));
        }

        @Test
        @DisplayName("a replacement step that throws a store exception still releases the slot")
        void throwingReplacementStillReleasesSlot() {
            var message = Generators.letterStrings(1, 32).next();
            var throwing = step(Name.TIMING_OBSERVATION, settled -> {
                throw new UncheckedIOException(new IOException(message));
            });

            var report = JobSettlement.of(records, lockManager, Map.of(Name.TIMING_OBSERVATION, throwing))
                    .settle(runningJobWithSlot());

            assertAll(
                    () -> assertEquals(Optional.of(Name.TIMING_OBSERVATION), report.stoppedAt(),
                            "the store failure is reported at the step"),
                    () -> assertInstanceOf(Outcome.Failed.class, report.steps().stream()
                                    .filter(step -> step.name() == Name.TIMING_OBSERVATION).findFirst().orElseThrow()
                                    .outcome(),
                            "the store failure is a failed step"),
                    () -> assertFalse(slotHeld(), "the slot was released after the throwing step"));
        }

        @Test
        @DisplayName("a replacement step that throws a runtime fault still releases the slot")
        void runtimeFaultReplacementStillReleasesSlot() {
            var message = Generators.letterStrings(1, 32).next();
            var throwing = step(Name.TIMING_OBSERVATION, settled -> {
                throw new IllegalStateException(message);
            });

            var report = JobSettlement.of(records, lockManager, Map.of(Name.TIMING_OBSERVATION, throwing))
                    .settle(runningJobWithSlot());

            assertAll(
                    () -> assertEquals(Optional.of(Name.TIMING_OBSERVATION), report.stoppedAt(),
                            "the runtime fault is reported at the step"),
                    () -> assertInstanceOf(Outcome.Failed.class, report.steps().stream()
                                    .filter(step -> step.name() == Name.TIMING_OBSERVATION).findFirst().orElseThrow()
                                    .outcome(),
                            "the runtime fault is a failed step"),
                    () -> assertFalse(slotHeld(), "the slot was released after the runtime fault"));
        }

        @Test
        @DisplayName("refuses a replacement filed under another name")
        void refusesAMisnamedReplacement() {
            var mismatched = Map.of(Name.METRICS_ROW, recording(Name.TIMING_OBSERVATION, new ArrayList<>()));

            assertThrows(IllegalArgumentException.class,
                    () -> JobSettlement.of(records, lockManager, mismatched),
                    "a replacement under another name is refused");
        }

        @Test
        @DisplayName("refuses to replace an implemented step")
        void refusesAnImplementedStep() {
            var fate = Map.of(Name.FATE, recording(Name.FATE, new ArrayList<>()));
            var slotRelease = Map.of(Name.SLOT_RELEASE, recording(Name.SLOT_RELEASE, new ArrayList<>()));

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> JobSettlement.of(records, lockManager, fate),
                            "the fate step cannot be replaced"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> JobSettlement.of(records, lockManager, slotRelease),
                            "the slot release cannot be replaced"));
        }
    }

    @Test
    @DisplayName("a report without steps has not stopped and is not complete")
    void emptyReport() {
        var report = new Report(List.of());

        assertAll(
                () -> assertTrue(report.stoppedAt().isEmpty(), "an empty report has not stopped"),
                () -> assertFalse(report.complete(), "an empty report is not complete"));
    }
}
