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

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.UnitType;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.ast.WorkflowScope;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.Violation;
import de.planmarshall.workflow.verify.WorkflowCatalog;

/**
 * Rule 6, the plan part: the scope, the entries and the exits of a unit fit the row of its type in the Unit Types
 * table, a plan routes into no recipe, and the {@code stepped_out} route of a call leads to the phase's fallback, to a
 * resting state, or to a state that continues the step-out, the budget re-check of a remediation unit included.
 *
 * @since 0.1
 */
public final class PlanCallContractCheck implements RuleCheck {

    private static final Set<VerificationRule> RULES = Set.of(VerificationRule.TYPE_FITS,
            VerificationRule.SUBWORKFLOW_CALL_CONTRACT);

    private final WorkflowCatalog catalog;

    /**
     * @param catalog the registered sub-workflow catalog
     */
    public PlanCallContractCheck(WorkflowCatalog catalog) {
        this.catalog = catalog;
    }

    @Override
    public int specificationRule() {
        return 6;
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
        var definition = context.definition();
        checkTypeFits(definition, findings);
        checkCallTargets(definition, findings);
    }

    /**
     * Interface rule 6: the scope of the unit and the presence of its entries and exits match the row of its type in
     * the Unit Types table. A {@code system} unit is started (scope {@code workspace}, {@code machine} or
     * {@code entity}, no entries, no exits) or called (scope {@code subworkflow}, entries and exits); the adjudication
     * unit is the {@code subworkflow} without entries, a landing variant the one without exits.
     */
    private static void checkTypeFits(WorkflowDefinition definition, Findings findings) {
        var type = definition.frontmatter().type();
        var scope = definition.scope();
        var hasEntries = !Units.declaredEntries(definition).isEmpty();
        var hasExits = !Units.declaredExits(definition).isEmpty();
        var row = switch (type) {
            case WORKFLOW -> new TypeRow(EnumSet.of(WorkflowScope.PLAN, WorkflowScope.EPIC), false, false);
            case RECIPE, INSTANCE -> new TypeRow(EnumSet.of(WorkflowScope.PLAN), false, false);
            case SUBWORKFLOW -> new TypeRow(EnumSet.of(WorkflowScope.SUBWORKFLOW),
                    !PlanVocabulary.ADJUDICATION_UNIT.equals(definition.id()), !PlanVocabulary.isLandingVariant(definition));
            case SYSTEM -> scope == WorkflowScope.SUBWORKFLOW
                    ? new TypeRow(EnumSet.of(WorkflowScope.SUBWORKFLOW), true, true)
                    : new TypeRow(EnumSet.of(WorkflowScope.WORKSPACE, WorkflowScope.MACHINE, WorkflowScope.ENTITY),
                    false, false);
            case TASK -> new TypeRow(EnumSet.of(WorkflowScope.SUBWORKFLOW, WorkflowScope.ENTITY), false, true);
        };
        var location = definition.frontmatter().location();
        var unitStateId = Units.unitStateId(definition);
        if (!row.scopes().contains(scope)) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.TYPE_FITS)
                    .stateId(unitStateId)
                    .location(location)
                    .message("a unit of the type '%s' has the scope %s, not %s"
                            .formatted(type.wireName(), row.scopes(), scope))
                    .build());
        }
        if (hasEntries != row.entries()) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.TYPE_FITS)
                    .stateId(unitStateId)
                    .location(location)
                    .message("a unit of the type '%s' and the scope %s declares %s, but this one declares %s"
                            .formatted(type.wireName(), scope, row.entries() ? "entries" : "no entry",
                                    hasEntries ? Units.declaredEntries(definition) : "none"))
                    .build());
        }
        if (hasExits != row.exits()) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.TYPE_FITS)
                    .stateId(unitStateId)
                    .location(location)
                    .message("a unit of the type '%s' and the scope %s declares %s, but this one declares %s"
                            .formatted(type.wireName(), scope, row.exits() ? "exits" : "no exit",
                                    hasExits ? Units.declaredExits(definition) : "none"))
                    .build());
        }
    }

    /**
     * One row of the Unit Types table as the verifier reads it.
     *
     * @param scopes  the scopes the type admits, in the order of {@link WorkflowScope}, which a message lists them in
     * @param entries whether the unit declares entries
     * @param exits   whether the unit declares exits
     */
    private record TypeRow(Set<WorkflowScope> scopes, boolean entries, boolean exits) {
    }

    /**
     * Rule 6 at a call: the callee is no recipe, and the {@code stepped_out} route leads where the scope of the unit
     * admits it.
     */
    private void checkCallTargets(WorkflowDefinition definition, Findings findings) {
        for (var state : definition.states().values()) {
            if (state.behavior() instanceof StateBehavior.SubWorkflowCall call) {
                catalog.find(call.subWorkflowId())
                        .ifPresent(callee -> checkCallTarget(definition, state, call, callee, findings));
            }
        }
    }

    private static void checkCallTarget(WorkflowDefinition definition, StateNode state,
            StateBehavior.SubWorkflowCall call, WorkflowDefinition callee, Findings findings) {
        if (callee.frontmatter().type() == UnitType.RECIPE) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the state '%s' calls the recipe workflow '%s'; a plan's general workflow routes into no recipe"
                            .formatted(state.id(), callee.id()))
                    .build());
        }
        for (var transition : call.transitions()) {
            if (Units.STEPPED_OUT.equals(transition.outcomeName())) {
                checkSteppedOutTarget(definition, state, transition, findings);
            }
        }
    }

    /**
     * Rule 6, where the {@code stepped_out} route of a call may lead. A terminal of class {@code SUCCESS} is never
     * admitted. In a plan unit the target is the phase's fallback state, {@code plan.return} or
     * {@code finalize.hand-back} (which of the two belongs to the calling phase is not checked); in an epic, workspace
     * or entity unit (the bootstrap units are entity units) a resting state of the calling unit; in a sub-workflow a
     * state that continues the unwinding or handles the failure: a terminal of class {@code STEPPED_OUT} or
     * {@code FAILURE}, or a link state whose own {@code step_out} continues it. A remediation unit may route it to its
     * budget re-check as well: the state {@code remediation-<class>.budget-check} that runs
     * {@code remediation.check-budgets} (INV-REM-4, ADR 024); any other target is refused there as in every
     * sub-workflow. A target that is not a state of the unit is refused by {@link VerificationRule#STATE_EXISTS}.
     */
    private static void checkSteppedOutTarget(WorkflowDefinition definition, StateNode state,
            OutcomeTransition transition, Findings findings) {
        var target = definition.states().get(transition.targetStateId());
        if (target == null) {
            return;
        }
        var targetOutcome = target.terminalOutcome();
        var targetClass = targetOutcome == null ? null : targetOutcome.outcomeClass();
        String detail;
        if (targetClass == OutcomeClass.SUCCESS) {
            detail = "a terminal state of class SUCCESS";
        } else {
            detail = switch (definition.scope()) {
                case PLAN -> PlanVocabulary.PHASE_FALLBACK_STATES.contains(target.id()) ? null
                        : "not the phase's fallback state 'plan.return' or 'finalize.hand-back'";
                case EPIC, WORKSPACE, MACHINE, ENTITY -> isRestingState(target) ? null
                        : "not a resting state of the unit";
                case SUBWORKFLOW -> subWorkflowSteppedOutDetail(definition, target, targetClass).orElse(null);
            };
        }
        if (detail != null) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                    .stateId(state.id())
                    .location(transition.location())
                    .message("the call routes 'stepped_out' to '%s', which is %s".formatted(target.id(), detail))
                    .build());
        }
    }

    /**
     * @param targetClass the outcome class of the target when it is a terminal state; {@code null} otherwise
     * @return an empty value when a sub-workflow may route {@code stepped_out} to the target, otherwise what the target
     *         is not
     */
    private static Optional<String> subWorkflowSteppedOutDetail(WorkflowDefinition definition, StateNode target,
            @Nullable OutcomeClass targetClass) {
        var continuesStepOut = target.behavior() instanceof StateBehavior.InteractiveLinks
                || targetClass == OutcomeClass.STEPPED_OUT || targetClass == OutcomeClass.FAILURE;
        if (continuesStepOut) {
            return Optional.empty();
        }
        if (!definition.id().startsWith(PlanVocabulary.REMEDIATION_UNIT_PREFIX)) {
            return Optional.of(
                    "neither a terminal of class STEPPED_OUT or FAILURE nor a link state that continues the step-out");
        }
        return isBudgetCheck(target) ? Optional.empty()
                : Optional.of("neither a terminal of class STEPPED_OUT or FAILURE, nor a link state that continues the step-out, nor the budget re-check 'remediation-<class>%s' running '%s'"
                .formatted(PlanVocabulary.BUDGET_CHECK_SUFFIX, PlanVocabulary.CHECK_BUDGETS));
    }

    /**
     * The budget re-check of a remediation unit, told by its state id and its primitive together: the state's last
     * segment is {@code budget-check}, as the remediation invariants find it, and it is
     * {@code auto remediation.check-budgets}.
     */
    private static boolean isBudgetCheck(StateNode state) {
        return state.id().endsWith(PlanVocabulary.BUDGET_CHECK_SUFFIX)
                && state.behavior() instanceof StateBehavior.AutoStep auto
                && PlanVocabulary.CHECK_BUDGETS.equals(auto.primitiveId());
    }

    /** A state that rests between events: a link, question, {@code job}, {@code composite_job} or {@code job llm}. */
    private static boolean isRestingState(StateNode state) {
        return switch (state.behavior()) {
            case StateBehavior.InteractiveLinks _, StateBehavior.QuestionWait _, StateBehavior.JobStep _,
                StateBehavior.ModelJob _ -> true;
            case StateBehavior.AutoStep _, StateBehavior.SubWorkflowCall _, StateBehavior.TerminalState _ -> false;
        };
    }
}
