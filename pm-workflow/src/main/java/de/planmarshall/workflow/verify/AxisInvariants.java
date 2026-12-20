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

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.planmarshall.workflow.ast.LinkAction;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.verify.CompiledInvariants.Check;
import de.planmarshall.workflow.verify.CompiledInvariants.Context;
import lombok.experimental.UtilityClass;

/**
 * The invariant of the plan behaviour axes' variants, {@code INV-AXIS-1} (PM-IMPL-5, PM-WF-25).
 * <p>
 * A variant takes over only the part of the process its axis names and keeps every invariant of that part:
 * <ul>
 * <li>a landing variant lands only through {@code git.commit_and_push} (a default that calls it keeps every such call;
 * one that makes no commit, such as {@code landing.files}, adds none), runs in the {@code finalize.} state namespace,
 * runs after every check and review of the finalize phase (no step of the finalize roster below order 11 is
 * completed), and never runs a commit or push primitive itself;</li>
 * <li>a method variant declares its order within its bounds and only orders the plan's implementing and testing tasks:
 * every non-terminal state of the default variant remains, it adds no job, question-wait or call state and no step
 * completion, and never runs a commit or push primitive;</li>
 * <li>an asking variant declares its wait, review and merge choices within their bounds, keeps every operator wait of
 * the default variant an operator wait, adds no job, call or step-completion state (operator waits at the named points
 * are its purpose), and never runs a commit or push primitive.</li>
 * </ul>
 * The variant name must be a member of the axis's closed list ({@link AxisVariants}); an axis's variants are a closed
 * list, a variant is changed, never added. Every variant also satisfies its axis's declaration schema
 * ({@link DeclarationBounds}).
 *
 * @since 0.1
 */
@UtilityClass
final class AxisInvariants {

    /** The first order of the landing band of the finalize phase (the Settle band ends at 10). */
    private static final int LANDING_FIRST_ORDER = 11;

    /** The prefix of the states of a landing variant (composed into the finalize phase). */
    private static final String FINALIZE_PREFIX = "finalize.";

    /** The primitives that commit or push, which only {@code git.commit_and_push} may run. */
    private static final Set<String> COMMIT_PRIMITIVES = commitPrimitives();

    private static Set<String> commitPrimitives() {
        var primitives = new LinkedHashSet<String>();
        primitives.add(ExecuteInvariants.COMMIT_PRIMITIVE);
        primitives.addAll(FinalizeInvariants.PUSH_PRIMITIVES);
        return Set.copyOf(primitives);
    }

    static Map<InvariantId, Check> checks() {
        return Map.of(InvariantId.INV_AXIS_1, AxisInvariants::axis);
    }

    private static void axis(Context context) {
        var id = InvariantId.INV_AXIS_1;
        var unit = context.unit();
        var axis = AxisVariants.axisOf(unit.id());
        if (axis.isEmpty()) {
            context.reportUnit(id, "the unit '%s' is no variant of a closed plan behaviour axis list".formatted(
                    unit.id()));
            return;
        }
        context.found().addAll(CompiledInvariants.declarationViolations(id, unit));
        for (var referenceState : context.referenceOwnStates()) {
            if (!Context.isTerminal(referenceState) && context.ownState(referenceState.id()).isEmpty()) {
                context.reportUnit(id, "the state '%s' of the default variant is missing".formatted(
                        referenceState.id()));
            }
            if (referenceState.behavior() instanceof StateBehavior.QuestionWait) {
                context.ownState(referenceState.id()).filter(counterpart ->
                                !(counterpart.behavior() instanceof StateBehavior.QuestionWait))
                        .ifPresent(counterpart -> context.reportState(id, counterpart,
                                "the operator wait '%s' of the default variant is no operator wait".formatted(
                                        referenceState.id())));
            }
            if (referenceState.behavior() instanceof StateBehavior.InteractiveLinks) {
                context.ownState(referenceState.id()).filter(counterpart ->
                                !(counterpart.behavior() instanceof StateBehavior.InteractiveLinks))
                        .ifPresent(counterpart -> context.reportState(id, counterpart,
                                "the operator surface '%s' of the default variant is no operator surface".formatted(
                                        referenceState.id())));
            }
        }
        for (var state : context.states()) {
            primitiveIds(state).stream().filter(COMMIT_PRIMITIVES::contains)
                    .findFirst().ifPresent(primitive -> context.reportState(id, state,
                            "the variant state '%s' runs '%s' itself instead of calling '%s'".formatted(state.id(),
                                    primitive, CompiledInvariants.GIT_UNIT)));
        }
        switch (axis.get()) {
            case AxisVariants.LANDING -> landing(context, id);
            case AxisVariants.METHOD -> orderingOnly(context, id, "method", true);
            case AxisVariants.ASKING -> orderingOnly(context, id, "asking", false);
            default -> {
                // AxisVariants has exactly the three axes above
            }
        }
    }

    private static void landing(Context context, InvariantId id) {
        var referenceGitCalls = gitCallStates(context.referenceOwnStates());
        for (var state : context.ownStates()) {
            if (gitCallStates(List.of(state)).isEmpty()) {
                continue;
            }
            var referenceState = context.referenceOwnState(state.id());
            if (referenceState.isEmpty() || gitCallStates(List.of(referenceState.get())).isEmpty()) {
                context.reportState(id, state,
                        "the state '%s' adds a call of '%s' its default variant does not have"
                                .formatted(state.id(), CompiledInvariants.GIT_UNIT));
            }
        }
        for (var referenceState : referenceGitCalls) {
            var counterpart = context.ownState(referenceState.id());
            if (counterpart.isEmpty()) {
                continue;
            }
            if (gitCallStates(List.of(counterpart.get())).isEmpty()) {
                context.reportState(id, counterpart.get(),
                        "the state '%s' no longer calls '%s'; a landing variant lands only through it"
                                .formatted(referenceState.id(), CompiledInvariants.GIT_UNIT));
            }
        }
        for (var state : context.ownStates()) {
            if (!state.id().startsWith(FINALIZE_PREFIX)) {
                context.reportState(id, state, "the landing variant state '%s' is outside the finalize namespace"
                        .formatted(state.id()));
            }
            for (var transition : Context.transitions(state)) {
                for (var completion : transition.completions()) {
                    var step = context.defaultRoster().stream()
                            .filter(descriptor -> descriptor.name().equals(completion.stepId())).findFirst();
                    if (step.isPresent() && step.get().order() < LANDING_FIRST_ORDER) {
                        context.reportTransition(id, state, transition,
                                "the landing variant completes the step '%s' at order %d, before every check and"
                                        .formatted(step.get().name(), step.get().order())
                                        + " review of the finalize phase");
                    }
                }
            }
        }
    }

    private static List<StateNode> gitCallStates(java.util.Collection<StateNode> states) {
        return states.stream().filter(state -> Context.callee(state)
                .filter(CompiledInvariants.GIT_UNIT::equals).isPresent()).toList();
    }

    private static List<String> primitiveIds(StateNode state) {
        var primitives = new ArrayList<String>();
        Context.primitiveId(state).ifPresent(primitives::add);
        if (state.behavior() instanceof StateBehavior.InteractiveLinks links) {
            for (var link : links.links()) {
                if (link.action() instanceof LinkAction.ExecutePrimitive(var primitiveId)) {
                    primitives.add(primitiveId);
                }
            }
        }
        return primitives;
    }

    private static void orderingOnly(Context context, InvariantId id, String axisName, boolean method) {
        for (var state : context.ownStates()) {
            var allowed = switch (state.behavior()) {
                case StateBehavior.AutoStep _ -> true;
                case StateBehavior.TerminalState _ -> true;
                case StateBehavior.QuestionWait _ -> !method;
                case StateBehavior.InteractiveLinks _ -> false;
                case StateBehavior.JobStep _, StateBehavior.ModelJob _, StateBehavior.SubWorkflowCall _ -> false;
            };
            if (!allowed) {
                context.reportState(id, state, "the %s variant state '%s' runs '%s', outside ordering and operator"
                        .formatted(axisName, state.id(), state.behavior().getClass().getSimpleName()));
            }
            Context.transitions(state).stream().filter(transition -> !transition.completions().isEmpty())
                    .forEach(transition -> context.reportTransition(id, state, transition,
                            "the %s variant state '%s' completes a step; the variant skips no gate, barrier or review"
                                    .formatted(axisName, state.id())));
        }
    }
}
