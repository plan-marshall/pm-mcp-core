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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import de.cuioss.workflow.model.Bounds;
import de.cuioss.workflow.model.Instance;
import de.cuioss.workflow.model.OutcomeClass;
import de.cuioss.workflow.model.ParameterDeclaration;
import de.cuioss.workflow.model.ParameterType;
import de.cuioss.workflow.spi.Action;
import de.cuioss.workflow.spi.ActionResult;
import de.cuioss.workflow.spi.Arguments;
import de.cuioss.workflow.spi.Parameters;
import de.planmarshall.core.spi.CycleMeasure;
import de.planmarshall.core.spi.FreeParam;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveRegistry;

/**
 * A registered primitive of the product as an action of the plan dialect (PM-IMPL-5): its id, the parameters an
 * actor sends and its outcomes with their classes, read once from the {@link PrimitiveRegistry} when the dialect is
 * built.
 * <p>
 * The parameters are the components of the parameter record that carry {@link FreeParam}: a text with the bounds of
 * the annotation, or a secret. Every one is declared optional: an action has one declaration, and the product never
 * compares the optional flag; the declaration of the act still says what an actor has to send, and an act may
 * require a parameter its action leaves optional, as the core admits. The registry and the primitive stay where they
 * are; this class declares what the verifier of the core asks for. Running an action is a fault until the engine of
 * the product runs on the core.
 *
 * @since 0.1
 */
public final class PrimitiveAction implements Action<Object, Object> {

    private static final String SECRET = "secret";

    private final String id;
    private final List<ParameterDeclaration> parameters;
    private final Map<String, OutcomeClass> outcomes;
    private final boolean boundsCycle;

    private PrimitiveAction(Primitive<?, ?> primitive) {
        id = primitive.id();
        parameters = List.copyOf(parametersOf(primitive));
        outcomes = Map.copyOf(PlanStepKind.outcomesOf(primitive));
        boundsCycle = primitive.cycleMeasure() != CycleMeasure.NONE;
    }

    /**
     * Declares every primitive of a registry as an action.
     *
     * @param registry the registry of the product
     * @return one action per registered id, in the order of the registry
     */
    public static List<PrimitiveAction> of(PrimitiveRegistry registry) {
        var actions = new ArrayList<PrimitiveAction>();
        for (var primitiveId : registry.ids()) {
            registry.find(primitiveId).map(PrimitiveAction::new).ifPresent(actions::add);
        }
        return actions;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public List<ParameterDeclaration> parameters() {
        return parameters;
    }

    @Override
    public Map<String, OutcomeClass> outcomes() {
        return outcomes;
    }

    @Override
    public boolean boundsCycle() {
        return boundsCycle;
    }

    @Override
    public ActionResult<Object> run(Object subject, Arguments args, Parameters params, Instance instance,
            Instant now) {
        throw new UnsupportedOperationException(
                "the plan dialect reads units; the action '%s' is not run by it".formatted(id));
    }

    private static List<ParameterDeclaration> parametersOf(Primitive<?, ?> primitive) {
        var declared = new ArrayList<ParameterDeclaration>();
        for (var component : primitive.parameterType().getRecordComponents()) {
            var free = component.getAnnotation(FreeParam.class);
            if (free != null) {
                declared.add(new ParameterDeclaration(component.getName(), typeOf(free), true));
            }
        }
        return declared;
    }

    private static ParameterType typeOf(FreeParam free) {
        var unbounded = free.minLength() == 0 && free.maxLength() == Integer.MAX_VALUE;
        if (free.secret()) {
            return new ParameterType.OfDialect(SECRET,
                    unbounded ? null : free.minLength() + ".." + free.maxLength());
        }
        return new ParameterType.TextType(unbounded ? null : new Bounds(free.minLength(), free.maxLength()));
    }
}
