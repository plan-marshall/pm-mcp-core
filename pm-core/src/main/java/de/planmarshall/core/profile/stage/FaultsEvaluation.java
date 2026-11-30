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
 *
 * @param trialsPerFault the trials each fault ran, by the fault's name
 * @param failedFaults   the faults that did not settle
 * @since 0.1
 */
public record FaultsEvaluation(Map<String, Integer> trialsPerFault, Set<String> failedFaults)
        implements StageEvaluation {

    /**
     * The five checks of the fault matrix the stage runs, from the specification's {@code faults} row: exactly-once
     * submit, exit detection, stall detection by silence, fencing of late calls, and the acknowledgement latency.
     */
    public static final List<String> MATRIX = List.of("exactly_once_submit", "exit_detection", "stall_detection",
            "fencing_late_calls", "acknowledgement_latency");

    /**
     * @throws NullPointerException     if a component or an element is {@code null}
     * @throws IllegalArgumentException if a trial count is below one or a fault is not one of the five
     */
    public FaultsEvaluation {
        trialsPerFault = Collections.unmodifiableMap(new LinkedHashMap<>(
                Objects.requireNonNull(trialsPerFault, "trialsPerFault")));
        failedFaults = Collections.unmodifiableSet(new TreeSet<>(Objects.requireNonNull(failedFaults, "failedFaults")));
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
    }

    /** @return the fewest trials any fault of the matrix ran, or {@code 0} when no fault ran */
    public int minimumTrials() {
        return trialsPerFault.values().stream().mapToInt(Integer::intValue).min().orElse(0);
    }

    /** @return whether every one of the five checks ran */
    public boolean complete() {
        return trialsPerFault.keySet().containsAll(MATRIX);
    }

    @Override
    public String stage() {
        return VerificationStages.FAULTS;
    }

    @Override
    public StageStatus status() {
        return complete() && failedFaults.isEmpty() ? StageStatus.PASSED : StageStatus.FAILED;
    }

    @Override
    public String code() {
        return passed() ? "stall_detected" : "fault_failed";
    }

    /** @return the faults in their name order, for a report */
    public Map<String, Integer> faults() {
        return Collections.unmodifiableMap(new TreeMap<>(trialsPerFault));
    }
}
