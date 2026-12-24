/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import java.util.Map;
import java.util.Objects;

import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.spi.WorkerEndPort;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;

/**
 * The runtime's implementation of the engine port {@link WorkerEndPort} (PM-WORK-2; Runtime Lifecycle § Pausing and
 * Starting a Plan): it maps the kind of the request onto its {@link EndCause}, ends and fences the plan's workers and
 * cancels the plan's open jobs for that cause.
 * <p>
 * The mapping is a table and not a {@code switch} over the port's constants: a kind added to the port before its
 * mapping exists compiles, reaches this class and is refused {@link #UNMAPPED_KIND}, instead of failing to compile and
 * leaving the caller without a defined answer. The two collaborators are the runtime's own seams — the one end path of
 * a generation and the job runner — and the assembly wires them; this class owns the mapping and the selection of the
 * plan's workers and jobs.
 *
 * @since 0.1
 */
public final class PlanWorkerEnding implements WorkerEndPort {

    /** The reason of a request kind the port maps onto no end cause. */
    public static final String UNMAPPED_KIND = "kind_unmapped";

    private static final Map<String, EndCause> CAUSES = Map.of(PAUSE_AT_ONCE, EndCause.PAUSE_AT_ONCE,
            PLAN_ENDED, EndCause.PLAN_ENDED);

    private final WorkerEnds workers;
    private final JobCancels jobs;

    /**
     * @param workers the runtime's one end path over the generations of a plan
     * @param jobs    the cancel path over the plan's job records
     * @throws NullPointerException if a collaborator is {@code null}
     */
    public PlanWorkerEnding(WorkerEnds workers, JobCancels jobs) {
        this.workers = Objects.requireNonNull(workers, "workers");
        this.jobs = Objects.requireNonNull(jobs, "jobs");
    }

    @Override
    public EndResult end(EndRequest request) {
        Objects.requireNonNull(request, "request");
        var cause = CAUSES.get(request.kind());
        if (cause == null) {
            return new EndResult.Refused(UNMAPPED_KIND);
        }
        workers.end(request.planId(), cause);
        return new EndResult.Ended(jobs.cancel(request.planId(), cause.cancelCause()));
    }

    /**
     * The worker side over a supervisor's registry and the one end path: every non-terminal generation of the plan is
     * force-ended for the cause, which ends and fences it through the generation's own terminal state. A pause at once
     * spares the generation bound to a chat of the plan: a reply changes nothing, so the paused plan's chat goes on
     * and its reply is left; the plan's end ends it with the others.
     *
     * @param supervisor the supervisor whose registry holds the generations
     * @param ending     the one end path of a generation
     * @return the worker side of the port
     * @throws NullPointerException if an argument is {@code null}
     */
    public static WorkerEnds ending(WorkerSupervisor supervisor, WorkerEnding ending) {
        Objects.requireNonNull(supervisor, "supervisor");
        Objects.requireNonNull(ending, "ending");
        return (planId, cause) -> {
            for (var generation : supervisor.generations()) {
                var spared = cause == EndCause.PAUSE_AT_ONCE && generation.chat() != null;
                if (!generation.terminal() && planId.equals(generation.planId()) && !spared) {
                    ending.forceEnd(generation, cause);
                }
            }
        };
    }

    /**
     * The job side over the project's job records and the job runner: every queued or running job of the plan is
     * cancelled for the cause, and every cancel the runner accepted counts.
     *
     * @param records the project's job records
     * @param runner  the job runner
     * @return the job side of the port
     * @throws NullPointerException if an argument is {@code null}
     */
    public static JobCancels cancelling(JobRecordStore records, JobRunner<?, ?> runner) {
        Objects.requireNonNull(records, "records");
        Objects.requireNonNull(runner, "runner");
        return (planId, cause) -> {
            var cancelled = 0;
            for (var job : records.records()) {
                if (!job.status().isSettled()
                        && job.scope().type() == JobRecord.Scope.Type.PLAN
                        && planId.equals(job.scope().id())
                        && runner.cancel(job.jobId(), cause)) {
                    cancelled++;
                }
            }
            return cancelled;
        };
    }

    /**
     * The worker side of the port: ends and fences the workers of one plan for one end cause.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface WorkerEnds {

        /**
         * @param planId the plan whose workers end
         * @param cause  why they end
         */
        void end(String planId, EndCause cause);
    }

    /**
     * The job side of the port: cancels the open jobs of one plan for one cancel cause.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface JobCancels {

        /**
         * @param planId the plan whose jobs are cancelled
         * @param cause  why they are cancelled
         * @return the number of jobs whose end the runner accepted
         */
        int cancel(String planId, JobRunner.CancelCause cause);
    }
}
