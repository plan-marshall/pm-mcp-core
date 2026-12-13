/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.task;

/**
 * Why an operator act on a plan's activity was refused (MCP Tools § Errors; Runtime Lifecycle § Pausing and Starting a
 * Plan).
 *
 * @since 0.1
 */
public enum PlanActRefusal {

    /** The plan's current activity does not offer the act: pause on a pausing or paused plan, start on a running one. */
    ACT_NOT_AVAILABLE("act_not_available"),
    /** The plan ended; neither pause nor start is offered on it. */
    PLAN_ENDED("plan_ended");

    private final String wireName;

    PlanActRefusal(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the refusal in the protocol */
    public String wireName() {
        return wireName;
    }
}
