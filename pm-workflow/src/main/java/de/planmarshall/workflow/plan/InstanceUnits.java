/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import de.planmarshall.workflow.engine.VersionUnits;

/**
 * The units a version of a plan instance runs, as the engine reads them through its port {@link VersionUnits}
 * (PM-IMPL-5, Workflow DSL § Versions &amp; Composition Events, item 1).
 * <p>
 * {@link PlanInstanceVersions} reads the port over a {@link PlanInstanceStore}; the engine calls it afresh for every
 * advance, so a version written by another session is read without a restart.
 *
 * @since 0.1
 */
public interface InstanceUnits extends VersionUnits {
}
