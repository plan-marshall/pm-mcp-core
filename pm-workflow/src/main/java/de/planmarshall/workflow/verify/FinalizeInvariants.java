/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.LandingSteps;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.StepCompletionStatus;
import de.planmarshall.workflow.ast.UnitType;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor.LaneClass;
import de.planmarshall.workflow.verify.CompiledInvariants.Check;
import de.planmarshall.workflow.verify.CompiledInvariants.Context;

/**
 * The invariants of the finalize phase (Phase 6) of the plan unit, {@code INV-FIN-1} to {@code INV-FIN-6}
 * (PM-IMPL-5).
 * <ul>
 * <li>{@link InvariantId#INV_FIN_1}: every step of lane class {@code core} or {@code derived-state} of the default
 * roster is completed by some {@code completes} clause of the unit. Its order and descriptor are those of the roster,
 * which a unit cannot change.</li>
 * <li>{@link InvariantId#INV_FIN_2}: every violation of the finalize pipeline validator over the project's roster,
 * located at the first state with a transition that completes the step, or at the unit header.</li>
 * <li>{@link InvariantId#INV_FIN_3}: every Rule 9 violation of the static verifier (completion once per firing).</li>
 * <li>{@link InvariantId#INV_FIN_4}: no state of the plan unit runs a push primitive ({@code git.execute-push},
 * {@code git.push-with-lease}) itself; every {@code git.commit_and_push} call but {@code finalize.push-barrier} binds
 * {@code push_mode} as the default unit does at the same state, and a call the default unit does not have either lies
 * after {@code finalize.create-pr} or binds a {@code push_mode} that a call of the default unit before the pull
 * request binds; {@code finalize.create-pr} is a state of the unit and lies on every path into
 * {@code finalize.merge-gate} where it does so in the default unit. The expanded call graph of the unit must hold the
 * {@code phase-6-finalize} phase: a plan or recipe replacement that omits it is refused.</li>
 * <li>{@link InvariantId#INV_FIN_5}: {@code finalize.merge-gate} is a state of the unit and lies on every path into a
 * state that routes the outcome {@code merged} or {@code pr_merged}, the merge the engine runs and the one it observes.
 * Exempt are {@code finalize.archive-plan} and the gate itself, whose entry observes the pull request.</li>
 * <li>{@link InvariantId#INV_FIN_6}: every transition on {@code merged} or {@code pr_merged} (other than that of
 * {@code finalize.archive-plan}) completes {@code default:branch-cleanup} as {@code done}; every {@code call} state of
 * Phases 5 and 6 routes {@code stepped_out} to {@code finalize.hand-back}, the only fallback after Phase 4; the unit
 * completes {@code default:emit-landing} where the default unit does; and only {@code finalize.archive-plan} enters
 * the delivery terminals {@code completed}, {@code handed_back} and {@code returned}.</li>
 * </ul>
 *
 * @since 0.1
 */
@UtilityClass
final class FinalizeInvariants {

    /** The push barrier, the only push before the pull request. */
    static final String PUSH_BARRIER = "finalize.push-barrier";

    /** The creation of the pull request. */
    static final String CREATE_PR = "finalize.create-pr";

    /** The pre-merge barrier at order 70. */
    static final String MERGE_GATE = "finalize.merge-gate";

    /** The last step, the only path into the delivery terminals. */
    static final String ARCHIVE_PLAN = "finalize.archive-plan";

    /** The step the merge completes. */
    static final String BRANCH_CLEANUP = LandingSteps.BRANCH_CLEANUP;

    /** The landing step that runs for every plan. */
    static final String EMIT_LANDING = "default:emit-landing";

    /** The outcome of the merge. */
    static final String MERGED = "merged";

    /** The outcome of the merge gate's observation of a pull request merged with the plan's HEAD. */
    static final String PR_MERGED = "pr_merged";

    /** The outcomes on which the merge completes the branch cleanup, those of the dispatch and of the gate entry. */
    private static final Set<String> MERGE_OUTCOMES = Set.of(MERGED, PR_MERGED);

    /** The parameter of {@code git.commit_and_push} that decides whether it pushes. */
    static final String PUSH_MODE = "push_mode";

    /** The delivery terminals of a plan. */
    static final Set<String> DELIVERY_TERMINALS = Set.of("completed", "handed_back", "returned");

    /** The push primitives of {@code git.commit_and_push}, which only that unit runs. */
    static final Set<String> PUSH_PRIMITIVES = Set.of("git.execute-push", "git.push-with-lease");

    private static final Set<LaneClass> MANDATORY_LANE_CLASSES = Set.of(LaneClass.CORE, LaneClass.DERIVED_STATE);

    static Map<InvariantId, Check> checks() {
        return Map.of(
                InvariantId.INV_FIN_1, FinalizeInvariants::mandatorySteps,
                InvariantId.INV_FIN_2, FinalizeInvariants::orderingBands,
                InvariantId.INV_FIN_3, FinalizeInvariants::completionOncePerFiring,
                InvariantId.INV_FIN_4, FinalizeInvariants::pushBarrier,
                InvariantId.INV_FIN_5, FinalizeInvariants::preMergeBarrier,
                InvariantId.INV_FIN_6, FinalizeInvariants::cleanupFallbackAndLanding);
    }

    private static void mandatorySteps(Context context) {
        var completed = completedSteps(context.allEdges());
        context.defaultRoster().stream()
                .filter(FinalizeInvariants::isMandatory)
                .map(FinalizeStepDescriptor::name)
                .filter(step -> !completed.contains(step))
                .forEach(step -> context.reportUnit(InvariantId.INV_FIN_1,
                        "the mandatory step '%s' is completed by no transition".formatted(step)));
    }

    private static boolean isMandatory(FinalizeStepDescriptor step) {
        var lane = step.lane();
        return lane != null && MANDATORY_LANE_CLASSES.contains(lane.laneClass());
    }

    private static Set<String> completedSteps(List<CompiledInvariants.Edge> edges) {
        var steps = new LinkedHashSet<String>();
        edges.forEach(edge -> edge.transition().completions().forEach(completion -> steps.add(completion.stepId())));
        return steps;
    }

    /**
     * @param definition a unit
     * @param step       the identifier of a finalize step
     * @return the first state, in declaration order, with a transition that completes the step
     */
    static Optional<StateNode> firstCompletingState(Collection<StateNode> states, String step) {
        return states.stream()
                .filter(state -> Context.transitions(state).stream().anyMatch(transition -> transition.completions()
                        .stream().anyMatch(completion -> step.equals(completion.stepId()))))
                .findFirst();
    }

    private static void orderingBands(Context context) {
        for (var violation : context.pipeline()) {
            var message = "rule %d (%s) of the step '%s': %s".formatted(violation.rule().specificationRule(),
                    violation.rule(), violation.stepName(), violation.message());
            firstCompletingState(context.states(), violation.stepName()).ifPresentOrElse(
                    state -> context.reportState(InvariantId.INV_FIN_2, state, message),
                    () -> context.reportUnit(InvariantId.INV_FIN_2, message));
        }
    }

    private static void completionOncePerFiring(Context context) {
        CompiledInvariants.ruleViolations(context.unit(), context.rules()).stream()
                .filter(violation -> violation.id() == InvariantId.INV_FIN_3).forEach(context.found()::add);
    }

    private static void pushBarrier(Context context) {
        var id = InvariantId.INV_FIN_4;
        reportSelfPushes(context);
        if (!context.expandedUnits().containsKey(Phase.FINALIZE.unitId())) {
            if (context.reference().frontmatter().type() == UnitType.RECIPE
                    || context.referenceExpandedUnits().containsKey(Phase.FINALIZE.unitId())) {
                context.reportUnit(id, "the expanded call graph has no '%s' phase, where the landing and the merge path"
                        .formatted(Phase.FINALIZE.unitId()) + " live");
            }
            return;
        }
        var prePullRequestModes = prePullRequestModes(context);
        for (var state : context.states()) {
            if (isCommitCall(state) && !PUSH_BARRIER.equals(state.id())) {
                checkCommitCall(context, state, prePullRequestModes);
            }
        }
        context.requirePresent(id, CREATE_PR);
        context.requireDominance(id, CREATE_PR, MERGE_GATE);
    }

    /**
     * Reports every state of the unit that runs a push primitive itself instead of calling the git unit.
     */
    private static void reportSelfPushes(Context context) {
        for (var state : context.states()) {
            if (CompiledInvariants.GIT_UNIT.equals(context.ownerOf(state).orElse(""))) {
                continue;
            }
            if (Context.primitiveId(state).filter(PUSH_PRIMITIVES::contains).isPresent()) {
                context.reportState(InvariantId.INV_FIN_4, state,
                        "the state '%s' pushes itself instead of calling '%s'".formatted(state.id(),
                                CompiledInvariants.GIT_UNIT));
            }
        }
    }

    /**
     * @return the push modes the calls of the git unit in the default unit bind before the pull request, the push
     *         barrier excluded, in declaration order
     */
    private static Set<Optional<CallValue>> prePullRequestModes(Context context) {
        return context.referenceStates().stream()
                .filter(state -> isCommitCall(state) && !PUSH_BARRIER.equals(state.id())
                        && !context.referenceDominates(CREATE_PR, state.id()))
                .map(FinalizeInvariants::pushMode)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * Checks one call of the git unit: a call the default unit has at the same state binds its push mode; a new
     * call lies after the pull request or binds a push mode the default unit binds before it.
     */
    private static void checkCommitCall(Context context, StateNode state,
            Set<Optional<CallValue>> prePullRequestModes) {
        var id = InvariantId.INV_FIN_4;
        var mode = pushMode(state);
        var counterpart = context.referenceState(state.id()).filter(FinalizeInvariants::isCommitCall);
        if (counterpart.isPresent()) {
            var defaultMode = pushMode(counterpart.get());
            if (!defaultMode.equals(mode)) {
                context.reportState(id, state, "the call of '%s' in '%s' binds %s %s, the default unit %s"
                        .formatted(CompiledInvariants.GIT_UNIT, state.id(), PUSH_MODE, describe(mode.orElse(null)),
                                describe(defaultMode.orElse(null))));
            }
        } else if (!afterPullRequest(context, state) && !prePullRequestModes.contains(mode)) {
            context.reportState(id, state, "the new call of '%s' in '%s' may push before the pull request (%s %s)"
                    .formatted(CompiledInvariants.GIT_UNIT, state.id(), PUSH_MODE, describe(mode.orElse(null))));
        }
    }

    private static boolean afterPullRequest(Context context, StateNode state) {
        return context.state(CREATE_PR).isPresent() && context.dominates(CREATE_PR, state);
    }

    private static boolean isCommitCall(StateNode state) {
        return Context.callee(state).filter(CompiledInvariants.GIT_UNIT::equals).isPresent();
    }

    private static Optional<CallValue> pushMode(StateNode state) {
        return state.behavior() instanceof StateBehavior.SubWorkflowCall call
                ? Optional.ofNullable(call.paramBindings().get(PUSH_MODE)) : Optional.empty();
    }

    private static String describe(@Nullable CallValue value) {
        return switch (value) {
            case null -> "unbound";
            case CallValue.EnumValue(var text) -> text;
            case CallValue.IntValue(var number) -> Integer.toString(number);
            case CallValue.EnumList(var values) -> values.toString();
            case CallValue.SlotRef(var name) -> "slot." + name;
        };
    }

    private static void preMergeBarrier(Context context) {
        var id = InvariantId.INV_FIN_5;
        if (!context.requirePresent(id, MERGE_GATE)) {
            return;
        }
        var gate = context.state(MERGE_GATE);
        for (var state : context.states()) {
            var exempt = ARCHIVE_PLAN.equals(state.id()) || MERGE_GATE.equals(state.id());
            if (!exempt && (gate.isEmpty() || !context.dominates(MERGE_GATE, state))) {
                if (!Context.transitionsOn(state, MERGED).isEmpty()) {
                    context.reportState(id, state, "a path reaches the merge in '%s' without passing '%s'"
                            .formatted(state.id(), MERGE_GATE));
                }
                Context.transitionsOn(state, PR_MERGED).forEach(transition -> context.reportTransition(id, state,
                        transition, "a path reaches the observed merge in '%s' without passing '%s'"
                        .formatted(state.id(), MERGE_GATE)));
            }
        }
    }

    private static void cleanupFallbackAndLanding(Context context) {
        var id = InvariantId.INV_FIN_6;
        for (var edge : context.allEdges()) {
            var source = edge.source();
            var transition = edge.transition();
            if (MERGE_OUTCOMES.contains(transition.outcomeName()) && !ARCHIVE_PLAN.equals(source.id())
                    && transition.completions().stream().noneMatch(completion -> BRANCH_CLEANUP
                    .equals(completion.stepId()) && completion.status() == StepCompletionStatus.DONE)) {
                context.reportTransition(id, source, transition, "the outcome '%s' of '%s' does not complete '%s' as done"
                        .formatted(transition.outcomeName(), source.id(), BRANCH_CLEANUP));
            }
            var lateCall = source.behavior() instanceof StateBehavior.SubWorkflowCall
                    && context.ownerOf(source).flatMap(Phase::ofUnit)
                    .filter(phase -> phase == Phase.EXECUTE || phase == Phase.FINALIZE).isPresent();
            if (lateCall && CompiledInvariants.STEPPED_OUT.equals(transition.outcomeName())
                    && !CompiledInvariants.HAND_BACK.equals(transition.targetStateId())
                    && !RemediationInvariants.isFallbackExit(context, transition.targetStateId(),
                    CompiledInvariants.HAND_BACK)) {
                context.reportTransition(id, source, transition, "the call state '%s' routes '%s' to '%s', not to '%s'"
                        .formatted(source.id(), CompiledInvariants.STEPPED_OUT, transition.targetStateId(),
                                CompiledInvariants.HAND_BACK));
            }
            if (DELIVERY_TERMINALS.contains(transition.targetStateId())
                    && !entersThroughArchivePlan(context, source, transition)) {
                context.reportTransition(id, source, transition, "'%s' enters the delivery terminal '%s'; only '%s' may"
                        .formatted(source.id(), transition.targetStateId(), ARCHIVE_PLAN));
            }
        }
        if (completedSteps(context.referenceEdges()).contains(EMIT_LANDING)
                && !completedSteps(context.allEdges()).contains(EMIT_LANDING)) {
            context.reportUnit(id, "the step '%s' is completed by no transition".formatted(EMIT_LANDING));
        }
    }

    /**
     * Decides whether an edge into a delivery terminal passes {@code finalize.archive-plan} (INV-FIN-6). Inside the
     * phase unit the source is {@code finalize.archive-plan} itself. At a phase call site the edge is the phase's
     * return, so the guarantee is checked on the callee terminal the return leaves: every terminal of the callee that
     * reports the returned outcome must be one {@code finalize.archive-plan} reaches or is itself.
     *
     * @param context    the invariants context
     * @param source     the state the edge leaves
     * @param transition the transition into the delivery terminal
     * @return {@code true} when the edge enters the terminal through {@code finalize.archive-plan}
     */
    private static boolean entersThroughArchivePlan(Context context, StateNode source,
            OutcomeTransition transition) {
        return ARCHIVE_PLAN.equals(source.id()) || context.returnsThrough(source, transition, ARCHIVE_PLAN)
                || (!(source.behavior() instanceof StateBehavior.SubWorkflowCall)
                && context.dominates(ARCHIVE_PLAN, source));
    }
}
