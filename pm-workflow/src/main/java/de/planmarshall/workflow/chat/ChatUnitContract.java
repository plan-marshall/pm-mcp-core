/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.experimental.UtilityClass;

import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.UnitType;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.unit.DesignableUnits;

/**
 * The contract of the compiled unit {@code chat} (state-catalogue.adoc § Chatting with the Planning Role; workflow-dsl
 * § Workflow Definition Units, § Reusable Sub-Workflows): the unit is compiled into the binary and never designable,
 * a chat called by a state stands on the call stack and carries the caller's phase with the exits {@code ended} and
 * {@code proposed}.
 * <p>
 * The rule of a hosted chat, an instance with its own state that never moves its subject's state or call stack, is not
 * built here: the engine has no instance model for the chat unit, and this class holds no stand-in for one (ADR
 * {@code workflow-chat/002}). That a subject has one open chat at a time is the chat record store's, keyed by the
 * subject and its scope ({@link de.planmarshall.core.store.ChatRecordStore#open}).
 * <p>
 * The engine's {@code CallGraphExpansion} carries the phase of a called sub-workflow at verification time; this class
 * states the contract over a parsed unit and exposes the phase a called chat carries so the contract can be checked
 * against a fixture copy of the unit whose text is owed to the assembly.
 *
 * @since 0.1
 */
@UtilityClass
public class ChatUnitContract {

    /** The identifier of the compiled chat unit. */
    public static final String UNIT_ID = "chat";

    /** The closed set of states that call the chat. */
    public static final Set<String> CALL_SITES = Set.of("decision.chat", "start.chat", "start-epic.chat",
            "decomposition.chat", "review.chat");

    /** The exit contract of the chat unit. */
    public static final Set<String> EXITS = Set.of("ended", "proposed");

    /** The violation of a unit that is not compiled only. */
    public static final String UNIT_NOT_DESIGNABLE = "unit_not_designable";

    /** The violation of a unit that is not the chat unit. */
    public static final String UNIT_ID_MISMATCH = "unit_id_mismatch";

    /** The violation of a unit that is not a sub-workflow. */
    public static final String UNIT_TYPE_MISMATCH = "unit_type_mismatch";

    /** The violation of a unit whose exits are not {@code ended} and {@code proposed}. */
    public static final String EXIT_CONTRACT_MISMATCH = "exit_contract_mismatch";

    private static final String SUBJECT = "subject";

    /**
     * @param unitId a unit identifier
     * @return whether the unit is designable and may be placed by a project or machine
     */
    public static boolean isDesignable(String unitId) {
        return DesignableUnits.isDesignable(unitId);
    }

    /**
     * Checks a parsed unit against the chat contract.
     *
     * @param unit the parsed unit
     * @return the contract violations; empty when the unit satisfies the contract
     */
    public static List<String> validateUnit(WorkflowDefinition unit) {
        Objects.requireNonNull(unit, "unit");
        var violations = new ArrayList<String>();
        if (!UNIT_ID.equals(unit.id())) {
            violations.add(UNIT_ID_MISMATCH);
        }
        if (unit.origin() != UnitOrigin.DEFAULT || isDesignable(unit.id())) {
            violations.add(UNIT_NOT_DESIGNABLE);
        }
        if (unit.frontmatter().type() != UnitType.SUBWORKFLOW) {
            violations.add(UNIT_TYPE_MISMATCH);
        }
        if (!declaredExits(unit).equals(EXITS) || !frontmatterExits(unit).equals(EXITS)) {
            violations.add(EXIT_CONTRACT_MISMATCH);
        }
        return List.copyOf(violations);
    }

    /**
     * The phase a chat called from the given root carries: the phase of the enclosing phase sub-workflow on the call
     * stack, as the engine's call-graph expansion carries it into every called sub-workflow that is no phase itself.
     *
     * @param root     the calling unit or the root unit that reaches the chat
     * @param callable the callable units by identifier, the chat unit among them under {@value #UNIT_ID}
     * @return the phase the called chat carries; empty when no phase encloses the call
     */
    public static Optional<Phase> calledChatPhase(WorkflowDefinition root,
            Map<String, WorkflowDefinition> callable) {
        Objects.requireNonNull(root, "root");
        Objects.requireNonNull(callable, "callable");
        var units = new LinkedHashMap<String, WorkflowDefinition>();
        units.put(root.id(), root);
        units.putAll(callable);
        var phases = new LinkedHashMap<String, Phase>();
        var queue = new ArrayDeque<Map.Entry<String, Optional<Phase>>>();
        var rootPhase = Phase.ofUnit(root.id());
        rootPhase.ifPresent(phase -> phases.put(root.id(), phase));
        queue.add(Map.entry(root.id(), rootPhase));
        var seen = new HashSet<String>();
        while (!queue.isEmpty()) {
            var current = queue.poll();
            var definition = seen.add(current.getKey()) ? units.get(current.getKey()) : null;
            if (definition != null) {
                for (var state : definition.states().values()) {
                    if (state.behavior() instanceof StateBehavior.SubWorkflowCall call
                            && units.containsKey(call.subWorkflowId())) {
                        var phase = Phase.ofUnit(call.subWorkflowId()).or(current::getValue);
                        phase.ifPresent(found -> phases.putIfAbsent(call.subWorkflowId(), found));
                        queue.add(Map.entry(call.subWorkflowId(), phase));
                    }
                }
            }
        }
        return Optional.ofNullable(phases.get(UNIT_ID));
    }

    private static Set<String> declaredExits(WorkflowDefinition unit) {
        var exits = new LinkedHashSet<String>();
        for (var state : unit.states().values()) {
            var outcome = state.terminalOutcome();
            if (outcome != null && !"stepped_out".equals(outcome.id())) {
                exits.add(outcome.id());
            }
        }
        return exits;
    }

    private static Set<String> frontmatterExits(WorkflowDefinition unit) {
        var exits = new LinkedHashSet<String>();
        unit.frontmatter().exits().forEach(element -> exits.add(element.name()));
        return exits;
    }
}
