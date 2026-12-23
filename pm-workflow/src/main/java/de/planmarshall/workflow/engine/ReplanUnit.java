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
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.DecisionRecord.DecisionKind;
import de.planmarshall.core.store.DecisionRecord.Measurement;
import de.planmarshall.core.store.IdentifierCounters;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.ReplanRecord.Action;
import de.planmarshall.core.store.ReplanRecord.DecidedBy;
import de.planmarshall.core.store.ReplanRecord.FallbackReason;
import de.planmarshall.core.store.ReplanTrigger;
import de.planmarshall.core.store.ReplanTrigger.Kind;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.engine.DecisionLogPort.Decided;
import de.planmarshall.workflow.engine.ReplanPorts.Gap;
import de.planmarshall.workflow.plan.PlanInstanceHeader.Lane;

/**
 * The engine's reading of the unit {@code replan} (PM-WF-17, PM-WF-7): its closed outcomes with the route each takes
 * at the two call states, the decision of {@code replan.gather} between the task and the conservative fallback, the
 * facts of the task, the fallback itself and what every terminal of the unit does.
 * <p>
 * The text of the unit is project-owned and bound by its digest in the plan instance; this class holds what the
 * server decides whatever the text says:
 * <ul>
 * <li>{@link #gather} reads the pending trigger and decides {@code task} or {@code fallback}: the fallback for a plan
 * of a lane without an outline, for a {@code ceiling} whose evidence a record already judged, and for a spent
 * {@code replan_budget} ({@code 0} sends every trigger there). It appends the {@code replan.budget} record.</li>
 * <li>{@link #conservative} takes the trigger's fallback without asking anyone: the hand-back for {@code infeasible}
 * and {@code ceiling} with its gap, the plan continuing for {@code merge_conflict}. It appends the re-planning record
 * with the fallback's reason and the {@code replan.conservative} record; the plan then ends {@code handed_back} when
 * Phase 5 committed work and {@code returned} otherwise.</li>
 * <li>{@link #terminal} clears {@code replan_pending} and completes the re-planning record with the unit's exit.</li>
 * </ul>
 *
 * @since 0.1
 */
@UtilityClass
public class ReplanUnit {

    private static final String SCOPE = "scope";

    private static final String TRANSACTION = "transaction";

    /** The state that reads the trigger and decides between the task and the fallback. */
    public static final String GATHER_STATE = "replan.gather";

    /** The state of the re-planning task. */
    public static final String REVIEW = "replan.review";

    /** The state that takes the fallback without a task. */
    public static final String CONSERVATIVE_STATE = "replan.conservative";

    /** The state that applies a revision. */
    public static final String APPLY = "replan.apply";

    /** The state that waits for a prerequisite. */
    public static final String AWAIT_PREREQUISITE = "replan.await-prerequisite";

    /** The decision point of {@link #gather}. */
    public static final String BUDGET_POINT = "replan.budget";

    /** The decision point of the re-planning task. */
    public static final String REVIEW_POINT = "replan.review";

    /** The decision point of {@link #conservative}. */
    public static final String CONSERVATIVE_POINT = "replan.conservative";

    /** The choice of a gather that offers the task. */
    public static final String TASK = "task";

    /** The choice of a gather that takes the fallback. */
    public static final String FALLBACK = "fallback";

    /** The plan outcome of a hand-back after Phase 5 committed work. */
    public static final String HANDED_BACK = "handed_back";

    /** The plan outcome of a hand-back without a commit beyond the base. */
    public static final String RETURNED = "returned";

    /** The name of the measured value of the budget decision. */
    public static final String REPLANS_USED = "replans_used";

    /** The exits of the unit: its terminals and the control outcome {@code stepped_out}. */
    public enum Exit {

        /** The plan continues where it stood; the result says whether a plan task is runnable. */
        DONE("done", ReplanRecord.Outcome.DONE),

        /** New plan tasks were added and the plan re-enters Phase 5. */
        REENTERED("reentered", ReplanRecord.Outcome.REENTERED),

        /** The plan takes the loop-back to the outline. */
        REAUTHOR("reauthor", ReplanRecord.Outcome.REAUTHOR),

        /** The plan is handed back. */
        HAND_BACK("hand_back", ReplanRecord.Outcome.HAND_BACK),

        /** The unit was stepped out of. */
        STEPPED_OUT("stepped_out", ReplanRecord.Outcome.STEPPED_OUT);

        private final String wireName;
        private final ReplanRecord.Outcome recorded;

        Exit(String wireName, ReplanRecord.Outcome recorded) {
            this.wireName = wireName;
            this.recorded = recorded;
        }

        /** @return the outcome name of the exit */
        public String wireName() {
            return wireName;
        }

        /** @return the outcome a re-planning record carries for the exit */
        public ReplanRecord.Outcome recorded() {
            return recorded;
        }
    }

    /** The two call states of the unit. */
    public enum CallState {

        /** The call state of Phase 5. */
        EXECUTE("execute.replan", "phase-5-execute"),

        /** The call state of finalize before the merge. */
        FINALIZE("finalize.replan", "phase-6-finalize");

        private final String stateId;
        private final String phase;

        CallState(String stateId, String phase) {
            this.stateId = stateId;
            this.phase = phase;
        }

        /** @return the id of the call state */
        public String stateId() {
            return stateId;
        }

        /** @return the phase value of its phase */
        public String phase() {
            return phase;
        }

        /**
         * The route an exit of the unit takes at this call state.
         *
         * @param exit     the exit of the unit
         * @param runnable the result of {@code done}: whether a plan task is runnable
         * @return the state the plan continues at, or the exit of the phase it leaves by
         */
        public Route route(Exit exit, boolean runnable) {
            Objects.requireNonNull(exit, "exit");
            if (this == EXECUTE) {
                return switch (exit) {
                    case DONE -> Route.state(runnable ? "execute.envelope-ready" : "execute.verify-sweep");
                    case REENTERED -> Route.state("execute.envelope-ready");
                    case REAUTHOR -> Route.phaseExit("loop_back_outline");
                    case HAND_BACK, STEPPED_OUT -> Route.phaseExit("hand_back");
                };
            }
            return switch (exit) {
                case DONE -> Route.state("finalize.next-step");
                case REENTERED -> Route.state("finalize.reenter-execute");
                case REAUTHOR -> Route.state("finalize.loop-back-outline");
                case HAND_BACK, STEPPED_OUT -> Route.state("finalize.hand-back");
            };
        }
    }

    /**
     * Where the plan goes after the unit.
     *
     * @param target    the state id, or the exit of the phase
     * @param phaseExit whether the target is an exit of the phase
     */
    public record Route(String target, boolean phaseExit) {

        static Route state(String stateId) {
            return new Route(stateId, false);
        }

        static Route phaseExit(String exit) {
            return new Route(exit, true);
        }
    }

    /**
     * What {@code replan.gather} is handed.
     *
     * @param declarations           the declarations of the bound unit
     * @param lane                   the lane of the plan; {@code null} when the instance names none
     * @param phase                  the phase value of the caller
     * @param tasks                  the plan tasks with their status
     * @param outlineLoopBackOffered whether the outline loop-back budget is left
     * @param at                     the instant of the transaction
     */
    @Builder
    public record GatherInput(ReplanDeclarations declarations, @Nullable Lane lane, String phase,
    List<PlanTaskRecord> tasks, boolean outlineLoopBackOffered, Instant at) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public GatherInput {
            Objects.requireNonNull(declarations, "declarations");
            Objects.requireNonNull(phase, "phase");
            tasks = List.copyOf(tasks);
            Objects.requireNonNull(at, "at");
        }
    }

    /** What {@code replan.gather} decided. */
    public sealed interface Gathered permits Review, Fallback {

        /** @return the trigger the unit judges */
        ReplanTrigger trigger();
    }

    /**
     * The task is offered.
     *
     * @param trigger the trigger
     * @param facts   the facts of the task
     */
    public record Review(ReplanTrigger trigger, Facts facts) implements Gathered {
    }

    /**
     * The fallback is taken without a task.
     *
     * @param trigger the trigger
     * @param reason  why; {@code null} for a {@code ceiling} a record already judged, for which the closed list of
     *                reasons holds no value
     */
    public record Fallback(ReplanTrigger trigger, @Nullable FallbackReason reason) implements Gathered {
    }

    /**
     * The facts the re-planning task receives about its trigger.
     *
     * @param trigger         the trigger with its evidence key
     * @param infeasible      for {@code infeasible}: every infeasible plan task of the trigger's evidence with its
     *                        dependents; a task an earlier re-planning answered is not among them
     * @param offeredActions  the actions offered, in the order of the specification
     * @param outlineReentry  whether {@code reintegrate_in_plan} offers the re-entry {@code outline}
     * @param replansLeft     the re-planning tasks left after this one
     */
    @Builder
    public record Facts(ReplanTrigger trigger, List<InfeasibleTask> infeasible, List<Action> offeredActions,
    boolean outlineReentry, long replansLeft) {

        /**
         * Copies the lists.
         */
        public Facts {
            Objects.requireNonNull(trigger, "trigger");
            infeasible = List.copyOf(infeasible);
            offeredActions = List.copyOf(offeredActions);
        }
    }

    /**
     * One infeasible plan task as the task's facts carry it.
     *
     * @param taskId        the plan task
     * @param deliverableId its deliverable
     * @param reason        why it is infeasible, from its disposition; may be {@code null}
     * @param evidence      the evidence of its disposition; may be {@code null}
     * @param dependents    the plan tasks that depend on it, directly or through others, computed by the server
     */
    @Builder
    public record InfeasibleTask(String taskId, String deliverableId, @Nullable String reason,
    @Nullable String evidence, List<String> dependents) {

        /**
         * Copies the dependents.
         */
        public InfeasibleTask {
            dependents = List.copyOf(dependents);
        }
    }

    /**
     * {@code replan.gather}: reads the pending trigger and decides between the task and the fallback, appending the
     * {@code replan.budget} record through the port.
     *
     * @param scope       the plan's scope
     * @param transaction the open transaction of the plan's scope
     * @param input       what the state is handed
     * @param decisionLog the port onto the plan's decision log
     * @return the decision
     * @throws IllegalStateException if the scope has no status or no pending trigger
     */
    public static Gathered gather(JournalScope scope, ScopeTransaction transaction, GatherInput input, DecisionLogPort decisionLog) {
        Objects.requireNonNull(scope, SCOPE);
        Objects.requireNonNull(transaction, TRANSACTION);
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(decisionLog, "decisionLog");
        var status = status(scope, transaction);
        var trigger = status.pendingReplan().orElseThrow(
                () -> new IllegalStateException("the unit 'replan' was entered without a pending trigger"));
        var used = status.chargedReplans();
        var budget = input.declarations().replanBudget();
        Gathered gathered;
        if (input.lane() == Lane.LAND || input.lane() == Lane.ADOPT) {
            gathered = new Fallback(trigger, FallbackReason.NO_OUTLINE);
        } else if (trigger.kind() == Kind.CEILING && status.replanJudged(Kind.CEILING, trigger.evidenceKey())) {
            gathered = new Fallback(trigger, null);
        } else if (used >= budget) {
            gathered = new Fallback(trigger, FallbackReason.BUDGET_SPENT);
        } else {
            gathered = new Review(trigger, facts(trigger, input, budget - used - 1));
        }
        decisionLog.append(transaction, List.of(Decided.builder().decisionPoint(BUDGET_POINT).stateId(GATHER_STATE)
                .subject(ReplanTriggers.subject(trigger.kind(), trigger.evidenceKey()))
                .decisionKind(DecisionKind.SCOPE).decider(DecisionLogPort.serverRule(GATHER_STATE))
                .measurements(List.of(Measurement.builder().name(REPLANS_USED).value(BigDecimal.valueOf(used))
                        .comparator(Measurement.Comparator.LT).threshold(BigDecimal.valueOf(budget))
                        .source(Measurement.Source.UNIT).key(ReplanDeclarations.REPLAN_BUDGET)
                        .unitDigest(input.declarations().unitDigest()).build()))
                .options(List.of(TASK, FALLBACK)).choice(gathered instanceof Review ? TASK : FALLBACK)
                .reason(gathered instanceof Fallback(_, var reason) && reason != null ? reason.wireName()
                        : null)
                .at(input.at()).build()));
        return gathered;
    }

    private static InfeasibleTask infeasible(PlanTaskRecord task, List<PlanTaskRecord> tasks) {
        var disposition = task.disposition();
        return new InfeasibleTask(task.taskId(), task.deliverableId(), disposition == null ? null : disposition.reason(),
                disposition == null ? null : disposition.evidence(), dependents(task.taskId(), tasks));
    }

    private static Facts facts(ReplanTrigger trigger, GatherInput input, long replansLeft) {
        var offered = offered(trigger);
        var evidence = Set.copyOf(List.of(trigger.evidenceKey().split(",")));
        var infeasible = trigger.kind() == Kind.INFEASIBLE
                ? input.tasks().stream().filter(task -> task.status() == PlanTaskRecord.Status.INFEASIBLE)
                .filter(task -> evidence.contains(task.taskId()))
                .map(task -> infeasible(task, input.tasks())).toList()
                : List.<InfeasibleTask>of();
        return new Facts(trigger, infeasible, offered, input.outlineLoopBackOffered(), replansLeft);
    }

    /**
     * The plan tasks that depend on a task, directly or through other tasks.
     *
     * @param taskId the task
     * @param tasks  the plan tasks
     * @return the ids of its transitive dependents, sorted
     */
    public static List<String> dependents(String taskId, List<PlanTaskRecord> tasks) {
        Objects.requireNonNull(taskId, "taskId");
        var found = new TreeSet<String>();
        var pending = new ArrayDeque<String>();
        pending.add(taskId);
        while (!pending.isEmpty()) {
            var current = pending.removeFirst();
            for (var task : tasks) {
                if (task.dependsOn().contains(current) && found.add(task.taskId())) {
                    pending.add(task.taskId());
                }
            }
        }
        return List.copyOf(found);
    }

    /**
     * What {@code replan.conservative} is handed.
     *
     * @param reason        why the fallback is taken; {@code null} only for a {@code ceiling} already judged
     * @param queueTaskId   the task that closed {@code lost} or {@code infeasible}; {@code null} without a task
     * @param phase         the phase value of the caller
     * @param committedWork whether Phase 5 committed work beyond the base
     * @param at            the instant of the transaction
     */
    @Builder
    public record ConservativeInput(@Nullable FallbackReason reason, @Nullable String queueTaskId, String phase,
    boolean committedWork, Instant at) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public ConservativeInput {
            Objects.requireNonNull(phase, "phase");
            Objects.requireNonNull(at, "at");
        }
    }

    /**
     * What the fallback did.
     *
     * @param replan      the re-planning record appended
     * @param outcome     the outcome of the state: {@code continue} or {@code hand_back}
     * @param planOutcome the outcome the plan ends with on a hand-back; {@code null} when the plan continues
     */
    public record Conserved(ReplanRecord replan, Action outcome, @Nullable String planOutcome) {

        /** @return the outcome the plan ends with, empty when it continues */
        public Optional<String> planEnd() {
            return Optional.ofNullable(planOutcome);
        }
    }

    /**
     * {@code replan.conservative}: takes the pending trigger's fallback without a task, appends the re-planning record
     * with its reason, the gap of a hand-back and the {@code replan.conservative} record. The evidence key of the
     * trigger is judged by the record, so the same situation raises no trigger again.
     *
     * @param scope       the plan's scope
     * @param transaction the open transaction of the plan's scope
     * @param input       what the state is handed
     * @param ports       the ports of re-planning
     * @return what the fallback did
     * @throws IllegalStateException if the scope has no status or no pending trigger
     */
    public static Conserved conservative(JournalScope scope, ScopeTransaction transaction, ConservativeInput input, ReplanPorts ports) {
        Objects.requireNonNull(scope, SCOPE);
        Objects.requireNonNull(transaction, TRANSACTION);
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(ports, "ports");
        var trigger = status(scope, transaction).pendingReplan().orElseThrow(
                () -> new IllegalStateException("the fallback was entered without a pending trigger"));
        var action = trigger.kind() == Kind.MERGE_CONFLICT ? Action.CONTINUE : Action.HAND_BACK;
        var replanId = "RP-" + IdentifierCounters.allocate(IdentifierCounters.Kind.REPLAN_ID, transaction);
        var replan = ReplanRecord.builder().replanId(replanId).trigger(trigger).decidedBy(DecidedBy.FALLBACK)
                .queueTaskId(input.queueTaskId()).fallbackReason(input.reason()).action(action)
                .recordedAt(input.at()).build();
        append(scope, transaction, replan);
        if (action == Action.HAND_BACK) {
            ports.gaps().write(transaction, Gap.builder()
                    .cause(trigger.kind() == Kind.INFEASIBLE ? Gap.INFEASIBLE : Gap.EXHAUSTED)
                    .policy(trigger.kind() == Kind.CEILING ? policyOf(trigger) : null).phase(input.phase())
                    .stateId(CONSERVATIVE_STATE).replanId(replanId).queueTaskId(input.queueTaskId())
                    .taskReason(taskReason(input).orElse(null)).recordedAt(input.at()).build());
        }
        ports.decisionLog().append(transaction, List.of(Decided.builder().decisionPoint(CONSERVATIVE_POINT)
                .stateId(CONSERVATIVE_STATE).subject(ReplanTriggers.subject(trigger.kind(), trigger.evidenceKey()))
                .decisionKind(DecisionKind.SCOPE).decider(DecisionLogPort.serverRule(CONSERVATIVE_STATE))
                .measurements(List.of()).options(List.of(Action.CONTINUE.wireName(), Action.HAND_BACK.wireName()))
                .choice(action.wireName()).reason(input.reason() == null ? null : input.reason().wireName())
                .at(input.at()).build()));
        if (action != Action.HAND_BACK) {
            return new Conserved(replan, action, null);
        }
        return new Conserved(replan, action, input.committedWork() ? HANDED_BACK : RETURNED);
    }

    private static Optional<String> taskReason(ConservativeInput input) {
        if (input.queueTaskId() == null || input.reason() == null) {
            return Optional.empty();
        }
        return switch (input.reason()) {
            case ROLE_UNQUALIFIED, ROLE_UNDEFINED, CLASS_MISMATCH, ROLE_UNAVAILABLE, ATTEMPTS_SPENT -> Optional.of(
                    input.reason().wireName());
            case BUDGET_SPENT, NO_OUTLINE, INFEASIBLE -> Optional.empty();
        };
    }

    private static String policyOf(ReplanTrigger trigger) {
        var key = trigger.evidenceKey();
        var separator = key.indexOf(':');
        return separator < 0 ? key : key.substring(0, separator);
    }

    /**
     * The actions a trigger offers, in the order of the specification, which is the order of the closed set
     * {@link Action}: every action but {@code continue}, which only the fallback takes, and without
     * {@code rebase_and_reverify_only} for the trigger {@code infeasible}, which no rebase resolves.
     *
     * @param trigger the pending trigger
     * @return the offered actions
     */
    public static List<Action> offered(ReplanTrigger trigger) {
        Objects.requireNonNull(trigger, "trigger");
        return Arrays.stream(Action.values())
                .filter(action -> action != Action.CONTINUE)
                .filter(action -> action != Action.REBASE_AND_REVERIFY_ONLY || trigger.kind() != Kind.INFEASIBLE)
                .toList();
    }

    /**
     * Leaves the unit before a re-planning was decided: the task stepped out at {@code replan.review} and no record
     * was appended, so only the pending trigger is cleared. Its evidence stays unjudged, and the plan is handed back
     * by the route of the exit {@code stepped_out}.
     *
     * @param scope       the plan's scope
     * @param transaction the open transaction of the plan's scope
     * @throws IllegalStateException if the scope has no status or no trigger is pending
     */
    public static void steppedOutUndecided(JournalScope scope, ScopeTransaction transaction) {
        Objects.requireNonNull(scope, SCOPE);
        Objects.requireNonNull(transaction, TRANSACTION);
        new WorkflowStatusStore(scope).update(transaction, status -> {
            if (status.pendingReplan().isEmpty()) {
                throw new IllegalStateException("no re-planning trigger is pending");
            }
            return status.withReplanPending(null);
        });
    }

    /**
     * A terminal of the unit: clears {@code replan_pending} and completes the re-planning record with the exit. A
     * {@code reentered} re-planning the task decided renews the retry and fix budgets of every remediation policy
     * once.
     *
     * @param scope       the plan's scope
     * @param transaction the open transaction of the plan's scope
     * @param replanId    the re-planning record the unit appended
     * @param exit        the exit of the unit
     * @return the completed record
     * @throws IllegalStateException if the scope has no status, the status holds no such record, or the record is
     *                               completed already
     */
    public static ReplanRecord terminal(JournalScope scope, ScopeTransaction transaction, String replanId, Exit exit) {
        Objects.requireNonNull(scope, SCOPE);
        Objects.requireNonNull(transaction, TRANSACTION);
        Objects.requireNonNull(replanId, "replanId");
        Objects.requireNonNull(exit, "exit");
        var store = new WorkflowStatusStore(scope);
        var updated = store.update(transaction, status -> {
            var replan = status.replan(replanId).orElseThrow(
                    () -> new IllegalStateException("the plan holds no re-planning record " + replanId));
            if (replan.exit().isPresent()) {
                throw new IllegalStateException("the re-planning record %s is completed already".formatted(replanId));
            }
            var completed = replan.toBuilder().outcome(exit.recorded()).build();
            var replans = status.replans().stream()
                    .map(existing -> existing.replanId().equals(replanId) ? completed : existing).toList();
            var cleared = status.withReplanPending(null).withReplans(replans);
            return exit == Exit.REENTERED && replan.decidedBy() == DecidedBy.TASK
                    ? LoopBackBudget.renewAll(cleared, replanId) : cleared;
        });
        return updated.replan(replanId).orElseThrow();
    }

    /**
     * Appends a re-planning record to the status of the transaction's scope.
     *
     * @param scope       the plan's scope
     * @param transaction the open transaction of the plan's scope
     * @param replan      the record
     */
    static void append(JournalScope scope, ScopeTransaction transaction, ReplanRecord replan) {
        new WorkflowStatusStore(scope).update(transaction, status -> {
            var replans = new ArrayList<>(status.replans());
            replans.add(replan);
            return status.withReplans(replans);
        });
    }

    static WorkflowStatus status(JournalScope scope, ScopeTransaction transaction) {
        return new WorkflowStatusStore(scope).read(transaction).orElseThrow(
                () -> new IllegalStateException("the scope of the re-planning has no status"));
    }
}
