/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.workflow.ast.InputDecl;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.UnitFrontmatter;
import de.planmarshall.workflow.ast.UnitType;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.verify.CompiledInvariants.Check;
import de.planmarshall.workflow.verify.CompiledInvariants.Context;
import de.planmarshall.workflow.verify.check.PlanVocabulary;

/**
 * The general invariants every project unit satisfies, {@code INV-GEN-1} to {@code INV-GEN-5} (PM-IMPL-5).
 * <ul>
 * <li>{@link InvariantId#INV_GEN_1}: every violation of the static verifier (Rules 1-12) is reported, except the Rule 9
 * part of the plan unit, which is {@link InvariantId#INV_FIN_3}; the unit's scope and start state equal those of the
 * default unit, and so do its type (a composed plan instance against the workflow or recipe it is composed from
 * excepted, never a project replacement), its
 * entries, its exits, its inputs and its entry bindings (each difference names the differing element) and its terminal
 * states, each with its outcome and class. That no transition targets
 * {@code plan.aborted} is Rule 3's part of the verifier's result.</li>
 * <li>{@link InvariantId#INV_GEN_2}, tree part: a terminal with the outcome {@code waived} exists only in a remediation
 * unit, and a state that routes the outcome {@code waived} or {@code all_waived} of its own primitive runs a primitive
 * that declares at least one waivable gate. The rest is the named hook of the invariant.</li>
 * <li>{@link InvariantId#INV_GEN_3}: no state is named after a condition kind or a reserved state identifier
 * ({@code <phase>.blocked}, {@code <phase>.footprint-violation}, {@code <phase>.config-drift}), and no transition
 * targets one.</li>
 * <li>{@link InvariantId#INV_GEN_4}, tree part: every state that lies on every path of the default unit into its
 * success terminals is a state of the unit and lies on every path of the unit into its success terminals. The rest is
 * the named hook of the invariant.</li>
 * <li>{@link InvariantId#INV_GEN_5}: the unit is not {@code worker-task}, defines no state of it and calls it nowhere;
 * it has no resting {@code link} state and no question state with declared links; every {@code job llm} state routes
 * {@code lost} to no terminal of class {@code success} (except {@code adjudicate.vote}, whose {@code lost} ends
 * {@code adjudicate.escalated}), and to the same state as the default unit where that declares the route.</li>
 * </ul>
 *
 * @since 0.1
 */
@UtilityClass
final class GeneralInvariants {

    /** The task protocol unit, compiled only; no unit defines, calls or replaces it. */
    static final String WORKER_TASK = "worker-task";

    /** The outcome of a primitive or a sub-workflow that admits a failure through a consumed waiver. */
    static final String WAIVED = "waived";

    /** The outcome of a gather job whose every failure is covered by a consumed waiver. */
    static final String ALL_WAIVED = "all_waived";

    /** The vote state of the adjudication unit, the one task state whose {@code lost} ends in a success terminal. */
    static final String ADJUDICATE_VOTE = "adjudicate.vote";

    /** The terminal the {@code lost} of {@link #ADJUDICATE_VOTE} ends in. */
    static final String ADJUDICATE_ESCALATED = "adjudicate.escalated";

    private static final Set<String> WAIVER_OUTCOMES = Set.of(WAIVED, ALL_WAIVED);

    static Map<InvariantId, Check> checks() {
        return Map.of(
                InvariantId.INV_GEN_1, GeneralInvariants::rulesScopeAndTerminals,
                InvariantId.INV_GEN_2, GeneralInvariants::waiverDataFlow,
                InvariantId.INV_GEN_3, GeneralInvariants::conditionOverlays,
                InvariantId.INV_GEN_4, GeneralInvariants::noGuaranteeWeakening,
                InvariantId.INV_GEN_5, GeneralInvariants::modelWorkOnlyAsTasks);
    }

    private static void rulesScopeAndTerminals(Context context) {
        var id = InvariantId.INV_GEN_1;
        CompiledInvariants.ruleViolations(context.unit(), context.rules()).stream()
                .filter(violation -> violation.id() == id).forEach(context.found()::add);
        var unit = context.unit();
        var reference = context.reference();
        if (unit.scope() != reference.scope()) {
            context.reportUnit(id, "the scope %s differs from the scope %s of the default unit".formatted(unit.scope(),
                    reference.scope()));
        }
        if (!Objects.equals(unit.startState(), reference.startState())) {
            context.reportUnit(id, "the start state %s differs from the start state %s of the default unit"
                    .formatted(describeStart(unit.startState()), describeStart(reference.startState())));
        }
        compareInterface(context, unit, reference);
        for (var terminal : context.referenceOwnStates()) {
            if (Context.isTerminal(terminal) && context.ownState(terminal.id()).filter(Context::isTerminal).isEmpty()) {
                context.reportUnit(id, "the terminal state '%s' of the default unit is missing".formatted(terminal.id()));
            }
        }
        for (var state : context.ownStates()) {
            if (!Context.isTerminal(state)) {
                continue;
            }
            var counterpart = context.referenceOwnState(state.id()).filter(Context::isTerminal);
            if (counterpart.isEmpty()) {
                context.reportState(id, state, "the terminal state '%s' is not a terminal state of the default unit"
                        .formatted(state.id()));
            } else if (!Objects.equals(counterpart.get().terminalOutcome(), state.terminalOutcome())) {
                context.reportState(id, state, "the terminal state '%s' reports %s, the default unit %s"
                        .formatted(state.id(), describe(state), describe(counterpart.get())));
            }
        }
    }

    /**
     * INV-GEN-1, the interface: the type, the entries, the exits, the inputs and the entry bindings of the unit equal
     * those of the default unit it replaces; each difference is reported once and names the differing element. The
     * descriptions of the entries, the exits and the inputs are not compared.
     */
    private static void compareInterface(Context context, WorkflowDefinition unit, WorkflowDefinition reference) {
        var id = InvariantId.INV_GEN_1;
        var type = unit.frontmatter().type();
        var referenceType = reference.frontmatter().type();
        if (type != referenceType && !(context.composedInstance() && isInstanceOf(type, referenceType))) {
            context.reportUnit(id, "the type '%s' differs from the type '%s' of the default unit"
                    .formatted(type.wireName(), referenceType.wireName()));
        }
        var entries = names(unit.frontmatter().entries());
        var referenceEntries = names(reference.frontmatter().entries());
        if (!entries.equals(referenceEntries)) {
            context.reportUnit(id, "the entries %s differ from the entries %s of the default unit"
                    .formatted(entries, referenceEntries));
        }
        var exits = names(unit.frontmatter().exits());
        var referenceExits = names(reference.frontmatter().exits());
        if (!exits.equals(referenceExits)) {
            context.reportUnit(id, "the exits %s differ from the exits %s of the default unit"
                    .formatted(exits, referenceExits));
        }
        var bindings = bindings(unit);
        var referenceBindings = bindings(reference);
        if (!bindings.equals(referenceBindings)) {
            context.reportUnit(id, "the entry bindings %s differ from the entry bindings %s of the default unit"
                    .formatted(bindings, referenceBindings));
        }
        compareInputs(context, unit, reference);
    }

    /**
     * INV-GEN-1, the inputs of the interface: the name, the type, the optional form, the default and the fallback of
     * every input, in declaration order. A copy that loosens a type or drops an input is refused, and the refusal names
     * the input. The description is not compared: it is shown to the caller, not a part of the contract.
     */
    private static void compareInputs(Context context, WorkflowDefinition unit, WorkflowDefinition reference) {
        var id = InvariantId.INV_GEN_1;
        var inputs = unit.frontmatter().inputs();
        var referenceInputs = reference.frontmatter().inputs();
        var referenceByName = new LinkedHashMap<String, InputDecl>();
        referenceInputs.forEach(input -> referenceByName.put(input.name(), input));
        var names = new LinkedHashSet<String>();
        inputs.forEach(input -> names.add(input.name()));
        referenceByName.keySet().stream().filter(name -> !names.contains(name))
                .forEach(name -> context.reportUnit(id, "the input '%s' of the default unit is missing".formatted(name)));
        for (var input : inputs) {
            var template = referenceByName.get(input.name());
            if (template == null) {
                context.reportUnit(id, "the input '%s' is not part of the interface of the default unit"
                        .formatted(input.name()));
            } else if (!sameInterface(input, template)) {
                context.reportUnit(id, "the input '%s' differs from the input of the default unit"
                        .formatted(input.name()));
            }
        }
        var kept = inputs.stream().map(InputDecl::name).filter(referenceByName::containsKey).toList();
        var expectedOrder = referenceInputs.stream().map(InputDecl::name).filter(kept::contains).toList();
        if (!kept.equals(expectedOrder)) {
            context.reportUnit(id, "the inputs %s are declared in another order than the inputs %s of the default unit"
                    .formatted(kept, expectedOrder));
        }
    }

    /** @return whether two inputs declare the same contract: name aside, the type, the optional form, default and fallback */
    private static boolean sameInterface(InputDecl input, InputDecl reference) {
        return input.type().equals(reference.type()) && input.optional() == reference.optional()
                && Objects.equals(input.defaultValue(), reference.defaultValue())
                && Objects.equals(input.fallback(), reference.fallback());
    }

    /**
     * A plan instance declares the type {@code instance} and is checked against the template it is composed from, the
     * plan unit of the type {@code workflow} or a recipe's workflow (Workflow DSL, Plan Instance); that difference of
     * type is the composition's, not a replacement's. It is consulted only when the checker was built for
     * {@link CompiledInvariants.Subject#COMPOSED_INSTANCE}; a project replacement of the type {@code instance} is
     * refused like any other difference of type.
     *
     * @return {@code true} when the unit is an instance and the default unit a template of one
     */
    private static boolean isInstanceOf(UnitType type, UnitType referenceType) {
        return type == UnitType.INSTANCE && (referenceType == UnitType.WORKFLOW || referenceType == UnitType.RECIPE);
    }

    /** @return the names of the entries or exits, in declaration order */
    private static List<String> names(List<UnitFrontmatter.InterfaceElement> elements) {
        return elements.stream().map(UnitFrontmatter.InterfaceElement::name).toList();
    }

    /** @return the state each entry of the unit binds, by entry, in declaration order */
    private static Map<String, String> bindings(WorkflowDefinition unit) {
        var bindings = new LinkedHashMap<String, String>();
        unit.entryBindings().forEach((entry, binding) -> bindings.put(entry, binding.stateId()));
        return bindings;
    }

    /** Names an optional start state for a message: quoted, or {@code none} for a unit that binds entries instead. */
    private static String describeStart(@Nullable String startState) {
        return startState != null ? "'%s'".formatted(startState) : "none";
    }

    private static String describe(StateNode terminal) {
        var outcome = terminal.terminalOutcome();
        return outcome != null ? "'%s' of class %s".formatted(outcome.id(), outcome.outcomeClass()) : "no outcome";
    }

    private static void waiverDataFlow(Context context) {
        var id = InvariantId.INV_GEN_2;
        for (var state : context.states()) {
            var remediationUnit = context.ownerOf(state)
                    .filter(owner -> owner.startsWith(CompiledInvariants.REMEDIATION_PREFIX)).isPresent();
            var waivedTerminal = Context.isTerminal(state)
                    && Context.reports(state, WAIVED);
            if (waivedTerminal && !remediationUnit) {
                context.reportState(id, state, "the terminal '%s' ends a waived path outside a remediation unit"
                        .formatted(state.id()));
            }
            var routesWaiver = Context.primitiveId(state).isPresent() && Context.transitions(state).stream()
                    .anyMatch(transition -> WAIVER_OUTCOMES.contains(transition.outcomeName()));
            if (routesWaiver) {
                context.primitive(state).filter(primitive -> primitive.waivableGates().isEmpty())
                        .ifPresent(primitive -> context.reportState(id, state,
                                "the state '%s' admits a failure as waived, but its primitive '%s' declares no waivable gate"
                                        .formatted(state.id(), primitive.id())));
            }
        }
    }

    private static void conditionOverlays(Context context) {
        var id = InvariantId.INV_GEN_3;
        for (var state : context.states()) {
            if (PlanVocabulary.isReservedTarget(state.id())) {
                context.reportState(id, state, "the state '%s' is named after a condition or a reserved state"
                        .formatted(state.id()));
            }
            for (var transition : Context.transitions(state)) {
                if (PlanVocabulary.isReservedTarget(transition.targetStateId())) {
                    context.reportTransition(id, state, transition,
                            "the transition '%s' targets the condition or reserved state '%s'"
                                    .formatted(transition.outcomeName(), transition.targetStateId()));
                }
            }
        }
    }

    private static void noGuaranteeWeakening(Context context) {
        context.requireDominatorsOf(InvariantId.INV_GEN_4,
                state -> Context.isTerminalOfClass(state, OutcomeClass.SUCCESS),
                state -> !Context.isTerminal(state));
    }

    private static void modelWorkOnlyAsTasks(Context context) {
        var id = InvariantId.INV_GEN_5;
        var unit = context.unit();
        if (WORKER_TASK.equals(unit.id())) {
            context.reportUnit(id, "the unit replaces the compiled unit '%s'".formatted(WORKER_TASK));
        }
        for (var state : context.states()) {
            if (state.id().startsWith(WORKER_TASK + ".")) {
                context.reportState(id, state, "the state '%s' defines a state of '%s'".formatted(state.id(),
                        WORKER_TASK));
            }
            Context.callee(state).filter(WORKER_TASK::equals).ifPresent(callee -> context.reportState(id, state,
                    "the state '%s' calls '%s'".formatted(state.id(), WORKER_TASK)));
            switch (state.behavior()) {
                case StateBehavior.ModelJob _ -> conservativeLost(context, state);
                default -> {
                    // no model work of its own; an operator wait is no model work
                }
            }
        }
    }

    private static void conservativeLost(Context context, StateNode state) {
        for (var transition : Context.transitionsOn(state, CompiledInvariants.LOST)) {
            checkLostTransition(context, state, transition);
        }
    }

    /**
     * Checks one {@code lost} transition of a model-job state: the vote of the adjudication routes it to the
     * escalation, no other state ends it in a success terminal, and every other state routes it as the default unit
     * does.
     */
    private static void checkLostTransition(Context context, StateNode state, OutcomeTransition transition) {
        var id = InvariantId.INV_GEN_5;
        var target = transition.targetStateId();
        if (ADJUDICATE_VOTE.equals(state.id())) {
            if (!ADJUDICATE_ESCALATED.equals(target)) {
                context.reportTransition(id, state, transition, "the outcome 'lost' of '%s' routes to '%s', not to '%s'"
                        .formatted(state.id(), target, ADJUDICATE_ESCALATED));
            }
            return;
        }
        var successTerminal = context.state(target)
                .filter(targetState -> Context.isTerminalOfClass(targetState, OutcomeClass.SUCCESS)).isPresent();
        if (successTerminal) {
            context.reportTransition(id, state, transition,
                    "the outcome 'lost' of '%s' ends in the success terminal '%s'".formatted(state.id(), target));
            return;
        }
        context.referenceState(state.id())
                .flatMap(counterpart -> Context.transitionsOn(counterpart, CompiledInvariants.LOST).stream()
                        .findFirst())
                .filter(conservative -> !conservative.targetStateId().equals(target))
                .ifPresent(conservative -> context.reportTransition(id, state, transition,
                        "the outcome 'lost' of '%s' routes to '%s', the default unit's conservative route to '%s'"
                                .formatted(state.id(), target, conservative.targetStateId())));
    }
}
