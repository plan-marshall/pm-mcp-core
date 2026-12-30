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

/**
 * The lane of a plan, as the engine asks for it. The engine owns this interface; the lane of the plan instance's header
 * implements it.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface PlanLane {

    /** @return whether a plan of this lane takes over commits it did not make, so that it has no outline to revise */
    boolean holdsForeignCommits();
}
