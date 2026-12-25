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
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.DecisionRecord.DecisionKind;
import de.planmarshall.core.store.DecisionRecord.Measurement;
import de.planmarshall.core.store.DecisionRecord.Subject;
import de.planmarshall.core.store.DecisionRecord.SubjectKind;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.ReplanTrigger;
import de.planmarshall.core.store.ReplanTrigger.Kind;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.engine.DecisionLogPort.Decided;

/**
 * The detection of the re-planning triggers at the server's fixed checkpoints (PM-WF-17): the server detects every
 * trigger itself from facts it recorded or just observed, and no model reports one.
 * <p>
 * A checkpoint hands in what it observed as values ({@link Observed}) and gets back at most one trigger, in the order
 * {@code infeasible}, {@code ceiling}, {@code merge_conflict}; the others are evaluated again at the next checkpoint.
 * <ul>
 * <li>{@code infeasible}: the return outcome {@code infeasible_pending} of an envelope, or {@code none_runnable} of the
 * exit barrier, with the ids of the infeasible plan tasks. The outcome is taken as the value the caller hands in and
 * never derived here from the plan-task statuses. The evidence key is the sorted set of the task ids, without the
 * settled ones ({@link Infeasible#settled()}): a task a re-planning has answered, or whose deliverable the outline no
 * longer holds as active, is no evidence of a new trigger, and a task that became infeasible afterwards raises one with
 * a key of its own.</li>
 * <li>{@code ceiling}: the {@code exhausted} outcome of a remediation call, taken as
 * {@link LoopBackBudget.Charge.Exhausted} or as the outcome name. The evidence key is the policy class and the renewal
 * it was spent in. An exhausted call always raises the trigger, also for a key a record already judged: the unit then
 * takes the fallback without a task ({@link ReplanUnit#gather}).</li>
 * <li>{@code merge_conflict}: a trial merge of the plan branch with the base, handed in with its conflicted paths, its
 * base commit and its head, that conflicts in at least {@code conflict_min_files} distinct files. The evidence key is
 * the base commit and the head. Every evaluation that measured a value hands one {@code replan.trigger} line to the
 * decision-log port, raised or not; a checkpoint whose fetch failed hands in no trial merge and records nothing.</li>
 * </ul>
 * A trigger of {@code infeasible} or {@code merge_conflict} is raised once per evidence: never when a re-planning
 * record of the plan carries the same kind and key. Two records do not hold an {@code infeasible} trigger back: a
 * wait for a prerequisite that ended with the plan going on, which answered no task, and a re-entry at the outline
 * whose derivation left a named task without a successor. The trigger is then raised and judged once more
 * ({@link WorkflowStatus#infeasibleJudged(String)}). The raised trigger is written to the status member
 * {@code replan_pending} in the transaction of the checkpoint, where the unit reads it.
 *
 * @since 0.1
 */
@UtilityClass
public class ReplanTriggers {

    /** The decision point of a checkpoint evaluation that measured a value. */
    public static final String DECISION_POINT = "replan.trigger";

    /** The choice of an evaluation that raised its trigger. */
    public static final String RAISE = "raise";

    /** The choice of an evaluation that measured and raised nothing. */
    public static final String HOLD = "hold";

    /** The return outcome of an envelope with no runnable task left and an infeasible one. */
    public static final String INFEASIBLE_PENDING = "infeasible_pending";

    /** The outcome of the exit barrier with no runnable task left. */
    public static final String NONE_RUNNABLE = "none_runnable";

    /** The name of the measured value of a trial merge. */
    public static final String CONFLICTED_FILES = "conflicted_files";

    /** The renewal part of a {@code ceiling} key while no re-planning renewed the policy's budgets. */
    public static final String NO_RENEWAL = "initial";

    private static final Pattern SHA = Pattern.compile("[0-9a-f]{40}");

    /**
     * The checkpoint that evaluates.
     *
     * @param stateId the state of the checkpoint, the rule of its decisions
     * @param phase   the phase value of the phase sub-workflow on the call stack
     * @param at      the instant of the checkpoint's transaction
     */
    public record Checkpoint(String stateId, String phase, Instant at) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Checkpoint {
            Objects.requireNonNull(stateId, "stateId");
            Objects.requireNonNull(phase, "phase");
            Objects.requireNonNull(at, "at");
        }
    }

    /**
     * An infeasible return of Phase 5.
     *
     * @param outcome the outcome name the envelope return or the exit barrier gave
     * @param taskIds the ids of the plan tasks of status {@code infeasible}
     * @param settled the ids of the settled ones among them, as
     *                {@link de.planmarshall.core.store.InfeasibleAnswers#settled} gives them over the plan's tasks and
     *                its outline
     */
    public record Infeasible(String outcome, List<String> taskIds, Set<String> settled) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Infeasible {
            Objects.requireNonNull(outcome, "outcome");
            taskIds = List.copyOf(taskIds);
            settled = Set.copyOf(settled);
        }

        /** The return without the settled tasks, which are no evidence of a new trigger. */
        Infeasible unsettled() {
            return new Infeasible(outcome, taskIds.stream().filter(taskId -> !settled.contains(taskId)).toList(),
                    Set.of());
        }

        boolean raises() {
            return (INFEASIBLE_PENDING.equals(outcome) || NONE_RUNNABLE.equals(outcome)) && !taskIds.isEmpty();
        }

        String evidenceKey() {
            return String.join(",", new TreeSet<>(taskIds));
        }
    }

    /**
     * The outcome of a remediation call.
     *
     * @param policyClass the remediation policy class of the call
     * @param outcome     the outcome name of the call
     * @param used        the budget the policy spent; may be {@code null} when only the name is known
     * @param budget      the budget of the call; may be {@code null} when only the name is known
     */
    @Builder
    public record Ceiling(String policyClass, String outcome, @Nullable Long used, @Nullable Long budget) {

        /**
         * @throws NullPointerException     if the policy class or the outcome is {@code null}
         * @throws IllegalArgumentException if the class is no remediation policy class
         */
        public Ceiling {
            Objects.requireNonNull(policyClass, "policyClass");
            Objects.requireNonNull(outcome, "outcome");
            if (!WorkflowStatus.POLICY_CLASSES.contains(policyClass)) {
                throw new IllegalArgumentException("'%s' is no remediation policy class".formatted(policyClass));
            }
        }

        /**
         * @param policyClass the remediation policy class of the call
         * @param charge      the refused charge of the policy's loop budget
         * @return the outcome of the call as the budget accounting gave it
         */
        public static Ceiling of(String policyClass, LoopBackBudget.Charge.Exhausted charge) {
            Objects.requireNonNull(charge, "charge");
            return new Ceiling(policyClass, charge.outcome(), charge.used(), charge.budget());
        }

        /**
         * @param policyClass the remediation policy class of the call
         * @param outcome     the outcome name of the call
         * @return the outcome of a call of which only the name is known
         */
        public static Ceiling named(String policyClass, String outcome) {
            return new Ceiling(policyClass, outcome, null, null);
        }

        boolean raises() {
            return LoopBackBudget.EXHAUSTED.equals(outcome);
        }

        String evidenceKey(WorkflowStatus status) {
            var counter = status.policyCounters().get(policyClass);
            var renewal = counter == null || counter.renewedFrom() == null ? NO_RENEWAL
                    : counter.renewedFrom().replanId();
            return policyClass + ":" + renewal;
        }
    }

    /**
     * The result of a trial merge of the plan branch with the base, as the git contract's operation gave it. It
     * changes nothing in the worktree, and this class neither runs it nor knows its types.
     *
     * @param baseSha         the base commit merged with
     * @param headSha         the head of the plan branch
     * @param conflictedFiles the conflicted paths; the count is the number of distinct paths
     */
    public record TrialMerge(String baseSha, String headSha, List<String> conflictedFiles) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if a commit is no full SHA-1 in lower case
         */
        public TrialMerge {
            requireSha(baseSha, "baseSha");
            requireSha(headSha, "headSha");
            conflictedFiles = List.copyOf(conflictedFiles);
        }

        int conflicted() {
            return new TreeSet<>(conflictedFiles).size();
        }

        String evidenceKey() {
            return baseSha + ".." + headSha;
        }

        private static void requireSha(String value, String name) {
            Objects.requireNonNull(value, name);
            if (!SHA.matcher(value).matches()) {
                throw new IllegalArgumentException("'%s' is no full commit id in lower case: %s".formatted(name, value));
            }
        }
    }

    /**
     * What one checkpoint observed; a fact it did not observe is {@code null}.
     *
     * @param infeasible the infeasible return of Phase 5
     * @param ceiling    the outcome of a remediation call
     * @param trialMerge the measured trial merge; {@code null} also when the fetch failed and nothing was measured
     */
    public record Observed(@Nullable Infeasible infeasible, @Nullable Ceiling ceiling,
    @Nullable TrialMerge trialMerge) {
    }

    /**
     * What the evaluation of one checkpoint gave.
     *
     * @param raised    the trigger raised; {@code null} when none was
     * @param decisions the decision-log lines of the evaluation, to be appended in one call
     */
    public record Evaluation(@Nullable ReplanTrigger raised, List<Decided> decisions) {

        /**
         * Copies the lines.
         */
        public Evaluation {
            decisions = List.copyOf(decisions);
        }

        /** @return the trigger raised, empty when the checkpoint raised none */
        public Optional<ReplanTrigger> trigger() {
            return Optional.ofNullable(raised);
        }
    }

    /**
     * Evaluates the triggers of one checkpoint over the plan's status, changing nothing.
     *
     * @param status       the plan's status
     * @param checkpoint   the checkpoint
     * @param observed     what it observed
     * @param declarations the declarations of the bound unit {@code replan}
     * @return the trigger raised, at most one, and the decision-log lines of the evaluation
     * @throws IllegalStateException if the status still carries a pending trigger
     */
    public static Evaluation evaluate(WorkflowStatus status, Checkpoint checkpoint, Observed observed,
            ReplanDeclarations declarations) {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(checkpoint, "checkpoint");
        Objects.requireNonNull(observed, "observed");
        Objects.requireNonNull(declarations, "declarations");
        if (status.pendingReplan().isPresent()) {
            throw new IllegalStateException("the plan carries a pending trigger the unit has not judged yet");
        }
        var infeasible = observed.infeasible() == null ? null : observed.infeasible().unsettled();
        if (infeasible != null && infeasible.raises() && !status.infeasibleJudged(infeasible.evidenceKey())) {
            return new Evaluation(trigger(Kind.INFEASIBLE, infeasible.evidenceKey(), checkpoint).build(), List.of());
        }
        var ceiling = observed.ceiling();
        if (ceiling != null && ceiling.raises()) {
            return new Evaluation(trigger(Kind.CEILING, ceiling.evidenceKey(status), checkpoint)
                    .measurement(ceiling.used() == null || ceiling.budget() == null ? null
                            : "{\"used\":%d,\"budget\":%d}".formatted(ceiling.used(), ceiling.budget()))
                    .build(), List.of());
        }
        var merge = observed.trialMerge();
        if (merge == null) {
            return new Evaluation(null, List.of());
        }
        var raises = merge.conflicted() >= declarations.conflictMinFiles()
                && !status.replanJudged(Kind.MERGE_CONFLICT, merge.evidenceKey());
        var line = measured(merge, checkpoint, declarations, raises);
        if (!raises) {
            return new Evaluation(null, List.of(line));
        }
        return new Evaluation(trigger(Kind.MERGE_CONFLICT, merge.evidenceKey(), checkpoint).baseSha(merge.baseSha())
                .headSha(merge.headSha())
                .measurement("{\"%s\":%d,\"%s\":%d}".formatted(CONFLICTED_FILES, merge.conflicted(),
                        ReplanDeclarations.CONFLICT_MIN_FILES, declarations.conflictMinFiles()))
                .build(), List.of(line));
    }

    /**
     * Evaluates the triggers of one checkpoint in its transaction: a raised trigger is written to
     * {@code replan_pending}, and the lines of the evaluation go to the decision log in one call.
     *
     * @param scope       the plan's scope
     * @param transaction  the open transaction of the plan's scope, the one that enters the phase's call state
     * @param checkpoint   the checkpoint
     * @param observed     what it observed
     * @param declarations the declarations of the bound unit {@code replan}
     * @param decisionLog  the port onto the plan's decision log
     * @return the evaluation
     * @throws IllegalStateException if the scope has no status or still carries a pending trigger
     */
    public static Evaluation check(JournalScope scope, ScopeTransaction transaction, Checkpoint checkpoint, Observed observed,
            ReplanDeclarations declarations, DecisionLogPort decisionLog) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(decisionLog, "decisionLog");
        var store = new WorkflowStatusStore(scope);
        var status = store.read(transaction).orElseThrow(
                () -> new IllegalStateException("the scope of the checkpoint has no status"));
        var evaluation = evaluate(status, checkpoint, observed, declarations);
        evaluation.trigger().ifPresent(raised -> store.update(transaction,
                current -> current.withReplanPending(raised)));
        if (!evaluation.decisions().isEmpty()) {
            decisionLog.append(transaction, List.copyOf(evaluation.decisions()));
        }
        return evaluation;
    }

    private static ReplanTrigger.ReplanTriggerBuilder trigger(Kind kind, String evidenceKey, Checkpoint checkpoint) {
        return ReplanTrigger.builder().kind(kind).evidenceKey(evidenceKey).checkpoint(checkpoint.stateId())
                .phase(checkpoint.phase()).raisedAt(checkpoint.at());
    }

    private static Decided measured(TrialMerge merge, Checkpoint checkpoint, ReplanDeclarations declarations,
            boolean raises) {
        return Decided.builder().decisionPoint(DECISION_POINT).stateId(checkpoint.stateId())
                .subject(subject(Kind.MERGE_CONFLICT, merge.evidenceKey())).decisionKind(DecisionKind.SCOPE)
                .decider(DecisionLogPort.serverRule(checkpoint.stateId()))
                .measurements(List.of(Measurement.builder().name(CONFLICTED_FILES)
                        .value(BigDecimal.valueOf(merge.conflicted())).comparator(Measurement.Comparator.GE)
                        .threshold(BigDecimal.valueOf(declarations.conflictMinFiles()))
                        .source(Measurement.Source.UNIT).key(ReplanDeclarations.CONFLICT_MIN_FILES)
                        .unitDigest(declarations.unitDigest()).build()))
                .options(List.of(RAISE, HOLD)).choice(raises ? RAISE : HOLD).headSha(merge.headSha())
                .at(checkpoint.at()).build();
    }

    /**
     * @param kind        the kind of a trigger
     * @param evidenceKey its evidence key
     * @return the subject of every decision-log record about the trigger
     */
    static Subject subject(Kind kind, String evidenceKey) {
        return new Subject(SubjectKind.TRIGGER, kind.wireName() + ":" + evidenceKey);
    }

}
