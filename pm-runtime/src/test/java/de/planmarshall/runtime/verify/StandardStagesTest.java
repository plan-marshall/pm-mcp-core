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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.ProfileRefusal;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.core.profile.stage.StageStatus;
import de.planmarshall.runtime.job.ProbeCandidate.Kind;

/**
 * The compiled list of the five process stages (PM-CLIENT-5, Harness Profiles § Profile Verification; ADR
 * runtime-worker/031): the task of every stage, its consent and probe kind, and the evaluator that reads the version
 * probe's text or the {@link ProbeReport} block.
 * <p>
 * Contract literals that stay: the stage names, the compiled base task, the version, the activity kinds, the usage
 * figures and the report keys. The harness's path is generated.
 */
@EnableGeneratorController
@DisplayName("The compiled stage list")
class StandardStagesTest {

    private static final String HARNESS = "claude";

    @TempDir
    private Path directory;

    @Test
    @DisplayName("the five stages run with their task and consent")
    void fiveStagesRunWithTheirTask() {
        var harness = harness();

        var plans = StandardStages.plans(harness);

        assertAll(
                () -> assertEquals(List.of(VerificationStages.IDENTITY, VerificationStages.LAUNCH,
                                VerificationStages.DETECTION, VerificationStages.EVENTS, VerificationStages.USAGE),
                        plans.stream().map(StagePlan::stage).toList(), "The compiled list runs launch first"),
                () -> assertEquals(Kind.VERSION, plans.getFirst().task().probeKind(), "Identity runs a version probe"),
                () -> assertEquals(ConsentKind.VERIFY_HARNESS_PROFILE, plans.getFirst().task().consent(),
                        "The identity probe needs the verification consent"),
                () -> assertNull(plans.get(1).task().probeKind(), "The launch stage runs a worker"),
                () -> assertEquals(ConsentKind.VERIFY_HARNESS_PROFILE, plans.get(1).task().consent(),
                        "A worker run needs the verification consent"),
                () -> assertEquals(StandardStages.HELD_TASK, plans.get(1).task().argv().getLast(),
                        "The launch worker runs the held task"),
                () -> assertEquals(StandardStages.BASE_TASK, plans.get(2).task().argv().getLast(),
                        "A non-launch worker runs the task that ends on its own"),
                () -> assertTrue(StandardStages.BASE_TASK.contains(ProbeReport.MARKER),
                        "The base task asks for the report block"),
                () -> assertEquals(StandardStages.tasks(plans).size(), StandardStages.evaluators(plans).size(),
                        "Every task carries its evaluator"));
    }

    @Test
    @DisplayName("the compiled tasks name the block marker and no value the runtime measures")
    void baseTaskNamesTheVocabulary() {
        var base = StandardStages.BASE_TASK;
        var held = StandardStages.HELD_TASK;

        assertAll(
                () -> assertTrue(base.contains(ProbeReport.MARKER), "The base task names the block marker"),
                () -> assertTrue(held.contains(ProbeReport.MARKER), "The held task names the block marker"),
                () -> assertFalse(base.contains("keep running"), "The base task ends after its answer"),
                () -> assertTrue(held.contains("keep running"), "The held task waits for the stop"),
                () -> assertFalse(base.contains("exit="), "The task asks for no exit code"),
                () -> assertFalse(held.contains("sigterm="), "The task asks for no SIGTERM fact"),
                () -> assertFalse(base.contains("relay="), "The task asks for no relay fact"),
                () -> assertFalse(held.contains("pointer="), "The task asks for no pointer fact"),
                () -> assertFalse(base.contains("event="), "The task asks for no activity kind"),
                () -> assertFalse(held.contains("env="), "The task asks for no environment name"),
                () -> assertFalse(base.contains("usage."), "The task asks for no usage figure"));
    }

    @Test
    @DisplayName("identity passes on the required version and fails on another")
    void identityReadsTheVersion() {
        var harness = harness();

        var matched = evaluate(harness, VerificationStages.IDENTITY, HARNESS + " 2.1.0");
        var mismatched = evaluate(harness, VerificationStages.IDENTITY, HARNESS + " 0.0.1");
        var unreadable = evaluate(harness, VerificationStages.IDENTITY, "no version here");

        assertAll(
                () -> assertEquals(StageStatus.PASSED, matched.status(), "The required version passes"),
                () -> assertEquals(StageStatus.FAILED, mismatched.status(), "Another version fails"),
                () -> assertEquals(StageStatus.FAILED, unreadable.status(), "No version fails the stage"));
    }

    @Test
    @DisplayName("identity reads the harness's line, not another program's version")
    void identityReadsTheHarnessLine() {
        var harness = harness();
        var output = "warning: requires node >= 18.17.0\n" + HARNESS + " 2.1.0";

        var evaluation = evaluate(harness, VerificationStages.IDENTITY, output);

        assertEquals(StageStatus.PASSED, evaluation.status(), "The harness's own line wins");
    }

    @Test
    @DisplayName("launch passes on the runtime's measure and fails on the block alone")
    void launchReadsTheReport() {
        var harness = harness();
        var block = ProbeReport.MARKER + "\nexit=0\nsigterm=exited\nrelay=none\n";

        var measured = evaluate(harness, VerificationStages.LAUNCH, block, StageJobOutcome.SUCCEEDED, 0L, null,
                launchFacts(0L, true, false));
        var blockOnly = evaluate(harness, VerificationStages.LAUNCH, block, StageJobOutcome.SUCCEEDED, null, null,
                StageFacts.unmeasured());
        var malformed = evaluate(harness, VerificationStages.LAUNCH, ProbeReport.MARKER + "\nunknown=value\n",
                StageJobOutcome.SUCCEEDED, 0L, null, launchFacts(0L, true, false));
        var absent = evaluate(harness, VerificationStages.LAUNCH, "no report", StageJobOutcome.SUCCEEDED, null, null,
                StageFacts.unmeasured());

        assertAll(
                () -> assertEquals(StageStatus.PASSED, measured.status(), "The measured launch passes the stage"),
                () -> assertEquals(StageStatus.FAILED, blockOnly.status(),
                        "A block without the runtime's measure fails the stage"),
                () -> assertEquals(StageStatus.FAILED, malformed.status(), "A malformed report fails the stage"),
                () -> assertEquals(StageStatus.FAILED, absent.status(), "An absent report fails the stage"));
    }

    @Test
    @DisplayName("launch fails when the relay end alone was not measured")
    void launchWithoutRelayMeasureFails() {
        var harness = harness();
        // The runtime measured the result, the line format, the exit and the held wait, but not the relay end.
        var facts = StageFacts.builder()
                .resultParsed(true)
                .everyLineDeclaredFormat(true)
                .exitCode(0L)
                .sigtermExitedInHeldWait(true)
                .build();

        var evaluation = evaluate(harness, VerificationStages.LAUNCH,
                ProbeReport.MARKER + "\nexit=0\nsigterm=exited\nrelay=none\n", StageJobOutcome.SUCCEEDED, 0L, null,
                facts);

        assertEquals(StageStatus.FAILED, evaluation.status(),
                "An unmeasured relay end alone fails the launch");
    }

    @Test
    @DisplayName("launch prefers the runtime's exit code and signal over the block")
    void launchPrefersRuntimeFacts() {
        var harness = harness();
        var block = ProbeReport.MARKER + "\nexit=0\nsigterm=exited\nrelay=none\n";

        var failed = evaluate(harness, VerificationStages.LAUNCH, block, StageJobOutcome.SUCCEEDED, 7L, null,
                launchFacts(7L, true, false));
        var passed = evaluate(harness, VerificationStages.LAUNCH, block, StageJobOutcome.SUCCEEDED, null, "SIGTERM",
                launchFacts(null, true, false));

        assertAll(
                () -> assertEquals(StageStatus.FAILED, failed.status(), "The runtime's exit code decides"),
                () -> assertEquals("exit_nonzero", failed.code(), "The code names the exit code"),
                () -> assertEquals(StageStatus.PASSED, passed.status(), "The runtime's signal decides"));
    }

    @Test
    @DisplayName("launch reads the runtime's signal, not the block's claim")
    void launchReadsConflictingSignalFacts() {
        var harness = harness();
        var claimsRunning = ProbeReport.MARKER + "\nexit=0\nsigterm=running\nrelay=none\n";
        var claimsExited = ProbeReport.MARKER + "\nexit=0\nsigterm=exited\nrelay=none\n";

        var sigtermExited = evaluate(harness, VerificationStages.LAUNCH, claimsRunning, StageJobOutcome.SUCCEEDED, null,
                "SIGTERM", launchFacts(null, true, false));
        var sigkillClaimingExited = evaluate(harness, VerificationStages.LAUNCH, claimsExited,
                StageJobOutcome.SUCCEEDED, null, "SIGKILL", launchFacts(null, false, false));

        assertAll(
                () -> assertEquals(StageStatus.PASSED, sigtermExited.status(), "SIGTERM counts as a clean end"),
                () -> assertEquals(StageStatus.FAILED, sigkillClaimingExited.status(),
                        "SIGKILL contradicts the block's claim"));
    }

    @Test
    @DisplayName("a job that did not succeed fails its stage despite a clean block")
    void failedJobFailsTheStage() {
        var harness = harness();

        var evaluation = evaluate(harness, VerificationStages.LAUNCH,
                ProbeReport.MARKER + "\nexit=0\nsigterm=exited\nrelay=none\n", StageJobOutcome.TIMED_OUT, 0L, null,
                launchFacts(0L, true, false));

        assertEquals(StageStatus.FAILED, evaluation.status(), "A timed-out job fails its stage");
    }

    @Test
    @DisplayName("detection proposes the signal the runtime measured")
    void detectionReadsTheSignals() {
        var harness = harness();
        var declared = harness.declaredSignals().iterator().next();
        var block = ProbeReport.MARKER + "\nenv=" + declared + "\n";

        var measured = evaluate(harness, VerificationStages.DETECTION, block, StageJobOutcome.SUCCEEDED, null, null,
                StageFacts.builder().environmentNames(Set.of(declared)).build());
        var blockOnly = evaluate(harness, VerificationStages.DETECTION, block, StageJobOutcome.SUCCEEDED, null, null,
                StageFacts.unmeasured());

        assertAll(
                () -> assertEquals(StageStatus.PASSED, measured.status(), "The measured signal is added"),
                () -> assertEquals("added_for_commands_only", measured.code(), "The code names the proposal"),
                () -> assertEquals(StageStatus.FAILED, blockOnly.status(),
                        "A block without the runtime's measure fails the stage"));
    }

    @Test
    @DisplayName("events passes when the runtime read every declared kind")
    void eventsReadsTheKinds() {
        var harness = harness();
        var block = ProbeReport.MARKER + "\nevent=text\nevent=tool_call\n";

        var passed = evaluate(harness, VerificationStages.EVENTS, block, StageJobOutcome.SUCCEEDED, null, null,
                StageFacts.builder().eventKinds(Set.of("text", "tool_call")).build());
        var failed = evaluate(harness, VerificationStages.EVENTS, block, StageJobOutcome.SUCCEEDED, null, null,
                StageFacts.builder().eventKinds(Set.of("text")).build());
        var blockOnly = evaluate(harness, VerificationStages.EVENTS, block, StageJobOutcome.SUCCEEDED, null, null,
                StageFacts.unmeasured());

        assertAll(
                () -> assertEquals(StageStatus.PASSED, passed.status(), "Every declared kind is read"),
                () -> assertEquals(StageStatus.FAILED, failed.status(), "A missing kind fails the stage"),
                () -> assertEquals(StageStatus.FAILED, blockOnly.status(),
                        "A block without the runtime's measure fails the stage"));
    }

    @Test
    @DisplayName("usage passes only on figures the runtime measured")
    void usageReadsTheFigures() {
        var harness = harness();
        var block = ProbeReport.MARKER + "\npointer=resolved\nusage.input_tokens=12\nusage.output_tokens=34\n";
        var measured = StageFacts.builder().usageFigures(Map.of("input_tokens", "12", "output_tokens", "34"))
                .pointerResolved(true).build();

        var passed = evaluate(harness, VerificationStages.USAGE, block, StageJobOutcome.SUCCEEDED, null, null,
                measured);
        var missing = evaluate(harness, VerificationStages.USAGE, block, StageJobOutcome.SUCCEEDED, null, null,
                StageFacts.builder().usageFigures(Map.of("input_tokens", ProbeReport.MISSING, "output_tokens", "34"))
                        .pointerResolved(true).build());
        var differs = evaluate(harness, VerificationStages.USAGE, block, StageJobOutcome.SUCCEEDED, null, null,
                StageFacts.builder().usageFigures(Map.of("input_tokens", "12", "output_tokens", ProbeReport.DIFFERS))
                        .pointerResolved(true).build());
        var unresolved = evaluate(harness, VerificationStages.USAGE, block, StageJobOutcome.SUCCEEDED, null, null,
                StageFacts.builder().usageFigures(Map.of("input_tokens", "12", "output_tokens", "34"))
                        .pointerResolved(false).build());
        var blockOnly = evaluate(harness, VerificationStages.USAGE, block, StageJobOutcome.SUCCEEDED, null, null,
                StageFacts.unmeasured());

        assertAll(
                () -> assertEquals(StageStatus.PASSED, passed.status(), "The measured figures agree"),
                () -> assertEquals(StageStatus.FAILED, missing.status(), "A missing figure fails the stage"),
                () -> assertEquals(StageStatus.FAILED, differs.status(), "A differing figure fails the stage"),
                () -> assertEquals(StageStatus.FAILED, unresolved.status(), "An unresolved pointer fails the stage"),
                () -> assertEquals("pointer_unresolved", unresolved.code(), "The code names the pointer fix"),
                () -> assertEquals(StageStatus.FAILED, blockOnly.status(),
                        "A block without the runtime's measure fails the stage"));
    }

    @Test
    @DisplayName("a profile that declares no usage figure runs no usage stage")
    void emptyUsageFiguresRunNoUsageStage() {
        var harness = StageHarness.builder()
                .harnessId(HARNESS)
                .executable(directory.resolve(words().next()))
                .versionArguments(List.of("--version"))
                .headlessArguments(List.of("-p"))
                .requiredVersion("2.1.0")
                .declaredSignals(Set.of(words().next()))
                .declaredEvents(Set.of("text"))
                .usageFigures(Set.of())
                .build();

        var stages = StandardStages.plans(harness).stream().map(StagePlan::stage).toList();

        assertFalse(stages.contains(VerificationStages.USAGE), "A profile without figures settles no usage");
    }

    @Test
    @DisplayName("a plan whose task names another stage is refused")
    void planWithAnotherStageIsRefused() {
        var harness = harness();
        var task = StandardStages.plans(harness).getFirst().task();

        assertAll(
                () -> assertTrue(assertThrows(IllegalArgumentException.class,
                        () -> new StagePlan(VerificationStages.LAUNCH, task, observation -> null),
                        "A plan with another stage is refused")
                        .getMessage().contains(VerificationStages.LAUNCH), "The other stage is named"),
                () -> assertThrows(IllegalArgumentException.class, StandardStagesTest::relativeHarness,
                        "A relative executable is refused"));
    }

    static Stream<Arguments> malformedValues() {
        return Stream.of(
                Arguments.of(VerificationStages.DETECTION, "env="),
                Arguments.of(VerificationStages.DETECTION, "env=" + "a".repeat(65)),
                Arguments.of(VerificationStages.DETECTION, "env=signal\u0001name"),
                Arguments.of(VerificationStages.EVENTS, "event=bogus"));
    }

    @ParameterizedTest
    @MethodSource("malformedValues")
    @DisplayName("a malformed value fails the stage that reads it")
    void malformedValueFailsItsStage(String stage, String line) {
        var harness = harness();
        var facts = factsFor(harness, stage);

        var malformed = evaluate(harness, stage, ProbeReport.MARKER + "\n" + line + "\n", StageJobOutcome.SUCCEEDED,
                null, null, facts);
        var control = evaluate(harness, stage, ProbeReport.MARKER + "\nversion=2.1.0\n", StageJobOutcome.SUCCEEDED,
                null, null, facts);

        assertAll(
                () -> assertEquals(StageStatus.FAILED, malformed.status(), "The malformed report fails the stage"),
                () -> assertEquals(StageStatus.PASSED, control.status(), "The same facts pass on a valid report"));
    }

    private static StageFacts factsFor(StageHarness harness, String stage) {
        return VerificationStages.DETECTION.equals(stage)
                ? StageFacts.builder().environmentNames(harness.declaredSignals()).build()
                : StageFacts.builder().eventKinds(harness.declaredEvents()).build();
    }

    @Test
    @DisplayName("a profile whose declaration escapes the vocabulary is refused before a stage runs")
    void refusesProfileOutsideTheVocabulary() {
        var unknownKind = Set.of("bogus");
        var text = Set.of("text");
        // A valid range of 65 characters, so the length bound is what refuses it and not the grammar.
        var overLongRange = ">=1.0.0-" + "a".repeat(57);

        assertAll(
                () -> assertThrows(ProfileRefusal.class,
                        () -> harnessWith(unknownKind, "2.1.0"),
                        "An activity kind outside the vocabulary is refused"),
                () -> assertThrows(ProfileRefusal.class,
                        () -> harnessWith(text, "not-a-range"),
                        "A required version that is no range is refused"),
                () -> assertThrows(ProfileRefusal.class,
                        () -> harnessWith(text, ">=2.0.0\t<3.0.0"),
                        "A tab between comparators is refused"),
                () -> assertThrows(ProfileRefusal.class,
                        () -> harnessWith(text, overLongRange),
                        "A range over the profile's bound is refused"));
    }

    private StageHarness harnessWith(Set<String> declaredEvents, String requiredVersion) {
        return StageHarness.builder()
                .harnessId(HARNESS)
                .executable(directory.resolve(words().next()))
                .versionArguments(List.of("--version"))
                .headlessArguments(List.of("-p"))
                .requiredVersion(requiredVersion)
                .declaredSignals(Set.of(words().next()))
                .declaredEvents(declaredEvents)
                .usageFigures(Set.of("input_tokens"))
                .build();
    }

    private static StageHarness relativeHarness() {
        return StageHarness.builder().harnessId(HARNESS).executable(Path.of("relative"))
                .requiredVersion("2.1.0").declaredEvents(Set.of("text")).build();
    }

    private StageEvaluation evaluate(StageHarness harness, String stage, String output) {
        return evaluate(harness, stage, output, StageJobOutcome.SUCCEEDED, null, null, StageFacts.unmeasured());
    }

    private StageEvaluation evaluate(StageHarness harness, String stage, String output, StageJobOutcome outcome,
            Long exitCode, String signal, StageFacts facts) {
        var evaluator = StandardStages.evaluators(StandardStages.plans(harness)).get(stage);
        var observation = StageObservation.builder()
                .stage(stage)
                .outcome(outcome)
                .output(output)
                .exitCode(exitCode)
                .signal(signal)
                .facts(facts)
                .build();
        return evaluator.evaluate(observation);
    }

    private static StageFacts launchFacts(Long exitCode, boolean sigtermExited, boolean relayLeft) {
        return StageFacts.builder()
                .resultParsed(true)
                .everyLineDeclaredFormat(true)
                .exitCode(exitCode)
                .sigtermExitedInHeldWait(sigtermExited)
                .relayLeft(relayLeft)
                .build();
    }

    private StageHarness harness() {
        return StageHarness.builder()
                .harnessId(HARNESS)
                .executable(directory.resolve(words().next()))
                .versionArguments(List.of("--version"))
                .headlessArguments(List.of("-p"))
                .requiredVersion("2.1.0")
                .declaredSignals(Set.of(words().next()))
                .declaredEvents(Set.of("text", "tool_call"))
                .usageFigures(Set.of("input_tokens", "output_tokens"))
                .build();
    }
}
