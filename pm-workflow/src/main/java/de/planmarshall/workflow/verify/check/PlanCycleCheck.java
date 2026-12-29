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

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.spi.CycleMeasure;
import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.workflow.ast.LinkForm;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.verify.EntityKindRegistry;
import de.planmarshall.workflow.verify.UnitGraph;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.Violation;

/**
 * Rule 11, the plan part: every cycle the engine chains carries a cycle measure, and every other cycle waits for a job,
 * a task, an answer or an act of the operator.
 *
 * @since 0.1
 */
public final class PlanCycleCheck implements RuleCheck {

    private static final Set<VerificationRule> RULES = Set.of(VerificationRule.CYCLE_AWAITED_EVENT);

    private final PrimitiveRegistry registry;

    private final EntityKindRegistry entityKinds;

    /**
     * @param registry    the primitives a unit may name
     * @param entityKinds the registered entity kinds
     */
    public PlanCycleCheck(PrimitiveRegistry registry, EntityKindRegistry entityKinds) {
        this.registry = registry;
        this.entityKinds = entityKinds;
    }

    @Override
    public int specificationRule() {
        return 11;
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
        context.simpleCycles()
                .ifPresent(cycles -> checkCycleAwaitedEvent(context.definition(), cycles, findings));
    }

    /**
     * Rule 11: every engine-chained cycle carries a cycle measure and every other cycle awaits an event. A unit with
     * more simple cycles than {@link UnitGraph#CYCLE_CAP} is refused as a whole by {@link CycleBoundCheck} and not
     * judged here (ADR 045).
     */
    private void checkCycleAwaitedEvent(WorkflowDefinition definition, List<List<String>> cycles,
            Findings findings) {
        var reportedCycles = new HashSet<String>();
        for (var cycle : cycles) {
            var cycleKey = String.join(" -> ", cycle);
            if (!reportedCycles.add(cycleKey)) {
                continue;
            }
            if (isEngineChainedCycle(definition, cycle)) {
                if (!hasCycleMeasure(definition, cycle)) {
                    var firstState = definition.states().get(cycle.getFirst());
                    var location = firstState != null ? firstState.location() : definition.location();
                    findings.add(Violation.builder()
                            .rule(VerificationRule.CYCLE_AWAITED_EVENT)
                            .stateId(cycle.getFirst())
                            .location(location)
                            .message("the engine-chained cycle '%s' has no cycle measure".formatted(cycleKey))
                            .build());
                }
            } else {
                if (!hasAwaitedEvent(definition, cycle)) {
                    var firstState = definition.states().get(cycle.getFirst());
                    var location = firstState != null ? firstState.location() : definition.location();
                    findings.add(Violation.builder()
                            .rule(VerificationRule.CYCLE_AWAITED_EVENT)
                            .stateId(cycle.getFirst())
                            .location(location)
                            .message("the cycle '%s' has no awaited event".formatted(cycleKey))
                            .build());
                }
            }
        }
    }

    private static boolean isEngineChainedCycle(WorkflowDefinition definition, List<String> cycle) {
        for (int i = 0; i < cycle.size() - 1; i++) {
            var state = definition.states().get(cycle.get(i));
            if (state == null) {
                return false;
            }
            if (!(state.behavior() instanceof StateBehavior.AutoStep
                    || state.behavior() instanceof StateBehavior.SubWorkflowCall)) {
                return false;
            }
        }
        return true;
    }

    private boolean hasCycleMeasure(WorkflowDefinition definition, List<String> cycle) {
        for (int i = 0; i < cycle.size() - 1; i++) {
            var state = definition.states().get(cycle.get(i));
            if (state != null && state.behavior() instanceof StateBehavior.AutoStep auto) {
                var primitive = registry.find(auto.primitiveId());
                if (primitive.isPresent() && primitive.get().cycleMeasure() != CycleMeasure.NONE) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean hasAwaitedEvent(WorkflowDefinition definition, List<String> cycle) {
        for (int i = 0; i < cycle.size() - 1; i++) {
            var fromId = cycle.get(i);
            var toId = cycle.get(i + 1);
            if (stepAwaitsEvent(definition, fromId, toId)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Decides whether the edge {@code fromId -> toId} waits for an event (Rule 11b). A {@code job},
     * {@code composite_job} or {@code job llm} state awaits its job or task on every edge. A question state awaits the
     * answer on the edges of its own resolution outcomes only.
     */
    private boolean stepAwaitsEvent(WorkflowDefinition definition, String fromId, String toId) {
        var state = definition.states().get(fromId);
        if (state == null) {
            return false;
        }
        return switch (state.behavior()) {
            case StateBehavior.JobStep _, StateBehavior.ModelJob _ -> true;
            case StateBehavior.QuestionWait question -> question.transitions().stream()
                    .anyMatch(transition -> toId.equals(transition.targetStateId()));
            case StateBehavior.InteractiveLinks _ -> traversedLinkAwaits(definition, state, toId);
            case StateBehavior.AutoStep auto -> registry.find(auto.primitiveId())
                    .map(p -> p.awaitedEvent() != AwaitedEvent.NONE).orElse(false);
            case StateBehavior.SubWorkflowCall _, StateBehavior.TerminalState _ -> false;
        };
    }

    /**
     * Decides whether the edge {@code fromId -> toId} through a declared link of a resting link state waits for an
     * external event. A declared link of an operator wait awaits the operator's act; in a worker unit, whose links a
     * model follows, a {@code submit} link awaits the model and a {@code noop} link its primitive's awaited event.
     */
    private boolean traversedLinkAwaits(WorkflowDefinition definition, StateNode state, String toId) {
        var workerUnit = isWorkerUnit(definition);
        for (var link : UnitGraph.declaredLinks(state.behavior())) {
            boolean traverses = link.transitions().stream().anyMatch(t -> toId.equals(t.targetStateId()));
            if (!traverses) {
                continue;
            }
            if (!workerUnit || link.form() == LinkForm.SUBMIT) {
                return true;
            }
            var primitive = registry.find(Units.primitiveOf(link));
            if (primitive.isPresent() && primitive.get().awaitedEvent() != AwaitedEvent.NONE) {
                return true;
            }
        }
        return false;
    }

    private boolean isWorkerUnit(WorkflowDefinition definition) {
        return PlanVocabulary.isWorkerUnit(definition, entityKinds);
    }
}
