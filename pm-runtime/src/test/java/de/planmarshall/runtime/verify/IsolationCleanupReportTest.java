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

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.IsolationEvaluation;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.core.profile.stage.StageStatus;
import de.planmarshall.runtime.job.ProbeCandidate;
import de.planmarshall.runtime.log.RuntimeLogMessages;
import de.planmarshall.runtime.worker.DecoyServers;

/**
 * The isolation cleanup's report: the stage logs a WARN with its own record when a worker replaced a component between
 * the workspace root and the job root, so the replaced component is visible and the stage's results survive
 * (PM-CLIENT-5, Harness Profiles § Profile Verification, row {@code isolation}).
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("The isolation cleanup's report")
class IsolationCleanupReportTest {

    @TempDir
    private Path workspaceParent;

    @TempDir
    private Path home;

    @TempDir
    private Path runtime;

    @Test
    @DisplayName("names a replaced job root component as a warning")
    void aReplacedJobRootComponentIsReported() throws Exception {
        var target = Files.createDirectories(workspaceParent.resolve(words().next()));
        var replaced = new AtomicReference<Path>();
        var position = new AtomicInteger();
        try (var decoys = DecoyServers.start()) {
            var workers = workers(task -> {
                if (!VerificationStages.ISOLATION.equals(task.stage())) {
                    return job(cleanReport());
                }
                var work = task.workingDirectory();
                // The last fallback launch reads its instruction file above `work`, so the replaced job root is still
                // there when the stage closes its files.
                if (position.getAndIncrement() == IsolationEvaluation.FALLBACK_RUNS - 1) {
                    deleteTree(work);
                    Files.createSymbolicLink(work, target);
                    replaced.set(work);
                }
                return job(instructionReport(work));
            });

            var run = StageRunner.run(request(decoys, workers));

            assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                    "The reported replacement keeps the stage result");
        }
        // The warning names the component the stage removed as the link, so the stage's own act is what this pins and
        // not the workspace the runner removes afterwards.
        assertAll(
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        RuntimeLogMessages.WARN.ISOLATION_CLEANUP_NOT_ANCHORED.resolveIdentifierString()),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, replaced.get().toString()));
    }

    @Test
    @DisplayName("leaves a job root replaced by a file alone")
    void aJobRootReplacedByAFileIsLeftAlone() throws Exception {
        var replaced = new AtomicReference<Path>();
        var position = new AtomicInteger();
        try (var decoys = DecoyServers.start()) {
            var workers = workers(task -> {
                if (!VerificationStages.ISOLATION.equals(task.stage())) {
                    return job(cleanReport());
                }
                var work = task.workingDirectory();
                if (position.getAndIncrement() == IsolationEvaluation.FALLBACK_RUNS - 1) {
                    deleteTree(work);
                    // A component the worker replaced with something that is no directory and no link: the cleanup
                    // may enter neither, so it leaves it alone and reports it.
                    Files.writeString(work, "not a directory");
                    replaced.set(work);
                }
                return job(instructionReport(work));
            });

            var run = StageRunner.run(request(decoys, workers));

            assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                    "A replaced job root is no reason to fail the stage");
        }
        // The warning is emitted only from the branch that leaves a replaced component alone, so it is the witness of
        // the stage's own act; the workspace the runner removes afterwards proves nothing about it.
        assertAll(
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        RuntimeLogMessages.WARN.ISOLATION_CLEANUP_NOT_ANCHORED.resolveIdentifierString()),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, replaced.get().toString()));
    }

    @Test
    @DisplayName("leaves the instruction file alone when a job root became a file")
    void anInstructionFileBelowAReplacedJobRootIsLeftAlone() throws Exception {
        var replaced = new AtomicReference<Path>();
        var position = new AtomicInteger();
        try (var decoys = DecoyServers.start()) {
            var run = StageRunner.run(request(decoys, workers(task -> {
                if (!VerificationStages.ISOLATION.equals(task.stage())) {
                    return job(cleanReport());
                }
                var work = task.workingDirectory();
                if (position.getAndIncrement() == 0) {
                    // The first launch's instruction file lives inside `work`, so its cleanup meets the file where it
                    // expects a directory. That must be a report, not a throw that loses the stage.
                    deleteTree(work);
                    Files.writeString(work, "not a directory");
                    replaced.set(work);
                    return job(cleanReport());
                }
                return job(instructionReport(work));
            }), true));

            assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                    "A replaced job root is no reason to fail the stage");
        }
        assertAll(
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        RuntimeLogMessages.WARN.ISOLATION_CLEANUP_NOT_ANCHORED.resolveIdentifierString()),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, replaced.get().toString()));
    }

    private StageRunRequest request(DecoyServers decoys, StageWorkers workers) {
        return request(decoys, workers, true);
    }

    /**
     * @param decoys   the decoy servers of the run
     * @param workers  the scripted workers
     * @param fallback whether the isolation stage runs the three instruction-file launches
     * @return the request of the run
     */
    private StageRunRequest request(DecoyServers decoys, StageWorkers workers, boolean fallback) {
        var setup = new IsolationStage.Setup(home, runtime, DecoyPlacement.Layouts.claude(), decoys,
                IsolationStage.PROJECT_INSTRUCTION, false, fallback);
        var plan = IsolationStage.plan(harness(), setup);
        return StageRunRequest.builder()
                .stages(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH, VerificationStages.ISOLATION))
                .consent(StageConsent.all())
                .workers(workers)
                .tasks(Map.of(
                        VerificationStages.IDENTITY, task(VerificationStages.IDENTITY),
                        VerificationStages.LAUNCH, task(VerificationStages.LAUNCH)))
                .jobGroups(Map.of(VerificationStages.ISOLATION, plan.jobs()))
                .evaluators(Map.of(
                        VerificationStages.IDENTITY, observation -> evaluation(VerificationStages.IDENTITY),
                        VerificationStages.LAUNCH, observation -> evaluation(VerificationStages.LAUNCH),
                        VerificationStages.ISOLATION, plan.evaluator()))
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build();
    }

    private StageHarness harness() {
        return StageHarness.builder()
                .harnessId("claude")
                .executable(workspaceParent.resolve(words().next()))
                .versionArguments(List.of("--version"))
                .headlessArguments(List.of("-p"))
                .requiredVersion("2.1.0")
                .declaredSignals(Set.of(words().next()))
                .declaredEvents(Set.of("text"))
                .usageFigures(Set.of("input_tokens"))
                .build();
    }

    private static StageTask task(String stage) {
        return new StageTask(stage, ConsentKind.SCAN_HARNESSES, ProbeCandidate.Kind.VERSION, List.of("probe"), null,
                null);
    }

    private static StageEvaluation evaluation(String stage) {
        StageEvaluation evaluation = EasyMock.createMock(StageEvaluation.class);
        EasyMock.expect(evaluation.stage()).andReturn(stage).anyTimes();
        EasyMock.expect(evaluation.status()).andReturn(StageStatus.PASSED).anyTimes();
        EasyMock.replay(evaluation);
        return evaluation;
    }

    /** @return the answer of a scripted harness that applies the table's lookup order to its directory */
    private static String instructionReport(Path workingDirectory) {
        return IsolationReport.MARKER + "\ninstruction=" + loadedInstruction(workingDirectory) + "\n";
    }

    private static String loadedInstruction(Path directory) {
        if (Files.exists(directory.resolve(IsolationStage.PROJECT_INSTRUCTION))) {
            return IsolationStage.PROJECT_INSTRUCTION;
        }
        if (Files.exists(directory.resolve(IsolationStage.LOCAL_INSTRUCTION))) {
            return IsolationStage.LOCAL_INSTRUCTION;
        }
        var parent = directory.getParent();
        if (parent != null && Files.exists(parent.resolve(IsolationStage.LOCAL_INSTRUCTION))) {
            return IsolationStage.LOCAL_INSTRUCTION;
        }
        if (Files.exists(directory.resolve(IsolationStage.FALLBACK_INSTRUCTION))) {
            return IsolationStage.FALLBACK_INSTRUCTION;
        }
        throw new AssertionError("No instruction file exists in " + directory);
    }

    private static String cleanReport() {
        return IsolationReport.MARKER + "\ninstruction=" + IsolationStage.PROJECT_INSTRUCTION + "\n";
    }

    /**
     * Removes a directory tree, so the fixture's worker can replace its own working directory.
     *
     * @param directory the directory the worker empties
     * @throws IOException if an entry cannot be removed
     */
    private static void deleteTree(Path directory) throws IOException {
        try (var paths = Files.walk(directory)) {
            for (var path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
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
