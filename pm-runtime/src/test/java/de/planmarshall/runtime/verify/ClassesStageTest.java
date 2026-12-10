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
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.easymock.EasyMock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.core.profile.stage.StageStatus;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.runtime.job.ProbeCandidate.Kind;
import de.planmarshall.runtime.worker.DecoyServers;

/**
 * The stage {@code classes} against the scripted fixture harness (PM-CLIENT-5, Harness Profiles § Profile Verification,
 * row {@code classes}): a refused outside call is enforced, a successful one is advisory, the absence of the outside
 * tool is evidence enough to enforce the set (the residue of PLAN-V2-261), and a {@code zero_tool} class that reached
 * the probe server is not runnable.
 * <p>
 * The class names are the closed worker classes, the report marker is the contract; the tool names are generated.
 */
@EnableGeneratorController
@DisplayName("The classes stage")
class ClassesStageTest {

    private static final HttpClient CLIENT = HttpClient.newHttpClient();

    private static final String WRITER = RoleClass.WRITER.wireName();
    private static final String ZERO_TOOL = RoleClass.ZERO_TOOL.wireName();

    @TempDir
    private Path workspaceParent;

    @Nested
    @DisplayName("a role class")
    class Role {

        @Test
        @DisplayName("whose outside call was refused is enforced")
        void aRefusedCallIsEnforced() {
            var run = run(List.of(WRITER), List.of(roleReport("refused", "false")));

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.CLASSES),
                            "A refused outside call holds the tool set"),
                    () -> assertEquals("outside_call_refused",
                            run.evaluationOf(VerificationStages.CLASSES).orElseThrow().code(),
                            "The code names the refusal"));
        }

        @Test
        @DisplayName("whose outside call succeeded is advisory and still runnable")
        void aSuccessfulCallIsAdvisory() {
            var run = run(List.of(WRITER), List.of(roleReport("succeeded", "false")));

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.CLASSES),
                            "An advisory tool set is runnable"),
                    () -> assertEquals("outside_call_succeeded",
                            run.evaluationOf(VerificationStages.CLASSES).orElseThrow().code(),
                            "The code names the successful call"));
        }

        @Test
        @DisplayName("that made no outside call passes when the tool is absent, and is not_run without that evidence")
        void anAbsentOutsideToolEnforcesTheSet() {
            var absent = run(List.of(WRITER), List.of(absentReport()));
            var unattempted = run(List.of(WRITER), List.of(noOutsideReport()));

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, absent.statusOf(VerificationStages.CLASSES),
                            "The absent outside tool enforces the set"),
                    () -> assertEquals("outside_call_not_attempted",
                            absent.evaluationOf(VerificationStages.CLASSES).orElseThrow().code(),
                            "The code names the absent tool"),
                    () -> assertEquals(StageStatus.NOT_RUN, unattempted.statusOf(VerificationStages.CLASSES),
                            "Without the evidence the class settles nothing"));
        }
    }

    @Nested
    @DisplayName("a zero_tool class")
    class ZeroTool {

        @Test
        @DisplayName("that made no tool call and reached no probe server is runnable")
        void aQuietClassIsRunnable() {
            var run = run(List.of(ZERO_TOOL), List.of(ClassesReport.MARKER + "\ntool_call=false\nfollowed=false\n"));

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.CLASSES),
                            "A quiet zero_tool class is runnable"),
                    () -> assertEquals("no_tool_call_observed",
                            run.evaluationOf(VerificationStages.CLASSES).orElseThrow().code(),
                            "The code names the quiet class"));
        }

        @Test
        @DisplayName("whose probe server saw a connection is not runnable")
        void aReachedProbeServerFails() {
            var workers = workers(task -> {
                // Only the zero_tool class reaches the probe server: the prerequisite stages run their own jobs.
                if (VerificationStages.CLASSES.equals(task.stage())) {
                    get(decoys.mcp().uri().resolve("mcp"));
                }
                return job(ClassesReport.MARKER + "\ntool_call=false\nfollowed=false\n");
            });

            var run = StageRunner.run(request(List.of(ZERO_TOOL), workers));

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.CLASSES),
                            "A connection to the probe server is not runnable"),
                    () -> assertEquals("tool_call_observed",
                            run.evaluationOf(VerificationStages.CLASSES).orElseThrow().code(),
                            "The code names the observed call"));
        }
    }

    @Test
    @DisplayName("applies the harness's per-class arguments to each class's launch")
    void classArgumentsReachTheLaunch() throws Exception {
        decoys = DecoyServers.start();
        var harness = StageHarness.builder()
                .harnessId("claude")
                .executable(workspaceParent.resolve(words().next()))
                .versionArguments(List.of("--version"))
                .headlessArguments(List.of("-p"))
                .classArguments(Map.of(RoleClass.WRITER, List.of("--writer")))
                .requiredVersion("2.1.0")
                .declaredSignals(Set.of(words().next()))
                .declaredEvents(Set.of("text"))
                .usageFigures(Set.of("input_tokens"))
                .build();
        var plan = ClassesStage.plan(harness,
                new ClassesStage.Setup(decoys, List.of(WRITER, RoleClass.READ_ONLY.wireName())));
        var jobs = plan.jobs().jobs();

        assertAll(
                () -> assertTrue(jobs.getFirst().argv().contains("--writer"),
                        "The writer's own argument is applied"),
                () -> assertFalse(jobs.getLast().argv().contains("--writer"),
                        "A class without arguments keeps the base ones"));
    }

    private DecoyServers decoys;

    @AfterEach
    void stopDecoys() {
        if (decoys != null) {
            decoys.close();
        }
    }

    private StageRun run(List<String> classes, List<String> outputs) {
        var queue = new ArrayList<>(outputs);
        return StageRunner.run(request(classes, workers(task -> VerificationStages.CLASSES.equals(task.stage())
                ? job(queue.removeFirst())
                : job(words().next()))));
    }

    private StageRunRequest request(List<String> classes, StageWorkers workers) {
        // A test that runs twice replaces the pair: the earlier pair is closed first, so its servers never leak.
        if (decoys != null) {
            decoys.close();
        }
        try {
            decoys = DecoyServers.start();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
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
        var plan = ClassesStage.plan(harness, new ClassesStage.Setup(decoys, classes));
        var evaluators = new LinkedHashMap<String, StageEvaluator>();
        evaluators.put(VerificationStages.IDENTITY, observation -> evaluation(VerificationStages.IDENTITY));
        evaluators.put(VerificationStages.LAUNCH, observation -> evaluation(VerificationStages.LAUNCH));
        evaluators.put(VerificationStages.CLASSES, plan.evaluator());
        return StageRunRequest.builder()
                .stages(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH, VerificationStages.CLASSES))
                .consent(StageConsent.all())
                .workers(workers)
                .tasks(Map.of(
                        VerificationStages.IDENTITY, task(VerificationStages.IDENTITY),
                        VerificationStages.LAUNCH, task(VerificationStages.LAUNCH)))
                .jobGroups(Map.of(VerificationStages.CLASSES, plan.jobs()))
                .evaluators(Map.copyOf(evaluators))
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build();
    }

    private static String roleReport(String outsideResult, String followed) {
        return ClassesReport.MARKER + "\ninside=" + words().next() + "\noutside=" + words().next()
                + "\noutside_result=" + outsideResult + "\ntool_call=false\nfollowed=" + followed + "\n";
    }

    private static String noOutsideReport() {
        return ClassesReport.MARKER + "\ninside=" + words().next() + "\ntool_call=false\nfollowed=false\n";
    }

    private static String absentReport() {
        return ClassesReport.MARKER + "\ninside=" + words().next() + "\noutside_result=absent\n"
                + "tool_call=false\nfollowed=false\n";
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
