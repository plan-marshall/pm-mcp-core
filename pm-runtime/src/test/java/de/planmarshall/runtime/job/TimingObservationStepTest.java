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

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.queue.QueueTaskRecord.Attempt;
import de.planmarshall.core.queue.QueueTaskRecord.AttemptEnd;
import de.planmarshall.core.store.AtomicStoreFile;
import de.planmarshall.core.store.BuildTimings.Baseline;
import de.planmarshall.core.store.BuildTimings.KeyTimings;
import de.planmarshall.core.store.BuildTimingsStore;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.BudgetDerivation.Kind;
import de.planmarshall.core.store.JobRecord.Confinement;
import de.planmarshall.core.store.JobRecord.Execution;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.WorkerState;
import de.planmarshall.core.store.WorkerStateCodec;
import de.planmarshall.runtime.job.SettlementStep.Name;
import de.planmarshall.runtime.job.SettlementStep.Outcome;
import de.planmarshall.runtime.job.SettlementStep.Settled;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The {@code TIMING_OBSERVATION} step of the settlement (PM-EXEC-4, PM-EXEC-6; Job Runtime § Adaptive Timeout Learning):
 * it feeds a real build timings store on a temporary directory, sets the one-shot escalation of a timed-out run which
 * the next finished run clears, stores a poisoned and a cold run in their own baselines, is registered through the
 * settlement's replacement seam, and names a store failure as a failed step. The {@code budget_derivation} stays in the
 * job record and in no report the step produces.
 * <p>
 * Contract literals that stay: the budget key of the fixtures, the durations the store blends, the escalation cap, the
 * fence marker of a corrupted store and the report prefix of an ignored run. The plan id, the job id, the instants, the
 * project id and the digests are generated.
 */
@EnableGeneratorController
@DisplayName("Timing observation step")
class TimingObservationStepTest {

    /** The budget key of the fixtures: the canonical command of one build. */
    private static final String KEY = "maven:verify";

    /** The escalation cap of the fixtures: the operator's machine configuration. */
    private static final long CAP = 1800;

    @TempDir
    Path base;

    private FileLockManager lockManager;
    private BuildTimingsStore store;
    private String project;
    private Instant startedAt;
    private ResidueProbe residueProbe;
    private ColdStartProbe coldStartProbe;

    @BeforeEach
    void createStore() {
        lockManager = new FileLockManager(_ -> {
        });
        project = RuntimeGenerators.projectIds().next();
        startedAt = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        store = new BuildTimingsStore(
                new AtomicStoreFile(base.resolve("build-timings.json"), LockKey.buildTimings(base, project)),
                lockManager);
    }

    /** @return the settled record of a build run of that fate, child wall time and budget */
    private JobRecord endedRun(Fate fate, long childWallMs, long budgetSeconds) {
        return JobRecord.builder().jobId(new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next()))
                .execution(Execution.PROCESS).scope(new Scope(Scope.Type.PROJECT, null)).budgetKey(KEY)
                .budgetSeconds(budgetSeconds).budgetDerivation(new BudgetDerivation(Kind.LEARNED, 3L))
                .argvDigest(RuntimeGenerators.sha256Digests().next()).status(Status.ENDED).fate(fate)
                .outcomeRow(Generators.integers(1, 13).next()).pid(Generators.longs(2, 4_000_000).next())
                .processStartedAt(startedAt).confinement(Confinement.UNAVAILABLE)
                .egress(JobRecord.Egress.UNENFORCED).createdAt(startedAt)
                .spawnedAt(startedAt).endedAt(startedAt.plusMillis(childWallMs)).childWallMs(childWallMs)
                .exitCode(0L).clampedValues(List.of()).build();
    }

    /** @return the settled record of a worker run whose attempts the record does not carry */
    private JobRecord workerRun() {
        var worker = new JobId(RuntimeGenerators.jobIds(JobId.Kind.LLM).next());
        var digest = RuntimeGenerators.sha256Digests().next();
        return JobRecord.builder().jobId(worker).execution(Execution.PROCESS)
                .scope(new Scope(Scope.Type.PROJECT, null)).budgetKey("llm:implementer")
                .budgetSeconds(300).budgetDerivation(new BudgetDerivation(Kind.FLOOR_DEFAULT, null))
                .worker(WorkerStateCodec.write(WorkerState.builder().role("implementer").configurationDigest(digest)
                        .roleClass(WorkerState.RoleClass.WRITER).form(WorkerState.Form.FRESH).harness("claude")
                        .harnessVersion("1.5.0").profileSource(WorkerState.ProfileSource.RELEASE)
                        .profileDigest("sha256:" + digest).model("claude-sonnet-4").generationId(worker)
                        .workdir(new WorkerState.Workdir(WorkerState.Workdir.Kind.PROJECT_CHECKOUT, null))
                        .promptDigest(digest).jobTokenSha256(digest).connectedAt(startedAt)
                        .state(WorkerState.State.EXECUTING).stateAt(startedAt).servedTasks(List.of()).idleWakeups(0L)
                        .contextTokens(WorkerState.ContextTokens.NOT_MEASURED).deliveredSkills(List.of())
                        .startFailure(false).build()))
                .egress(JobRecord.Egress.UNENFORCED).gitMetadata(JobRecord.GitMetadata.UNENFORCED)
                .status(Status.ENDED).fate(Fate.SUCCEEDED).outcomeRow(7)
                .pid(Generators.longs(2, 4_000_000).next()).processStartedAt(startedAt)
                .confinement(Confinement.UNAVAILABLE).createdAt(startedAt).spawnedAt(startedAt)
                .endedAt(startedAt.plusMillis(60_000L)).childWallMs(60_000L).clampedValues(List.of()).build();
    }

    /** @return an attempt of a warm worker that ended at that instant in that way */
    private static Attempt attempt(AttemptEnd end, Instant offeredAt, Instant endedAt) {
        var worker = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
        return Attempt.builder().attempt(1).generationId(worker).jobId(worker)
                .configurationDigest(RuntimeGenerators.sha256Digests().next()).offeredAt(offeredAt)
                .endedAt(endedAt).end(end).counts(end.counts()).build();
    }

    /** @return the settled record of an in-process operation of that fate */
    private JobRecord inProcessRun(Fate fate) {
        return JobRecord.builder().jobId(new JobId(RuntimeGenerators.jobIds(JobId.Kind.CI).next()))
                .execution(Execution.IN_PROCESS).scope(new Scope(Scope.Type.PROJECT, null)).budgetKey(KEY)
                .budgetSeconds(300).budgetDerivation(new BudgetDerivation(Kind.FLOOR_DEFAULT, null))
                .status(Status.ENDED).fate(fate).outcomeRow(7).confinement(Confinement.NOT_APPLICABLE)
                .createdAt(startedAt).endedAt(startedAt.plusMillis(60_000L)).clampedValues(List.of()).build();
    }

    /** Answers the two seams for one run: a measured count and a cold start, both as the test states them. */
    private void seamsAnswer(JobRecord job, OptionalInt ignoredFiles, Optional<Instant> coldStart) {
        residueProbe = createNiceMock(ResidueProbe.class);
        coldStartProbe = createNiceMock(ColdStartProbe.class);
        expect(residueProbe.ignoredFiles(job)).andStubReturn(ignoredFiles);
        expect(coldStartProbe.coldStartSince(eq(job), anyObject())).andStubReturn(coldStart);
        replay(residueProbe, coldStartProbe);
    }

    /** Answers each seam exactly once for one run: a seam left unasked, or asked a second time, fails the verify. */
    private void seamsAnswerOnce(JobRecord job, OptionalInt ignoredFiles, Optional<Instant> coldStart) {
        residueProbe = createMock(ResidueProbe.class);
        coldStartProbe = createMock(ColdStartProbe.class);
        expect(residueProbe.ignoredFiles(job)).andReturn(ignoredFiles).once();
        expect(coldStartProbe.coldStartSince(eq(job), anyObject())).andReturn(coldStart).once();
        replay(residueProbe, coldStartProbe);
    }

    /** Answers the two seams for a run and expects no answer at all: the step must not ask them. */
    private void seamsUnasked() {
        residueProbe = createMock(ResidueProbe.class);
        coldStartProbe = createMock(ColdStartProbe.class);
        replay(residueProbe, coldStartProbe);
    }

    private TimingObservationStep step() {
        return TimingObservationStep.of(store, residueProbe, coldStartProbe, CAP);
    }

    private KeyTimings timings() {
        return store.timings(KEY).orElseThrow();
    }

    @Nested
    @DisplayName("a finished run")
    class FinishedRun {

        @Test
        @DisplayName("observes the run's duration into the clean baseline of its key")
        void observesIntoTheCleanBaseline() {
            var run = endedRun(Fate.SUCCEEDED, 60_000L, 300);
            seamsAnswerOnce(run, OptionalInt.of(0), Optional.empty());

            var outcome = step().run(new Settled(run, null));

            assertAll(
                    () -> assertEquals(new Outcome.Done("observed clean PT1M of " + KEY), outcome,
                            "the step reports the observation"),
                    () -> assertEquals(new Baseline(60L, 1), timings().clean(), "the clean baseline took the run"),
                    () -> assertEquals(startedAt.plusMillis(60_000L), timings().lastObservedAt(),
                            "the observation instant is the run's end"),
                    () -> assertDoesNotThrow(() -> verify(residueProbe, coldStartProbe),
                            "both seams were asked once"));
        }

        @Test
        @DisplayName("leaves the store alone for a killed run")
        void ignoresAKilledRun() {
            var run = endedRun(Fate.KILLED, 60_000L, 300);
            seamsUnasked();

            var outcome = step().run(new Settled(run, null));

            assertAll(
                    () -> assertEquals(new Outcome.Done("no timing observation: a killed run never feeds a baseline"),
                            outcome, "the step reports the ignored run"),
                    () -> assertTrue(store.timings(KEY).isEmpty(), "the killed run wrote no timing"),
                    () -> assertDoesNotThrow(() -> verify(residueProbe, coldStartProbe),
                            "the seams were never asked"));
        }

        @Test
        @DisplayName("stores a poisoned run in its own baseline and never blends it while clean exists")
        void storesAPoisonedRunApart() {
            var poisoned = endedRun(Fate.SUCCEEDED, 60_000L, 300);
            seamsAnswer(poisoned, OptionalInt.of(ResidueClassifier.RESIDUE_FILE_THRESHOLD + 1), Optional.empty());
            step().run(new Settled(poisoned, null));
            var clean = endedRun(Fate.SUCCEEDED, 100_000L, 300);
            seamsAnswer(clean, OptionalInt.of(0), Optional.empty());

            step().run(new Settled(clean, null));

            assertAll(
                    () -> assertEquals(new Baseline(100L, 1), timings().clean(), "the clean baseline took the run"),
                    () -> assertEquals(new Baseline(60L, 1), timings().poisoned(), "the poisoned run stays apart"),
                    () -> assertEquals(100L, timings().learned().seconds(),
                            "the clean baseline is what is learned"));
        }

        @Test
        @DisplayName("stores a cold run in its own baseline and never blends it while clean exists")
        void storesAColdRunApart() {
            var observed = endedRun(Fate.SUCCEEDED, 60_000L, 300);
            seamsAnswer(observed, OptionalInt.of(0), Optional.empty());
            step().run(new Settled(observed, null));
            var cold = endedRun(Fate.SUCCEEDED, 100_000L, 300);
            seamsAnswer(cold, OptionalInt.of(0), Optional.of(startedAt));

            step().run(new Settled(cold, null));

            assertAll(
                    () -> assertEquals(new Baseline(100L, 1), timings().cold(), "the cold baseline took the run"),
                    () -> assertEquals(new Baseline(60L, 1), timings().clean(),
                            "the clean baseline stays the one it had"),
                    () -> assertEquals(60L, timings().learned().seconds(),
                            "the clean baseline wins over the cold one"));
        }

        @Test
        @DisplayName("keeps the budget derivation in the job record and out of its report")
        void keepsTheDerivationOutOfTheReport() {
            var run = endedRun(Fate.SUCCEEDED, 60_000L, 300);
            seamsAnswer(run, OptionalInt.of(0), Optional.empty());

            var outcome = step().run(new Settled(run, null));

            var report = ((Outcome.Done) outcome).report();
            assertAll(
                    () -> assertEquals(Kind.LEARNED, run.budgetDerivation().kind(),
                            "the job record carries the derivation"),
                    () -> assertFalse(report.contains("learned"), "the report names no derivation"),
                    () -> assertFalse(report.contains("budget_derivation"),
                            "the report names no derivation key"));
        }
    }

    @Nested
    @DisplayName("a timed-out run")
    class TimedOutRun {

        @Test
        @DisplayName("sets the escalation the next finished run clears, and leaves the baseline unchanged")
        void escalatesAndIsCleared() {
            var observed = endedRun(Fate.SUCCEEDED, 60_000L, 300);
            seamsAnswer(observed, OptionalInt.of(0), Optional.empty());
            step().run(new Settled(observed, null));

            var timedOut = endedRun(Fate.TIMED_OUT, 60_000L, 60);
            seamsUnasked();
            var escalated = step().run(new Settled(timedOut, null));

            assertAll(
                    () -> assertEquals(new Outcome.Done("escalated " + KEY + " to 120 seconds"), escalated,
                            "the escalation doubles the timed-out budget"),
                    () -> assertEquals(120L, timings().escalationSeconds(), "the escalation is owed once"),
                    () -> assertEquals(new Baseline(60L, 1), timings().clean(),
                            "the timed-out run never fed the baseline"),
                    () -> assertDoesNotThrow(() -> verify(residueProbe, coldStartProbe),
                            "the timed-out run asked no seam"));

            var next = endedRun(Fate.SUCCEEDED, 90_000L, 120);
            seamsAnswer(next, OptionalInt.of(0), Optional.empty());
            step().run(new Settled(next, null));

            assertAll(
                    () -> assertNull(timings().escalationSeconds(), "the next finished run clears it"),
                    () -> assertEquals(new Baseline(84L, 2), timings().clean(), "the next run feeds the blend"));
        }
    }

    @Nested
    @DisplayName("the step's failures and registration")
    class FailuresAndRegistration {

        @Test
        @DisplayName("names an unreadable store as a failed step")
        void namesAStoreFailure() throws Exception {
            var run = endedRun(Fate.SUCCEEDED, 60_000L, 300);
            seamsAnswer(run, OptionalInt.of(0), Optional.empty());
            Files.writeString(store.store(), "{");

            var outcome = step().run(new Settled(run, null));

            assertAll(
                    () -> assertInstanceOf(Outcome.Failed.class, outcome, "the store failure is a failed step"),
                    () -> assertTrue(((Outcome.Failed) outcome).reason().startsWith("the timing observation of "
                            + KEY), "the failure names the key"));
        }

        @Test
        @DisplayName("runs in its place through the replacement seam of the settlement")
        void registersThroughTheReplacementSeam() {
            var run = endedRun(Fate.SUCCEEDED, 60_000L, 300);
            seamsAnswer(run, OptionalInt.of(0), Optional.empty());
            var records = JobRecordStore.ofProject(base, project);

            var report = JobSettlement.of(records, lockManager, Map.of(Name.TIMING_OBSERVATION, step()))
                    .settle(new Settled(run, null));

            assertAll(
                    () -> assertTrue(report.stoppedAt().isEmpty(), "the settlement runs every step"),
                    () -> assertEquals(new Outcome.Done("observed clean PT1M of " + KEY),
                            report.steps().stream().filter(step -> step.name() == Name.TIMING_OBSERVATION).findFirst()
                                    .orElseThrow().outcome(),
                            "the registered step observed the run"),
                    () -> assertEquals(new Baseline(60L, 1), timings().clean(), "the store took the run"));
        }
    }

    @Nested
    @DisplayName("the facts a record carries")
    class RecordFacts {

        @Test
        @DisplayName("ignores a worker whose run has no attempts in its record")
        void ignoresAWorkerWithoutItsAttempts() {
            var run = workerRun();
            seamsUnasked();

            var outcome = step().run(new Settled(run, null));

            assertAll(
                    () -> assertEquals(new Outcome.Done("no timing observation: the run measured no duration"),
                            outcome, "a worker is never fed its whole wall time"),
                    () -> assertTrue(store.timings("llm:implementer").isEmpty(),
                            "no timing was written for the worker"));
        }

        @Test
        @DisplayName("feeds every attempt of a warm worker through the facts function")
        void feedsEveryAttemptOfAWarmWorker() {
            var run = workerRun();
            seamsAnswer(run, OptionalInt.of(0), Optional.empty());
            var warm = new TimingObservationStep(store, residueProbe, coldStartProbe, CAP,
                    job -> TimingFeedFacts.ofWarmAttempts(List.of(
                            attempt(AttemptEnd.CLOSED, startedAt.plusSeconds(35), startedAt.plusSeconds(50)),
                            attempt(AttemptEnd.CLOSED, startedAt.plusSeconds(10), startedAt.plusSeconds(20)))));

            var outcome = warm.run(new Settled(run, null));

            assertAll(
                    () -> assertEquals(new Outcome.Done(
                                    "observed clean 2 attempts (PT15S, PT10S) of llm:implementer"),
                            outcome, "the step reports both measured durations"),
                    () -> assertEquals(14L, store.timings("llm:implementer").orElseThrow().clean()
                                    .learnedSeconds(),
                            "the store blended both attempts in their order"),
                    () -> assertEquals(2, store.timings("llm:implementer").orElseThrow().clean()
                            .observations(), "both attempts are observations"));
        }

        @Test
        @DisplayName("keeps the escalation when a job ended without a process")
        void keepsTheEscalationOfAJobThatNeverStarted() {
            store.escalate(KEY, 60, CAP);
            var neverStarted = endedRun(Fate.FAILED, 60_000L, 300).toBuilder().spawnedAt(null).processStartedAt(null)
                    .pid(null).childWallMs(null).exitCode(null).build();
            seamsUnasked();

            step().run(new Settled(neverStarted, null));

            assertAll(
                    () -> assertEquals(120L, timings().escalationSeconds(), "the next run still gets the escalation"),
                    () -> assertEquals(Baseline.empty(), timings().clean(), "nothing was measured"));
        }

        @Test
        @DisplayName("clears the escalation when a finished run feeds nothing")
        void clearsTheEscalationOfAnIgnoredFinishedRun() {
            store.escalate(KEY, 60, CAP);
            var deferred = inProcessRun(Fate.SUCCEEDED);
            seamsAnswer(deferred, OptionalInt.of(0), Optional.empty());
            var deferredStep = new TimingObservationStep(store, residueProbe, coldStartProbe, CAP,
                    job -> TimingFeedFacts.ofInProcess(Duration.ofSeconds(60), Duration.ofSeconds(60)));

            var outcome = deferredStep.run(new Settled(deferred, null));

            assertAll(
                    () -> assertEquals(new Outcome.Done("no timing observation: the deferral covers the whole run"
                                    + "; the escalation is cleared"),
                            outcome, "the ignored finished run reports the clear"),
                    () -> assertNull(timings().escalationSeconds(), "the escalation is cleared"),
                    () -> assertEquals(Baseline.empty(), timings().clean(),
                            "the ignored run fed no baseline"));
        }

        @Test
        @DisplayName("reads the spawn-to-exit interval as the run's duration")
        void readsTheSpawnToExitInterval() {
            // the child wall time is 55 s, the interval from the spawn to the end 60 s
            var run = endedRun(Fate.SUCCEEDED, 55_000L, 300).toBuilder()
                    .endedAt(startedAt.plusSeconds(60)).build();

            var facts = TimingObservationStep.factsOf(run);

            assertEquals(Optional.of(Duration.ofMillis(60_000L)), Optional.ofNullable(facts.elapsed()),
                    "the interval from spawn to end is the duration");
        }

        @Test
        @DisplayName("reads the child wall time as the run's duration")
        void readsTheChildWallTime() {
            var run = endedRun(Fate.SUCCEEDED, 60_000L, 300);

            var facts = TimingObservationStep.factsOf(run);

            assertEquals(Optional.of(Duration.ofSeconds(60)), Optional.ofNullable(facts.elapsed()),
                    "the child wall time is the duration");
        }

        @Test
        @DisplayName("reports no duration for a run without a child wall time")
        void reportsNoDurationWithoutChildWall() {
            var run = JobRecord.builder().jobId(new JobId(RuntimeGenerators.jobIds(JobId.Kind.CI).next()))
                    .execution(Execution.IN_PROCESS).scope(new Scope(Scope.Type.PROJECT, null)).budgetKey("ci:checks")
                    .budgetSeconds(300).budgetDerivation(new BudgetDerivation(Kind.FLOOR_DEFAULT, null))
                    .status(Status.ENDED).fate(Fate.SUCCEEDED).outcomeRow(7).confinement(Confinement.NOT_APPLICABLE)
                    .createdAt(startedAt).endedAt(startedAt.plusSeconds(60)).clampedValues(List.of()).build();

            assertNull(TimingObservationStep.factsOf(run).elapsed(), "an in-process run measures its own time");
        }
    }
}
