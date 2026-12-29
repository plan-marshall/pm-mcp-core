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

import java.util.List;
import java.util.Set;


import lombok.experimental.UtilityClass;

import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.verify.EntityKindRegistry;
import de.planmarshall.workflow.verify.InvariantId;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.WorkflowCatalog;

/**
 * The states, units and names of a plan that the plan checks hold a unit against: the abort terminals, the states of
 * the firing model of Rule 9, the remediation and landing units, the phase fallbacks, the resting state of the machine
 * unit, the task protocol unit and the reserved targets. No general check reads it; a general check asks
 * {@link Exemptions}.
 *
 * @since 0.1
 */
@UtilityClass
public class PlanVocabulary {

    /**
     * The abort terminals. The engine enters them by the operator's abort, a transition no unit declares, so they
     * count as reachable from every state and are exempt from {@link VerificationRule#REACHABILITY}.
     */
    public static final Set<String> ABORT_TERMINALS = Set.of("plan.aborted", "epic.aborted");

    /**
     * The outcome id every abort terminal declares. The engine's end phase keys on it
     * ({@code WorkflowEngine.ended}), so a terminal of class failure with another id would end {@code completed}.
     */
    static final String ABORTED_OUTCOME = "aborted";

    /*
     * The states the specification names for the firing model of Rule 9 (Workflow DSL, Static AST Verification
     * Rules, Rule 9 "Once per firing"). They are the only state ids the firing model names; every other opening is
     * derived from the unit (its start state and the link targets of its STEP_LIST hub), see ADR 007.
     */

    /** The region entry states, each the beginning state of the steps that share it. */
    static final Set<String> REGION_ENTRY_STATES = Set.of("finalize.concurrent-wait",
            "finalize.merge-evidence-wait");

    /** The state of order 70; a firing ends on entry into it. */
    static final String MERGE_GATE = "finalize.merge-gate";

    /** The states whose entry records every begun step whose firing is still open as {@code failed}. */
    static final Set<String> IMPLICIT_FAILED_STATES = Set.of("plan.aborted", "plan.return",
            "finalize.hand-back");

    /** The namespace of the remediation units, the only callees whose {@code waived} outcome completes a step. */
    static final String REMEDIATION_UNIT_PREFIX = "remediation.";

    /**
     * The last segment of the budget re-check of a remediation unit, {@code remediation-<class>.budget-check}; the
     * remediation invariants find the state by the same suffix.
     */
    static final String BUDGET_CHECK_SUFFIX = ".budget-check";

    /** The primitive the budget re-check of a remediation unit runs. */
    static final String CHECK_BUDGETS = "remediation.check-budgets";

    /** The namespace of the landing variants, composed into the finalize phase, never called (interface rule 2). */
    static final String LANDING_VARIANT_PREFIX = "landing.";

    /** The adjudication unit, the sub-workflow without entries that the engine runs in a frame of its own. */
    static final String ADJUDICATION_UNIT = "adjudicate.decisions";

    /** The fallback states of the plan phases, the only targets of {@code stepped_out} in a plan unit (Rule 6). */
    static final Set<String> PHASE_FALLBACK_STATES = Set.of("plan.return", "finalize.hand-back");

    /**
     * The resting state of the resident machine unit (Workflow DSL, Machine Scope): the one definition of the id, which
     * the machine onboarding of the setup package reads from here.
     */
    public static final String MACHINE_RESTING_STATE = "onboard.completed";

    /**
     * The wire name of the adopt lane, on which a plan adopts an existing pull request: the one definition of the
     * name, which the lane of the plan header reads from here.
     */
    public static final String ADOPT_LANE = "adopt";

    /** The task protocol unit, the one compiled unit every model state runs once per task. */
    static final String WORKER_TASK = "worker-task";

    /** The condition kinds, which no unit declares or targets as a state. */
    static final Set<String> CONDITION_KINDS = Set.of(
            "integrity_breach", "footprint_violation", "job_incomplete",
            "config_drift", "guard_indeterminate", "precondition_unmet");

    /** The last segments of the reserved state identifiers of a phase. */
    static final List<String> RESERVED_TARGET_SUFFIXES = List.of(
            ".blocked", ".footprint-violation", ".config-drift");

    /**
     * Tells whether an identifier names a condition kind or a reserved state identifier
     * ({@code <phase>.blocked}, {@code <phase>.footprint-violation}, {@code <phase>.config-drift}); Rule 3 and the
     * compiled invariant {@link InvariantId#INV_GEN_3} share this one vocabulary.
     *
     * @param target a state identifier or a transition target
     * @return {@code true} when no unit may declare or target it
     */
    public static boolean isReservedTarget(String target) {
        if (CONDITION_KINDS.contains(target)) {
            return true;
        }
        for (var suffix : RESERVED_TARGET_SUFFIXES) {
            if (target.endsWith(suffix)) {
                return true;
            }
        }
        return false;
    }

    /**
     * @param target a state identifier or a transition target
     * @return whether it names an abort terminal
     */
    static boolean isAbortTerminal(String target) {
        return ABORT_TERMINALS.contains(target);
    }

    /**
     * A landing variant, a sub-workflow composed into the finalize phase rather than called: its entries are the steps
     * it holds, and it declares no exit and no terminal (interface rule 2).
     *
     * @param definition a unit
     * @return whether the unit is a landing variant
     */
    static boolean isLandingVariant(WorkflowDefinition definition) {
        return definition.id().startsWith(LANDING_VARIANT_PREFIX);
    }

    /**
     * @param definition  a unit
     * @param entityKinds the registered entity kinds
     * @return whether a worker acts in the unit: it is {@code worker-task} or the entity unit of a registered kind
     */
    static boolean isWorkerUnit(WorkflowDefinition definition, EntityKindRegistry entityKinds) {
        return WORKER_TASK.equals(definition.id()) || entityKinds.entityUnits().contains(definition.id());
    }

    /**
     * Rule 2: whether the engine routes the reserved outcome {@code lost} of a task state that declares no
     * {@code lost} transition to the phase's fallback. It does in a plan unit, and in a sub-workflow every caller chain
     * of which through the catalog ends in plan units (Workflow DSL, 02-units-jobs-decisions, Model Job States item 4;
     * ADR 025). A sub-workflow with a caller of another scope, directly or through other sub-workflows, or with no
     * caller at all, routes {@code lost} itself, like every other unit.
     *
     * @param definition the unit being verified
     * @param catalog    the registered sub-workflow catalog
     * @return {@code true} when an undeclared {@code lost} takes the default route
     */
    static boolean routesLostByDefault(WorkflowDefinition definition, WorkflowCatalog catalog) {
        return switch (definition.scope()) {
            case PLAN -> true;
            case SUBWORKFLOW -> catalog.calledOnlyFromPlanUnits(definition.id());
            case EPIC, WORKSPACE, MACHINE, ENTITY -> false;
        };
    }
}
