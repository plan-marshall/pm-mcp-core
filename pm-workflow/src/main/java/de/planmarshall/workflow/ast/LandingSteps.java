/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.ast;

import java.util.Set;


import lombok.experimental.UtilityClass;

/**
 * The finalize steps whose completion lands a plan's work. The composition keeps the one of the plan's landing variant
 * and prunes the other, and the window of a chat's revision ends with it.
 *
 * @since 0.1
 */
@UtilityClass
public class LandingSteps {

    /** The merge-gate step at order 70 of every landing variant but {@code landing.files}. */
    public static final String BRANCH_CLEANUP = "default:branch-cleanup";

    /** The hand-over step the landing variant {@code landing.files} keeps at the merge-gate order. */
    public static final String LAND_FILES = "default:land-files";

    /** Both steps. */
    public static final Set<String> ALL = Set.of(BRANCH_CLEANUP, LAND_FILES);
}
