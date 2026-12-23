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

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.queue.QueueTaskRecord.SignalAction;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.OwnCall;
import de.planmarshall.core.store.PlanTaskCodec;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.TaskSnapshot;
import de.planmarshall.core.store.TaskSubmit;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.task.TaskRefusal;

/**
 * The pure state machine of the envelope entity unit: the states {@code envelope.task.active},
 * {@code envelope.task.awaiting_answer} and {@code envelope.completed}, their offered links, {@code facts.task_id}
 * and the early ends with their closed {@code yield_reason}.
 * <p>
 * The state machine is a pure value over the plan-task records of one envelope; it reads no store and no clock. It
 * offers {@code submit:TASK-NNN}, {@code ask:TASK-NNN}, {@code infeasible:TASK-NNN} and {@code yield:envelope-M} only
 * in {@code envelope.task.active}; in {@code envelope.task.awaiting_answer} it offers only {@code ack} once an answer is
 * delivered; {@code envelope.completed} offers no link. A link its state does not offer is refused with
 * {@link TaskRefusal#LINK_NOT_AVAILABLE}.
 * <p>
 * A {@code submit:TASK-NNN} moves nothing by itself. {@link #submit} admits it: the link is offered, and the required
 * parameter {@code own_calls} has the shape of its schema ({@link OwnCalls}); a submit without the parameter, or with
 * an item beyond its bounds, is refused with {@link TaskRefusal#INVALID_LINK_ARGS} naming the item. The admitted
 * submit is verified by {@link TaskSubmitVerification}, which holds the task in progress in
 * {@code envelope.task.active} while the re-run runs; the held job is read from the task's record
 * ({@link #heldJob()}), so an entity built again over the same stores finds it. The entity advances only from an
 * accepted settlement ({@link #settled}): a pending, a rejected and an indeterminate verification leave it where it
 * is.
 * <p>
 * An off-track end reports nothing itself: {@link #offTrack} returns the {@code task.off_track} report it owes as a
 * value of the result ({@link Result#owedReport()}), which the caller hands to the report sink after the transaction
 * of the transition committed.
 * <p>
 * Every early end completes the entity with the closed {@link MetricsRow.YieldReason} of the exit taken (no second
 * enumeration) and moves the remaining unfinished plan tasks to {@code envelope-(M+1)}; the moved task records carry
 * the new envelope id and an asking task carries its answer in {@code facts.answers}. The link schema declaration of
 * the runtime is owed outside: the pure state machine and the link vocabulary of {@link EnvelopeLinks} live here.
 *
 * @since 0.1
 */
@Builder
public record EnvelopeEntity(String envelopeId, State state, List<PlanTaskRecord> planTasks, int currentIndex,
@Nullable String pendingQuestionId, @Nullable String answer, MetricsRow.@Nullable YieldReason yieldReason,
@Nullable Set<String> chainTailTaskIds) {

    private static final Pattern ENVELOPE_ID = Pattern.compile("^envelope-\\d+$");
    private static final String ANSWER_FACT = "answers";
    private static final String ARG_TASK_ID = "taskId";

    /** The three states of the envelope entity unit. */
    public enum State {
        /** The active plan task is offered. */
        TASK_ACTIVE("envelope.task.active"),
        /** A continuing task rests with its question open. */
        TASK_AWAITING_ANSWER("envelope.task.awaiting_answer"),
        /** The envelope entity ended. */
        COMPLETED("envelope.completed");

        private final String wireName;

        State(String wireName) {
            this.wireName = wireName;
        }

        /** @return the state name of the catalogue */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One plan task moved to the next envelope, with the facts the new envelope task carries for it.
     *
     * @param task  the task record carrying the next envelope id
     * @param facts the facts the next envelope's task carries
     * @since 0.1
     */
    @Builder
    public record MovedTask(PlanTaskRecord task, Map<String, String> facts) {

        /**
         * @param task  the moved task record
         * @param facts the facts for the next envelope
         * @throws NullPointerException if the task or the facts are {@code null}
         */
        public MovedTask {
            Objects.requireNonNull(task, "task");
            facts = Map.copyOf(Objects.requireNonNull(facts, "facts"));
        }
    }

    /**
     * The outcome of one transition on the entity.
     *
     * @param accepted      whether the transition was accepted
     * @param refusal       the closed refusal when it was not accepted
     * @param detail        the refusal detail, or {@code null}
     * @param entity        the entity after the call (the unchanged entity on a refusal)
     * @param movedTasks    the remaining plan tasks moved to the next envelope
     * @param nextEnvelopeId the next envelope id when tasks moved, or {@code null}
     * @param yieldReason   the recorded yield reason, or {@code null}
     * @param ownCalls      the own calls an admitted submit stated; {@code null} on every other result
     * @param owedReport    the {@code task.off_track} report an accepted off-track end owes, handed to the sink by the
     *                      caller after its commit; {@code null} when none is owed
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Result(boolean accepted, @Nullable TaskRefusal refusal, @Nullable String detail,
    EnvelopeEntity entity, List<MovedTask> movedTasks, @Nullable String nextEnvelopeId,
    MetricsRow.@Nullable YieldReason yieldReason, @Nullable List<OwnCall> ownCalls,
    @Nullable OffTrackReport owedReport) {

        /**
         * @param accepted       whether the transition was accepted
         * @param refusal        the refusal when not accepted
         * @param detail         the refusal detail
         * @param entity         the entity after the call
         * @param movedTasks     the tasks moved to the next envelope
         * @param nextEnvelopeId the next envelope id
         * @param yieldReason    the recorded yield reason
         * @param ownCalls       the own calls of an admitted submit
         * @param owedReport     the report an accepted off-track end owes
         * @throws NullPointerException     if the entity is {@code null}
         * @throws IllegalArgumentException if the acceptance and refusal disagree, or a refused result carries own
         *                                  calls or owes a report
         */
        public Result {
            Objects.requireNonNull(entity, "entity");
            movedTasks = List.copyOf(Objects.requireNonNull(movedTasks, "movedTasks"));
            ownCalls = ownCalls == null ? null : List.copyOf(ownCalls);
            if (accepted == (refusal != null)) {
                throw new IllegalArgumentException("A result carries a refusal exactly when it is refused");
            }
            if (!accepted && (ownCalls != null || owedReport != null)) {
                throw new IllegalArgumentException("A refused transition admits no own call and owes no report");
            }
            if (accepted && yieldReason != null && entity.yieldReason() != yieldReason) {
                throw new IllegalArgumentException("An accepted result records the entity's yield reason");
            }
        }

        /**
         * @param entity     the entity after an accepted transition
         * @param movedTasks the tasks moved to the next envelope
         * @param nextEnvelopeId the next envelope id or {@code null}
         * @return the accepted result
         */
        public static Result accepted(EnvelopeEntity entity, List<MovedTask> movedTasks,
                @Nullable String nextEnvelopeId) {
            return Result.builder()
                    .accepted(true)
                    .entity(entity)
                    .movedTasks(movedTasks)
                    .nextEnvelopeId(nextEnvelopeId)
                    .yieldReason(entity.yieldReason())
                    .build();
        }

        /**
         * @param entity  the unchanged entity
         * @param refusal the refusal
         * @param detail  the refusal detail, or {@code null}
         * @return the refused result
         */
        public static Result refused(EnvelopeEntity entity, TaskRefusal refusal, @Nullable String detail) {
            return Result.builder()
                    .accepted(false)
                    .refusal(Objects.requireNonNull(refusal, "refusal"))
                    .detail(detail)
                    .entity(entity)
                    .movedTasks(List.of())
                    .build();
        }

        /** @return the own calls of an admitted submit; empty on every other result */
        public Optional<List<OwnCall>> admittedOwnCalls() {
            return Optional.ofNullable(ownCalls);
        }

        /** @return the report the caller hands to the sink after its commit; empty when none is owed */
        public Optional<OffTrackReport> owed() {
            return Optional.ofNullable(owedReport);
        }
    }

    /**
     * Validates the entity and copies its task list.
     *
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if the envelope id is no envelope id, the task list is empty or the index is
     *                                  outside the list
     */
    public EnvelopeEntity {
        Objects.requireNonNull(envelopeId, "envelopeId");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(planTasks, "planTasks");
        if (!ENVELOPE_ID.matcher(envelopeId).matches()) {
            throw new IllegalArgumentException("The envelope id is no envelope id: " + envelopeId);
        }
        planTasks = List.copyOf(planTasks);
        if (planTasks.isEmpty()) {
            throw new IllegalArgumentException("An envelope carries at least one plan task");
        }
        if (currentIndex < 0 || currentIndex >= planTasks.size()) {
            throw new IllegalArgumentException("The current index is outside the envelope's tasks: " + currentIndex);
        }
        if (chainTailTaskIds != null) {
            chainTailTaskIds = Set.copyOf(chainTailTaskIds);
        }
    }

    /**
     * Starts the entity in {@code envelope.task.active} at the first plan task.
     *
     * @param envelopeId the envelope id, for example {@code envelope-1}
     * @param planTasks  the plan tasks of the envelope, in dependency order
     * @return the entity in {@code envelope.task.active}
     */
    public static EnvelopeEntity start(String envelopeId, List<PlanTaskRecord> planTasks) {
        return EnvelopeEntity.builder()
                .envelopeId(envelopeId)
                .state(State.TASK_ACTIVE)
                .planTasks(planTasks)
                .currentIndex(0)
                .build();
    }

    /**
     * Starts the entity with the authoritative chain-tail task ids of the full plan, so a deliverable whose tail lies in a
     * later envelope is not ended early as a chain tail.
     *
     * @param envelopeId       the envelope id, for example {@code envelope-1}
     * @param planTasks        the plan tasks of the envelope, in dependency order
     * @param chainTailTaskIds the chain-tail task ids of the full plan
     * @return the entity in {@code envelope.task.active}
     */
    public static EnvelopeEntity start(String envelopeId, List<PlanTaskRecord> planTasks,
            Set<String> chainTailTaskIds) {
        Objects.requireNonNull(chainTailTaskIds, "chainTailTaskIds");
        return EnvelopeEntity.builder()
                .envelopeId(envelopeId)
                .state(State.TASK_ACTIVE)
                .planTasks(planTasks)
                .currentIndex(0)
                .chainTailTaskIds(Set.copyOf(chainTailTaskIds))
                .build();
    }

    /**
     * @return the current plan task id, the value of {@code facts.task_id}
     */
    public String factsTaskId() {
        return planTasks.get(currentIndex).taskId();
    }

    /**
     * @return the current plan task
     */
    public PlanTaskRecord currentTask() {
        return planTasks.get(currentIndex);
    }

    /**
     * @return the offered links of the current state
     */
    public List<String> links() {
        return EnvelopeLinks.offered(state, factsTaskId(), envelopeId, answer != null);
    }

    /**
     * @param link the link identifier
     * @return whether the current state offers the link
     */
    public boolean offers(String link) {
        return links().contains(Objects.requireNonNull(link, "link"));
    }

    /**
     * @return the envelope id the remaining tasks move to, {@code envelope-(M+1)}
     */
    public String nextEnvelopeId() {
        var number = new BigInteger(envelopeId.substring("envelope-".length()));
        return "envelope-" + number.add(BigInteger.ONE);
    }

    /**
     * Admits the submit of the current plan task. The entity does not move: the admitted submit is verified by
     * {@link TaskSubmitVerification}, and the entity advances from the accepted settlement alone ({@link #settled}).
     *
     * @param taskId   the submitted task id
     * @param ownCalls the value of the required parameter {@code own_calls}; {@code null} when the submit carries
     *                 none
     * @return the unchanged entity with the own calls as read, or the refusal: {@code link_not_available} where the
     *         state does not offer the link, {@code invalid_link_args} naming the item where the parameter is missing
     *         or an item breaks the schema {@code own-call}
     */
    public Result submit(String taskId, @Nullable List<?> ownCalls) {
        Objects.requireNonNull(taskId, ARG_TASK_ID);
        if (state != State.TASK_ACTIVE) {
            return Result.refused(this, TaskRefusal.LINK_NOT_AVAILABLE, "submit in " + state.wireName());
        }
        if (!factsTaskId().equals(taskId)) {
            return Result.refused(this, TaskRefusal.LINK_NOT_AVAILABLE, "submit:" + taskId);
        }
        return switch (OwnCalls.read(ownCalls)) {
            case OwnCalls.Refused(var detail) -> Result.refused(this, TaskRefusal.INVALID_LINK_ARGS, detail);
            case OwnCalls.Calls(var calls) ->
                Result.accepted(this, List.of(), null).toBuilder().ownCalls(calls).build();
        };
    }

    /**
     * @return the job the current task's submit is held for, the {@code active_job} binding of
     *         {@code envelope.task.active}; empty when no re-run is bound to the task
     */
    public Optional<WorkflowStatus.ActiveJob> heldJob() {
        if (state != State.TASK_ACTIVE) {
            return Optional.empty();
        }
        return currentTask().heldSubmit().flatMap(TaskSubmit::job)
                .map(jobId -> new WorkflowStatus.ActiveJob(State.TASK_ACTIVE.wireName(), jobId));
    }

    /**
     * Advances the entity from the settlement of the current task's submit. Only an accepted settlement, which
     * completed the current task, moves the entity: to the next plan task, to the end of the envelope after its last
     * task, or to the early end of a chain tail. Every other settlement leaves the entity where it is.
     *
     * @param settlement what the accepting transaction staged for the current task's submit
     * @return the transition result; refused with {@code link_not_available} for a settlement that completed nothing
     *         or another task
     * @throws NullPointerException if the settlement is {@code null}
     */
    public Result settled(TaskSubmitVerification.Settlement settlement) {
        Objects.requireNonNull(settlement, "settlement");
        if (state != State.TASK_ACTIVE) {
            return Result.refused(this, TaskRefusal.LINK_NOT_AVAILABLE, "settlement in " + state.wireName());
        }
        if (!(settlement instanceof TaskSubmitVerification.Completed completed)
                || !completed.task().taskId().equals(factsTaskId())
                || completed.task().status() != Status.COMPLETED) {
            return Result.refused(this, TaskRefusal.LINK_NOT_AVAILABLE, "no accepted settlement of " + factsTaskId());
        }
        var tasks = new ArrayList<>(planTasks);
        tasks.set(currentIndex, completed.task());
        var settledEntity = EnvelopeEntity.builder()
                .envelopeId(envelopeId)
                .state(state)
                .planTasks(tasks)
                .currentIndex(currentIndex)
                .chainTailTaskIds(chainTailTaskIds)
                .build();
        return settledEntity.advance();
    }

    private Result advance() {
        if (currentIndex + 1 >= planTasks.size()) {
            return completedWithoutMove();
        }
        if (isChainTail(currentIndex)) {
            return endEarly(MetricsRow.YieldReason.CHAIN_TAIL, null);
        }
        var next = copyWithState(State.TASK_ACTIVE, currentIndex + 1, null, null, null);
        return Result.accepted(next, List.of(), null);
    }

    /**
     * Asks a task question for the current plan task.
     *
     * @param taskId    the asking task id
     * @param questionId the opened question id
     * @param answer    the answer carried to the next envelope, when not continuing and already known
     * @param continues whether the task continues after its question
     * @return the transition result
     */
    public Result ask(String taskId, String questionId, @Nullable String answer, boolean continues) {
        Objects.requireNonNull(taskId, ARG_TASK_ID);
        Objects.requireNonNull(questionId, "questionId");
        if (state != State.TASK_ACTIVE || !factsTaskId().equals(taskId)) {
            return Result.refused(this, TaskRefusal.LINK_NOT_AVAILABLE, "ask:" + taskId);
        }
        if (continues) {
            var awaiting = copyWithState(State.TASK_AWAITING_ANSWER, currentIndex, questionId, answer, null);
            return Result.accepted(awaiting, List.of(), null);
        }
        return endEarly(MetricsRow.YieldReason.QUESTION, answer);
    }

    /**
     * Delivers the answer to a continuing task.
     *
     * @param answerText the delivered answer
     * @return the transition result
     */
    public Result deliverAnswer(String answerText) {
        Objects.requireNonNull(answerText, "answerText");
        if (state != State.TASK_AWAITING_ANSWER || pendingQuestionId == null) {
            return Result.refused(this, TaskRefusal.LINK_NOT_AVAILABLE, "deliver answer");
        }
        var delivered = copyWithState(State.TASK_AWAITING_ANSWER, currentIndex, pendingQuestionId, answerText,
                yieldReason);
        return Result.accepted(delivered, List.of(), null);
    }

    /**
     * Acknowledges the delivered answer of a continuing task and returns to {@code envelope.task.active}.
     *
     * @return the transition result
     */
    public Result ack() {
        if (state != State.TASK_AWAITING_ANSWER || answer == null) {
            return Result.refused(this, TaskRefusal.LINK_NOT_AVAILABLE, "ack");
        }
        var active = copyWithState(State.TASK_ACTIVE, currentIndex, null, null, null);
        return Result.accepted(active, List.of(), null);
    }

    /**
     * Falls the continuation back: completes the entity with {@code yield_reason: question} and moves the remaining
     * plan tasks, the asking task included, to the next envelope with the answer in its facts.
     *
     * @return the transition result
     */
    public Result fallback() {
        if (state != State.TASK_AWAITING_ANSWER) {
            return Result.refused(this, TaskRefusal.LINK_NOT_AVAILABLE, "continuation fallback");
        }
        return endEarly(MetricsRow.YieldReason.QUESTION, answer);
    }

    /**
     * Reports the current plan task infeasible and stops only its transitive dependents.
     *
     * @param taskId      the infeasible task id
     * @param disposition the disposition carrying the worker's evidence
     * @param end         the snapshot taken when the task ended, which the transaction that ends the task records, so
     *                    what the task changed is its own and never the next task's
     * @return the transition result
     */
    public Result infeasible(String taskId, PlanTaskRecord.Disposition disposition, TaskSnapshot end) {
        Objects.requireNonNull(taskId, ARG_TASK_ID);
        Objects.requireNonNull(disposition, "disposition");
        Objects.requireNonNull(end, "end");
        if (state != State.TASK_ACTIVE || !factsTaskId().equals(taskId)) {
            return Result.refused(this, TaskRefusal.LINK_NOT_AVAILABLE, "infeasible:" + taskId);
        }
        if (disposition.evidence() == null || disposition.evidence().isBlank()) {
            return Result.refused(this, TaskRefusal.INVALID_LINK_ARGS, "evidence");
        }
        var current = currentTask();
        if (current.status().terminal()) {
            return Result.refused(this, TaskRefusal.LINK_NOT_AVAILABLE, "infeasible:" + taskId);
        }
        var infeasibleTask = current.infeasible(disposition, end).withEndOrderAfter(planTasks);
        var updatedTasks = new ArrayList<>(planTasks);
        updatedTasks.set(currentIndex, infeasibleTask);
        var blocked = transitiveDependents(taskId);
        var moved = moveUnfinished(currentIndex + 1, null, false, blocked);
        var completed = EnvelopeEntity.builder()
                .envelopeId(envelopeId)
                .state(State.COMPLETED)
                .planTasks(updatedTasks)
                .currentIndex(currentIndex)
                .yieldReason(null)
                .chainTailTaskIds(chainTailTaskIds)
                .build();
        return Result.accepted(completed, moved, moved.isEmpty() ? null : nextEnvelopeId());
    }

    /**
     * Yields the envelope for context: completes the entity with {@code yield_reason: context} and moves the remaining
     * unfinished plan tasks, the current task included, to the next envelope.
     *
     * @return the transition result
     */
    public Result yieldEnvelope() {
        if (state != State.TASK_ACTIVE) {
            return Result.refused(this, TaskRefusal.LINK_NOT_AVAILABLE, "yield");
        }
        return endEarly(MetricsRow.YieldReason.CONTEXT, null);
    }

    /**
     * Takes the server-side end for an activity signal. The action {@code yield} completes the entity with
     * {@code yield_reason: off_track} and moves the remaining tasks, while {@code restart} leaves the entity for the
     * re-offer. The entity reports nothing: an accepted end with the action {@code yield} or {@code restart} owes the
     * {@code task.off_track} report, which the result carries as a value ({@link Result#owedReport()}) for the caller
     * to hand to the report sink once, after the transaction of the transition committed. A refused end owes none,
     * and so does a repeat after the entity left {@code envelope.task.active}.
     *
     * @param activity   the task's activity journal path, the report's detail
     * @param action     the action the role artifact chose
     * @param projectId  the project of the plan
     * @param planId     the plan
     * @param detailPath the local-API path of the activity journal
     * @return the transition result, with the report it owes
     */
    public Result offTrack(String activity, SignalAction action, String projectId, String planId,
            String detailPath) {
        Objects.requireNonNull(action, "action");
        if (state != State.TASK_ACTIVE) {
            return Result.refused(this, TaskRefusal.LINK_NOT_AVAILABLE, "off-track end");
        }
        var transition = action == SignalAction.YIELD ? endEarly(MetricsRow.YieldReason.OFF_TRACK, null)
                : Result.accepted(this, List.of(), null);
        if (!OffTrackReport.owedFor(action)) {
            return transition;
        }
        return transition.toBuilder().owedReport(OffTrackReport.builder().projectId(projectId).planId(planId)
                .taskId(factsTaskId()).activity(activity).detailPath(detailPath).action(action).build()).build();
    }

    /**
     * Records the closed {@code yield_reason} on the task's metrics row.
     *
     * @param row    the task's metrics row
     * @param reason the closed yield reason
     * @return the row carrying the yield reason
     * @throws NullPointerException if an argument is {@code null}
     */
    public static MetricsRow withYieldReason(MetricsRow row, MetricsRow.YieldReason reason) {
        return Objects.requireNonNull(row, "row").withYieldReason(Objects.requireNonNull(reason, "reason"));
    }

    /**
     * Resolves a wire name of the closed {@code yield_reason} enumeration; an unknown value is refused.
     *
     * @param wireName the wire name of the value
     * @return the closed enumeration value
     * @throws NullPointerException     if the wire name is {@code null}
     * @throws IllegalArgumentException if the wire name is unknown
     */
    public static MetricsRow.YieldReason requireYieldReason(String wireName) {
        Objects.requireNonNull(wireName, "wireName");
        return MetricsRow.YieldReason.fromWireName(wireName)
                .orElseThrow(() -> new IllegalArgumentException("The yield_reason is not one of the closed list: "
                        + wireName));
    }

    /**
     * Stages the entity's early end in the caller's single transaction: every moved task is replaced at
     * {@code tasks/TASK-NNN.json} with its new envelope id, and the yield reason is recorded on the task's metrics row
     * in the same transaction, replacing an existing row of the task or adding it. A crash leaves the previous stores
     * readable until the journal recovers the whole transaction, so the moved tasks are never lost between the end and
     * the allocation.
     *
     * @param result       the accepted early-end result
     * @param transaction  the caller's open transaction of the plan scope
     * @param metricsStore the metrics store of the plan scope
     * @param row          the task's metrics row, without the yield reason
     * @throws IllegalArgumentException if the result is refused or carries no yield reason
     */
    public static void stageEarlyEnd(Result result, ScopeTransaction transaction, MetricsStore metricsStore,
            MetricsRow row) {
        Objects.requireNonNull(result, "result");
        Objects.requireNonNull(transaction, "transaction");
        if (!result.accepted() || result.yieldReason() == null) {
            throw new IllegalArgumentException("Only an accepted early end with a yield reason can be staged");
        }
        for (var moved : result.movedTasks()) {
            transaction.replace("tasks/" + moved.task().taskId() + ".json", PlanTaskCodec.write(moved.task()));
        }
        Objects.requireNonNull(metricsStore, "metricsStore");
        metricsStore.recordYieldReason(transaction, Objects.requireNonNull(row, "row"), result.yieldReason());
    }

    private Result completedWithoutMove() {
        var completed = copyWithState(State.COMPLETED, currentIndex, null, null, null);
        return Result.accepted(completed, List.of(), null);
    }

    private Result endEarly(MetricsRow.YieldReason reason, @Nullable String answerForAsking) {
        var moved = moveUnfinished(reason == MetricsRow.YieldReason.CHAIN_TAIL ? currentIndex + 1 : currentIndex,
                answerForAsking, reason == MetricsRow.YieldReason.QUESTION, Set.of());
        var completed = copyWithState(State.COMPLETED, currentIndex, null, null, reason);
        return Result.accepted(completed, moved, moved.isEmpty() ? null : nextEnvelopeId());
    }

    private List<MovedTask> moveUnfinished(int fromIndex, @Nullable String answerForAsking, boolean includeAsking,
            Set<String> excludedTaskIds) {
        var moved = new ArrayList<MovedTask>();
        var target = nextEnvelopeId();
        for (var index = fromIndex; index < planTasks.size(); index++) {
            var task = planTasks.get(index);
            if (!excludedTaskIds.contains(task.taskId())
                    && (task.status() == Status.PENDING || task.status() == Status.IN_PROGRESS)) {
                var facts = index == currentIndex && includeAsking && answerForAsking != null
                        ? Map.of(ANSWER_FACT, answerForAsking)
                        : Map.<String, String>of();
                moved.add(MovedTask.builder().task(task.withEnvelopeId(target)).facts(facts).build());
            }
        }
        return List.copyOf(moved);
    }

    private Set<String> transitiveDependents(String taskId) {
        var blockers = new HashSet<String>();
        blockers.add(taskId);
        var changed = true;
        while (changed) {
            changed = false;
            for (var task : planTasks) {
                if (blockers.contains(task.taskId())) {
                    continue;
                }
                for (var dependency : task.dependsOn()) {
                    if (blockers.contains(dependency)) {
                        blockers.add(task.taskId());
                        changed = true;
                        break;
                    }
                }
            }
        }
        blockers.remove(taskId);
        return Set.copyOf(blockers);
    }

    private boolean isChainTail(int index) {
        var task = planTasks.get(index);
        if (chainTailTaskIds != null) {
            return chainTailTaskIds.contains(task.taskId());
        }
        var deliverable = task.deliverableId();
        for (var later = index + 1; later < planTasks.size(); later++) {
            if (planTasks.get(later).deliverableId().equals(deliverable)) {
                return false;
            }
        }
        return true;
    }

    private EnvelopeEntity copyWithState(State newState, int newIndex, @Nullable String questionId,
            @Nullable String answerText, MetricsRow.@Nullable YieldReason newYieldReason) {
        return EnvelopeEntity.builder()
                .envelopeId(envelopeId)
                .state(newState)
                .planTasks(planTasks)
                .currentIndex(newIndex)
                .pendingQuestionId(questionId)
                .answer(answerText)
                .yieldReason(newYieldReason)
                .chainTailTaskIds(chainTailTaskIds)
                .build();
    }
}
