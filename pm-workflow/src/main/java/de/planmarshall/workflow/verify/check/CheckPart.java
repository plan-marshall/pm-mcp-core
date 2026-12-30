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

/**
 * Which part of a rule a {@link RuleCheck} is.
 *
 * @since 0.1
 */
public enum CheckPart {

    /** Holds for every workflow: the check reads the graph and the registries of the language alone. */
    GENERAL,

    /** Holds for a plan: the check knows jobs, roles, questions, phases or the configuration. */
    PLAN
}
