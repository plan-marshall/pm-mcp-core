/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.dialect;

import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;


import org.jspecify.annotations.Nullable;

import de.cuioss.workflow.model.Clause;
import de.cuioss.workflow.model.Event;
import de.cuioss.workflow.model.Instance;
import de.cuioss.workflow.model.OutcomeClass;
import de.cuioss.workflow.model.StateBody;
import de.cuioss.workflow.spi.ActionResult;
import de.cuioss.workflow.spi.DiagramShape;
import de.cuioss.workflow.spi.Entered;
import de.cuioss.workflow.spi.Finding;
import de.cuioss.workflow.spi.StepKind;
import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveOutcome;
import de.planmarshall.workflow.unit.VerificationContext;

/**
 * A step kind of the plan dialect: one of the four state bodies of the workflow language of the product that the
 * shared core does not know (PM-IMPL-5).
 * <ul>
 * <li><b>{@code job}</b> and <b>{@code composite_job}</b> name the primitive that starts the job; their outcomes are
 * the outcomes of that primitive.</li>
 * <li><b>{@code job llm}</b> names an entity kind and its role, with {@code consult} as its clause; its outcomes are
 * those of the return-evaluation primitive of the entity kind and the reserved outcome {@code lost}.</li>
 * <li><b>{@code question}</b> names a question class; its outcomes are those of the class.</li>
 * </ul>
 * A kind reads: it checks its tokens and clauses and names its outcomes and the events it awaits. Entering a step or
 * handing it an event is a fault until the engine of the product runs on the core.
 *
 * @since 0.1
 */
public final class PlanStepKind implements StepKind<Object, Object> {

    /** The reserved outcome of a model job whose job was lost. */
    public static final String LOST = "lost";

    private static final String NOT_RUN = "the plan dialect reads units; a step of the kind '%s' is not run by it";

    /** The four kinds, each with its keyword. */
    public enum Kind {
        /** {@code job <primitive>}. */
        JOB("job"),
        /** {@code job llm <entity kind> role ...}. */
        MODEL_JOB("job llm"),
        /** {@code composite_job <primitive>}. */
        COMPOSITE_JOB("composite_job"),
        /** {@code question <class>}. */
        QUESTION("question");

        private final String keyword;

        Kind(String keyword) {
            this.keyword = keyword;
        }

        /**
         * Names the keyword of the kind.
         *
         * @return the words a unit text opens the step with
         */
        public String keyword() {
            return keyword;
        }
    }

    private final Kind kind;
    private final @Nullable VerificationContext context;

    PlanStepKind(Kind kind, @Nullable VerificationContext context) {
        this.kind = kind;
        this.context = context;
    }

    @Override
    public String keyword() {
        return kind.keyword();
    }

    @Override
    public List<Finding> check(StateBody.Step step) {
        try {
            decode(step);
            return List.of();
        } catch (Refusal refusal) {
            // A refusal on another line lies in a clause of the step. Where the check of that clause reports one
            // itself, this one would name the line twice; where it does not, the clause does not belong to the step.
            return refusal.line() == step.location().line() || step.clauses().stream().allMatch(PlanStepKind::passes)
                    ? List.of(refusal.finding(step.location().resource()))
                    : List.of();
        }
    }

    @Override
    public Map<String, OutcomeClass> outcomes(StateBody.Step step) {
        if (context == null) {
            return Map.of();
        }
        try {
            return switch (kind) {
                case JOB, COMPOSITE_JOB -> outcomesOf(context.registry().find(Steps.job(step)).orElse(null));
                case MODEL_JOB -> modelJobOutcomes(context, Steps.modelJob(step).entityKind());
                case QUESTION -> questionOutcomes(context, Steps.question(step));
            };
        } catch (Refusal _) {
            return Map.of();
        }
    }

    @Override
    public Set<String> awaitedEvents(StateBody.Step step) {
        return switch (kind) {
            case JOB -> Set.of(eventName(AwaitedEvent.JOB_SETTLED));
            case MODEL_JOB -> Set.of(eventName(AwaitedEvent.TASK_SETTLED));
            case COMPOSITE_JOB -> compositeJobEvents(step);
            case QUESTION -> Set.of(eventName(AwaitedEvent.QUESTION_ANSWER));
        };
    }

    /**
     * A composite job awaits what its primitive awaits, as the engine of the product reads it; without the
     * registries, and for a primitive that awaits nothing or is not registered, no event is declared.
     */
    private Set<String> compositeJobEvents(StateBody.Step step) {
        if (context == null) {
            return Set.of();
        }
        try {
            return context.registry().find(Steps.job(step)).map(Primitive::awaitedEvent)
                    .filter(event -> event != AwaitedEvent.NONE).map(event -> Set.of(eventName(event)))
                    .orElse(Set.of());
        } catch (Refusal _) {
            return Set.of();
        }
    }

    @Override
    public Entered<Object> enter(StateBody.Step step, Object subject, Instance instance, Instant now) {
        throw new UnsupportedOperationException(NOT_RUN.formatted(keyword()));
    }

    @Override
    public ActionResult<Object> on(StateBody.Step step, Event event, Object subject, Instance instance, Instant now) {
        throw new UnsupportedOperationException(NOT_RUN.formatted(keyword()));
    }

    @Override
    public DiagramShape shape(StateBody.Step step) {
        return new DiagramShape(keyword(), keyword());
    }

    private void decode(StateBody.Step step) {
        switch (kind) {
            case JOB, COMPOSITE_JOB -> Steps.job(step);
            case MODEL_JOB -> Steps.modelJob(step);
            case QUESTION -> Steps.question(step);
        }
    }

    private static boolean passes(Clause clause) {
        return Arrays.stream(PlanClause.values()).filter(spec -> spec.keyword().equals(clause.keyword()))
                .allMatch(spec -> spec.check(clause).isEmpty());
    }

    static Map<String, OutcomeClass> outcomesOf(@Nullable Primitive<?, ?> primitive) {
        var outcomes = new LinkedHashMap<String, OutcomeClass>();
        if (primitive != null) {
            for (PrimitiveOutcome outcome : primitive.outcomeType().getEnumConstants()) {
                outcomes.put(outcome.wireName(), outcomeClass(outcome.outcomeClass()));
            }
        }
        return outcomes;
    }

    static OutcomeClass outcomeClass(de.planmarshall.core.spi.OutcomeClass outcomeClass) {
        return switch (outcomeClass) {
            case SUCCESS -> OutcomeClass.Core.SUCCESS;
            case SKIP -> OutcomeClass.Core.SKIP;
            case FAILURE -> OutcomeClass.Core.FAILURE;
            case INDETERMINATE -> OutcomeClass.Core.INDETERMINATE;
            case UNSETTLED -> OutcomeClass.Core.UNSETTLED;
            case STEPPED_OUT -> new OutcomeClass.OfDialect(PlanWords.STEPPED_OUT);
        };
    }

    private static Map<String, OutcomeClass> modelJobOutcomes(VerificationContext context, String entityKind) {
        var outcomes = new LinkedHashMap<String, OutcomeClass>();
        context.entityKinds().find(entityKind)
                .map(found -> outcomesOf(context.registry().find(found.returnEvaluationPrimitiveId()).orElse(null)))
                .ifPresent(outcomes::putAll);
        outcomes.put(LOST, OutcomeClass.Core.INDETERMINATE);
        return outcomes;
    }

    private static Map<String, OutcomeClass> questionOutcomes(VerificationContext context, String questionClass) {
        var outcomes = new LinkedHashMap<String, OutcomeClass>();
        context.questionClasses().find(questionClass)
                .ifPresent(found -> found.outcomes().forEach(outcome -> outcomes.put(outcome,
                        OutcomeClass.Core.SUCCESS)));
        return outcomes;
    }

    private static String eventName(AwaitedEvent event) {
        return event.name().toLowerCase(Locale.ROOT);
    }
}
