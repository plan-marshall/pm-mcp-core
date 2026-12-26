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

import de.cuioss.tools.logging.CuiLogger;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.spi.WorkerEndPort;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;

/**
 * The runtime's implementation of the engine port {@link WorkerEndPort} (PM-WORK-2; Runtime Lifecycle § Pausing and
 * Starting a Plan): it maps the kind of the request onto its {@link EndCause}, ends and fences the workers of the plan
 * or epic the request names, and cancels its open jobs for that cause.
 * <p>
 * The mapping is a table and not a {@code switch} over the port's constants: a kind added to the port before its
 * mapping exists compiles, reaches this class and is refused {@link #UNMAPPED_KIND}, instead of failing to compile and
 * leaving the caller without a defined answer. The two collaborators are the runtime's own seams — the one end path of
 * a generation and the job runner — and the assembly wires them; this class owns the mapping and the selection of the
 * scope's workers and jobs.
 * <p>
 * A plan's worker is found by the plan of its worktree, an epic's by the scope of the queue task it holds or, bound to
 * a chat, last served: a generation names no epic, and its job record belongs to the project. A task keeps its scope
 * when it is withdrawn, so the lookup answers also after the engine closed the epic's tasks.
 *
 * @since 0.1
 */
public final class PlanWorkerEnding implements WorkerEndPort {

    private static final CuiLogger LOGGER = new CuiLogger(PlanWorkerEnding.class);

    /** The reason of a request kind the port maps onto no end cause. */
    public static final String UNMAPPED_KIND = "kind_unmapped";

    private static final Map<String, EndCause> CAUSES = Map.of(PAUSE_AT_ONCE, EndCause.PAUSE_AT_ONCE,
            PLAN_ENDED, EndCause.PLAN_ENDED, CANCEL, EndCause.CANCELLED, RELEASED, EndCause.RELEASED);

    private final WorkerEnds workers;
    private final JobCancels jobs;

    /**
     * @param workers the runtime's one end path over the generations of a scope
     * @param jobs    the cancel path over the scope's job records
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
        var scope = new EndedScope(request.scope(), request.planId());
        var ended = workers.end(scope, cause);
        return new EndResult.Ended(ended + jobs.cancel(scope, cause.cancelCause()));
    }

    /**
     * The worker side over a supervisor's registry and the one end path: every non-terminal generation of the scope is
     * force-ended for the cause, which ends and fences it through the generation's own terminal state. A pause at once
     * spares the generation bound to a chat of the plan: a reply changes nothing, so the paused plan's chat goes on
     * and its reply is left; the plan's end ends it with the others.
     *
     * @param supervisor the supervisor whose registry holds the generations
     * @param ending     the one end path of a generation
     * @param tasks      the project's task queue, which tells the scope of a generation's task
     * @return the worker side of the port
     * @throws NullPointerException if an argument is {@code null}
     */
    public static WorkerEnds ending(WorkerSupervisor supervisor, WorkerEnding ending, QueueStore tasks) {
        Objects.requireNonNull(supervisor, "supervisor");
        Objects.requireNonNull(ending, "ending");
        Objects.requireNonNull(tasks, "tasks");
        return (scope, cause) -> {
            var ended = 0;
            for (var generation : supervisor.generations()) {
                var spared = cause == EndCause.PAUSE_AT_ONCE && generation.chat() != null;
                if (!generation.terminal() && !spared && serves(generation, scope, tasks)) {
                    ending.forceEnd(generation, cause);
                    ended++;
                }
            }
            return ended;
        };
    }

    private static boolean serves(WorkerGeneration generation, EndedScope scope, QueueStore tasks) {
        return switch (scope.type()) {
            case PLAN -> scope.id().equals(generation.planId());
            case EPIC -> epicTask(generation).flatMap(taskId -> read(tasks, taskId, generation))
                    .filter(task -> task.scope().type() == QueueTaskRecord.ScopeType.EPIC
                            && scope.id().equals(task.scope().id()))
                    .isPresent();
        };
    }

    /**
     * The queue record of a generation's task. One that cannot be read says nothing about its scope; it is logged, and
     * the other workers of the epic are ended all the same.
     */
    private static Optional<QueueTaskRecord> read(QueueStore tasks, String queueTaskId, WorkerGeneration generation) {
        try {
            return tasks.read(queueTaskId);
        } catch (StoreRefusal | UncheckedIOException e) {
            LOGGER.warn(e, WARN.WORKER_SCOPE_UNREADABLE, generation.generationId(), queueTaskId);
            return Optional.empty();
        }
    }

    /**
     * The task that says which epic a generation works for: the one it holds, or the last one a chat's generation
     * served, which waits for the next turn of the same chat. A generation of no chat that holds no task works for no
     * scope.
     */
    private static Optional<String> epicTask(WorkerGeneration generation) {
        var leased = generation.leasedTask();
        if (leased != null) {
            return Optional.of(leased);
        }
        return generation.chat() == null || generation.servedTasks().isEmpty() ? Optional.empty()
                : Optional.of(generation.servedTasks().getLast());
    }

    /**
     * The job side over the project's job records and the job runner: every queued or running job of the scope is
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
        return (scope, cause) -> {
            var type = switch (scope.type()) {
                case PLAN -> JobRecord.Scope.Type.PLAN;
                case EPIC -> JobRecord.Scope.Type.EPIC;
            };
            var cancelled = 0;
            for (var job : records.records()) {
                if (!job.status().isSettled()
                        && job.scope().type() == type
                        && scope.id().equals(job.scope().id())
                        && runner.cancel(job.jobId(), cause)) {
                    cancelled++;
                }
            }
            return cancelled;
        };
    }

    /**
     * The scope whose workers and jobs end.
     *
     * @param type whether the id names a plan or an epic
     * @param id   the plan or epic id
     * @since 0.1
     */
    public record EndedScope(EndRequest.Scope type, String id) {

        /** @throws NullPointerException if a component is {@code null} */
        public EndedScope {
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(id, "id");
        }
    }

    /**
     * The worker side of the port: ends and fences the workers of one scope for one end cause.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface WorkerEnds {

        /**
         * @param scope the plan or epic whose workers end
         * @param cause why they end
         * @return the number of workers the call ended
         */
        int end(EndedScope scope, EndCause cause);
    }

    /**
     * The job side of the port: cancels the open jobs of one scope for one cancel cause.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface JobCancels {

        /**
         * @param scope the plan or epic whose jobs are cancelled
         * @param cause why they are cancelled
         * @return the number of jobs whose end the runner accepted
         */
        int cancel(EndedScope scope, JobRunner.CancelCause cause);
    }
}
