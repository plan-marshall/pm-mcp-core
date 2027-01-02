/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.task;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;


import org.jspecify.annotations.Nullable;

import de.cuioss.tools.logging.CuiLogger;
import de.planmarshall.core.queue.ActivityEntry;
import de.planmarshall.core.queue.DeliveredAnswerRecord;
import de.planmarshall.core.queue.DeliveredAnswerRecord.Item;
import de.planmarshall.core.queue.FencedGenerations;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.queue.QueueTaskRecord.Attempt;
import de.planmarshall.core.queue.QueueTaskRecord.AttemptEnd;
import de.planmarshall.core.queue.QueueTaskRecord.Continuation;
import de.planmarshall.core.queue.QueueTaskRecord.FallbackReason;
import de.planmarshall.core.queue.QueueTaskRecord.Lease;
import de.planmarshall.core.queue.QueueTaskRecord.LostReason;
import de.planmarshall.core.queue.QueueTaskRecord.Outcome;
import de.planmarshall.core.queue.QueueTaskRecord.ScopeType;
import de.planmarshall.core.queue.QueueTaskRecord.Signal;
import de.planmarshall.core.queue.QueueTaskRecord.SignalAction;
import de.planmarshall.core.queue.QueueTaskRecord.Status;
import de.planmarshall.core.role.RoleSkill;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.spi.ChatOfferBinding;
import de.planmarshall.core.spi.EntryTaskEndPort;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.workflow.hypermedia.AnswerFact;
import de.planmarshall.workflow.hypermedia.Answers;
import de.planmarshall.workflow.log.WorkflowLogMessages;
import de.planmarshall.workflow.question.ResumeGate;

/**
 * The task protocol (Model Work § Task Protocol): the offers, the acknowledgement, the lease, the fence, the task
 * outcomes, the re-offers, the off-track signals and the skill delivery of one task queue.
 * <p>
 * Every transition decides and writes inside one {@link QueueStore#updateAll} transaction on the queue lock; the
 * generation fence is written in that same transaction. The audit record and the activity journal are separate stores
 * and follow the transaction. The fence document is read lock-free inside the transaction: the only writer of the
 * fence needs the queue lock, so the read cannot change under the decision, and a generation fenced before the
 * transaction is refused before the lease and every link check (after the job's own end, which the specification orders
 * first).
 * <p>
 * The order of the checks of a call is the one of {@link TaskRefusal}: the job's end, the fence, the scope's integrity
 * hold, the lease, the link, the arguments and the delivered skills. A scope whose stored condition is an
 * {@code integrity_breach} serves nothing: it is offered no task and every call of it is refused {@code integrity_held}
 * until the hold is released (State Catalogue § Conditions). The first valid submit closes the attempt in the
 * transaction that validated it and releases the lease; every later call of that generation is refused
 * {@code stale_entity}, so a task is done exactly once. A consultation task is closed through the consultation
 * service's {@code answer}, never through {@code submit} or {@code infeasible}: both refuse it
 * {@code link_not_available}, because it offers only {@code submit:answer}.
 * <p>
 * The protocol decides, the runtime transports: a pending {@code pm_wait} belongs to the transport, and this type
 * answers with an offer, an empty window or the end of the worker. A generation that holds a lease is offered no other
 * task, and a generation whose configuration digest is not the role's current one ends instead of being offered a task.
 *
 * @since 0.1
 */
public final class TaskProtocol implements EntryTaskEndPort {

    /** The state whose task is a chat's turn (State Catalogue, {@code chat.reply}). */
    public static final String CHAT_REPLY_STATE = "chat.reply";

    /** The shipped skill every chat task requires beside its role's skills (Model Work § The Chat Skill). */
    public static final String CHAT_SKILL = "skill://pm/chat/SKILL.md";

    private final QueueStore queue;
    private final FencedGenerations fences;
    private final PlanPause pause;
    private final ScopeIntegrityHold integrityHold;
    private final JobState jobState;
    private final SkillDelivery skills;
    private final ChatOfferBinding chatBinding;
    private final SecurityAudit audit;
    private final @Nullable JournalProvider journal;
    private final Function<QueueTaskRecord, Optional<ResumeGate.Current>> resumeCurrent;
    private final Function<QueueTaskRecord, Optional<String>> suspendedHarnessVersions;

    private static final CuiLogger LOGGER = new CuiLogger(TaskProtocol.class);

    private static final String ARG_QUEUE_TASK_ID = "queueTaskId";

    @lombok.Builder
    private record NextAnswerKey(QueueTaskRecord.Scope scope, String role, QueueTaskRecord.Kind kind,
    String planTaskId) {
    }

    private TaskProtocol(Builder builder) {
        this.queue = builder.queue;
        this.fences = builder.fences;
        this.pause = builder.pause;
        this.integrityHold = builder.integrityHold;
        this.chatBinding = builder.chatBinding;
        this.jobState = builder.jobState;
        this.skills = builder.skills;
        this.audit = builder.audit;
        this.journal = builder.journal;
        this.resumeCurrent = builder.resumeCurrent;
        this.suspendedHarnessVersions = builder.suspendedHarnessVersions;
    }

    /**
     * @param queue the queue the protocol serves
     * @param locks the lock manager of the runtime
     * @return a builder with the queue's own fence store, no pause, no integrity hold, no job state, an empty skill
     *         record, no audit and no journal
     */
    public static Builder builder(QueueStore queue, LockManager locks) {
        return new Builder(Objects.requireNonNull(queue, "queue"), Objects.requireNonNull(locks, "locks"));
    }

    /**
     * Builds a protocol. Every collaborator has a default.
     *
     * @since 0.1
     */
    public static final class Builder {

        private final QueueStore queue;
        private final LockManager locks;
        private @Nullable FencedGenerations fences;
        private PlanPause pause = PlanPause.NEVER;
        private ScopeIntegrityHold integrityHold = ScopeIntegrityHold.NEVER;
        private JobState jobState = JobState.NEVER;
        private SkillDelivery skills = new SkillDelivery();
        private ChatOfferBinding chatBinding = ChatOfferBinding.NONE;
        private SecurityAudit audit = SecurityAudit.NONE;
        private @Nullable JournalProvider journal;
        private Function<QueueTaskRecord, Optional<ResumeGate.Current>> resumeCurrent = task -> Optional.empty();
        private Function<QueueTaskRecord, Optional<String>> suspendedHarnessVersions = task -> Optional.empty();

        private Builder(QueueStore queue, LockManager locks) {
            this.queue = queue;
            this.locks = locks;
        }

        /**
         * @param value the fence store; the queue's own when never set
         * @return this builder
         */
        public Builder fences(FencedGenerations value) {
            this.fences = Objects.requireNonNull(value, "fences");
            return this;
        }

        /**
         * @param value whether the plan of a task is paused
         * @return this builder
         */
        public Builder pause(PlanPause value) {
            this.pause = Objects.requireNonNull(value, "pause");
            return this;
        }

        /**
         * @param value which generation a chat's turn belongs to
         * @return this builder
         */
        public Builder chatBinding(ChatOfferBinding value) {
            this.chatBinding = Objects.requireNonNull(value, "chatBinding");
            return this;
        }

        /**
         * @param value whether the scope of a task is under an integrity hold
         * @return this builder
         */
        public Builder integrityHold(ScopeIntegrityHold value) {
            this.integrityHold = Objects.requireNonNull(value, "integrityHold");
            return this;
        }

        /**
         * @param value whether a generation's job ended
         * @return this builder
         */
        public Builder jobState(JobState value) {
            this.jobState = Objects.requireNonNull(value, "jobState");
            return this;
        }

        /**
         * @param value the record of the skills delivered to each generation
         * @return this builder
         */
        public Builder skills(SkillDelivery value) {
            this.skills = Objects.requireNonNull(value, "skills");
            return this;
        }

        /**
         * @param value where an {@code agent_started} detection is audited
         * @return this builder
         */
        public Builder audit(SecurityAudit value) {
            this.audit = Objects.requireNonNull(value, "audit");
            return this;
        }

        /**
         * @param value where the journal of a task's scope is found, or {@code null} for none
         * @return this builder
         */
        public Builder journal(@Nullable JournalProvider value) {
            this.journal = value;
            return this;
        }

        /**
         * @param value the current resume-gate facts per task; empty when unknown, which refuses a resume
         * @return this builder
         */
        public Builder resumeCurrent(Function<QueueTaskRecord, Optional<ResumeGate.Current>> value) {
            this.resumeCurrent = Objects.requireNonNull(value, "resumeCurrent");
            return this;
        }

        /**
         * @param value the enrolled harness version at the suspension per task; empty when unknown
         * @return this builder
         */
        public Builder suspendedHarnessVersions(Function<QueueTaskRecord, Optional<String>> value) {
            this.suspendedHarnessVersions = Objects.requireNonNull(value, "suspendedHarnessVersions");
            return this;
        }

        /** @return the protocol */
        public TaskProtocol build() {
            if (fences == null) {
                fences = new FencedGenerations(queue.directory(), queue.lockKey(), locks);
            }
            return new TaskProtocol(this);
        }
    }

    /**
     * Answers a worker's wait with the first task of its role the worker may take, under the offer rule. An offer
     * carries the answers of closed, fallen-back tasks that wait for the task's slot and binds their delivered-answer
     * records to the task; every offer of the task carries them again until the task acknowledges one.
     *
     * @param request what the worker asks for
     * @param at      the instant of the wait
     * @return an offer, an empty window or the end of the worker
     */
    public WaitAnswer wait(WaitRequest request, Instant at) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(at, "at");
        var answer = new AtomicReference<WaitAnswer>();
        var pending = new PendingAnswers();
        queue.updateAllAfter(records -> {
            if (jobState.hasEnded(request.generationId())) {
                answer.set(new WaitAnswer.End(WaitAnswer.EndReason.JOB_ENDED));
                return records;
            }
            if (fenced().contains(request.generationId())) {
                answer.set(new WaitAnswer.End(WaitAnswer.EndReason.FENCED));
                return records;
            }
            if (!request.generationDigest().equals(request.roleDigest())) {
                answer.set(new WaitAnswer.End(WaitAnswer.EndReason.RECYCLED));
                return records;
            }
            reconcileDeliveredAnswers(records, pending);
            var gated = applyResumeGates(records, at, pending.fallen());
            var held = heldBy(gated, request.generationId());
            if (held.isPresent()) {
                return answerHeld(gated, held.get(), request, at, answer, pending);
            }
            var selected = select(gated, request);
            if (selected.isEmpty() || pending.received().contains(selected.get().queueTaskId())) {
                answer.set(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK));
                return gated;
            }
            var offered = lease(selected.get(), request, at);
            return offer(gated, selected.get(), offered, answer, pending);
        }, transaction -> settleDeliveredAnswers(transaction, pending));
        return answer.get();
    }

    /**
     * The answer of one closed, fallen-back task on its way to the next task of its slot.
     *
     * @param key     the next-task slot the answer waits for
     * @param answers the answer
     * @param sidecar the delivered-answer record of the closed task as the transaction read it, which a hand-over
     *                binds
     */
    private record PendingNext(NextAnswerKey key, Answers answers, DeliveredAnswerRecord sidecar) {

        /** @return the closed task whose delivered-answer record holds the answer */
        String queueTaskId() {
            return sidecar.queueTaskId();
        }
    }

    /**
     * The delivered-answer records of the closed, fallen-back tasks as one transaction read them, and what the
     * transaction does to them after its task records are written. No answer on its way to a next task is held in
     * memory: the record says whom it was handed to (ADR {@code workflow-task/010}).
     */
    private static final class PendingAnswers {

        private final List<PendingNext> fallen = new ArrayList<>();
        private final Map<String, List<PendingNext>> bound = new HashMap<>();
        private final List<DeliveredAnswerRecord> binds = new ArrayList<>();
        private final List<String> deletes = new ArrayList<>();
        private final Set<String> received = new HashSet<>();

        /** @return the answers that wait for a next task, handed to none or to a task that has ended */
        List<PendingNext> fallen() {
            return fallen;
        }

        /** @return the answers handed to an open task that has not acknowledged the offer, by that task */
        Map<String, List<PendingNext>> bound() {
            return bound;
        }

        /** @return the records the transaction binds to the task it hands their answer to */
        List<DeliveredAnswerRecord> binds() {
            return binds;
        }

        /** @return the task ids whose delivered-answer record the transaction deletes */
        List<String> deletes() {
            return deletes;
        }

        /**
         * The tasks whose acknowledged attempt is the only evidence that they received an answer whose record is
         * still there. No transaction that has to delete such a record gives the task another attempt: the new
         * attempt is unacknowledged, and with a deletion that failed once more the answer would be delivered again.
         *
         * @return the ids of those tasks
         */
        Set<String> received() {
            return received;
        }
    }

    private void reconcileDeliveredAnswers(List<QueueTaskRecord> records, PendingAnswers pending) {
        var byId = new HashMap<String, QueueTaskRecord>();
        records.forEach(task -> byId.put(task.queueTaskId(), task));
        for (var queueTaskId : queue.deliveredAnswerTaskIds()) {
            var task = byId.get(queueTaskId);
            if (task != null) {
                reconcileDeliveredAnswer(task, byId, pending);
            }
        }
    }

    private void reconcileDeliveredAnswer(QueueTaskRecord task, Map<String, QueueTaskRecord> byId,
            PendingAnswers pending) {
        var queueTaskId = task.queueTaskId();
        try {
            var sidecar = queue.readDeliveredAnswer(queueTaskId).orElse(null);
            if (sidecar == null) {
                return;
            }
            var continuation = task.continuation();
            var matchesQuestion = continuation != null && continuation.questionId().equals(sidecar.questionId());
            if (task.isClosed()) {
                if (task.outcome() == Outcome.ASKED && continuation != null
                        && continuation.fallbackReason() != null && matchesQuestion) {
                    reconcileNextAnswer(task, sidecar, byId, pending);
                } else {
                    pending.deletes().add(queueTaskId);
                }
            } else if (answerConsumed(task) || !matchesQuestion) {
                pending.deletes().add(queueTaskId);
            }
        } catch (StoreRefusal _) {
            // an unreadable sidecar is refused by its own task's gate, not by every wait of the queue
        }
    }

    /**
     * Places the answer of a closed, fallen-back task by what its record says: handed to no task, or to one that
     * ended without acknowledging the offer, it waits for the next task of its slot; handed to an open task that has
     * not acknowledged the offer, it is that task's alone; handed to a task that has acknowledged, open or closed, it
     * was received and the record is deleted, which makes good a deletion that failed in the acknowledging
     * transaction.
     */
    private static void reconcileNextAnswer(QueueTaskRecord closed, DeliveredAnswerRecord sidecar,
            Map<String, QueueTaskRecord> byId, PendingAnswers pending) {
        var answers = answersOf(sidecar);
        var next = new PendingNext(nextAnswerKey(closed, answers), answers, sidecar);
        var receiver = sidecar.boundTo() == null ? null : byId.get(sidecar.boundTo());
        if (receiver == null) {
            pending.fallen().add(next);
        } else if (offerAcknowledged(receiver)) {
            pending.deletes().add(closed.queueTaskId());
            pending.received().add(receiver.queueTaskId());
        } else if (receiver.isClosed()) {
            pending.fallen().add(next);
        } else {
            pending.bound().computeIfAbsent(receiver.queueTaskId(), _ -> new ArrayList<>()).add(next);
        }
    }

    /**
     * @param task a task a delivered-answer record is bound to; the binding is written after the offer, so the
     *             task's last attempt is the binding offer or a later one
     * @return whether the task acknowledged an offer that carried the answer
     */
    private static boolean offerAcknowledged(QueueTaskRecord task) {
        return task.currentAttempt().map(attempt -> attempt.acknowledgedAt() != null).orElse(false);
    }

    /**
     * Writes what one transaction decided about the delivered-answer records, after its task records are written: a
     * failed write of the offer therefore binds and deletes nothing, and the answer is still waiting.
     */
    private void settleDeliveredAnswers(LockTransaction transaction, PendingAnswers pending) {
        for (var bind : pending.binds()) {
            queue.writeDeliveredAnswer(transaction, bind);
        }
        deleteDeliveredAnswers(transaction, pending.deletes());
    }

    private boolean resumeGateApplies(QueueTaskRecord task, QueueTaskRecord.@Nullable Continuation continuation) {
        return continuation != null
                && continuation.form() == QueueTaskRecord.ContinuationForm.RESUME
                && continuation.fallbackReason() == null
                && (task.status() == Status.SUSPENDED || task.status() == Status.QUEUED)
                && liveAnswer(task).isPresent();
    }

    private List<QueueTaskRecord> applyResumeGates(List<QueueTaskRecord> records, Instant at,
            List<PendingNext> fallen) {
        var after = new ArrayList<QueueTaskRecord>(records.size());
        for (var task : records) {
            var continuation = task.continuation();
            if (resumeGateApplies(task, continuation)) {
                var current = resumeCurrent.apply(task);
                var refusal = current.isEmpty()
                        ? Optional.of(FallbackReason.CONFIGURATION_CHANGED)
                        : ResumeGate.refuse(ResumeGate.Suspended.of(continuation,
                        suspendedHarnessVersions.apply(task).orElse(null)), current.get(), at);
                if (refusal.isPresent()) {
                    var sidecar = liveAnswer(task);
                    var settled = applyFallback(task, refusal.get(), at);
                    sidecar.ifPresent(live -> {
                        var answer = answersOf(live);
                        fallen.add(new PendingNext(nextAnswerKey(task, answer), answer, live));
                    });
                    after.add(settled);
                    continue;
                }
            }
            after.add(task);
        }
        return after;
    }

    private List<QueueTaskRecord> offer(List<QueueTaskRecord> records, QueueTaskRecord selected,
            QueueTaskRecord offered, AtomicReference<WaitAnswer> answer, PendingAnswers pending) {
        var delivered = liveAnswer(selected);
        if (delivered.isPresent()) {
            answer.set(new WaitAnswer.Answered(offered, answersOf(delivered.get())));
        } else {
            answer.set(new WaitAnswer.Offered(offered,
                    resumable(selected) ? Answers.empty() : nextAnswers(selected, pending)));
        }
        return replace(records, offered);
    }

    /**
     * The answers a new offer of a task carries from closed, fallen-back tasks: those already handed to this task,
     * which every offer of it carries until it acknowledges one, and those that wait for the next task of its slot,
     * which this offer hands to it. A handed-over record is bound to the task after the offer is written, so no
     * second task is ever offered the answer while this one is open.
     *
     * @param task    the task about to be offered to a generation
     * @param pending the delivered-answer records as the transaction read them
     * @return the answers, in the order of their plan task and then of the closed task that asked
     */
    private static Answers nextAnswers(QueueTaskRecord task, PendingAnswers pending) {
        var matched = matchingNextAnswers(task, pending.fallen());
        pending.fallen().removeAll(matched);
        matched.forEach(taken -> pending.binds().add(taken.sidecar().withBoundTo(task.queueTaskId())));
        var carried = new ArrayList<>(pending.bound().getOrDefault(task.queueTaskId(), List.of()));
        carried.addAll(matched);
        carried.sort(NEXT_ANSWER_ORDER);
        return merged(carried);
    }

    /**
     * The answers the repeat of an offer carries: those already handed to the task, and no other. An acknowledgement
     * names the task and its generation, not the answer it saw, and it deletes every record bound to the task; an
     * answer handed over by a repeat could so be deleted on the acknowledgement of the first answer, which did not
     * carry it. An answer that arrives while the offer is held waits for the next new offer of its slot.
     *
     * @param task    the task whose offer the generation that holds it asks for again
     * @param pending the delivered-answer records as the transaction read them
     * @return the answers, in the order of their plan task and then of the closed task that asked
     */
    private static Answers boundAnswers(QueueTaskRecord task, PendingAnswers pending) {
        var carried = new ArrayList<>(pending.bound().getOrDefault(task.queueTaskId(), List.of()));
        carried.sort(NEXT_ANSWER_ORDER);
        return merged(carried);
    }

    private Optional<DeliveredAnswerRecord> durableAnswer(String queueTaskId) {
        return queue.readDeliveredAnswer(Objects.requireNonNull(queueTaskId, ARG_QUEUE_TASK_ID));
    }

    /**
     * @param queueTaskId the task
     * @return the delivered-answer record of the task; empty when the task has none or its record is unreadable
     */
    private Optional<DeliveredAnswerRecord> readableAnswer(String queueTaskId) {
        try {
            return durableAnswer(queueTaskId);
        } catch (StoreRefusal refusal) {
            LOGGER.warn(refusal, WorkflowLogMessages.WARN.ANSWER_RECORD_UNREADABLE, queueTaskId);
            return Optional.empty();
        }
    }

    /**
     * @param queueTaskId the task
     * @return whether the task has a delivered-answer record the store refuses as unreadable; a close that would hand
     *         the answer on is refused for such a task before the queue is written, never thrown after the commit,
     *         and the refusal is logged with the task, because a close that answers no result type cannot name it
     */
    private boolean answerUnreadable(String queueTaskId) {
        try {
            durableAnswer(queueTaskId);
            return false;
        } catch (StoreRefusal refusal) {
            LOGGER.warn(refusal, WorkflowLogMessages.WARN.ANSWER_RECORD_UNREADABLE, queueTaskId);
            return true;
        }
    }

    private Optional<DeliveredAnswerRecord> liveAnswer(QueueTaskRecord task) {
        if (task.isClosed() || answerConsumed(task)) {
            return Optional.empty();
        }
        var continuation = task.continuation();
        if (continuation == null) {
            return Optional.empty();
        }
        try {
            return durableAnswer(task.queueTaskId())
                    .filter(sidecar -> sidecar.questionId().equals(continuation.questionId()));
        } catch (StoreRefusal _) {
            return Optional.empty();
        }
    }

    private static boolean answerConsumed(QueueTaskRecord task) {
        return task.status() == Status.EXECUTING
                || (task.status() == Status.QUEUED && task.continuation() != null
                && task.continuation().form() == QueueTaskRecord.ContinuationForm.RESUME
                && task.currentAttempt().map(attempt -> attempt.acknowledgedAt() != null).orElse(false));
    }

    private static NextAnswerKey nextAnswerKey(QueueTaskRecord task, Answers answers) {
        var planTaskId = answers.items().stream()
                .map(AnswerFact::planTaskId)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(task.entity());
        return new NextAnswerKey(task.scope(), task.role(), task.kind(), planTaskId);
    }

    /**
     * @param selected the task about to be offered
     * @param fallen   the answers that wait for a next task
     * @return the waiting answers whose slot the task fills, in the order of their plan task and then of the closed
     *         task that asked
     */
    private static List<PendingNext> matchingNextAnswers(QueueTaskRecord selected, List<PendingNext> fallen) {
        return fallen.stream()
                .filter(next -> matchesNextKey(selected, next.key()))
                .sorted(NEXT_ANSWER_ORDER)
                .toList();
    }

    private static final Comparator<PendingNext> NEXT_ANSWER_ORDER = Comparator
            .comparing((PendingNext next) -> next.key().planTaskId())
            .thenComparing(PendingNext::queueTaskId);

    private static Answers merged(List<PendingNext> matched) {
        var merged = Answers.empty();
        for (var next : matched) {
            merged = merged.plusAll(next.answers());
        }
        return merged;
    }

    private static boolean matchesNextKey(QueueTaskRecord selected, NextAnswerKey key) {
        if (!key.scope().equals(selected.scope()) || !key.role().equals(selected.role())
                || key.kind() != selected.kind()) {
            return false;
        }
        var entity = selected.entity();
        if (entity.matches("envelope-\\d+")) {
            return key.planTaskId().matches("(TASK-\\d{3,}|envelope-\\d+)");
        }
        return key.planTaskId().equals(entity);
    }

    private static Answers answersOf(DeliveredAnswerRecord deliveredAnswer) {
        var items = new ArrayList<AnswerFact>(deliveredAnswer.answers().size());
        for (var item : deliveredAnswer.answers()) {
            items.add(AnswerFact.builder()
                    .questionId(item.questionId())
                    .planTaskId(item.planTaskId())
                    .questionText(item.questionText())
                    .branchKey(item.branchKey())
                    .label(item.label())
                    .text(item.text())
                    .kind(answerKind(item.kind()))
                    .build());
        }
        return new Answers(items);
    }

    private static List<Item> itemsOf(Answers answers) {
        var items = new ArrayList<Item>(answers.items().size());
        for (var fact : answers.items()) {
            items.add(Item.builder()
                    .questionId(fact.questionId())
                    .planTaskId(fact.planTaskId())
                    .questionText(fact.questionText())
                    .branchKey(fact.branchKey())
                    .label(fact.label())
                    .text(fact.text())
                    .kind(QuestionRecord.fromWireName(QuestionRecord.AnswerKind.class, fact.kind().wireName())
                            .orElseThrow(() -> new IllegalArgumentException("Unknown answer kind: "
                                    + fact.kind().wireName())))
                    .build());
        }
        return items;
    }

    private static AnswerFact.Kind answerKind(QuestionRecord.AnswerKind kind) {
        return Arrays.stream(AnswerFact.Kind.values())
                .filter(value -> value.wireName().equals(kind.wireName()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown answer kind: " + kind.wireName()));
    }

    private Set<String> fenced() {
        return fences.fenced();
    }

    private List<QueueTaskRecord> answerHeld(List<QueueTaskRecord> records, QueueTaskRecord held, WaitRequest request,
            Instant at, AtomicReference<WaitAnswer> answer, PendingAnswers pending) {
        if (isPaused(held)) {
            answer.set(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.PAUSED));
            return records;
        }
        if (isHeld(held)) {
            answer.set(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK));
            return records;
        }
        switch (held.status()) {
            case OFFERED -> {
                var delivered = liveAnswer(held);
                if (delivered.isPresent()) {
                    answer.set(new WaitAnswer.Answered(held, answersOf(delivered.get())));
                } else {
                    answer.set(new WaitAnswer.Offered(held, boundAnswers(held, pending)));
                }
            }
            case CONSULTING -> answer.set(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.CONSULTING));
            case AWAITING_ANSWER -> {
                var delivered = liveAnswer(held);
                if (delivered.isPresent()) {
                    answer.set(new WaitAnswer.Answered(held, answersOf(delivered.get())));
                } else {
                    answer.set(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.AWAITING_ANSWER));
                }
            }
            case EXECUTING -> {
                if (pending.received().contains(held.queueTaskId())) {
                    answer.set(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK));
                    return records;
                }
                var returned = endAttempt(held, AttemptEnd.WAITED_AGAIN, request.reOfferBudget(), at);
                if (returned.isClosed()) {
                    answer.set(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.ATTEMPTS_SPENT));
                    return replace(records, returned);
                }
                var reoffered = lease(returned, request, at);
                answer.set(new WaitAnswer.Offered(reoffered, Answers.empty()));
                return replace(records, reoffered);
            }
            default -> answer.set(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK));
        }
        return records;
    }

    private static Optional<QueueTaskRecord> heldBy(List<QueueTaskRecord> records, String generationId) {
        return records.stream()
                .filter(task -> task.lease() != null && task.lease().generationId().equals(generationId))
                .findFirst();
    }

    private Optional<QueueTaskRecord> select(List<QueueTaskRecord> records, WaitRequest request) {
        return records.stream()
                .filter(task -> task.status() == Status.QUEUED || resumable(task))
                .filter(task -> !resumeContinuationWithoutAnswer(task))
                .filter(request::matchesRole)
                .filter(task -> !isPaused(task))
                .filter(task -> !isHeld(task))
                .filter(task -> chatBound(task, request.generationId()))
                .filter(task -> writerAllowed(records, task))
                .filter(task -> !awaitsConsultationDelivery(task))
                .min(OFFER_ORDER);
    }

    private boolean resumeContinuationWithoutAnswer(QueueTaskRecord task) {
        return task.status() == Status.QUEUED && task.continuation() != null
                && task.continuation().form() == QueueTaskRecord.ContinuationForm.RESUME
                && task.continuation().fallbackReason() == null
                && !answerConsumed(task)
                && liveAnswer(task).isEmpty();
    }

    /**
     * @param task the task
     * @return whether one of the task's consultations is not yet delivered, so the task is not offered again until the
     *         answer or the loss is delivered; an entry the record permits without a delivery place holds it too, the
     *         fail-safe direction for the record's invariant
     */
    private static boolean awaitsConsultationDelivery(QueueTaskRecord task) {
        return task.consultations().stream().anyMatch(consultation -> consultation.deliveredAt() == null);
    }

    /**
     * @param task the task
     * @return whether the task is a suspension whose answer arrived: its resume is offered with that answer
     */
    private boolean resumable(QueueTaskRecord task) {
        return task.status() == Status.SUSPENDED && liveAnswer(task).isPresent();
    }

    /** Consultation tasks first, then work tasks in creation order. */
    private static final Comparator<QueueTaskRecord> OFFER_ORDER = Comparator
            .comparing((QueueTaskRecord task) -> task.kind() == QueueTaskRecord.Kind.CONSULTATION ? 0 : 1)
            .thenComparing(QueueTaskRecord::createdAt)
            .thenComparing(QueueTaskRecord::queueTaskId);

    /**
     * @param task a task
     * @return whether the plan of the task is paused and holds the task back; a {@code chat-reply} task a chat's own
     *         generation serves is never held back by a pause, since a reply changes nothing (Model Work § Offer)
     */
    private boolean isPaused(QueueTaskRecord task) {
        return task.scope().type() == ScopeType.PLAN && !sparedByPause(task) && pause.isPaused(task.scope().id());
    }

    /**
     * @param task a task
     * @return whether a pause leaves the task: a {@code chat-reply} task where chats are bound to generations, which
     *         is the same basis the runtime spares a chat's generation on. Where no chat is bound the task is a
     *         task of its role, served by a worker a pause ends, and the pause holds it like the plan's other work
     */
    private boolean sparedByPause(QueueTaskRecord task) {
        return isChatReply(task) && chatBinding.bindsChats();
    }

    /**
     * @param task a task
     * @return whether the task is a chat's turn: the task of the state {@value #CHAT_REPLY_STATE}
     */
    public static boolean isChatReply(QueueTaskRecord task) {
        return CHAT_REPLY_STATE.equals(task.stateId());
    }

    /**
     * @param task         a task that could be offered
     * @param generationId the caller's generation
     * @return whether the binding of a chat lets the caller take the task: where chats are bound, a chat's turn goes
     *         to the generation bound to it and waits while none is, so no other worker of the role takes it; a
     *         generation bound to a chat takes no other task; where no chat is bound, the turn is a task of its role
     */
    private boolean chatBound(QueueTaskRecord task, String generationId) {
        if (isChatReply(task) && chatBinding.bindsChats()) {
            return chatBinding.generationOf(task.queueTaskId()).filter(generationId::equals).isPresent();
        }
        return !chatBinding.isChatGeneration(generationId);
    }

    private boolean isHeld(QueueTaskRecord task) {
        return integrityHold.isHeld(task.scope());
    }

    private static boolean writerAllowed(List<QueueTaskRecord> records, QueueTaskRecord task) {
        if (task.taskClass() != QueueTaskRecord.TaskClass.WRITER || task.scope().type() != ScopeType.PLAN) {
            return true;
        }
        return records.stream().noneMatch(other -> other != task
                && other.scope().equals(task.scope())
                && other.taskClass() == QueueTaskRecord.TaskClass.WRITER
                && other.lease() != null);
    }

    private static QueueTaskRecord lease(QueueTaskRecord task, WaitRequest request, Instant at) {
        var attempt = Attempt.builder()
                .attempt(task.attempts().size() + 1)
                .generationId(request.generationId())
                .jobId(request.generationId())
                .configurationDigest(request.generationDigest())
                .offeredAt(at)
                .acknowledgedAt(null)
                .endedAt(null)
                .end(null)
                .counts(false)
                .build();
        var attempts = new ArrayList<>(task.attempts());
        attempts.add(attempt);
        return task.withStatus(Status.OFFERED)
                .withLease(Lease.builder()
                        .generationId(request.generationId())
                        .jobId(request.generationId())
                        .leasedAt(at)
                        .acknowledgedAt(null)
                        .build())
                .withAttempts(attempts);
    }

    /**
     * Acknowledges an offer through the {@code ack} link. The offer may have carried the answer of a closed,
     * fallen-back task: the acknowledgement says that the worker received it, so its transaction deletes the
     * delivered-answer records bound to the task (ADR {@code workflow-task/010}).
     *
     * @param call the call
     * @param at   the instant of the acknowledgement
     * @return the task in {@code executing}, or the refusal
     */
    public CallResult acknowledge(TaskCall call, Instant at) {
        Objects.requireNonNull(at, "at");
        var accepted = new AtomicReference<QueueTaskRecord>();
        return onLeasedTask(call, task -> {
            if (task.status() != Status.OFFERED) {
                return new CallResult.Refused(TaskRefusal.LINK_NOT_AVAILABLE, task);
            }
            var attempts = acknowledged(task.attempts(), at);
            var lease = Lease.builder().generationId(task.lease().generationId()).jobId(task.lease().jobId())
                    .leasedAt(task.lease().leasedAt()).acknowledgedAt(at).build();
            var executing = task.withStatus(Status.EXECUTING).withLease(lease).withAttempts(attempts);
            accepted.set(executing);
            return new CallResult.Accepted(executing);
        }, transaction -> {
            var task = accepted.get();
            if (task != null) {
                deleteDeliveredAnswers(transaction, answersBoundTo(task.queueTaskId()));
            }
        });
    }

    /**
     * @param queueTaskId a task
     * @return the tasks whose delivered-answer record is bound to that task: the closed tasks whose answer its offer
     *         carried; an unreadable record is bound to none
     */
    private List<String> answersBoundTo(String queueTaskId) {
        var sources = new ArrayList<String>();
        for (var source : queue.deliveredAnswerTaskIds()) {
            if (readableAnswer(source).map(DeliveredAnswerRecord::boundTo).filter(queueTaskId::equals).isPresent()) {
                sources.add(source);
            }
        }
        return sources;
    }

    /**
     * Closes the task with the outcome {@code submitted} in the transaction that validates the submit, after checking
     * that every skill the task requires was delivered to the generation (Model Work § Loaded before Submit).
     *
     * @param call     the call
     * @param required the skills the task requires
     * @param at       the instant of the submit
     * @return the closed task, or the refusal
     */
    public CallResult submit(TaskCall call, List<RoleSkill> required, Instant at) {
        Objects.requireNonNull(required, "required");
        Objects.requireNonNull(at, "at");
        return onLeasedTask(call, task -> {
            if (task.status() != Status.EXECUTING) {
                return new CallResult.Refused(TaskRefusal.LINK_NOT_AVAILABLE, task);
            }
            if (task.kind() == QueueTaskRecord.Kind.CONSULTATION) {
                return new CallResult.Refused(TaskRefusal.LINK_NOT_AVAILABLE, task);
            }
            if (isChatReply(task) && required.stream().noneMatch(skill -> CHAT_SKILL.equals(skill.uri()))) {
                return new CallResult.Refused(TaskRefusal.SKILLS_NOT_LOADED, task, List.of(CHAT_SKILL));
            }
            var missing = skills.missing(call.generationId(), required);
            if (!missing.isEmpty()) {
                return new CallResult.Refused(TaskRefusal.SKILLS_NOT_LOADED, task,
                        missing.stream().map(RoleSkill::uri).toList());
            }
            return new CallResult.Accepted(close(task, Outcome.SUBMITTED, null, AttemptEnd.CLOSED, at));
        });
    }

    /**
     * @param call the call
     * @param at   the instant of the submit
     * @return the closed task, or the refusal
     * @see #submit(TaskCall, List, Instant)
     * @implNote this form is for a task that requires no skill; a task whose role requires skills uses
     *           {@link #submit(TaskCall, List, Instant)}
     */
    public CallResult submit(TaskCall call, Instant at) {
        return submit(call, List.of(), at);
    }

    /**
     * Closes the task with the outcome {@code infeasible}, through the entity's {@code infeasible} link.
     *
     * @param call the call
     * @param at   the instant of the report
     * @return the closed task, or the refusal
     */
    public CallResult infeasible(TaskCall call, Instant at) {
        Objects.requireNonNull(at, "at");
        return onLeasedTask(call, task -> task.status() == Status.EXECUTING
                && task.kind() != QueueTaskRecord.Kind.CONSULTATION
                ? new CallResult.Accepted(close(task, Outcome.INFEASIBLE, null, AttemptEnd.CLOSED, at))
                : new CallResult.Refused(TaskRefusal.LINK_NOT_AVAILABLE, task));
    }

    /**
     * Ends the attempt of a task without a result and re-offers the task within the budget of its state.
     *
     * @param call   the call
     * @param end    how the attempt ended; one of {@code worker_lost}, {@code exited_without_submit},
     *               {@code waited_again}, {@code budget}, {@code start_failure}, {@code restart}, {@code drain},
     *               {@code usage_limit}, {@code withdrawn} or {@code deadline_expired}
     * @param budget the re-offer budget of the state
     * @param at     the instant the attempt ended
     * @return the task as it stands after the call, or the refusal
     */
    public CallResult report(TaskCall call, AttemptEnd end, int budget, Instant at) {
        Objects.requireNonNull(end, "end");
        Objects.requireNonNull(at, "at");
        if (budget < 0) {
            throw new IllegalArgumentException("A re-offer budget is not negative: " + budget);
        }
        if (!REPORTABLE.contains(end)) {
            return onLeasedTask(call, task -> new CallResult.Refused(TaskRefusal.LINK_NOT_AVAILABLE, task));
        }
        return onLeasedTask(call, task -> {
            if (end == AttemptEnd.WITHDRAWN) {
                return new CallResult.Accepted(close(task, Outcome.LOST, LostReason.WITHDRAWN, end, at));
            }
            if (end == AttemptEnd.DEADLINE_EXPIRED) {
                return new CallResult.Accepted(close(task, Outcome.LOST, LostReason.DEADLINE_EXPIRED, end, at));
            }
            return new CallResult.Accepted(endAttempt(task, end, budget, at));
        });
    }

    private static final Set<AttemptEnd> REPORTABLE = EnumSet.of(AttemptEnd.WORKER_LOST,
            AttemptEnd.EXITED_WITHOUT_SUBMIT, AttemptEnd.WAITED_AGAIN, AttemptEnd.BUDGET, AttemptEnd.START_FAILURE,
            AttemptEnd.RESTART, AttemptEnd.DRAIN, AttemptEnd.USAGE_LIMIT, AttemptEnd.WITHDRAWN,
            AttemptEnd.DEADLINE_EXPIRED);

    /**
     * Holds the task for the answer to its question (Model Work § Continuing after a Question, hold form): the task
     * stays leased to the asking generation, moves to {@code awaiting_answer}, and offers nothing but {@code pm_wait}
     * until the answer is acknowledged. The attempt is not ended, so the hold spends no re-offer.
     *
     * @param call         the call
     * @param continuation the continuation the question left, of the form {@code hold}
     * @param at           the instant of the ask
     * @return the task in {@code awaiting_answer}, or the refusal
     */
    public CallResult hold(TaskCall call, Continuation continuation, Instant at) {
        Objects.requireNonNull(continuation, "continuation");
        Objects.requireNonNull(at, "at");
        return onLeasedTask(call, task -> {
            if (task.status() != Status.EXECUTING
                    || continuation.form() != QueueTaskRecord.ContinuationForm.HOLD) {
                return new CallResult.Refused(TaskRefusal.LINK_NOT_AVAILABLE, task);
            }
            return new CallResult.Accepted(task.withStatus(Status.AWAITING_ANSWER).withContinuation(continuation));
        });
    }

    /**
     * Delivers the answer of a closed question to the task that asked it (Model Work § Continuing after a Question,
     * answer acknowledgement): a holding task receives it at its pending or next {@code pm_wait}, a suspended task at
     * the offer of its resumed generation. The answer is held until it is acknowledged, which is what re-opens the
     * task's links; a question no open task of this queue holds is not delivered.
     *
     * @param questionId the closed question
     * @param answers    the answer's items, one per answered part
     * @param at         the instant of the delivery
     * @return the task the answer was delivered to, or empty when no holding or suspended task asked that question
     */
    public Optional<QueueTaskRecord> answer(String questionId, Answers answers, Instant at) {
        return answer(null, questionId, answers, at);
    }

    /**
     * Delivers the answer of a closed question to the task of one scope that asked it. One project queue serves several
     * plan and epic scopes, and a question id is unique only within its scope, so a caller that knows the scope names it;
     * without a scope the answer is delivered only when exactly one open task of the queue holds that question.
     *
     * @param scope      the scope of the question, or {@code null} when the caller does not know it
     * @param questionId the closed question
     * @param answers    the answer's items, one per answered part
     * @param at         the instant of the delivery
     * @return the task the answer was delivered to, or empty when no open task, or more than one, holds that question
     */
    public Optional<QueueTaskRecord> answer(QueueTaskRecord.@Nullable Scope scope, String questionId, Answers answers,
            Instant at) {
        Objects.requireNonNull(questionId, "questionId");
        Objects.requireNonNull(answers, "answers");
        Objects.requireNonNull(at, "at");
        var target = new AtomicReference<QueueTaskRecord>();
        var ambiguous = new AtomicBoolean();
        var items = itemsOf(answers);
        queue.updateAll(records -> {
            var candidates = records.stream()
                    .filter(task -> scope == null || task.scope().equals(scope))
                    .filter(task -> holdsQuestion(task, questionId))
                    .toList();
            if (candidates.size() > 1) {
                ambiguous.set(true);
                return records;
            }
            if (candidates.size() == 1) {
                target.set(candidates.getFirst());
            }
            return records;
        }, transaction -> {
            var found = target.get();
            if (!ambiguous.get() && found != null) {
                var deliveredAnswer = DeliveredAnswerRecord.builder()
                        .queueTaskId(found.queueTaskId())
                        .questionId(questionId)
                        .generationId(generationOf(found))
                        .deliveredAt(at)
                        .answers(items)
                        .build();
                queue.writeDeliveredAnswer(transaction, deliveredAnswer);
            }
        });
        if (ambiguous.get()) {
            return Optional.empty();
        }
        return Optional.ofNullable(target.get());
    }

    private static @Nullable String generationOf(QueueTaskRecord task) {
        if (task.lease() != null) {
            return task.lease().generationId();
        }
        return task.attempts().isEmpty() ? null : task.attempts().getLast().generationId();
    }

    private static boolean holdsQuestion(QueueTaskRecord task, String questionId) {
        var continuation = task.continuation();
        return continuation != null
                && continuation.questionId().equals(questionId)
                && (task.status() == Status.AWAITING_ANSWER || task.status() == Status.SUSPENDED
                || task.status() == Status.QUEUED || task.status() == Status.OFFERED);
    }

    /**
     * @param queueTaskId the task
     * @return the instant the answer was delivered to the task, empty when none is waiting
     */
    public Optional<Instant> answerDeliveredAt(String queueTaskId) {
        return durableAnswer(Objects.requireNonNull(queueTaskId, ARG_QUEUE_TASK_ID))
                .map(DeliveredAnswerRecord::deliveredAt);
    }

    /**
     * @param queueTaskId the task
     * @return the answer delivered to the task and not yet acknowledged, empty when none is waiting
     */
    public Optional<Answers> deliveredAnswers(String queueTaskId) {
        return durableAnswer(Objects.requireNonNull(queueTaskId, ARG_QUEUE_TASK_ID)).map(TaskProtocol::answersOf);
    }

    /**
     * Acknowledges the answer of a holding task through the {@code ack} link of the representation that carried it: the
     * task returns to {@code executing} and its links are offered again (Model Work § Answer acknowledgement). Only an
     * answer that was delivered can be acknowledged, and only by the generation that holds the task. A delivered-answer
     * record the store refuses as unreadable is no delivered answer: the call is refused {@code link_not_available}.
     *
     * @param call the call
     * @param at   the instant of the acknowledgement
     * @return the task in {@code executing}, or the refusal
     */
    public CallResult acknowledgeAnswer(TaskCall call, Instant at) {
        Objects.requireNonNull(at, "at");
        var accepted = new AtomicReference<QueueTaskRecord>();
        return onLeasedTask(call, task -> {
            if (readableAnswer(task.queueTaskId()).isEmpty()) {
                return new CallResult.Refused(TaskRefusal.LINK_NOT_AVAILABLE, task);
            }
            QueueTaskRecord next;
            if (task.status() == Status.AWAITING_ANSWER) {
                next = task.withStatus(Status.EXECUTING);
            } else if (task.status() == Status.OFFERED) {
                var lease = Lease.builder()
                        .generationId(task.lease().generationId())
                        .jobId(task.lease().jobId())
                        .leasedAt(task.lease().leasedAt())
                        .acknowledgedAt(at)
                        .build();
                next = task.withStatus(Status.EXECUTING).withLease(lease)
                        .withAttempts(acknowledged(task.attempts(), at));
            } else {
                return new CallResult.Refused(TaskRefusal.LINK_NOT_AVAILABLE, task);
            }
            accepted.set(next);
            return new CallResult.Accepted(next);
        }, transaction -> {
            var task = accepted.get();
            if (task != null) {
                queue.deleteDeliveredAnswer(transaction, task.queueTaskId());
            }
        });
    }

    /**
     * Falls a continuation back (Model Work § Continuing after a Question, fallback): the task closes {@code asked}
     * carrying its question, the continuation records the reason, and the stored session is dropped. The work
     * continues in a new task that carries the answer in its {@code facts.answers}: the delivered-answer record stays
     * with the closed task, bound to the next task from the transaction that records its offer, until the
     * transaction that acknowledges that offer deletes it. A task whose
     * delivered-answer record is unreadable is not closed: the call is refused {@code link_not_available}.
     *
     * @param call   the call
     * @param reason why the continuation fell back
     * @param at     the instant of the fallback
     * @return the closed task, or the refusal
     */
    public CallResult fallback(TaskCall call, FallbackReason reason, Instant at) {
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(at, "at");
        return onLeasedTask(call, task -> mayFallBack(task)
                ? new CallResult.Accepted(applyFallback(task, reason, at))
                : new CallResult.Refused(TaskRefusal.LINK_NOT_AVAILABLE, task));
    }

    /**
     * Falls a continuation that holds no lease back, for the server: the stored session is dropped because its worktree
     * head, its configuration digest, its harness version or the session itself no longer fits (Model Work § Resume
     * refused), or because the hold's limit passed; the task closes {@code asked} and the next task carries the answer.
     *
     * @param queueTaskId the holding or suspended task
     * @param reason      why the continuation fell back
     * @param at          the instant of the fallback
     * @return the closed task, empty when the task is not a continuation the server may end or its delivered-answer
     *         record is unreadable
     */
    public Optional<QueueTaskRecord> fallback(String queueTaskId, FallbackReason reason, Instant at) {
        Objects.requireNonNull(queueTaskId, ARG_QUEUE_TASK_ID);
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(at, "at");
        var closed = new AtomicReference<QueueTaskRecord>();
        queue.updateAll(records -> {
            var after = new ArrayList<QueueTaskRecord>(records.size());
            for (var task : records) {
                if (task.queueTaskId().equals(queueTaskId) && mayFallBack(task)) {
                    var settled = applyFallback(task, reason, at);
                    closed.set(settled);
                    after.add(settled);
                } else {
                    after.add(task);
                }
            }
            return after;
        });
        return Optional.ofNullable(closed.get());
    }

    /**
     * Withdraws a task that waits for an answer in its envelope because a revision of its plan was applied: the
     * envelope was made before the revision. That is a task that holds its envelope ({@code awaiting_answer}) and a
     * task suspended with its question ({@code suspended}), whose stored session belongs to the old envelope and is
     * never resumed. The task closes {@code asked} with the fallback reason {@code plan_revised}, its question is
     * kept, its session is dropped, its lease is released and a running attempt ends {@code closed}, which spends
     * no re-offer; the attempt of a suspended task ended with its suspension and stays as it is. A task a fence or the
     * restart sweep returned to {@code queued} with its question is neither, so it is not withdrawn and can still wait
     * for its next offer in the envelope the revision made stale. The queue is another
     * store than the plan's scope, so the caller calls this after the commit of the plan's transaction, never inside
     * it. The answer is that of the recovery, so a caller treats both alike: a task named as left is delivered no
     * answer until a recovery withdrew it.
     *
     * @param queueTaskId the task that waits for the answer
     * @param at          the instant of the withdrawal
     * @return the task withdrawn, and the task left because its delivered-answer record is unreadable; both empty
     *         when the task does not wait for an answer or is closed already
     */
    public RevisionRecovery withdrawForRevision(String queueTaskId, Instant at) {
        Objects.requireNonNull(queueTaskId, ARG_QUEUE_TASK_ID);
        Objects.requireNonNull(at, "at");
        var unreadable = new ArrayList<String>();
        var withdrawn = withdrawWaiting(task -> task.queueTaskId().equals(queueTaskId), unreadable, at);
        return new RevisionRecovery(withdrawn, unreadable);
    }

    /**
     * What a withdrawal for a revision did, the live act's and the recovery's.
     *
     * @param withdrawn  the tasks this call withdrew, in the order of the queue
     * @param unreadable the ids of the tasks the revision made stale whose delivered-answer record cannot be read: they
     *                   are not withdrawn, and the caller delivers them no answer and takes no acknowledgement of
     *                   them until the record is repaired and a recovery withdrew them
     * @since 0.1
     */
    public record RevisionRecovery(List<QueueTaskRecord> withdrawn, List<String> unreadable) {

        /** Copies both lists. */
        public RevisionRecovery {
            withdrawn = List.copyOf(Objects.requireNonNull(withdrawn, "withdrawn"));
            unreadable = List.copyOf(Objects.requireNonNull(unreadable, "unreadable"));
        }

        /**
         * @return whether every task the revision made stale is withdrawn
         */
        public boolean complete() {
            return unreadable.isEmpty();
        }
    }

    /**
     * Makes good the withdrawals an applied revision of a plan still owes, for the recovery: every task of the scope
     * that waits for an answer, held or suspended, and whose last attempt was offered before the revision is withdrawn
     * as {@link #withdrawForRevision(String, Instant)} withdraws one. The revision's instant is the plan's own record
     * of it. A task offered after the revision holds an envelope of the revised plan and stays, and a task that was
     * withdrawn is closed, so a second call changes nothing and writes no record. The test is the offer of the
     * envelope and not the instant of the question: an envelope made before the revision is stale whenever its task
     * asked, so a task of the plan that was offered before the revision and asked behind it is withdrawn as well.
     * <p>
     * The recovery runs before {@link #restartSweep}, before a wait of the plan's tasks is served and before the
     * answer to a question of the plan is delivered ({@link #answer}): a withdrawal that failed behind the commit
     * while the daemon went on is made good there, and the answer then reaches no task of the old envelope. The sweep
     * ends the attempt of a dead generation as {@code restart} and returns the task to {@code queued} with its question,
     * and behind it the record no longer says whether the task held its envelope or had taken its answer and gone back
     * to its work, which keeps the continuation as well: the recovery cannot withdraw the one without closing the
     * other, so it withdraws neither. A task whose delivered-answer record cannot be read is not withdrawn, since its
     * answer could not be handed on; the result names it, and the sweep waits until a recovery is
     * {@linkplain RevisionRecovery#complete() complete}: swept, the task would stay queued also behind the repair of
     * its record.
     *
     * @param scope     the plan's scope
     * @param revisedAt the instant the plan's last applied revision was recorded
     * @param at        the instant of the recovery
     * @return the tasks withdrawn by this call and those that could not be withdrawn
     */
    public RevisionRecovery withdrawRevised(QueueTaskRecord.Scope scope, Instant revisedAt, Instant at) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(revisedAt, "revisedAt");
        Objects.requireNonNull(at, "at");
        var unreadable = new ArrayList<String>();
        var withdrawn = withdrawWaiting(task -> task.scope().equals(scope) && task.currentAttempt()
                .filter(attempt -> attempt.offeredAt().isBefore(revisedAt)).isPresent(), unreadable, at);
        withdrawn.forEach(task -> LOGGER.info(WorkflowLogMessages.INFO.WAITING_TASK_WITHDRAWN_FOR_REVISION,
                task.queueTaskId(), scope.id(), revisedAt));
        return new RevisionRecovery(withdrawn, unreadable);
    }

    /**
     * Closes every task the filter names that waits for an answer, held or suspended, and writes no other record.
     *
     * @param named      names the tasks to withdraw
     * @param unreadable takes the ids of the named tasks whose delivered-answer record cannot be read
     * @param at         the instant of the withdrawal
     * @return the tasks withdrawn, in the order of the queue
     */
    private List<QueueTaskRecord> withdrawWaiting(Predicate<QueueTaskRecord> named, List<String> unreadable,
            Instant at) {
        var withdrawn = new ArrayList<QueueTaskRecord>();
        queue.updateAll(records -> {
            withdrawn.clear();
            unreadable.clear();
            var after = new ArrayList<QueueTaskRecord>(records.size());
            for (var task : records) {
                after.add(withdrawnOrKept(task, waitsForAnswer(task) && named.test(task), unreadable, withdrawn, at));
            }
            return after;
        });
        return List.copyOf(withdrawn);
    }

    private QueueTaskRecord withdrawnOrKept(QueueTaskRecord task, boolean stale, List<String> unreadable,
            List<QueueTaskRecord> withdrawn, Instant at) {
        if (!stale) {
            return task;
        }
        if (answerUnreadable(task.queueTaskId())) {
            unreadable.add(task.queueTaskId());
            return task;
        }
        var settled = applyFallback(task, FallbackReason.PLAN_REVISED, at);
        withdrawn.add(settled);
        return settled;
    }

    /**
     * Whether a task waits for an answer in an envelope of its own, holding it or suspended with its session, with a
     * continuation that has not fallen back.
     */
    private static boolean waitsForAnswer(QueueTaskRecord task) {
        var continuation = task.continuation();
        return canFallBack(task) && continuation != null && continuation.fallbackReason() == null;
    }

    private static boolean canFallBack(QueueTaskRecord task) {
        return task.continuation() != null
                && (task.status() == Status.AWAITING_ANSWER || task.status() == Status.SUSPENDED);
    }

    /**
     * @param task the task
     * @return whether the task is a continuation that may fall back now: one whose delivered-answer record, if it has
     *         one, can be read, so the answer the fallback hands to the next task is never an unreadable one
     */
    private boolean mayFallBack(QueueTaskRecord task) {
        return canFallBack(task) && !answerUnreadable(task.queueTaskId());
    }

    private static QueueTaskRecord applyFallback(QueueTaskRecord task, FallbackReason reason, Instant at) {
        var continuation = task.continuation();
        var dropped = Continuation.builder()
                .questionId(continuation.questionId())
                .form(continuation.form())
                .holdUntil(continuation.holdUntil())
                .sessionId(null)
                .suspendedAt(continuation.suspendedAt())
                .resumeUntil(continuation.resumeUntil())
                .suspendedDigest(continuation.suspendedDigest())
                .suspendedHead(continuation.suspendedHead())
                .fallbackReason(reason)
                .build();
        var asked = task.withContinuation(dropped).withQuestionId(continuation.questionId());
        var attemptsEnded = asked.attempts().isEmpty() || asked.currentAttempt().orElseThrow().end() != null
                ? asked : asked.withAttempts(ended(asked.attempts(), AttemptEnd.CLOSED, at));
        return attemptsEnded.withLease(null)
                .withStatus(Status.CLOSED)
                .withOutcome(Outcome.ASKED)
                .withClosedAt(at);
    }

    /**
     * Applies the resume gate to one suspended task: the gate's refusal is recorded as the task's fallback reason
     * through {@link #fallback(String, FallbackReason, Instant)}; an intact suspension stays suspended.
     *
     * @param queueTaskId             the suspended task
     * @param suspendedHarnessVersion the enrolled harness version at the suspension, or {@code null} when unknown
     * @param current                 the current facts of the role, harness and worktree
     * @param at                      the instant of the resume decision
     * @return the closed task when the gate refused the resume, empty when the task is intact, not a suspension or
     *         its delivered-answer record is unreadable
     */
    public Optional<QueueTaskRecord> checkResume(String queueTaskId, @Nullable String suspendedHarnessVersion,
            ResumeGate.Current current, Instant at) {
        Objects.requireNonNull(queueTaskId, ARG_QUEUE_TASK_ID);
        Objects.requireNonNull(current, "current");
        Objects.requireNonNull(at, "at");
        var closed = new AtomicReference<QueueTaskRecord>();
        queue.updateAll(records -> {
            var after = new ArrayList<QueueTaskRecord>(records.size());
            for (var task : records) {
                var continuation = task.continuation();
                var suspended = task.queueTaskId().equals(queueTaskId) && task.status() == Status.SUSPENDED
                        && continuation != null && continuation.form() == QueueTaskRecord.ContinuationForm.RESUME
                        && continuation.fallbackReason() == null && !answerUnreadable(queueTaskId);
                if (!suspended) {
                    after.add(task);
                    continue;
                }
                var refusal = ResumeGate.refuse(ResumeGate.Suspended.of(continuation, suspendedHarnessVersion),
                        current, at);
                if (refusal.isEmpty()) {
                    after.add(task);
                } else {
                    var settled = applyFallback(task, refusal.get(), at);
                    closed.set(settled);
                    after.add(settled);
                }
            }
            return after;
        });
        return Optional.ofNullable(closed.get());
    }

    /**
     * Records that a resumed generation did not acknowledge the offer of its suspended task within its deadline: the
     * task closes {@code asked} with {@code resume_unacknowledged}. The offer must still be leased to that generation at
     * the named attempt, so a stale timeout cannot close a later generation's or a later attempt's offer of the task.
     *
     * @param queueTaskId  the offered suspended task
     * @param generationId the resumed generation whose offer timed out
     * @param attempt      the offer attempt the deadline belongs to
     * @param at           the instant of the refusal
     * @return the closed task, empty when the task is not an offered suspension of that generation and attempt or
     *         its delivered-answer record is unreadable
     */
    public Optional<QueueTaskRecord> resumeUnacknowledged(String queueTaskId, String generationId, int attempt,
            Instant at) {
        Objects.requireNonNull(queueTaskId, ARG_QUEUE_TASK_ID);
        Objects.requireNonNull(generationId, "generationId");
        if (attempt < 1) {
            throw new IllegalArgumentException("attempt must be at least 1: " + attempt);
        }
        Objects.requireNonNull(at, "at");
        var closed = new AtomicReference<QueueTaskRecord>();
        queue.updateAll(records -> {
            var after = new ArrayList<QueueTaskRecord>(records.size());
            for (var task : records) {
                var continuation = task.continuation();
                var atAttempt = task.currentAttempt().map(Attempt::attempt).orElse(0) == attempt;
                if (task.queueTaskId().equals(queueTaskId) && task.status() == Status.OFFERED
                        && task.lease() != null && task.lease().generationId().equals(generationId) && atAttempt
                        && continuation != null && continuation.form() == QueueTaskRecord.ContinuationForm.RESUME
                        && continuation.fallbackReason() == null && !answerUnreadable(queueTaskId)) {
                    var settled = applyFallback(task, ResumeGate.unacknowledged(), at);
                    closed.set(settled);
                    after.add(settled);
                } else {
                    after.add(task);
                }
            }
            return after;
        });
        return Optional.ofNullable(closed.get());
    }

    /**
     * The result of the restart sweep: the leases released from generations that no longer exist, the suspended
     * tasks the resume gate refused and the delivered-answer records of vanished tasks that were swept.
     *
     * @param releasedLeases the task ids whose lease was released
     * @param fellBack       the suspended task ids that closed {@code asked} by the gate
     * @param sweptAnswers   the task ids whose orphan delivered-answer record was swept
     * @since 0.1
     */
    public record RestartSweep(List<String> releasedLeases, List<String> fellBack, List<String> sweptAnswers) {

        /** Copies all lists. */
        public RestartSweep {
            releasedLeases = List.copyOf(Objects.requireNonNull(releasedLeases, "releasedLeases"));
            fellBack = List.copyOf(Objects.requireNonNull(fellBack, "fellBack"));
            sweptAnswers = List.copyOf(Objects.requireNonNull(sweptAnswers, "sweptAnswers"));
        }
    }

    /**
     * Sweeps the queue after a runtime restart (Model Work § Continuing after a Question, Fencing and restarts): a task
     * leased to a generation that no longer exists releases its lease and returns to {@code queued} with the attempt end
     * {@code restart}; a suspended task is checked by {@link ResumeGate} and falls back with the refusal recorded, while
     * an intact suspension stays suspended (no lease, no model slot, its session with the harness). The answer of a
     * suspension that falls back stays in its delivered-answer record for the next task; a suspension whose record is
     * unreadable is left as it is, so the sweep returns its result and throws nothing after its commit.
     *
     * @param generationAlive           whether a generation still exists in the restarted runtime
     * @param currentFacts              the current role, harness and worktree facts per task; empty when unknown, which
     *                                  leaves the suspension as it is
     * @param suspendedHarnessVersions  the enrolled harness version at the suspension per task; empty when unknown
     * @param at                        the instant of the sweep
     * @return the released leases and the tasks the gate refused
     */
    public RestartSweep restartSweep(Predicate<String> generationAlive,
            Function<QueueTaskRecord, Optional<ResumeGate.Current>> currentFacts,
            Function<QueueTaskRecord, Optional<String>> suspendedHarnessVersions, Instant at) {
        Objects.requireNonNull(generationAlive, "generationAlive");
        Objects.requireNonNull(currentFacts, "currentFacts");
        Objects.requireNonNull(suspendedHarnessVersions, "suspendedHarnessVersions");
        Objects.requireNonNull(at, "at");
        var released = new ArrayList<String>();
        var fallen = new ArrayList<QueueTaskRecord>();
        var swept = new ArrayList<String>();
        var pending = new PendingAnswers();
        queue.updateAllAfter(records -> {
            var after = new ArrayList<QueueTaskRecord>(records.size());
            for (var task : records) {
                after.add(sweepTask(task, generationAlive, currentFacts, suspendedHarnessVersions, at, released,
                        fallen));
            }
            reconcileDeliveredAnswers(records, pending);
            return after;
        }, transaction -> {
            deleteDeliveredAnswers(transaction, pending.deletes());
            swept.addAll(queue.sweepOrphanDeliveredAnswers(transaction));
        });
        return new RestartSweep(released, fallen.stream().map(QueueTaskRecord::queueTaskId).toList(), swept);
    }

    private QueueTaskRecord sweepTask(QueueTaskRecord task, Predicate<String> generationAlive,
            Function<QueueTaskRecord, Optional<ResumeGate.Current>> currentFacts,
            Function<QueueTaskRecord, Optional<String>> suspendedHarnessVersions, Instant at, List<String> released,
            List<QueueTaskRecord> fallen) {
        if (task.status() == Status.CLOSED) {
            return task;
        }
        var lease = task.lease();
        if (lease != null && !generationAlive.test(lease.generationId())) {
            var current = task.attempts().isEmpty() || task.currentAttempt().orElseThrow().end() != null
                    ? task : task.withAttempts(ended(task.attempts(), AttemptEnd.RESTART, at));
            released.add(task.queueTaskId());
            return current.withLease(null).withStatus(Status.QUEUED);
        }
        var continuation = task.continuation();
        if (task.status() != Status.SUSPENDED || continuation == null
                || continuation.form() != QueueTaskRecord.ContinuationForm.RESUME
                || continuation.fallbackReason() != null || answerUnreadable(task.queueTaskId())) {
            return task;
        }
        var facts = currentFacts.apply(task);
        if (facts.isEmpty()) {
            if (resumable(task)) {
                var settled = applyFallback(task, FallbackReason.CONFIGURATION_CHANGED, at);
                fallen.add(settled);
                return settled;
            }
            return task;
        }
        var suspended = ResumeGate.Suspended.of(continuation, suspendedHarnessVersions.apply(task).orElse(null));
        var refusal = ResumeGate.refuse(suspended, facts.get(), at);
        if (refusal.isEmpty()) {
            return task;
        }
        var settled = applyFallback(task, refusal.get(), at);
        fallen.add(settled);
        return settled;
    }

    /**
     * Suspends the task: the attempting worker ended with its session stored and the task waits for its answer.
     *
     * @param call         the call
     * @param continuation the continuation the question left
     * @param at           the instant of the suspension
     * @return the task in {@code suspended}, or the refusal
     */
    public CallResult suspend(TaskCall call, Continuation continuation, Instant at) {
        Objects.requireNonNull(continuation, "continuation");
        Objects.requireNonNull(at, "at");
        return onLeasedTask(call, task -> {
            if (task.status() != Status.AWAITING_ANSWER
                    || continuation.form() != QueueTaskRecord.ContinuationForm.RESUME) {
                return new CallResult.Refused(TaskRefusal.LINK_NOT_AVAILABLE, task);
            }
            return new CallResult.Accepted(task
                    .withAttempts(ended(task.attempts(), AttemptEnd.SUSPENDED, at))
                    .withLease(null)
                    .withStatus(Status.SUSPENDED)
                    .withContinuation(continuation));
        });
    }

    /**
     * Records an off-track signal and takes its action. The signal is recorded at most once per attempt; a
     * {@code restart} (and a {@code yield}, which acts as a restart for every task but an envelope) ends the attempt
     * with {@code end: off_track} and re-offers the task within its budget.
     *
     * @param call   the call
     * @param signal the signal and the action the role artifact chose
     * @param budget the re-offer budget of the state
     * @param at     the instant the signal was raised
     * @return the task as it stands after the call, or the refusal
     */
    public CallResult offTrack(TaskCall call, OffTrackSignal signal, int budget, Instant at) {
        Objects.requireNonNull(signal, "signal");
        Objects.requireNonNull(at, "at");
        requireBudget(budget);
        return signal(call, signal, budget, at, CallResult.Accepted::new, task -> {
        });
    }

    /**
     * Records the supervisor's {@code agent_started} detection: its {@code security} audit record naming the
     * executable, the signal with the action {@code restart}, the end of the attempt {@code off_track} and the
     * re-offer within the budget.
     *
     * @param call   the call
     * @param event  the detection
     * @param budget the re-offer budget of the state
     * @return the task as it stands after the call, or the refusal
     */
    public CallResult agentStarted(TaskCall call, SecurityAudit.Event event, int budget) {
        Objects.requireNonNull(event, "event");
        requireBudget(budget);
        return signal(call, OffTrackSignal.agentStarted(event.executable()), budget, event.at(), task -> {
            if (!event.generationId().equals(call.generationId()) || !event.queueTaskId().equals(call.queueTaskId())) {
                throw new IllegalArgumentException("The detection names another worker or task than the call: " + event);
            }
            var attempt = task.currentAttempt().orElseThrow().attempt();
            if (event.attempt() != attempt) {
                throw new IllegalArgumentException(
                        "The detection names the attempt %d, the task runs the attempt %d: %s"
                                .formatted(event.attempt(), attempt, event));
            }
            return new CallResult.Accepted(task);
        }, task -> audit.agentStarted(event));
    }

    private CallResult signal(TaskCall call, OffTrackSignal signal, int budget, Instant at,
            Function<QueueTaskRecord, CallResult> guard,
            Consumer<QueueTaskRecord> acceptedAction) {
        var recorded = onLeasedTask(call, task -> {
            var guarded = guard.apply(task);
            if (guarded instanceof CallResult.Refused) {
                return guarded;
            }
            var attempt = task.currentAttempt().orElseThrow();
            var held = task.signals().stream().filter(existing -> existing.signal() == signal.signal()
                    && existing.attempt() == attempt.attempt()).findFirst();
            if (held.isPresent()) {
                if (held.get().action() != signal.action()) {
                    return new CallResult.Refused(TaskRefusal.INVALID_LINK_ARGS, task);
                }
                return new CallResult.Accepted(task);
            }
            var signals = new ArrayList<>(task.signals());
            signals.add(Signal.builder()
                    .signal(signal.signal())
                    .attempt(attempt.attempt())
                    .action(signal.action())
                    .measurement(signal.measurement())
                    .threshold(signal.threshold())
                    .at(at)
                    .build());
            var recordedTask = task.withSignals(signals);
            if (signal.action() != SignalAction.RESTART && signal.action() != SignalAction.YIELD) {
                return new CallResult.Accepted(recordedTask);
            }
            return new CallResult.Accepted(endAttempt(recordedTask, AttemptEnd.OFF_TRACK, budget, at));
        });
        if (recorded instanceof CallResult.Accepted(QueueTaskRecord acceptedTask)) {
            appendMissingSignalEntry(acceptedTask, signal, at);
            acceptedAction.accept(acceptedTask);
        }
        return recorded;
    }

    /**
     * Pauses a plan now: every open attempt of its tasks ends with {@code end: paused} without spending a re-offer, its
     * lease is released, and the task is queued again without its stale continuation. A {@code chat-reply} task keeps
     * its lease and its attempt: a pause leaves a reply that is being written (State Catalogue, A Paused Plan).
     *
     * @param planId the plan
     * @param at     the instant of the pause
     * @return the number of attempts the pause ended
     */
    public int pausePlan(String planId, Instant at) {
        Objects.requireNonNull(planId, "planId");
        Objects.requireNonNull(at, "at");
        var ended = new AtomicReference<>(0);
        queue.updateAll(records -> {
            var count = 0;
            var after = new ArrayList<QueueTaskRecord>(records.size());
            for (var task : records) {
                if (task.lease() != null && task.scope().type() == ScopeType.PLAN
                        && planId.equals(task.scope().id()) && !sparedByPause(task)) {
                    after.add(task.withAttempts(ended(task.attempts(), AttemptEnd.PAUSED, at))
                            .withLease(null)
                            .withContinuation(null)
                            .withStatus(Status.QUEUED));
                    count++;
                } else {
                    after.add(task);
                }
            }
            ended.set(count);
            return after;
        });
        return ended.get();
    }

    /**
     * Ends a plan's tasks: every task of the plan that has not closed is withdrawn and closed, its open attempt ended
     * {@code withdrawn} without spending a re-offer, and its lease and continuation released. A plan that ends never
     * offers its tasks again, so nothing is queued for a scope that no longer exists.
     *
     * @param planId the plan
     * @param at     the instant of the end
     * @return the number of tasks the end closed
     */
    public int endPlan(String planId, Instant at) {
        return endScope(ScopeType.PLAN, planId, at);
    }

    /**
     * Ends a plan's tasks as {@link #endPlan(String, Instant)} does, and then takes the step that follows, also when
     * the tasks could not be withdrawn: the withdrawal reads the whole queue, and one unreadable task of any scope
     * must not keep the workers of the ended plan at work.
     *
     * @param planId the plan
     * @param at     the instant of the end
     * @param then   what follows the withdrawal; its failure is suppressed in that of the withdrawal
     * @return the number of tasks the end closed
     */
    public int endPlan(String planId, Instant at, Runnable then) {
        try (var _ = (Following) then::run) {
            return endPlan(planId, at);
        }
    }

    /**
     * Ends an epic's tasks: every task of the epic scope that has not closed is withdrawn and closed, its open attempt
     * ended {@code withdrawn} without spending a re-offer, and its lease and continuation released. A plan's tasks
     * are not touched; the operator's cancel ends a plan through the plan end.
     *
     * @param epicId the epic
     * @param at     the instant of the end
     * @return the number of tasks the end closed
     */
    public int endEpic(String epicId, Instant at) {
        return endScope(ScopeType.EPIC, epicId, at);
    }

    /**
     * Ends an epic's tasks as {@link #endEpic(String, Instant)} does, and then takes the step that follows, also when
     * the tasks could not be withdrawn, as {@link #endPlan(String, Instant, Runnable)} does for a plan.
     *
     * @param epicId the epic
     * @param at     the instant of the end
     * @param then   what follows the withdrawal; its failure is suppressed in that of the withdrawal
     * @return the number of tasks the end closed
     */
    public int endEpic(String epicId, Instant at, Runnable then) {
        try (var _ = (Following) then::run) {
            return endEpic(epicId, at);
        }
    }

    /** The step behind a withdrawal, taken when the withdrawal is left, by its return or by its failure. */
    @FunctionalInterface
    private interface Following extends AutoCloseable {

        @Override
        void close();
    }

    /**
     * Ends a pending entry's tasks before the entry is deleted: every task of the workspace scope whose entity is the
     * entry and that has not closed is withdrawn and closed like the tasks of an ended epic. Another entry's tasks and
     * those of the workspace itself are not touched.
     *
     * @param entryId the pending entry
     * @param at      the instant of the end
     * @return the number of tasks the end closed
     */
    @Override
    public int endEntry(EntryId entryId, Instant at) {
        Objects.requireNonNull(entryId, "entryId");
        return endTasks(task -> task.scope().type() == ScopeType.WORKSPACE && entryId.value().equals(task.entity()),
                at);
    }

    /**
     * Closes a vote task that no worker holds at the deadline of its vote wait ({@code lost}, {@code
     * deadline_expired}), as one whose role waits for the usage limit of its harness (Model Work § Usage-Limit Hold).
     * The vote a worker holds is ended with its worker instead: {@link #report} with {@link
     * AttemptEnd#DEADLINE_EXPIRED}. The caller names the task and decides that its deadline passed.
     *
     * @param queueTaskId the vote task
     * @param at          the instant its deadline passed
     * @return the closed task; empty when the queue holds no such task, a worker holds it, or it is closed already
     */
    public Optional<QueueTaskRecord> expire(String queueTaskId, Instant at) {
        Objects.requireNonNull(queueTaskId, ARG_QUEUE_TASK_ID);
        Objects.requireNonNull(at, "at");
        var expired = new AtomicReference<QueueTaskRecord>();
        queue.updateAll(records -> {
            expired.set(null);
            var target = records.stream().filter(task -> task.queueTaskId().equals(queueTaskId)
                    && task.status() == Status.QUEUED && task.lease() == null).findFirst();
            if (target.isEmpty()) {
                return records;
            }
            var closed = settle(target.get(), Outcome.LOST, LostReason.DEADLINE_EXPIRED, at);
            expired.set(closed);
            return replace(records, closed);
        });
        return Optional.ofNullable(expired.get());
    }

    private int endScope(ScopeType type, String scopeId, Instant at) {
        Objects.requireNonNull(scopeId, "scopeId");
        return endTasks(task -> task.scope().type() == type && scopeId.equals(task.scope().id()), at);
    }

    private int endTasks(Predicate<QueueTaskRecord> ended, Instant at) {
        Objects.requireNonNull(at, "at");
        var closed = new AtomicReference<>(0);
        var scopeTaskIds = new ArrayList<String>();
        queue.updateAllAfter(records -> endRecords(records, ended, at, closed, scopeTaskIds),
                transaction -> deleteDeliveredAnswers(transaction, scopeTaskIds));
        return closed.get();
    }

    private static List<QueueTaskRecord> endRecords(List<QueueTaskRecord> records,
            Predicate<QueueTaskRecord> ended, Instant at, AtomicReference<Integer> closed,
            List<String> scopeTaskIds) {
        var count = 0;
        var updated = new ArrayList<QueueTaskRecord>(records.size());
        for (var task : records) {
            var inScope = ended.test(task);
            if (inScope) {
                scopeTaskIds.add(task.queueTaskId());
            }
            if (inScope && task.status() != Status.CLOSED) {
                updated.add(withdrawn(task, at));
                count++;
            } else {
                updated.add(task);
            }
        }
        closed.set(count);
        return updated;
    }

    private void deleteDeliveredAnswers(LockTransaction transaction, List<String> taskIds) {
        for (var taskId : taskIds) {
            queue.deleteDeliveredAnswer(transaction, taskId);
        }
    }

    /** The task as the end leaves it: no lease or continuation, closed `lost`/`withdrawn` at or after its offer. */
    private static QueueTaskRecord withdrawn(QueueTaskRecord task, Instant at) {
        var closedAt = at.isBefore(task.createdAt()) ? task.createdAt() : at;
        var lastOffer = task.currentAttempt().map(QueueTaskRecord.Attempt::offeredAt).orElse(at);
        var endedAt = at.isBefore(lastOffer) ? lastOffer : at;
        var closedTask = task.withLease(null).withContinuation(null).withStatus(Status.CLOSED)
                .withOutcome(QueueTaskRecord.Outcome.LOST)
                .withReason(QueueTaskRecord.LostReason.WITHDRAWN).withClosedAt(closedAt);
        return task.lease() == null
                ? closedTask
                : closedTask.withAttempts(ended(task.attempts(), AttemptEnd.WITHDRAWN, endedAt));
    }

    /**
     * Fences a generation: the fence is persisted, its lease is released and its task is queued again with
     * {@code end: restart}, which spends no re-offer.
     *
     * @param generationId the generation
     * @param at           the instant of the fence
     * @return the tasks the fence freed, in id order
     */
    public List<String> fence(String generationId, Instant at) {
        Objects.requireNonNull(generationId, "generationId");
        Objects.requireNonNull(at, "at");
        var freed = new AtomicReference<List<String>>(List.of());
        queue.updateAll(records -> {
            var ids = new ArrayList<String>();
            var after = new ArrayList<QueueTaskRecord>(records.size());
            for (var task : records) {
                if (task.lease() != null && task.lease().generationId().equals(generationId)) {
                    // a fenced hold keeps its continuation, so the answer reaches the successor once the record closes
                    after.add(task.withAttempts(ended(task.attempts(), AttemptEnd.RESTART, at))
                            .withLease(null)
                            .withStatus(Status.QUEUED));
                    ids.add(task.queueTaskId());
                } else {
                    after.add(task);
                }
            }
            freed.set(List.copyOf(ids));
            return after;
        }, transaction -> fences.fence(transaction, generationId, at));
        skills.forget(generationId);
        return freed.get();
    }

    /**
     * Records the delivery of the skills a task requires to its generation.
     *
     * @param generationId the generation
     * @param required     the skills the task requires
     * @return the skills to deliver in-band: those the generation has not received, or whose digest changed
     */
    public List<RoleSkill> deliverSkills(String generationId, List<RoleSkill> required) {
        return skills.deliver(generationId, required);
    }

    /**
     * @param generationId the generation
     * @return the skills the generation has received, by URI and digest
     */
    public Map<String, String> deliveredSkills(String generationId) {
        return skills.recordOf(generationId);
    }

    private CallResult onLeasedTask(TaskCall call, Function<QueueTaskRecord, CallResult> action) {
        return onLeasedTask(call, action, transaction -> {
        });
    }

    @SuppressWarnings("java:S3776") // the refusal sequence is the specification's check order, read top to bottom
    private CallResult onLeasedTask(TaskCall call, Function<QueueTaskRecord, CallResult> action,
            Consumer<LockTransaction> afterWrites) {
        Objects.requireNonNull(call, "call");
        var result = new AtomicReference<CallResult>();
        queue.updateAllAfter(records -> {
            if (jobState.hasEnded(call.generationId())) {
                result.set(new CallResult.Refused(TaskRefusal.JOB_ENDED, taskOf(records, call).orElse(null)));
                return records;
            }
            if (fenced().contains(call.generationId())) {
                result.set(new CallResult.Refused(TaskRefusal.GENERATION_FENCED, taskOf(records, call).orElse(null)));
                return records;
            }
            var target = records.stream().filter(task -> task.queueTaskId().equals(call.queueTaskId())).findFirst();
            if (target.isEmpty()) {
                result.set(new CallResult.Refused(TaskRefusal.JOB_SCOPE_MISMATCH, null));
                return records;
            }
            var task = target.get();
            if (isHeld(task)) {
                result.set(new CallResult.Refused(TaskRefusal.INTEGRITY_HELD, task));
                return records;
            }
            if (task.isClosed()) {
                var holder = task.currentAttempt().map(Attempt::generationId).orElse(null);
                result.set(new CallResult.Refused(call.generationId().equals(holder)
                        ? TaskRefusal.STALE_ENTITY : TaskRefusal.JOB_SCOPE_MISMATCH, task));
                return records;
            }
            if (task.lease() == null || !task.lease().generationId().equals(call.generationId())) {
                result.set(new CallResult.Refused(TaskRefusal.JOB_SCOPE_MISMATCH, task));
                return records;
            }
            var decided = action.apply(task);
            result.set(decided);
            return decided instanceof CallResult.Accepted(QueueTaskRecord acceptedTask)
                    ? replace(records, acceptedTask) : records;
        }, afterWrites);
        return result.get();
    }

    private static Optional<QueueTaskRecord> taskOf(List<QueueTaskRecord> records, TaskCall call) {
        return records.stream().filter(task -> task.queueTaskId().equals(call.queueTaskId())).findFirst();
    }

    private static void requireBudget(int budget) {
        if (budget < 0) {
            throw new IllegalArgumentException("A re-offer budget is not negative: " + budget);
        }
    }

    private static List<Attempt> acknowledged(List<Attempt> attempts, Instant at) {
        if (attempts.isEmpty()) {
            return attempts;
        }
        var updated = new ArrayList<>(attempts);
        var last = updated.getLast();
        updated.set(updated.size() - 1, Attempt.builder()
                .attempt(last.attempt())
                .generationId(last.generationId())
                .jobId(last.jobId())
                .configurationDigest(last.configurationDigest())
                .offeredAt(last.offeredAt())
                .acknowledgedAt(at)
                .endedAt(last.endedAt())
                .end(last.end())
                .counts(last.counts())
                .build());
        return updated;
    }

    private static List<Attempt> ended(List<Attempt> attempts, AttemptEnd end, Instant at) {
        if (attempts.isEmpty()) {
            return attempts;
        }
        var updated = new ArrayList<>(attempts);
        var last = updated.getLast();
        updated.set(updated.size() - 1, Attempt.builder()
                .attempt(last.attempt())
                .generationId(last.generationId())
                .jobId(last.jobId())
                .configurationDigest(last.configurationDigest())
                .offeredAt(last.offeredAt())
                .acknowledgedAt(last.acknowledgedAt())
                .endedAt(at)
                .end(end)
                .counts(end.counts())
                .build());
        return updated;
    }

    private static QueueTaskRecord endAttempt(QueueTaskRecord task, AttemptEnd end, int budget, Instant at) {
        var endedTask = task.withAttempts(ended(task.attempts(), end, at)).withLease(null);
        if (end.counts() && endedTask.spentReOffers() > budget) {
            return settle(endedTask, Outcome.LOST, LostReason.ATTEMPTS_SPENT, at);
        }
        return requeue(endedTask);
    }

    private static QueueTaskRecord requeue(QueueTaskRecord task) {
        return task.withStatus(Status.QUEUED);
    }

    private static QueueTaskRecord close(QueueTaskRecord task, Outcome outcome, LostReason reason, AttemptEnd end,
            Instant at) {
        return settle(task.withAttempts(ended(task.attempts(), end, at)), outcome, reason, at);
    }

    private static QueueTaskRecord settle(QueueTaskRecord task, Outcome outcome, LostReason reason, Instant at) {
        return task.withLease(null)
                .withStatus(Status.CLOSED)
                .withOutcome(outcome)
                .withReason(reason)
                .withClosedAt(at);
    }

    private static List<QueueTaskRecord> replace(List<QueueTaskRecord> records, QueueTaskRecord replacement) {
        var after = new ArrayList<QueueTaskRecord>(records.size());
        for (var task : records) {
            after.add(task.queueTaskId().equals(replacement.queueTaskId()) ? replacement : task);
        }
        return after;
    }

    private void appendMissingSignalEntry(QueueTaskRecord task, OffTrackSignal signal, Instant at) {
        if (journal == null) {
            return;
        }
        var target = journal.journalFor(task.scope());
        if (target.isEmpty()) {
            return;
        }
        var activityJournal = target.get();
        var attempt = task.currentAttempt().map(Attempt::attempt).orElse(1);
        var present = activityJournal.entries(task.queueTaskId()).stream().anyMatch(entry ->
                entry.kind() == ActivityEntry.Kind.SIGNAL
                        && entry.attempt() == attempt
                        && entry.signal() != null
                        && entry.signal().signal() == signal.signal()
                        && entry.signal().action() == signal.action());
        if (present) {
            return;
        }
        activityJournal.appendNext(task.queueTaskId(), seq -> ActivityEntry.builder()
                .seq(seq)
                .attempt(attempt)
                .source(ActivityEntry.Source.SERVER)
                .kind(ActivityEntry.Kind.SIGNAL)
                .signal(new ActivityEntry.Signal(signal.signal(), signal.action()))
                .at(at)
                .build());
    }

}
