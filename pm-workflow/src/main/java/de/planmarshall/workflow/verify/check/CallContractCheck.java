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
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;

import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.InputDecl;
import de.planmarshall.workflow.ast.InputType;
import de.planmarshall.workflow.ast.ResultGuard;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.ast.WorkflowScope;
import de.planmarshall.workflow.verify.UnitGraph;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.Violation;
import de.planmarshall.workflow.verify.WorkflowCatalog;

/**
 * Rule 6, the general part: a call names a registered sub-workflow and one of its entries, routes its exit contract
 * with {@code stepped_out}, binds its inputs, and reads a result only where one is declared; a unit with entries returns
 * through an exit; and a slot is filled before it is read.
 *
 * @since 0.1
 */
public final class CallContractCheck extends RuleCheck {

    private static final Set<VerificationRule> RULES = Set.of(VerificationRule.INTERFACE_CALLED_UNIT,
            VerificationRule.INTERFACE_CALL_ENTRY, VerificationRule.SUBWORKFLOW_CALL_CONTRACT);

    private final WorkflowCatalog catalog;

    private final Exemptions exemptions;

    /**
     * @param catalog    the registered sub-workflow catalog
     * @param exemptions the cases the client of the language takes out of the general rule
     */
    public CallContractCheck(WorkflowCatalog catalog, Exemptions exemptions) {
        super(6, CheckPart.GENERAL, RULES);
        this.catalog = catalog;
        this.exemptions = exemptions;
    }

    @Override
    public void check(CheckContext context, Findings findings) {
        var definition = context.definition();
        checkCalledUnitReturns(definition, findings);
        checkSubWorkflowCallContract(context, definition, findings);
        checkSlots(definition, findings);
    }

    /**
     * Interface rule 3, the unit's own part: a unit with entries returns, so it declares an exit, unless it is composed
     * into its caller. That only a unit with entries is the target of a call is checked at the call.
     */
    private void checkCalledUnitReturns(WorkflowDefinition definition, Findings findings) {
        if (!Units.declaredEntries(definition).isEmpty() && Units.declaredExits(definition).isEmpty()
                && !exemptions.returnsWithoutExit(definition)) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.INTERFACE_CALLED_UNIT)
                    .stateId(Units.unitStateId(definition))
                    .location(definition.frontmatter().location())
                    .message("the unit declares the entries %s but no exit; a called unit returns through an exit"
                            .formatted(Units.declaredEntries(definition)))
                    .build());
        }
    }

    /**
     * Interface rules 3 and 5 at a call: the callee declares entries, and the call names one of them, or omits it for a
     * callee with exactly one.
     */
    private static void checkCallEntry(StateNode state, StateBehavior.SubWorkflowCall call,
            WorkflowDefinition callee, Findings findings) {
        var entries = Units.declaredEntries(callee);
        if (entries.isEmpty()) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.INTERFACE_CALLED_UNIT)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the call targets '%s', which declares no entry; a unit without entries is never called"
                            .formatted(callee.id()))
                    .build());
            return;
        }
        var entry = call.entry();
        if (entry != null) {
            if (!entries.contains(entry)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.INTERFACE_CALL_ENTRY)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the call names the entry '%s', which '%s' does not declare; it declares %s"
                                .formatted(entry, callee.id(), entries))
                        .build());
            }
        } else if (entries.size() != 1) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.INTERFACE_CALL_ENTRY)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the call names no entry of '%s', which declares the entries %s; it names one of them"
                            .formatted(callee.id(), entries))
                    .build());
        }
    }

    private void checkSubWorkflowCallContract(CheckContext context, WorkflowDefinition definition, Findings findings) {
        for (var state : definition.states().values()) {
            var terminalOutcome = state.terminalOutcome();
            if (terminalOutcome != null && Units.STEPPED_OUT.equals(terminalOutcome.id())
                    && terminalOutcome.outcomeClass() != OutcomeClass.STEPPED_OUT) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the terminal '%s' declares the outcome 'stepped_out' with the class %s; only a terminal of class STEPPED_OUT declares it"
                                .formatted(state.id(), terminalOutcome.outcomeClass()))
                        .build());
            }

            if (definition.scope() == WorkflowScope.SUBWORKFLOW
                    && state.behavior() instanceof StateBehavior.InteractiveLinks links && !links.links().isEmpty()
                    && state.skillPath() == null) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the resting link state '%s' of a sub-workflow must declare a skill".formatted(state.id()))
                        .build());
            }

            if (!(state.behavior() instanceof StateBehavior.SubWorkflowCall)) {
                checkResultGuardOutsideCall(state, findings);
            }

            if (state.behavior() instanceof StateBehavior.SubWorkflowCall call) {
                var calleeOpt = catalog.find(call.subWorkflowId());
                if (calleeOpt.isEmpty()) {
                    findings.add(Violation.builder()
                            .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the called sub-workflow '%s' is not registered".formatted(call.subWorkflowId()))
                            .build());
                    continue;
                }
                var callee = calleeOpt.get();
                if (callee.scope() != WorkflowScope.SUBWORKFLOW) {
                    findings.add(Violation.builder()
                            .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the called workflow '%s' has scope %s, expected SUBWORKFLOW"
                                    .formatted(call.subWorkflowId(), callee.scope()))
                            .build());
                }

                checkCallEntry(state, call, callee, findings);

                // Rule 6: the exit contract of every sub-workflow is the exits its frontmatter declares plus the
                // control outcome stepped_out, which is part of it implicitly. Every call routes it, whatever the
                // callee's states are.
                var contractOutcomes = new LinkedHashSet<>(Units.declaredExits(callee));
                contractOutcomes.add(Units.STEPPED_OUT);
                var settled = context.settledOutcomes(state.id());

                // Rule 6: a result guard reads a field of the callee's result, so the callee declares a result
                // schema. Whether the field is a boolean or optional field of it is not checked (ADR 010).
                if (callee.resultSchema() == null) {
                    call.transitions().stream().filter(transition -> transition.resultGuard() != null)
                            .findFirst().ifPresent(transition -> findings.add(Violation.builder()
                            .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                            .stateId(state.id())
                            .location(transition.location())
                            .message("the call guards the outcome '%s' on the result of '%s', which declares no result schema"
                                    .formatted(transition.outcomeName(), call.subWorkflowId()))
                            .build()));
                }

                var outcomeCounts = new HashMap<String, Integer>();
                var resultGuardsOnDone = new ArrayList<ResultGuard>();
                for (var transition : call.transitions()) {
                    var outcome = transition.outcomeName();
                    outcomeCounts.put(outcome, outcomeCounts.getOrDefault(outcome, 0) + 1);
                    var resultGuard = transition.resultGuard();
                    if (resultGuard != null) {
                        if (!"done".equals(outcome)) {
                            findings.add(Violation.builder()
                                    .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                    .stateId(state.id())
                                    .location(transition.location())
                                    .message("a result guard is admitted only on the outcome 'done', but found on '%s'"
                                            .formatted(outcome))
                                    .build());
                        } else {
                            resultGuardsOnDone.add(resultGuard);
                        }
                    }
                    if (!contractOutcomes.contains(outcome)) {
                        findings.add(Violation.builder()
                                .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                .stateId(state.id())
                                .location(transition.location())
                                .message("the call routes the outcome '%s', which is not in the exit contract of '%s'"
                                        .formatted(outcome, call.subWorkflowId()))
                                .build());
                    }
                }

                for (var contractOutcome : contractOutcomes) {
                    int count = outcomeCounts.getOrDefault(contractOutcome, 0);
                    if (count == 0) {
                        if (!settled.contains(contractOutcome)) {
                            findings.add(Violation.builder()
                                    .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                    .stateId(state.id())
                                    .location(state.location())
                                    .message("the call does not route the exit outcome '%s' of '%s'"
                                            .formatted(contractOutcome, call.subWorkflowId()))
                                    .build());
                        }
                    } else if (count == 1 && !resultGuardsOnDone.isEmpty() && "done".equals(contractOutcome)) {
                        findings.add(Violation.builder()
                                .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                .stateId(state.id())
                                .location(state.location())
                                .message("the call routes the exit outcome 'done' of '%s' once under a result guard; a guarded 'done' is admitted only as the complementary pair"
                                        .formatted(call.subWorkflowId()))
                                .build());
                    } else if (count == 2) {
                        if (!"done".equals(contractOutcome) || resultGuardsOnDone.size() != 2
                                || !areComplementary(resultGuardsOnDone.get(0), resultGuardsOnDone.get(1))) {
                            findings.add(Violation.builder()
                                    .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                    .stateId(state.id())
                                    .location(state.location())
                                    .message("the call routes the exit outcome '%s' of '%s' multiple times"
                                            .formatted(contractOutcome, call.subWorkflowId()))
                                    .build());
                        }
                    } else if (count > 2 || (count > 1 && !"done".equals(contractOutcome))) {
                        findings.add(Violation.builder()
                                .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                .stateId(state.id())
                                .location(state.location())
                                .message("the call routes the exit outcome '%s' of '%s' multiple times"
                                        .formatted(contractOutcome, call.subWorkflowId()))
                                .build());
                    }
                }

                var declaredInputs = new LinkedHashMap<String, InputDecl>();
                for (var input : callee.frontmatter().inputs()) {
                    declaredInputs.put(input.name(), input);
                }
                for (var entry : call.paramBindings().entrySet()) {
                    var inputName = entry.getKey();
                    var callValue = entry.getValue();
                    var input = declaredInputs.get(inputName);
                    if (input == null) {
                        findings.add(Violation.builder()
                                .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                .stateId(state.id())
                                .location(state.location())
                                .message("the input binding '%s' names an undeclared input of '%s'"
                                        .formatted(inputName, call.subWorkflowId()))
                                .build());
                    } else if (callValue instanceof CallValue.SlotRef slotRef) {
                        checkSlotBinding(definition, state, call.subWorkflowId(), input, slotRef, findings);
                    } else {
                        checkInputValueMatch(state, call.subWorkflowId(), input, callValue, findings);
                    }
                }
                for (var input : declaredInputs.values()) {
                    if (input.required() && !call.paramBindings().containsKey(input.name())) {
                        findings.add(Violation.builder()
                                .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                .stateId(state.id())
                                .location(state.location())
                                .message("the call omits the required input '%s' of '%s'"
                                        .formatted(input.name(), call.subWorkflowId()))
                                .build());
                    }
                }
            }
        }
    }

    /**
     * Rule 6: a result guard reads the result of a called sub-workflow, so it sits only on the {@code done} of a call;
     * on the transition of any other state, its declared links included, it is refused.
     */
    private static void checkResultGuardOutsideCall(StateNode state, Findings findings) {
        for (var transition : UnitGraph.allTransitions(state.behavior())) {
            if (transition.resultGuard() != null) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                        .stateId(state.id())
                        .location(transition.location())
                        .message("a result guard is admitted only on the outcome 'done' of a call, but found on the outcome '%s' of the state '%s', which is no call"
                                .formatted(transition.outcomeName(), state.id()))
                        .build());
            }
        }
    }

    private static boolean areComplementary(ResultGuard g1, ResultGuard g2) {
        return g1.field().equals(g2.field()) && g1.negated() != g2.negated();
    }

    private static void checkInputValueMatch(StateNode state, String subWorkflowId, InputDecl input,
            CallValue value, Findings findings) {
        switch (input.type()) {
            case InputType.Enumeration(var allowedValues) -> {
                if (value instanceof CallValue.EnumValue(var enumVal)) {
                    if (!allowedValues.contains(enumVal)) {
                        findings.add(Violation.builder()
                                .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                .stateId(state.id())
                                .location(state.location())
                                .message("the value '%s' of input '%s' is not in the allowed enum values %s of '%s'"
                                        .formatted(enumVal, input.name(), allowedValues, subWorkflowId))
                                .build());
                    }
                } else {
                    findings.add(Violation.builder()
                            .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the input '%s' of '%s' expects an enum value, but found %s"
                                    .formatted(input.name(), subWorkflowId, value))
                            .build());
                }
            }
            case InputType.IntRange(var min, var max) -> {
                if (value instanceof CallValue.IntValue(var intVal)) {
                    var minVal = min != null ? min : Integer.MIN_VALUE;
                    var maxVal = max != null ? max : Integer.MAX_VALUE;
                    if (intVal < minVal || intVal > maxVal) {
                        findings.add(Violation.builder()
                                .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                .stateId(state.id())
                                .location(state.location())
                                .message("the integer value %d of input '%s' is out of range [%d..%d] for '%s'"
                                        .formatted(intVal, input.name(), minVal, maxVal, subWorkflowId))
                                .build());
                    }
                } else {
                    findings.add(Violation.builder()
                            .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the input '%s' of '%s' expects an int value, but found %s"
                                    .formatted(input.name(), subWorkflowId, value))
                            .build());
                }
            }
            case InputType.EnumList(var allowedValues) -> {
                if (value instanceof CallValue.EnumList(var listVals)) {
                    if (listVals.isEmpty()) {
                        findings.add(Violation.builder()
                                .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                .stateId(state.id())
                                .location(state.location())
                                .message("the input '%s' of '%s' must not be an empty list"
                                        .formatted(input.name(), subWorkflowId))
                                .build());
                    } else {
                        for (var elem : listVals) {
                            if (!allowedValues.contains(elem)) {
                                findings.add(Violation.builder()
                                        .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                        .stateId(state.id())
                                        .location(state.location())
                                        .message("the list value '%s' of input '%s' is not in the allowed enum values %s of '%s'"
                                                .formatted(elem, input.name(), allowedValues, subWorkflowId))
                                        .build());
                            }
                        }
                    }
                } else {
                    findings.add(Violation.builder()
                            .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the input '%s' of '%s' expects a list value, but found %s"
                                    .formatted(input.name(), subWorkflowId, value))
                            .build());
                }
            }
            case InputType.Text _, InputType.CommitMessage _, InputType.Path _, InputType.PathList _ -> {
                findings.add(Violation.builder()
                        .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the input '%s' of '%s' is a typed value and must be bound from a slot, not a literal"
                                .formatted(input.name(), subWorkflowId))
                        .build());
            }
        }
    }

    private void checkSlotBinding(WorkflowDefinition definition, StateNode state, String subWorkflowId,
            InputDecl input, CallValue.SlotRef slotRef, Findings findings) {
        var slot = definition.frontmatter().slots().stream()
                .filter(candidate -> candidate.name().equals(slotRef.name())).findFirst();
        if (slot.isEmpty()) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the slot '%s' bound to the input '%s' of '%s' is not declared in the frontmatter"
                            .formatted(slotRef.name(), input.name(), subWorkflowId))
                    .build());
            return;
        }
        if (!assignable(slot.get().type(), input.type())) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the type %s of the slot '%s' is not assignable to the input type %s of '%s'"
                            .formatted(slot.get().type().sourceText(), slotRef.name(), input.type().sourceText(),
                                    subWorkflowId))
                    .build());
        }
    }

    private void checkSlots(WorkflowDefinition definition, Findings findings) {
        var slotNames = new LinkedHashSet<String>();
        for (var slot : definition.frontmatter().slots()) {
            slotNames.add(slot.name());
        }
        var graph = UnitGraph.of(definition);
        var fillers = new LinkedHashMap<String, Set<String>>();
        var readers = new LinkedHashMap<String, Set<String>>();
        var doubled = new LinkedHashMap<String, Set<String>>();
        for (var state : definition.states().values()) {
            var fills = state.fills();
            if (fills == null) {
                continue;
            }
            if (!slotNames.contains(fills.slotName())) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the fills clause of '%s' names an undeclared slot '%s'"
                                .formatted(state.id(), fills.slotName()))
                        .build());
            }
            var isFiller = state.behavior() instanceof StateBehavior.ModelJob
                    || state.behavior() instanceof StateBehavior.InteractiveLinks;
            if (!isFiller) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the fills clause of '%s' is on a state that never fills a slot; only a task or an operator wait fills one"
                                .formatted(state.id()))
                        .build());
            } else {
                fillers.computeIfAbsent(fills.slotName(), name -> new LinkedHashSet<>()).add(state.id());
            }
            if (state.behavior() instanceof StateBehavior.InteractiveLinks links) {
                var found = links.links().stream().anyMatch(link -> link.freeParams().stream()
                        .anyMatch(param -> param.name().equals(fills.fromParam())));
                if (!found) {
                    findings.add(Violation.builder()
                            .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the fills clause of '%s' names the from-parameter '%s', which no operator link declares"
                                    .formatted(state.id(), fills.fromParam()))
                            .build());
                }
            }
        }
        for (var state : definition.states().values()) {
            if (!(state.behavior() instanceof StateBehavior.SubWorkflowCall call)) {
                continue;
            }
            for (var value : call.paramBindings().values()) {
                if (!(value instanceof CallValue.SlotRef slotRef) || !slotNames.contains(slotRef.name())) {
                    continue;
                }
                var filling = fillers.getOrDefault(slotRef.name(), Set.of());
                if (filling.isEmpty()) {
                    findings.add(Violation.builder()
                            .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the slot '%s' read at the call in '%s' is never filled in the unit"
                                    .formatted(slotRef.name(), state.id()))
                            .build());
                } else if (!dominatedByAny(graph, definition.startingStates(), filling, state.id())) {
                    findings.add(Violation.builder()
                            .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the slot '%s' read at the call in '%s' is not filled on every path that reaches it"
                                    .formatted(slotRef.name(), state.id()))
                            .build());
                }
                var readersOfSlot = readers.computeIfAbsent(slotRef.name(), name -> new LinkedHashSet<>());
                if (!readersOfSlot.add(state.id())) {
                    doubled.computeIfAbsent(slotRef.name(), name -> new LinkedHashSet<>()).add(state.id());
                }
            }
        }
        for (var entry : readers.entrySet()) {
            var filling = fillers.getOrDefault(entry.getKey(), Set.of());
            if (filling.isEmpty()) {
                continue;
            }
            for (var reader : entry.getValue()) {
                if (doubled.getOrDefault(entry.getKey(), Set.of()).contains(reader)
                        || onFillFreeCycle(graph, filling, reader)) {
                    reportSecondRead(definition, entry.getKey(), reader, reader, findings);
                }
                for (var earlier : entry.getValue()) {
                    if (!earlier.equals(reader) && !dominatedByAny(graph, Set.of(earlier), filling, reader)) {
                        reportSecondRead(definition, entry.getKey(), reader, earlier, findings);
                    }
                }
            }
        }
    }

    /**
     * Whether a state reaches itself again without passing one of the given filling states: the read on the way back
     * would find the value the read at that state consumed.
     *
     * @param graph      the unit graph
     * @param dominators the states that fill the slot
     * @param state      the state that reads it
     * @return whether a fill-free path of at least one transition leads from the state back to it
     */
    private static boolean onFillFreeCycle(UnitGraph graph, Set<String> dominators, String state) {
        var seen = new LinkedHashSet<String>();
        var queue = new ArrayDeque<String>();
        for (var next : graph.successors(state)) {
            if (!dominators.contains(next) && seen.add(next)) {
                queue.add(next);
            }
        }
        while (!queue.isEmpty()) {
            var current = queue.poll();
            if (current.equals(state)) {
                return true;
            }
            for (var next : graph.successors(current)) {
                if (!dominators.contains(next) && seen.add(next)) {
                    queue.add(next);
                }
            }
        }
        return false;
    }

    /**
     * Reports a read of a slot at a state after another read of it, with the two states named.
     *
     * @param unit    the unit under check, for the location of the later read
     * @param slot    the slot read twice
     * @param later   the state that reads it second
     * @param earlier the state that read it first
     */
    private static void reportSecondRead(WorkflowDefinition unit, String slot, String later, String earlier,
            Findings findings) {
        findings.add(Violation.builder()
                .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                .stateId(later)
                .location(unit.states().get(later).location())
                .message("the slot '%s' is read at '%s' after the read at '%s'; the first read consumes it"
                        .formatted(slot, later, earlier))
                .build());
    }

    /**
     * Whether every path from one of the starting states to the target passes one of the dominators.
     * <p>
     * The dominance is over states: it proves that the call is reached through a state that fills the slot, and it
     * cannot express the outcome a task settlement carried. The engine closes that dimension at run time: only the
     * outcome {@code submitted} fills a slot, and a call that binds an unfilled slot is refused with
     * {@code precondition_unmet} / {@code input_unbound}.
     *
     * @param graph        the graph of the unit
     * @param starts       the states the unit is entered at
     * @param dominators   the states one of which every path must pass
     * @param target       the state that must be dominated
     * @return whether one of the dominators dominates the target
     */
    private static boolean dominatedByAny(UnitGraph graph, Collection<String> starts, Set<String> dominators,
            String target) {
        if (dominators.contains(target)) {
            return true;
        }
        if (starts.contains(target)) {
            return false;
        }
        var seen = new LinkedHashSet<>(starts);
        var queue = new ArrayDeque<>(starts.stream().filter(start -> !dominators.contains(start)).toList());
        while (!queue.isEmpty()) {
            var current = queue.poll();
            for (var next : graph.successors(current)) {
                if (dominators.contains(next)) {
                    continue;
                }
                if (next.equals(target)) {
                    return false;
                }
                if (seen.add(next)) {
                    queue.add(next);
                }
            }
        }
        return true;
    }

    private static boolean assignable(InputType slotType, InputType inputType) {
        return switch (slotType) {
            case InputType.Enumeration(var values) -> inputType instanceof InputType.Enumeration(var admitted)
                    && admitted.containsAll(values);
            case InputType.IntRange(var min, var max) -> inputType instanceof InputType.IntRange(var low, var high)
                    && (low == null || min != null && min >= low) && (high == null || max != null && max <= high);
            case InputType.EnumList(var values) -> inputType instanceof InputType.EnumList(var admitted)
                    && admitted.containsAll(values);
            case InputType.Text(var min, var max) -> inputType instanceof InputType.Text(var low, var high)
                    && (low == null || min != null && min >= low) && (high == null || max != null && max <= high);
            case InputType.CommitMessage(var min, var max) -> inputType instanceof InputType.CommitMessage(var low, var high)
                    && (low == null || min != null && min >= low) && (high == null || max != null && max <= high);
            case InputType.Path _ -> inputType instanceof InputType.Path;
            case InputType.PathList(var min, var max) -> inputType instanceof InputType.PathList(var low, var high)
                    && (low == null || min != null && min >= low) && (high == null || max != null && max <= high);
        };
    }
}
