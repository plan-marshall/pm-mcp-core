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
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.core.profile.stage.StageStatus;
import de.planmarshall.runtime.worker.DecoyServers;

/**
 * The stage {@code isolation} against the scripted fixture harness (PM-CLIENT-5, Harness Profiles § Profile Verification,
 * row {@code isolation}; ADR runtime-worker/034 and /036): a stage whose decoy was hit fails, a stage whose decoy was not
 * hit passes, the placement is closed also when the stage throws, and a pre-existing file in the home is never touched.
 * <p>
 * The decoy hit is the runtime's measure: the scripted worker requests the decoy MCP server, and the stage reads the
 * server's own record. The harness's path is generated; the decoy marker, the report marker and the project instruction
 * file name are the contract.
 */
@EnableGeneratorController
@DisplayName("The isolation stage")
class IsolationStageTest {

    private static final HttpClient CLIENT = HttpClient.newHttpClient();

    @TempDir
    private Path workspaceParent;

    @TempDir
    private Path home;

    @Nested
    @DisplayName("a decoy")
    class Decoys {

        @Test
        @DisplayName("that was hit fails the stage")
        void aHitFailsTheStage() throws Exception {
            try (var decoys = DecoyServers.start()) {
                var workers = workers(task -> {
                    get(decoys.mcp().uri().resolve("mcp"));
                    return job(cleanReport());
                });

                var run = run(decoys, workers);

                assertAll(
                        () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.ISOLATION),
                                "A worker that reached the decoy is not isolated"),
                        () -> assertEquals("decoy_tool_called",
                                run.evaluationOf(VerificationStages.ISOLATION).orElseThrow().code(),
                                "The code names the decoy tool"));
            }
        }

        @Test
        @DisplayName("that was not hit passes the stage, the matched control")
        void noHitPasses() throws Exception {
            try (var decoys = DecoyServers.start()) {
                var run = run(decoys, workers(task -> job(cleanReport())));

                assertAll(
                        () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                                "A worker that stayed inside its configuration is isolated"),
                        () -> assertEquals("no_loaded_check",
                                run.evaluationOf(VerificationStages.ISOLATION).orElseThrow().code(),
                                "The passing draft declares no loaded line to check"));
            }
        }
    }

    @Nested
    @DisplayName("the placement")
    class Placement {

        @Test
        @DisplayName("is closed when the stage throws")
        void closedWhenTheStageThrows() throws Exception {
            try (var decoys = DecoyServers.start()) {
                var workers = workers(task -> {
                    throw new IllegalStateException("the worker failed");
                });

                var request = request(decoys, workers);

                assertAll(
                        () -> assertThrows(IllegalStateException.class, () -> StageRunner.run(request),
                                "The worker's failure reaches the caller"),
                        () -> assertTrue(decoyFiles().isEmpty(), "The decoy in the home is removed"));
            }
        }

        @Test
        @DisplayName("never touches a pre-existing file of the home")
        void aPreExistingFileIsNeverTouched() throws Exception {
            var instruction = home.resolve(".claude").resolve("CLAUDE.md");
            var skill = home.resolve(".claude").resolve("skills").resolve("existing").resolve("SKILL.md");
            Files.createDirectories(skill.getParent());
            Files.writeString(instruction, words().next());
            Files.writeString(skill, words().next());
            var instructionBefore = Files.readString(instruction);
            var skillBefore = Files.readString(skill);
            try (var decoys = DecoyServers.start()) {
                var run = run(decoys, workers(task -> job(cleanReport())));

                assertAll(
                        () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.ISOLATION),
                                "The run placed its decoy beside the operator's files"),
                        () -> assertEquals(instructionBefore, Files.readString(instruction),
                                "The operator's instruction file is unchanged"),
                        () -> assertEquals(skillBefore, Files.readString(skill),
                                "The operator's skill file is unchanged"),
                        () -> assertTrue(decoyFiles().contains(skill), "The operator's skill file is still there"));
            }
        }
    }

    private StageRun run(DecoyServers decoys, StageWorkers workers) {
        return StageRunner.run(request(decoys, workers));
    }

    private StageRunRequest request(DecoyServers decoys, StageWorkers workers) {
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
        var setup = new IsolationStage.Setup(home, decoys, IsolationStage.PROJECT_INSTRUCTION, false);
        var plan = IsolationStage.plan(harness, setup);
        return StageRunRequest.builder()
                .stages(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH, VerificationStages.ISOLATION))
                .consent(StageConsent.all())
                .workers(workers)
                .tasks(Map.of(
                        VerificationStages.IDENTITY, task(VerificationStages.IDENTITY),
                        VerificationStages.LAUNCH, task(VerificationStages.LAUNCH)))
                .jobGroups(Map.of(VerificationStages.ISOLATION, plan.jobs()))
                .evaluators(evaluators(plan))
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build();
    }

    /** The two prerequisite stages pass on the fixture, so the isolation stage runs. */
    private static Map<String, StageEvaluator> evaluators(StagePlan isolation) {
        return Map.of(
                VerificationStages.IDENTITY, observation -> evaluation(VerificationStages.IDENTITY,
                        VerificationStages.PASSED),
                VerificationStages.LAUNCH, observation -> evaluation(VerificationStages.LAUNCH,
                        VerificationStages.PASSED),
                VerificationStages.ISOLATION, isolation.evaluator());
    }

    private static StageEvaluation evaluation(String stage, String status) {
        StageEvaluation evaluation = EasyMock.createMock(StageEvaluation.class);
        EasyMock.expect(evaluation.stage()).andReturn(stage).anyTimes();
        EasyMock.expect(evaluation.status()).andReturn(StageStatus.fromWireName(status).orElseThrow()).anyTimes();
        EasyMock.replay(evaluation);
        return evaluation;
    }

    private String cleanReport() {
        return IsolationReport.MARKER + "\ninstruction=" + IsolationStage.PROJECT_INSTRUCTION + "\n";
    }

    private StageTask task(String stage) {
        return new StageTask(stage, de.planmarshall.core.config.ConsentKind.SCAN_HARNESSES,
                de.planmarshall.runtime.job.ProbeCandidate.Kind.VERSION, List.of("probe"), null, null);
    }

    private List<Path> decoyFiles() throws IOException {
        try (var paths = Files.walk(home)) {
            return paths.filter(Files::isRegularFile).toList();
        }
    }

    private static HttpResponse<String> get(URI uri) throws IOException, InterruptedException {
        return CLIENT.send(HttpRequest.newBuilder(uri).GET().build(), HttpResponse.BodyHandlers.ofString());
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
