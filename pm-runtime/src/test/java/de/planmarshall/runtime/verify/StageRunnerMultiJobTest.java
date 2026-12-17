/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.words;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.core.profile.stage.StageStatus;
import de.planmarshall.runtime.job.ProbeCandidate.Kind;

/**
 * The stage model with more than one job per stage (PM-CLIENT-5, Harness Profiles § Profile Verification; ADR
 * runtime-worker/036): a stage of three jobs whose second does not settle is recorded {@code not_run} with that job
 * named, a stage with two jobs starts them both before it awaits either, the stage's evaluator reads every observation,
 * and the stage's preparation is closed on every exit — the matched control being the one-job stage, whose tests pass
 * without edit.
 * <p>
 * Contract literals that stay: the stage names, the job's probe kind and consent, the statuses and the job name the run
 * records. The job's output is generated.
 */
@EnableGeneratorController
@DisplayName("The stage runner with several jobs")
class StageRunnerMultiJobTest {

    private static final String STAGE = VerificationStages.IDENTITY;

    @TempDir
    private Path workspaceParent;

    @Nested
    @DisplayName("a stage of several jobs")
    class SeveralJobs {

        @Test
        @DisplayName("whose second job does not settle is not_run with that job named")
        void unsettledSecondJobLeavesTheStageNotRun() {
            var started = new AtomicInteger();
            var queue = new ArrayList<StageJob>(List.of(settledJob(), unsettledJob(), settledJob()));
            var workers = workers(task -> {
                started.incrementAndGet();
                return queue.removeFirst();
            });

            var run = StageRunner.run(request(group(List.of(task(), task(), task()), 1), workers, evaluators()));

            assertAll(
                    () -> assertEquals(StageStatus.NOT_RUN, run.statusOf(STAGE), "The stage of the unsettled job is not run"),
                    () -> assertTrue(run.notRunReasonOf(STAGE).orElseThrow().contains("job 2"),
                            "The not-run reason names the unsettled job"),
                    () -> assertTrue(run.evaluationOf(STAGE).isEmpty(), "An unsettled stage is not evaluated"),
                    () -> assertEquals(2, started.get(), "No job after the unsettled one is started"),
                    () -> assertTrue(run.retained().isPresent(), "The unsettled worker keeps the workspace"),
                    () -> assertEquals(2, entries(), "The kept workspace and its outside path remain"));
            EasyMock.verify(workers);
        }

        @Test
        @DisplayName("hands its evaluator one observation per job, in the order it declared them")
        void everyJobIsEvaluatedTogether() {
            var outputs = List.of(words().next(), words().next(), words().next());
            var queue = new ArrayList<StageJob>();
            for (var output : outputs) {
                queue.add(job(StageJobOutcome.SUCCEEDED, output));
            }
            var workers = workers(task -> queue.removeFirst());
            var seen = new ArrayList<String>();
            StageEvaluator evaluator = EasyMock.createMock(StageEvaluator.class);
            EasyMock.expect(evaluator.evaluateAll(EasyMock.anyObject())).andAnswer(() -> {
                List<?> observations = (List<?>) EasyMock.getCurrentArguments()[0];
                observations.forEach(observation -> seen.add(((StageObservation) observation).output()));
                return evaluation(STAGE, VerificationStages.PASSED);
            });
            EasyMock.replay(evaluator);

            var run = StageRunner.run(request(group(List.of(task(), task(), task()), 1), workers,
                    Map.of(STAGE, evaluator)));

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, run.statusOf(STAGE), "The several-job stage passes"),
                    () -> assertEquals(outputs, seen, "The evaluator reads every job in the declared order"),
                    () -> assertEquals(3, run.observationsOf(STAGE).size(), "The run keeps one observation per job"));
            EasyMock.verify(workers);
        }

        @Test
        @DisplayName("a throwing close on one unsettled job still closes the next and rethrows the first")
        void throwingCloseClosesRemainingJobs() {
            var cancelled = new AtomicBoolean();
            var firstFailure = new IllegalStateException(words().next());
            StageJob first = EasyMock.createNiceMock(StageJob.class);
            EasyMock.expect(first.await(EasyMock.anyObject(StageCancellation.class))).andAnswer(() -> {
                cancelled.set(true);
                return StageJobOutcome.CANCELLED;
            });
            EasyMock.expect(first.cancel()).andThrow(firstFailure);
            EasyMock.replay(first);
            StageJob second = EasyMock.createNiceMock(StageJob.class);
            EasyMock.expect(second.cancel()).andReturn(true);
            EasyMock.replay(second);
            var queue = new ArrayList<StageJob>(List.of(first, second));
            var workers = workers(task -> queue.removeFirst());
            var request = StageRunRequest.builder()
                    .stages(List.of(STAGE))
                    .consent(StageConsent.all())
                    .workers(workers)
                    .tasks(Map.of())
                    .jobGroups(Map.of(STAGE, group(List.of(task(), task()), 2)))
                    .evaluators(evaluators())
                    .workspaceParent(workspaceParent)
                    .cancellation(cancelled::get)
                    .build();

            var thrown = assertThrows(IllegalStateException.class, () -> StageRunner.run(request),
                    "The first close failure reaches the caller");

            assertAll(
                    () -> assertEquals(firstFailure.getMessage(), thrown.getMessage(),
                            "The first cancelled job's failure is rethrown"),
                    () -> EasyMock.verify(first),
                    () -> EasyMock.verify(second));
        }

        @Test
        @DisplayName("starts two jobs at once for a stage that measures two workers beside each other")
        void twoJobsStartAtOnce() {
            var started = new AtomicInteger();
            var startedAtTheFirstAwait = new AtomicInteger();
            var awaited = new AtomicBoolean();
            StageJob first = EasyMock.createNiceMock(StageJob.class);
            EasyMock.expect(first.await(EasyMock.anyObject(StageCancellation.class))).andAnswer(() -> {
                startedAtTheFirstAwait.set(started.get());
                awaited.set(true);
                return StageJobOutcome.SUCCEEDED;
            });
            EasyMock.expect(first.output()).andReturn(words().next());
            EasyMock.expect(first.endObserved()).andReturn(true).anyTimes();
            EasyMock.expect(first.cancel()).andReturn(true).anyTimes();
            EasyMock.replay(first);
            var queue = new ArrayList<StageJob>(List.of(first, job(StageJobOutcome.SUCCEEDED, words().next())));
            var workers = workers(task -> {
                started.incrementAndGet();
                return queue.removeFirst();
            });

            StageRunner.run(request(group(List.of(task(), task()), 2), workers, severalJobEvaluators()));

            assertAll(
                    () -> assertTrue(awaited.get(), "The first job was awaited"),
                    () -> assertEquals(2, startedAtTheFirstAwait.get(),
                            "The second job started before the first was awaited"));
            EasyMock.verify(first);
        }
    }

    @Nested
    @DisplayName("a stage with one job")
    class OneJob {

        @Test
        @DisplayName("behaves as before: one observation, one evaluation")
        void singleJobIsUnchanged() {
            var output = words().next();
            var workers = workers(task -> job(StageJobOutcome.SUCCEEDED, output));

            var run = StageRunner.run(request(single(task()), workers, evaluators()));

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, run.statusOf(STAGE), "The one-job stage passes"),
                    () -> assertEquals(List.of(output), run.observationsOf(STAGE).stream()
                            .map(StageObservation::output).toList(), "The stage keeps its one observation"),
                    () -> assertEquals(output, run.observationOf(STAGE).orElseThrow().output(),
                            "The one-job accessor reads the observation"));
        }
    }

    @Nested
    @DisplayName("the stage's preparation")
    class Preparation {

        @Test
        @DisplayName("is closed when the stage's job throws")
        void closedWhenTheJobThrows() throws Exception {
            var closed = new AtomicBoolean();
            StageResource resource = EasyMock.createNiceMock(StageResource.class);
            // The runner closes the resource with the run's retention decision; the mock records that call.
            resource.close(false);
            EasyMock.expectLastCall().andAnswer(() -> {
                closed.set(true);
                return null;
            });
            EasyMock.replay(resource);
            StagePreparation preparation = EasyMock.createMock(StagePreparation.class);
            try {
                EasyMock.expect(preparation.prepare(EasyMock.anyObject())).andReturn(resource);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            EasyMock.replay(preparation);
            StageJob job = EasyMock.createNiceMock(StageJob.class);
            EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class)))
                    .andThrow(new IllegalStateException("the wait failed"));
            EasyMock.expect(job.cancel()).andReturn(true);
            EasyMock.replay(job);

            var request = request(new StageJobGroup(List.of(task()), 1, preparation), workers(task -> job),
                    evaluators());

            assertAll(
                    () -> assertThrows(IllegalStateException.class, () -> StageRunner.run(request),
                            "The job's failure reaches the caller"),
                    () -> assertTrue(closed.get(), "The preparation is closed when the stage throws"));
            EasyMock.verify(job);
        }

        @Test
        @DisplayName("that is refused leaves its stage not_run with the refusal named")
        void refusedPreparationLeavesTheStageNotRun() {
            StagePreparation refused = EasyMock.createMock(StagePreparation.class);
            try {
                EasyMock.expect(refused.prepare(EasyMock.anyObject()))
                        .andThrow(new IllegalStateException("a decoy would overwrite a file"));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            EasyMock.replay(refused);
            StageWorkers workers = EasyMock.createMock(StageWorkers.class);
            EasyMock.replay(workers);

            var run = StageRunner.run(request(new StageJobGroup(List.of(task()), 1, refused), workers,
                    evaluators()));

            assertAll(
                    () -> assertEquals(StageStatus.NOT_RUN, run.statusOf(STAGE), "A refused preparation runs nothing"),
                    () -> assertTrue(run.notRunReasonOf(STAGE).orElseThrow()
                                    .contains("a decoy would overwrite a file"),
                            "The not-run reason names the refusal"),
                    () -> assertTrue(run.evaluations().isEmpty(), "A refused preparation evaluates nothing"));
            EasyMock.verify(workers);
        }
    }

    @Nested
    @DisplayName("the job group")
    class Group {

        @Test
        @DisplayName("is bounded by its count and its parallelism")
        // S5778 presumes a checked exception; the refusals here are unchecked IllegalArgumentException.
        @SuppressWarnings("java:S5778")
        void boundsAreRefused() {
            var one = List.of(task());
            var tooMany = new ArrayList<StageTask>();
            for (var index = 0; index <= StageJobGroup.MAX_JOBS; index++) {
                tooMany.add(task());
            }

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new StageJobGroup(tooMany, 1, null),
                            "A group above the job bound is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new StageJobGroup(one, 0, null),
                            "A group below one job at once is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new StageJobGroup(one, StageJobGroup.MAX_PARALLELISM + 1, null),
                            "A group above two jobs at once is refused"),
                    () -> assertTrue(new StageJobGroup(List.of(), 1, null, false, null).runsNothing(),
                            "A stage that declares no job runs nothing"),
                    () -> assertFalse(StageJobGroup.single(task()).several(),
                            "The single-job group declares one job"));

            assertThrows(IllegalArgumentException.class, () -> new StageJobGroup(List.of(), 1, null),
                    "A convenience group without a job is refused");
            assertThrows(IllegalArgumentException.class,
                    () -> StageJobGroup.builder().jobs(one).parallelism(2)
                            .taskSource((index, previous, cancellation) -> one.getFirst()).build(),
                    "A group with a derived job runs one job at a time");
            var renamed = StageJobGroup.builder().jobs(one).parallelism(1)
                    .taskSource((index, previous, cancellation) -> new StageTask(VerificationStages.LAUNCH,
                            one.getFirst().consent(), one.getFirst().probeKind(), one.getFirst().argv(),
                            one.getFirst().workingDirectory(), one.getFirst().input()))
                    .build();
            assertThrows(IllegalArgumentException.class, () -> renamed.taskAt(0, List.of(), StageCancellation.none()),
                    "A derived task of another stage is refused");
        }

        @Test
        @DisplayName("is named once: a stage is either a task or a group")
        void aStageIsNamedOnce() {
            var builder = StageRunRequest.builder()
                    .stages(List.of(STAGE))
                    .consent(StageConsent.all())
                    .workers(EasyMock.createNiceMock(StageWorkers.class))
                    .tasks(Map.of(STAGE, task()))
                    .jobGroups(Map.of(STAGE, single(task())))
                    .evaluators(evaluators())
                    .workspaceParent(workspaceParent)
                    .cancellation(StageCancellation.none());

            assertThrows(IllegalArgumentException.class, builder::build,
                    "A stage named as a task and as a group is refused");
        }
    }

    private StageRunRequest request(StageJobGroup group, StageWorkers workers,
            Map<String, StageEvaluator> evaluators) {
        return StageRunRequest.builder()
                .stages(List.of(STAGE))
                .consent(StageConsent.all())
                .workers(workers)
                .tasks(Map.of())
                .jobGroups(Map.of(STAGE, group))
                .evaluators(evaluators)
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build();
    }

    private static StageJobGroup group(List<StageTask> jobs, int parallelism) {
        return new StageJobGroup(jobs, parallelism, null);
    }

    private static StageJobGroup single(StageTask task) {
        return StageJobGroup.single(task);
    }

    private StageTask task() {
        return new StageTask(STAGE, ConsentKind.SCAN_HARNESSES, Kind.VERSION, List.of("probe"), workspaceParent, null);
    }

    private static Map<String, StageEvaluator> evaluators() {
        return Map.of(STAGE, observation -> evaluation(observation.stage(), VerificationStages.PASSED));
    }

    private static Map<String, StageEvaluator> severalJobEvaluators() {
        StageEvaluator evaluator = EasyMock.createMock(StageEvaluator.class);
        EasyMock.expect(evaluator.evaluateAll(EasyMock.anyObject())).andAnswer(
                () -> evaluation(STAGE, VerificationStages.PASSED)).anyTimes();
        EasyMock.replay(evaluator);
        return Map.of(STAGE, evaluator);
    }

    private static StageEvaluation evaluation(String stage, String status) {
        StageEvaluation evaluation = EasyMock.createMock(StageEvaluation.class);
        EasyMock.expect(evaluation.stage()).andReturn(stage).anyTimes();
        EasyMock.expect(evaluation.status()).andReturn(StageStatus.fromWireName(status).orElseThrow()).anyTimes();
        EasyMock.replay(evaluation);
        return evaluation;
    }

    private long entries() throws IOException {
        try (var paths = Files.list(workspaceParent)) {
            return paths.count();
        }
    }

    @FunctionalInterface
    private interface Answer {

        StageJob jobFor(StageTask task) throws IOException;
    }

    private static StageWorkers workers(Answer answer) {
        StageWorkers workers = EasyMock.createMock(StageWorkers.class);
        try {
            EasyMock.expect(workers.start(EasyMock.anyObject(StageTask.class))).andAnswer(() -> {
                var task = (StageTask) EasyMock.getCurrentArguments()[0];
                return answer.jobFor(task);
            }).anyTimes();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        EasyMock.replay(workers);
        return workers;
    }

    private static StageJob settledJob() {
        return job(StageJobOutcome.SUCCEEDED, words().next());
    }

    /** A job whose end is not observed: its cancel confirms nothing, so the workspace is kept. */
    private static StageJob unsettledJob() {
        StageJob job = EasyMock.createNiceMock(StageJob.class);
        EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class))).andReturn(StageJobOutcome.CANCELLED);
        EasyMock.expect(job.endObserved()).andReturn(false).anyTimes();
        EasyMock.expect(job.cancel()).andReturn(false);
        EasyMock.replay(job);
        return job;
    }

    private static StageJob job(StageJobOutcome outcome, String output) {
        StageJob job = EasyMock.createNiceMock(StageJob.class);
        EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class))).andReturn(outcome);
        EasyMock.expect(job.output()).andReturn(output);
        EasyMock.expect(job.endObserved()).andReturn(true).anyTimes();
        EasyMock.expect(job.cancel()).andReturn(true).anyTimes();
        EasyMock.replay(job);
        return job;
    }
}
