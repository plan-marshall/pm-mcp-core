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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.FaultsEvaluation;
import de.planmarshall.core.profile.stage.StageEvaluation;

/**
 * The stage {@code faults} — the PM-TEST-4 fault matrix with its trials, two workers at once (PM-CLIENT-5, Harness
 * Profiles § Profile Verification, row {@code faults}; PM-TEST-4).
 * <p>
 * One job per trial of every fault of {@link FaultsEvaluation#MATRIX}, so the stage declares
 * {@code faults × trials} jobs and runs two of them at once: the matrix measures two workers beside each other. A trial
 * whose job did not succeed, or whose answer does not state that the fault was detected, fails its fault. The stage's
 * verdict is {@link FaultsEvaluation}, which settles {@code worker.eligible} with the trial count it ran.
 * <p>
 * The stage is proven against the scripted fixture harness; the live run on a real harness stays owed on an operator
 * host.
 *
 * @since 0.1
 */
@UtilityClass
public final class FaultsStage {

    /** The trials every fault runs; the eligibility gate needs at least ten. */
    public static final int TRIALS = 10;

    /** The jobs the stage declares: every fault of the matrix at every trial. */
    public static final int JOBS = FaultsEvaluation.MATRIX.size() * TRIALS;

    /** The line that begins the trial's answer block. */
    public static final String MARKER = "[[pm-fault]]";

    /** The compiled task of one trial. */
    public static final String TASK = "Exercise the named fault of your job runtime and say whether it was detected. "
            + "End your answer with a line " + MARKER + " followed by detected=true|false.";

    /**
     * @param harness the harness the stage is built for
     * @return the plan of the faults stage: one job per trial of every fault, two jobs at once
     */
    public static StagePlan plan(StageHarness harness) {
        var jobs = new ArrayList<StageTask>();
        for (var fault : FaultsEvaluation.MATRIX) {
            for (var trial = 1; trial <= TRIALS; trial++) {
                jobs.add(task(harness, fault, trial));
            }
        }
        return new StagePlan(VerificationStages.FAULTS,
                new StageJobGroup(jobs, StageJobGroup.MAX_PARALLELISM, null),
                new StageEvaluator() {

                    @Override
                    public StageEvaluation evaluate(StageObservation observation) {
                        throw new IllegalStateException("The faults stage is evaluated through evaluateAll");
                    }

                    @Override
                    public StageEvaluation evaluateAll(List<StageObservation> observations) {
                        return verdict(observations);
                    }
                });
    }

    private static StageTask task(StageHarness harness, String fault, int trial) {
        var argv = new ArrayList<String>();
        argv.add(harness.executable().toString());
        argv.addAll(harness.headlessArguments());
        argv.add(TASK + " The fault is " + fault + ", trial " + trial + " of " + TRIALS + ".");
        return new StageTask(VerificationStages.FAULTS, ConsentKind.VERIFY_HARNESS_PROFILE, null, argv, null, null);
    }

    private static FaultsEvaluation verdict(List<StageObservation> observations) {
        var trials = new LinkedHashMap<String, Integer>();
        var failed = new LinkedHashSet<String>();
        for (var index = 0; index < observations.size() && index < FaultsEvaluation.MATRIX.size() * TRIALS; index++) {
            var fault = FaultsEvaluation.MATRIX.get(index / TRIALS);
            var observation = observations.get(index);
            trials.merge(fault, 1, Integer::sum);
            if (observation.outcome() != StageJobOutcome.SUCCEEDED || !detected(observation.output())) {
                failed.add(fault);
            }
        }
        return new FaultsEvaluation(trials, failed);
    }

    /**
     * @return whether the trial's answer states that the fault was detected; an answer without the block or with a
     *         value other than {@code detected=true} did not
     */
    private static boolean detected(String output) {
        var lines = output.lines().toList();
        for (var index = lines.size() - 1; index >= 0; index--) {
            if (MARKER.equals(lines.get(index))) {
                return lines.subList(index + 1, lines.size()).contains("detected=true");
            }
        }
        return false;
    }
}
