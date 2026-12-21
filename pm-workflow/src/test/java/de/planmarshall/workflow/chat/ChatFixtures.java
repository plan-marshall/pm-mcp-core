/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import lombok.experimental.UtilityClass;

import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The named routing roles of the chat tests; the reusable role construction lives in the {@code pm-core} generator
 * artifact.
 */
@UtilityClass
public class ChatFixtures {

    /** The planning role of a plan. */
    public static final String REPLAN = "replan";

    /**
     * @param name the role name
     * @return an effective read-only fresh role on a generated harness profile
     */
    public static EffectiveRole effectiveRole(String name) {
        return CoreGenerators.effectiveRoles(name).next();
    }
}
