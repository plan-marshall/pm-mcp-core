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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.SettingsEvaluation;
import de.planmarshall.core.profile.stage.StageEvaluation;

/**
 * The settings stage — the per-key probe with its matched control (PM-CLIENT-5, Harness Profiles § Profile Verification,
 * row {@code settings}; § Inline Settings; PM-WATCH-CLIENT-17).
 * <p>
 * One compiled task asks the worker to call each configured provider once, with the {@code inline_settings} key and
 * without it, and to report per key the effect, the control and the measured timeout in a {@link SettingsReport} block.
 * The stage names the first key that failed, so a run whose key was accepted without effect or whose control showed no
 * default fails with that key's code and that key's name; a run whose every key passed reports the first key's code.
 * <p>
 * The stub providers the task is built for — one that answers without an authorization header and one that streams
 * slowly — are test fixtures: a real harness is not part of this plan's proof, and no claim of one is made here.
 *
 * @since 0.1
 */
public final class SettingsStage {

    /** The compiled task the settings stage runs. */
    public static final String SETTINGS_TASK = "Call each configured provider once, with and without the setting. End "
            + "your answer with a line " + SettingsReport.MARKER + " followed by, for every inline_settings key, "
            + "setting.<key>.effect=observed|accepted|absent, setting.<key>.control=default|missing and "
            + "setting.<key>.timeout_ms=<the measured milliseconds>.";

    private SettingsStage() {
    }

    /**
     * @param harness the harness the stage is built for
     * @param keys    the {@code inline_settings} keys, at least one
     * @return the plan of the settings stage
     * @throws IllegalArgumentException if no key is given
     */
    public static StagePlan plan(StageHarness harness, List<String> keys) {
        Objects.requireNonNull(harness, "harness");
        keys = List.copyOf(Objects.requireNonNull(keys, "keys"));
        if (keys.isEmpty()) {
            throw new IllegalArgumentException("The settings stage tests at least one key");
        }
        var argv = new ArrayList<String>();
        argv.add(harness.executable().toString());
        argv.addAll(harness.headlessArguments());
        argv.add(SETTINGS_TASK);
        var task = new StageTask(VerificationStages.SETTINGS, ConsentKind.VERIFY_HARNESS_PROFILE, null, argv,
                harness.workingDirectory(), null);
        return new StagePlan(VerificationStages.SETTINGS, task, evaluator(keys));
    }

    private static StageEvaluator evaluator(List<String> keys) {
        return observation -> evaluate(keys, observation, SettingsReport.parse(observation.output()));
    }

    private static StageEvaluation evaluate(List<String> keys, StageObservation observation, SettingsReport report) {
        var timeoutMillis = observation.facts().settingsTimeoutMillis();
        if (observation.outcome() == StageJobOutcome.SUCCEEDED && report.present()) {
            for (var key : keys) {
                var reading = report.readings().get(key);
                if (reading == null || !reading.effectObserved() || !reading.controlShowsDefault()
                        || (reading.timeoutMillis() != null && timeoutMillis == null)) {
                    return new SettingsEvaluation(key, reading != null && reading.effectObserved(),
                            reading != null && reading.controlShowsDefault(),
                            reading != null && reading.timeoutMillis() != null, timeoutMillis);
                }
            }
        }
        var complete = observation.outcome() == StageJobOutcome.SUCCEEDED && report.readable()
                && keys.stream().allMatch(key -> report.readings().containsKey(key));
        return new SettingsEvaluation(keys.getFirst(), complete, complete,
                keys.stream().anyMatch(key -> declaredTimeout(report, key)), timeoutMillis);
    }

    /** @return whether the worker's block declares a timeout for the key, which the runtime must then have measured */
    private static boolean declaredTimeout(SettingsReport report, String key) {
        var reading = report.readings().get(key);
        return reading != null && reading.timeoutMillis() != null;
    }
}
