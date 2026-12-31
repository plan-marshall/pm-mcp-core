/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import java.util.Objects;

import de.planmarshall.core.spi.ScopeEnd;
import de.planmarshall.workflow.task.PlanActRefusal;

/**
 * The epic half of the engine port {@link ScopeEnd} (PM-WF-23; ADR {@code doc/adr/core-spi/021}): the port's
 * {@code cancelled} terminal reason goes to {@link EpicCancel}'s operator cancel (with the port's no plan choice, so
 * the epic's plans stay untouched), the {@code aborted} terminal reason goes to its integrity direct entry, and a plan
 * end is refused {@code not_offered}. The assembly composes this class beside the plan half the plan end implements.
 *
 * @since 0.1
 */
public final class EpicScopeEnd implements ScopeEnd {

    private static final String REQUEST_ARGUMENT = "request";

    private final EpicCancel cancel;

    /**
     * @param cancel the epic cancel the port delegates to
     */
    public EpicScopeEnd(EpicCancel cancel) {
        this.cancel = Objects.requireNonNull(cancel, "cancel");
    }

    /**
     * @param request the plan end
     * @return the refusal {@code not_offered}
     */
    @Override
    public Result endPlan(PlanEnd request) {
        Objects.requireNonNull(request, REQUEST_ARGUMENT);
        return Result.refused(Cause.NOT_OFFERED);
    }

    /**
     * @param request the hold-conditioned plan cancel
     * @return the refusal {@code not_offered}
     */
    @Override
    public Result cancelPlan(PlanCancel request) {
        Objects.requireNonNull(request, REQUEST_ARGUMENT);
        return Result.refused(Cause.NOT_OFFERED);
    }

    /**
     * @param request the epic end
     * @return {@code ended}, or the refusal with its cause
     */
    @Override
    public Result endEpic(EpicEnd request) {
        Objects.requireNonNull(request, REQUEST_ARGUMENT);
        if (!cancel.epicId().equals(request.epicId())) {
            return Result.refused(Cause.UNKNOWN_SCOPE);
        }
        var result = switch (request.terminalReason()) {
            case CANCELLED -> cancel.cancelForPort(request.reason());
            case ABORTED -> cancel.integrityAbort(request.reason());
        };
        return switch (result) {
            case EpicCancel.Cancelled _ -> Result.ended();
            case EpicCancel.IntegrityEnded _ -> Result.ended();
            case EpicCancel.Refused(String refusal) -> Result.refused(cause(refusal));
        };
    }

    private static Cause cause(String refusal) {
        if (PlanActRefusal.EPIC_ENDED.wireName().equals(refusal) || EpicCancel.ALREADY_ENDED.equals(refusal)) {
            return Cause.ALREADY_ENDED;
        }
        if (EpicCancel.UNKNOWN_SCOPE.equals(refusal)) {
            return Cause.UNKNOWN_SCOPE;
        }
        return Cause.NOT_OFFERED;
    }
}
