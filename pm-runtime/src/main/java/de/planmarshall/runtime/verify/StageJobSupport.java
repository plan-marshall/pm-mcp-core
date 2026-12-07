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

import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.runtime.job.JobLog;
import de.planmarshall.runtime.job.LaunchReport;

/**
 * The job-handle plumbing the two production {@link StageWorkers} adapters share (PM-CLIENT-5, Harness Profiles § Profile
 * Verification): the handle of a job that never started, how a settled job's fate maps onto the stage outcome, and the
 * output a job's own log carries. The behaviour is one thing, so both adapters answer it the same way through this
 * class rather than by a copy (Sonar's new-code duplication of `StageWorkerJobs`).
 *
 * @since 0.1
 */
public final class StageJobSupport {

    private StageJobSupport() {
    }

    /**
     * @param output the refusal the adapter answers as the job's output
     * @return the handle of a job that never started: failed, no exit code, no signal and nothing to cancel
     */
    public static StageJob refused(String output) {
        return new Refused(output);
    }

    /**
     * @param fate the settled record's fate
     * @return the outcome the stage runs on
     */
    public static StageJobOutcome outcome(Fate fate) {
        return switch (fate) {
            case SUCCEEDED -> StageJobOutcome.SUCCEEDED;
            case TIMED_OUT -> StageJobOutcome.TIMED_OUT;
            case CANCELLED -> StageJobOutcome.CANCELLED;
            default -> StageJobOutcome.FAILED;
        };
    }

    /**
     * @param log   the job's own log
     * @param absent the output a job without a complete log answers
     * @return the output the log carries, or {@code absent} when it carries none
     */
    public static String output(JobLog log, String absent) {
        if (log.readWhole(0) instanceof JobLog.Complete complete) {
            return switch (complete.reading()) {
                case LaunchReport.Reported reported -> reported.jobOutput();
                case LaunchReport.Unreported unreported -> unreported.jobOutput();
            };
        }
        return absent;
    }

    /** The handle of a job that never started: no process, no record and no output beyond the refusal. */
    private static final class Refused implements StageJob {

        private final String output;

        private Refused(String output) {
            this.output = output;
        }

        @Override
        public StageJobOutcome await(StageCancellation cancellation) {
            return StageJobOutcome.FAILED;
        }

        @Override
        public String output() {
            return output;
        }

        @Override
        public @Nullable Long exitCode() {
            return null;
        }

        @Override
        public @Nullable String signal() {
            return null;
        }

        @Override
        public boolean cancel() {
            return false;
        }
    }
}
