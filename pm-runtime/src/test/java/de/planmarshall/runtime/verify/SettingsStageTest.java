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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.SettingsEvaluation;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.core.profile.stage.StageStatus;

/**
 * The settings stage (PM-CLIENT-5, Harness Profiles § Inline Settings; PM-WATCH-CLIENT-17): the compiled task, the per-key
 * report with its matched control, and the measured timeout the observation carries.
 * <p>
 * Contract literals that stay: the settings block's marker and keys, the closed values of the effect and the control, and
 * the outcome codes. The key and the harness's path are generated.
 */
@EnableGeneratorController
@DisplayName("The settings stage")
class SettingsStageTest {

    @TempDir
    private Path directory;

    @Test
    @DisplayName("the stage runs the compiled settings task with the verification consent")
    void stageRunsTheCompiledTask() {
        var key = words().next();

        var plan = SettingsStage.plan(harness(), List.of(key));

        assertAll(
                () -> assertEquals(VerificationStages.SETTINGS, plan.stage(), "The plan names the settings stage"),
                () -> assertNull(plan.task().probeKind(), "The stage runs a worker"),
                () -> assertEquals(ConsentKind.VERIFY_HARNESS_PROFILE, plan.task().consent(),
                        "A worker run needs the verification consent"),
                () -> assertEquals(SettingsStage.SETTINGS_TASK, plan.task().argv().getLast(),
                        "The worker runs the compiled settings task"));
    }

    @Test
    @DisplayName("a key with its effect and its control passes")
    void keyWithEffectAndControlPasses() {
        var key = words().next();
        var plan = SettingsStage.plan(harness(), List.of(key));

        var evaluation = evaluate(plan, block(key, "observed", "default", 120), key);

        assertAll(
                () -> assertEquals(StageStatus.PASSED, evaluation.status(), "The key's effect is observed"),
                () -> assertEquals("key_effect_observed", evaluation.code(), "The code names the effect"));
    }

    @Test
    @DisplayName("a key whose timeout the runtime measured passes without a block timeout line")
    void measuredTimeoutWithoutBlockLinePasses() {
        var key = words().next();
        var plan = SettingsStage.plan(harness(), List.of(key));
        var observation = StageObservation.builder()
                .stage(VerificationStages.SETTINGS)
                .outcome(StageJobOutcome.SUCCEEDED)
                .output(SettingsReport.MARKER + "\n"
                        + "setting." + key + ".effect=observed\n"
                        + "setting." + key + ".control=default\n")
                .facts(StageFacts.builder().settingsTimeoutsMillis(Map.of(key, 120L))
                        .settingsBudgetMillis(60_000L).build())
                .build();

        var evaluation = plan.evaluator().evaluate(observation);

        assertAll(
                () -> assertEquals(StageStatus.PASSED, evaluation.status(),
                        "The runtime's timeout settles the key"),
                () -> assertEquals("key_effect_observed", evaluation.code(), "The code names the effect"));
    }

    @Test
    @DisplayName("a key with neither a measured nor a declared timeout fails the stage")
    void neitherMeasuredNorDeclaredTimeoutFails() {
        var key = words().next();
        var plan = SettingsStage.plan(harness(), List.of(key));
        var observation = StageObservation.builder()
                .stage(VerificationStages.SETTINGS)
                .outcome(StageJobOutcome.SUCCEEDED)
                .output(SettingsReport.MARKER + "\n"
                        + "setting." + key + ".effect=observed\n"
                        + "setting." + key + ".control=default\n")
                .build();

        var evaluation = plan.evaluator().evaluate(observation);

        assertAll(
                () -> assertEquals(StageStatus.FAILED, evaluation.status(),
                        "A key needs a runtime-measured timeout"),
                () -> assertEquals("timeout_not_measured", evaluation.code(),
                        "The block's omission cannot raise the verdict"));
    }

    @Test
    @DisplayName("a key whose timeout the runtime did not measure fails the stage")
    void unmeasuredTimeoutFails() {
        var key = words().next();
        var plan = SettingsStage.plan(harness(), List.of(key));
        var observation = StageObservation.builder()
                .stage(VerificationStages.SETTINGS)
                .outcome(StageJobOutcome.SUCCEEDED)
                .output(block(key, "observed", "default", 120))
                .build();

        var evaluation = plan.evaluator().evaluate(observation);

        assertAll(
                () -> assertEquals(StageStatus.FAILED, evaluation.status(),
                        "The block's timeout is not the measurement"),
                () -> assertEquals("timeout_not_measured", evaluation.code(),
                        "The code names the unmeasured timeout"));
    }

    @Test
    @DisplayName("a key accepted without effect fails and names the key")
    void acceptedWithoutEffectFails() {
        var key = words().next();
        var plan = SettingsStage.plan(harness(), List.of(key));

        var evaluation = evaluate(plan, block(key, "accepted", "default", 120), key);

        assertAll(
                () -> assertEquals(StageStatus.FAILED, evaluation.status(), "No effect fails the stage"),
                () -> assertEquals("key_accepted_without_effect", evaluation.code(), "The code names the gap"),
                () -> assertTrue(evaluation.code().contains("effect"), "The code names the missing effect"));
    }

    @Test
    @DisplayName("a control without the default fails the stage")
    void controlWithoutDefaultFails() {
        var key = words().next();
        var plan = SettingsStage.plan(harness(), List.of(key));

        var evaluation = evaluate(plan, block(key, "observed", "missing", 120), key);

        assertAll(
                () -> assertEquals(StageStatus.FAILED, evaluation.status(), "A control without default fails"),
                () -> assertEquals("control_without_default", evaluation.code(), "The code names the control"));
    }

    @Test
    @DisplayName("the first failing key is the one the stage names")
    void firstFailingKeyIsNamed() {
        var passing = words().next();
        var failing = words().next();
        var plan = SettingsStage.plan(harness(), List.of(passing, failing));
        var output = SettingsReport.MARKER + "\n"
                + "setting." + passing + ".effect=observed\n"
                + "setting." + passing + ".control=default\n"
                + "setting." + passing + ".timeout_ms=120\n"
                + "setting." + failing + ".effect=absent\n"
                + "setting." + failing + ".control=default\n"
                + "setting." + failing + ".timeout_ms=130\n";

        var evaluation = evaluate(plan, output, passing, failing);

        assertAll(
                () -> assertEquals(StageStatus.FAILED, evaluation.status(), "One failing key fails the stage"),
                () -> assertTrue(evaluation.code().contains("without_effect"), "The first failing key is named"));
    }

    @Test
    @DisplayName("one measured timeout does not settle a second key")
    void oneMeasuredTimeoutDoesNotSettleASecondKey() {
        var first = words().next();
        var second = words().next();
        var plan = SettingsStage.plan(harness(), List.of(first, second));
        var output = SettingsReport.MARKER + "\n"
                + "setting." + first + ".effect=observed\n"
                + "setting." + first + ".control=default\n"
                + "setting." + second + ".effect=observed\n"
                + "setting." + second + ".control=default\n";

        var evaluation = evaluate(plan, output, first);

        assertAll(
                () -> assertEquals(StageStatus.FAILED, evaluation.status(),
                        "The second key needs its own measured timeout"),
                () -> assertEquals("timeout_not_measured", evaluation.code(),
                        "The first unmeasured key is named"),
                () -> assertEquals(second, ((SettingsEvaluation) evaluation).namesKey(),
                        "The stage names the key without a measure"));
    }

    @ParameterizedTest
    @ValueSource(longs = {-1L, 0L, 60_001L})
    @DisplayName("a timeout that is no measure fails the key")
    void timeoutThatIsNoMeasureFails(long timeoutMillis) {
        var key = words().next();
        var plan = SettingsStage.plan(harness(), List.of(key));
        var observation = StageObservation.builder()
                .stage(VerificationStages.SETTINGS)
                .outcome(StageJobOutcome.SUCCEEDED)
                .output(SettingsReport.MARKER + "\n"
                        + "setting." + key + ".effect=observed\n"
                        + "setting." + key + ".control=default\n")
                .facts(StageFacts.builder().settingsTimeoutsMillis(Map.of(key, timeoutMillis))
                        .settingsBudgetMillis(60_000L).build())
                .build();

        var evaluation = plan.evaluator().evaluate(observation);

        assertAll(
                () -> assertEquals(StageStatus.FAILED, evaluation.status(), "An impossible timeout is no measure"),
                () -> assertEquals("timeout_not_measured", evaluation.code(), "The code names the missing measure"));
    }

    @Test
    @DisplayName("a key the report did not name fails the stage")
    void unnamedKeyFails() {
        var key = words().next();
        var plan = SettingsStage.plan(harness(), List.of(key));

        var evaluation = evaluate(plan, SettingsReport.MARKER + "\nsetting.other.effect=observed\n", key);

        assertEquals(StageStatus.FAILED, evaluation.status(), "A key without a reading fails");
    }

    @Test
    @DisplayName("the report keeps the measured timeout of every key")
    void reportKeepsTheMeasuredTimeout() {
        var key = words().next();

        var report = SettingsReport.parse(block(key, "observed", "default", 345));

        assertAll(
                () -> assertTrue(report.present(), "The marker is present"),
                () -> assertTrue(report.wellFormed(), "Every line is understood"),
                () -> assertEquals(345L, report.readings().get(key).timeoutMillis(),
                        "The measured timeout is kept"),
                () -> assertTrue(report.readings().get(key).effectObserved(), "The observed effect is kept"));
    }

    @Test
    @DisplayName("a value outside its closed set makes the report malformed")
    void unknownValueIsMalformed() {
        var key = words().next();

        var report = SettingsReport.parse(SettingsReport.MARKER + "\nsetting." + key + ".effect=maybe\n");

        assertTrue(report.present(), "The marker is present");
        assertFalse(report.wellFormed(), "The unknown effect is not understood");
    }

    @Test
    @DisplayName("the settings task names the block and what only the worker can report")
    void settingsTaskNamesTheVocabulary() {
        var task = SettingsStage.SETTINGS_TASK;

        assertAll(
                () -> assertTrue(task.contains(SettingsReport.MARKER), "The task names the block marker"),
                () -> assertTrue(task.contains(".effect="), "The task names the effect"),
                () -> assertTrue(task.contains(".control="), "The task names the control"),
                () -> assertFalse(task.contains(".timeout_ms="),
                        "The task asks for no timeout the runtime measures"));
    }

    @Test
    @DisplayName("an out-of-bound settings key is refused before the stage starts")
    void outOfBoundKeyIsRefused() {
        var tooLong = "a".repeat(SettingsStage.MAX_KEY_LENGTH + 1);
        var harness = harness();
        var tooLongKeys = List.of(tooLong);
        var blankKeys = List.of("   ");
        var controlKeys = List.of("bad\u0001key");

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> SettingsStage.plan(harness, tooLongKeys),
                        "A key over the profile's bound is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> SettingsStage.plan(harness, blankKeys),
                        "A blank key is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> SettingsStage.plan(harness, controlKeys),
                        "A key with a control character is refused"));
    }

    @Test
    @DisplayName("a settings stage without a key is refused")
    void withoutKeyIsRefused() {
        var harness = harness();
        var keys = List.<String>of();
        assertThrows(IllegalArgumentException.class, () -> SettingsStage.plan(harness, keys),
                "The settings stage tests at least one key");
    }

    @Test
    @DisplayName("more keys than the measurement keeps are refused before the stage starts")
    void moreKeysThanTheMeasurementKeepsAreRefused() {
        var harness = harness();
        var keys = new ArrayList<String>();
        for (var index = 0; index <= StageFacts.MAX_SETTINGS_KEYS; index++) {
            keys.add(words().next() + index);
        }
        var tooMany = List.copyOf(keys);

        assertThrows(IllegalArgumentException.class, () -> SettingsStage.plan(harness, tooMany),
                "A plan above the measured key bound is refused");
    }

    @Test
    @DisplayName("a failed job with a complete block fails the stage")
    void failedJobFailsTheStage() {
        var key = words().next();
        var plan = SettingsStage.plan(harness(), List.of(key));
        var observation = StageObservation.builder()
                .stage(VerificationStages.SETTINGS)
                .outcome(StageJobOutcome.TIMED_OUT)
                .output(block(key, "observed", "default", 120))
                .build();

        var evaluation = plan.evaluator().evaluate(observation);

        assertEquals(StageStatus.FAILED, evaluation.status(), "A failed job fails the stage");
    }

    @Test
    @DisplayName("an absent settings block fails the stage")
    void absentBlockFails() {
        var key = words().next();
        var plan = SettingsStage.plan(harness(), List.of(key));

        var evaluation = evaluate(plan, "nothing", key);

        assertEquals(StageStatus.FAILED, evaluation.status(), "An absent block fails the stage");
    }

    @Test
    @DisplayName("a duplicated effect line fails the stage")
    void duplicatedEffectFails() {
        var key = words().next();
        var plan = SettingsStage.plan(harness(), List.of(key));
        var output = SettingsReport.MARKER + "\n"
                + "setting." + key + ".effect=observed\n"
                + "setting." + key + ".effect=accepted\n"
                + "setting." + key + ".control=default\n"
                + "setting." + key + ".timeout_ms=120\n";

        var evaluation = evaluate(plan, output, key);

        assertEquals(StageStatus.FAILED, evaluation.status(), "A malformed block fails the stage");
    }

    /**
     * Evaluates one report with a measured timeout of 120 ms for every key the test names. The timeout is per key: a
     * key the test does not name carries no measure, which is the second half of the per-key contract.
     */
    private StageEvaluation evaluate(StagePlan plan, String output, String... measuredKeys) {
        var timeouts = new LinkedHashMap<String, Long>();
        for (var key : measuredKeys) {
            timeouts.put(key, 120L);
        }
        var observation = StageObservation.builder()
                .stage(VerificationStages.SETTINGS)
                .outcome(StageJobOutcome.SUCCEEDED)
                .output(output)
                .facts(StageFacts.builder().settingsTimeoutsMillis(timeouts).settingsBudgetMillis(60_000L).build())
                .build();
        return plan.evaluator().evaluate(observation);
    }

    private static String block(String key, String effect, String control, long timeoutMillis) {
        return SettingsReport.MARKER + "\n"
                + "setting." + key + ".effect=" + effect + "\n"
                + "setting." + key + ".control=" + control + "\n"
                + "setting." + key + ".timeout_ms=" + timeoutMillis + "\n";
    }

    private StageHarness harness() {
        return StageHarness.builder()
                .harnessId("claude")
                .executable(directory.resolve(words().next()))
                .versionArguments(List.of("--version"))
                .headlessArguments(List.of("-p"))
                .requiredVersion("2.1.0")
                .declaredSignals(Set.of(words().next()))
                .declaredEvents(Set.of("text"))
                .usageFigures(Set.of())
                .build();
    }
}
