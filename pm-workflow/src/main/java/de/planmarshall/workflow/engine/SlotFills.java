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

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;


import de.planmarshall.core.service.InternalFaultException.Reason;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.ast.ArgSource;
import de.planmarshall.workflow.ast.InputDecl;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.input.InputValidator;

/**
 * The slots of a scope as a state fills them: the value a task submission or an operator act carries is checked
 * against the closed type of the slot and stored in the status under {@code <declaring unit id>:<slot name>}, until
 * the call that binds the slot consumes it.
 *
 * @since 0.1
 */
final class SlotFills {

    private final EngineParts parts;
    private final Advance advance;
    private final UnitsInForce units;
    private final Frames frames;

    /**
     * @param parts   what the engine was built with
     * @param advance the advance whose status holds the slots
     * @param units   the units the advance runs
     * @param frames  the call stack of the advance
     */
    SlotFills(EngineParts parts, Advance advance, UnitsInForce units, Frames frames) {
        this.parts = Objects.requireNonNull(parts, "parts");
        this.advance = Objects.requireNonNull(advance, "advance");
        this.units = Objects.requireNonNull(units, "units");
        this.frames = Objects.requireNonNull(frames, "frames");
    }

    /**
     * Fills the state's slot from the accepted task submission, when the state declares a fills clause. Only the
     * outcome {@code submitted} fills: a lost, asked or infeasible task submitted nothing.
     *
     * @param node         the state whose tasks settled
     * @param taskOutcomes the outcome of every task, by queue task id
     * @param submissions  the submitted parameters of every task, by queue task id
     * @throws IllegalArgumentException if the value does not fit the slot's type
     */
    void fromTask(StateNode node, Map<String, String> taskOutcomes, Map<String, Map<String, String>> submissions) {
        var fills = node.fills();
        if (fills == null) {
            return;
        }
        for (var entry : submissions.entrySet()) {
            if (!"submitted".equals(taskOutcomes.get(entry.getKey()))) {
                continue;
            }
            var value = entry.getValue().get(fills.fromParam());
            if (value != null) {
                store(node, fills.slotName(), value, ArgSource.TASK_SUBMIT, entry.getKey());
                return;
            }
        }
    }

    /**
     * Fills the state's slot from the operator act, when the state declares a fills clause.
     *
     * @param node the operator wait
     * @param act  the operator's act
     * @throws IllegalArgumentException if the value does not fit the slot's type
     */
    void fromOperator(StateNode node, EngineEvent.OperatorAct act) {
        var fills = node.fills();
        if (fills == null) {
            return;
        }
        var value = act.parameters().get(fills.fromParam());
        if (value != null) {
            store(node, fills.slotName(), value, ArgSource.OPERATOR_ANSWER, act.linkId());
        }
    }

    /**
     * Validates the filled value against the slot's closed type and stores it under
     * {@code <declaring unit id>:<slot name>}.
     *
     * @param node      the state whose {@code fills} clause names the slot
     * @param slotName  the name of the slot
     * @param value     the value as the submission or the act carried it
     * @param source    {@code task_submit} or {@code operator_answer}
     * @param sourceRef the queue task id or the link id
     * @throws IllegalArgumentException if the value does not fit the slot's type, which the submitter or the
     *                                  operator corrects by submitting again
     */
    private void store(StateNode node, String slotName, String value, String source, String sourceRef) {
        var unit = units.of(frames.stack());
        var declaration = unit.frontmatter().slots().stream()
                .filter(slot -> slot.name().equals(slotName)).findFirst()
                .orElseThrow(() -> EngineParts.fault(Reason.UNRESOLVED_NAME,
                        "the unit '%s' declares no slot '%s' at '%s'", unit.id(), slotName, node.id()));
        var parsed = InputValidator.parse(declaration.type(), value);
        if (parsed.refusal() != null) {
            throw invalidLinkArgs(declaration, parsed.refusal().ruleId());
        }
        var refusal = InputValidator.validate(declaration.type(), parsed.value());
        if (refusal.isPresent()) {
            throw invalidLinkArgs(declaration, refusal.get().ruleId());
        }
        var status = advance.status();
        var slots = new LinkedHashMap<>(status.slots());
        slots.put(unit.id() + ":" + slotName,
                new WorkflowStatus.Slot(value, source, sourceRef, parts.clock().now()));
        advance.status(status.toBuilder().slots(slots).build());
    }

    private static IllegalArgumentException invalidLinkArgs(InputDecl declaration, String rule) {
        return new IllegalArgumentException(
                "invalid_link_args: the %s of the slot '%s' refuses the submitted value (%s)"
                        .formatted(declaration.type().sourceText(), declaration.name(), rule));
    }
}
