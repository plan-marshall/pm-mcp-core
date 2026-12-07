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

/**
 * The outcome of one stage's job as the port reports it (PM-CLIENT-5, Harness Profiles § Profile Verification): the
 * closed vocabulary the runner records beside the job's output and hands to the stage's evaluator. It is the port's
 * report and no evaluation: whether a stage passed is the evaluator's decision over the observation, never this value.
 *
 * @since 0.1
 */
public enum StageJobOutcome {

    /** The job ended with the success its start declared. */
    SUCCEEDED("succeeded"),
    /** The job ran and ended otherwise. */
    FAILED("failed"),
    /** The job exceeded its budget and was ended by the runtime. */
    TIMED_OUT("timed_out"),
    /** The job was cancelled, by the runner's cancel request or a stop of the runtime. */
    CANCELLED("cancelled"),
    /**
     * The job ended at the held wait the runtime itself ended with its {@code SIGTERM}; the settled record's fate is
     * {@code CANCELLED}, but the runtime asked for the end, so the {@code launch} stage may read the worker's report.
     */
    ENDED_AT_HELD_WAIT("ended_at_held_wait");

    private final String wireName;

    StageJobOutcome(String wireName) {
        this.wireName = wireName;
    }

    /** @return the value of the outcome in a report */
    public String wireName() {
        return wireName;
    }
}
