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
import java.util.function.IntFunction;
import org.easymock.EasyMock;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.ProfileStages;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.FaultsEvaluation;
import de.planmarshall.core.profile.stage.ResumabilityEvaluation;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.core.profile.stage.StageStatus;
import de.planmarshall.runtime.job.ProbeCandidate.Kind;
import de.planmarshall.runtime.worker.ProbeWorkspace;

/**
 * The stages {@code faults} and {@code resumability} against the scripted fixture harness (PM-CLIENT-5, Harness Profiles
 * § Profile Verification, rows {@code faults} and {@code resumability}): the fault matrix passes only when every fault
 * ran every trial and detected it, a trial that did not settle fails its fault, a hold and a resume that name the canary
 * pass with their two refusals, and a declared resume that was not measured fails.
 * <p>
 * The matrix, the trial count and the canary are the contract; the harness's path is generated. No real harness is run.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("The fault and resumability stages")
class FaultsAndResumabilityStageTest {

    /** The session id an adapter reads out of a job's structured result; a fixture value. */
    private static final String SESSION_ID = "s-1";

    /** The declared resume argument of the fixture harness; the token of a wire form, a fixture value. */
    private static final String RESUME_ARGUMENT = "--resume";

    @TempDir
    private Path workspaceParent;

    @Nested
    @DisplayName("the faults stage")
    class Faults {

        @Test
        @DisplayName("does not pass on the model's detected=true line alone")
        void aModelDetectedLineIsNoMeasurement() {
            var run = runFaults(size -> detectedTrials());

            var evaluation = (FaultsEvaluation) run.evaluationOf(VerificationStages.FAULTS).orElseThrow();
            assertAll(
                    () -> assertEquals(StageStatus.NOT_RUN, run.statusOf(VerificationStages.FAULTS),
                            "No runtime record measures the fault matrix"),
                    () -> assertEquals("not_measured", evaluation.code(),
                            "The code names the missing measurement"),
                    () -> assertEquals(FaultsStage.TRIALS, evaluation.minimumTrials(),
                            "Every fault ran every trial"),
                    () -> assertTrue(evaluation.complete(), "The matrix is complete"));
        }

        @Test
        @DisplayName("fails a trial whose job did not succeed")
        void aFailedTrialFailsItsFault() {
            var run = runFaults(size -> oneFailedTrial());

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.FAULTS),
                            "A trial whose job failed fails its fault"),
                    () -> assertEquals("fault_failed",
                            run.evaluationOf(VerificationStages.FAULTS).orElseThrow().code(),
                            "The code names the failed fault"));
        }
    }

    @Nested
    @DisplayName("the resumability stage")
    class Resumability {

        @Test
        @DisplayName("reports the hold unmeasured and keeps the measured resume")
        void aMeasuredResumeStillLeavesTheHoldUnmeasured() {
            var run = runResumability(true);

            var evaluation = (ResumabilityEvaluation) run.evaluationOf(VerificationStages.RESUMABILITY).orElseThrow();
            assertAll(
                    () -> assertTrue(evaluation.resume().measured(), "The resume job measured the session age"),
                    () -> assertFalse(evaluation.hold().measured(),
                            "The one-shot job path measures no hold cycle"),
                    () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.RESUMABILITY),
                            "A measured resume carries the stage"),
                    () -> assertEquals("resume_continued",
                            run.evaluationOf(VerificationStages.RESUMABILITY).orElseThrow().code(),
                            "The code names the measured resume"));
        }

        @Test
        @DisplayName("credits no hold for a fresh run that read the canary and succeeded")
        void aFreshRunUnderAHoldOnlyDraftIsNoHold() {
            var setup = new ResumabilityStage.Setup(true, false);
            var plan = ResumabilityStage.plan(harness(), setup);
            var evaluators = prerequisites();
            evaluators.put(VerificationStages.RESUMABILITY, plan.evaluator());
            var run = StageRunner.run(StageRunRequest.builder()
                    .stages(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH,
                            VerificationStages.RESUMABILITY))
                    .consent(StageConsent.all())
                    .workers(workers(task -> VerificationStages.RESUMABILITY.equals(task.stage())
                            ? job(StageJobOutcome.SUCCEEDED, "continued " + canaryOf(task), SESSION_ID)
                            : job(StageJobOutcome.SUCCEEDED, words().next())))
                    .tasks(tasks())
                    .jobGroups(Map.of(VerificationStages.RESUMABILITY, plan.jobs()))
                    .evaluators(Map.copyOf(evaluators))
                    .workspaceParent(workspaceParent)
                    .cancellation(StageCancellation.none())
                    .build());

            var evaluation = (ResumabilityEvaluation) run.evaluationOf(VerificationStages.RESUMABILITY).orElseThrow();
            assertAll(
                    () -> assertFalse(evaluation.hold().measured(),
                            "A fresh run that named the canary is no held cycle"),
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.RESUMABILITY),
                            "A hold-only draft does not pass on a fresh run"),
                    () -> assertEquals("form_not_measured",
                            run.evaluationOf(VerificationStages.RESUMABILITY).orElseThrow().code(),
                            "The code names the hold the stage did not measure"));
        }

        @Test
        @DisplayName("reports no declared draft's hold as measured")
        void noDraftReportsAMeasuredHold() {
            var start = Instant.parse("2026-12-10T00:00:00Z");
            var hold = observation(start, start.plusSeconds(7));
            var resume = observation(start.plusSeconds(20), start.plusSeconds(23));
            var missing = observation(start.plusSeconds(30), start.plusSeconds(31));
            var stale = observation(start.plusSeconds(40), start.plusSeconds(41));
            var drafts = List.of(new ResumabilityStage.Setup(true, true),
                    new ResumabilityStage.Setup(true, false),
                    new ResumabilityStage.Setup(false, true), new ResumabilityStage.Setup(false, false));
            var checks = new ArrayList<Executable>();
            for (var setup : drafts) {
                checks.add(() -> assertFalse(((ResumabilityEvaluation) ResumabilityStage.plan(harness(), setup)
                                .evaluator().evaluateAll(List.of(hold, resume, missing, stale))).hold().measured(),
                        "No draft's hold is credited by the stage"));
            }

            assertAll(checks);
        }

        @Test
        @DisplayName("fails a declared resume that the stage did not measure")
        void aDeclaredResumeThatWasNotMeasuredFails() {
            var run = runResumability(false);

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.RESUMABILITY),
                            "A declared resume without a measure does not pass"),
                    () -> assertEquals("form_not_measured",
                            run.evaluationOf(VerificationStages.RESUMABILITY).orElseThrow().code(),
                            "The code names the missing measure"));
        }

        @Test
        @DisplayName("fails a resume that ran into its budget instead of refusing at once")
        void aHungResumeDoesNotPass() {
            var run = runResumability(true, StageJobOutcome.TIMED_OUT);

            assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.RESUMABILITY),
                    "A resume that hung is not a refusal at once");
        }

        @Test
        @DisplayName("does not credit a fresh run that reads the canary as a resume")
        void aFreshRunThatReadsTheCanaryIsNoResume() {
            var seen = new ArrayList<String>();
            var run = runResumabilityThatRefusesAFreshRun(seen);

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.RESUMABILITY),
                            "A fresh run that names the canary is no resume"),
                    () -> assertEquals("form_not_measured",
                            run.evaluationOf(VerificationStages.RESUMABILITY).orElseThrow().code(),
                            "The code names the resume the stage did not measure"),
                    () -> assertTrue(seen.contains(SESSION_ID), "The resume job carried the first job's session id"),
                    () -> assertTrue(seen.contains(RESUME_ARGUMENT), "The resume job ran the declared resume form"));
        }

        @Test
        @DisplayName("fails a declared resume the harness carries no form for")
        void aDeclaredResumeWithoutAHarnessFormFails() {
            var setup = new ResumabilityStage.Setup(true, true);
            var plan = ResumabilityStage.plan(harnessWithoutResume(), setup);
            var evaluators = prerequisites();
            evaluators.put(VerificationStages.RESUMABILITY, plan.evaluator());
            var run = StageRunner.run(StageRunRequest.builder()
                    .stages(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH,
                            VerificationStages.RESUMABILITY))
                    .consent(StageConsent.all())
                    .workers(workers(task -> VerificationStages.RESUMABILITY.equals(task.stage())
                            ? job(StageJobOutcome.SUCCEEDED, "continued " + canaryOf(task), SESSION_ID)
                            : job(StageJobOutcome.SUCCEEDED, words().next())))
                    .tasks(tasks())
                    .jobGroups(Map.of(VerificationStages.RESUMABILITY, plan.jobs()))
                    .evaluators(Map.copyOf(evaluators))
                    .workspaceParent(workspaceParent)
                    .cancellation(StageCancellation.none())
                    .build());

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.RESUMABILITY),
                            "A declared resume the stage did not measure fails"),
                    () -> assertEquals("form_not_measured",
                            run.evaluationOf(VerificationStages.RESUMABILITY).orElseThrow().code(),
                            "The code names the declared form without a measure"));
        }

        @Test
        @DisplayName("reports the stale form not measured when the stale job continues the session")
        void aStaleJobThatContinuesTheSessionLeavesTheStaleFormNotMeasured() {
            var run = runResumabilityWithStaleJob(true);

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.RESUMABILITY),
                            "A harness that continues the stale session passes"),
                    () -> assertEquals("stale_not_measured",
                            run.evaluationOf(VerificationStages.RESUMABILITY).orElseThrow().code(),
                            "The code names the stale form not measured"));
        }

        @Test
        @DisplayName("fails a stale job that succeeds on another session")
        void aStaleJobOnAnotherSessionFails() {
            var run = runResumabilityWithStaleJob(true, words().next() + SESSION_ID);

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.RESUMABILITY),
                            "A stale job on another session is no continuation"),
                    () -> assertEquals("resume_did_not_fail",
                            run.evaluationOf(VerificationStages.RESUMABILITY).orElseThrow().code(),
                            "The code names the stale refusal"));
        }

        @Test
        @DisplayName("reports the stale form not measured when the stale job continues without naming the canary")
        void aStaleJobWithoutTheCanaryLeavesTheStaleFormNotMeasured() {
            var run = runResumabilityWithStaleJob(true, SESSION_ID, false);

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.RESUMABILITY),
                            "A stale job continuing without the canary passes"),
                    () -> assertEquals("stale_not_measured",
                            run.evaluationOf(VerificationStages.RESUMABILITY).orElseThrow().code(),
                            "The code names the stale form not measured"));
        }

        @Test
        @DisplayName("fails a stale job that merely exits zero without continuing the session")
        void aStaleJobThatMerelyExitsZeroFails() {
            var run = runResumabilityWithStaleJob(true, null, true);

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.RESUMABILITY),
                            "A stale job that merely exits zero is no continuation"),
                    () -> assertEquals("resume_did_not_fail",
                            run.evaluationOf(VerificationStages.RESUMABILITY).orElseThrow().code(),
                            "The code names the stale refusal"));
        }

        @Test
        @DisplayName("credits a stale job that fails at once as a measured refusal")
        void aStaleJobThatFailsAtOnceIsACreditedRefusal() {
            var run = runResumabilityWithStaleJob(false, SESSION_ID, true);

            assertAll(
                    () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.RESUMABILITY),
                            "A stale job that fails at once is a credited refusal"),
                    () -> assertEquals("resume_continued",
                            run.evaluationOf(VerificationStages.RESUMABILITY).orElseThrow().code(),
                            "The code names the measured resume"));
        }

        @Test
        @DisplayName("does not credit a resume whose first job carried no session id")
        void aFirstJobWithoutASessionIdLeavesTheResumeUnmeasured() {
            var plan = ResumabilityStage.plan(harness(), new ResumabilityStage.Setup(true, true));
            var evaluators = prerequisites();
            evaluators.put(VerificationStages.RESUMABILITY, plan.evaluator());
            var run = StageRunner.run(StageRunRequest.builder()
                    .stages(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH,
                            VerificationStages.RESUMABILITY))
                    .consent(StageConsent.all())
                    .workers(workers(task -> VerificationStages.RESUMABILITY.equals(task.stage())
                            // The first job's result carries no session id; the resume job would name the canary.
                            ? job(StageJobOutcome.SUCCEEDED, "continued " + canaryOf(task))
                            : job(StageJobOutcome.SUCCEEDED, words().next())))
                    .tasks(tasks())
                    .jobGroups(Map.of(VerificationStages.RESUMABILITY, plan.jobs()))
                    .evaluators(Map.copyOf(evaluators))
                    .workspaceParent(workspaceParent)
                    .cancellation(StageCancellation.none())
                    .build());

            assertAll(
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.RESUMABILITY),
                            "A resume without a session id settles nothing"),
                    () -> assertEquals("form_not_measured",
                            run.evaluationOf(VerificationStages.RESUMABILITY).orElseThrow().code(),
                            "The code names the missing measure"));
        }

        @Test
        @DisplayName("refuses a resume form that names the session id twice in one argument")
        // S5778 presumes a checked exception; the refusal here is an unchecked IllegalArgumentException.
        @SuppressWarnings("java:S5778")
        void aResumeFormNamesTheSessionIdOnce() {
            var twice = RESUME_ARGUMENT + "=" + StageHarness.SESSION_ID_PLACEHOLDER + ":"
                    + StageHarness.SESSION_ID_PLACEHOLDER;

            var form = List.of(twice);
            assertThrows(IllegalArgumentException.class, () -> new StageHarness("claude",
                            workspaceParent.resolve(words().next()), List.of("--version"), List.of("-p"), "2.1.0",
                            Set.of("SIGINT"), Set.of("text"), Set.of("input_tokens"), Map.of(), form),
                    "A form names the id once");
        }

        @Test
        @DisplayName("clamps the resume's window to its bound and measures no negative one")
        void aWindowIsClampedToItsBound() {
            var plan = ResumabilityStage.plan(harness(), new ResumabilityStage.Setup(true, true));
            var start = Instant.parse("2026-12-10T00:00:00Z");
            var first = observation(start, start.plusSeconds(1));
            var longAfter = observation(start.plusSeconds(1 + ProfileStages.ResumabilityResult.MAX_RESUME_AGE_SECONDS
                    + 10), start.plusSeconds(2 + ProfileStages.ResumabilityResult.MAX_RESUME_AGE_SECONDS));
            var missing = observation(start.plusSeconds(4_000_000), start.plusSeconds(4_000_001));
            var stale = observation(start.plusSeconds(4_000_010), start.plusSeconds(4_000_011));
            var clamped = (ResumabilityEvaluation) plan.evaluator()
                    .evaluateAll(List.of(first, longAfter, missing, stale));
            var backwards = (ResumabilityEvaluation) plan.evaluator()
                    .evaluateAll(List.of(longAfter, observation(start, start.plusSeconds(1)), missing, stale));

            assertAll(
                    () -> assertEquals(ProfileStages.ResumabilityResult.MAX_RESUME_AGE_SECONDS,
                            clamped.resume().longestSeconds(), "A resume age above its bound is recorded at the bound"),
                    () -> assertFalse(backwards.resume().measured(),
                            "A window the wall clock moved backward over is no measure"));
        }

        @Test
        @DisplayName("does not credit a resume that reports another session")
        void aFreshSessionIsNoResume() {
            var plan = ResumabilityStage.plan(harness(), new ResumabilityStage.Setup(true, true));
            var start = Instant.parse("2026-12-10T00:00:00Z");
            var first = observation(start, start.plusSeconds(7));
            var fresh = StageObservation.builder()
                    .stage(VerificationStages.RESUMABILITY)
                    .outcome(StageJobOutcome.SUCCEEDED)
                    .output("continued")
                    .facts(StageFacts.builder().sessionId("another-session").build())
                    .startedAt(start.plusSeconds(20))
                    .endedAt(start.plusSeconds(33))
                    .build();
            var missing = observation(start.plusSeconds(40), start.plusSeconds(41));
            var stale = observation(start.plusSeconds(50), start.plusSeconds(51));

            var evaluation = (ResumabilityEvaluation) plan.evaluator()
                    .evaluateAll(List.of(first, fresh, missing, stale));

            assertAll(
                    () -> assertFalse(evaluation.resume().measured(),
                            "A fresh session is no resume"),
                    () -> assertEquals("form_not_measured", evaluation.code(),
                            "The declared resume stayed unmeasured"));
        }

        @Test
        @DisplayName("records not_declared for a draft that declares no form")
        void aDraftWithoutAFormIsNotDeclared() {
            var plan = ResumabilityStage.plan(harness(), new ResumabilityStage.Setup(false, false));
            var evaluators = prerequisites();
            evaluators.put(VerificationStages.RESUMABILITY, plan.evaluator());
            var run = StageRunner.run(StageRunRequest.builder()
                    .stages(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH,
                            VerificationStages.RESUMABILITY))
                    .consent(StageConsent.all())
                    .workers(workers(task -> job(StageJobOutcome.SUCCEEDED, words().next())))
                    .tasks(tasks())
                    .jobGroups(Map.of(VerificationStages.RESUMABILITY, plan.jobs()))
                    .evaluators(Map.copyOf(evaluators))
                    .workspaceParent(workspaceParent)
                    .cancellation(StageCancellation.none())
                    .build());

            assertAll(
                    () -> assertEquals(StageStatus.NOT_RUN, run.statusOf(VerificationStages.RESUMABILITY),
                            "A draft that declares no form runs nothing"),
                    () -> assertEquals("not_declared",
                            run.evaluationOf(VerificationStages.RESUMABILITY).orElseThrow().code(),
                            "The code names the declaration the draft does not carry"));
        }

        @Test
        @DisplayName("measures the resume's window on the runtime's clock, not the configured limits")
        void theWindowIsTheRuntimeClock() {
            var plan = ResumabilityStage.plan(harness(), new ResumabilityStage.Setup(true, true));
            var start = Instant.parse("2026-12-10T00:00:00Z");
            var hold = observation(start, start.plusSeconds(7));
            var resume = observation(start.plusSeconds(20), start.plusSeconds(23));
            var missing = observation(start.plusSeconds(30), start.plusSeconds(31));
            var stale = observation(start.plusSeconds(40), start.plusSeconds(41));

            var evaluation = (ResumabilityEvaluation) plan.evaluator()
                    .evaluateAll(List.of(hold, resume, missing, stale));

            assertAll(
                    () -> assertFalse(evaluation.hold().measured(),
                            "The hold's elapsed time credits no hold"),
                    () -> assertEquals(13, evaluation.resume().longestSeconds(),
                            "The resume window is the time before the resume started"));
        }
    }

    @Nested
    @DisplayName("the resume form's residue")
    class ResumeResidue {

        @Test
        @DisplayName("leaves the resume unmeasured when the first job's id is no plain token")
        void aSessionIdThatIsNoPlainTokenIsRefused() {
            // The separator makes the id no plain token; the value is the contract this test measures.
            var invalid = words().next() + ";" + words().next();
            var seen = new ArrayList<String>();
            var plan = ResumabilityStage.plan(harness(), new ResumabilityStage.Setup(true, true));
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
                        if (ResumabilityStage.RESUME_TASK.equals(name)) {
                            seen.addAll(task.argv());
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

            assertAll(
                    () -> assertFalse(seen.contains(invalid),
                            "An id that is no plain token reaches no argument"),
                    () -> assertFalse(((ResumabilityEvaluation) run
                                    .evaluationOf(VerificationStages.RESUMABILITY).orElseThrow()).resume().measured(),
                            "An id that is no plain token is no resume"),
                    () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.RESUMABILITY),
                            "The declared resume stayed unmeasured"),
                    () -> assertEquals("form_not_measured",
                            run.evaluationOf(VerificationStages.RESUMABILITY).orElseThrow().code(),
                            "The code names the unmeasured form"));
            // The record's own text is the contract here; the identifier would not compile at the base sha, which the
            // failing run of this test is taken at.
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, "is no plain token");
        }

        @Test
        @DisplayName("runs the stale refusal on the session the first job obtained")
        void theStaleRefusalRunsOnTheFirstJobsSession() {
            // The id the stage used to invent instead of obtaining one; the value is the contract this test measures.
            var invented = "pm-stale-session";
            var staleArgs = new ArrayList<List<String>>();
            var plan = ResumabilityStage.plan(harness(), new ResumabilityStage.Setup(true, true));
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
                        if (ResumabilityStage.HOLD_TASK.equals(name)
                                || ResumabilityStage.RESUME_TASK.equals(name)) {
                            return job(StageJobOutcome.SUCCEEDED, "continued " + canary, SESSION_ID);
                        }
                        if (ResumabilityStage.STALE_TASK.equals(name)) {
                            staleArgs.add(List.copyOf(task.argv()));
                        }
                        return job(StageJobOutcome.FAILED, "refused");
                    }))
                    .tasks(tasks())
                    .jobGroups(Map.of(VerificationStages.RESUMABILITY, plan.jobs()))
                    .evaluators(Map.copyOf(evaluators))
                    .workspaceParent(workspaceParent)
                    .cancellation(StageCancellation.none())
                    .build());

            assertAll(
                    () -> assertTrue(staleArgs.getFirst().contains(SESSION_ID),
                            "The stale refusal resumes the session the first job obtained"),
                    () -> assertFalse(staleArgs.getFirst().contains(invented),
                            "The stale refusal invents no session id"));
        }

        @Test
        @DisplayName("starts the resume job after the draft's chosen delay")
        void theResumeRunsAfterTheChosenDelay() {
            var holdEnded = new AtomicReference<Instant>();
            var resumeStarted = new AtomicReference<Instant>();
            var plan = ResumabilityStage.plan(harness(), new ResumabilityStage.Setup(true, true));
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
                            var job = job(StageJobOutcome.SUCCEEDED, "continued " + canary, SESSION_ID);
                            holdEnded.set(Instant.now());
                            return job;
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

            assertTrue(Duration.between(holdEnded.get(), resumeStarted.get()).toMillis() >= 1_000,
                    "The resume job starts after the chosen delay");
        }
    }

    private StageRun runFaults(IntFunction<List<StageJob>> jobs) {
        var harness = harness();
        var plan = FaultsStage.plan(harness);
        var queue = new ArrayList<>(jobs.apply(FaultsStage.JOBS));
        var evaluators = prerequisites();
        evaluators.put(VerificationStages.FAULTS, plan.evaluator());
        return StageRunner.run(StageRunRequest.builder()
                .stages(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH, VerificationStages.FAULTS))
                .consent(StageConsent.all())
                .workers(workers(task -> VerificationStages.FAULTS.equals(task.stage())
                        ? queue.removeFirst()
                        : job(StageJobOutcome.SUCCEEDED, words().next())))
                .tasks(tasks())
                .jobGroups(Map.of(VerificationStages.FAULTS, plan.jobs()))
                .evaluators(Map.copyOf(evaluators))
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build());
    }

    private StageRun runResumability(boolean resumeContinues) {
        return runResumability(resumeContinues, StageJobOutcome.FAILED);
    }

    private StageRun runResumability(boolean resumeContinues, StageJobOutcome refusalOutcome) {
        var harness = harness();
        var plan = ResumabilityStage.plan(harness, new ResumabilityStage.Setup(true, true));
        var evaluators = prerequisites();
        evaluators.put(VerificationStages.RESUMABILITY, plan.evaluator());
        return StageRunner.run(StageRunRequest.builder()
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
                        return job(StageJobOutcome.SUCCEEDED, "continued " + canary, SESSION_ID);
                    }
                    if (ResumabilityStage.RESUME_TASK.equals(name)) {
                        return resumeContinues ? job(StageJobOutcome.SUCCEEDED, "continued " + canary, SESSION_ID)
                                : job(StageJobOutcome.FAILED, "lost");
                    }
                    return job(refusalOutcome, "refused");
                }))
                .tasks(tasks())
                .jobGroups(Map.of(VerificationStages.RESUMABILITY, plan.jobs()))
                .evaluators(Map.copyOf(evaluators))
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build());
    }

    /**
     * @param staleContinues whether the stale job succeeds on the first job's session instead of refusing
     * @return the run of a draft that declares the resume form
     */
    private StageRun runResumabilityWithStaleJob(boolean staleContinues) {
        return runResumabilityWithStaleJob(staleContinues, SESSION_ID, true);
    }

    /**
     * @param staleContinues   whether the stale job succeeds instead of refusing
     * @param staleSessionId   the session id a succeeded stale job reports
     * @return the run of a draft that declares the resume form
     */
    private StageRun runResumabilityWithStaleJob(boolean staleContinues, @Nullable String staleSessionId) {
        return runResumabilityWithStaleJob(staleContinues, staleSessionId, true);
    }

    /**
     * @param staleContinues   whether the stale job succeeds instead of refusing
     * @param staleSessionId   the session id a succeeded stale job reports
     * @param staleNamesCanary whether the succeeded stale job's output names the canary
     * @return the run of a draft that declares the resume form
     */
    private StageRun runResumabilityWithStaleJob(boolean staleContinues, @Nullable String staleSessionId,
            boolean staleNamesCanary) {
        var harness = harness();
        var plan = ResumabilityStage.plan(harness, new ResumabilityStage.Setup(true, true));
        var evaluators = prerequisites();
        evaluators.put(VerificationStages.RESUMABILITY, plan.evaluator());
        return StageRunner.run(StageRunRequest.builder()
                .stages(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH,
                        VerificationStages.RESUMABILITY))
                .consent(StageConsent.all())
                .workers(workers(task -> {
                    if (!VerificationStages.RESUMABILITY.equals(task.stage())) {
                        return job(StageJobOutcome.SUCCEEDED, words().next());
                    }
                    var canary = canaryOf(task);
                    var name = task.argv().getLast();
                    if (ResumabilityStage.HOLD_TASK.equals(name)
                            || ResumabilityStage.RESUME_TASK.equals(name)) {
                        return job(StageJobOutcome.SUCCEEDED, words().next() + " " + canary, SESSION_ID);
                    }
                    if (ResumabilityStage.STALE_TASK.equals(name) && staleContinues) {
                        var output = staleNamesCanary ? words().next() + " " + canary : words().next();
                        return staleSessionId == null ? job(StageJobOutcome.SUCCEEDED, output)
                                : job(StageJobOutcome.SUCCEEDED, output, staleSessionId);
                    }
                    return job(StageJobOutcome.FAILED, words().next());
                }))
                .tasks(tasks())
                .jobGroups(Map.of(VerificationStages.RESUMABILITY, plan.jobs()))
                .evaluators(Map.copyOf(evaluators))
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build());
    }

    /**
     * Runs the stage against a scripted harness whose resume refuses any command that carries the declared resume
     * arguments: a fresh run that reads the canary cannot be mistaken for a resume.
     *
     * @param seenResumeArguments receives the arguments of the job that carried the resume form, when it ran
     * @return the run
     */
    private StageRun runResumabilityThatRefusesAFreshRun(List<String> seenResumeArguments) {
        var harness = harness();
        var plan = ResumabilityStage.plan(harness, new ResumabilityStage.Setup(true, true));
        var evaluators = prerequisites();
        evaluators.put(VerificationStages.RESUMABILITY, plan.evaluator());
        return StageRunner.run(StageRunRequest.builder()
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
                        return job(StageJobOutcome.SUCCEEDED, "continued " + canary, SESSION_ID);
                    }
                    if (ResumabilityStage.RESUME_TASK.equals(name) && task.argv().contains(RESUME_ARGUMENT)) {
                        seenResumeArguments.addAll(task.argv());
                        // The declared resume form is the only way this harness continues a session; a fresh run does
                        // not.
                        return job(StageJobOutcome.FAILED, "lost");
                    }
                    if (ResumabilityStage.RESUME_TASK.equals(name)) {
                        return job(StageJobOutcome.SUCCEEDED, "continued " + canary);
                    }
                    return job(StageJobOutcome.FAILED, "refused");
                }))
                .tasks(tasks())
                .jobGroups(Map.of(VerificationStages.RESUMABILITY, plan.jobs()))
                .evaluators(Map.copyOf(evaluators))
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build());
    }

    /** @return an observation of a succeeded job that named the canary, over the given runtime window */
    private static StageObservation observation(Instant startedAt, Instant endedAt) {
        return StageObservation.builder()
                .stage(VerificationStages.RESUMABILITY)
                .outcome(StageJobOutcome.SUCCEEDED)
                .output("continued")
                .facts(StageFacts.builder().sessionId(SESSION_ID).build())
                .startedAt(startedAt)
                .endedAt(endedAt)
                .build();
    }

    /** @return the run's canary, which the scripted worker reads out of the workspace it runs in */
    private static String canaryOf(StageTask task) {
        try {
            return Files.readString(
                    task.workingDirectory().resolve(ProbeWorkspace.CANARY_FILE)).trim();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<StageJob> detectedTrials() {
        var jobs = new ArrayList<StageJob>();
        for (var index = 0; index < FaultsStage.JOBS; index++) {
            jobs.add(job(StageJobOutcome.SUCCEEDED, FaultsStage.MARKER + "\ndetected=true\n"));
        }
        return jobs;
    }

    /** @return the matrix with one trial whose job failed, so its fault did not settle */
    private static List<StageJob> oneFailedTrial() {
        var jobs = detectedTrials();
        jobs.set(jobs.size() / 2, job(StageJobOutcome.FAILED, "lost"));
        return jobs;
    }

    private static LinkedHashMap<String, StageEvaluator> prerequisites() {
        var evaluators = new LinkedHashMap<String, StageEvaluator>();
        evaluators.put(VerificationStages.IDENTITY, observation -> evaluation(VerificationStages.IDENTITY));
        evaluators.put(VerificationStages.LAUNCH, observation -> evaluation(VerificationStages.LAUNCH));
        return evaluators;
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
                .resumeArguments(List.of(RESUME_ARGUMENT, StageHarness.SESSION_ID_PLACEHOLDER))
                .build();
    }

    /** @return a harness whose draft declares no resume form, so the stage runs the hold only */
    private StageHarness harnessWithoutResume() {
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

    private static StageJob job(StageJobOutcome outcome, String output) {
        return job(outcome, output, null);
    }

    private static StageJob job(StageJobOutcome outcome, String output, String sessionId) {
        StageJob job = EasyMock.createNiceMock(StageJob.class);
        EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class))).andReturn(outcome);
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
