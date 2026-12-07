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

import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.runtime.job.SubprocessJobRunner;
import de.planmarshall.runtime.job.WorkerStart;

/**
 * The supervisor operations one stage's worker job needs (PM-CLIENT-5, Harness Profiles § Profile Verification; ADR
 * runtime-worker/033): start a composed {@link WorkerStart}, wait for the job's settlement, cancel it — the
 * {@code SIGTERM} of a held wait and the end of a cancelled run — and read its log.
 * <p>
 * The port exists so the worker adapter is testable without a supervisor, a real enrolment or a real harness: the
 * production adapter is {@link #of(SubprocessJobRunner, JobRecordStore)}, and a test scripts the same four operations.
 *
 * @since 0.1
 */
public interface WorkerJobs {

    /**
     * @param request the composed worker launch
     * @return the supervisor's answer: the started job, or the refusal it recorded
     */
    JobRunner.StartResult start(WorkerStart request);

    /**
     * @param jobId the job to wait for
     * @param wait  the longest one wait takes, so a raised cancel is read while the job still runs
     * @return the settled record; empty while the job still runs
     */
    Optional<JobRecord> awaitSettled(JobId jobId, Duration wait);

    /**
     * @param jobId the job to end
     * @param cause why the runtime ends it
     * @return whether the job was still running and the cancel was issued
     */
    boolean cancel(JobId jobId, JobRunner.CancelCause cause);

    /**
     * @param jobId a job
     * @return the path of the job's own log
     */
    Path logPath(JobId jobId);

    /**
     * @param runner the job runner that owns the supervisor
     * @param store  the store that holds the job's record and log
     * @return the production adapter, which delegates every operation to the supervisor
     * @throws NullPointerException if an argument is {@code null}
     */
    static WorkerJobs of(SubprocessJobRunner runner, JobRecordStore store) {
        Objects.requireNonNull(runner, "runner");
        Objects.requireNonNull(store, "store");
        return new WorkerJobs() {

            @Override
            public JobRunner.StartResult start(WorkerStart request) {
                return runner.startWorker(request);
            }

            @Override
            public Optional<JobRecord> awaitSettled(JobId jobId, Duration wait) {
                return runner.awaitSettled(jobId, wait);
            }

            @Override
            public boolean cancel(JobId jobId, JobRunner.CancelCause cause) {
                return runner.cancel(jobId, cause);
            }

            @Override
            public Path logPath(JobId jobId) {
                return store.logPath(jobId);
            }
        };
    }
}
