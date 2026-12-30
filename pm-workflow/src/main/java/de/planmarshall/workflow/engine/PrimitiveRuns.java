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

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.StringJoiner;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.CommandId;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.InternalFaultException.Reason;
import de.planmarshall.core.spi.Command;
import de.planmarshall.core.spi.CommandSettlement;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveResult;
import de.planmarshall.core.spi.WorkflowExecutionContext;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.StateNode;

/**
 * Runs the primitive of a state as a command and routes its outcome: the transition of the returned outcome is taken,
 * or the condition its reason maps to is raised instead of it. Either exit appends one {@link CommandSettlement} to
 * the advance.
 *
 * @since 0.1
 */
final class PrimitiveRuns {

    /** The characters a fact of a condition a reason raises carries at most, the cut marker included. */
    private static final int MAX_FACT_LENGTH = 256;

    /** The elements of a collection fact of a condition a reason raises that are rendered at most. */
    private static final int MAX_FACT_ELEMENTS = 50;

    /** The marker that ends a cut fact or a collection fact with elements left out. */
    private static final String ELLIPSIS = "…";

    /** The fact naming the primitive whose reason raised a condition. */
    private static final String FACT_PRIMITIVE = "primitive";

    /** The fact naming the outcome whose reason raised a condition. */
    private static final String FACT_OUTCOME = "outcome";

    /** The fact naming the reason that raised a condition. */
    private static final String FACT_REASON = "reason";

    private final EngineParts parts;
    private final Advance advance;
    private final Frames frames;
    private final StatePassage passage;

    /**
     * @param parts   what the engine was built with
     * @param advance the advance the commands run in
     * @param frames  the call stack of the advance, whose top frame keeps the facts a primitive returns
     * @param passage what the scope does when a state is left
     */
    PrimitiveRuns(EngineParts parts, Advance advance, Frames frames, StatePassage passage) {
        this.parts = Objects.requireNonNull(parts, "parts");
        this.advance = Objects.requireNonNull(advance, "advance");
        this.frames = Objects.requireNonNull(frames, "frames");
        this.passage = Objects.requireNonNull(passage, "passage");
    }

    /**
     * What running a primitive ends in: the target of the transition of its outcome, or the condition its reason
     * maps to, raised instead of the transition.
     */
    sealed interface PrimitiveRun {

        /**
         * The transition of the outcome is taken.
         *
         * @param targetStateId the target of the transition
         * @param spawnedJobId  the job a job-starting outcome reported, which the job state the transition enters
         *                      binds; {@code null} for none
         */
        record Routed(String targetStateId, @Nullable String spawnedJobId) implements PrimitiveRun {
        }

        /**
         * The condition the reason maps to is raised instead of the transition.
         *
         * @param conditionKind the condition kind the reason maps to
         * @param facts         the facts of the condition
         */
        record Raised(String conditionKind, Map<String, String> facts) implements PrimitiveRun {
        }
    }

    /**
     * Runs the primitive of an {@code auto} state, of a composite job state its event resumes, or of the link an
     * operator act takes, and selects the transition of the returned outcome. The primitive runs as a {@link Command}:
     * the record the binder returns is its input, with a fresh command id, the correlation id and the provenance of
     * the advance. A reason the outcome does not declare is a fault; a reason that maps to a condition kind raises
     * that condition instead of the transition: the result's facts are not merged, no job is reported, the state is
     * not left and no transition is taken.
     *
     * @param node               the state that runs the primitive
     * @param primitiveId        the primitive
     * @param transitions        the transitions of the state, or of the link
     * @param operatorParameters the operator's submission for an operator link's free parameters; empty otherwise
     * @return the target of that transition, or the condition to raise instead of it
     * @throws NullPointerException   if the advance carries no provenance: a primitive never runs without a cause
     * @throws InternalFaultException if the primitive returns an outcome or a reason it does not declare, or the state
     *                                routes the outcome by no transition or by several
     */
    PrimitiveRun run(StateNode node, String primitiveId, List<OutcomeTransition> transitions,
            Map<String, String> operatorParameters) {
        var cause = advance.provenance().orElseThrow(() -> new NullPointerException("provenance"));
        var primitive = parts.primitiveOf(primitiveId);
        var status = advance.status();
        var parameters = Objects.requireNonNull(parts.binder().bind(primitive, status, operatorParameters),
                "parameters");
        var command = Command.builder()
                .commandId(CommandId.random(parts.ports().ids()))
                .correlationId(advance.correlationId())
                .primitiveId(primitive.id())
                .input(parameters)
                .provenance(cause)
                .issuedAt(parts.clock().now())
                .build();
        var scopeId = Optional.ofNullable(status.scopeId());
        WorkflowExecutionContext context = () -> scopeId;
        PrimitiveResult<?> result = execute(primitive, context, command.input());
        if (!primitive.outcomeType().isInstance(result.outcome())) {
            throw EngineParts.fault(Reason.UNDECLARED_OUTCOME, "the primitive '%s' of the state '%s' returned %s",
                    primitive.id(), node.id(), result.outcome());
        }
        requireDeclaredReason(primitive, node, result);
        var outcome = result.outcome().wireName();
        var reason = result.reason();
        var conditionKind = reason == null ? Optional.<String>empty() : reason.conditionKind();
        if (reason != null && conditionKind.isPresent()) {
            settle(command, result, conditionKind.get());
            return new PrimitiveRun.Raised(conditionKind.get(),
                    conditionFacts(primitive.id(), outcome, reason.wireName(), result.updatedFacts()));
        }
        frames.merge(result.updatedFacts());
        var transition = Routing.transitionOf(node, transitions, outcome, Map.of());
        passage.left(node, outcome, reason == null ? null : reason.wireName(), transition);
        settle(command, result, null);
        return new PrimitiveRun.Routed(transition.targetStateId(), result.spawnedJobId());
    }

    private static <P extends Record> PrimitiveResult<?> execute(
            Primitive<P, ?> primitive, WorkflowExecutionContext context, Record parameters) {
        var parameterType = primitive.parameterType();
        if (!parameterType.isInstance(parameters)) {
            throw new IllegalStateException("the binder bound %s for the primitive '%s', which takes %s"
                    .formatted(parameters.getClass().getName(), primitive.id(), parameterType.getName()));
        }
        return primitive.execute(context, parameterType.cast(parameters));
    }

    /**
     * Appends the settlement of one run to the advance: the command, the outcome, its class and reason, the raw
     * facts, the job the result reported, and the condition the reason raised.
     *
     * @param raisedCondition the condition kind the reason raised; {@code null} on the routed exit
     */
    private void settle(Command command, PrimitiveResult<?> result, @Nullable String raisedCondition) {
        var reason = result.reason();
        advance.settlements().add(CommandSettlement.builder()
                .command(command)
                .outcome(result.outcome().wireName())
                .outcomeClass(result.outcome().outcomeClass())
                .reason(reason == null ? null : reason.wireName())
                .facts(result.updatedFacts())
                .spawnedJobId(result.spawnedJobId())
                .raisedCondition(raisedCondition)
                .settledAt(parts.clock().now())
                .build());
    }

    /**
     * Requires the reason of a result to pair with its outcome: none when the outcome declares no reason type, a
     * constant of the declared type when it declares one. The result refuses a foreign reason when it is built; this
     * check holds for a result whose outcome answers another reason type after that.
     *
     * @throws InternalFaultException {@code UNDECLARED_OUTCOME} naming the primitive, the state and the reason
     */
    private static void requireDeclaredReason(Primitive<?, ?> primitive, StateNode node, PrimitiveResult<?> result) {
        var reason = result.reason();
        var declaredType = result.outcome().reasonType().orElse(null);
        var declared = reason == null ? declaredType == null : declaredType != null && declaredType.isInstance(reason);
        if (!declared) {
            if (reason == null) {
                throw EngineParts.fault(Reason.UNDECLARED_OUTCOME,
                        "the primitive '%s' of the state '%s' returned the outcome '%s' with no reason, although "
                                + "the outcome declares one",
                        primitive.id(), node.id(), result.outcome().wireName());
            }
            throw EngineParts.fault(Reason.UNDECLARED_OUTCOME,
                    "the primitive '%s' of the state '%s' returned the outcome '%s' with the reason '%s', which the "
                            + "outcome does not declare",
                    primitive.id(), node.id(), result.outcome().wireName(), reason.wireName());
        }
    }

    /**
     * The facts of a condition a reason raises: the wire names of the primitive, the outcome and the reason, then the
     * facts of the result in their order, a result fact named like one of those three dropped. A value is rendered as
     * text and bounded (ADR {@code workflow-engine/020}).
     */
    private static Map<String, String> conditionFacts(String primitiveId, String outcome, String reason,
            Map<String, Object> resultFacts) {
        var facts = new LinkedHashMap<String, String>();
        facts.put(FACT_PRIMITIVE, primitiveId);
        facts.put(FACT_OUTCOME, outcome);
        facts.put(FACT_REASON, reason);
        resultFacts.forEach((name, value) -> facts.putIfAbsent(name, factText(value)));
        return facts;
    }

    /**
     * Renders one result fact as bounded text: a collection by its elements joined with {@code ,}, at most
     * {@code MAX_FACT_ELEMENTS} of them and then {@code ,…}; every other value by {@link String#valueOf(Object)};
     * the text cut to {@code MAX_FACT_LENGTH} characters, the last of them {@code …}, never inside a surrogate pair.
     */
    private static String factText(Object value) {
        String text;
        if (value instanceof Collection<?> elements) {
            var joined = new StringJoiner(",");
            elements.stream().limit(MAX_FACT_ELEMENTS).forEach(element -> joined.add(String.valueOf(element)));
            if (elements.size() > MAX_FACT_ELEMENTS) {
                joined.add(ELLIPSIS);
            }
            text = joined.toString();
        } else {
            text = String.valueOf(value);
        }
        if (text.length() <= MAX_FACT_LENGTH) {
            return text;
        }
        var cut = MAX_FACT_LENGTH - ELLIPSIS.length();
        if (Character.isHighSurrogate(text.charAt(cut - 1))) {
            cut--;
        }
        return text.substring(0, cut) + ELLIPSIS;
    }
}
