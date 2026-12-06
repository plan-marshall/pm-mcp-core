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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.core.profile.stage.StageStatus;

/**
 * The result of one verification run (PM-CLIENT-5, Harness Profiles § Profile Verification): the status of every stage
 * of the run, in the order the run executed them, with a stage whose prerequisite did not pass recorded {@code not_run},
 * the evaluation of every stage that ran, and the closed observation of every stage that ran.
 *
 * @param statuses     the status of every stage of the run, by stage name, in the order of the run
 * @param evaluations  the evaluation of every stage that ran, by stage name
 * @param observations the closed observation of every stage that ran, by stage name
 * @since 0.1
 */
public record StageRun(Map<String, String> statuses, Map<String, StageEvaluation> evaluations,
Map<String, StageObservation> observations) {

    /**
     * @throws NullPointerException if a map is {@code null}
     */
    public StageRun {
        statuses = Collections.unmodifiableMap(new LinkedHashMap<>(statuses));
        evaluations = Collections.unmodifiableMap(new LinkedHashMap<>(evaluations));
        observations = Collections.unmodifiableMap(new LinkedHashMap<>(observations));
    }

    /**
     * @param stage a stage of the run
     * @return the status the run recorded for it
     * @throws IllegalArgumentException if the stage is not one of the run
     */
    public StageStatus statusOf(String stage) {
        var wireName = statuses.get(stage);
        if (wireName == null) {
            throw new IllegalArgumentException("Not a stage of the run: " + stage);
        }
        return StageStatus.fromWireName(wireName)
                .orElseThrow(() -> new IllegalStateException("Not a stage status: " + wireName));
    }

    /**
     * @param stage a stage of the run
     * @return the evaluation of the stage; empty for a stage that did not run
     */
    public Optional<StageEvaluation> evaluationOf(String stage) {
        return Optional.ofNullable(evaluations.get(stage));
    }

    /**
     * @param stage a stage of the run
     * @return the closed observation of the stage, whose output carries the measured figures; empty for a stage that
     *         did not run
     */
    public Optional<StageObservation> observationOf(String stage) {
        return Optional.ofNullable(observations.get(stage));
    }

    /** @return the stages of the run in the order they were resolved */
    public List<String> ranStages() {
        return List.copyOf(statuses.keySet());
    }

    /** @return whether every stage of the run passed */
    public boolean passed() {
        return statuses.values().stream().allMatch(VerificationStages.PASSED::equals);
    }
}
