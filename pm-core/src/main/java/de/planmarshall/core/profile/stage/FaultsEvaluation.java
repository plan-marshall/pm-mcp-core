/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile.stage;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import de.planmarshall.core.profile.VerificationStages;

/**
 * The stage {@code faults} evaluated (PM-CLIENT-5, Harness Profiles § Profile Verification, row {@code faults}; PM-TEST-4):
 * the fault matrix and the trials each fault ran.
 * <p>
 * The matrix is exactly-once submit, exit detection, stall detection by silence, fencing of late calls, and the
 * acknowledgement latency. The stage settles {@code worker.eligible} with the trial count it ran, which the record keeps
 * as {@code stages.faults.trials}; the eligibility gate needs at least ten.
 * <p>
 * A fault counts as detected only where the runtime measured the detection on the job it started. The observables of the
 * matrix — the fence, the acknowledgement and the submit count — live in the harness's own runtime, and no record of this
 * repository carries them, so a trial whose job succeeded credits no detection and the stage records
 * {@code not_measured} for the matrix. The model's {@code detected=true} line is what the worker said about its own run,
 * never a measurement, and it no longer decides the stage.
 *
 * @param trialsPerFault the trials each fault ran, by the fault's name
 * @param failedFaults   the faults that did not settle
 * @param measuredFaults the faults whose detection the runtime measured; a fault of the matrix outside this set was not
 *                       measured, whatever the worker's answer said
 * @since 0.1
 */
public record FaultsEvaluation(Map<String, Integer> trialsPerFault, Set<String> failedFaults, Set<String> measuredFaults)
        implements StageEvaluation {

    /**
     * The five checks of the fault matrix the stage runs, from the specification's {@code faults} row: exactly-once
     * submit, exit detection, stall detection by silence, fencing of late calls, and the acknowledgement latency.
     */
    public static final List<String> MATRIX = List.of("exactly_once_submit", "exit_detection", "stall_detection",
            "fencing_late_calls", "acknowledgement_latency");

    /**
     * @throws NullPointerException     if a component or an element is {@code null}
     * @throws IllegalArgumentException if a trial count is below one, a fault is not one of the five, or a measured or
     *                                  failed fault ran no trial
     */
    public FaultsEvaluation {
        trialsPerFault = Collections.unmodifiableMap(new LinkedHashMap<>(
                Objects.requireNonNull(trialsPerFault, "trialsPerFault")));
        failedFaults = Collections.unmodifiableSet(new TreeSet<>(Objects.requireNonNull(failedFaults, "failedFaults")));
        measuredFaults = Collections.unmodifiableSet(new TreeSet<>(
                Objects.requireNonNull(measuredFaults, "measuredFaults")));
        for (var entry : trialsPerFault.entrySet()) {
            if (!MATRIX.contains(entry.getKey())) {
                throw new IllegalArgumentException("Not a fault of the matrix: " + entry.getKey());
            }
            if (entry.getValue() == null || entry.getValue() < 1) {
                throw new IllegalArgumentException("A fault runs at least one trial: " + entry.getKey());
            }
        }
        if (!trialsPerFault.keySet().containsAll(failedFaults)) {
            throw new IllegalArgumentException("A failed fault was run: " + failedFaults);
        }
        if (!trialsPerFault.keySet().containsAll(measuredFaults)) {
            throw new IllegalArgumentException("A measured fault was run: " + measuredFaults);
        }
    }

    /** @return the fewest trials any fault of the matrix ran, or {@code 0} when no fault ran */
    public int minimumTrials() {
        return trialsPerFault.values().stream().mapToInt(Integer::intValue).min().orElse(0);
    }

    /** @return whether every one of the five checks ran */
    public boolean complete() {
        return trialsPerFault.keySet().containsAll(MATRIX);
    }

    /** @return whether the runtime measured the detection of every one of the five checks */
    public boolean everyFaultMeasured() {
        return measuredFaults.containsAll(MATRIX);
    }

    @Override
    public String stage() {
        return VerificationStages.FAULTS;
    }

    @Override
    public StageStatus status() {
        if (!failedFaults.isEmpty()) {
            return StageStatus.FAILED;
        }
        if (!complete()) {
            // A fault of the matrix ran no trial: the stage ran and did not settle, which is a failure, not "did not run".
            return StageStatus.FAILED;
        }
        // A matrix the runtime measured no detection of settles nothing: the model's answer is no measurement, so the
        // stage is not_run rather than passed, and worker.eligible is not settled on it.
        return everyFaultMeasured() ? StageStatus.PASSED : StageStatus.NOT_RUN;
    }

    @Override
    public String code() {
        return switch (status()) {
            case PASSED -> "stall_detected";
            case FAILED -> "fault_failed";
            case NOT_RUN -> "not_measured";
        };
    }

    /** @return the faults in their name order, for a report */
    public Map<String, Integer> faults() {
        return Collections.unmodifiableMap(new TreeMap<>(trialsPerFault));
    }
}
