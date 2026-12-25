/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.AmendmentAppender;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionRecord.Decider;
import de.planmarshall.core.store.DecisionRecord.DecisionKind;
import de.planmarshall.core.store.DecisionRecord.Measurement;
import de.planmarshall.core.store.FollowUpRecord;
import de.planmarshall.core.store.FollowUpRecord.MovedDeliverable;
import de.planmarshall.core.store.IdentifierCounters;
import de.planmarshall.core.store.IntentAcceptance;
import de.planmarshall.core.store.IntentStore;
import de.planmarshall.core.store.IntentStoreFile;
import de.planmarshall.core.store.IntentSubmission;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.OutlineRenderer;
import de.planmarshall.core.store.OutlineStore;
import de.planmarshall.core.store.OutlineStoreFile;
import de.planmarshall.core.store.PlanTaskCodec;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskWriter;
import de.planmarshall.core.store.QueuedRevision;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.ReplanRecord.Action;
import de.planmarshall.core.store.ReplanRecord.DecidedBy;
import de.planmarshall.core.store.ReplanRecord.DeliverableChange;
import de.planmarshall.core.store.ReplanRecord.Prerequisite;
import de.planmarshall.core.store.ReplanRecord.Prerequisite.WaitOutcome;
import de.planmarshall.core.store.ReplanRecord.Reentry;
import de.planmarshall.core.store.ReplanTrigger;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.TaskGraphValidator;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.engine.DecisionLogPort.Corrected;
import de.planmarshall.workflow.engine.DecisionLogPort.Decided;
import de.planmarshall.workflow.engine.DecisionLogPort.Line;
import de.planmarshall.workflow.engine.PrerequisiteCycle.RunningPlan;
import de.planmarshall.workflow.engine.ReplanActions.Submit;
import de.planmarshall.workflow.engine.ReplanPorts.Gap;
import de.planmarshall.workflow.engine.RevisionGuards.Passed;
import de.planmarshall.workflow.engine.RevisionGuards.Rejected;

/**
 * Taking an action of a re-planning and applying its revision (PM-WF-17, PM-WF-7).
 * <ul>
 * <li>{@link #submit} is the transaction that accepts a closing link of the re-planning task: it runs the guards,
 * and a refused submit is a value that wrote nothing, so the task continues. An accepted one appends the re-planning
 * record the task decided and its {@code replan.review} record, and does what the action does at once: a
 * {@code hand_back} records its gap, a {@code wait_for_prerequisite} persists the start and the deadline of its wait
 * and begins the wait row, and an action without a revision appends its {@code replanned} corrections.</li>
 * <li>{@link #apply} is {@code replan.apply}: one transaction that runs the guards again against the plan as it is
 * and then writes the revised outline with {@code outline.md}, the re-derived declared footprint, a revised intent as
 * the next revision of the intent record, the removed and the new plan tasks, the follow-up records, the gap of every
 * moved deliverable, the amendment, the {@code replanned} corrections and the instance version of the event
 * {@code replan}. Everything that may refuse is asked before the first write, so a refused revision applies nothing.
 * The report {@code plan.revised} is written after the transaction committed. A revision the operator accepted in a
 * chat takes the same guards and the same apply, with the operator as who decided and no trigger.</li>
 * <li>{@link #endWait} ends a wait for a prerequisite: landed, closed, or expired by the deadline persisted when the
 * wait began, which a restart never moves.</li>
 * </ul>
 *
 * @since 0.1
 */
@UtilityClass
public class ReplanApply {

    /** The outcome of an apply that added plan tasks. */
    public static final String TASKS_ADDED = "tasks_added";

    /** The outcome of an apply that takes the loop-back to the outline. */
    public static final String OUTLINE_REENTRY = "outline_reentry";

    /** The outcome of an apply without a new plan task. */
    public static final String SETTLED = "settled";

    /** The check a revision fails when the outline loop-back budget is spent. */
    public static final String OUTLINE_LOOP_BACK_SPENT = "outline_loop_back_spent";

    /** The check a revision fails when the intent record refuses its revised intent. */
    public static final String REVISED_INTENT_REFUSED = "revised_intent_refused";

    /** The check a second apply of a chat's revision fails: the plan's status queues no such revision. */
    public static final String REVISION_NOT_QUEUED = "revision_not_queued";

    /** The code of a refusal that is no failed guard but a state the call does not fit. */
    public static final String CONFLICT = "conflict";

    /** The check a wait fails when the server cannot observe its prerequisite. */
    public static final String PREREQUISITE_UNOBSERVABLE = "prerequisite_unobservable";

    /** The decision point of a wait for a prerequisite. */
    public static final String PREREQUISITE_POINT = "replan.prerequisite";

    /** The name of the measured value of a prerequisite wait. */
    public static final String SECONDS_WAITED = "seconds_waited";

    /** The store path of the rendered outline. */
    public static final String OUTLINE_MD = "outline.md";

    /** The role that decides a re-planning. */
    public static final String ROLE = "replan";

    private static final String SCOPE_ARGUMENT = "scope";

    private static final String PORTS_ARGUMENT = "ports";

    private static final String GUARDS_ARGUMENT = "guards";

    /**
     * What the accepting transaction of a submit reads.
     *
     * @param planId        the submitting plan
     * @param phase         the phase value of the caller
     * @param queueTaskId   the re-planning task that submits
     * @param guards        what the guards read for an action with a revision; {@code null} for one without
     * @param submit        the action
     * @param knownDecisions the decision ids of the plan's decision log
     * @param runningPlans  the running plans of the project with their waits
     * @param openPullRequests the open pull requests of the repository, by number; {@code null} counts as none
     * @param epicPlan      whether the plan is a plan of an epic, which starts a follow-up the plan waits for
     * @param declarations  the declarations of the bound unit
     * @param committedWork whether Phase 5 committed work beyond the base
     * @param at            the instant of the transaction
     * @param intentContext the context of the intent record's acceptance; needed when the revision carries an intent
     * @param pullRequest   the number of the plan's recorded pull request, which a wait must not close a cycle
     *                      through; {@code null} while the plan has none
     */
    @Builder
    public record SubmitInput(String planId, String phase, String queueTaskId, RevisionGuards.@Nullable Input guards,
    Submit submit, Set<String> knownDecisions, List<RunningPlan> runningPlans,
    @Nullable Set<Integer> openPullRequests, boolean epicPlan, ReplanDeclarations declarations, boolean committedWork, Instant at,
    IntentAcceptance.@Nullable Context intentContext, @Nullable Integer pullRequest) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public SubmitInput {
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(phase, "phase");
            Objects.requireNonNull(queueTaskId, "queueTaskId");
            Objects.requireNonNull(submit, "submit");
            knownDecisions = Set.copyOf(knownDecisions);
            runningPlans = List.copyOf(runningPlans);
            openPullRequests = openPullRequests == null ? Set.of() : Set.copyOf(openPullRequests);
            Objects.requireNonNull(declarations, "declarations");
            Objects.requireNonNull(at, "at");
        }
    }

    /** What a submit gave. */
    public sealed interface Taken permits Accepted, Refused {
    }

    /**
     * The submit was accepted.
     *
     * @param replan      the re-planning record appended
     * @param next        the state the unit continues at
     * @param planOutcome the outcome the plan ends with on a hand-back; {@code null} otherwise
     */
    public record Accepted(ReplanRecord replan, String next, @Nullable String planOutcome) implements Taken {
    }

    /**
     * The submit was refused, nothing was written, and the task continues.
     *
     * @param code   {@code invalid_link_args} for a guard, {@code rejected} for a prerequisite cycle
     * @param check  the failed check, or the reason {@code prerequisite_cycle}
     * @param detail what was refused; for a cycle the plans of the cycle
     */
    public record Refused(String code, String check, String detail) implements Taken, Applied, Prechecked {

        static Refused of(Rejected rejected) {
            return new Refused(rejected.code(), rejected.check(), rejected.detail());
        }
    }

    /**
     * The accepting transaction of a closing link of the re-planning task.
     *
     * @param scope       the plan's scope
     * @param transaction the open transaction of the plan's scope
     * @param input       what it reads
     * @param ports       the ports of re-planning
     * @return the acceptance with the state the unit continues at, or the refusal
     * @throws IllegalStateException if the scope has no status or no pending trigger
     */
    public static Taken submit(JournalScope scope, ScopeTransaction transaction, SubmitInput input, ReplanPorts ports) {
        Objects.requireNonNull(scope, SCOPE_ARGUMENT);
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(ports, PORTS_ARGUMENT);
        var submit = input.submit();
        var status = ReplanUnit.status(scope, transaction);
        var trigger = status.pendingReplan().orElseThrow(
                () -> new IllegalStateException("the re-planning task submitted without a pending trigger"));
        var refusal = refusal(scope, status, input, trigger, ports);
        if (refusal.isPresent()) {
            return refusal.get();
        }
        var replanId = "RP-" + IdentifierCounters.allocate(IdentifierCounters.Kind.REPLAN_ID, transaction);
        var replan = ReplanRecord.builder().replanId(replanId).trigger(trigger).decidedBy(DecidedBy.TASK)
                .queueTaskId(input.queueTaskId()).action(submit.action())
                .reentry(submit instanceof ReplanActions.Reintegrate reintegrate ? reintegrate.reentry() : null)
                .rationale(submit.judgment().rationale()).recordedAt(input.at());
        var decider = Decider.builder().kind(DeciderKind.ROLE).role(ROLE).queueTaskId(input.queueTaskId()).build();
        var lines = new ArrayList<Line>();
        lines.add(Decided.builder().decisionPoint(ReplanUnit.REVIEW_POINT).stateId(ReplanUnit.REVIEW)
                .subject(ReplanTriggers.subject(trigger.kind(), trigger.evidenceKey()))
                .decisionKind(DecisionKind.SCOPE).decider(decider).measurements(List.of())
                .options(ReplanUnit.offered(trigger).stream().map(Action::wireName).toList())
                .confidence(submit.judgment().confidence()).choice(submit.action().wireName())
                .rationale(submit.judgment().rationale()).at(input.at()).build());
        String next;
        String planOutcome = null;
        switch (submit) {
            case ReplanActions.Wait wait -> {
                var deadline = input.at().plusSeconds(input.declarations().prerequisiteWaitSeconds());
                var followUps = prerequisiteFollowUps(scope, transaction, replanId, wait, input.at());
                replan.followUpIds(followUps);
                var kind = prerequisiteKind(wait);
                replan.prerequisite(Prerequisite.builder().kind(kind)
                        .ref(kind == Prerequisite.Kind.FOLLOW_UP
                                ? followUps.get(Integer.parseInt(wait.reference()) - 1) : wait.reference())
                        .waitStartedAt(input.at()).deadlineAt(deadline).build());
                ports.waitRows().begin(transaction, replanId, input.at());
                next = ReplanUnit.AWAIT_PREREQUISITE;
            }
            case ReplanActions.Rebase _ -> next = "replan.integrate-base";
            case ReplanActions.HandBack _ -> {
                ports.gaps().write(transaction, Gap.builder().cause(Gap.DECIDED).phase(input.phase())
                        .stateId(ReplanUnit.REVIEW).replanId(replanId).queueTaskId(input.queueTaskId())
                        .recordedAt(input.at()).build());
                planOutcome = input.committedWork() ? ReplanUnit.HANDED_BACK : ReplanUnit.RETURNED;
                next = "replan.hand-back";
            }
            case ReplanActions.Reintegrate _, ReplanActions.Split _, ReplanActions.Defer _ -> next = ReplanUnit.APPLY;
        }
        if (submit.revised().isEmpty()) {
            submit.judgment().corrects()
                    .forEach(decisionId -> lines.add(new Corrected(decisionId, replanId, decider, input.at())));
        }
        var appended = replan.build();
        ReplanUnit.append(scope, transaction, appended);
        ports.decisionLog().append(transaction, List.copyOf(lines));
        return new Accepted(appended, next, planOutcome);
    }

    private static Optional<Refused> refusal(JournalScope scope, WorkflowStatus status, SubmitInput input,
            ReplanTrigger trigger, ReplanPorts ports) {
        var submit = input.submit();
        if (submit.action() == Action.REBASE_AND_REVERIFY_ONLY && trigger.kind() == ReplanTrigger.Kind.INFEASIBLE) {
            return Optional.of(new Refused(RevisionGuards.INVALID_LINK_ARGS, RevisionGuards.ACTION_SHAPE,
                    "rebase_and_reverify_only is not offered for the trigger 'infeasible'"));
        }
        if (submit.revised().isPresent()) {
            var guards = Objects.requireNonNull(input.guards(), GUARDS_ARGUMENT);
            return precheck(scope, status, Revising.builder().guards(guards).taskId(input.queueTaskId())
                    .intentContext(input.intentContext()).build(), ports) instanceof Refused refused
                    ? Optional.of(refused) : Optional.empty();
        }
        var unknown = RevisionGuards.corrects(submit, input.knownDecisions());
        if (unknown.isPresent()) {
            return unknown.map(Refused::of);
        }
        if (submit instanceof ReplanActions.Wait wait) {
            var cycle = PrerequisiteCycle.find(new RunningPlan(input.planId(), input.pullRequest(), List.of()),
                    wait.prerequisite(), input.runningPlans());
            if (cycle.isPresent()) {
                return cycle
                        .map(found -> new Refused("rejected", PrerequisiteCycle.PREREQUISITE_CYCLE, found.detail()));
            }
            if (!observable(input, wait)) {
                return Optional.of(new Refused(RevisionGuards.INVALID_LINK_ARGS, PREREQUISITE_UNOBSERVABLE,
                        "the server cannot observe the prerequisite '%s'".formatted(wait.prerequisite())));
            }
            return Optional.empty();
        }
        return Optional.empty();
    }

    /**
     * What the checks of a revision read.
     *
     * @param guards        what the guards read, with the plan as it is
     * @param taskId        the task whose submission carries the revision, named by a revision of the intent record
     * @param intentContext the context of the intent record's acceptance; needed when the revision carries an intent
     */
    @Builder
    public record Revising(RevisionGuards.Input guards, String taskId,
    IntentAcceptance.@Nullable Context intentContext) {

        /**
         * @throws NullPointerException if the guards or the task id is {@code null}
         */
        public Revising {
            Objects.requireNonNull(guards, GUARDS_ARGUMENT);
            Objects.requireNonNull(taskId, "taskId");
        }
    }

    /** What the checks of a revision gave. */
    public sealed interface Prechecked permits Ready, Refused {
    }

    /**
     * Every check passed; the values are what the apply writes.
     *
     * @param passed         what the guards gave
     * @param intentRevision the next revision of the intent record; {@code null} for a revision that keeps the intent
     */
    public record Ready(Passed passed, IntentStore.@Nullable Revision intentRevision) implements Prechecked {

        /**
         * @throws NullPointerException if the guards' values are {@code null}
         */
        public Ready {
            Objects.requireNonNull(passed, "passed");
        }
    }

    /**
     * Everything that may refuse a revision, asked without a write: the guards, the answer a revision under the
     * trigger {@code infeasible} owes every task the trigger names, for a re-entry at the outline that no pending task
     * waits for an infeasible one nobody answered, the outline loop-back budget of a
     * re-entry at the outline, the acceptance of a revised intent by the intent record, and whether the declared
     * files can be re-derived from the revised outline. The submit of the re-planning task, the accept of a revision
     * in a chat and the apply all ask it, so a submit the apply would refuse is refused before its record is written
     * and charged.
     * <p>
     * A re-entry at the outline writes no outline here, so its declared files are not asked for: the outline phase
     * derives them again at its gate.
     *
     * @param scope    the plan's scope
     * @param status   the plan's status as the caller's transaction reads it
     * @param revising what the checks read
     * @param ports    the ports of re-planning
     * @return the values to apply, or the refusal naming the first failed check
     * @throws NullPointerException if the revision carries an intent and no context of its acceptance is named
     */
    public static Prechecked precheck(JournalScope scope, WorkflowStatus status, Revising revising,
            ReplanPorts ports) {
        Objects.requireNonNull(scope, SCOPE_ARGUMENT);
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(revising, "revising");
        Objects.requireNonNull(ports, PORTS_ARGUMENT);
        var guards = revising.guards();
        var submit = guards.submit();
        var checked = RevisionGuards.check(guards);
        if (!(checked instanceof Passed passed)) {
            return Refused.of((Rejected) checked);
        }
        var unanswerable = replacedOutsideTheTrigger(guards, status);
        if (unanswerable.isPresent()) {
            return unanswerable.get();
        }
        var named = namedInfeasible(guards, status);
        var unanswered = RevisionGuards.unanswered(guards, passed, named)
                .or(() -> RevisionGuards.waitsForUnanswered(guards, passed, released(guards, status, named)));
        if (unanswered.isPresent()) {
            return Refused.of(unanswered.get());
        }
        var spent = outlineReentrySpent(submit, status);
        if (spent.isPresent()) {
            return spent.get();
        }
        IntentStore.Revision intentRevision = null;
        if (passed.intent() != null) {
            var before = new IntentStoreFile(scope).snapshot().orElse(null);
            intentRevision = new IntentStore.Revision(before == null ? 1 : before.current().revision() + 1,
                    guards.at(), revising.taskId(), passed.intent());
            var context = Objects.requireNonNull(revising.intentContext(),
                    "a revision with a revised intent names the context of its acceptance");
            if (IntentAcceptance.accept(before, IntentSubmission.REPLAN, intentRevision, context)
                    instanceof IntentAcceptance.Refused(var detail)) {
                return new Refused(RevisionGuards.INVALID_LINK_ARGS, REVISED_INTENT_REFUSED, detail);
            }
        }
        if (!outlineReentry(submit)) {
            var footprint = ports.declaredFootprint().check(passed.active());
            if (footprint.isPresent()) {
                return new Refused(RevisionGuards.INVALID_LINK_ARGS, footprint.get().code(),
                        footprint.get().detail());
            }
        }
        return new Ready(passed, intentRevision);
    }

    private static boolean outlineReentry(Submit submit) {
        return submit instanceof ReplanActions.Reintegrate reintegrate && reintegrate.reentry() == Reentry.OUTLINE;
    }

    /**
     * Records the follow-up plans a wait names, each of the kind {@code prerequisite}: the plan waits for one of
     * them, and none carries a deliverable of this plan.
     */
    private static List<String> prerequisiteFollowUps(JournalScope scope, ScopeTransaction transaction,
            String replanId, ReplanActions.Wait wait, Instant at) {
        var recorded = new ArrayList<FollowUpRecord>();
        for (var plan : wait.followUps()) {
            recorded.add(FollowUpRecord.builder()
                    .followUpId("FU-" + IdentifierCounters.allocate(IdentifierCounters.Kind.FOLLOW_UP_ID,
                            transaction))
                    .replanId(replanId).kind(FollowUpRecord.Kind.PREREQUISITE).title(plan.title())
                    .scope(plan.scope()).deliverables(List.of()).recordedAt(at).build());
        }
        if (!recorded.isEmpty()) {
            new WorkflowStatusStore(scope).update(transaction, status -> {
                var all = new ArrayList<>(status.followUps());
                all.addAll(recorded);
                return status.withFollowUps(all);
            });
        }
        return recorded.stream().map(FollowUpRecord::followUpId).toList();
    }

    /**
     * Whether the server can observe the prerequisite: a running plan of the project, an open pull request of the
     * repository or the recorded pull request of a running plan, or a follow-up of the submit for a plan of an epic,
     * which the epic starts.
     */
    private static boolean observable(SubmitInput input, ReplanActions.Wait wait) {
        return switch (wait.kind()) {
            case "plan" -> input.runningPlans().stream().anyMatch(plan -> plan.planId().equals(wait.reference()));
            case "pull_request" -> {
                var number = pullRequestNumber(wait.reference());
                yield number.isPresent() && (input.openPullRequests().contains(number.get())
                        || input.runningPlans().stream().anyMatch(plan -> number.get().equals(plan.pullRequest())));
            }
            default -> input.epicPlan();
        };
    }

    /**
     * A new task replaces an infeasible task only in the re-planning of the trigger that names the task: that
     * re-planning's record is what answers the task. A replacement in another re-planning, or in a chat's revision,
     * would leave the task unanswered and raise its trigger again. A chat's revision is refused also while that
     * trigger is pending: its record carries no trigger.
     */
    private static Optional<Refused> replacedOutsideTheTrigger(RevisionGuards.Input guards, WorkflowStatus status) {
        var submit = guards.submit();
        var named = namedInfeasible(guards, status);
        return submit.revised().stream().flatMap(revision -> revision.newTasks().stream())
                .filter(task -> task.replaces() != null && !named.contains(task.replaces())).findFirst()
                .map(task -> new Refused(RevisionGuards.INVALID_LINK_ARGS, RevisionGuards.REPLACED_TASK_INVALID,
                        "the new task '%s' replaces %s, which the pending trigger does not name as infeasible"
                                .formatted(task.key(), task.replaces())));
    }

    /** The infeasible tasks that leave their chain at the next re-entry at the outline. */
    private static Set<String> released(RevisionGuards.Input guards, WorkflowStatus status, Set<String> named) {
        var released = new HashSet<>(status.infeasibleAnswers().answered(guards.tasks()));
        released.addAll(status.infeasibleAnswers().reauthored());
        released.addAll(named);
        return released;
    }

    /**
     * The infeasible plan tasks the pending trigger names for a revision of the re-planning task; none for a chat's
     * revision, whose record carries no trigger, and under every other trigger.
     */
    private static Set<String> namedInfeasible(RevisionGuards.Input guards, WorkflowStatus status) {
        var pending = status.replanPending();
        return !guards.operatorRevision() && pending != null && pending.kind() == ReplanTrigger.Kind.INFEASIBLE
                ? Set.copyOf(List.of(pending.evidenceKey().split(","))) : Set.<String>of();
    }

    /**
     * The refusal of a re-entry at the outline whose loop-back budget is spent, asked at the submit and again at the
     * apply; empty for every other submit and while the budget lasts.
     */
    private static Optional<Refused> outlineReentrySpent(Submit submit, WorkflowStatus status) {
        if (outlineReentry(submit)
                && !(LoopBackBudget.outlineLoopBack(status) instanceof LoopBackBudget.Charge.Granted)) {
            return Optional.of(new Refused(RevisionGuards.INVALID_LINK_ARGS, OUTLINE_LOOP_BACK_SPENT,
                    "the outline loop-back budget is spent, so the plan takes no re-entry at the outline"));
        }
        return Optional.empty();
    }

    /**
     * Holds the revision an apply carries against the record the submit appended: the action, the re-entry and the
     * rationale are the accepted ones, and a record of the task is no revision of the operator. The record holds no
     * more of the submit, so a caller that hands in another revision with the same three is not told apart here.
     */
    private static void requireAcceptedSubmit(ReplanRecord open, RevisionGuards.Input guards) {
        var submit = guards.submit();
        var reentry = submit instanceof ReplanActions.Reintegrate reintegrate ? reintegrate.reentry() : null;
        if (open.action() != submit.action() || open.reentry() != reentry
                || !Objects.equals(open.rationale(), submit.judgment().rationale())
                || guards.operatorRevision()) {
            throw new IllegalStateException(
                    "the revision is not the submit the re-planning %s accepted".formatted(open.replanId()));
        }
    }

    /** The number of a pull request reference; empty for one beyond the range of a pull request number. */
    private static Optional<Integer> pullRequestNumber(String reference) {
        try {
            return Optional.of(Integer.valueOf(reference));
        } catch (NumberFormatException _) {
            return Optional.empty();
        }
    }

    private static Prerequisite.Kind prerequisiteKind(ReplanActions.Wait wait) {
        return switch (wait.kind()) {
            case "pull_request" -> Prerequisite.Kind.PULL_REQUEST;
            case "plan" -> Prerequisite.Kind.PLAN;
            default -> Prerequisite.Kind.FOLLOW_UP;
        };
    }

    /**
     * What {@code replan.apply} reads.
     *
     * @param projectId     the project of the plan
     * @param planId        the plan
     * @param phase         the phase value of the caller
     * @param guards        what the guards read, with the plan as it is now
     * @param replanId      the record the task's submit appended; {@code null} for a revision from a chat
     * @param chat          the chat whose proposal the operator accepted; {@code null} for a revision of the task
     * @param taskId        the task that submitted the revision, named by the revisions it writes
     * @param intentContext the context of the intent record's acceptance; needed when the revision carries an intent
     * @param splitRef      the ref a split preserved the branch head as; {@code null} otherwise
     * @param queued        for a revision from a chat: the queued revision the operator's accept wrote to the status,
     *                      which the apply takes out of the queue; {@code null} for a revision of the task
     */
    @Builder(toBuilder = true)
    public record ApplyInput(String projectId, String planId, String phase, RevisionGuards.Input guards,
    @Nullable String replanId, ReplanRecord.@Nullable Chat chat, String taskId,
    IntentAcceptance.@Nullable Context intentContext, @Nullable String splitRef, @Nullable QueuedRevision queued) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException unless exactly one of the record and the chat is named, and the queued
         *                                  revision exactly with the chat
         */
        public ApplyInput {
            Objects.requireNonNull(projectId, "projectId");
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(phase, "phase");
            Objects.requireNonNull(guards, GUARDS_ARGUMENT);
            Objects.requireNonNull(taskId, "taskId");
            if ((replanId == null) == (chat == null)) {
                throw new IllegalArgumentException(
                        "an apply names the record of the task's submit or the chat of the operator, one of them");
            }
            if ((chat == null) != (queued == null)) {
                throw new IllegalArgumentException(
                        "an apply of a chat's revision names the queued revision it takes, and no other apply does");
            }
        }
    }

    /** What an apply gave. */
    public sealed interface Applied permits Revised, Refused {
    }

    /**
     * The revision was applied.
     *
     * @param replan  the re-planning record with what was applied
     * @param outcome {@value ReplanApply#TASKS_ADDED}, {@value ReplanApply#OUTLINE_REENTRY} or
     *                {@value ReplanApply#SETTLED}
     * @param exit    the exit of the unit the outcome leads to
     * @param removedTaskIds the plan tasks the revision set {@code removed}
     */
    @Builder
    public record Revised(ReplanRecord replan, String outcome, ReplanUnit.Exit exit, List<String> removedTaskIds)
            implements Applied {

        /**
         * Copies the ids.
         *
         * @throws NullPointerException if a component is {@code null}
         */
        public Revised {
            Objects.requireNonNull(replan, "replan");
            Objects.requireNonNull(outcome, "outcome");
            Objects.requireNonNull(exit, "exit");
            removedTaskIds = List.copyOf(removedTaskIds);
        }
    }

    /**
     * {@code replan.apply}: validates the revision against the plan as it is and applies it in the caller's
     * transaction. A refusal wrote nothing.
     *
     * @param scope       the plan's scope
     * @param transaction the open transaction of the plan's scope
     * @param input       what it reads
     * @param ports       the ports of re-planning
     * @return the applied revision with the outcome of the state, or the refusal
     * @throws IllegalStateException if the scope has no status or the status holds no such record
     */
    public static Applied apply(JournalScope scope, ScopeTransaction transaction, ApplyInput input, ReplanPorts ports) {
        Objects.requireNonNull(scope, SCOPE_ARGUMENT);
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(ports, PORTS_ARGUMENT);
        var guards = input.guards();
        var submit = guards.submit();
        var status = ReplanUnit.status(scope, transaction);
        if (input.queued() != null && !status.queued().filter(input.queued()::equals).isPresent()) {
            return new Refused(CONFLICT, REVISION_NOT_QUEUED,
                    "the plan queues no revision of the chat %s and the turn %s: it is applied, refused or lapsed"
                            .formatted(input.queued().chatId(), input.queued().turnId()));
        }
        if (input.replanId() != null) {
            var open = status.replan(input.replanId()).orElseThrow(() -> new IllegalStateException(
                    "the plan holds no re-planning record " + input.replanId()));
            if (open.exit().isPresent() || open.instanceVersion() != null || !open.deliverables().isEmpty()) {
                throw new IllegalStateException(
                        "the revision of the re-planning %s is applied already".formatted(input.replanId()));
            }
            requireAcceptedSubmit(open, guards);
        }
        var prechecked = precheck(scope, status, Revising.builder().guards(guards).taskId(input.taskId())
                .intentContext(input.intentContext()).build(), ports);
        if (!(prechecked instanceof Ready(var passed, var intentRevision))) {
            return (Refused) prechecked;
        }
        var intentFile = new IntentStoreFile(scope);
        if (outlineReentry(submit)) {
            var granted = (LoopBackBudget.Charge.Granted) LoopBackBudget.outlineLoopBack(status);
            new WorkflowStatusStore(scope).update(transaction,
                    current -> current.toBuilder().outlineLoopBacks(granted.status().outlineLoopBacks())
                            .loopBackIteration(granted.status().loopBackIteration())
                            .queuedRevision(input.queued() == null ? current.queuedRevision() : null).build());
            acceptIntent(transaction, intentFile, intentRevision, input);
            var replan = recorded(scope, transaction, input, passed, List.of(), null);
            corrections(scope, transaction, input, replan, ports);
            return new Revised(replan, OUTLINE_REENTRY, ReplanUnit.Exit.REAUTHOR, List.of());
        }
        var footprint = ports.declaredFootprint().rederive(transaction, passed.active());
        if (footprint.isPresent()) {
            return new Refused(RevisionGuards.INVALID_LINK_ARGS, footprint.get().code(), footprint.get().detail());
        }
        var outlineFile = new OutlineStoreFile(scope);
        var outline = outlineFile.accept(transaction, OutlineStore.Revision.builder()
                .revision(guards.outline().current().revision() + 1).submittedAt(guards.at()).taskId(input.taskId())
                .outlineRecord(passed.outline()).build(), passed.moved());
        transaction.replace(OUTLINE_MD, OutlineRenderer.render(outline).getBytes(StandardCharsets.UTF_8));
        acceptIntent(transaction, intentFile, intentRevision, input);
        writeTasks(transaction, guards, passed);
        var followUps = followUps(scope, transaction, input, passed);
        var version = ports.instanceVersions().compose(transaction,
                input.replanId() != null ? input.replanId() : peekReplanId(scope, transaction));
        var replan = recorded(scope, transaction, input, passed, followUps, version);
        for (var moved : passed.moved().entrySet()) {
            ports.gaps().write(transaction, Gap.builder().cause(Gap.DELIVERABLE_REMOVED).phase(input.phase())
                    .stateId(ReplanUnit.APPLY).replanId(replan.replanId()).deliverableId("D" + moved.getKey())
                    .followUpId(moved.getValue() == OutlineStore.DeliveryStatus.DEFERRED && !followUps.isEmpty()
                            ? followUps.getFirst().followUpId() : null)
                    .recordedAt(guards.at()).build());
        }
        ports.amendments().append(transaction, AmendmentAppender.Draft.builder().at(guards.at()).phase(input.phase())
                .source(guards.operatorRevision() ? DeciderKind.OPERATOR : DeciderKind.ROLE)
                .text("%s: %s".formatted(replan.replanId(), submit.judgment().rationale())).build());
        corrections(scope, transaction, input, replan, ports);
        if (input.queued() != null) {
            new WorkflowStatusStore(scope).update(transaction, current -> current.withQueuedRevision(null));
        }
        var removedIds = passed.removed().stream().map(PlanTaskRecord::taskId).toList();
        transaction.afterCommit(() -> ports.reports().report(ReportKind.PLAN_REVISED,
                ReportFrom.plan(input.projectId(), input.planId()), Map.of("plan_id", input.planId()),
                Map.of("replan_id", replan.replanId(), "action", replan.action().wireName()),
                ReportKind.PLAN_REVISED.detailPath(input.planId())));
        return passed.created().isEmpty() ? new Revised(replan, SETTLED, ReplanUnit.Exit.DONE, removedIds)
                : new Revised(replan, TASKS_ADDED, ReplanUnit.Exit.REENTERED, removedIds);
    }

    /**
     * Stores a revised intent as the next revision of the intent record, in the transaction that takes the revision
     * or the re-entry at the outline. The acceptance was asked by {@link #precheck} before the first write.
     */
    private static void acceptIntent(ScopeTransaction transaction, IntentStoreFile intentFile,
            IntentStore.@Nullable Revision revision, ApplyInput input) {
        if (revision == null) {
            return;
        }
        var context = Objects.requireNonNull(input.intentContext(),
                "a revision with a revised intent names the context of its acceptance");
        if (intentFile.accept(transaction, IntentSubmission.REPLAN, revision, context)
                instanceof IntentAcceptance.Refused(var detail)) {
            throw new IllegalStateException("the checked revised intent was refused: " + detail);
        }
    }

    private static void writeTasks(ScopeTransaction transaction, RevisionGuards.Input guards, Passed passed) {
        var existing = new ArrayList<>(guards.tasks());
        for (var removed : passed.removed()) {
            existing.replaceAll(task -> task.taskId().equals(removed.taskId()) ? removed : task);
            transaction.replace(PlanTaskWriter.storePath(removed.taskId()), PlanTaskCodec.write(removed));
        }
        for (var repointed : passed.repointed()) {
            existing.replaceAll(task -> task.taskId().equals(repointed.taskId()) ? repointed : task);
            transaction.replace(PlanTaskWriter.storePath(repointed.taskId()), PlanTaskCodec.write(repointed));
        }
        if (!passed.created().isEmpty() && PlanTaskWriter.writeBatch(transaction, existing,
                passed.created()) instanceof TaskGraphValidator.Refused refused) {
            throw new IllegalStateException("the checked plan-task graph was refused: " + refused.message());
        }
    }

    private static List<FollowUpRecord> followUps(JournalScope scope, ScopeTransaction transaction, ApplyInput input, Passed passed) {
        var submit = input.guards().submit();
        if (submit.followUps().isEmpty()) {
            return List.of();
        }
        var plan = submit.followUps().getFirst();
        var kind = submit.action() == Action.SPLIT_CHANGE ? FollowUpRecord.Kind.SPLIT : FollowUpRecord.Kind.DEFERRED;
        var moved = passed.moved().entrySet().stream()
                .filter(entry -> entry.getValue() == OutlineStore.DeliveryStatus.DEFERRED)
                .map(entry -> new MovedDeliverable("D" + entry.getKey(),
                        passed.outline().deliverable(entry.getKey()).orElseThrow().title()))
                .sorted(Comparator.comparing(MovedDeliverable::deliverableId)).toList();
        var followUpId = "FU-" + IdentifierCounters.allocate(IdentifierCounters.Kind.FOLLOW_UP_ID, transaction);
        var followUp = FollowUpRecord.builder().followUpId(followUpId)
                .replanId(input.replanId() != null ? input.replanId() : peekReplanId(scope, transaction)).kind(kind)
                .title(plan.title()).scope(plan.scope()).deliverables(moved)
                .splitRef(kind == FollowUpRecord.Kind.SPLIT ? input.splitRef() : null)
                .recordedAt(input.guards().at()).build();
        new WorkflowStatusStore(scope).update(transaction, status -> {
            var all = new ArrayList<>(status.followUps());
            all.add(followUp);
            return status.withFollowUps(all);
        });
        return List.of(followUp);
    }

    /** The id the record of a chat revision takes: the next of the counter, allocated when the record is written. */
    private static String peekReplanId(JournalScope scope, ScopeTransaction transaction) {
        return "RP-" + ReplanUnit.status(scope, transaction).counters().next(IdentifierCounters.Kind.REPLAN_ID);
    }

    private static ReplanRecord recorded(JournalScope scope, ScopeTransaction transaction, ApplyInput input, Passed passed,
            List<FollowUpRecord> followUps, @Nullable Integer version) {
        var submit = input.guards().submit();
        var changes = passed.changes().entrySet().stream()
                .map(entry -> new DeliverableChange("D" + entry.getKey(), entry.getValue())).toList();
        var created = passed.created().stream().map(task -> task.taskId()).toList();
        var followUpIds = followUps.stream().map(FollowUpRecord::followUpId).toList();
        var splitRef = submit.action() == Action.SPLIT_CHANGE ? input.splitRef() : null;
        if (input.replanId() == null) {
            var replan = ReplanRecord.builder()
                    .replanId("RP-" + IdentifierCounters.allocate(IdentifierCounters.Kind.REPLAN_ID, transaction))
                    .decidedBy(DecidedBy.OPERATOR).chat(input.chat()).action(submit.action())
                    .reentry(submit instanceof ReplanActions.Reintegrate reintegrate ? reintegrate.reentry() : null)
                    .rationale(submit.judgment().rationale()).deliverables(changes).newTaskIds(created)
                    .followUpIds(followUpIds).splitRef(splitRef).instanceVersion(version)
                    .recordedAt(input.guards().at()).build();
            ReplanUnit.append(scope, transaction, replan);
            return replan;
        }
        var store = new WorkflowStatusStore(scope);
        var updated = store.update(transaction, status -> {
            var before = status.replan(input.replanId()).orElseThrow(() -> new IllegalStateException(
                    "the plan holds no re-planning record " + input.replanId()));
            var after = before.toBuilder().deliverables(changes).newTaskIds(created).followUpIds(followUpIds)
                    .splitRef(splitRef).instanceVersion(version).build();
            return status.withReplans(status.replans().stream()
                    .map(existing -> existing.replanId().equals(after.replanId()) ? after : existing).toList());
        });
        return updated.replan(input.replanId()).orElseThrow();
    }

    private static void corrections(JournalScope scope, ScopeTransaction transaction, ApplyInput input, ReplanRecord replan,
            ReplanPorts ports) {
        var corrects = input.guards().submit().judgment().corrects();
        if (corrects.isEmpty()) {
            return;
        }
        var decider = input.chat() != null ? Decider.builder().kind(DeciderKind.OPERATOR).build()
                : Decider.builder().kind(DeciderKind.ROLE).role(ROLE).queueTaskId(replan.queueTaskId()).build();
        ports.decisionLog().append(transaction, corrects.stream()
                .<Line>map(decisionId -> new Corrected(decisionId, replan.replanId(), decider, input.guards().at()))
                .toList());
    }

    /**
     * Whether a wait for a prerequisite has expired: the deadline is the one persisted when the wait began, so a
     * restart of the server never extends the wait.
     *
     * @param prerequisite the prerequisite of the re-planning record
     * @param now          the present instant
     * @return whether the deadline is reached
     */
    public static boolean expired(Prerequisite prerequisite, Instant now) {
        Objects.requireNonNull(prerequisite, "prerequisite");
        Objects.requireNonNull(now, "now");
        return !now.isBefore(prerequisite.deadlineAt());
    }

    /**
     * What ending a wait gave.
     *
     * @param replan the re-planning record with the wait's outcome
     * @param next   the state the unit continues at
     */
    public record WaitEnded(ReplanRecord replan, String next) {
    }

    /**
     * Ends the wait for a prerequisite of a re-planning: records how it ended, ends the wait row, appends the
     * {@code replan.prerequisite} record with the seconds waited against the declared bound, and records the gap of
     * a wait that did not end with the prerequisite landed.
     *
     * @param scope       the plan's scope
     * @param transaction  the open transaction of the plan's scope
     * @param replanId     the re-planning that waits
     * @param outcome      how the wait ended; {@code expired} only when {@link #expired} holds
     * @param phase        the phase value of the caller
     * @param declarations the declarations of the bound unit
     * @param now          the instant of the transaction
     * @param ports        the ports of re-planning
     * @return the record and the state the unit continues at
     * @throws IllegalStateException if the plan holds no such waiting record, the wait ended already, or
     *                               {@code expired} is claimed before the persisted deadline
     */
    public static WaitEnded endWait(JournalScope scope, ScopeTransaction transaction, String replanId, WaitOutcome outcome, String phase,
            ReplanDeclarations declarations, Instant now, ReplanPorts ports) {
        Objects.requireNonNull(outcome, "outcome");
        var store = new WorkflowStatusStore(scope);
        var before = ReplanUnit.status(scope, transaction).replan(replanId).orElseThrow(
                () -> new IllegalStateException("the plan holds no re-planning record " + replanId));
        var prerequisite = before.prerequisite();
        if (prerequisite == null || prerequisite.outcome() != null) {
            throw new IllegalStateException("the re-planning %s waits for no prerequisite".formatted(replanId));
        }
        if (outcome == WaitOutcome.EXPIRED && !expired(prerequisite, now)) {
            throw new IllegalStateException("the wait of %s has not reached its deadline %s".formatted(replanId,
                    prerequisite.deadlineAt()));
        }
        var after = before.toBuilder().prerequisite(prerequisite.toBuilder().outcome(outcome).build()).build();
        store.update(transaction, status -> status.withReplans(status.replans().stream()
                .map(existing -> existing.replanId().equals(replanId) ? after : existing).toList()));
        ports.waitRows().end(transaction, replanId, prerequisite.waitStartedAt(), now, outcome);
        var trigger = before.judgedTrigger().orElseThrow();
        ports.decisionLog().append(transaction, List.of(Decided.builder().decisionPoint(PREREQUISITE_POINT)
                .stateId(ReplanUnit.AWAIT_PREREQUISITE)
                .subject(ReplanTriggers.subject(trigger.kind(), trigger.evidenceKey()))
                .decisionKind(DecisionKind.EXTERNAL_FACT)
                .decider(DecisionLogPort.serverRule(ReplanUnit.AWAIT_PREREQUISITE))
                .measurements(List.of(Measurement.builder().name(SECONDS_WAITED)
                        .value(BigDecimal.valueOf(Duration.between(prerequisite.waitStartedAt(), now).toSeconds()))
                        .comparator(Measurement.Comparator.GE)
                        .threshold(BigDecimal.valueOf(declarations.prerequisiteWaitSeconds()))
                        .source(Measurement.Source.UNIT).key(ReplanDeclarations.PREREQUISITE_WAIT_SECONDS)
                        .unitDigest(declarations.unitDigest()).build()))
                .options(Arrays.stream(WaitOutcome.values()).map(WaitOutcome::wireName).toList())
                .choice(outcome.wireName()).at(now).build()));
        if (outcome == WaitOutcome.LANDED) {
            return new WaitEnded(after, "replan.integrate-base");
        }
        ports.gaps().write(transaction, Gap.builder().cause(Gap.EXHAUSTED).budget(Gap.PREREQUISITE_WAIT)
                .phase(phase).stateId(ReplanUnit.AWAIT_PREREQUISITE).replanId(replanId).recordedAt(now).build());
        return new WaitEnded(after, "replan.hand-back");
    }
}
