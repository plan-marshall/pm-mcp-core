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
import java.util.Set;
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
 * whose job did not succeed fails its fault. A fault counts as detected only where the runtime measured the detection on
 * the trial's own job, so a matrix no record of this repository measures is {@code not_measured} and settles no
 * {@code worker.eligible}: the worker's {@code detected} line is what the model said about its own run, never a
 * measurement. The stage's verdict is {@link FaultsEvaluation}, carrying the trial count it ran.
 * <p>
 * The stage is proven against the scripted fixture harness; the live run on a real harness stays owed on an operator
 * host, because no adapter here measures the fence, the acknowledgement or the submit count of the matrix.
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
            // The only fault observable the runtime measures here is the end of the trial's own job. The fence, the
            // acknowledgement and the submit count of the matrix live in the harness's own runtime and reach no record
            // this stage can read, so no trial is credited as detected: the model's detected=true line is what the
            // worker said, never a measurement (PLAN-V2-287 deliverable 1b and 1d). A future adapter that measures one
            // adds its fault to measuredFaults instead of reading the answer.
            if (observation.outcome() != StageJobOutcome.SUCCEEDED) {
                failed.add(fault);
            }
        }
        return new FaultsEvaluation(trials, failed, Set.of());
    }
}
