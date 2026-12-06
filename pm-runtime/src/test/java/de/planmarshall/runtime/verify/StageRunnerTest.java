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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.core.profile.stage.StageStatus;
import de.planmarshall.runtime.job.ProbeCandidate;

/**
 * The stage runner against a scripted fixture harness (PM-CLIENT-5, Harness Profiles § Profile Verification): the order of
 * the stages, a failed prerequisite that leaves its dependants {@code not_run}, a cancel that leaves no probe workspace,
 * a refused consent that starts nothing and a probe that is never retried.
 * <p>
 * Contract literals that stay: the stage names of the table, the probe kind of the fixture task, the statuses, which are
 * the record's closed vocabulary, and the invalid stage name the task refuses. The job's output is generated.
 */
@EnableGeneratorController
@DisplayName("The stage runner")
class StageRunnerTest {

    /** The table's order with {@code detection}'s prerequisite ahead of it: the order a run executes. */
    private static final List<String> EXECUTION_ORDER = List.of(VerificationStages.IDENTITY,
            VerificationStages.LAUNCH, VerificationStages.DETECTION, VerificationStages.EVENTS,
            VerificationStages.USAGE, VerificationStages.SETTINGS, VerificationStages.EGRESS,
            VerificationStages.ISOLATION, VerificationStages.CLASSES, VerificationStages.LIMITS,
            VerificationStages.PATHS, VerificationStages.RESUMABILITY, VerificationStages.FAULTS);

    @TempDir
    private Path workspaceParent;

    @Test
    @DisplayName("runs every stage in the order of the stage table")
    void runsInOrder() throws Exception {
        var started = new ArrayList<String>();
        var output = words().next();
        var workers = workers(task -> {
            started.add(task.stage());
            return job(StageJobOutcome.SUCCEEDED, output);
        });

        var run = StageRunner.run(request(VerificationStages.ORDERED_STAGES, StageConsent.all(), workers));

        assertAll(
                () -> assertEquals(EXECUTION_ORDER, started, "The stages run with their prerequisites first"),
                () -> assertTrue(run.passed(), "Every stage of the run passed"),
                () -> assertEquals(EXECUTION_ORDER, run.ranStages(),
                        "The run records every stage of the table"));
        EasyMock.verify(workers);
    }

    @Test
    @DisplayName("a failed prerequisite leaves its dependants not run")
    void failedPrerequisiteLeavesDependantsNotRun() throws Exception {
        var started = new ArrayList<String>();
        var workers = workers(task -> {
            started.add(task.stage());
            return job(StageJobOutcome.SUCCEEDED, words().next());
        });
        var evaluators = evaluators(VerificationStages.ORDERED_STAGES, VerificationStages.PASSED);
        evaluators.put(VerificationStages.IDENTITY,
                observation -> evaluation(observation.stage(), VerificationStages.FAILED));

        var run = StageRunner.run(request(VerificationStages.ORDERED_STAGES, StageConsent.all(), workers, evaluators));

        assertAll(
                () -> assertEquals(List.of(VerificationStages.IDENTITY), started,
                        "Only the failed prerequisite starts its job"),
                () -> assertEquals(StageStatus.NOT_RUN, run.statusOf(VerificationStages.LAUNCH),
                        "The dependant of a failed stage is not run"),
                () -> assertFalse(run.passed(), "A run with a failed stage does not pass"));
        EasyMock.verify(workers);
    }

    @Test
    @DisplayName("a stage whose prerequisite is left out of the run is not run")
    void prerequisiteOutsideTheRunIsNotRun() {
        StageWorkers workers = EasyMock.createMock(StageWorkers.class);
        EasyMock.replay(workers);

        var run = StageRunner.run(request(List.of(VerificationStages.DETECTION), StageConsent.all(), workers));

        assertAll(
                () -> assertEquals(StageStatus.NOT_RUN, run.statusOf(VerificationStages.DETECTION),
                        "A stage without its prerequisite is not run"),
                () -> assertTrue(run.evaluations().isEmpty(), "No stage of the run was evaluated"));
        EasyMock.verify(workers);
    }

    @Test
    @DisplayName("a cancelled run cancels the job that is running")
    void cancelledRunCancelsTheRunningJob() throws Exception {
        var cancelled = new AtomicBoolean();
        StageJob job = EasyMock.createMock(StageJob.class);
        EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class))).andAnswer(() -> {
            cancelled.set(true);
            return StageJobOutcome.CANCELLED;
        });
        EasyMock.expect(job.cancel()).andReturn(true);
        EasyMock.replay(job);
        var workers = workers(task -> job);
        var request = StageRunRequest.builder()
                .stages(List.of(VerificationStages.IDENTITY))
                .consent(StageConsent.all())
                .workers(workers)
                .tasks(tasks(List.of(VerificationStages.IDENTITY)))
                .evaluators(evaluators(List.of(VerificationStages.IDENTITY), VerificationStages.PASSED))
                .workspaceParent(workspaceParent)
                .cancellation(cancelled::get)
                .build();

        var run = StageRunner.run(request);

        assertAll(
                () -> assertEquals(StageStatus.NOT_RUN, run.statusOf(VerificationStages.IDENTITY),
                        "The cancelled stage is recorded not run"),
                () -> assertTrue(run.evaluations().isEmpty(), "The cancelled stage is not evaluated"));
        EasyMock.verify(job);
    }

    @Test
    @DisplayName("a cancelled run leaves no probe workspace behind")
    void cancelledRunLeavesNoWorkspace() throws Exception {
        var cancelled = new AtomicBoolean();
        var started = new ArrayList<String>();
        var workers = workers(task -> {
            started.add(task.stage());
            cancelled.set(true);
            return job(StageJobOutcome.SUCCEEDED, words().next());
        });
        var request = StageRunRequest.builder()
                .stages(VerificationStages.ORDERED_STAGES)
                .consent(StageConsent.all())
                .workers(workers)
                .tasks(tasks(VerificationStages.ORDERED_STAGES))
                .evaluators(evaluators(VerificationStages.ORDERED_STAGES, VerificationStages.PASSED))
                .workspaceParent(workspaceParent)
                .cancellation(cancelled::get)
                .build();

        var run = StageRunner.run(request);

        try (var entries = Files.list(workspaceParent)) {
            assertAll(
                    () -> assertEquals(List.of(VerificationStages.IDENTITY), started,
                            "A cancelled run starts no further stage"),
                    () -> assertEquals(StageStatus.NOT_RUN, run.statusOf(VerificationStages.LAUNCH),
                            "A cancelled run records the rest not run"),
                    () -> assertEquals(0, entries.count(), "A cancelled run removes its probe workspace"));
        }
        EasyMock.verify(workers);
    }

    @Test
    @DisplayName("a refused consent starts no stage job")
    void refusedConsentStartsNothing() throws Exception {
        StageWorkers workers = EasyMock.createMock(StageWorkers.class);
        EasyMock.replay(workers);

        var run = StageRunner.run(request(VerificationStages.ORDERED_STAGES, StageConsent.nothing(), workers));
        assertAll(
                () -> assertTrue(run.evaluations().isEmpty(), "A refused consent evaluates no stage"),
                () -> assertEquals(StageStatus.NOT_RUN, run.statusOf(VerificationStages.IDENTITY),
                        "A refused consent records the stage not run"));
        EasyMock.verify(workers);
    }

    @Test
    @DisplayName("a timed-out probe is not started a second time")
    void timedOutProbeIsNotRetried() throws Exception {
        var started = new ArrayList<String>();
        var workers = workers(task -> {
            started.add(task.stage());
            return job(StageJobOutcome.TIMED_OUT, words().next());
        });
        var evaluators = evaluators(VerificationStages.ORDERED_STAGES, VerificationStages.PASSED);
        evaluators.put(VerificationStages.IDENTITY, observation -> evaluation(observation.stage(),
                observation.outcome() == StageJobOutcome.TIMED_OUT ? VerificationStages.FAILED
                        : VerificationStages.PASSED));

        var run = StageRunner.run(request(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH),
                StageConsent.all(), workers, evaluators));

        assertAll(
                () -> assertEquals(List.of(VerificationStages.IDENTITY), started,
                        "The timed-out probe started exactly once"),
                () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.IDENTITY),
                        "A timed-out probe fails its stage"));
    }

    @Test
    @DisplayName("rejects a task outside the stage table and a relative directory")
    void rejectsAnInvalidTask() {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new StageTask("no_such_stage", ConsentKind.SCAN_HARNESSES, null, List.of("probe"),
                                workspaceParent, null),
                        "A name outside the stage table is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new StageTask(VerificationStages.IDENTITY, ConsentKind.SCAN_HARNESSES, null, List.of(),
                                workspaceParent, null),
                        "A task without a program is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new StageTask(VerificationStages.IDENTITY, ConsentKind.SCAN_HARNESSES, null,
                                List.of("probe"), Path.of("relative"), null),
                        "A relative working directory is refused"));
    }

    @Test
    @DisplayName("reports the status and the evaluation of a stage of the run")
    void reportsStatusAndEvaluation() throws Exception {
        var run = StageRunner.run(request(List.of(VerificationStages.IDENTITY), StageConsent.all(),
                workers(task -> job(StageJobOutcome.SUCCEEDED, words().next()))));

        assertAll(
                () -> assertTrue(run.evaluationOf(VerificationStages.IDENTITY).isPresent(),
                        "The evaluation of a stage that ran is kept"),
                () -> assertTrue(run.evaluationOf(VerificationStages.LAUNCH).isEmpty(),
                        "A stage outside the run carries no evaluation"),
                () -> assertThrows(IllegalArgumentException.class, () -> run.statusOf(VerificationStages.LAUNCH),
                        "A stage outside the run has no status"));
    }

    private StageRunRequest request(List<String> stages, StageConsent consent, StageWorkers workers) {
        return request(stages, consent, workers, evaluators(stages, VerificationStages.PASSED));
    }

    private StageRunRequest request(List<String> stages, StageConsent consent, StageWorkers workers,
            Map<String, StageEvaluator> evaluators) {
        return StageRunRequest.builder()
                .stages(stages)
                .consent(consent)
                .workers(workers)
                .tasks(tasks(stages))
                .evaluators(evaluators)
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build();
    }

    private Map<String, StageTask> tasks(List<String> stages) {
        var tasks = new LinkedHashMap<String, StageTask>();
        for (var stage : stages) {
            tasks.put(stage, new StageTask(stage, ConsentKind.SCAN_HARNESSES, ProbeCandidate.Kind.VERSION,
                    List.of("probe"), workspaceParent, null));
        }
        return tasks;
    }

    private static Map<String, StageEvaluator> evaluators(List<String> stages, String status) {
        var evaluators = new LinkedHashMap<String, StageEvaluator>();
        for (var stage : stages) {
            evaluators.put(stage, observation -> evaluation(observation.stage(), status));
        }
        return evaluators;
    }

    private static StageEvaluation evaluation(String stage, String status) {
        StageEvaluation evaluation = EasyMock.createMock(StageEvaluation.class);
        EasyMock.expect(evaluation.stage()).andReturn(stage).anyTimes();
        EasyMock.expect(evaluation.status()).andReturn(StageStatus.fromWireName(status).orElseThrow()).anyTimes();
        EasyMock.replay(evaluation);
        return evaluation;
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

    private static StageJob job(StageJobOutcome outcome, String output) {
        StageJob job = EasyMock.createNiceMock(StageJob.class);
        EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class))).andReturn(outcome);
        EasyMock.expect(job.output()).andReturn(output);
        EasyMock.replay(job);
        return job;
    }

    @FunctionalInterface
    private interface Answer {

        StageJob jobFor(StageTask task) throws IOException;
    }
}
