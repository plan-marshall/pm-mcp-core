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

import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * The units a unit may call, as the engine asks for them when it accepts a unit: the engine owns this port, and the
 * catalog of the verifier implements it, so that the engine names no type of its callers.
 *
 * @since 0.1
 */
public interface UnitCatalog {

    /**
     * @param id the id of a unit
     * @return the unit of that id, or empty when the catalog does not hold it
     */
    Optional<WorkflowDefinition> find(String id);
}
