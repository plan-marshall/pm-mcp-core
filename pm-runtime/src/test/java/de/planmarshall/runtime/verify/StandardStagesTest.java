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
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.core.profile.stage.StageStatus;
import de.planmarshall.runtime.job.ProbeCandidate.Kind;

/**
 * The compiled list of the five process stages (PM-CLIENT-5, Harness Profiles § Profile Verification; ADR
 * runtime-worker/031): the task of every stage, its consent and probe kind, and the evaluator that reads the
 * {@link ProbeReport} block.
 * <p>
 * Contract literals that stay: the stage names, the compiled base task, the version, the activity kinds, the usage
 * figures and the report keys. The harness's path and the required version are generated.
 */
@EnableGeneratorController
@DisplayName("The compiled stage list")
class StandardStagesTest {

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
                        plans.stream().map(StagePlan::stage).toList(), "The stage table's order is kept"),
                () -> assertEquals(Kind.VERSION, plans.getFirst().task().probeKind(), "Identity runs a version probe"),
                () -> assertEquals(ConsentKind.SCAN_HARNESSES, plans.getFirst().task().consent(),
                        "The version probe needs the scan consent"),
                () -> assertNull(plans.get(1).task().probeKind(), "The launch stage runs a worker"),
                () -> assertEquals(ConsentKind.VERIFY_HARNESS_PROFILE, plans.get(1).task().consent(),
                        "A worker run needs the verification consent"),
                () -> assertEquals(StandardStages.BASE_TASK, plans.get(1).task().argv().getLast(),
                        "The worker runs the compiled base task"),
                () -> assertEquals(StandardStages.tasks(plans).size(), StandardStages.evaluators(plans).size(),
                        "Every task carries its evaluator"));
    }

    @Test
    @DisplayName("identity passes on the required version and fails on another")
    void identityReadsTheVersion() {
        var harness = harness();

        var matched = evaluate(harness, VerificationStages.IDENTITY, "[[pm-probe]]\nversion="
                + harness.requiredVersion() + "\n");
        var mismatched = evaluate(harness, VerificationStages.IDENTITY, "[[pm-probe]]\nversion=0.0.1\n");

        assertAll(
                () -> assertEquals(StageStatus.PASSED, matched.status(), "The required version passes"),
                () -> assertEquals(StageStatus.FAILED, mismatched.status(), "Another version fails"));
    }

    @Test
    @DisplayName("launch passes on a well-formed report and fails on a malformed one")
    void launchReadsTheReport() {
        var harness = harness();

        var passed = evaluate(harness, VerificationStages.LAUNCH,
                "[[pm-probe]]\nexit=0\nsigterm=exited\nrelay=none\n");
        var malformed = evaluate(harness, VerificationStages.LAUNCH, "[[pm-probe]]\nunknown=value\n");
        var absent = evaluate(harness, VerificationStages.LAUNCH, "no report");

        assertAll(
                () -> assertEquals(StageStatus.PASSED, passed.status(), "A clean report passes the stage"),
                () -> assertEquals(StageStatus.FAILED, malformed.status(), "A malformed report fails the stage"),
                () -> assertEquals(StageStatus.FAILED, absent.status(), "An absent report fails the stage"));
    }

    @Test
    @DisplayName("detection proposes the signal the worker saw")
    void detectionReadsTheSignals() {
        var harness = harness();
        var output = "[[pm-probe]]\nenv=" + harness.declaredSignals().iterator().next() + "\n";

        var evaluation = evaluate(harness, VerificationStages.DETECTION, output);

        assertAll(
                () -> assertEquals(StageStatus.PASSED, evaluation.status(), "The declared signal is added"),
                () -> assertEquals("added_for_commands_only", evaluation.code(), "The code names the proposal"));
    }

    @Test
    @DisplayName("events passes when the report names every declared kind")
    void eventsReadsTheKinds() {
        var harness = harness();
        var passed = evaluate(harness, VerificationStages.EVENTS,
                "[[pm-probe]]\nevent=text\nevent=tool_call\n");
        var failed = evaluate(harness, VerificationStages.EVENTS, "[[pm-probe]]\nevent=text\n");

        assertAll(
                () -> assertEquals(StageStatus.PASSED, passed.status(), "Every declared kind is reported"),
                () -> assertEquals(StageStatus.FAILED, failed.status(), "A missing kind fails the stage"));
    }

    @Test
    @DisplayName("usage passes only on present and agreeing figures")
    void usageReadsTheFigures() {
        var harness = harness();
        var passed = evaluate(harness, VerificationStages.USAGE,
                "[[pm-probe]]\npointer=resolved\nusage.input_tokens=12\nusage.output_tokens=34\n");
        var missing = evaluate(harness, VerificationStages.USAGE,
                "[[pm-probe]]\npointer=resolved\nusage.input_tokens=missing\nusage.output_tokens=34\n");
        var differs = evaluate(harness, VerificationStages.USAGE,
                "[[pm-probe]]\npointer=resolved\nusage.input_tokens=12\nusage.output_tokens=differs\n");

        assertAll(
                () -> assertEquals(StageStatus.PASSED, passed.status(), "The measured figures agree"),
                () -> assertEquals(StageStatus.FAILED, missing.status(), "A missing figure fails the stage"),
                () -> assertEquals(StageStatus.FAILED, differs.status(), "A differing figure fails the stage"),
                () -> assertFalse(evaluate(harness, VerificationStages.USAGE, "[[pm-probe]]\npointer=unresolved\n")
                        .passed(), "An unresolved pointer fails the stage"));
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
                () -> assertThrows(IllegalArgumentException.class,
                        () -> StageHarness.builder().executable(Path.of("relative"))
                                .requiredVersion("2.1.0").declaredEvents(Set.of("text")).build(),
                        "A relative executable is refused"));
    }

    private StageEvaluation evaluate(StageHarness harness, String stage, String output) {
        var evaluator = StandardStages.evaluators(StandardStages.plans(harness)).get(stage);
        var observation = StageObservation.builder()
                .stage(stage)
                .outcome(StageJobOutcome.SUCCEEDED)
                .output(output)
                .build();
        return evaluator.evaluate(observation);
    }

    private StageHarness harness() {
        return StageHarness.builder()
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
