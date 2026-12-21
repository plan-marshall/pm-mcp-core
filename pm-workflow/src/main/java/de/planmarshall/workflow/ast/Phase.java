/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.ast;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

/**
 * The seven phases of a plan, each carried by the phase sub-workflow the plan unit calls (PM-WF-16, PM-IMPL-5).
 * <p>
 * A phase is never declared by a state and never by a sub-workflow's own frontmatter: it is the fact that the phase
 * sub-workflow is on the call stack. The plan unit calls each phase through the call state {@code phases.<phase>}, and
 * that call enters the phase unit named here. Every sub-workflow called within a phase — a remediation unit, the land
 * sub-workflow, a chat — carries the phase of the enclosing frame, and so does every entity unit.
 * <p>
 * The wire identifier is the identifier of the phase's unit, which is also the value the status store records for the
 * phase of a scope ({@code phase-1-init} … {@code phase-6-finalize} and {@code phase-sanity-check}, the phase between
 * {@code execute} and {@code finalize}).
 *
 * @since 0.1
 */
public enum Phase {

    /** The init phase, unit {@code phase-1-init}. */
    INIT("phase-1-init", "init", "init"),

    /** The refine phase, unit {@code phase-2-refine}. */
    REFINE("phase-2-refine", "refine", "refine"),

    /** The outline phase, unit {@code phase-3-outline}. */
    OUTLINE("phase-3-outline", "outline", "outline"),

    /** The plan phase, unit {@code phase-4-plan}. */
    PLAN("phase-4-plan", "plan", "plan"),

    /** The execute phase, unit {@code phase-5-execute}. */
    EXECUTE("phase-5-execute", "execute", "execute"),

    /**
     * The sanity-check phase, unit {@code phase-sanity-check}, between {@code execute} and {@code finalize}; the
     * {@code land} lane and a local-only plan call it too (Phase Workflows Specification, Sanity Check). Its states
     * carry the short prefix {@code sanity}.
     */
    SANITY_CHECK("phase-sanity-check", "sanity-check", "sanity"),

    /** The finalize phase, unit {@code phase-6-finalize}. */
    FINALIZE("phase-6-finalize", "finalize", "finalize");

    /** The identifier of the unit that composes the phases: the plan unit. */
    public static final String PLAN_UNIT = "plan";

    /** The prefix of the plan unit's call state of a phase: {@code phases.<phase>}. */
    public static final String CALL_STATE_PREFIX = "phases.";

    private final String unitId;

    private final String callStateName;

    private final String statePrefix;

    Phase(String unitId, String callStateName, String statePrefix) {
        this.unitId = unitId;
        this.callStateName = callStateName;
        this.statePrefix = statePrefix;
    }

    /**
     * @return the identifier of the unit that carries the phase
     */
    public String unitId() {
        return unitId;
    }

    /**
     * @return the value the status store records for the phase of a scope
     */
    public String wireName() {
        return unitId;
    }

    /**
     * @return the identifier of the plan unit's call state that enters the phase, {@code phases.<name>}
     */
    public String callStateId() {
        return CALL_STATE_PREFIX + callStateName;
    }

    /**
     * @param unitId the identifier of a unit
     * @return the phase the unit carries; empty for a unit that is not a phase sub-workflow
     */
    public static Optional<Phase> ofUnit(String unitId) {
        return Arrays.stream(values()).filter(phase -> phase.unitId.equals(unitId)).findFirst();
    }

    /**
     * @param stateId the identifier of a state
     * @return the phase the plan unit's call state {@code phases.<name>} enters; empty for another state
     */
    public static Optional<Phase> ofCallState(@Nullable String stateId) {
        if (stateId == null || !stateId.startsWith(CALL_STATE_PREFIX)) {
            return Optional.empty();
        }
        var name = stateId.substring(CALL_STATE_PREFIX.length());
        return Arrays.stream(values()).filter(phase -> phase.callStateName.equals(name)).findFirst();
    }

    /**
     * @param statePrefix the first segment of a state id
     * @return the phase whose states carry that prefix; empty for another segment. The sanity-check phase's states
     *         carry the short prefix {@code sanity}, every other phase's the identifier's own segment
     */
    public static Optional<Phase> ofStatePrefix(String statePrefix) {
        return Arrays.stream(values()).filter(phase -> phase.statePrefix.equals(statePrefix)).findFirst();
    }

    /**
     * @return the identifiers of the seven phase units in phase order
     */
    public static List<String> unitIds() {
        return Arrays.stream(values()).map(Phase::unitId).toList();
    }
}
