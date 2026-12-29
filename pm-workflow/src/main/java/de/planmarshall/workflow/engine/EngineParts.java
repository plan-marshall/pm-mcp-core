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


import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.InternalFaultException.Reason;
import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.core.spi.WorkflowClock;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * What one engine is built with and every advance of it shares: the top-level unit, the verified units, the
 * primitives, the binder of their parameters and the ports. It holds no state of a run.
 *
 * @since 0.1
 */
final class EngineParts {

    private final WorkflowDefinition unit;
    private final Map<String, WorkflowDefinition> units;
    private final PrimitiveRegistry registry;
    private final WorkflowEngine.ParameterBinder binder;
    private final WorkflowEngine.Ports ports;

    /**
     * @param unit     the top-level unit the engine was built with
     * @param units    the verified units by id, the top-level unit among them
     * @param registry the primitives the units name
     * @param binder   the binder of the parameters of a primitive
     * @param ports    the ports of the engine
     */
    EngineParts(WorkflowDefinition unit, Map<String, WorkflowDefinition> units, PrimitiveRegistry registry,
            WorkflowEngine.ParameterBinder binder, WorkflowEngine.Ports ports) {
        this.unit = Objects.requireNonNull(unit, "unit");
        this.units = Objects.requireNonNull(units, "units");
        this.registry = Objects.requireNonNull(registry, "registry");
        this.binder = Objects.requireNonNull(binder, "binder");
        this.ports = Objects.requireNonNull(ports, "ports");
    }

    /** @return the top-level unit the engine was built with */
    WorkflowDefinition unit() {
        return unit;
    }

    /** @return the binder of the parameters of a primitive */
    WorkflowEngine.ParameterBinder binder() {
        return binder;
    }

    /** @return the ports of the engine */
    WorkflowEngine.Ports ports() {
        return ports;
    }

    /** @return the clock of the engine */
    WorkflowClock clock() {
        return ports.clock();
    }

    /**
     * @param unitId the id of a unit
     * @return the unit as the engine verified it
     * @throws InternalFaultException if the engine verified no such unit
     */
    WorkflowDefinition verifiedUnit(String unitId) {
        var found = units.get(unitId);
        if (found == null) {
            throw fault(Reason.UNRESOLVED_NAME, "the sub-workflow '%s' is not a verified unit of the engine", unitId);
        }
        return found;
    }

    /**
     * @param primitiveId the id of a primitive
     * @return the registered primitive
     * @throws InternalFaultException if no such primitive is registered
     */
    Primitive<?, ?> primitiveOf(String primitiveId) {
        return registry.find(primitiveId).orElseThrow(
                () -> fault(Reason.UNRESOLVED_NAME, "the primitive '%s' is not registered", primitiveId));
    }

    /**
     * @param behavior the behaviour of a state
     * @return the event a state of that behaviour waits for; {@link AwaitedEvent#NONE} for a state that does not rest
     */
    AwaitedEvent awaitedEventOf(StateBehavior behavior) {
        return switch (behavior) {
            case StateBehavior.InteractiveLinks _ -> AwaitedEvent.OPERATOR_ACT;
            case StateBehavior.JobStep job -> job.composite() ? primitiveOf(job.primitiveId()).awaitedEvent()
                    : AwaitedEvent.JOB_SETTLED;
            case StateBehavior.ModelJob _ -> AwaitedEvent.TASK_SETTLED;
            case StateBehavior.QuestionWait _ -> AwaitedEvent.QUESTION_ANSWER;
            case StateBehavior.AutoStep _, StateBehavior.SubWorkflowCall _, StateBehavior.TerminalState _ ->
                AwaitedEvent.NONE;
        };
    }

    /**
     * @param reason  the reason of the fault
     * @param message the message, a format of the names
     * @param names   the names the message and the details carry
     * @return the internal fault, with every name as a detail
     */
    static InternalFaultException fault(Reason reason, String message, Object... names) {
        var details = new HashMap<String, Object>();
        for (var index = 0; index < names.length; index++) {
            details.put("name_" + index, String.valueOf(names[index]));
        }
        return new InternalFaultException(reason, message.formatted(names), details);
    }
}
