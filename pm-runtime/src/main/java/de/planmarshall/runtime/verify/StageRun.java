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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.core.profile.stage.StageStatus;
import de.planmarshall.runtime.worker.ProbeWorkspace;

/**
 * The result of one verification run (PM-CLIENT-5, Harness Profiles § Profile Verification): the status of every stage
 * of the run, in the order the run executed them, with a stage whose prerequisite did not pass recorded {@code not_run},
 * the evaluation of every stage that ran, and the closed observations of every stage that ran — one per job of the stage
 * (ADR runtime-worker/036).
 * <p>
 * A stage whose worker the supervisor did not confirm ended keeps the run's probe workspace: the workspace may still be
 * written, so the run removes nothing it may write and hands the workspace to the caller instead
 * ({@link #retained()}). The stage is recorded {@code not_run} with the reason {@link #notRunReasonOf(String)} names, and
 * the caller owns the workspace from then on.
 *
 * @param statuses          the status of every stage of the run, by stage name, in the order of the run
 * @param evaluations       the evaluation of every stage that ran, by stage name
 * @param observations      the closed observations of every stage that ran, by stage name, one per job in the order the
 *                          stage declared them
 * @param notRunReasons     the reason a stage was recorded {@code not_run} although it was selected, by stage name; empty
 *                          for a run whose stages all ran or did not reach their start
 * @param retainedWorkspace the probe workspace the run kept because a worker was not confirmed ended; {@code null} when
 *                          the run removed its workspace
 * @since 0.1
 */
@Builder
public record StageRun(Map<String, String> statuses, Map<String, StageEvaluation> evaluations,
Map<String, List<StageObservation>> observations, Map<String, String> notRunReasons,
@Nullable ProbeWorkspace retainedWorkspace) {

    /**
     * @throws NullPointerException if a map, a list or an element is {@code null}
     */
    public StageRun {
        statuses = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(statuses, "statuses")));
        evaluations = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(evaluations,
                "evaluations")));
        observations = observed(Objects.requireNonNull(observations, "observations"));
        notRunReasons = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(notRunReasons,
                "notRunReasons")));
    }

    private static Map<String, List<StageObservation>> observed(Map<String, List<StageObservation>> observations) {
        var copied = new LinkedHashMap<String, List<StageObservation>>();
        observations.forEach((stage, ofStage) -> copied.put(stage,
                List.copyOf(new ArrayList<>(Objects.requireNonNull(ofStage, stage)))));
        return Collections.unmodifiableMap(copied);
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
     * @return the framework evaluation of the stage; empty for a stage that did not run
     */
    public Optional<StageEvaluation> evaluationOf(String stage) {
        return Optional.ofNullable(evaluations.get(stage));
    }

    /**
     * @param stage a stage of the run
     * @return the closed observation of the stage's only job, whose output carries the measured figures; empty for a
     *         stage that did not run
     * @throws IllegalStateException if the stage declares more than one job
     */
    public Optional<StageObservation> observationOf(String stage) {
        var ofStage = observationsOf(stage);
        if (ofStage.size() > 1) {
            throw new IllegalStateException("A stage with several jobs is read through its observations: " + stage);
        }
        return ofStage.stream().findFirst();
    }

    /**
     * @param stage a stage of the run
     * @return the closed observations of the stage, one per job in the order the stage declared them; empty for a stage
     *         that did not run
     */
    public List<StageObservation> observationsOf(String stage) {
        return observations.getOrDefault(stage, List.of());
    }

    /**
     * @param stage a stage of the run
     * @return the reason the stage was recorded {@code not_run} although it was selected, e.g. a worker its supervisor
     *         did not confirm ended; empty for a stage that ran or did not reach its start
     */
    public Optional<String> notRunReasonOf(String stage) {
        return Optional.ofNullable(notRunReasons.get(stage));
    }

    /** @return the probe workspace this run kept because a worker was not confirmed ended; empty when it removed it */
    public Optional<ProbeWorkspace> retained() {
        return Optional.ofNullable(retainedWorkspace);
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
