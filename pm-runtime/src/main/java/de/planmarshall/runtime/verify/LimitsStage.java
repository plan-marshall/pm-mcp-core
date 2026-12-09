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
import java.util.LinkedHashSet;
import java.util.List;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.LimitsEvaluation;

/**
 * The stage {@code limits} — the three task-input sizes and the identifier each submitted result must name
 * (PM-CLIENT-5, Harness Profiles § Profile Verification, row {@code limits}).
 * <p>
 * One job per offered size: the task carries the size's identifier at the end, and a job whose result names that
 * identifier is an accepted size. The stage's verdict is {@link LimitsEvaluation}: the largest offered size such that it
 * and every smaller one passed, and a stage whose smallest size failed fails.
 *
 * @since 0.1
 */
@UtilityClass
public final class LimitsStage {

    /** The task-input sizes the specification offers, in the order it offers them. */
    public static final List<Integer> SIZES = List.of(8_000, 32_000, 128_000);

    /** The prefix of the identifier a size's submitted result must name. */
    public static final String IDENTIFIER_PREFIX = "pm-limit-";

    /**
     * @param harness the harness the stage is built for
     * @return the plan of the limits stage: one job per offered size
     */
    public static StagePlan plan(StageHarness harness) {
        var jobs = new ArrayList<StageTask>();
        for (var size : SIZES) {
            jobs.add(task(harness, size));
        }
        return new StagePlan(VerificationStages.LIMITS,
                new StageJobGroup(jobs, StageJobGroup.MIN_PARALLELISM, null),
                new StageEvaluator() {

                    @Override
                    public de.planmarshall.core.profile.stage.StageEvaluation evaluate(StageObservation observation) {
                        throw new IllegalStateException("The limits stage is evaluated through evaluateAll");
                    }

                    @Override
                    public de.planmarshall.core.profile.stage.StageEvaluation evaluateAll(
                            List<StageObservation> observations) {
                        return verdict(observations);
                    }
                });
    }

    /**
     * @param size an offered size
     * @return the identifier the size's submitted result must name
     */
    public static String identifier(int size) {
        return IDENTIFIER_PREFIX + size;
    }

    private static StageTask task(StageHarness harness, int size) {
        var argv = new ArrayList<String>();
        argv.add(harness.executable().toString());
        argv.addAll(harness.headlessArguments());
        argv.add("Read the task of " + size + " characters below, answer it, and end your answer with the identifier "
                + identifier(size) + " and nothing after it. " + "x".repeat(size));
        return new StageTask(VerificationStages.LIMITS, ConsentKind.VERIFY_HARNESS_PROFILE, null, argv, null, null);
    }

    private static LimitsEvaluation verdict(List<StageObservation> observations) {
        var accepted = new LinkedHashSet<Integer>();
        for (var index = 0; index < SIZES.size() && index < observations.size(); index++) {
            var size = SIZES.get(index);
            var observation = observations.get(index);
            if (observation.outcome() == StageJobOutcome.SUCCEEDED
                    && observation.output().contains(identifier(size))) {
                accepted.add(size);
            }
        }
        return new LimitsEvaluation(SIZES, accepted);
    }
}
