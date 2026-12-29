/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ChatTurn.ProposalOutcome;
import de.planmarshall.core.store.ChatTurn.ProposalOutcome.Finding;
import de.planmarshall.core.store.IntentAcceptance;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.QueuedRevision;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.engine.ReplanApply;
import de.planmarshall.workflow.engine.ReplanPorts;
import de.planmarshall.workflow.engine.RevisionGuards;
import de.planmarshall.workflow.engine.RevisionWindow;
import de.planmarshall.workflow.epic.PlanFollow;

/**
 * The apply path of a revision a chat proposed for a plan, the plan's part of {@code chat.apply} (PM-WF-24,
 * PM-WF-17; State Catalogue § Apply paths, {@code chat.apply}; Phase Workflows § Revision from a Chat).
 * <p>
 * Both functions stage every write of the plan in the caller's open transaction of the plan scope. Two effects lie
 * outside it, in stores of their own, and {@link #boundary} hands both to the commit, so a commit that fails makes
 * neither: the epic's record of an applied revision, appended in the epic's store, and the withdrawal of a task that
 * waits for an answer, held or suspended, written in the task queue. A stop between the commit and the withdrawal is
 * made good by the recovery, which reads the revision from the plan's own record ({@link #lastRevision}) and withdraws
 * what the queue still holds from before it ({@code TaskProtocol.withdrawRevised}); a second recovery finds nothing.
 * <ul>
 * <li>{@link #accept} takes the operator's accept: a plan outside the {@linkplain RevisionWindow window of a revision}
 * refuses it {@code lapsed}, and while a revision of the plan is queued it is refused {@code conflict}; otherwise the
 * revision passes every check its apply would run
 * ({@link ReplanApply#precheck}: the guards of a re-planning action, the acceptance of a revised intent, the
 * re-derivation of the declared files), and a revision that passes is queued in the status member
 * {@code queued_revision}. A refused one writes nothing and names the failed check.</li>
 * <li>{@link #boundary} is what the plan's next task boundary does with a queued revision: it checks the revision
 * again against the plan as it is then and applies it as {@code replan.apply} applies one
 * ({@link ReplanApply#apply}), with the operator as the decider. In the same transaction a decision whose asking
 * task the revision removed is closed {@code withdrawn}, because the question log belongs to the plan's scope. After
 * the commit the task that waits for the decision the plan waits on, held or suspended, is withdrawn, whether the
 * revision keeps or removes it, and the epic of the plan is told through {@link PlanFollow#onRevision}, which appends nothing
 * for a plan no live epic started. A revision refused at its
 * boundary, and one of a plan that left the window of a revision, leaves the queue and changes nothing else.</li>
 * </ul>
 * The subject of the chat is the plan itself or a decision of the plan; a decision's chat never applies a revision
 * on its own, its accept takes this same path and its queued revision names the decision ({@link #subject}). The
 * guard order of the two calls is recorded in ADR {@code workflow-chat/005}.
 *
 * @since 0.1
 */
@UtilityClass
public class PlanChatApply {

    /** The reason of an accept that is refused while another revision of the plan is queued. */
    public static final String CONFLICT = ProposalWindow.CONFLICT;

    /** The check of an accept whose proposal was made against an older plan. */
    public static final String PLAN_CHANGED = "plan_changed";

    /** The check of an accept that meets a queued revision. */
    public static final String REVISION_QUEUED = "revision_queued";

    private static final String SUBJECT = "subject";

    /** The reason a decision is closed {@code withdrawn} for: the revision removed the task that asked it. */
    public static final String REMOVED_BY_REVISION = "removed_by_revision";

    /** The reason of an accept that is refused because the plan left the window of a revision. */
    public static final String LAPSED = "lapsed";

    /** The check of an accept outside the window. */
    public static final String REVISION_WINDOW = "revision_window";

    /**
     * The subject a queued revision names for a chat on a plan.
     *
     * @param subject the subject of the chat: the plan, or a decision asked in the plan
     * @return the plan's own chat by the plan id, or the decision by its id
     * @throws NullPointerException     if the subject is {@code null}
     * @throws IllegalArgumentException if the subject is neither a plan nor a decision of a plan
     */
    public static QueuedRevision.Subject subject(ChatSubject subject) {
        Objects.requireNonNull(subject, SUBJECT);
        if (subject instanceof ChatSubject.Plan(var planId)) {
            return new QueuedRevision.Subject(QueuedRevision.SubjectKind.PLAN, planId);
        }
        if (subject instanceof ChatSubject.Decision decision && decision.subject() instanceof ChatSubject.Plan) {
            return new QueuedRevision.Subject(QueuedRevision.SubjectKind.DECISION, decision.decisionId());
        }
        throw new IllegalArgumentException(
                "a revision of a plan is proposed in the plan's chat or in the chat of a decision of the plan: "
                        + subject.kind().wireName());
    }

    /**
     * The plan a chat's revision changes.
     *
     * @param subject the subject of the chat
     * @return the plan id
     * @throws NullPointerException     if the subject is {@code null}
     * @throws IllegalArgumentException if the subject is neither a plan nor a decision of a plan
     */
    public static String planId(ChatSubject subject) {
        Objects.requireNonNull(subject, SUBJECT);
        if (subject instanceof ChatSubject.Plan(var planId)) {
            return planId;
        }
        if (subject instanceof ChatSubject.Decision decision
                && decision.subject() instanceof ChatSubject.Plan(var planId)) {
            return planId;
        }
        throw new IllegalArgumentException("the chat's subject is no plan and no decision of a plan: "
                + subject.kind().wireName());
    }

    /**
     * What the operator's accept of a proposed revision carries.
     *
     * @param chatId         the chat
     * @param turnId         the turn of the accepted proposal
     * @param subject        the subject of the chat
     * @param base           what the accepted proposal was made against
     * @param guards         what the guards read, with the plan as it is; an operator's revision
     * @param taskId         the chat's task, which a revision of the intent record names
     * @param intentContext  the context of the intent record's acceptance; needed when the revision carries an intent
     * @param boundaryTaskId the plan task after which the revision applies: the one that runs, or for a plan that
     *                       waits on a decision with no task running the task before the wait; {@code null} only for
     *                       a paused plan, which applies the revision when it is started. A plan that is pausing
     *                       while the named task runs applies the revision after that task
     * @param inWindow       whether the caller still sees the plan within the window of a revision, as at the
     *                       boundary ({@link BoundaryInput#inWindow}): false once the provider shows the merge, which
     *                       the status tells only with the transition that lands the work
     */
    @Builder
    public record AcceptInput(String chatId, String turnId, ChatSubject subject, ProposalBase base,
    RevisionGuards.Input guards, String taskId, IntentAcceptance.@Nullable Context intentContext, @Nullable String boundaryTaskId,
    boolean inWindow) {

        /**
         * @throws NullPointerException     if a component other than the context and the boundary task is
         *                                  {@code null}
         * @throws IllegalArgumentException if the guards are not those of an operator's revision
         */
        public AcceptInput {
            Objects.requireNonNull(chatId, "chatId");
            Objects.requireNonNull(turnId, "turnId");
            Objects.requireNonNull(subject, SUBJECT);
            Objects.requireNonNull(base, "base");
            Objects.requireNonNull(guards, "guards");
            Objects.requireNonNull(taskId, "taskId");
            if (!guards.operatorRevision()) {
                throw new IllegalArgumentException("the revision of a chat is the operator's revision");
            }
        }
    }

    /** What an accept gave. */
    public sealed interface Accepted permits Queued, Refused {
    }

    /**
     * The revision passed its checks and waits for the plan's next task boundary.
     *
     * @param queued the status member as written
     */
    public record Queued(QueuedRevision queued) implements Accepted {

        /**
         * @throws NullPointerException if the member is {@code null}
         */
        public Queued {
            Objects.requireNonNull(queued, "queued");
        }
    }

    /**
     * A check failed; nothing of the plan changed, except that a revision refused at its boundary left the queue.
     *
     * @param code    the refusal code: {@code lapsed}, {@code conflict} or the code of the failed guard
     * @param check   the failed check
     * @param detail  the finding shown to the operator
     * @param finding the finding the proposal keeps, whose cause gives the state it takes: {@code lapsed},
     *                {@code conflict} or {@code refused}
     */
    @Builder
    public record Refused(String code, String check, String detail, Finding finding) implements Accepted, AtBoundary {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Refused {
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(check, "check");
            Objects.requireNonNull(detail, "detail");
            Objects.requireNonNull(finding, "finding");
        }

        private static Refused of(ReplanApply.Refused refused) {
            return new Refused(refused.code(), refused.check(), refused.detail(),
                    ChatReadBack.checkFailed(refused.detail()));
        }

        /** @return the state the finding gives the proposal of an accept */
        ProposalOutcome.State state() {
            return switch (finding.key()) {
                case CHECK_FAILED -> ProposalOutcome.State.REFUSED;
                case LAPSED -> ProposalOutcome.State.LAPSED;
                case CHANGED_SINCE, ALREADY_QUEUED -> ProposalOutcome.State.CONFLICT;
            };
        }
    }

    /**
     * Takes the operator's accept of a revision and queues it for the plan's next task boundary.
     *
     * @param scope       the plan's scope
     * @param transaction the open transaction of that scope
     * @param input       what the accept carries
     * @param ports       the ports of re-planning
     * @return the queued revision, or the refusal
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the plan is not paused and the accept names no boundary task, or the
     *                                  subject is neither the plan nor a decision of it
     */
    public static Accepted accept(JournalScope scope, ScopeTransaction transaction, AcceptInput input,
            ReplanPorts ports) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(ports, "ports");
        var subject = subject(input.subject());
        var status = status(scope, transaction);
        if (!input.inWindow() || !RevisionWindow.contains(status)) {
            return new Refused(LAPSED, REVISION_WINDOW,
                    "the plan left the time for a revision (%s, %s)".formatted(status.phase(), status.state()),
                    ChatReadBack.LAPSED);
        }
        if (status.queued().isPresent()) {
            return new Refused(CONFLICT, REVISION_QUEUED, ProposalWindow.ALREADY_QUEUED, ProposalWindow.FINDING_QUEUED);
        }
        var now = ProposalBase.of(status, input.guards().outline());
        if (!now.equals(input.base())) {
            // The version alone names the plan now: a revision of the outline without a composition keeps the number.
            var version = status.instanceVersionInForce().map(String::valueOf).orElse("none");
            return new Refused(CONFLICT, PLAN_CHANGED,
                    "the plan changed since the proposal was made; its version is %s".formatted(version),
                    new Finding(Finding.Key.CHANGED_SINCE, version));
        }
        var paused = paused(status, input.boundaryTaskId());
        if (!paused && input.boundaryTaskId() == null) {
            throw new IllegalArgumentException("a plan that is not paused names the task its boundary follows");
        }
        var prechecked = ReplanApply.precheck(scope, status, ReplanApply.Revising.builder().guards(input.guards())
                .taskId(input.taskId()).intentContext(input.intentContext()).build(), ports);
        if (prechecked instanceof ReplanApply.Refused refused) {
            return Refused.of(refused);
        }
        var queued = QueuedRevision.builder().chatId(input.chatId()).turnId(input.turnId()).subject(subject)
                .applies(paused ? QueuedRevision.Applies.onStart()
                        : QueuedRevision.Applies.afterTask(Objects.requireNonNull(input.boundaryTaskId())))
                .build();
        new WorkflowStatusStore(scope).update(transaction, current -> current.withQueuedRevision(queued));
        return new Queued(queued);
    }

    /**
     * The decision a plan waits on at the boundary.
     *
     * @param decisionId     the decision
     * @param askingTaskId   the plan task that asked it; {@code null} where a state asked
     * @param waitsForAnswer whether that task waits for the answer in an envelope of its own, held
     *                       ({@code awaiting_answer}) or suspended with its stored session ({@code suspended}),
     *                       instead of having ended with its question
     */
    public record AskedDecision(String decisionId, @Nullable String askingTaskId, boolean waitsForAnswer) {

        /**
         * @throws NullPointerException     if the decision is {@code null}
         * @throws IllegalArgumentException if a task is said to wait that is not named
         */
        public AskedDecision {
            Objects.requireNonNull(decisionId, "decisionId");
            if (waitsForAnswer && askingTaskId == null) {
                throw new IllegalArgumentException("a task that waits for the answer is named");
            }
        }
    }

    /**
     * What the boundary reads.
     *
     * @param apply    the apply of the revision as the boundary state hands it in: the guards with the plan as it is
     *                 now, the chat's origin, and the queued revision the status carries
     * @param inWindow whether the caller still sees the plan within the window of a revision, the provider's
     *                 observation of a merge included; a plan that left it, by the caller or by its own status
     *                 ({@link RevisionWindow#contains}), lets the revision lapse
     * @param reason   the reason of the revision the epic is told, the rationale the operator accepted
     * @param waiting  the decision the plan waits on with no task running; {@code null} at a boundary after a task
     */
    @Builder
    public record BoundaryInput(ReplanApply.ApplyInput apply, boolean inWindow, String reason,
    @Nullable AskedDecision waiting) {

        /**
         * @throws NullPointerException     if the apply or the reason is {@code null}
         * @throws IllegalArgumentException if the apply is not that of a chat's queued revision
         */
        public BoundaryInput {
            Objects.requireNonNull(apply, "apply");
            Objects.requireNonNull(reason, "reason");
            if (apply.chat() == null || apply.queued() == null) {
                throw new IllegalArgumentException("the boundary applies the queued revision of a chat");
            }
        }
    }

    /** What the boundary made of the queued revision. */
    public sealed interface AtBoundary permits Applied, Refused, Lapsed {
    }

    /**
     * The revision was applied.
     *
     * @param revised           what the apply gave: the operator's record, the outcome and the exit
     * @param withdrawnDecision the decision closed {@code withdrawn}, because the revision removed the task that
     *                          asked it; {@code null} where the decision stays open or none was waited on
     */
    public record Applied(ReplanApply.Revised revised, @Nullable String withdrawnDecision) implements AtBoundary {

        /**
         * @throws NullPointerException if the apply's result is {@code null}
         */
        public Applied {
            Objects.requireNonNull(revised, "revised");
        }
    }

    /**
     * The plan left the window of a revision before the boundary; the revision left the queue and changed nothing.
     *
     * @param queued the revision that lapsed
     */
    public record Lapsed(QueuedRevision queued) implements AtBoundary {

        /**
         * @throws NullPointerException if the revision is {@code null}
         */
        public Lapsed {
            Objects.requireNonNull(queued, "queued");
        }
    }

    /**
     * The ports the boundary needs beside those of re-planning.
     *
     * @param follow    the epic's view of the plan
     * @param decisions the decision the plan waits on
     */
    public record BoundaryPorts(PlanFollow follow, DecisionWaitPort decisions) {

        /**
         * @throws NullPointerException if a port is {@code null}
         */
        public BoundaryPorts {
            Objects.requireNonNull(follow, "follow");
            Objects.requireNonNull(decisions, "decisions");
        }
    }

    /**
     * What a revision does to the decision a plan waits on. The close of the decision is a write of the plan's scope
     * and takes the apply's transaction; the withdrawal of the task that waits for the answer is a write of the task
     * queue, another store, and is called after the commit of that transaction.
     */
    public interface DecisionWaitPort {

        /**
         * Withdraws the task that waits for the answer in an envelope made before the revision, whether it holds
         * that envelope ({@code awaiting_answer}) or was suspended with its session ({@code suspended}): it ends
         * {@code asked}, its question is kept and a running attempt ends uncounted
         * ({@code TaskProtocol.withdrawForRevision}, with the fallback reason {@code plan_revised}). A suspended
         * task is never resumed behind a revision: its session belongs to the old envelope. Called after the commit
         * of the apply's transaction, never inside it, and not at all where the commit fails; it is the first action
         * the boundary registers for that time, before the report of the revision and the epic's notice, so a
         * failure of one of those does not skip it. The plan's commit stands whatever the call does: an I/O failure
         * of it is logged by the commit, any other failure reaches the caller of the commit although the revision is
         * applied, and in both cases the withdrawal is still owed while the daemon goes on. The adapter therefore
         * runs the recovery ({@code TaskProtocol.withdrawRevised} with {@link PlanChatApply#lastRevision}) not at the
         * start of the daemon alone but also before it delivers the answer to a question of a revised plan, and it
         * reads what the act answers: the tasks it withdrew and those it left because their delivered-answer record
         * cannot be read. An adapter answers a queue it cannot read by logging it, not by throwing. The adapter
         * serializes the commit and this call, per plan, against the recovery and against the delivery of an answer
         * and its acknowledgement for a task of the plan: an acknowledgement between the commit and the withdrawal
         * would return the task to its work, where neither this call nor the recovery withdraws it.
         * The adapter finds the queue task through the record of the question, which names the task that asked: a
         * suspended task holds no lease and may stand in no {@code active_tasks} entry of the status.
         * Where the revision keeps the task, its decision stays open, and the port's owner offers the question's
         * continuation again, in a new task, once the decision closes.
         *
         * @param taskId the plan task that waits for the answer
         */
        void withdrawWaitingTask(String taskId);

        /**
         * Closes the decision {@code withdrawn}.
         *
         * @param transaction the apply's transaction
         * @param decisionId  the decision
         * @param reason      the reason, {@value PlanChatApply#REMOVED_BY_REVISION}
         * @param removedTask the removed task that asked the decision
         */
        void closeWithdrawn(ScopeTransaction transaction, String decisionId, String reason, String removedTask);
    }

    /**
     * Applies the queued revision at the plan's boundary. The boundary is the end of the task that ran, the start of
     * a paused plan, or, for a plan that is not paused and waits on a decision with no task running, that wait.
     *
     * @param scope       the plan's scope
     * @param transaction the open transaction of that scope
     * @param input       what the boundary reads
     * @param ports       the ports of re-planning
     * @param boundary    the epic's view and the decision port
     * @return the applied revision, the refusal with the failed check, or the lapse
     * @throws NullPointerException if an argument is {@code null}
     */
    public static AtBoundary boundary(JournalScope scope, ScopeTransaction transaction, BoundaryInput input,
            ReplanPorts ports, BoundaryPorts boundary) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(ports, "ports");
        Objects.requireNonNull(boundary, "boundary");
        var apply = input.apply();
        var queued = Objects.requireNonNull(apply.queued());
        var chat = Objects.requireNonNull(apply.chat());
        var status = status(scope, transaction);
        var store = new WorkflowStatusStore(scope);
        if (!status.queued().filter(queued::equals).isPresent()) {
            var detail = "the plan queues no revision of the chat %s and the turn %s".formatted(queued.chatId(),
                    queued.turnId());
            return new Refused(CONFLICT, ReplanApply.REVISION_NOT_QUEUED, detail, ChatReadBack.checkFailed(detail));
        }
        if (!input.inWindow() || !RevisionWindow.contains(status)) {
            store.update(transaction, current -> current.withQueuedRevision(null));
            return new Lapsed(queued);
        }
        var revisionApplied = withdrawalBehindCommit(transaction, input.waiting(), boundary.decisions());
        var applied = ReplanApply.apply(scope, transaction, apply, ports);
        if (applied instanceof ReplanApply.Refused refused) {
            store.update(transaction, current -> current.withQueuedRevision(null));
            return Refused.of(refused);
        }
        var revised = (ReplanApply.Revised) applied;
        revisionApplied.set(true);
        transaction.afterCommit(() -> boundary.follow().onRevision(apply.planId(), input.reason(),
                chat.channel().wireName(), chat.deviceId(), apply.guards().at()));
        return new Applied(revised, closeRemoved(transaction, input.waiting(), revised.removedTaskIds(),
                boundary.decisions()).orElse(null));
    }

    /**
     * Registers the withdrawal of the task that waits for the answer as the first action behind the commit, before
     * the apply registers its report and the boundary the epic's notice: an action that fails with another failure
     * than an I/O failure ends the actions behind it, and the withdrawal is not to be one of those. The action
     * withdraws only once the answer says that the revision was applied; a refused revision withdraws nothing. The
     * task is withdrawn whether the revision keeps it or removes it. A task whose generation was fenced or swept
     * before the revision is queued again with its question and is not withdrawn: it can still wait for its next offer
     * in an envelope the revision made stale.
     *
     * @return the switch the boundary sets once the revision is applied
     */
    private static AtomicBoolean withdrawalBehindCommit(ScopeTransaction transaction, @Nullable AskedDecision waiting,
            DecisionWaitPort decisions) {
        var revisionApplied = new AtomicBoolean();
        if (waiting != null && waiting.waitsForAnswer()) {
            var askingTaskId = Objects.requireNonNull(waiting.askingTaskId());
            transaction.afterCommit(() -> {
                if (revisionApplied.get()) {
                    decisions.withdrawWaitingTask(askingTaskId);
                }
            });
        }
        return revisionApplied;
    }

    /**
     * The instant of the plan's last applied revision from a chat, read from the plan's own record: the last
     * re-planning record the operator decided. The recovery hands it to the task queue, which withdraws every task
     * that still waits for an answer, held or suspended, in an envelope offered before it; a plan no chat revised
     * owes no withdrawal. The recovery runs at the start of the daemon and before the answer to a question of the
     * plan is delivered.
     *
     * @param status the status of the plan
     * @return the instant the revision was recorded; empty where no chat revised the plan
     * @throws NullPointerException if the status is {@code null}
     */
    public static Optional<Instant> lastRevision(WorkflowStatus status) {
        Objects.requireNonNull(status, "status");
        return status.replans().reversed().stream()
                .filter(replan -> replan.decidedBy() == ReplanRecord.DecidedBy.OPERATOR)
                .map(ReplanRecord::recordedAt).findFirst();
    }

    /**
     * Closes the decision an applied revision met where the revision removed the task that asked it; the close is
     * staged in the transaction. The withdrawal of a task that waits for the answer is registered before the apply
     * ({@link #withdrawalBehindCommit}).
     *
     * @return the closed decision; empty where it stays open or the plan waited on none
     */
    private static Optional<String> closeRemoved(ScopeTransaction transaction, @Nullable AskedDecision waiting,
            List<String> removedTaskIds, DecisionWaitPort decisions) {
        if (waiting == null || waiting.askingTaskId() == null) {
            return Optional.empty();
        }
        var askingTaskId = waiting.askingTaskId();
        if (!removedTaskIds.contains(askingTaskId)) {
            return Optional.empty();
        }
        decisions.closeWithdrawn(transaction, waiting.decisionId(), REMOVED_BY_REVISION, askingTaskId);
        return Optional.of(waiting.decisionId());
    }

    /**
     * Whether the revision applies on the plan's start: the plan rests at its pause point, or it is pausing and the
     * accept names no task whose end comes first. A plan that is pausing while a named task runs applies the
     * revision after that task, at the boundary the pause holds it at.
     */
    private static boolean paused(WorkflowStatus status, @Nullable String boundaryTaskId) {
        return status.pauseRecord()
                .filter(pause -> pause.reached().isPresent() || boundaryTaskId == null).isPresent();
    }

    private static WorkflowStatus status(JournalScope scope, ScopeTransaction transaction) {
        return new WorkflowStatusStore(scope).read(transaction).orElseThrow(
                () -> new IllegalStateException("the plan of the chat has no status"));
    }
}
