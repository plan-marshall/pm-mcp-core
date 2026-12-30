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

import java.util.Optional;
import java.util.Set;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * The phase of a scope, derived from where it stands (PM-WF-16): no unit and no state declares a phase of its own.
 *
 * @since 0.1
 */
@UtilityClass
class ScopePhase {

    /** The phase of a scope whose unit carries no phase sub-workflow. */
    private static final String WORKSPACE_PHASE = "workspace";

    private static final String MACHINE_PHASE = "machine";

    private static final String EPIC_PHASE = "epic";

    /** The phase a plan scope opens at, before its first state is entered. */
    private static final String FIRST_PHASE = "phase-1-init";

    /**
     * The phase of every end but an abort: the delivery terminals {@code completed}, {@code handed_back} and
     * {@code returned} take it whatever their outcome class; the outcome tells them apart.
     */
    private static final String COMPLETED_PHASE = "completed";

    /** The phase of an end whose terminal outcome id is {@value #ABORTED_OUTCOME}, as of {@code plan.aborted}. */
    private static final String ABORTED_PHASE = "aborted";

    /** The terminal outcome id of an operator-initiated end, the only end that takes {@value #ABORTED_PHASE}. */
    private static final String ABORTED_OUTCOME = "aborted";

    /** The states the plan unit declares itself that name no phase: they carry the phase the plan called last. */
    private static final Set<String> PLAN_UNIT_OWN_STATES = Set.of("plan.return", "plan.aborted");

    /**
     * The phase a scope opens at, before its first state is entered: the scope's own phase for the scope types that
     * carry one, and the first plan phase otherwise. Entering a state derives the phase of the state actually reached.
     *
     * @param scopeType the type of the scope
     * @return the phase of the first status of the scope
     * @throws IllegalArgumentException for the lesson store, which has no status document
     */
    String initial(JournalScopeType scopeType) {
        return switch (scopeType) {
            case WORKSPACE -> WORKSPACE_PHASE;
            case MACHINE -> MACHINE_PHASE;
            case EPIC -> EPIC_PHASE;
            case PLAN -> FIRST_PHASE;
            case LESSONS -> throw new IllegalArgumentException("the lesson store has no status document");
        };
    }

    /**
     * @param outcomeId the outcome id of the terminal a scope ended in
     * @return the phase of the ended scope: {@code aborted} for the operator-initiated end, else {@code completed}
     */
    String ofEnd(String outcomeId) {
        return ABORTED_OUTCOME.equals(outcomeId) ? ABORTED_PHASE : COMPLETED_PHASE;
    }

    /**
     * The phase of the state about to be current (PM-WF-16): the phase sub-workflow on the call stack, else the phase
     * unit the current unit itself is, else the phase the plan unit's call state {@code phases.<name>} names, else the
     * scope's own phase, which for a plan scope is the phase it carried before.
     *
     * @param currentUnit the unit the state belongs to
     * @param stateId     the identifier of the state
     * @param stack       the call stack at the state
     * @param status      the status of the scope, with the phase it carried before
     * @return the phase of the state
     */
    String of(WorkflowDefinition currentUnit, String stateId, CallStack stack, WorkflowStatus status) {
        var scopePhase = switch (status.scopeType()) {
            case WORKSPACE -> WORKSPACE_PHASE;
            case MACHINE -> MACHINE_PHASE;
            case EPIC -> EPIC_PHASE;
            case PLAN -> status.phase();
            case LESSONS -> throw new IllegalArgumentException("the lesson store has no status document");
        };
        return of(currentUnit, stateId, stack, scopePhase, status.scopeType());
    }

    private String of(WorkflowDefinition currentUnit, String stateId, CallStack stack, String previous,
            JournalScopeType scopeType) {
        for (var frame : stack.unwound()) {
            var phase = Phase.ofUnit(frame.subWorkflowId());
            if (phase.isPresent()) {
                return phase.get().wireName();
            }
        }
        var unitPhase = Phase.ofUnit(currentUnit.id());
        if (unitPhase.isPresent()) {
            return unitPhase.get().wireName();
        }
        var callStatePhase = Phase.ofCallState(stateId);
        if (callStatePhase.isPresent()) {
            return callStatePhase.get().wireName();
        }
        if (scopeType == JournalScopeType.PLAN) {
            var prefixed = ofStatePrefix(stateId);
            if (prefixed.isPresent()) {
                return prefixed.get().wireName();
            }
        }
        return previous;
    }

    /**
     * The phase a flat <em>plan</em> unit's state names by the first segment of its identifier ({@code execute.commit}),
     * which the engine's fixtures and a pre-split unit carry where a composed unit has the call state
     * {@code phases.execute}. The caller consults it for a plan scope only: a unit of another scope never takes a plan
     * phase from its state ids.
     * A composed unit derives its phase from the call stack, so this is the last fallback before the previous phase. A
     * state of the plan unit itself that names no phase ({@code plan.return}, {@code plan.aborted}) keeps the phase the
     * plan called last, so those two are not read as the phase {@code plan}.
     */
    private Optional<Phase> ofStatePrefix(String stateId) {
        var dot = stateId.indexOf('.');
        if (dot < 0) {
            return Optional.empty();
        }
        var segment = stateId.substring(0, dot);
        if (PLAN_UNIT_OWN_STATES.contains(stateId)) {
            return Optional.empty();
        }
        return Phase.ofStatePrefix(segment);
    }
}
