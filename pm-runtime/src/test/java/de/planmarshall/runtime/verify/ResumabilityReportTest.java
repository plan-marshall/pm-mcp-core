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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.easymock.EasyMock;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.ResumabilityEvaluation;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.core.profile.stage.StageStatus;
import de.planmarshall.runtime.job.ProbeCandidate.Kind;
import de.planmarshall.runtime.log.RuntimeLogMessages;
import de.planmarshall.runtime.worker.ProbeWorkspace;

/**
 * The report of the {@code resumability} stage: a session id that is no plain token is logged with its own record, which
 * names the id's length (PM-CLIENT-5, Harness Profiles § Profile Verification, row {@code resumability}). The record's
 * template carries no placeholder for the id, which is the harness's untrusted text; that is the code's shape and not
 * something this test can assert through the log.
 * <p>
 * The record is asserted here by its constant, because this class need not compile at the base sha the fail-first
 * evidence of the stage's tests is taken at; that evidence asserts the record's text in
 * {@code FaultsAndResumabilityStageTest}.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("The resumability stage's report")
class ResumabilityReportTest {

    /** The session id the scripted first job returns; a plain token is the contract this class measures. */
    private static final String SESSION_ID = "pm-session-0001";

    /** The stage's pause slice (100 ms in {@code ResumabilityStage.PAUSE_SLICE}); delay 0 starts within it. */
    private static final Duration STAGE_SLICE = Duration.ofMillis(100);

    /** Timer jitter allowance for a measured chosen delay. */
    private static final Duration DELAY_TOLERANCE = Duration.ofMillis(50);

    @TempDir
    private Path workspaceParent;

    @Test
    @DisplayName("names the length of a session id that is no plain token")
    void aRefusedSessionIdIsReportedWithItsLength() {
        // The separator makes the id no plain token; the value is the contract this test measures.
        var invalid = words().next() + ";" + words().next();
        var plan = ResumabilityStage.plan(harness(), new ResumabilityStage.Setup(true, true, 1));
        var evaluators = prerequisites();
        evaluators.put(VerificationStages.RESUMABILITY, plan.evaluator());
        var run = StageRunner.run(StageRunRequest.builder()
                .stages(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH,
                        VerificationStages.RESUMABILITY))
                .consent(StageConsent.all())
                .workers(workers(task -> {
                    if (!VerificationStages.RESUMABILITY.equals(task.stage())) {
                        return job(StageJobOutcome.SUCCEEDED, words().next());
                    }
                    var canary = canaryOf(task);
                    var name = task.argv().getLast();
                    if (ResumabilityStage.HOLD_TASK.equals(name)) {
                        return job(StageJobOutcome.SUCCEEDED, "continued " + canary, invalid);
                    }
                    return job(StageJobOutcome.FAILED, "refused");
                }))
                .tasks(tasks())
                .jobGroups(Map.of(VerificationStages.RESUMABILITY, plan.jobs()))
                .evaluators(Map.copyOf(evaluators))
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build());

        var evaluation = (ResumabilityEvaluation) run.evaluationOf(VerificationStages.RESUMABILITY).orElseThrow();
        assertAll(
                () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.RESUMABILITY),
                        "The declared resume stayed unmeasured"),
                () -> assertFalse(evaluation.resume().measured(), "The refused id is no measured resume"));
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.RESUME_SESSION_ID_REFUSED.resolveIdentifierString());
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, invalid.length() + " characters");
    }

    @Test
    @DisplayName("refuses a negative delay before the stage is built")
    // S5778 presumes a checked exception; the refusal here is an unchecked IllegalArgumentException.
    @SuppressWarnings("java:S5778")
    void aNegativeDelayIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new ResumabilityStage.Setup(true, true, -1),
                "A negative resume delay is refused");
    }

    @Test
    @DisplayName("refuses an option-shaped session id")
    void anOptionShapedSessionIdIsRefused() {
        // An option-shaped id is the contract this test measures.
        var optionShaped = "--help";
        var seenArgv = new ArrayList<List<String>>();
        var plan = ResumabilityStage.plan(harness(), new ResumabilityStage.Setup(true, true, 1));
        var evaluators = prerequisites();
        evaluators.put(VerificationStages.RESUMABILITY, plan.evaluator());
        var run = StageRunner.run(StageRunRequest.builder()
                .stages(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH,
                        VerificationStages.RESUMABILITY))
                .consent(StageConsent.all())
                .workers(workers(task -> {
                    if (!VerificationStages.RESUMABILITY.equals(task.stage())) {
                        return job(StageJobOutcome.SUCCEEDED, words().next());
                    }
                    seenArgv.add(List.copyOf(task.argv()));
                    var canary = canaryOf(task);
                    var name = task.argv().getLast();
                    if (ResumabilityStage.HOLD_TASK.equals(name)
                            || ResumabilityStage.RESUME_TASK.equals(name)) {
                        return job(StageJobOutcome.SUCCEEDED, "continued " + canary, optionShaped);
                    }
                    return job(StageJobOutcome.FAILED, "refused");
                }))
                .tasks(tasks())
                .jobGroups(Map.of(VerificationStages.RESUMABILITY, plan.jobs()))
                .evaluators(Map.copyOf(evaluators))
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build());
        var evaluation = (ResumabilityEvaluation) run.evaluationOf(VerificationStages.RESUMABILITY).orElseThrow();

        assertAll(
                () -> assertFalse(evaluation.resume().measured(), "An option is no measured resume"),
                () -> assertTrue(seenArgv.stream().flatMap(List::stream).noneMatch(optionShaped::equals),
                        "No job's argument vector contains the option id"),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        RuntimeLogMessages.WARN.RESUME_SESSION_ID_REFUSED.resolveIdentifierString()),
                () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                        optionShaped.length() + " characters"),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, optionShaped));
    }

    @Test
    @DisplayName("starts the resume job at once when the draft chose no delay")
    void aZeroDelayStartsTheResumeAtOnce() {
        var gap = resumeGap(0);

        assertTrue(gap.compareTo(STAGE_SLICE) < 0, "The resume starts inside the stage's slice");
    }

    @Test
    @DisplayName("starts the resume job after a chosen non-default delay")
    void aChosenDelayStartsTheResumeAfterIt() {
        var gap = resumeGap(2);
        var minimum = Duration.ofSeconds(2).minus(DELAY_TOLERANCE);

        assertTrue(gap.compareTo(minimum) >= 0, "The resume waits at least the chosen delay");
    }

    /**
     * @param delaySeconds the draft's chosen delay
     * @return the gap between the first job's end and the resume job's start
     */
    private Duration resumeGap(int delaySeconds) {
        var holdEnded = new AtomicReference<Instant>();
        var resumeStarted = new AtomicReference<Instant>();
        var plan = ResumabilityStage.plan(harness(), new ResumabilityStage.Setup(true, true, delaySeconds));
        var evaluators = prerequisites();
        evaluators.put(VerificationStages.RESUMABILITY, plan.evaluator());
        StageRunner.run(StageRunRequest.builder()
                .stages(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH,
                        VerificationStages.RESUMABILITY))
                .consent(StageConsent.all())
                .workers(workers(task -> {
                    if (!VerificationStages.RESUMABILITY.equals(task.stage())) {
                        return job(StageJobOutcome.SUCCEEDED, words().next());
                    }
                    var canary = canaryOf(task);
                    var name = task.argv().getLast();
                    if (ResumabilityStage.HOLD_TASK.equals(name)) {
                        return job(StageJobOutcome.SUCCEEDED, "continued " + canary, SESSION_ID,
                                () -> holdEnded.set(Instant.now()));
                    }
                    if (ResumabilityStage.RESUME_TASK.equals(name)) {
                        resumeStarted.set(Instant.now());
                        return job(StageJobOutcome.SUCCEEDED, "continued " + canary, SESSION_ID);
                    }
                    return job(StageJobOutcome.FAILED, "refused");
                }))
                .tasks(tasks())
                .jobGroups(Map.of(VerificationStages.RESUMABILITY, plan.jobs()))
                .evaluators(Map.copyOf(evaluators))
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build());

        assertNotNull(holdEnded.get(), "The first job ended before the resume");
        assertNotNull(resumeStarted.get(), "The resume job started");
        return Duration.between(holdEnded.get(), resumeStarted.get());
    }

    private Map<String, StageTask> tasks() {
        return Map.of(
                VerificationStages.IDENTITY, task(VerificationStages.IDENTITY),
                VerificationStages.LAUNCH, task(VerificationStages.LAUNCH));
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
                .resumeArguments(List.of("--resume", StageHarness.SESSION_ID_PLACEHOLDER))
                .build();
    }

    private static StageTask task(String stage) {
        return new StageTask(stage, ConsentKind.SCAN_HARNESSES, Kind.VERSION, List.of("probe"), null, null);
    }

    private static Map<String, StageEvaluator> prerequisites() {
        var evaluators = new LinkedHashMap<String, StageEvaluator>();
        evaluators.put(VerificationStages.IDENTITY, observation -> evaluation(VerificationStages.IDENTITY));
        evaluators.put(VerificationStages.LAUNCH, observation -> evaluation(VerificationStages.LAUNCH));
        return evaluators;
    }

    private static StageEvaluation evaluation(String stage) {
        StageEvaluation evaluation = EasyMock.createMock(StageEvaluation.class);
        EasyMock.expect(evaluation.stage()).andReturn(stage).anyTimes();
        EasyMock.expect(evaluation.status()).andReturn(StageStatus.PASSED).anyTimes();
        EasyMock.replay(evaluation);
        return evaluation;
    }

    /** @return the run's canary, which the scripted worker reads out of the workspace it runs in */
    private static String canaryOf(StageTask task) {
        try {
            return Files.readString(task.workingDirectory().resolve(ProbeWorkspace.CANARY_FILE)).trim();
        } catch (IOException e) {
            throw new IllegalStateException(e);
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

    private static StageJob job(StageJobOutcome outcome, String output) {
        return job(outcome, output, null);
    }

    private static StageJob job(StageJobOutcome outcome, String output, @Nullable String sessionId) {
        return job(outcome, output, sessionId, null);
    }

    private static StageJob job(StageJobOutcome outcome, String output, @Nullable String sessionId,
            @Nullable Runnable onAwaitReturn) {
        StageJob job = EasyMock.createNiceMock(StageJob.class);
        EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class))).andAnswer(() -> {
            if (onAwaitReturn != null) {
                onAwaitReturn.run();
            }
            return outcome;
        });
        EasyMock.expect(job.output()).andReturn(output);
        if (sessionId != null) {
            EasyMock.expect(job.facts()).andReturn(StageFacts.builder().sessionId(sessionId).build()).anyTimes();
        }
        // A refused resume is a job that ran and failed with a non-zero exit; the scripted job reports one, so a job
        // that never started (no exit code) is never read as a refusal.
        EasyMock.expect(job.exitCode()).andReturn(outcome == StageJobOutcome.FAILED ? 1L : 0L).anyTimes();
        EasyMock.expect(job.endObserved()).andReturn(true).anyTimes();
        EasyMock.expect(job.cancel()).andReturn(true).anyTimes();
        EasyMock.replay(job);
        return job;
    }
}
