/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify.check;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.CycleMeasure;
import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.StepCompletion;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.ast.WorkflowScope;
import de.planmarshall.workflow.verify.CompiledInvariants;
import de.planmarshall.workflow.verify.EntityKindRegistry;
import de.planmarshall.workflow.verify.UnitGraph;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.Violation;
import de.planmarshall.workflow.verify.WorkflowCatalog;

/**
 * Rule 9, the plan part: every completion is admitted by the class of the outcome it is declared on, every firing
 * completes each of its steps exactly once on every path, and every cycle measure sits where the specification admits
 * it.
 * <p>
 * The firings of a unit are judged one step at a time: a firing of a step ends at the next opening of the same step,
 * at {@code finalize.merge-gate} or at a terminal state, and passes the opening of another step without ending, so a
 * step completed again after another step's opening is completed twice in one firing (ADR 021). The cycle measures
 * {@code STEP_LIST} and {@code ARCHIVE_STEPS} are checked as the specification states them (ADR 022).
 *
 * @since 0.1
 */
public final class PlanStepCompletionCheck implements RuleCheck {

    private static final Set<VerificationRule> RULES = Set.of(VerificationRule.STEP_COMPLETION);

    private final PrimitiveRegistry registry;

    private final OutcomeClasses classes;

    /**
     * @param registry    the primitives a unit may name
     * @param entityKinds the registered entity kinds
     * @param catalog     the registered sub-workflow catalog
     */
    public PlanStepCompletionCheck(PrimitiveRegistry registry, EntityKindRegistry entityKinds, WorkflowCatalog catalog) {
        this.registry = registry;
        this.classes = new OutcomeClasses(registry, entityKinds, catalog);
    }

    @Override
    public int specificationRule() {
        return 9;
    }

    @Override
    public CheckPart part() {
        return CheckPart.PLAN;
    }

    @Override
    public Set<VerificationRule> rules() {
        return RULES;
    }

    @Override
    public void check(CheckContext context, Findings findings) {
        checkStepCompletion(context.definition(), context.graph(), findings);
    }

    /**
     * Rule 9: every completion is admitted by the class of the outcome it is declared on, every firing completes each
     * of its steps exactly once on every path, and every cycle measure sits where the specification admits it.
     */
    private void checkStepCompletion(WorkflowDefinition definition, UnitGraph graph, Findings findings) {
        var outcomeClasses = new HashMap<OutcomeTransition, Optional<OutcomeClass>>();
        for (var state : definition.states().values()) {
            for (var transition : UnitGraph.allTransitions(state.behavior())) {
                var outcomeClass = classes.outcomeClassOf(definition, state, transition);
                outcomeClasses.put(transition, outcomeClass);
                var seenStepsOnTransition = new HashSet<String>();
                for (var completion : transition.completions()) {
                    if (!seenStepsOnTransition.add(completion.stepId())) {
                        findings.add(Violation.builder()
                                .rule(VerificationRule.STEP_COMPLETION)
                                .stateId(state.id())
                                .location(completion.location())
                                .message("the step '%s' is completed twice on the same transition"
                                        .formatted(completion.stepId()))
                                .build());
                    }
                    checkCompletionAdmission(state, transition, completion, outcomeClass.orElse(null), findings);
                }
            }
        }
        for (var state : definition.states().values()) {
            checkStateCycleMeasures(definition, graph, state, outcomeClasses, findings);
        }
        checkFirings(definition, graph, outcomeClasses, findings);
    }

    /**
     * Checks that the class of the outcome admits the status a completion settles the step with (Rule 9, "Class
     * admits the completion"). An outcome whose class cannot be established is refused by {@link OutcomeClassCheck}.
     */
    private static void checkCompletionAdmission(StateNode state, OutcomeTransition transition,
            StepCompletion completion, @Nullable OutcomeClass outcomeClass, Findings findings) {
        var stepId = completion.stepId();
        if (outcomeClass == null) {
            // the general part refuses it: an outcome whose class cannot be established admits no completion
            return;
        }
        var detail = switch (completion.status()) {
            case DONE -> outcomeClass == OutcomeClass.SUCCESS ? null
                    : "is completed as done on an outcome of class %s, which is not SUCCESS".formatted(outcomeClass);
            // Whether a lost or infeasible route is the declared conservative route of an optional step is not
            // checked: the AST declares no optional step and no conservative route (ADR 002, named seam).
            case SKIPPED -> outcomeClass == OutcomeClass.SUCCESS || outcomeClass == OutcomeClass.SKIP
                    || (outcomeClass == OutcomeClass.INDETERMINATE
                    && UnitGraph.LOST_OUTCOME.equals(transition.outcomeName()))
                    || (outcomeClass == OutcomeClass.FAILURE && "infeasible".equals(transition.outcomeName()))
                    ? null : "is completed as skipped on an outcome of class %s".formatted(outcomeClass);
            case FAILED -> outcomeClass != OutcomeClass.UNSETTLED && outcomeClass != OutcomeClass.STEPPED_OUT ? null
                    : "is completed as failed on an outcome of class %s".formatted(outcomeClass);
            case WAIVED -> isRemediationWaiver(state, transition) && outcomeClass == OutcomeClass.SUCCESS ? null
                    : "is completed as waived on a transition that is not the 'waived' outcome of a call to a"
                    + " remediation unit";
        };
        if (detail != null) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.STEP_COMPLETION)
                    .stateId(state.id())
                    .location(completion.location())
                    .message("the step '%s' %s".formatted(stepId, detail))
                    .build());
        }
    }

    private static boolean isRemediationWaiver(StateNode state, OutcomeTransition transition) {
        return state.behavior() instanceof StateBehavior.SubWorkflowCall call
                && call.subWorkflowId().startsWith(PlanVocabulary.REMEDIATION_UNIT_PREFIX)
                && "waived".equals(transition.outcomeName());
    }

    /**
     * Checks every firing of the unit (Rule 9, "Once per firing"), one step at a time. A firing opens at an opening:
     * the start state, a named region entry state, or a link target of a {@link CycleMeasure#STEP_LIST} hub. An
     * opening begins the steps completed on a path from it before another opening is reached, but for a step
     * completed on a transition into it from outside that reach, which the opening follows rather than begins; a step
     * completed on a loop-back into the opening from inside the reach stays begun. A firing of a step ends at the
     * next opening of the same step once the step is completed (a re-entry into one of its openings while it is open
     * continues the firing), at {@link PlanVocabulary#MERGE_GATE}, or at a terminal state; it passes the opening of another step
     * without ending. Every such path completes the step exactly once. A path ends early, without judgement, on an
     * outcome of class {@code UNSETTLED} or {@code STEPPED_OUT}; entering one of {@link PlanVocabulary#IMPLICIT_FAILED_STATES}
     * completes the open step as {@code failed} (ADR 021).
     */
    private void checkFirings(WorkflowDefinition definition, UnitGraph graph,
            Map<OutcomeTransition, Optional<OutcomeClass>> outcomeClasses, Findings findings) {
        var openings = openingsOf(definition);
        var stepsByOpening = new LinkedHashMap<String, Set<String>>();
        for (var opening : openings) {
            stepsByOpening.put(opening, stepsBegunAt(definition, graph, openings, opening, outcomeClasses));
        }
        var reported = new HashSet<Violation>();
        stepsByOpening.forEach((opening, steps) -> steps.forEach(stepId -> {
            var openingsOfStep = new HashSet<String>();
            stepsByOpening.forEach((candidate, begun) -> {
                if (begun.contains(stepId)) {
                    openingsOfStep.add(candidate);
                }
            });
            walkFiring(definition, openingsOfStep, opening, stepId, outcomeClasses, reported);
        }));
        reported.stream()
                .sorted(Comparator.comparing((Violation violation) -> violation.location().line())
                        .thenComparing(Violation::message))
                .forEach(findings::add);
    }

    /**
     * @return the steps an opening begins: those completed on a path from it before another opening is reached, less
     *         every step completed on a transition into it from a state outside that reach; a completion on a
     *         loop-back from inside the reach into the opening settles a firing of the opening itself and keeps the
     *         step
     */
    private static Set<String> stepsBegunAt(WorkflowDefinition definition, UnitGraph graph, Set<String> openings,
            String opening, Map<OutcomeTransition, Optional<OutcomeClass>> outcomeClasses) {
        var reach = firingReach(definition, openings, opening, outcomeClasses);
        var steps = stepsCompletedIn(definition, reach);
        for (var source : graph.predecessors(opening)) {
            var sourceState = definition.states().get(source);
            if (sourceState == null || reach.contains(source)) {
                continue;
            }
            UnitGraph.allTransitions(sourceState.behavior()).stream()
                    .filter(transition -> opening.equals(transition.targetStateId()))
                    .flatMap(transition -> transition.completions().stream())
                    .forEach(completion -> steps.remove(completion.stepId()));
        }
        return steps;
    }

    private Set<String> openingsOf(WorkflowDefinition definition) {
        var openings = new LinkedHashSet<>(definition.startingStates());
        definition.states().keySet().stream().filter(PlanVocabulary.REGION_ENTRY_STATES::contains).forEach(openings::add);
        for (var state : definition.states().values()) {
            if (cycleMeasureOf(state) == CycleMeasure.STEP_LIST) {
                for (var transition : UnitGraph.allTransitions(state.behavior())) {
                    var target = definition.states().get(transition.targetStateId());
                    if (target != null && !Units.isTerminal(target) && !PlanVocabulary.MERGE_GATE.equals(target.id())
                            && !PlanVocabulary.IMPLICIT_FAILED_STATES.contains(target.id())) {
                        openings.add(target.id());
                    }
                }
            }
        }
        return openings;
    }

    /**
     * @return the states a path from the opening reaches before it ends or another opening is reached, the opening
     *         included
     */
    private static Set<String> firingReach(WorkflowDefinition definition, Set<String> openings, String opening,
            Map<OutcomeTransition, Optional<OutcomeClass>> outcomeClasses) {
        var seen = new LinkedHashSet<>(Set.of(opening));
        var queue = new ArrayDeque<>(List.of(opening));
        while (!queue.isEmpty()) {
            var state = definition.states().get(queue.poll());
            if (state == null) {
                continue;
            }
            for (var transition : UnitGraph.allTransitions(state.behavior())) {
                var target = transition.targetStateId();
                var targetState = definition.states().get(target);
                boolean ends = endsEarly(transition, outcomeClasses) || PlanVocabulary.IMPLICIT_FAILED_STATES.contains(target)
                        || PlanVocabulary.MERGE_GATE.equals(target) || targetState == null || Units.isTerminal(targetState)
                        || (openings.contains(target) && !target.equals(opening));
                if (!ends && seen.add(target)) {
                    queue.add(target);
                }
            }
        }
        return seen;
    }

    /** @return the steps completed on a transition that leaves one of the states */
    private static Set<String> stepsCompletedIn(WorkflowDefinition definition, Set<String> stateIds) {
        var steps = new LinkedHashSet<String>();
        stateIds.stream().map(definition.states()::get).filter(Objects::nonNull)
                .flatMap(state -> UnitGraph.allTransitions(state.behavior()).stream())
                .flatMap(transition -> transition.completions().stream())
                .forEach(completion -> steps.add(completion.stepId()));
        return steps;
    }

    /** A position of a firing path: the state reached and whether the step has been completed on the way. */
    private record FiringPosition(String stateId, boolean completed) {
    }

    /**
     * Walks every path of a firing of one step from its opening and reports a second completion, a path that ends
     * without one, and a completion on the transition into an implicit-failed state.
     *
     * @param openingsOfStep the openings that begin the step; entering one ends the path once the step is completed
     */
    private void walkFiring(WorkflowDefinition definition, Set<String> openingsOfStep, String opening, String stepId,
            Map<OutcomeTransition, Optional<OutcomeClass>> outcomeClasses, Set<Violation> reported) {
        var start = new FiringPosition(opening, false);
        var seen = new HashSet<>(Set.of(start));
        var stack = new ArrayDeque<>(List.of(start));
        while (!stack.isEmpty()) {
            var position = stack.pop();
            var state = definition.states().get(position.stateId());
            if (state == null) {
                continue;
            }
            for (var transition : UnitGraph.allTransitions(state.behavior())) {
                var completion = transition.completions().stream()
                        .filter(candidate -> candidate.stepId().equals(stepId)).findFirst();
                if (completion.isPresent() && position.completed()) {
                    reported.add(Violation.builder()
                            .rule(VerificationRule.STEP_COMPLETION)
                            .stateId(state.id())
                            .location(completion.get().location())
                            .message("the step '%s' is completed twice in one firing from '%s'"
                                    .formatted(stepId, opening))
                            .build());
                    continue;
                }
                var completed = position.completed() || completion.isPresent();
                var target = transition.targetStateId();
                if (endsEarly(transition, outcomeClasses)) {
                    continue;
                }
                if (PlanVocabulary.IMPLICIT_FAILED_STATES.contains(target)) {
                    if (completion.isPresent()) {
                        reported.add(Violation.builder()
                                .rule(VerificationRule.STEP_COMPLETION)
                                .stateId(state.id())
                                .location(completion.get().location())
                                .message("the step '%s' is completed on the transition into '%s', whose entry records the open firing as failed"
                                        .formatted(stepId, target))
                                .build());
                    }
                    continue;
                }
                var targetState = definition.states().get(target);
                // The next opening of the same step ends the firing once the step is completed; entering it while
                // the step is open continues the firing, and the opening of another step does not end it.
                boolean ends = PlanVocabulary.MERGE_GATE.equals(target) || (targetState != null && Units.isTerminal(targetState))
                        || (completed && openingsOfStep.contains(target));
                if (ends) {
                    if (!completed) {
                        reported.add(Violation.builder()
                                .rule(VerificationRule.STEP_COMPLETION)
                                .stateId(state.id())
                                .location(transition.location())
                                .message("the step '%s' is not completed on a firing path from '%s' that ends with the outcome '%s' into '%s'"
                                        .formatted(stepId, opening, transition.outcomeName(), target))
                                .build());
                    }
                } else if (targetState != null) {
                    var next = new FiringPosition(target, completed);
                    if (seen.add(next)) {
                        stack.push(next);
                    }
                }
            }
        }
    }

    private static boolean endsEarly(OutcomeTransition transition,
            Map<OutcomeTransition, Optional<OutcomeClass>> outcomeClasses) {
        return outcomeClasses.getOrDefault(transition, Optional.empty())
                .filter(outcomeClass -> outcomeClass == OutcomeClass.UNSETTLED
                        || outcomeClass == OutcomeClass.STEPPED_OUT)
                .isPresent();
    }

    private CycleMeasure cycleMeasureOf(StateNode state) {
        return primitiveOfState(state).map(Primitive::cycleMeasure).orElse(CycleMeasure.NONE);
    }

    private Optional<Primitive<?, ?>> primitiveOfState(StateNode state) {
        return switch (state.behavior()) {
            case StateBehavior.AutoStep auto -> registry.find(auto.primitiveId());
            case StateBehavior.JobStep job -> registry.find(job.primitiveId());
            case StateBehavior.ModelJob _, StateBehavior.QuestionWait _, StateBehavior.InteractiveLinks _,
                StateBehavior.SubWorkflowCall _, StateBehavior.TerminalState _ -> Optional.empty();
        };
    }

    /**
     * Checks where a primitive's cycle measure may sit (Rule 9, "Cycle measures"), naming no state id: a
     * {@code STEP_LIST} hub belongs to a unit with a step list (a unit that completes steps), and every pass of it
     * settles exactly one step; an {@code ARCHIVE_STEPS} state belongs to an epic unit, with an archive path from it
     * to a terminal state that commits and lands (ADR 022); the transition of the exhaustion outcome of an
     * {@code ATTEMPT_CAP} primitive leaves every cycle through the state (that the outcome exists and has the class
     * {@code FAILURE} is refused at registration by {@code PrimitiveRegistry}).
     */
    private void checkStateCycleMeasures(WorkflowDefinition definition, UnitGraph graph, StateNode state,
            Map<OutcomeTransition, Optional<OutcomeClass>> outcomeClasses, Findings findings) {
        var primitiveOpt = primitiveOfState(state);
        if (primitiveOpt.isEmpty()) {
            return;
        }
        var primitive = primitiveOpt.get();
        switch (primitive.cycleMeasure()) {
            case STEP_LIST -> {
                if (!hasStepList(definition)) {
                    findings.add(Violation.builder()
                            .rule(VerificationRule.STEP_COMPLETION)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the cycle measure STEP_LIST of the state '%s' is admitted only on the dispatch hub of a unit with a step list, but the unit '%s' completes no step"
                                    .formatted(state.id(), definition.id()))
                            .build());
                } else {
                    checkStepListPasses(definition, state, outcomeClasses, findings);
                }
            }
            case ARCHIVE_STEPS -> {
                if (definition.scope() != WorkflowScope.EPIC) {
                    findings.add(Violation.builder()
                            .rule(VerificationRule.STEP_COMPLETION)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the cycle measure ARCHIVE_STEPS of the state '%s' is admitted only in an epic unit, but the unit has scope %s"
                                    .formatted(state.id(), definition.scope()))
                            .build());
                } else if (!reachesTerminal(definition, graph, state)) {
                    findings.add(Violation.builder()
                            .rule(VerificationRule.STEP_COMPLETION)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the cycle measure ARCHIVE_STEPS of the state '%s' is admitted only on the archive path, but no path leads from it to a terminal state"
                                    .formatted(state.id()))
                            .build());
                } else {
                    checkArchiveCommitAndLand(definition, graph, state, findings);
                }
            }
            case ATTEMPT_CAP -> checkAttemptCap(graph, state, primitive, findings);
            case NONE -> {
                // no measure, nothing to place
            }
        }
    }

    private void checkAttemptCap(UnitGraph graph, StateNode state, Primitive<?, ?> primitive,
            Findings findings) {
        // PrimitiveRegistry refuses to register an ATTEMPT_CAP primitive without an exhaustion outcome among its
        // outcomes of class FAILURE (ATTEMPT_CAP_WITHOUT_FAILURE_EXHAUSTION), so a registered primitive always has
        // one; a primitive that has none is still refused here rather than passed.
        var exhaustionOpt = primitive.exhaustionOutcome();
        if (exhaustionOpt.isEmpty()) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.STEP_COMPLETION)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the primitive '%s' of the state '%s' declares the cycle measure ATTEMPT_CAP but no exhaustion outcome"
                            .formatted(primitive.id(), state.id()))
                    .build());
            return;
        }
        var exhaustion = exhaustionOpt.get();
        for (var transition : UnitGraph.allTransitions(state.behavior())) {
            if (exhaustion.equals(transition.outcomeName())
                    && graph.forwardClosure(Set.of(transition.targetStateId())).contains(state.id())) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.STEP_COMPLETION)
                        .stateId(state.id())
                        .location(transition.location())
                        .message("the exhaustion transition '%s' of the attempt cap of the state '%s' does not leave the cycle"
                                .formatted(exhaustion, state.id()))
                        .build());
            }
        }
    }

    /**
     * A position of a pass of a dispatch hub: the state reached, the distinct steps settled on the way (at most two)
     * and the first of them completed a second time on the way ({@code null} while none is).
     */
    private record PassPosition(String stateId, Set<String> settled, @Nullable String repeated) {
    }

    /**
     * What the passes that leave a dispatch hub with one transition settle: the number of distinct steps of each pass
     * (at most two) and, per path, the first step that path completes a second time.
     */
    private record PassSettlements(Set<Integer> distinctCounts, Set<String> repeatedSteps) {
    }

    /**
     * Rule 9, {@code STEP_LIST}: every pass of the dispatch hub fires and settles exactly one completion of one step.
     * A pass is a path that leaves the hub on one of its outcomes and returns to it; a path that enters a terminal
     * state, {@link PlanVocabulary#MERGE_GATE} or an implicit-failed state leaves the step list instead, and one that ends early on
     * an {@code UNSETTLED} or {@code STEPPED_OUT} outcome hands its step back. Each outcome of the hub with a pass that
     * settles no step, or more than one distinct step, is refused at its transition, and so is a pass of it that
     * completes a step more than once: the first step a path of the pass completes a second time is named as
     * completed twice, whether or not the firing check also refuses the second completion (ADR 022). A pass that
     * repeats two steps names the first only; it is refused as settling more than one distinct step as well.
     */
    private static void checkStepListPasses(WorkflowDefinition definition, StateNode hub,
            Map<OutcomeTransition, Optional<OutcomeClass>> outcomeClasses, Findings findings) {
        for (var start : UnitGraph.allTransitions(hub.behavior())) {
            var settlements = passSettlements(definition, hub.id(), start, outcomeClasses);
            if (settlements.distinctCounts().contains(0)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.STEP_COMPLETION)
                        .stateId(hub.id())
                        .location(start.location())
                        .message("the cycle measure STEP_LIST of the state '%s' requires every pass to settle one step, but a pass that leaves it with the outcome '%s' settles none"
                                .formatted(hub.id(), start.outcomeName()))
                        .build());
            }
            if (settlements.distinctCounts().contains(2)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.STEP_COMPLETION)
                        .stateId(hub.id())
                        .location(start.location())
                        .message("the cycle measure STEP_LIST of the state '%s' requires every pass to settle one step, but a pass that leaves it with the outcome '%s' settles more than one"
                                .formatted(hub.id(), start.outcomeName()))
                        .build());
            }
            for (var stepId : settlements.repeatedSteps()) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.STEP_COMPLETION)
                        .stateId(hub.id())
                        .location(start.location())
                        .message("the cycle measure STEP_LIST of the state '%s' requires every pass to settle one step once, but a pass that leaves it with the outcome '%s' completes the step '%s' twice"
                                .formatted(hub.id(), start.outcomeName(), stepId))
                        .build());
            }
        }
    }

    /**
     * @return the number of distinct steps settled, at most two, on each pass that leaves the hub with the transition
     *         and returns to it, and the first step each such path completes a second time, in name order; both empty when
     *         no path of it returns
     */
    private static PassSettlements passSettlements(WorkflowDefinition definition, String hubId,
            OutcomeTransition start, Map<OutcomeTransition, Optional<OutcomeClass>> outcomeClasses) {
        var settlements = new PassSettlements(new HashSet<>(), new TreeSet<>());
        var seen = new HashSet<PassPosition>();
        var stack = new ArrayDeque<PassPosition>();
        advancePass(definition, hubId, start, new PassPosition(hubId, Set.of(), null), outcomeClasses, settlements,
                seen, stack);
        while (!stack.isEmpty()) {
            var position = stack.pop();
            var state = definition.states().get(position.stateId());
            for (var transition : UnitGraph.allTransitions(state.behavior())) {
                advancePass(definition, hubId, transition, position, outcomeClasses, settlements, seen, stack);
            }
        }
        return settlements;
    }

    private static void advancePass(WorkflowDefinition definition, String hubId, OutcomeTransition transition,
            PassPosition before, Map<OutcomeTransition, Optional<OutcomeClass>> outcomeClasses,
            PassSettlements settlements, Set<PassPosition> seen, ArrayDeque<PassPosition> stack) {
        if (endsEarly(transition, outcomeClasses)) {
            return;
        }
        var settledSteps = new LinkedHashSet<>(before.settled());
        var repeated = before.repeated();
        for (var completion : transition.completions()) {
            var stepId = completion.stepId();
            if (settledSteps.contains(stepId)) {
                if (repeated == null) {
                    repeated = stepId;
                }
            } else if (settledSteps.size() < 2) {
                settledSteps.add(stepId);
            }
        }
        var settled = Set.copyOf(settledSteps);
        var target = transition.targetStateId();
        if (hubId.equals(target)) {
            settlements.distinctCounts().add(settled.size());
            if (repeated != null) {
                settlements.repeatedSteps().add(repeated);
            }
            return;
        }
        var targetState = definition.states().get(target);
        if (targetState == null || Units.isTerminal(targetState) || PlanVocabulary.MERGE_GATE.equals(target)
                || PlanVocabulary.IMPLICIT_FAILED_STATES.contains(target)) {
            return;
        }
        var next = new PassPosition(target, settled, repeated);
        if (seen.add(next)) {
            stack.push(next);
        }
    }

    /**
     * Rule 9, {@code ARCHIVE_STEPS}: the archive path of the state commits and lands before it ends in the terminal
     * (the remaining archive steps commit, land, archived). A cycle through the state passes a call of the commit
     * sub-workflow {@code git.commit_and_push}, and a cycle through it passes a {@code job} or {@code composite_job}
     * state, the landing; each part that is missing is refused at the state (ADR 022).
     */
    private static void checkArchiveCommitAndLand(WorkflowDefinition definition, UnitGraph graph, StateNode state,
            Findings findings) {
        var onCycle = new LinkedHashSet<>(graph.forwardClosure(graph.successors(state.id())));
        onCycle.retainAll(graph.backwardClosure(Set.of(state.id())));
        var cycleStates = onCycle.stream().map(definition.states()::get).filter(Objects::nonNull).toList();
        var commits = cycleStates.stream().anyMatch(candidate -> candidate.behavior()
                instanceof StateBehavior.SubWorkflowCall call && CompiledInvariants.GIT_UNIT.equals(call.subWorkflowId()));
        var lands = cycleStates.stream().anyMatch(candidate -> candidate.behavior() instanceof StateBehavior.JobStep);
        if (!commits) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.STEP_COMPLETION)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the cycle measure ARCHIVE_STEPS of the state '%s' is admitted only on an archive path that commits, but no cycle through it passes a call of '%s'"
                            .formatted(state.id(), CompiledInvariants.GIT_UNIT))
                    .build());
        }
        if (!lands) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.STEP_COMPLETION)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the cycle measure ARCHIVE_STEPS of the state '%s' is admitted only on an archive path that lands, but no cycle through it passes a job state"
                            .formatted(state.id()))
                    .build());
        }
    }

    private static boolean hasStepList(WorkflowDefinition definition) {
        return definition.states().values().stream()
                .flatMap(state -> UnitGraph.allTransitions(state.behavior()).stream())
                .anyMatch(transition -> !transition.completions().isEmpty());
    }

    private static boolean reachesTerminal(WorkflowDefinition definition, UnitGraph graph, StateNode state) {
        return graph.forwardClosure(Set.of(state.id())).stream()
                .map(definition.states()::get)
                .anyMatch(reached -> reached != null && Units.isTerminal(reached));
    }
}
