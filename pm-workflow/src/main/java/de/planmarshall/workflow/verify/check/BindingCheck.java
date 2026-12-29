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

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Optional;
import java.util.Set;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.FreeParam;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.workflow.ast.LinkSpec;
import de.planmarshall.workflow.ast.ParamSpec;
import de.planmarshall.workflow.ast.ParamType;
import de.planmarshall.workflow.ast.SourceLocation;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.verify.SchemaRegistry;
import de.planmarshall.workflow.verify.UnitGraph;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.Violation;

/**
 * Rule 1, the general part: every primitive a state, a link or a guard names is registered, every link declares the
 * free parameters of its primitive's parameter record, and every named schema is registered.
 *
 * @since 0.1
 */
public final class BindingCheck implements RuleCheck {

    private static final Set<VerificationRule> RULES = Set.of(VerificationRule.PRIMITIVE_BINDING,
            VerificationRule.PARAMETER_EQUIVALENCE, VerificationRule.SCHEMA_BINDING);

    private final PrimitiveRegistry registry;

    private final SchemaRegistry schemas;

    /**
     * @param registry the primitives a unit may name
     * @param schemas  the registered named parameter schemas
     */
    public BindingCheck(PrimitiveRegistry registry, SchemaRegistry schemas) {
        this.registry = registry;
        this.schemas = schemas;
    }

    @Override
    public int specificationRule() {
        return 1;
    }

    @Override
    public CheckPart part() {
        return CheckPart.GENERAL;
    }

    @Override
    public Set<VerificationRule> rules() {
        return RULES;
    }

    @Override
    public void check(CheckContext context, Findings findings) {
        var definition = context.definition();
        checkSchemaBinding(definition, findings);
        for (var state : definition.states().values()) {
            checkPrimitiveBinding(state, findings);
            checkParameterEquivalence(state, findings);
        }
    }

    private void checkSchemaBinding(WorkflowDefinition definition, Findings findings) {
        var schemaName = definition.resultSchema();
        if (schemaName != null && !schemas.contains(schemaName)) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.SCHEMA_BINDING)
                    .stateId(Units.unitStateId(definition))
                    .location(definition.location())
                    .message("the result schema '%s' is not registered".formatted(schemaName))
                    .build());
        }
        for (var state : definition.states().values()) {
            for (var link : UnitGraph.declaredLinks(state.behavior())) {
                for (var param : link.freeParams()) {
                    checkParamSchema(param.name(), param.type(), param.location(), state.id(), findings);
                }
            }
        }
    }

    private void checkParamSchema(String paramName, ParamType type, SourceLocation location, String stateId,
            Findings findings) {
        switch (type) {
            case ParamType.SchemaRef(var schemaName) -> {
                if (!schemas.contains(schemaName)) {
                    findings.add(Violation.builder()
                            .rule(VerificationRule.SCHEMA_BINDING)
                            .stateId(stateId)
                            .location(location)
                            .message("the schema '%s' of the parameter '%s' is not registered"
                                    .formatted(schemaName, paramName))
                            .build());
                }
            }
            case ParamType.ListOf(var elementType) ->
                checkParamSchema(paramName, elementType, location, stateId, findings);
            case ParamType.Text _, ParamType.Secret _, ParamType.Int _, ParamType.EnumOf _ -> {
            }
        }
    }

    private void checkPrimitiveBinding(StateNode state, Findings findings) {
        var factsPrimitiveId = state.factsPrimitiveId();
        if (factsPrimitiveId != null) {
            requireRegistered(state, factsPrimitiveId, "facts", state.location(), findings);
        }
        switch (state.behavior()) {
            case StateBehavior.AutoStep auto ->
                requireRegistered(state, auto.primitiveId(), "auto", state.location(), findings);
            case StateBehavior.JobStep job -> requireRegistered(state, job.primitiveId(),
                    job.composite() ? "composite_job" : "job", state.location(), findings);
            case StateBehavior.ModelJob _, StateBehavior.QuestionWait _, StateBehavior.InteractiveLinks _,
                StateBehavior.SubWorkflowCall _, StateBehavior.TerminalState _ -> {
                // no primitive of its own: a job and a question bind in the plan part, the links are checked below
            }
        }
        for (var link : UnitGraph.declaredLinks(state.behavior())) {
            requireRegistered(state, Units.primitiveOf(link), "do of the link '%s'".formatted(link.idPattern()),
                    link.location(), findings);
            var guard = link.guard();
            if (guard != null) {
                UnitGraph.predicatesOf(guard.expr()).forEach(id -> requireRegistered(state, id,
                        "predicate of the link '%s'".formatted(link.idPattern()), link.location(), findings));
            }
        }
    }

    private void requireRegistered(StateNode state, String primitiveId, String site, SourceLocation location,
            Findings findings) {
        if (registry.find(primitiveId).isEmpty()) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.PRIMITIVE_BINDING)
                    .stateId(state.id())
                    .location(location)
                    .message("the primitive '%s' of the %s is not registered".formatted(primitiveId, site))
                    .build());
        }
    }

    private void checkParameterEquivalence(StateNode state, Findings findings) {
        for (var link : UnitGraph.declaredLinks(state.behavior())) {
            registry.find(Units.primitiveOf(link))
                    .ifPresent(primitive -> compareFreeParameters(state, link, primitive, findings));
        }
    }

    private static void compareFreeParameters(StateNode state, LinkSpec link, Primitive<?, ?> primitive,
            Findings findings) {
        var expected = new LinkedHashMap<String, FreeParam>();
        for (var component : primitive.parameterType().getRecordComponents()) {
            var freeParam = component.getAnnotation(FreeParam.class);
            if (freeParam != null) {
                expected.put(component.getName(), freeParam);
            }
        }
        var declared = new HashSet<String>();
        for (var param : link.freeParams()) {
            declared.add(param.name());
            var freeParam = expected.get(param.name());
            if (freeParam == null) {
                findings.add(parameterViolation(state, param.location(), link, primitive,
                        "declares the free parameter '%s', which the parameter record has not".formatted(param.name())));
            } else {
                compareType(state, link, primitive, param, freeParam, findings);
            }
        }
        expected.keySet().stream().filter(name -> !declared.contains(name))
                .forEach(name -> findings.add(parameterViolation(state, link.location(), link, primitive,
                        "omits the free parameter '%s' of the parameter record".formatted(name))));
    }

    private static void compareType(StateNode state, LinkSpec link, Primitive<?, ?> primitive, ParamSpec param,
            FreeParam freeParam, Findings findings) {
        var stated = TextBounds.of(param.type());
        if (stated.isEmpty()) {
            findings.add(parameterViolation(state, param.location(), link, primitive,
                    "declares the free parameter '%s' as %s, but the parameter record declares a %s"
                            .formatted(param.name(), param.type(), typeName(freeParam.secret()))));
            return;
        }
        var bounds = stated.get();
        if (bounds.secret() != freeParam.secret()) {
            findings.add(parameterViolation(state, param.location(), link, primitive,
                    "declares the free parameter '%s' as a %s, but the parameter record declares a %s"
                            .formatted(param.name(), typeName(bounds.secret()), typeName(freeParam.secret()))));
            return;
        }
        var min = bounds.min();
        var max = bounds.max();
        if (min != freeParam.minLength() || max != freeParam.maxLength()) {
            findings.add(parameterViolation(state, param.location(), link, primitive,
                    "declares the free parameter '%s' with the length %d..%d, but the parameter record declares %d..%d"
                            .formatted(param.name(), min, max, freeParam.minLength(), freeParam.maxLength())));
        }
    }

    private static String typeName(boolean secret) {
        return secret ? "secret" : "text";
    }

    /** The length bounds of a text or a secret as the parameter record states them, and which of the two it is. */
    private record TextBounds(int min, int max, boolean secret) {

        /** @return the bounds of a {@code text} or a {@code secret} type; empty for every other type */
        static Optional<TextBounds> of(ParamType type) {
            return switch (type) {
                case ParamType.Text(var minLength, var maxLength) -> Optional.of(of(minLength, maxLength, false));
                case ParamType.Secret(var minLength, var maxLength) -> Optional.of(of(minLength, maxLength, true));
                case ParamType.Int _, ParamType.EnumOf _, ParamType.SchemaRef _, ParamType.ListOf _ ->
                    Optional.empty();
            };
        }

        private static TextBounds of(@Nullable Integer minLength, @Nullable Integer maxLength, boolean secret) {
            return new TextBounds(minLength != null ? minLength : 0,
                    maxLength != null ? maxLength : Integer.MAX_VALUE, secret);
        }
    }

    private static Violation parameterViolation(StateNode state, SourceLocation location, LinkSpec link,
            Primitive<?, ?> primitive, String detail) {
        return Violation.builder()
                .rule(VerificationRule.PARAMETER_EQUIVALENCE)
                .stateId(state.id())
                .location(location)
                .message("the link '%s' of the primitive '%s' %s".formatted(link.idPattern(), primitive.id(), detail))
                .build();
    }
}
