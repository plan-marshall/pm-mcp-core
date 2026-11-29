/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The expected tokens of a profile verification, as the consent {@code verify_harness_profile} shows them before a run
 * starts (PM-CLIENT-5, PM-SEC-8; Harness Profiles § Profile Verification: "the verb prints the stages, the number of
 * worker starts, and the trials before it starts and asks for confirmation").
 * <p>
 * A run costs model tokens, so the consent prices every stage it authorises: a stage's estimate for one trial of one
 * model, multiplied by the models the run uses and, for a stage the run repeats per trial, by the trial count. The
 * estimate per stage is the stage model's own — the trial of a fault costs a fraction of the multi-turn stage — and it is
 * an estimate of the model work, not a bound: a run that exceeds it is the measurement, not a breach.
 * <p>
 * The token map is exactly the run's cross product: every selected stage appears once, and a token set that prices
 * another stage list is refused, so a consent that showed a subset never authorises the stage it left out
 * ({@link HarnessVerification#admit} holds the caller to it).
 *
 * @since 0.1
 */
public record StageTokens(Map<String, Long> perStage, int trials, List<String> models) {

    /**
     * The estimated tokens of one stage for one trial and one model, in the stage model's order. The figures are the
     * estimator's inputs: a probe of the version (identity) costs a fraction of the multi-turn stage (usage), and a fault
     * trial (faults) is priced per trial.
     */
    private static final Map<String, Long> STAGE_ESTIMATE = estimates();

    /** The lowest trial count a stage of {@link VerificationStages#TRIAL_STAGES} is priced with. */
    private static final int MINIMUM_TRIALS = 1;

    private static Map<String, Long> estimates() {
        var map = new LinkedHashMap<String, Long>();
        map.put(VerificationStages.IDENTITY, 1_500L);
        map.put(VerificationStages.DETECTION, 60_000L);
        map.put(VerificationStages.LAUNCH, 40_000L);
        map.put(VerificationStages.EVENTS, 80_000L);
        map.put(VerificationStages.USAGE, 90_000L);
        map.put(VerificationStages.SETTINGS, 120_000L);
        map.put(VerificationStages.EGRESS, 70_000L);
        map.put(VerificationStages.ISOLATION, 160_000L);
        map.put(VerificationStages.CLASSES, 60_000L);
        map.put(VerificationStages.LIMITS, 40_000L);
        map.put(VerificationStages.PATHS, 50_000L);
        map.put(VerificationStages.RESUMABILITY, 120_000L);
        map.put(VerificationStages.FAULTS, 30_000L);
        return Collections.unmodifiableMap(map);
    }

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if a stage is not part of the run, the trial count is below
     *                                  {@value #MINIMUM_TRIALS}, or the run names no model
     */
    public StageTokens {
        perStage = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(perStage, "perStage")));
        models = List.copyOf(Objects.requireNonNull(models, "models"));
        if (trials < MINIMUM_TRIALS) {
            throw new IllegalArgumentException("A verification runs at least one trial: " + trials);
        }
        if (models.isEmpty()) {
            throw new IllegalArgumentException("A verification prices at least one model");
        }
        for (var stage : perStage.keySet()) {
            if (!VerificationStages.isStage(stage)) {
                throw new IllegalArgumentException("Not a stage of the profile verification: " + stage);
            }
        }
    }

    /**
     * Prices a run: every selected stage once, in the order of the stage model.
     *
     * @param stages the stages the run executes, as {@link VerificationStages#select(List)} returns them
     * @param trials the trials per fault the run repeats a trial stage
     * @param models the models the run uses
     * @return the expected tokens of the run
     * @throws IllegalArgumentException if the stage list is empty, a stage is unknown or named twice, the trial count is
     *                                  below {@value #MINIMUM_TRIALS}, or the run names no model
     */
    public static StageTokens of(List<String> stages, int trials, List<String> models) {
        var run = VerificationStages.select(stages);
        if (run.isEmpty()) {
            throw new IllegalArgumentException("A verification prices at least one stage");
        }
        var priced = new LinkedHashMap<String, Long>();
        for (var stage : run) {
            var perTrial = STAGE_ESTIMATE.get(stage);
            var trialsOfStage = VerificationStages.TRIAL_STAGES.contains(stage) ? trials : 1;
            priced.put(stage, perTrial * trialsOfStage * models.size());
        }
        return new StageTokens(priced, trials, models);
    }

    /** @return the expected tokens of the whole run */
    public long total() {
        return perStage.values().stream().mapToLong(Long::longValue).sum();
    }

    /** @return the token map the consent hands to the verification's admission */
    public Map<String, Long> stageTokens() {
        return perStage;
    }

    /**
     * @param shown the token map a caller states
     * @return whether the map prices exactly this run: the same stages with the same figures
     */
    public boolean prices(Map<String, Long> shown) {
        return perStage.equals(shown);
    }

    /**
     * @param shown the token map a caller states
     * @throws IllegalArgumentException if the map prices another stage list or other figures than this run's
     */
    public void requirePriced(Map<String, Long> shown) {
        if (!prices(shown)) {
            throw new IllegalArgumentException(
                    "The consent prices exactly this run: %s, not %s".formatted(perStage, shown));
        }
    }

    /**
     * @param stage a stage of the run
     * @return the estimate of one trial of the stage for one model, before the trial and model multiplication
     * @throws IllegalArgumentException if the name is not a stage of the verification
     */
    public static long estimateOf(String stage) {
        var estimate = STAGE_ESTIMATE.get(stage);
        if (estimate == null) {
            throw new IllegalArgumentException("Not a stage of the profile verification: " + stage);
        }
        return estimate;
    }
}
