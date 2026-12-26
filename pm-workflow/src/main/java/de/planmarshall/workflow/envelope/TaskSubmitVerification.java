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
import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.OwnCall;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskRecord.VerificationState;
import de.planmarshall.core.store.PlanTaskWriter;
import de.planmarshall.core.store.ReferencesRecord.UnplannedChange;
import de.planmarshall.core.store.ReferencesStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.TaskChangeSet;
import de.planmarshall.core.store.TaskSnapshot;
import de.planmarshall.core.store.TaskSubmit;
import de.planmarshall.core.store.WorkflowStatus;

/**
 * The server's own verification of a {@code submit:TASK-NNN} (PM-WF-11, PM-IMPL-7): the checks of the submit, the hold
 * of the task while the independent re-run of its declared verification runs, and the accepting transaction that
 * records the Task Diff Record and the own calls.
 * <p>
 * <em>The submit.</em> {@link #submit} judges a submit from the facts taken once at the call: the end snapshot, the
 * working-tree digest, the observations of the site and the own calls. It answers a task whose submit is already held
 * with the running job and starts none ({@link AlreadyHeld}); it refuses a boundary breach and the empty diff of a
 * task that must change something ({@link BoundaryRefused}) and an own call that fails a server check
 * ({@link OwnCallsRefused}); it leaves a submit whose own end snapshot could not be taken, or whose task requires a
 * verification command and declares none, indeterminate ({@link Unjudged}), which changes nothing durable. A task
 * whose profile requires no command and that declares none has nothing to re-run: its submit runs the accepting
 * transaction at once and the task is completed as {@code unverified}, never as passed ({@link Unverified}). Every
 * other submit stages the held submit in the task's record, with the facts and no job yet ({@link Intended}): the
 * durable intent of the start.
 * <p>
 * <em>The re-run.</em> After the caller committed the intent, {@link #start} starts the task's declared verification
 * command again as a build job through the engine port {@link JobStarter}, the build-job path that slots, queueing and
 * gate honesty govern. The request names the primitive {@value #PRIMITIVE_ID}, which the assembly's mapping resolves
 * to a build job, and the state {@code envelope.task.active} and carries the declared commands as arguments,
 * {@value #ARGUMENT_VERB} for the first and {@code verb_2}, {@code verb_3} and so on for the others; they are read from
 * the task's record and from nothing the worker submits. {@code start} answers the start, never the job's end.
 * {@link #bind} then writes the job's identifier to the held submit, the {@code active_job} binding of
 * {@code envelope.task.active}; a start the runtime refused is released with {@link #release} and is an indeterminate
 * verification, never a pass.
 * <p>
 * <em>The decision.</em> {@link #judge} is a pure function over the job's end outcome and names the job it judged:
 * {@code succeeded} accepts, {@code failed} and {@code failed_unparsed} reject with the failing result, and every
 * other end (refused, cancelled, timed out, killed, indeterminate) is indeterminate and never a pass.
 * <p>
 * <em>The accepting transaction.</em> {@link #settle} reads the facts of the submit from the held submit of the task's
 * durable record, never from a new snapshot, and accepts only the job that record names; the end of another job is
 * refused and stages nothing. It stages, in the caller's one transaction of the plan scope and in this order, the
 * decision-log records of the own calls, the task record in status {@code completed} with its end snapshot, its
 * verification state and the recorded own calls, the {@code task_diff} row of the change ledger, and the unplanned
 * changes of that row in the references record. The caller commits; the journal makes the writes one, so an
 * interrupted transaction leaves none or all of them. A decision that does not accept releases the hold, so that the
 * next submit takes its own facts, and appends no row. Where the task's changed paths cannot be measured, or cannot be
 * recorded because one of them is a blank name the ledger refuses, the task is completed with its snapshot and no row
 * is appended, which {@link de.planmarshall.core.store.ChangeAttribution} reads as {@code unavailable}; the unplanned
 * changes are then unknown, never none.
 * <p>
 * <em>What the caller commits.</em> A transaction without a target cannot be committed, so every answer says whether
 * it staged something ({@link Submitted#staged()}, {@link Settlement#staged()}; {@link #bind} and {@link #release}
 * answer the staged record or nothing). The caller commits exactly then.
 * <p>
 * <em>The crash windows.</em> Before the intent is committed nothing is durable and a repeated submit is a first one.
 * Between the intent and the binding the record holds a submit without a job: the job may run or not, so the record
 * binds none, a repeated submit replaces the intent with its own facts and starts its own job, and the end of the
 * unbound job is refused as another job's. Once the job is bound, a repeated submit is answered with it and the job's
 * end settles from the stored facts, also in another process.
 * <p>
 * The type judges and stages; it runs no build, reads no worktree and commits nothing. The job runtime behind the
 * port, the mapping of the arguments into the verified job's target, the taking of the snapshots and the wiring of the
 * job's end to {@link #settle} belong to the assembly.
 *
 * @since 0.1
 */
@UtilityClass
public class TaskSubmitVerification {

    private static final String ARG_TRANSACTION = "transaction";

    private static final String ARG_JOB_ID = "jobId";

    private static final String ARG_REASON = "reason";

    /** The canonical name of the re-run's job primitive, which the assembly's mapping resolves to a build job. */
    public static final String PRIMITIVE_ID = "build.verify-task";

    /** The state the re-run's job is bound to, {@code envelope.task.active}. */
    public static final String STATE_ID = EnvelopeEntity.State.TASK_ACTIVE.wireName();

    /** The argument name of the first declared verification command. */
    public static final String ARGUMENT_VERB = "verb";

    /** The reason of a submit of a task that requires a verification command and declares none. */
    public static final String NOT_DECLARED = "verification_not_declared";

    /** The reason of a submit whose declared command is no legal argument value of the port. */
    public static final String COMMAND_INVALID = "verification_command_invalid";

    /** The reason of a settlement refused because the durable task record changed. */
    public static final String TASK_RECORD_CHANGED = "task_record_changed";

    /** The reason of a settlement refused because the judged job is not the job the held submit names. */
    public static final String ANOTHER_JOB = "another_job";

    /** The reason of a settlement refused because the decision log refused the records of the own calls. */
    public static final String DECISION_LOG_REFUSED = "decision_log_refused";

    /**
     * The reason of a settlement over a held submit that names no job yet: the intent is recorded and its binding is
     * not, so the caller settles again once the binding is committed.
     */
    public static final String SUBMIT_UNBOUND = "submit_unbound";

    /**
     * The stores of the plan the accepting transaction writes.
     *
     * @param ledger     the plan's change ledger
     * @param references the plan's references store
     * @param decisions  the plan's decision log
     * @since 0.1
     */
    public record Stores(ChangeLedger ledger, ReferencesStore references, DecisionLog decisions) {

        /** @throws NullPointerException if a store is {@code null} */
        public Stores {
            Objects.requireNonNull(ledger, "ledger");
            Objects.requireNonNull(references, "references");
            Objects.requireNonNull(decisions, "decisions");
        }
    }

    /**
     * The facts of one {@code submit:TASK-NNN}, taken once at the call.
     *
     * @param scopeId            the plan the task belongs to
     * @param task               the submitted task as the caller read it, in progress
     * @param planTasks          the plan's tasks as the caller read them, from which the predecessor's end is read
     * @param endSnapshot        the snapshot taken at the submit
     * @param site               the observations of the site for the boundary check; its profile and paths are
     *                           replaced by the task's own
     * @param worktreeSha        the working-tree digest at the submit, or {@code unavailable}
     * @param worktreeShaFailure why the digest is unavailable; non-null exactly then
     * @param ownCalls           the own calls the submit stated, as {@link OwnCalls#read} read them
     * @param intent             the plan's current intent record
     * @param outline            the plan's current outline
     * @param ownCallContext     who submits, for the records of the own calls
     * @param at                 the instant of the submit
     * @since 0.1
     */
    @Builder
    public record Submission(@Nullable String scopeId, PlanTaskRecord task, List<PlanTaskRecord> planTasks,
    TaskSnapshot endSnapshot, TaskBoundaryCheck.Inputs site, String worktreeSha,
    @Nullable WorktreeShaFailure worktreeShaFailure, List<OwnCall> ownCalls, IntentRecord intent,
    OutlineRecord outline, OwnCallRecords.Context ownCallContext, Instant at) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the task is not in progress
         */
        public Submission {
            Objects.requireNonNull(task, "task");
            planTasks = List.copyOf(Objects.requireNonNull(planTasks, "planTasks"));
            Objects.requireNonNull(endSnapshot, "endSnapshot");
            Objects.requireNonNull(site, "site");
            Objects.requireNonNull(worktreeSha, "worktreeSha");
            ownCalls = List.copyOf(Objects.requireNonNull(ownCalls, "ownCalls"));
            Objects.requireNonNull(intent, "intent");
            Objects.requireNonNull(outline, "outline");
            Objects.requireNonNull(ownCallContext, "ownCallContext");
            Objects.requireNonNull(at, "at");
            if (task.status() != PlanTaskRecord.Status.IN_PROGRESS) {
                throw new IllegalArgumentException(
                        "Only a task in progress is submitted: " + task.status().wireName());
            }
        }
    }

    /**
     * What a submit answers.
     *
     * @since 0.1
     */
    public sealed interface Submitted
            permits Intended, AlreadyHeld, BoundaryRefused, OwnCallsRefused, Unjudged, Unverified {

        /** @return whether the submit staged a write in the caller's transaction, which the caller then commits */
        default boolean staged() {
            return false;
        }
    }

    /**
     * The held submit is staged without a job: once the caller committed, the re-run is started with the request.
     *
     * @param task    the task record carrying the held submit
     * @param request the request of the re-run's job
     * @since 0.1
     */
    public record Intended(PlanTaskRecord task, JobStarter.StartRequest request) implements Submitted {

        /** @throws NullPointerException if a component is {@code null} */
        public Intended {
            Objects.requireNonNull(task, "task");
            Objects.requireNonNull(request, "request");
        }

        @Override
        public boolean staged() {
            return true;
        }
    }

    /**
     * The task's submit is held already: the answer is the running job, and no job is started.
     *
     * @param activeJob the {@code active_job} binding of {@code envelope.task.active}
     * @since 0.1
     */
    public record AlreadyHeld(WorkflowStatus.ActiveJob activeJob) implements Submitted {

        /** @throws NullPointerException if the binding is {@code null} */
        public AlreadyHeld {
            Objects.requireNonNull(activeJob, "activeJob");
        }
    }

    /**
     * Nothing was staged: the boundary check of the submit did not answer {@link TaskBoundaryCheck.Within}.
     *
     * @param verdict the breach or the empty diff that refuses the submit
     * @since 0.1
     */
    public record BoundaryRefused(TaskBoundaryCheck.Verdict verdict) implements Submitted {

        /**
         * @throws NullPointerException     if the verdict is {@code null}
         * @throws IllegalArgumentException if the verdict is {@link TaskBoundaryCheck.Within} or the indeterminate
         *                                  {@link TaskBoundaryCheck.SnapshotUnavailable}
         */
        public BoundaryRefused {
            Objects.requireNonNull(verdict, "verdict");
            if (verdict instanceof TaskBoundaryCheck.Within
                    || verdict instanceof TaskBoundaryCheck.SnapshotUnavailable) {
                throw new IllegalArgumentException("Only a breach or an empty diff refuses a submit");
            }
        }
    }

    /**
     * Nothing was staged: an own call failed a server check; the submit is refused {@code invalid_link_args}.
     *
     * @param violation the first violation, naming the item
     * @since 0.1
     */
    public record OwnCallsRefused(OwnCallChecks.Violation violation) implements Submitted {

        /** @throws NullPointerException if the violation is {@code null} */
        public OwnCallsRefused {
            Objects.requireNonNull(violation, "violation");
        }
    }

    /**
     * Nothing was staged: the submit cannot be judged, the task stays in progress, and a repeated submit takes its own
     * facts.
     *
     * @param reason why the submit cannot be judged
     * @since 0.1
     */
    public record Unjudged(String reason) implements Submitted {

        /** @throws NullPointerException if the reason is {@code null} */
        public Unjudged {
            Objects.requireNonNull(reason, ARG_REASON);
        }

        /** @return the decision an unjudged submit stands for: indeterminate, never a pass */
        public Decision decision() {
            return new Indeterminate(null, reason);
        }
    }

    /**
     * The task needs no verification command and declares none: nothing was run, and the accepting transaction is
     * staged with the task completed as {@code unverified}.
     *
     * @param settlement what the accepting transaction staged, or why it staged nothing
     * @since 0.1
     */
    public record Unverified(Settlement settlement) implements Submitted {

        /** @throws NullPointerException if the settlement is {@code null} */
        public Unverified {
            Objects.requireNonNull(settlement, "settlement");
        }

        @Override
        public boolean staged() {
            return settlement.staged();
        }
    }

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
            Objects.requireNonNull(reason, ARG_REASON);
        }

        /** @return the decision a start without a job stands for: indeterminate, never a pass */
        public Decision decision() {
            return new Indeterminate(null, reason);
        }
    }

    /**
     * The decision over the re-run.
     *
     * @since 0.1
     */
    public sealed interface Decision permits Accept, Rejected, Indeterminate {

        /** @return the job the decision judged; empty for a decision that judged no job */
        Optional<String> job();
    }

    /**
     * The re-run passed; the accepting transaction runs for the job named.
     *
     * @param jobId the job whose end was judged
     * @since 0.1
     */
    public record Accept(String jobId) implements Decision {

        /** @throws NullPointerException if the job is {@code null} */
        public Accept {
            Objects.requireNonNull(jobId, ARG_JOB_ID);
        }

        @Override
        public Optional<String> job() {
            return Optional.of(jobId);
        }
    }

    /**
     * The re-run failed; the task stays in progress, no row is appended and the submit is answered {@code rejected}.
     *
     * @param jobId   the job whose end was judged
     * @param outcome the failing result of the re-run
     * @since 0.1
     */
    public record Rejected(String jobId, Outcome outcome) implements Decision {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Rejected {
            Objects.requireNonNull(jobId, ARG_JOB_ID);
            Objects.requireNonNull(outcome, "outcome");
        }

        @Override
        public Optional<String> job() {
            return Optional.of(jobId);
        }
    }

    /**
     * The re-run cannot be judged; it is never a pass.
     *
     * @param jobId  the job whose end was judged; {@code null} when no job was started
     * @param reason why the re-run cannot be judged
     * @since 0.1
     */
    public record Indeterminate(@Nullable String jobId, String reason) implements Decision {

        /**
         * @throws NullPointerException if the reason is {@code null}
         */
        public Indeterminate {
            Objects.requireNonNull(reason, ARG_REASON);
        }

        @Override
        public Optional<String> job() {
            return Optional.ofNullable(jobId);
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
        if (!declaresCommand(task)) {
            throw new IllegalArgumentException("The task declares no verification command: " + task.taskId());
        }
        var request = JobStarter.StartRequest.builder().scopeId(scopeId).stateId(STATE_ID)
                .primitiveId(PRIMITIVE_ID);
        var commands = Objects.requireNonNull(task.verification(), "verification").commands();
        for (var index = 0; index < commands.size(); index++) {
            request.argument(index == 0 ? ARGUMENT_VERB : ARGUMENT_VERB + "_" + (index + 1), commands.get(index));
        }
        try {
            return Optional.of(request.build());
        } catch (IllegalArgumentException _) {
            return Optional.empty();
        }
    }

    private static boolean declaresCommand(PlanTaskRecord task) {
        var verification = task.verification();
        return verification != null && !verification.commands().isEmpty();
    }

    /**
     * Judges one submit and stages what it leaves: the held submit without a job, or, for a task that has nothing to
     * re-run, the accepting transaction.
     *
     * @param transaction the caller's open transaction of the plan scope
     * @param stores      the plan's stores
     * @param submission  the facts of the submit
     * @return what the submit answers
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the transaction belongs to another scope
     */
    public static Submitted submit(ScopeTransaction transaction, Stores stores, Submission submission) {
        Objects.requireNonNull(transaction, ARG_TRANSACTION);
        Objects.requireNonNull(stores, "stores");
        Objects.requireNonNull(submission, "submission");
        var task = submission.task();
        var durable = PlanTaskWriter.durable(transaction, task.taskId());
        if (durable.isEmpty() || !durable.get().equals(task)) {
            return new Unjudged(TASK_RECORD_CHANGED);
        }
        var bound = task.heldSubmit().flatMap(TaskSubmit::job);
        if (bound.isPresent()) {
            return new AlreadyHeld(new WorkflowStatus.ActiveJob(STATE_ID, bound.get()));
        }
        var end = submission.endSnapshot();
        var changeSet = TaskChangeSet.of(submission.planTasks(), task, end);
        var snapshotPaths = end.measured() ? end.entries().stream().map(TaskSnapshot.Entry::path).toList() : null;
        var verdict = TaskBoundaryCheck.check(submission.site().toBuilder().profile(task.profile())
                .changedPaths(changeSet.changedPaths()).snapshotPaths(snapshotPaths).build());
        if (verdict instanceof TaskBoundaryCheck.SnapshotUnavailable || snapshotPaths == null) {
            return verdict instanceof TaskBoundaryCheck.FootprintViolation ? new BoundaryRefused(verdict)
                    : new Unjudged(TaskBoundaryCheck.SnapshotUnavailable.REASON);
        }
        if (!(verdict instanceof TaskBoundaryCheck.Within)) {
            return new BoundaryRefused(verdict);
        }
        var violation = OwnCallChecks.check(submission.ownCalls(), submission.intent(), submission.outline(),
                changeSet.changed().orElse(snapshotPaths));
        if (violation.isPresent()) {
            return new OwnCallsRefused(violation.get());
        }
        var held = TaskSubmit.builder().end(end).worktreeSha(submission.worktreeSha())
                .worktreeShaFailure(submission.worktreeShaFailure()).ownCalls(submission.ownCalls())
                .submittedAt(submission.at()).build();
        if (!declaresCommand(task)) {
            return task.requiresVerificationCommand() ? new Unjudged(NOT_DECLARED)
                    : new Unverified(accept(transaction, stores, task, held, VerificationState.UNVERIFIED,
                    new Acceptance(task, submission.planTasks(), submission.ownCallContext(),
                            submission.at())));
        }
        var request = startRequest(submission.scopeId(), task);
        if (request.isEmpty()) {
            return new Unjudged(COMMAND_INVALID);
        }
        return PlanTaskWriter.hold(transaction, task, task.withSubmit(held))
                .<Submitted>map(intended -> new Intended(intended, request.get()))
                .orElseGet(() -> new Unjudged(TASK_RECORD_CHANGED));
    }

    /**
     * Starts the independent re-run of the task's declared verification, after the caller committed the intent.
     *
     * @param starter  the engine port that starts the build job
     * @param intended the staged intent of the submit
     * @return {@link Held} with the {@code active_job} binding, or {@link NotStarted} when the runtime refused the
     *         start
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Start start(JobStarter starter, Intended intended) {
        Objects.requireNonNull(starter, "starter");
        Objects.requireNonNull(intended, "intended");
        return switch (starter.start(intended.request())) {
            case JobStarter.StartResult.Started(var jobId) ->
                new Held(new WorkflowStatus.ActiveJob(STATE_ID, jobId), intended.request());
            case JobStarter.StartResult.Refused(var reason) -> new NotStarted(reason);
        };
    }

    /**
     * Stages the job of a started re-run in the held submit: the binding of the job with the task.
     *
     * @param transaction the caller's open transaction of the plan scope
     * @param intended    the intent the job was started for
     * @param held        the started job
     * @return the task record bound to the job; empty when the durable record is no longer the intent, so the job is
     *         bound to nothing and its end will be refused as another job's. A job that ends before this binding is
     *         committed is not settled: {@link #settle} answers {@link #SUBMIT_UNBOUND} and the caller settles again
     *         after the commit
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Optional<PlanTaskRecord> bind(ScopeTransaction transaction, Intended intended, Held held) {
        Objects.requireNonNull(transaction, ARG_TRANSACTION);
        Objects.requireNonNull(intended, "intended");
        Objects.requireNonNull(held, "held");
        var task = intended.task();
        var submit = task.heldSubmit().orElseThrow(
                () -> new IllegalArgumentException("An intent carries its held submit: " + task.taskId()));
        return PlanTaskWriter.hold(transaction, task, task.withSubmit(submit.boundTo(held.activeJob().jobId())));
    }

    /**
     * Stages the release of a hold whose re-run was not started or did not pass, so the next submit takes its own
     * facts.
     *
     * @param transaction the caller's open transaction of the plan scope
     * @param task        the task record carrying the held submit, as the caller read it
     * @return the task record without the hold; empty when the durable record is no longer the given one
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Optional<PlanTaskRecord> release(ScopeTransaction transaction, PlanTaskRecord task) {
        Objects.requireNonNull(transaction, ARG_TRANSACTION);
        Objects.requireNonNull(task, "task");
        return PlanTaskWriter.hold(transaction, task, task.withSubmit(null));
    }

    /**
     * Decides over the end of the re-run's job.
     *
     * @param jobId the job that ended
     * @param end   the end outcome of the job
     * @return {@link Accept} for a passing end, {@link Rejected} for a failing one, {@link Indeterminate} for an end
     *         that cannot be judged, each naming the job
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Decision judge(String jobId, Outcome end) {
        Objects.requireNonNull(jobId, ARG_JOB_ID);
        Objects.requireNonNull(end, "end");
        return switch (end) {
            case SUCCEEDED -> new Accept(jobId);
            case FAILED, FAILED_UNPARSED -> new Rejected(jobId, end);
            case REFUSED, CANCELLED, TIMED_OUT, KILLED, INDETERMINATE -> new Indeterminate(jobId, end.wireName());
        };
    }

    /**
     * What the accepting transaction is run with, besides the facts the held submit keeps.
     *
     * @param task           the submitted task as the caller read it, in progress, with its held submit
     * @param planTasks      the plan's tasks as the caller read them under the scope lock
     * @param ownCallContext who submitted, for the records of the own calls
     * @param at             the instant of the transaction
     * @since 0.1
     */
    @Builder
    public record Acceptance(PlanTaskRecord task, List<PlanTaskRecord> planTasks,
    OwnCallRecords.Context ownCallContext, Instant at) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Acceptance {
            Objects.requireNonNull(task, "task");
            planTasks = List.copyOf(Objects.requireNonNull(planTasks, "planTasks"));
            Objects.requireNonNull(ownCallContext, "ownCallContext");
            Objects.requireNonNull(at, "at");
        }
    }

    /**
     * What the accepting transaction staged.
     *
     * @since 0.1
     */
    public sealed interface Settlement permits Completed, NotAccepted {

        /** @return whether the settlement staged a write in the caller's transaction, which the caller then commits */
        boolean staged();
    }

    /**
     * The submit was accepted and its writes are staged in the caller's transaction.
     *
     * @param task              the completed task record, with its verification state and its recorded own calls
     * @param taskDiffRow       the appended Task Diff Record; {@code null} when the changed paths could not be
     *                          measured or recorded
     * @param unplannedChanges  the unplanned changes recorded for the row; {@code null} when nothing could be measured
     *                          or they could not be recorded, because the plan has no readable references record or its
     *                          store refused the write
     * @param unattributedPaths the paths that changed between the end of the task before and this task's start, which
     *                          are no task's; {@code null} when they could not be measured
     * @since 0.1
     */
    @Builder
    public record Completed(PlanTaskRecord task, @Nullable ChangeLedgerRecord taskDiffRow,
    @Nullable List<UnplannedChange> unplannedChanges, @Nullable List<String> unattributedPaths)
            implements Settlement {

        /**
         * @throws NullPointerException if the task is {@code null}
         */
        public Completed {
            Objects.requireNonNull(task, "task");
            unplannedChanges = unplannedChanges == null ? null : List.copyOf(unplannedChanges);
            unattributedPaths = unattributedPaths == null ? null : List.copyOf(unattributedPaths);
        }

        /**
         * @return the unplanned changes recorded for the row, empty as a list when the row adds none; empty as an
         *         answer when nothing could be measured or they could not be recorded, which the caller reports and
         *         never reads as none
         */
        public Optional<List<UnplannedChange>> unplanned() {
            return Optional.ofNullable(unplannedChanges);
        }

        /** @return the appended Task Diff Record; empty when the changed paths could not be measured */
        public Optional<ChangeLedgerRecord> row() {
            return Optional.ofNullable(taskDiffRow);
        }

        /**
         * @return the paths changed between two tasks, which no task answers for; empty as an answer when they could
         *         not be measured
         */
        public Optional<List<String>> unattributed() {
            return Optional.ofNullable(unattributedPaths);
        }

        @Override
        public boolean staged() {
            return true;
        }

        /** @return whether the task was completed without a re-run and is reported unverified, never passed */
        public boolean unverified() {
            return task.verified().filter(VerificationState.UNVERIFIED::equals).isPresent();
        }
    }

    /**
     * No completion was staged: the decision did not accept, it judged another job than the held submit names, the
     * decision log refused the records, or the task's durable record is no longer the record the caller read.
     *
     * @param decision the decision that held the submit back
     * @param released whether the release of the hold was staged, so that the next submit takes its own facts
     * @since 0.1
     */
    public record NotAccepted(Decision decision, boolean released) implements Settlement {

        /**
         * @throws NullPointerException if the decision is {@code null}
         */
        public NotAccepted {
            Objects.requireNonNull(decision, "decision");
        }

        /**
         * A settlement that staged nothing.
         *
         * @param decision the decision that held the submit back
         */
        public NotAccepted(Decision decision) {
            this(decision, false);
        }

        @Override
        public boolean staged() {
            return released;
        }
    }

    /**
     * Runs the accepting transaction of a submit whose re-run was decided, from the facts the held submit keeps.
     *
     * @param decision    the decision over the re-run's end, naming the job it judged
     * @param transaction the caller's open transaction of the plan scope
     * @param stores      the plan's stores
     * @param acceptance  the task as the caller read it and the context of the transaction
     * @return {@link Completed} with what was staged, or {@link NotAccepted} when no completion was staged
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the transaction belongs to another scope
     */
    public static Settlement settle(Decision decision, ScopeTransaction transaction, Stores stores,
            Acceptance acceptance) {
        Objects.requireNonNull(decision, "decision");
        Objects.requireNonNull(transaction, ARG_TRANSACTION);
        Objects.requireNonNull(stores, "stores");
        Objects.requireNonNull(acceptance, "acceptance");
        var task = acceptance.task();
        var held = task.heldSubmit();
        if (held.isPresent() && held.get().job().isEmpty()) {
            return new NotAccepted(new Indeterminate(decision.job().orElse(null), SUBMIT_UNBOUND));
        }
        if (held.isEmpty() || !held.get().job().equals(decision.job())) {
            return new NotAccepted(new Indeterminate(decision.job().orElse(null), ANOTHER_JOB));
        }
        if (!(decision instanceof Accept)) {
            return release(transaction, task).isPresent() ? new NotAccepted(decision, true)
                    : new NotAccepted(new Indeterminate(decision.job().orElse(null), TASK_RECORD_CHANGED));
        }
        return accept(transaction, stores, task, held.get(), VerificationState.PASSED, acceptance);
    }

    private static Settlement accept(ScopeTransaction transaction, Stores stores, PlanTaskRecord task,
            TaskSubmit facts, VerificationState state, Acceptance acceptance) {
        var jobId = facts.jobId();
        var durable = PlanTaskWriter.durable(transaction, task.taskId());
        if (durable.isEmpty() || !durable.get().equals(task)) {
            return new NotAccepted(new Indeterminate(jobId, TASK_RECORD_CHANGED));
        }
        var staged = OwnCallRecords.stage(transaction, stores.decisions(), task.taskId(), facts.ownCalls(),
                acceptance.ownCallContext(), acceptance.at());
        if (!(staged instanceof OwnCallRecords.Recorded recorded)) {
            var released = task.heldSubmit().isPresent() && release(transaction, task).isPresent();
            return new NotAccepted(new Indeterminate(jobId, DECISION_LOG_REFUSED), released);
        }
        var completed = PlanTaskWriter.end(transaction, task,
                task.complete(facts.end(), state, recorded.ownCalls()), acceptance.planTasks())
                .orElseThrow(() -> new IllegalStateException(
                        "The durable record of %s changed within its transaction".formatted(task.taskId())));
        var changeSet = TaskChangeSet.of(acceptance.planTasks(), task, facts.end());
        var settled = Completed.builder().task(completed).unattributedPaths(changeSet.unattributedPaths());
        var changedPaths = changeSet.changed();
        if (changedPaths.isEmpty() || changedPaths.get().stream().anyMatch(String::isBlank)) {
            return settled.build();
        }
        var row = ChangeLedgerRecord.taskDiff(task.taskId(), task.deliverableId(), changedPaths.get(),
                facts.worktreeSha(), facts.worktreeShaFailure(), acceptance.at());
        stores.ledger().append(transaction, row);
        var unplanned = UnplannedChanges.stage(transaction, stores.references(), row, acceptance.at());
        return settled.taskDiffRow(row).unplannedChanges(unplanned.orElse(null)).build();
    }
}
