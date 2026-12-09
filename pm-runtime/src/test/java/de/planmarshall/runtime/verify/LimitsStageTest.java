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
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.LimitsEvaluation;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.core.profile.stage.StageStatus;
import de.planmarshall.runtime.job.ProbeCandidate.Kind;

/**
 * The stage {@code limits} against the scripted fixture harness (PM-CLIENT-5, Harness Profiles § Profile Verification,
 * row {@code limits}): a result that names its size's identifier is accepted, the largest passing size is the largest
 * one whose every smaller size also passed, and a stage whose smallest size failed fails.
 * <p>
 * The three sizes and the identifier prefix are the specification's contract; the harness's path is generated.
 */
@EnableGeneratorController
@DisplayName("The limits stage")
class LimitsStageTest {

    @TempDir
    private Path workspaceParent;

    @Nested
    @DisplayName("the offered sizes")
    class Sizes {

        @Test
        @DisplayName("all accepted settle no limit and pass")
        void everySizeAcceptedPasses() {
            var run = run(sizes -> sizes.stream().map(LimitsStage::identifier).toList());

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.LIMITS),
                            "Every size accepted passes the stage"),
                    () -> assertEquals("size_accepted",
                            run.evaluationOf(VerificationStages.LIMITS).orElseThrow().code(),
                            "The code names the accepted size"),
                    () -> assertTrue(((LimitsEvaluation) run.evaluationOf(VerificationStages.LIMITS).orElseThrow())
                            .everySizeAccepted(),
                            "Every offered size was accepted"));
        }

        @Test
        @DisplayName("with a gap settle the largest contiguous passing size")
        void aGapSettlesTheLargestContiguousSize() {
            var run = run(sizes -> List.of(LimitsStage.identifier(sizes.getFirst()),
                    LimitsStage.identifier(sizes.getLast())));

            var evaluation = (LimitsEvaluation) run.evaluationOf(VerificationStages.LIMITS).orElseThrow();
            assertAll(
                    () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.LIMITS),
                            "The smallest size passed, so the stage passes"),
                    () -> assertEquals(LimitsStage.SIZES.getFirst(), evaluation.limitChars().orElseThrow(),
                            "The largest contiguous passing size is the first"));
        }

        @Test
        @DisplayName("whose smallest failed fail the stage")
        void aFailedSmallestSizeFails() {
            var run = run(sizes -> List.of(LimitsStage.identifier(sizes.getLast())));

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.LIMITS),
                            "A failed smallest size fails the stage"),
                    () -> assertEquals("no_size_accepted",
                            run.evaluationOf(VerificationStages.LIMITS).orElseThrow().code(),
                            "The code names the missing size"));
        }
    }

    @Nested
    @DisplayName("the compiled task")
    class CompiledTask {

        @Test
        @DisplayName("fills the offered size exactly and ends with the identifier")
        void theTaskFillsItsSizeAndEndsWithTheIdentifier() {
            for (var size : LimitsStage.SIZES) {
                var task = LimitsStage.task(size);
                var identifier = LimitsStage.identifier(size);
                assertAll(
                        () -> assertEquals(size, task.length(), "The task is exactly the offered size"),
                        () -> assertTrue(task.endsWith(identifier), "The identifier ends the task"),
                        () -> assertEquals(task.length() - identifier.length(), task.indexOf(identifier),
                                "The identifier appears only at the task's end"));
            }
        }
    }

    private StageRun run(Function<List<Integer>, List<String>> identifiers) {
        var harness = StageHarness.builder()
                .harnessId("claude")
                .executable(workspaceParent.resolve(words().next()))
                .versionArguments(List.of("--version"))
                .headlessArguments(List.of("-p"))
                .requiredVersion("2.1.0")
                .declaredSignals(Set.of(words().next()))
                .declaredEvents(Set.of("text"))
                .usageFigures(Set.of("input_tokens"))
                .build();
        var plan = LimitsStage.plan(harness);
        var outputs = identifiers.apply(LimitsStage.SIZES);
        var queue = new ArrayList<>(outputs);
        var evaluators = new LinkedHashMap<String, StageEvaluator>();
        evaluators.put(VerificationStages.IDENTITY, observation -> evaluation(VerificationStages.IDENTITY));
        evaluators.put(VerificationStages.LAUNCH, observation -> evaluation(VerificationStages.LAUNCH));
        evaluators.put(VerificationStages.LIMITS, plan.evaluator());
        var request = StageRunRequest.builder()
                .stages(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH, VerificationStages.LIMITS))
                .consent(StageConsent.all())
                .workers(workers(task -> VerificationStages.LIMITS.equals(task.stage())
                        ? job(queue.isEmpty() ? words().next() : queue.removeFirst())
                        : job(words().next())))
                .tasks(Map.of(
                        VerificationStages.IDENTITY, task(VerificationStages.IDENTITY),
                        VerificationStages.LAUNCH, task(VerificationStages.LAUNCH)))
                .jobGroups(Map.of(VerificationStages.LIMITS, plan.jobs()))
                .evaluators(Map.copyOf(evaluators))
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build();
        return StageRunner.run(request);
    }

    private StageTask task(String stage) {
        return new StageTask(stage, ConsentKind.SCAN_HARNESSES, Kind.VERSION, List.of("probe"), null, null);
    }

    private static StageEvaluation evaluation(String stage) {
        StageEvaluation evaluation = EasyMock.createMock(StageEvaluation.class);
        EasyMock.expect(evaluation.stage()).andReturn(stage).anyTimes();
        EasyMock.expect(evaluation.status()).andReturn(StageStatus.PASSED).anyTimes();
        EasyMock.replay(evaluation);
        return evaluation;
    }

    @FunctionalInterface
    private interface Answer {

        StageJob jobFor(StageTask task) throws Exception;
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

    private static StageJob job(String output) {
        StageJob job = EasyMock.createNiceMock(StageJob.class);
        EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class))).andReturn(StageJobOutcome.SUCCEEDED);
        EasyMock.expect(job.output()).andReturn(output);
        EasyMock.expect(job.endObserved()).andReturn(true).anyTimes();
        EasyMock.expect(job.cancel()).andReturn(true).anyTimes();
        EasyMock.replay(job);
        return job;
    }
}
