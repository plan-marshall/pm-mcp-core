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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.core.profile.stage.StageStatus;
import de.planmarshall.runtime.job.ProbeCandidate;
import de.planmarshall.runtime.worker.ProbeWorkspace;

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

    private static final String HARNESS = "claude";

    @TempDir
    private Path workspaceParent;

    @Test
    @DisplayName("runs every stage in the order of the stage table")
    void runsInOrder() {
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
    void failedPrerequisiteLeavesDependantsNotRun() {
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
    void cancelledRunCancelsTheRunningJob() {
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
    @DisplayName("a cancelled run whose worker does not settle keeps its probe workspace")
    void aCancelledRunWhoseWorkerDoesNotSettleKeepsItsWorkspace() throws Exception {
        var cancelled = new AtomicBoolean();
        StageJob job = EasyMock.createNiceMock(StageJob.class);
        EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class)))
                .andReturn(StageJobOutcome.CANCELLED);
        EasyMock.expect(job.cancel()).andReturn(false);
        EasyMock.replay(job);
        var workers = workers(task -> {
            cancelled.set(true);
            return job;
        });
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

        try (var entries = Files.list(workspaceParent)) {
            assertAll(
                    () -> assertEquals(StageStatus.NOT_RUN, run.statusOf(VerificationStages.IDENTITY),
                            "The unsettled stage is recorded not run"),
                    () -> assertEquals(2, entries.count(),
                            "The unsettled worker keeps its workspace and outside path"),
                    () -> assertTrue(run.retained().isPresent(), "The run hands the kept workspace to the caller"),
                    () -> assertTrue(run.notRunReasonOf(VerificationStages.IDENTITY)
                                    .filter(reason -> reason.contains(VerificationStages.IDENTITY)).isPresent(),
                            "The not-run reason names the unsettled worker"));
        }
    }

    @Test
    @DisplayName("a worker whose end was not observed is not run, even when the cancel settles")
    void anUnobservedEndWithASettledCancelRemovesTheWorkspace() throws Exception {
        StageJob job = EasyMock.createNiceMock(StageJob.class);
        EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class))).andReturn(StageJobOutcome.FAILED);
        EasyMock.expect(job.endObserved()).andReturn(false);
        EasyMock.expect(job.cancel()).andReturn(true);
        EasyMock.replay(job);

        var run = StageRunner.run(request(List.of(VerificationStages.IDENTITY), StageConsent.all(),
                workers(task -> job)));

        try (var entries = Files.list(workspaceParent)) {
            assertAll(
                    () -> assertEquals(StageStatus.NOT_RUN, run.statusOf(VerificationStages.IDENTITY),
                            "A worker whose end was not observed is not run"),
                    () -> assertTrue(run.notRunReasonOf(VerificationStages.IDENTITY)
                                    .filter(reason -> reason.contains(VerificationStages.IDENTITY)).isPresent(),
                            "The not-run reason names the unobserved worker"),
                    () -> assertEquals(0, entries.count(), "A settled cancel removes the workspace"));
        }
    }

    @Test
    @DisplayName("a throwing wait whose cancel leaves the worker unsettled names the retained workspace")
    void aThrowingWaitWithAnUnsettledCancelNamesTheRetainedWorkspace() throws Exception {
        StageJob job = EasyMock.createNiceMock(StageJob.class);
        EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class)))
                .andThrow(new IllegalStateException("the wait failed"));
        EasyMock.expect(job.cancel()).andReturn(false);
        EasyMock.expect(job.endObserved()).andReturn(false).anyTimes();
        EasyMock.replay(job);

        var request = request(List.of(VerificationStages.IDENTITY), StageConsent.all(), workers(task -> job));
        var thrown = assertThrows(IllegalStateException.class, () -> StageRunner.run(request),
                "The wait's failure leaves the run");

        try (var entries = Files.list(workspaceParent)) {
            assertAll(
                    () -> assertEquals("the wait failed", thrown.getMessage(), "The wait's failure is reported"),
                    () -> assertTrue(Arrays.stream(thrown.getSuppressed())
                                    .anyMatch(suppressed -> suppressed.getMessage() != null
                                            && suppressed.getMessage().contains("retained")),
                            "The retained workspace is named on the failure"),
                    () -> assertEquals(2, entries.count(), "The unsettled worker keeps its workspace"));
        }
    }

    @Test
    @DisplayName("a refused consent starts no stage job")
    void refusedConsentStartsNothing() {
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
    @DisplayName("a consent withdrawn between two jobs stops the next start")
    void aConsentWithdrawnBetweenJobsStopsTheNextStart() {
        // The preflight asks once per job and each start asks again: the first three answers are granted, so the first
        // job starts, and the fourth refuses the second job's start.
        var grants = new AtomicInteger();
        StageConsent consent = EasyMock.createMock(StageConsent.class);
        EasyMock.expect(consent.granted(EasyMock.anyObject(ConsentKind.class)))
                .andAnswer(() -> grants.getAndIncrement() < 3).anyTimes();
        EasyMock.replay(consent);
        var started = new ArrayList<StageTask>();
        var workers = workers(task -> {
            started.add(task);
            return job(StageJobOutcome.SUCCEEDED, words().next());
        });
        var task = new StageTask(VerificationStages.IDENTITY, ConsentKind.SCAN_HARNESSES, null, List.of("probe"), null,
                null);
        var request = StageRunRequest.builder()
                .stages(List.of(VerificationStages.IDENTITY))
                .consent(consent)
                .workers(workers)
                .tasks(Map.of())
                .jobGroups(Map.of(VerificationStages.IDENTITY, new StageJobGroup(List.of(task, task), 1, null)))
                .evaluators(evaluators(List.of(VerificationStages.IDENTITY), VerificationStages.PASSED))
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build();

        var run = StageRunner.run(request);

        assertAll(
                () -> assertEquals(1, started.size(), "Only the first job was started"),
                () -> assertEquals(StageStatus.NOT_RUN, run.statusOf(VerificationStages.IDENTITY),
                        "The stage whose second consent was refused is not run"),
                () -> assertTrue(run.evaluations().isEmpty(), "A stage with an unstarted job is not evaluated"));
    }

    @Test
    @DisplayName("a timed-out probe is not started a second time")
    void timedOutProbeIsNotRetried() {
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

    static Stream<String> malformedReports() {
        return Stream.of("env=", "env=" + "a".repeat(65), "env=signal\u0001name", "event=bogus");
    }

    @ParameterizedTest
    @MethodSource("malformedReports")
    @DisplayName("a malformed report fails events, an unvalidated fact fails detection, and the run completes")
    void malformedReportFailsItsStageAndTheRunCompletes(String reportLine) {
        var harness = fixtureHarness();
        var plans = StandardStages.plans(harness);
        var workers = workers(task -> switch (task.stage()) {
            case VerificationStages.IDENTITY -> job(StageJobOutcome.SUCCEEDED, HARNESS + " 2.1.0");
            case VerificationStages.LAUNCH -> job(StageJobOutcome.SUCCEEDED,
                    ProbeReport.MARKER + "\nversion=2.1.0\n", measuredLaunchFacts());
            // A readable report with an unvalidated fact: the constructor threw on the value at the head, before
            // StageFacts validated it.
            case VerificationStages.DETECTION -> job(StageJobOutcome.SUCCEEDED,
                    ProbeReport.MARKER + "\nversion=2.1.0\n", unvalidatedFacts());
            case VerificationStages.EVENTS -> job(StageJobOutcome.SUCCEEDED,
                    ProbeReport.MARKER + "\n" + reportLine + "\n", StageFacts.builder().eventKinds(Set.of("text")).build());
            default -> job(StageJobOutcome.SUCCEEDED, ProbeReport.MARKER + "\n" + reportLine + "\n");
        });
        var request = StageRunRequest.builder()
                .stages(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH,
                        VerificationStages.DETECTION, VerificationStages.EVENTS))
                .consent(StageConsent.all())
                .workers(workers)
                .tasks(StandardStages.tasks(plans))
                .evaluators(StandardStages.evaluators(plans))
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build();

        var run = StageRunner.run(request);

        assertAll(
                () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.IDENTITY),
                        "The run evaluates the stage before the malformed report"),
                () -> assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.LAUNCH),
                        "The launch reads its own well-formed report"),
                () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.DETECTION),
                        "The unvalidated fact fails detection without ending the run"),
                () -> assertEquals(StageStatus.FAILED, run.statusOf(VerificationStages.EVENTS),
                        "The malformed report fails the events stage that reads it"),
                () -> assertEquals(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH,
                                VerificationStages.DETECTION, VerificationStages.EVENTS), run.ranStages(),
                        "The run completes with its stages recorded"));
        EasyMock.verify(workers);
    }

    /** A facts value the old evaluator constructed from, before PLAN-V2-270 validated it in {@code StageFacts}. */
    private static StageFacts unvalidatedFacts() {
        return StageFacts.builder().environmentNames(Set.of("a".repeat(StageFacts.MAX_NAME + 1))).build();
    }

    @Test
    @DisplayName("a well-formed report passes on the measured facts")
    void wellFormedReportWithMeasuredFactsPasses() {
        var harness = fixtureHarness();
        var plans = StandardStages.plans(harness);
        var workers = workers(task -> job(StageJobOutcome.SUCCEEDED,
                VerificationStages.IDENTITY.equals(task.stage())
                        ? HARNESS + " 2.1.0"
                        : ProbeReport.MARKER + "\nversion=2.1.0\n",
                measuredLaunchFacts()));
        var request = StageRunRequest.builder()
                .stages(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH))
                .consent(StageConsent.all())
                .workers(workers)
                .tasks(StandardStages.tasks(plans))
                .evaluators(StandardStages.evaluators(plans))
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build();

        var run = StageRunner.run(request);

        assertEquals(StageStatus.PASSED, run.statusOf(VerificationStages.LAUNCH),
                "The measured facts pass on a well-formed report");
    }

    private static StageFacts measuredLaunchFacts() {
        return StageFacts.builder()
                .exitCode(0L)
                .resultParsed(true)
                .everyLineDeclaredFormat(true)
                .sigtermExitedInHeldWait(true)
                .relayLeft(false)
                .build();
    }

    @Test
    @DisplayName("a throwing wait cancels the job and leaves no workspace")
    void throwingWaitCancelsTheJob() {
        StageJob job = EasyMock.createNiceMock(StageJob.class);
        EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class)))
                .andThrow(new IllegalStateException("the wait failed"));
        EasyMock.expect(job.cancel()).andReturn(true);
        EasyMock.replay(job);

        var request = request(List.of(VerificationStages.IDENTITY), StageConsent.all(), workers(task -> job));

        assertAll(
                () -> assertThrows(IllegalStateException.class, () -> StageRunner.run(request),
                        "The failed wait reaches the caller"),
                () -> EasyMock.verify(job),
                () -> assertEquals(0, entries(workspaceParent), "A throwing wait leaves no workspace"));
    }

    @Test
    @DisplayName("a throwing output read cancels the job and leaves no workspace")
    void throwingOutputReadCancelsTheJob() {
        StageJob job = EasyMock.createNiceMock(StageJob.class);
        EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class))).andReturn(StageJobOutcome.SUCCEEDED);
        EasyMock.expect(job.endObserved()).andReturn(true).anyTimes();
        EasyMock.expect(job.output()).andThrow(new IllegalStateException("the output is lost"));
        EasyMock.expect(job.cancel()).andReturn(true);
        EasyMock.replay(job);

        var request = request(List.of(VerificationStages.IDENTITY), StageConsent.all(), workers(task -> job));

        assertAll(
                () -> assertThrows(IllegalStateException.class, () -> StageRunner.run(request),
                        "The failed output read reaches the caller"),
                () -> EasyMock.verify(job),
                () -> assertEquals(0, entries(workspaceParent), "A throwing output read leaves no workspace"));
    }

    @Test
    @DisplayName("a throwing workspace observation cancels the job and leaves no workspace")
    void throwingObservationCancelsTheJob() {
        StageJob job = EasyMock.createNiceMock(StageJob.class);
        EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class))).andReturn(StageJobOutcome.SUCCEEDED);
        EasyMock.expect(job.endObserved()).andReturn(true).anyTimes();
        EasyMock.expect(job.output()).andReturn(words().next());
        EasyMock.expect(job.cancel()).andReturn(true);
        EasyMock.replay(job);
        var workers = workers(task -> {
            deleteOutsideReadPaths();
            return job;
        });

        var request = request(List.of(VerificationStages.IDENTITY), StageConsent.all(), workers);

        assertAll(
                () -> assertThrows(UncheckedIOException.class, () -> StageRunner.run(request),
                        "The unreadable outside path reaches the caller"),
                () -> EasyMock.verify(job),
                () -> assertEquals(0, entries(workspaceParent), "A throwing observation leaves no workspace"));
    }

    @Test
    @DisplayName("a cleanup failure is suppressed onto a checked observation failure")
    void aCleanupFailureDoesNotReplaceACheckedFailure() {
        StageJob job = EasyMock.createNiceMock(StageJob.class);
        EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class))).andReturn(StageJobOutcome.SUCCEEDED);
        EasyMock.expect(job.endObserved()).andReturn(true).anyTimes();
        EasyMock.expect(job.output()).andReturn(words().next());
        job.cancel();
        EasyMock.expectLastCall().andThrow(new IllegalStateException("the cancel failed"));
        EasyMock.replay(job);
        var workers = workers(task -> {
            deleteOutsideReadPaths();
            return job;
        });
        var runRequest = request(List.of(VerificationStages.IDENTITY), StageConsent.all(), workers);

        var thrown = assertThrows(UncheckedIOException.class, () -> StageRunner.run(runRequest),
                "The unreadable outside path reaches the caller");

        var cause = thrown.getCause();
        assertAll(
                () -> assertInstanceOf(IOException.class, cause, "The checked failure is the cause"),
                () -> assertTrue(Arrays.stream(cause.getSuppressed())
                                .anyMatch(suppressed -> "the cancel failed".equals(suppressed.getMessage())),
                        "The cleanup failure is suppressed onto the checked failure"),
                () -> assertEquals(0, entries(workspaceParent), "The workspace is removed"));
    }

    @Test
    @DisplayName("a job that cannot start leaves no workspace")
    void failedStartLeavesNoWorkspace() {
        StageWorkers workers = EasyMock.createMock(StageWorkers.class);
        try {
            EasyMock.expect(workers.start(EasyMock.anyObject(StageTask.class)))
                    .andThrow(new IOException("the job cannot start"));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        EasyMock.replay(workers);

        var request = request(List.of(VerificationStages.IDENTITY), StageConsent.all(), workers);

        assertAll(
                () -> assertThrows(UncheckedIOException.class, () -> StageRunner.run(request),
                        "A start failure reaches the caller"),
                () -> assertEquals(0, entries(workspaceParent), "A failed start leaves no workspace"));
    }

    private void deleteOutsideReadPaths() throws IOException {
        try (var paths = Files.list(workspaceParent)) {
            for (var path : paths.filter(candidate -> candidate.getFileName().toString()
                    .startsWith(ProbeWorkspace.OUTSIDE_DIRECTORY_PREFIX)).toList()) {
                deleteTree(path);
            }
        }
    }

    private static void deleteTree(Path path) throws IOException {
        try (var paths = Files.walk(path)) {
            for (var candidate : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(candidate);
            }
        }
    }

    private static long entries(Path directory) throws IOException {
        try (var paths = Files.list(directory)) {
            return paths.count();
        }
    }

    private StageHarness fixtureHarness() {
        return StageHarness.builder()
                .harnessId(HARNESS)
                .executable(workspaceParent.resolve(HARNESS))
                .versionArguments(List.of("--version"))
                .headlessArguments(List.of("-p"))
                .requiredVersion("2.1.0")
                .declaredSignals(Set.of("PM_TEST_SIGNAL"))
                .declaredEvents(Set.of("text"))
                .usageFigures(Set.of("input_tokens"))
                .build();
    }

    @Test
    @DisplayName("rejects an invalid task and a relative directory, and lets a probe name no directory")
    void rejectsAnInvalidTask() {
        var argv = List.of("probe");
        var relative = Path.of("relative");
        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new StageTask("no_such_stage", ConsentKind.SCAN_HARNESSES, null, argv, workspaceParent,
                                null),
                        "A name outside the stage table is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new StageTask(VerificationStages.IDENTITY, ConsentKind.SCAN_HARNESSES, null, List.of(),
                                workspaceParent, null),
                        "A task without a program is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new StageTask(VerificationStages.IDENTITY, ConsentKind.SCAN_HARNESSES, null, argv, relative,
                                null),
                        "A relative working directory is refused"),
                () -> assertTrue(new StageTask(VerificationStages.IDENTITY, ConsentKind.SCAN_HARNESSES,
                        ProbeCandidate.Kind.VERSION, argv, null, null).probe(),
                        "The probe adapter owns the probe's directory"));
    }

    @Test
    @DisplayName("a stage whose evaluator the request does not name is not run")
    void missingEvaluatorLeavesTheStageNotRun() {
        StageWorkers workers = EasyMock.createMock(StageWorkers.class);
        EasyMock.replay(workers);
        var request = StageRunRequest.builder()
                .stages(List.of(VerificationStages.IDENTITY))
                .consent(StageConsent.all())
                .workers(workers)
                .tasks(tasks(List.of(VerificationStages.IDENTITY)))
                .evaluators(Map.of())
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build();

        var run = StageRunner.run(request);

        assertAll(
                () -> assertEquals(StageStatus.NOT_RUN, run.statusOf(VerificationStages.IDENTITY),
                        "A missing evaluator leaves its stage not run"),
                () -> assertTrue(run.evaluations().isEmpty(), "A stage without its evaluator is not evaluated"));
        EasyMock.verify(workers);
    }

    @Test
    @DisplayName("a worker task is bound to the run's probe workspace")
    void workerTaskIsBoundToTheWorkspace() {
        var started = new ArrayList<StageTask>();
        var existedDuringStart = new AtomicBoolean();
        var workers = workers(task -> {
            started.add(task);
            existedDuringStart.set(Files.isDirectory(task.workingDirectory()));
            return job(StageJobOutcome.SUCCEEDED, words().next());
        });
        var elsewhere = workspaceParent.resolve(words().next());
        var workerTask = new StageTask(VerificationStages.IDENTITY, ConsentKind.SCAN_HARNESSES, null, List.of("probe"),
                elsewhere, null);
        var request = StageRunRequest.builder()
                .stages(List.of(VerificationStages.IDENTITY))
                .consent(StageConsent.all())
                .workers(workers)
                .tasks(Map.of(VerificationStages.IDENTITY, workerTask))
                .evaluators(evaluators(List.of(VerificationStages.IDENTITY), VerificationStages.PASSED))
                .workspaceParent(workspaceParent)
                .cancellation(StageCancellation.none())
                .build();

        StageRunner.run(request);

        assertAll(
                () -> assertEquals(workspaceParent.toAbsolutePath(), started.getFirst().workingDirectory().getParent(),
                        "The runner rebinds the worker under the workspace parent"),
                () -> assertNotEquals(elsewhere.toAbsolutePath(), started.getFirst().workingDirectory(),
                        "The worker does not keep its own directory"),
                () -> assertTrue(existedDuringStart.get(), "The worker ran in an existing workspace directory"));
    }

    @Test
    @DisplayName("reports the status and the evaluation of a stage of the run")
    void reportsStatusAndEvaluation() {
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

    @Test
    @DisplayName("a throwing cancel does not mask the failure that ended the wait")
    void aThrowingCancelDoesNotMaskTheOriginalFailure() {
        var failure = "the wait failed";
        var cancelFailure = "the cancel failed";
        StageJob job = EasyMock.createMock(StageJob.class);
        EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class)))
                .andThrow(new IllegalStateException(failure));
        job.cancel();
        EasyMock.expectLastCall().andThrow(new IllegalStateException(cancelFailure));
        EasyMock.expect(job.endObserved()).andReturn(true);
        EasyMock.replay(job);
        StageWorkers workers = EasyMock.createMock(StageWorkers.class);
        try {
            EasyMock.expect(workers.start(EasyMock.anyObject(StageTask.class))).andReturn(job);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        EasyMock.replay(workers);

        var request = request(List.of(VerificationStages.IDENTITY), StageConsent.all(), workers);
        var thrown = assertThrows(IllegalStateException.class, () -> StageRunner.run(request),
                "The wait's failure leaves the run");

        assertAll(
                () -> assertEquals(failure, thrown.getMessage(), "The wait's failure is the one reported"),
                () -> assertEquals(1, thrown.getSuppressed().length, "The cancel failure is attached once"),
                () -> assertEquals(cancelFailure, thrown.getSuppressed()[0].getMessage(),
                        "The suppressed failure is the cancel's"));
    }

    @Test
    @DisplayName("a cancel that throws the wait's own failure instance does not self-suppress")
    void aThrowingCancelWithTheSameFailureInstanceDoesNotSelfSuppress() {
        var failure = new IllegalStateException(words().next());
        StageJob job = EasyMock.createMock(StageJob.class);
        EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class))).andThrow(failure);
        job.cancel();
        EasyMock.expectLastCall().andThrow(failure);
        EasyMock.expect(job.endObserved()).andReturn(true);
        EasyMock.replay(job);
        StageWorkers workers = EasyMock.createMock(StageWorkers.class);
        try {
            EasyMock.expect(workers.start(EasyMock.anyObject(StageTask.class))).andReturn(job);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        EasyMock.replay(workers);
        var request = request(List.of(VerificationStages.IDENTITY), StageConsent.all(), workers);

        var thrown = assertThrows(IllegalStateException.class, () -> StageRunner.run(request),
                "The wait's failure leaves the run");

        assertAll(
                () -> assertSame(failure, thrown, "The wait's own failure instance is reported"),
                () -> assertEquals(0, thrown.getSuppressed().length,
                        "The same instance is never added to itself as suppressed"));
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
        EasyMock.expect(job.endObserved()).andReturn(true).anyTimes();
        EasyMock.expect(job.cancel()).andReturn(true).anyTimes();
        EasyMock.replay(job);
        return job;
    }

    private static StageJob job(StageJobOutcome outcome, String output, StageFacts facts) {
        StageJob job = EasyMock.createNiceMock(StageJob.class);
        EasyMock.expect(job.await(EasyMock.anyObject(StageCancellation.class))).andReturn(outcome);
        EasyMock.expect(job.output()).andReturn(output);
        EasyMock.expect(job.facts()).andReturn(facts).anyTimes();
        EasyMock.expect(job.endObserved()).andReturn(true).anyTimes();
        EasyMock.expect(job.cancel()).andReturn(true).anyTimes();
        EasyMock.replay(job);
        return job;
    }

    @FunctionalInterface
    private interface Answer {

        StageJob jobFor(StageTask task) throws IOException;
    }
}
