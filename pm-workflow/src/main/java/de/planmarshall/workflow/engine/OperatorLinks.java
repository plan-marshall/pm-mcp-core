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

import java.util.Optional;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.InternalFaultException.Reason;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.ast.GuardResult;
import de.planmarshall.workflow.ast.LinkAction;
import de.planmarshall.workflow.ast.LinkSpec;
import de.planmarshall.workflow.ast.ParamSpec;
import de.planmarshall.workflow.ast.ParamType;
import de.planmarshall.workflow.ast.StateBehavior;

/**
 * The link an operator's act takes at an operator wait: the link the act names, its submitted parameters, its guard
 * and the primitive it runs.
 *
 * @since 0.1
 */
@UtilityClass
class OperatorLinks {

    /**
     * @param links the operator wait
     * @param act   the operator's act
     * @return the link the act names, with its submitted parameters checked against its free parameters
     * @throws IllegalArgumentException if the wait offers no such link, the act submits parameters the link does not
     *                                  declare or none where it declares some, or a secret is outside its length range
     */
    LinkSpec linkOf(StateBehavior.InteractiveLinks links, EngineEvent.OperatorAct act) {
        var link = links.links().stream().filter(candidate -> candidate.idPattern().equals(act.linkId())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "the operator wait '%s' offers no link '%s'".formatted(act.stateId(), act.linkId())));
        if (link.freeParams().isEmpty() && !act.parameters().isEmpty()) {
            throw new IllegalArgumentException("the link '%s' declares no parameters, but the act submits %s"
                    .formatted(link.idPattern(), act.parameters().keySet()));
        }
        if (!link.freeParams().isEmpty() && act.parameters().isEmpty()) {
            throw new IllegalArgumentException("the link '%s' requires its free parameters %s".formatted(
                    link.idPattern(), link.freeParams().stream().map(ParamSpec::name).toList()));
        }
        link.freeParams().forEach(param -> requireSecretFits(link, param, act.parameters().get(param.name())));
        return link;
    }

    /**
     * Holds an act to the guard of its link: the operator may act on a representation the facts have left behind, so
     * the guard is asked again with the act. An engine without {@link WorkflowEngine.Ports#guardFacts()} leaves a
     * guard to its caller, but never takes a link with a configuration clause: nothing tells it what the configuration
     * holds.
     *
     * @param parts  what the engine was built with
     * @param status the status of the scope
     * @param link   the link the act names
     * @return the condition of a guard that could not be evaluated; empty when the link may be taken
     * @throws IllegalArgumentException if the guard does not hold
     */
    Optional<EngineStep> undecidedGuard(EngineParts parts, WorkflowStatus status, LinkSpec link) {
        var guard = link.guard();
        var guardFacts = parts.ports().guardFacts();
        if (guard == null || (guardFacts == null && guard.dependsOnConfig().isEmpty())) {
            return Optional.empty();
        }
        if (guardFacts == null) {
            throw EngineParts.fault(Reason.UNRESOLVED_NAME,
                    "the link '%s' depends on the configuration, but the engine has no guard facts", link.idPattern());
        }
        return switch (GuardEvaluator.evaluate(guard, guardFacts)) {
            case GuardResult.Held _ -> Optional.empty();
            case GuardResult.NotHeld _ -> throw new IllegalArgumentException(
                    "the operator wait '%s' does not offer the link '%s': its guard does not hold"
                            .formatted(status.state(), link.idPattern()));
            case GuardResult.CouldNotEvaluate(var reason) ->
                Optional.of(new GuardEvaluator(parts.clock()).raise(status, link.idPattern(), guard, reason));
        };
    }

    /**
     * @param link a link
     * @return the primitive the link runs; {@code do <primitive_id>} is the only link action
     */
    String primitiveOf(LinkSpec link) {
        return ((LinkAction.ExecutePrimitive) link.action()).primitiveId();
    }

    /**
     * Refuses the submitted value of a {@code secret} parameter that is outside its length range, before a binder, a
     * slot or a primitive sees it. The refusal names the link, the parameter and the range, never the value: nothing
     * repeats a secret, a refused one included.
     *
     * @throws IllegalArgumentException if the value is outside the declared range
     */
    private void requireSecretFits(LinkSpec link, ParamSpec param, @Nullable String value) {
        if (value == null || !(param.type() instanceof ParamType.Secret(var minLength, var maxLength))
                || minLength == null || maxLength == null) {
            return;
        }
        var length = value.codePointCount(0, value.length());
        if (length < minLength || length > maxLength) {
            throw new IllegalArgumentException(
                    "the secret parameter '%s' of the link '%s' is outside its length range %d..%d"
                            .formatted(param.name(), link.idPattern(), minLength, maxLength));
        }
    }
}
