/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.envelope;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.JobStarter;
import de.planmarshall.core.store.ChangeLedger;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;
import de.planmarshall.core.store.ChangeLedgerRecord.WorktreeShaFailure;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskWriter;
import de.planmarshall.core.store.ReferencesRecord.UnplannedChange;
import de.planmarshall.core.store.ReferencesStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.TaskSnapshot;
import de.planmarshall.core.store.WorkflowStatus;

/**
 * The server's own verification of a {@code submit:TASK-NNN} (PM-WF-11, PM-IMPL-7): the independent re-run of the
 * task's declared verification and the accepting transaction that records the Task Diff Record.
 * <p>
 * <em>The re-run.</em> {@link #start} starts the task's declared verification command again as a build job
 * through the engine port {@link JobStarter}, the build-job path that slots, queueing and gate honesty govern. The
 * request names the primitive {@value #PRIMITIVE_ID}, which the assembly's mapping resolves to a build job, and the state
 * {@code envelope.task.active} and carries the declared commands as arguments, {@value #ARGUMENT_VERB} for the first
 * and {@code verb_2}, {@code verb_3} and so on for the others; they are read from the task's record and from nothing
 * the worker submits. {@code start} answers the start, never the job's end: {@link Held} keeps the task
 * {@code in_progress} in {@code envelope.task.active} with the job as the state's {@code active_job} binding, and
 * {@link NotStarted} is an indeterminate verification, never a pass.
 * <p>
 * <em>The decision.</em> {@link #judge} is a pure function over the job's end outcome: {@code succeeded} accepts,
 * {@code failed} and {@code failed_unparsed} reject with the failing result, and every other end (refused, cancelled,
 * timed out, killed, indeterminate) is indeterminate and never a pass.
 * <p>
 * <em>The accepting transaction.</em> {@link #settle} stages, in the caller's one transaction of the plan scope and in
 * this order, the task record in status {@code completed} with its end snapshot, the {@code task_diff} row of the
 * change ledger, and the unplanned changes of that row in the references record. The caller commits; the journal makes
 * the three writes one, so an interrupted transaction leaves none or all of them. A decision that does not accept, a
 * boundary verdict other than {@link TaskBoundaryCheck.Within}, an empty measured diff of a task whose profile is not
 * read-only, and a task whose durable record is no longer the in-progress record the caller read, stage nothing and
 * append no row. Where the task's changed paths cannot be measured, because its end snapshot or the previous task's
 * is unavailable, or cannot be recorded, because one of them is a blank name the ledger refuses, the task is completed
 * with its snapshot and no row is appended, which {@link de.planmarshall.core.store.ChangeAttribution} reads as
 * {@code unavailable}.
 * <p>
 * The type starts and judges; it runs no build and reads no worktree. The job runtime behind the port, the mapping of
 * the arguments into the verified job's target and the wiring of the job's end to {@link #settle} belong to the
 * assembly.
 *
 * @since 0.1
 */
@UtilityClass
public class TaskSubmitVerification {

    /** The canonical name of the re-run's job primitive, which the assembly's mapping resolves to a build job. */
    public static final String PRIMITIVE_ID = "build.verify-task";

    /** The state the re-run's job is bound to, {@code envelope.task.active}. */
    public static final String STATE_ID = EnvelopeEntity.State.TASK_ACTIVE.wireName();

    /** The argument name of the first declared verification command. */
    public static final String ARGUMENT_VERB = "verb";

    /** The reason of a start that found no declared verification command. */
    public static final String NOT_DECLARED = "verification_not_declared";

    /** The reason of a start whose declared command is no legal argument value of the port. */
    public static final String COMMAND_INVALID = "verification_command_invalid";

    /**
     * What the start of the re-run answers.
     *
     * @since 0.1
     */
    public sealed interface Start permits Held, NotStarted {
    }

    /**
     * The re-run's job was started; the task is held in progress until the job ends.
     *
     * @param activeJob the {@code active_job} binding of {@code envelope.task.active}
     * @param request   the request the job was started with
     * @since 0.1
     */
    public record Held(WorkflowStatus.ActiveJob activeJob, JobStarter.StartRequest request) implements Start {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Held {
            Objects.requireNonNull(activeJob, "activeJob");
            Objects.requireNonNull(request, "request");
        }
    }

    /**
     * No job was started; the verification is indeterminate and the task stays in progress.
     *
     * @param reason why no job was started
     * @since 0.1
     */
    public record NotStarted(String reason) implements Start {

        /**
         * @throws NullPointerException if the reason is {@code null}
         */
        public NotStarted {
            Objects.requireNonNull(reason, "reason");
        }

        /** @return the decision a start without a job stands for: indeterminate, never a pass */
        public Decision decision() {
            return new Indeterminate(reason);
        }
    }

    /**
     * The decision over the re-run.
     *
     * @since 0.1
     */
    public sealed interface Decision permits Accept, Rejected, Indeterminate {
    }

    /**
     * The re-run passed; the accepting transaction runs.
     *
     * @since 0.1
     */
    public record Accept() implements Decision {
    }

    /**
     * The re-run failed; the task stays in progress, no row is appended and the submit is answered {@code rejected}.
     *
     * @param outcome the failing result of the re-run
     * @since 0.1
     */
    public record Rejected(Outcome outcome) implements Decision {

        /**
         * @throws NullPointerException if the outcome is {@code null}
         */
        public Rejected {
            Objects.requireNonNull(outcome, "outcome");
        }
    }

    /**
     * The re-run cannot be judged; it is never a pass.
     *
     * @param reason why the re-run cannot be judged
     * @since 0.1
     */
    public record Indeterminate(String reason) implements Decision {

        /**
         * @throws NullPointerException if the reason is {@code null}
         */
        public Indeterminate {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * Builds the request of the re-run from the task's declaration alone.
     *
     * @param scopeId the plan the task belongs to
     * @param task    the submitted task
     * @return the request; empty when a declared command is no legal argument value of the port
     * @throws NullPointerException     if the task is {@code null}
     * @throws IllegalArgumentException if the task declares no verification command
     */
    public static Optional<JobStarter.StartRequest> startRequest(@Nullable String scopeId, PlanTaskRecord task) {
        Objects.requireNonNull(task, "task");
        var verification = task.verification();
        if (verification == null || verification.commands().isEmpty()) {
            throw new IllegalArgumentException("The task declares no verification command: " + task.taskId());
        }
        var request = JobStarter.StartRequest.builder().scopeId(scopeId).stateId(STATE_ID)
                .primitiveId(PRIMITIVE_ID);
        var commands = verification.commands();
        for (var index = 0; index < commands.size(); index++) {
            request.argument(index == 0 ? ARGUMENT_VERB : ARGUMENT_VERB + "_" + (index + 1), commands.get(index));
        }
        try {
            return Optional.of(request.build());
        } catch (IllegalArgumentException _) {
            return Optional.empty();
        }
    }

    /**
     * Starts the independent re-run of the task's declared verification.
     *
     * @param starter the engine port that starts the build job
     * @param scopeId the plan the task belongs to
     * @param task    the submitted task, in progress
     * @return {@link Held} with the {@code active_job} binding, or {@link NotStarted} when the task declares no
     *         usable verification command or the runtime refused the start
     * @throws NullPointerException     if the starter or the task is {@code null}
     * @throws IllegalArgumentException if the task is not in progress
     */
    public static Start start(JobStarter starter, @Nullable String scopeId, PlanTaskRecord task) {
        Objects.requireNonNull(starter, "starter");
        Objects.requireNonNull(task, "task");
        if (task.status() != PlanTaskRecord.Status.IN_PROGRESS) {
            throw new IllegalArgumentException(
                    "Only a task in progress is verified: " + task.status().wireName());
        }
        var verification = task.verification();
        if (verification == null || verification.commands().isEmpty()) {
            return new NotStarted(NOT_DECLARED);
        }
        var request = startRequest(scopeId, task);
        if (request.isEmpty()) {
            return new NotStarted(COMMAND_INVALID);
        }
        return switch (starter.start(request.get())) {
            case JobStarter.StartResult.Started(var jobId) ->
                new Held(new WorkflowStatus.ActiveJob(STATE_ID, jobId), request.get());
            case JobStarter.StartResult.Refused(var reason) -> new NotStarted(reason);
        };
    }

    /**
     * Decides over the end of the re-run's job.
     *
     * @param end the end outcome of the job
     * @return {@link Accept} for a passing end, {@link Rejected} for a failing one, {@link Indeterminate} for an end
     *         that cannot be judged
     * @throws NullPointerException if the outcome is {@code null}
     */
    public static Decision judge(Outcome end) {
        Objects.requireNonNull(end, "end");
        return switch (end) {
            case SUCCEEDED -> new Accept();
            case FAILED, FAILED_UNPARSED -> new Rejected(end);
            case REFUSED, CANCELLED, TIMED_OUT, KILLED, INDETERMINATE -> new Indeterminate(end.wireName());
        };
    }

    /**
     * What the accepting transaction records.
     *
     * @param task               the submitted task as the caller read it, in progress
     * @param planTasks          the plan's tasks, from which the previous task's end snapshot is read
     * @param endSnapshot        the snapshot taken at the submit
     * @param boundary           the verdict of the boundary check of the submit
     * @param worktreeSha        the working-tree digest at the submit, or {@code unavailable}
     * @param worktreeShaFailure why the digest is unavailable; non-null exactly then
     * @param at                 the instant of the transaction
     * @since 0.1
     */
    @Builder
    public record Acceptance(PlanTaskRecord task, List<PlanTaskRecord> planTasks, TaskSnapshot endSnapshot,
    TaskBoundaryCheck.Verdict boundary, String worktreeSha, @Nullable WorktreeShaFailure worktreeShaFailure, Instant at) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Acceptance {
            Objects.requireNonNull(task, "task");
            planTasks = List.copyOf(Objects.requireNonNull(planTasks, "planTasks"));
            Objects.requireNonNull(endSnapshot, "endSnapshot");
            Objects.requireNonNull(boundary, "boundary");
            Objects.requireNonNull(worktreeSha, "worktreeSha");
            Objects.requireNonNull(at, "at");
        }
    }

    /**
     * What the accepting transaction staged.
     *
     * @since 0.1
     */
    public sealed interface Settlement permits Completed, NotAccepted, BoundaryRefused {
    }

    /**
     * Nothing was staged: the boundary check of the submit did not answer {@link TaskBoundaryCheck.Within}.
     *
     * @param verdict the breach or the empty diff that refuses the submit
     * @since 0.1
     */
    public record BoundaryRefused(TaskBoundaryCheck.Verdict verdict) implements Settlement {

        /**
         * @throws NullPointerException     if the verdict is {@code null}
         * @throws IllegalArgumentException if the verdict is {@link TaskBoundaryCheck.Within}
         */
        public BoundaryRefused {
            Objects.requireNonNull(verdict, "verdict");
            if (verdict instanceof TaskBoundaryCheck.Within) {
                throw new IllegalArgumentException("A submit within its boundary is not refused by it");
            }
        }
    }

    /**
     * The submit was accepted and its writes are staged in the caller's transaction.
     *
     * @param task             the completed task record
     * @param taskDiffRow      the appended Task Diff Record; {@code null} when the changed paths could not be measured
     * @param unplannedChanges the unplanned changes recorded for the row; {@code null} when they could not be
     *                         recorded, because the plan has no references record or its store refused the write
     * @since 0.1
     */
    public record Completed(PlanTaskRecord task, @Nullable ChangeLedgerRecord taskDiffRow,
    @Nullable List<UnplannedChange> unplannedChanges) implements Settlement {

        /**
         * @throws NullPointerException if the task is {@code null}
         */
        public Completed {
            Objects.requireNonNull(task, "task");
            unplannedChanges = unplannedChanges == null ? null : List.copyOf(unplannedChanges);
        }

        /**
         * @return the unplanned changes recorded for the row, empty as a list when the row adds none; empty as an
         *         answer when they could not be recorded, which the caller reports and never reads as none
         */
        public Optional<List<UnplannedChange>> unplanned() {
            return Optional.ofNullable(unplannedChanges);
        }

        /** @return the appended Task Diff Record; empty when the changed paths could not be measured */
        public Optional<ChangeLedgerRecord> row() {
            return Optional.ofNullable(taskDiffRow);
        }
    }

    /**
     * Nothing was staged: the decision did not accept, or the task's durable record is no longer the in-progress
     * record the caller read.
     *
     * @param decision the decision that held the submit back
     * @since 0.1
     */
    public record NotAccepted(Decision decision) implements Settlement {

        /** The reason of a settlement refused because the durable task record changed. */
        public static final String TASK_RECORD_CHANGED = "task_record_changed";

        /**
         * @throws NullPointerException if the decision is {@code null}
         */
        public NotAccepted {
            Objects.requireNonNull(decision, "decision");
        }
    }

    /**
     * Runs the accepting transaction of a submit whose re-run was decided.
     *
     * @param decision    the decision over the re-run's end
     * @param transaction the caller's open transaction of the plan scope
     * @param ledger      the plan's change ledger
     * @param references  the plan's references store
     * @param acceptance  what the transaction records
     * @return {@link Completed} with what was staged, or {@link NotAccepted} or {@link BoundaryRefused} when nothing
     *         was staged
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the transaction belongs to another scope
     */
    public static Settlement settle(Decision decision, ScopeTransaction transaction, ChangeLedger ledger,
            ReferencesStore references, Acceptance acceptance) {
        Objects.requireNonNull(decision, "decision");
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(ledger, "ledger");
        Objects.requireNonNull(references, "references");
        Objects.requireNonNull(acceptance, "acceptance");
        if (!(decision instanceof Accept)) {
            return new NotAccepted(decision);
        }
        if (!(acceptance.boundary() instanceof TaskBoundaryCheck.Within)) {
            return new BoundaryRefused(acceptance.boundary());
        }
        var task = acceptance.task();
        var previousEnd = PlanTaskRecord.previousEndSnapshot(acceptance.planTasks(), task.taskId());
        var changedPaths = acceptance.endSnapshot().changedPathsSince(previousEnd.orElse(null));
        if (changedPaths.isPresent() && changedPaths.get().isEmpty() && !task.profile().readOnly()) {
            return new BoundaryRefused(new TaskBoundaryCheck.EmptyDiff());
        }
        var completed = PlanTaskWriter.complete(transaction, task, acceptance.endSnapshot());
        if (completed.isEmpty()) {
            return new NotAccepted(new Indeterminate(NotAccepted.TASK_RECORD_CHANGED));
        }
        if (changedPaths.isEmpty() || changedPaths.get().stream().anyMatch(String::isBlank)) {
            return new Completed(completed.get(), null, List.of());
        }
        var row = ChangeLedgerRecord.taskDiff(task.taskId(), task.deliverableId(), changedPaths.get(),
                acceptance.worktreeSha(), acceptance.worktreeShaFailure(), acceptance.at());
        ledger.append(transaction, row);
        var unplanned = UnplannedChanges.stage(transaction, references, row, acceptance.at());
        return new Completed(completed.get(), row, unplanned.orElse(null));
    }
}
