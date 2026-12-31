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
 * The closed list of reasons an operator act on a plan or an epic is refused (MCP Tools § Errors; Runtime Model §
 * Actions and their availability; Runtime Lifecycle § Pausing and Starting a Plan).
 *
 * @since 0.1
 */
public enum PlanActRefusal {

    /** The plan ended; neither pause nor start nor an end is offered on it. */
    PLAN_ENDED("plan_ended"),
    /** The epic ended; every writing act is refused while chat stays offered. */
    EPIC_ENDED("epic_ended"),
    /** The project is released; every act on a plan or an epic is refused. */
    PROJECT_RELEASED("project_released"),
    /** A living plan or epic does not offer the act in its state. */
    ACT_NOT_AVAILABLE("act_not_available");

    private final String wireName;

    PlanActRefusal(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the refusal in the protocol */
    public String wireName() {
        return wireName;
    }
}
