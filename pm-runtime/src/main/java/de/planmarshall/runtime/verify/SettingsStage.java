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
import lombok.experimental.UtilityClass;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.SettingsEvaluation;
import de.planmarshall.core.profile.stage.StageEvaluation;

/**
 * The settings stage — the per-key probe with its matched control (PM-CLIENT-5, Harness Profiles § Profile Verification,
 * row {@code settings}; § Inline Settings; PM-WATCH-CLIENT-17).
 * <p>
 * One compiled task asks the worker to call each configured provider once, with the {@code inline_settings} key and
 * without it, and to report per key the effect and the control in a {@link SettingsReport} block. The timeout is the
 * runtime's measure and never the block's, and every key needs its own: a key without a runtime-measured timeout fails
 * with {@code timeout_not_measured}, and a timeout that is zero, negative or above the job's budget is no measure.
 * The stage names the first key that failed, so a run whose key was accepted without effect or whose control showed no
 * default fails with that key's code and that key's name; a run whose every key passed reports the first key's code.
 * <p>
 * The stub providers the task is built for — one that answers without an authorization header and one that streams
 * slowly — are test fixtures: a real harness is not part of this plan's proof, and no claim of one is made here.
 *
 * @since 0.1
 */
@UtilityClass
public final class SettingsStage {

    /** The bound of PLAN-V2-270 D1(d): an {@code inline_settings} key is at most 64 characters. */
    static final int MAX_KEY_LENGTH = 64;

    /** The compiled task the settings stage runs. */
    public static final String SETTINGS_TASK = "Call each configured provider once, with and without the setting. End "
            + "your answer with a line " + SettingsReport.MARKER + " followed by, for every inline_settings key, "
            + "setting.<key>.effect=observed|accepted|absent and setting.<key>.control=default|missing. The runtime "
            + "measures the timeout itself; do not print one.";

    /**
     * @param harness the harness the stage is built for
     * @param keys    the {@code inline_settings} keys, at least one and at most {@value StageFacts#MAX_SETTINGS_KEYS}
     * @return the plan of the settings stage
     * @throws IllegalArgumentException if no key is given, more keys are given than a measurement keeps, or a key is
     *                                  blank, longer than {@value #MAX_KEY_LENGTH} characters or carries a control
     *                                  character
     */
    public static StagePlan plan(StageHarness harness, List<String> keys) {
        Objects.requireNonNull(harness, "harness");
        keys = List.copyOf(Objects.requireNonNull(keys, "keys"));
        if (keys.isEmpty()) {
            throw new IllegalArgumentException("The settings stage tests at least one key");
        }
        // The runtime keeps one measured timeout per key up to this bound: a plan above it would hand the evaluator a
        // key it can never settle, so the refusal belongs here, before the worker starts.
        if (keys.size() > StageFacts.MAX_SETTINGS_KEYS) {
            throw new IllegalArgumentException("The settings stage tests at most %d keys: %d"
                    .formatted(StageFacts.MAX_SETTINGS_KEYS, keys.size()));
        }
        for (var key : keys) {
            token(key);
        }
        var argv = new ArrayList<String>();
        argv.add(harness.executable().toString());
        argv.addAll(harness.headlessArguments());
        argv.add(SETTINGS_TASK);
        var task = new StageTask(VerificationStages.SETTINGS, ConsentKind.VERIFY_HARNESS_PROFILE, null, argv,
                null, null);
        return new StagePlan(VerificationStages.SETTINGS, task, evaluator(keys));
    }

    /**
     * Refuses a key outside the profile's bound before any stage starts, so an out-of-bound key is a refusal of the run
     * and not a throw in the middle of it.
     *
     * @param key an {@code inline_settings} key
     * @throws IllegalArgumentException if the key is blank, too long or carries a control character
     */
    private static void token(String key) {
        Objects.requireNonNull(key, "key");
        if (key.isBlank() || key.length() > MAX_KEY_LENGTH) {
            throw new IllegalArgumentException("A settings key is 1 to %d characters: '%s'".formatted(MAX_KEY_LENGTH, key));
        }
        if (key.chars().anyMatch(character -> Character.isISOControl((char) character))) {
            throw new IllegalArgumentException("A settings key carries no control character: '%s'".formatted(key));
        }
    }

    private static StageEvaluator evaluator(List<String> keys) {
        return observation -> evaluate(keys, observation, SettingsReport.parse(observation.output()));
    }

    private static StageEvaluation evaluate(List<String> keys, StageObservation observation, SettingsReport report) {
        if (observation.outcome() == StageJobOutcome.SUCCEEDED && report.readable()) {
            for (var key : keys) {
                var reading = report.readings().get(key);
                var timeoutMillis = observation.facts().settingsTimeoutMillis(key);
                if (reading == null || !reading.effectObserved() || !reading.controlShowsDefault()
                        || timeoutMillis == null) {
                    return new SettingsEvaluation(key, reading != null && reading.effectObserved(),
                            reading != null && reading.controlShowsDefault(), timeoutMillis);
                }
            }
            var first = keys.getFirst();
            return new SettingsEvaluation(first, true, true, observation.facts().settingsTimeoutMillis(first));
        }
        return new SettingsEvaluation(keys.getFirst(), false, false, null);
    }
}
