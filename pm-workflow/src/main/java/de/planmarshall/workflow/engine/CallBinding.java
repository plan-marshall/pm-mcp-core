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
import java.util.Optional;
import java.util.Set;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.CommandId;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.InternalFaultException.Reason;
import de.planmarshall.core.store.ConfinementOutcome;
import de.planmarshall.core.store.PathConfinement;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkspaceRoots;
import de.planmarshall.workflow.ast.ArgSource;
import de.planmarshall.workflow.ast.CallFrame;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.InputDecl;
import de.planmarshall.workflow.ast.InputType;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.input.InputValidator;

/**
 * The binding of the inputs of a call: every input of the callee is resolved in the order of ADR
 * {@code workflow-dsl/014}, a slot reference is resolved to the slot's value and consumed, every value is validated
 * against the input's closed type, and the frame of the call is built with the provenance of each value. A refusal is
 * a value, the facts of the condition {@code precondition_unmet}; the binding changes neither the status nor the
 * call stack.
 *
 * @since 0.1
 */
final class CallBinding {

    private static final String FACT_REASON = "reason";
    private static final String FACT_INPUT = "input";
    private static final String FACT_RULE = "rule";
    private static final String INPUT_REFUSED = "input_refused";

    private final EngineParts parts;
    private final Advance advance;
    private final @Nullable InputBindingContext bindingContext;

    /**
     * @param parts   what the engine was built with
     * @param advance the advance whose status holds the slots a call may bind
     */
    CallBinding(EngineParts parts, Advance advance) {
        this.parts = Objects.requireNonNull(parts, "parts");
        this.advance = Objects.requireNonNull(advance, "advance");
        this.bindingContext = parts.ports().bindingContext();
    }

    /** The outcome of binding one call: the frame to push, or the facts of a refusal. */
    sealed interface Binding {

        /**
         * The call bound.
         *
         * @param frame        the frame of the call
         * @param entryStateId the state of the callee the entry of the call binds
         * @param slots        the slots of the scope without those the call consumed
         */
        record Bound(CallFrame frame, String entryStateId, Map<String, WorkflowStatus.Slot> slots)
                implements Binding {
        }

        /** @param facts the facts of the refusal */
        record Refused(Map<String, String> facts) implements Binding {
        }
    }

    /**
     * Binds a call.
     *
     * @param node          the calling state
     * @param call          the call
     * @param declaringUnit the unit that declares the calling state, and the slots the call site may bind
     * @param callee        the called unit
     * @return the frame of the call with the entry state and the remaining slots, or the facts of the refusal
     * @throws InternalFaultException if the call names an entry the callee does not bind, or none where the callee
     *                                binds several
     */
    Binding bind(StateNode node, StateBehavior.SubWorkflowCall call, WorkflowDefinition declaringUnit,
            WorkflowDefinition callee) {
        var entry = entryOf(callee, call);
        var declared = callee.frontmatter().inputs().stream().map(InputDecl::name).toList();
        for (var name : call.paramBindings().keySet()) {
            if (!declared.contains(name)) {
                return new Binding.Refused(facts("undeclared_param", callee, name));
            }
        }
        var slots = new LinkedHashMap<>(advance.status().slots());
        var bound = new LinkedHashMap<String, CallValue>();
        var sources = new LinkedHashMap<String, ArgSource>();
        for (var input : callee.frontmatter().inputs()) {
            var resolution = resolve(declaringUnit, callee, input, call.paramBindings(), slots);
            if (resolution instanceof Resolution.Refused(var facts)) {
                return new Binding.Refused(facts);
            }
            if (resolution instanceof Resolution.Bound(var value, var source)) {
                var refusal = validate(callee, input, value);
                if (refusal.isPresent()) {
                    return new Binding.Refused(refusal.get());
                }
                bound.put(input.name(), value);
                sources.put(input.name(), source);
            }
        }
        var frame = CallFrame.builder()
                .callerWorkflowId(declaringUnit.id())
                .callerStateId(node.id())
                .subWorkflowId(callee.id())
                .entry(entry)
                .boundArgs(bound)
                .argSources(sources)
                .commandId(CommandId.random(parts.ports().ids()))
                .correlationId(advance.correlationId())
                .pushedAt(parts.clock().now().toString())
                .build();
        return new Binding.Bound(frame, callee.entryBindings().get(entry).stateId(), slots);
    }

    /** The resolution of one input of a call: a value with its provenance, an absent optional input, or a refusal. */
    private sealed interface Resolution {

        /** @param value the value to bind @param source its provenance */
        record Bound(CallValue value, ArgSource source) implements Resolution {
        }

        /** An input whose absence the optional form admits. */
        record Absent() implements Resolution {
        }

        /** @param facts the facts of the refusal */
        record Refused(Map<String, String> facts) implements Resolution {
        }
    }

    /**
     * Resolves one input of the callee in the order of ADR {@code workflow-dsl/014}: the value the call site binds,
     * the value of the {@code input_fallback} configuration key, the compiled default, and absence under {@code ?}.
     *
     * @param declaringUnit the unit that declares the slot the call site may bind
     * @param callee        the called unit
     * @param input         the input to resolve
     * @param bindings      the values the call site binds
     * @param slots         the slots of the scope, from which a bound slot is consumed
     * @return the resolution
     */
    private Resolution resolve(WorkflowDefinition declaringUnit, WorkflowDefinition callee, InputDecl input,
            Map<String, CallValue> bindings, Map<String, WorkflowStatus.Slot> slots) {
        var bound = bindings.get(input.name());
        if (bound instanceof CallValue.SlotRef(var name)) {
            return resolveSlot(declaringUnit, callee, input, name, slots);
        }
        if (bound != null) {
            return new Resolution.Bound(bound, new ArgSource(ArgSource.LITERAL, null));
        }
        if (input.fallback() != null) {
            if (bindingContext == null && !input.optional() && input.defaultValue() == null) {
                return new Resolution.Refused(refused(callee, input, InputValidator.RULE_NO_CONTEXT));
            }
            var configured = bindingContext == null ? Optional.<String>empty()
                    : bindingContext.configValue(input.fallback());
            if (configured.isPresent()) {
                var parsed = InputValidator.parse(input.type(), configured.get());
                if (parsed.refusal() != null) {
                    return new Resolution.Refused(refused(callee, input, parsed.refusal().ruleId()));
                }
                return new Resolution.Bound(parsed.value(), new ArgSource(ArgSource.CONFIG, input.fallback()));
            }
        }
        if (input.defaultValue() != null) {
            return new Resolution.Bound(input.defaultValue(), new ArgSource(ArgSource.DEFAULT, null));
        }
        if (input.optional()) {
            return new Resolution.Absent();
        }
        return new Resolution.Refused(facts("missing_param", callee, input.name()));
    }

    /** Resolves an input the call site binds to a slot: the slot's value, parsed by the input's type, and consumed. */
    private static Resolution resolveSlot(WorkflowDefinition declaringUnit, WorkflowDefinition callee, InputDecl input,
            String slotName, Map<String, WorkflowStatus.Slot> slots) {
        var slot = slots.remove(declaringUnit.id() + ":" + slotName);
        if (slot == null) {
            return new Resolution.Refused(facts("input_unbound", callee, input.name()));
        }
        var parsed = InputValidator.parse(input.type(), slot.value());
        if (parsed.refusal() != null) {
            return new Resolution.Refused(refused(callee, input, parsed.refusal().ruleId()));
        }
        return new Resolution.Bound(parsed.value(), new ArgSource(slot.source(), slot.sourceRef()));
    }

    /**
     * Validates a bound value against the closed type of the callee's input, the confinement and the staging set.
     *
     * @return the facts of the refusal, empty when the value is accepted
     */
    private Optional<Map<String, String>> validate(WorkflowDefinition callee, InputDecl input, CallValue value) {
        var type = input.type();
        if (type instanceof InputType.PathList && value instanceof CallValue.EnumList(var texts) && texts.isEmpty()) {
            return Optional.of(refused(callee, input, InputValidator.RULE_EMPTY));
        }
        var refusal = InputValidator.validate(type, value);
        if (refusal.isPresent()) {
            return Optional.of(refused(callee, input, refusal.get().ruleId()));
        }
        if (type instanceof InputType.Path && value instanceof CallValue.EnumValue(var text)) {
            return confined(text) ? Optional.empty() : Optional.of(refused(callee, input, confinementRule(text)));
        }
        if (type instanceof InputType.PathList && value instanceof CallValue.EnumList(var texts)) {
            for (var text : texts) {
                if (!confined(text)) {
                    return Optional.of(refused(callee, input, confinementRule(text)));
                }
            }
        }
        return Optional.empty();
    }

    /**
     * @param text a path that passed the syntactic rules
     * @return whether the path is confined to the worktree and belongs to the staging set
     */
    private boolean confined(String text) {
        if (bindingContext == null) {
            return false;
        }
        var roots = new WorkspaceRoots(bindingContext.worktreeRoot(), Set.of());
        if (!(PathConfinement.confine(roots, text) instanceof ConfinementOutcome.Confined)) {
            return false;
        }
        return bindingContext.stagingSet().contains(text);
    }

    private String confinementRule(String text) {
        if (bindingContext == null) {
            return InputValidator.RULE_PATH_NO_CONTEXT;
        }
        var roots = new WorkspaceRoots(bindingContext.worktreeRoot(), Set.of());
        return PathConfinement.confine(roots, text) instanceof ConfinementOutcome.Confined
                ? InputValidator.RULE_PATH_STAGING
                : InputValidator.RULE_PATH_CONFINEMENT;
    }

    /**
     * The facts of a refusal that names its reason and the input: an argument the callee does not declare
     * ({@code undeclared_param}), a slot the call binds that holds no value ({@code input_unbound}), and a required
     * input no source supplied ({@code missing_param}).
     */
    private static Map<String, String> facts(String reason, WorkflowDefinition callee, String inputName) {
        var facts = new LinkedHashMap<String, String>();
        facts.put(FACT_REASON, reason);
        facts.put(FACT_INPUT, callee.id() + ".input." + inputName);
        return facts;
    }

    /** The facts of a value a rule refuses, the rule that reads no binding context among them. */
    private static Map<String, String> refused(WorkflowDefinition callee, InputDecl input, String rule) {
        var facts = facts(INPUT_REFUSED, callee, input.name());
        facts.put(FACT_RULE, rule);
        return facts;
    }

    /**
     * The entry a call goes through, which its frame records and whose bound state the call enters: the entry the
     * call names, or the callee's sole entry when the call names none.
     */
    private static String entryOf(WorkflowDefinition callee, StateBehavior.SubWorkflowCall call) {
        var bindings = callee.entryBindings();
        var entry = call.entry();
        if (entry != null) {
            if (!bindings.containsKey(entry)) {
                throw EngineParts.fault(Reason.UNRESOLVED_NAME, "the sub-workflow '%s' binds no entry '%s'",
                        callee.id(), entry);
            }
            return entry;
        }
        if (bindings.size() != 1) {
            throw EngineParts.fault(Reason.UNRESOLVED_NAME,
                    "the call of '%s' names no entry, and the callee binds %s entries", callee.id(), bindings.size());
        }
        return bindings.keySet().iterator().next();
    }
}
