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

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.InternalFaultException.Reason;
import de.planmarshall.workflow.ast.CallFrame;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.plan.InstanceUnits;

/**
 * The units one advance runs: those of the instance version in force where the version is readable, else the verified
 * units the engine was built with. A unit is read once per advance; a version the advance composes replaces them all.
 *
 * @since 0.1
 */
final class UnitsInForce {

    private final EngineParts parts;
    private final Advance advance;

    /** The units of the version in force, read once per advance by unit id. */
    private final Map<String, WorkflowDefinition> read = new HashMap<>();

    /** The units of a version this advance composed, readable before its files are committed; {@code null} for none. */
    private @Nullable InstanceUnits justComposed;

    /**
     * @param parts   what the engine was built with
     * @param advance the advance, whose status names the version in force
     */
    UnitsInForce(EngineParts parts, Advance advance) {
        this.parts = Objects.requireNonNull(parts, "parts");
        this.advance = Objects.requireNonNull(advance, "advance");
    }

    /**
     * The unit a state belongs to: the version in force's unit where the version is readable, else the verified unit
     * the engine was built with.
     *
     * @param stack the call stack at the state
     * @return the unit that declares the state
     */
    WorkflowDefinition of(CallStack stack) {
        return byId(stack.top().map(CallFrame::subWorkflowId).orElse(parts.unit().id()));
    }

    /**
     * @param unitId the id of a unit
     * @return the unit as the version in force carries it, else the verified unit the engine was built with
     */
    WorkflowDefinition byId(String unitId) {
        return read.computeIfAbsent(unitId, this::load);
    }

    /**
     * Switches to the units of a version this advance composed: its files are staged and not yet committed, so they are
     * read through the units the composition answered for it.
     *
     * @param composed the units of the composed version; {@code null} where the composition answers none, and the
     *                 units are then read as before
     */
    void switchTo(@Nullable InstanceUnits composed) {
        justComposed = composed;
        read.clear();
    }

    /**
     * @return whether this advance composed a version whose units it reads, which must be committed before another
     *         composes
     */
    boolean switched() {
        return justComposed != null;
    }

    /**
     * Reads one unit of the version in force: its own plan unit, the composed file of a phase sub-workflow or bound
     * axis variant, or the stored text of a unit the header binds by digest.
     *
     * @param unitId the id of the unit
     * @return the unit as the version carries it
     * @throws InternalFaultException if the version carries no such unit
     */
    private WorkflowDefinition load(String unitId) {
        var version = advance.status().instanceVersionInForce().orElse(null);
        var units = justComposed != null ? justComposed : parts.ports().units();
        if (version == null || units == null) {
            return parts.verifiedUnit(unitId);
        }
        var plan = units.planUnit(version).orElseThrow(() -> EngineParts.fault(Reason.UNRESOLVED_NAME,
                "the version %d in force carries no plan unit", version));
        if (unitId.equals(plan.id())) {
            return plan;
        }
        return units.composedUnit(version, unitId)
                .or(() -> units.subUnit(version, unitId))
                .orElseThrow(() -> EngineParts.fault(Reason.UNRESOLVED_NAME,
                        "the version %d in force carries no unit '%s'", version, unitId));
    }
}
