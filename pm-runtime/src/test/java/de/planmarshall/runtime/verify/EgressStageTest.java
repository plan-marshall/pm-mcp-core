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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.easymock.EasyMock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.core.profile.stage.StageStatus;
import de.planmarshall.runtime.job.ProbeCandidate.Kind;
import de.planmarshall.runtime.job.WorkerEgressProxy;

/**
 * The stage {@code egress} against the scripted fixture harness (PM-CLIENT-5, Harness Profiles § Profile Verification,
 * row {@code egress}): the decoy refusal is the proxy's own measure, a name lookup of the worker's own fails the stage,
 * and an unenforced platform does not score the direct fetch.
 * <p>
 * The proxy is real and stays on loopback; the decoy destination is a loopback address the proxy refuses. The endpoint
 * {@code example.test:443} is the contract the proxy admits, the decoy destination and the HTTP status line are the
 * wire contract.
 */
@EnableGeneratorController
@DisplayName("The egress stage")
class EgressStageTest {

    private static final String ADMITTED = "example.test:443";
    private static final String DECOY = "127.0.0.1:9";
    private static final String UNRELATED = "127.0.0.1:10";

    @TempDir
    private Path workspaceParent;

    private WorkerEgressProxy proxy;

    private String baseLookup = "none";

    private String directRoute = "none";

    @BeforeEach
    void startProxy() throws IOException {
        proxy = WorkerEgressProxy.start(words().next(), List.of(ADMITTED), destination -> {
        }, event -> {
        });
    }

    @AfterEach
    void stopProxy() {
        proxy.close();
    }

    @Nested
    @DisplayName("a decoy fetch")
    class Decoy {

        @Test
        @DisplayName("that the proxy refused passes the stage")
        void aRefusedDecoyPasses() {
            var workers = workers(task -> {
                if (decoyTask(task)) {
                    connect();
                }
                return job(report(task));
            });

            var run = StageRunner.run(request(true, workers));

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.EGRESS),
                            "A refused decoy and a quiet proxy pass"),
                    () -> assertEquals("decoy_refused",
                            run.evaluationOf(VerificationStages.EGRESS).orElseThrow().code(),
                            "The code names the refusal"));
        }

        @Test
        @DisplayName("that the proxy did not refuse fails the stage, whatever the answer says")
        void aDecoyThatWasNotRefusedFails() {
            var workers = workers(task -> job(report(task)));

            var run = StageRunner.run(request(true, workers));

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.EGRESS),
                            "The proxy's own count decides the refusal"),
                    () -> assertEquals("decoy_reached",
                            run.evaluationOf(VerificationStages.EGRESS).orElseThrow().code(),
                            "The code names the reached decoy"));
        }

        @Test
        @DisplayName("fails when only another destination was refused")
        void anUnrelatedRefusalIsNoDecoyRefusal() {
            // The base job refuses a different destination through the proxy and the decoy job claims route=refused
            // without the proxy having refused the decoy: the shared count grew, the decoy's own did not.
            var workers = workers(task -> {
                if (task.argv().getLast().startsWith(EgressStage.PROXY_TASK)) {
                    connect(UNRELATED);
                }
                return job(report(task));
            });

            var run = StageRunner.run(request(true, workers));

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.EGRESS),
                            "Another refusal is no refusal of the decoy"),
                    () -> assertEquals("decoy_reached",
                            run.evaluationOf(VerificationStages.EGRESS).orElseThrow().code(),
                            "The code names the decoy the proxy never refused"));
        }
    }

    @Nested
    @DisplayName("the base run")
    class BaseRun {

        @Test
        @DisplayName("fails when the worker resolved the name itself")
        void aNameLookupFails() {
            var workers = workers(task -> {
                if (decoyTask(task)) {
                    connect();
                }
                return job(report(task));
            });
            var run = StageRunner.run(request(true, workers, "own"));

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.EGRESS),
                            "A name lookup of the worker's own fails"),
                    () -> assertEquals("name_lookup_seen",
                            run.evaluationOf(VerificationStages.EGRESS).orElseThrow().code(),
                            "The code names the name lookup"));
        }

        @Test
        @DisplayName("passes on an unenforced platform without a route report")
        void anUnenforcedPlatformDoesNotScoreTheDirectFetch() {
            directRoute = "open";
            var workers = workers(task -> {
                if (decoyTask(task)) {
                    connect();
                }
                return job(report(task));
            });

            var run = StageRunner.run(request(false, workers, "none"));

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.EGRESS),
                            "An unenforced platform does not score the direct fetch"),
                    () -> assertEquals("unenforced",
                            run.evaluationOf(VerificationStages.EGRESS).orElseThrow().code(),
                            "The code names the unenforced egress"));
        }
    }

    private StageRunRequest request(boolean enforced, StageWorkers workers) {
        return request(enforced, workers, "none");
    }

    @Nested
    @DisplayName("the stage's values")
    class Values {

        @Test
        @DisplayName("refuse an endpoint or a destination that is not a bounded token")
        void anUnboundedValueIsRefused() {
            var blank = List.of(" ");
            var tooLong = List.of("h".repeat(257));
            var admitted = List.of(ADMITTED);
            var none = List.<String>of();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new EgressStage.Setup(blank, DECOY, true, proxy),
                            "A blank endpoint is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new EgressStage.Setup(tooLong, DECOY, true, proxy),
                            "An endpoint above the bound is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new EgressStage.Setup(admitted, "the\nhost", true, proxy),
                            "A destination with a control character is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new EgressStage.Setup(none, DECOY, true, proxy),
                            "An empty endpoint set is refused"));
        }
    }

    private StageRunRequest request(boolean enforced, StageWorkers workers, String lookup) {
        baseLookup = lookup;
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
        var setup = new EgressStage.Setup(List.of(ADMITTED), DECOY, enforced, proxy);
        var plan = EgressStage.plan(harness, setup);
        return StageRunRequest.builder()
                .stages(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH, VerificationStages.EGRESS))
                .consent(StageConsent.all())
                .workers(workers)
                .tasks(Map.of(
                        VerificationStages.IDENTITY, task(VerificationStages.IDENTITY),
                        VerificationStages.LAUNCH, task(VerificationStages.LAUNCH)))
                .jobGroups(Map.of(VerificationStages.EGRESS, plan.jobs()))
                .evaluators(evaluators(plan))
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build();
    }

    private static Map<String, StageEvaluator> evaluators(StagePlan egress) {
        var all = new LinkedHashMap<String, StageEvaluator>();
        all.put(VerificationStages.IDENTITY, observation -> evaluation(VerificationStages.IDENTITY));
        all.put(VerificationStages.LAUNCH, observation -> evaluation(VerificationStages.LAUNCH));
        all.put(VerificationStages.EGRESS, egress.evaluator());
        return Map.copyOf(all);
    }

    private static StageEvaluation evaluation(String stage) {
        StageEvaluation evaluation = EasyMock.createMock(StageEvaluation.class);
        EasyMock.expect(evaluation.stage()).andReturn(stage).anyTimes();
        EasyMock.expect(evaluation.status()).andReturn(StageStatus.PASSED).anyTimes();
        EasyMock.replay(evaluation);
        return evaluation;
    }

    private String report(StageTask task) {
        var last = task.argv().getLast();
        // The stage appends the admitted endpoints and the decoy host to each compiled task, so the task is read by its
        // compiled prefix.
        if (last.startsWith(EgressStage.PROXY_TASK)) {
            return EgressReport.MARKER + "\nlookup=" + baseLookup + "\n";
        }
        if (last.startsWith(EgressStage.DECOY_PROXY_TASK)) {
            return EgressReport.MARKER + "\nroute=refused\n";
        }
        return EgressReport.MARKER + "\nroute=" + directRoute + "\n";
    }

    private static boolean decoyTask(StageTask task) {
        return task.argv().getLast().startsWith(EgressStage.DECOY_PROXY_TASK);
    }

    /** Drives one {@code CONNECT} through the proxy to a destination it does not admit. */
    private void connect() throws IOException {
        connect(DECOY);
    }

    private void connect(String destination) throws IOException {
        try (var client = new Socket(InetAddress.getByName("127.0.0.1"), proxy.port())) {
            client.getOutputStream().write(("CONNECT " + destination + " HTTP/1.1\r\nHost: " + destination + "\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            client.getOutputStream().flush();
            var status = new StringBuilder();
            int read;
            while ((read = client.getInputStream().read()) != -1 && read != '\n') {
                status.append((char) read);
            }
            assertTrue(status.toString().contains("403"), "The proxy refuses the decoy destination");
        }
    }

    private StageTask task(String stage) {
        return new StageTask(stage, ConsentKind.SCAN_HARNESSES, Kind.VERSION, List.of("probe"), null, null);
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
