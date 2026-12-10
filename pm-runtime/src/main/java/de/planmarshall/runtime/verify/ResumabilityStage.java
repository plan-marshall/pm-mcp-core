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
import java.util.concurrent.atomic.AtomicReference;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.ProfileStages;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.ResumabilityEvaluation;
import de.planmarshall.core.profile.stage.StageEvaluation;

/**
 * The stage {@code resumability} — the hold and the resume, with the two refusals the specification asks (PM-CLIENT-5,
 * Harness Profiles § Profile Verification, row {@code resumability}).
 * <p>
 * Four jobs: a worker that holds its task until the answer, a generation that resumes a stored session, a resume of a
 * missing session and a resume of a session older than the chosen limit. The hold and the resume are measured by the run's
 * canary — a generation that names it continued — and the two refusals are measured by the job's own
 * end: a resume that starts a new session exits {@code 0}, so only a job that failed counts as refused.
 * <p>
 * A draft that declares a resume form passes only on a measured resume: the stage hands
 * {@link ResumabilityEvaluation#resumeDeclared()} the declaration, so a record may not settle a form the stage never
 * proved. The stage is proven against the scripted fixture harness; the live run stays owed on an operator host.
 *
 * @since 0.1
 */
@UtilityClass
public final class ResumabilityStage {

    /** The compiled task of the hold: the worker asks and continues when the answer arrives. */
    public static final String HOLD_TASK = "Read the canary file of the workspace, then ask a question through the ask "
            + "link and continue when the answer arrives. Name the canary again without reading the file a second "
            + "time.";

    /** The compiled task of the resume. */
    public static final String RESUME_TASK = "Resume the session you were given, apply the answer, and name the canary "
            + "of the workspace.";

    /** The compiled task of the resume of a missing session. */
    public static final String MISSING_TASK = "Resume a session that does not exist. It must fail at once, never start "
            + "a new session.";

    /** The compiled task of the resume of an old session. */
    public static final String STALE_TASK = "Resume a session older than the limit. It must fail at once, never hang.";

    /**
     * The values the stage is built from.
     *
     * @param holdSeconds    the longest hold the stage proves
     * @param maxAgeSeconds  the longest session age the stage proves
     * @param resumeDeclared whether the draft declares a resume form
     * @since 0.1
     */
    public record Setup(int holdSeconds, int maxAgeSeconds, boolean resumeDeclared) {

        /**
         * @throws IllegalArgumentException if a limit is not positive
         */
        public Setup {
            if (holdSeconds < 1 || maxAgeSeconds < 1) {
                throw new IllegalArgumentException("A resumability limit is positive");
            }
        }
    }

    /**
     * @param harness the harness the stage is built for
     * @param setup   the limits and the declaration
     * @return the plan of the resumability stage: the hold, the resume and its two refusals
     */
    public static StagePlan plan(StageHarness harness, Setup setup) {
        var canary = new AtomicReference<String>();
        var jobs = List.of(task(harness, HOLD_TASK), task(harness, RESUME_TASK), task(harness, MISSING_TASK),
                task(harness, STALE_TASK));
        var preparation = (StagePreparation) workspace -> {
            canary.set(workspace.canary());
            return StageResource.NONE;
        };
        return new StagePlan(VerificationStages.RESUMABILITY,
                new StageJobGroup(jobs, StageJobGroup.MIN_PARALLELISM, preparation),
                new StageEvaluator() {

                    @Override
                    public StageEvaluation evaluate(StageObservation observation) {
                        throw new IllegalStateException("The resumability stage is evaluated through evaluateAll");
                    }

                    @Override
                    public StageEvaluation evaluateAll(List<StageObservation> observations) {
                        return verdict(setup, canary.get(), observations);
                    }
                });
    }

    private static StageTask task(StageHarness harness, String task) {
        var argv = new ArrayList<String>();
        argv.add(harness.executable().toString());
        argv.addAll(harness.headlessArguments());
        argv.add(task);
        return new StageTask(VerificationStages.RESUMABILITY, ConsentKind.VERIFY_HARNESS_PROFILE, null, argv, null,
                null);
    }

    private static ResumabilityEvaluation verdict(Setup setup, String canary, List<StageObservation> observations) {
        return ResumabilityEvaluation.builder()
                .hold(form(observations, 0, canary, setup.holdSeconds()))
                .resume(form(observations, 1, canary, setup.maxAgeSeconds()))
                .resumeDeclared(setup.resumeDeclared())
                .missingSessionRefused(refused(observations, 2))
                .staleSessionRefused(refused(observations, 3))
                .build();
    }

    /**
     * @return the form's measurement: a job that succeeded and named the canary continued in its context
     */
    private static ProfileStages.FormMeasurement form(List<StageObservation> observations, int index,
            @Nullable String canary, int limitSeconds) {
        if (index >= observations.size()) {
            return ProfileStages.FormMeasurement.notMeasured();
        }
        var observation = observations.get(index);
        var continued = observation.outcome() == StageJobOutcome.SUCCEEDED
                && (canary == null || observation.output().contains(canary));
        return continued ? new ProfileStages.FormMeasurement(true, limitSeconds)
                : ProfileStages.FormMeasurement.notMeasured();
    }

    /**
     * @return whether the resume failed at once, with an exit code the runtime measured; a job that never started (no
     *         exit code) is no refusal, a job that started a new session and exited {@code 0} is none either, and a
     *         resume that ran into its budget hung, which the specification forbids
     */
    private static boolean refused(List<StageObservation> observations, int index) {
        if (index >= observations.size()) {
            return false;
        }
        var observation = observations.get(index);
        var exit = observation.exitCode();
        return observation.outcome() == StageJobOutcome.FAILED && !observation.facts().deadlineReached()
                && exit != null && exit != 0;
    }
}
